package org.icegram.messenger.icecore;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

public final class IcecoreEngine implements Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {
    public enum State { FOREGROUND, BACKGROUND, IDLE, HEAVY_LOAD, LOW_MEMORY, RETURNING }

    private static final IcecoreEngine INSTANCE = new IcecoreEngine();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile State state = State.BACKGROUND;
    private volatile boolean visible;
    private int started;
    private boolean initialized;
    private final Runnable idle = () -> { if (!visible) state = State.IDLE; };
    private final Runnable returned = () -> { if (visible) state = State.FOREGROUND; };
    private final Runnable memoryRecovered = () -> { if (state == State.LOW_MEMORY) state = visible ? State.FOREGROUND : State.BACKGROUND; };

    private IcecoreEngine() {}

    public static IcecoreEngine getInstance() { return INSTANCE; }

    public static void initialize() {
        if (INSTANCE.initialized) return;
        INSTANCE.initialized = true;
        IcecoreConfig.initialize();
        Application app = (Application) ApplicationLoader.applicationContext;
        app.registerActivityLifecycleCallbacks(INSTANCE);
        app.registerComponentCallbacks(INSTANCE);
        org.telegram.ui.Components.ForegroundDetector detector = org.telegram.ui.Components.ForegroundDetector.getInstance();
        if (detector != null && detector.isForeground()) {
            INSTANCE.started = 1;
            INSTANCE.visible = true;
            INSTANCE.state = State.FOREGROUND;
        }
        IcecoreConnectivity.getInstance().initialize();
    }

    public State state() {
        if (visible && IcecoreMessaging.pendingTasks() > 12) return State.HEAVY_LOAD;
        return state;
    }

    public boolean visible() { return visible; }

    public static boolean deferOptionalWork() {
        if (IcecoreConfig.enabled(IcecoreConfig.Option.LIGHT_BACKGROUND) && !INSTANCE.visible) return true;
        if (IcecoreConfig.enabled(IcecoreConfig.Option.FAST_RETURN) && INSTANCE.state == State.RETURNING) return true;
        return IcecoreConfig.enabled(IcecoreConfig.Option.SMART_HISTORY)
                && (INSTANCE.state() == State.HEAVY_LOAD || INSTANCE.state == State.LOW_MEMORY);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (++started != 1) return;
        visible = true;
        handler.removeCallbacks(idle);
        handler.removeCallbacks(returned);
        state = IcecoreConfig.enabled(IcecoreConfig.Option.FAST_RETURN) ? State.RETURNING : State.FOREGROUND;
        handler.postDelayed(returned, 700);
        if (IcecoreConfig.enabled(IcecoreConfig.Option.RESUME_SEND)) {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (UserConfig.getInstance(account).isClientActivated()) ConnectionsManager.getInstance(account).resumeNetworkMaybe();
            }
        }
        IcecoreConnectivity.getInstance().onForeground();
    }

    @Override
    public void onActivityStopped(Activity activity) {
        started = Math.max(0, started - 1);
        if (started != 0) return;
        visible = false;
        state = State.BACKGROUND;
        handler.removeCallbacks(returned);
        handler.removeCallbacks(idle);
        handler.postDelayed(idle, 30_000);
    }

    @Override
    public void onTrimMemory(int level) {
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return;
        state = State.LOW_MEMORY;
        handler.removeCallbacks(memoryRecovered);
        handler.postDelayed(memoryRecovered, 15_000);
        if (!visible && IcecoreConfig.enabled(IcecoreConfig.Option.ADAPTIVE_MEMORY)) ImageLoader.getInstance().clearMemory();
    }

    @Override public void onLowMemory() { onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE); }
    @Override public void onConfigurationChanged(Configuration configuration) {}
    @Override public void onActivityCreated(Activity activity, Bundle bundle) {}
    @Override public void onActivityResumed(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle bundle) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}

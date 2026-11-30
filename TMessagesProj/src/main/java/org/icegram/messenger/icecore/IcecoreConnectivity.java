package org.icegram.messenger.icecore;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.exteragram.messenger.proxy.ProxyController;

import org.icegram.messenger.xray.XrayController;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static org.icegram.messenger.icecore.IcecoreConfig.Option.*;

public final class IcecoreConnectivity implements NotificationCenter.NotificationCenterDelegate {
    private static final IcecoreConnectivity INSTANCE = new IcecoreConnectivity();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final IcecoreRecovery recovery = new IcecoreRecovery();
    private final Map<SharedConfig.ProxyInfo, IcecoreProxyHealth> health = new HashMap<>();
    private final long[] connectedAt = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private final Runnable recover = this::recover;
    private int generation;
    private boolean initialized;
    private boolean busy;
    private boolean applying;
    private boolean nativeProbeActive;
    private long lastProxyRound;
    private String diagnostic = "Unknown";

    private IcecoreConnectivity() {}
    public static IcecoreConnectivity getInstance() { return INSTANCE; }
    public static boolean ownsRecovery() { return IcecoreConfig.enabled(AUTO_XRAY) || IcecoreConfig.enabled(AUTO_MTPROTO); }

    public void initialize() {
        if (initialized) return;
        initialized = true;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.didUpdateConnectionState);
        }
    }

    public void settingsChanged() {
        generation++;
        busy = false;
        recovery.settingsChanged();
        handler.removeCallbacks(recover);
        org.icegram.messenger.xray.XrayVpnController.settingsChanged();
        if (initialized) handler.post(this::onForeground);
    }

    public void manualChoice() {
        if (applying) return;
        generation++;
        busy = false;
        recovery.manualChoice();
        handler.removeCallbacks(recover);
        diagnostic = "Manual route preserved";
    }

    public String diagnostic() { return diagnostic; }
    public boolean busy() { return busy || nativeProbeActive; }
    public long connectedAt(int account) { return connectedAt[account]; }

    public String proxySummary() {
        int working = 0, unstable = 0, unavailable = 0;
        long now = System.currentTimeMillis();
        for (IcecoreProxyHealth value : health.values()) {
            switch (value.status(now)) {
                case WORKING: working++; break;
                case UNSTABLE: unstable++; break;
                case UNAVAILABLE: unavailable++; break;
                default: break;
            }
        }
        return "Working " + working + " · Unstable " + unstable + " · Unavailable " + unavailable;
    }

    public Long compare(SharedConfig.ProxyInfo first, SharedConfig.ProxyInfo second) {
        if (!IcecoreConfig.enabled(SORT_PROXIES)) return null;
        IcecoreProxyHealth left = health.get(first), right = health.get(second);
        long now = System.currentTimeMillis();
        long unknown = new IcecoreProxyHealth().rank(now);
        return Long.compare(left == null ? unknown : left.rank(now), right == null ? unknown : right.rank(now)) * 1L;
    }

    public void onForeground() {
        if (IcecoreConfig.enabled(AUTO_SUBSCRIPTIONS) && System.currentTimeMillis()
                - IcecoreConfig.preferences().getLong("lastSubscriptionAttempt", 0) >= 6 * 3_600_000L) {
            XrayController controller = XrayController.getInstance();
            if (controller.hasSubscriptions() && !controller.isBusy()) {
                IcecoreConfig.preferences().edit().putLong("lastSubscriptionAttempt", System.currentTimeMillis()).apply();
                controller.refreshSubscriptionsForIcecore(success -> diagnostic = success ? "Subscriptions updated" : "Subscription update failed; inspect Xray status");
            }
        }
        if (IcecoreConfig.enabled(AUTO_CHECK_PROXY)) checkProxies(false, null);
        observe();
    }

    private boolean anyConnected() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()
                    && ConnectionsManager.getInstance(account).getConnectionState() == ConnectionsManager.ConnectionStateConnected) return true;
        }
        return false;
    }

    private int activeAccount() {
        if (UserConfig.getInstance(UserConfig.selectedAccount).isClientActivated()) return UserConfig.selectedAccount;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) if (UserConfig.getInstance(account).isClientActivated()) return account;
        return -1;
    }

    private void observe() {
        if (!ownsRecovery() && !IcecoreConfig.enabled(AUTO_RECONNECT) && !IcecoreConfig.enabled(CHECK_CONNECTION)) return;
        if (activeAccount() < 0) return;
        if (anyConnected()) { recovery.connected(); handler.removeCallbacks(recover); return; }
        recovery.disconnected(SystemClock.elapsedRealtime());
        handler.removeCallbacks(recover);
        if (ownsRecovery() || IcecoreConfig.enabled(AUTO_RECONNECT)) handler.postDelayed(recover, IcecoreRecovery.FAILURE_DELAY);
    }

    private void recover() {
        if (busy || !recovery.begin(SystemClock.elapsedRealtime(), ApplicationLoader.isNetworkOnline(), anyConnected())) return;
        int account = activeAccount();
        if (account < 0) return;
        if (IcecoreConfig.enabled(AUTO_RECONNECT)) ConnectionsManager.getInstance(account).resumeNetworkMaybe();
        int token = ++generation;
        busy = true;
        diagnostic = "Testing configured routes";
        XrayController controller = XrayController.getInstance();
        if (IcecoreConfig.enabled(AUTO_XRAY) && XrayController.isSupported() && !controller.isBusy()) {
            controller.probeForIcecore(success -> {
                if (!valid(token)) return;
                String best = success ? bestNode(controller.getSnapshot()) : "";
                if (best.isEmpty()) { fallback(token); return; }
                applying = true;
                controller.activateForIcecore(best, activated -> {
                    applying = false;
                    if (!valid(token)) return;
                    if (activated) finish("Xray selected; waiting for Telegram", token); else fallback(token);
                });
            });
        } else fallback(token);
    }

    private String bestNode(JSONObject snapshot) {
        JSONArray nodes = snapshot.optJSONArray("nodes");
        String remembered = IcecoreConfig.enabled(REMEMBER_ROUTE) ? IcecoreConfig.preferences().getString("lastWorkingXray", "") : "";
        String best = "";
        long fastest = Long.MAX_VALUE;
        if (nodes != null) for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.optJSONObject(index);
            if (node == null || node.optBoolean("service") || node.optLong("ping", -1) < 0
                    || System.currentTimeMillis() - node.optLong("checkedAt") > 120_000) continue;
            String id = node.optString("id");
            if (id.equals(remembered)) return id;
            if (node.optLong("ping") < fastest) { best = id; fastest = node.optLong("ping"); }
        }
        return best;
    }

    private boolean valid(int token) { return token == generation && !anyConnected() && ownsRecovery(); }

    private void fallback(int token) {
        if (!valid(token)) { busy = false; return; }
        if (!IcecoreConfig.enabled(AUTO_MTPROTO)) { finish("No working configured Xray profile", token); return; }
        checkProxies(true, proxy -> {
            if (!valid(token)) return;
            if (proxy == null) { finish("No working configured route", token); return; }
            applying = true;
            try {
                ProxyController.getInstance().setCurrentProxy(proxy);
                SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
                proxy.settings.toSharedPreferences(editor);
                editor.putBoolean("proxy_enabled", true).apply();
                ConnectionsManager.setProxySettings(true, proxy.settings);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
            } finally { applying = false; }
            finish("MTProto selected; waiting for Telegram", token);
        });
    }

    private void finish(String reason, int token) {
        if (token != generation) return;
        busy = false;
        diagnostic = reason;
        handler.removeCallbacks(recover);
        if (!anyConnected()) handler.postDelayed(recover, IcecoreRecovery.COOLDOWN);
    }

    public void checkNow() { checkProxies(false, null); }
    private interface ProxyCallback { void done(SharedConfig.ProxyInfo proxy); }

    private void checkProxies(boolean mtprotoOnly, ProxyCallback callback) {
        long now = SystemClock.elapsedRealtime();
        if (nativeProbeActive || activeAccount() < 0 || !ApplicationLoader.isNetworkOnline()
                || !mtprotoOnly && now - lastProxyRound < 5 * 60_000L) {
            if (callback != null) callback.done(null);
            return;
        }
        lastProxyRound = now;
        ArrayList<SharedConfig.ProxyInfo> candidates = new ArrayList<>();
        for (SharedConfig.ProxyInfo proxy : ProxyController.getInstance().getProxyList()) {
            if (proxy.xray || !proxy.settings.isValid() || mtprotoOnly && proxy.settings.getType() != ProxySettings.Type.MTPROTO) continue;
            candidates.add(proxy);
            if (candidates.size() >= 8) break;
        }
        probe(candidates, 0, null, generation, callback);
    }

    private void probe(ArrayList<SharedConfig.ProxyInfo> candidates, int index, SharedConfig.ProxyInfo best, int token, ProxyCallback callback) {
        if (token != generation || index >= candidates.size()) { if (callback != null) callback.done(best); return; }
        SharedConfig.ProxyInfo proxy = candidates.get(index);
        nativeProbeActive = true;
        long started = SystemClock.elapsedRealtime();
        boolean[] completed = {false};
        Runnable timeout = () -> {
            completed[0] = true;
            record(proxy, -1);
            diagnostic = "Telegram proxy handshake timed out";
            if (callback != null) callback.done(best);
        };
        handler.postDelayed(timeout, 10_000);
        try {
            ConnectionsManager.getInstance(activeAccount()).checkProxy(proxy.settings, ping -> handler.post(() -> {
                nativeProbeActive = false;
                if (completed[0]) return;
                completed[0] = true;
                handler.removeCallbacks(timeout);
                if (token != generation) return;
                long duration = ping < 0 ? -1 : Math.max(1, SystemClock.elapsedRealtime() - started);
                record(proxy, duration);
                SharedConfig.ProxyInfo next = duration >= 0 && (best == null || proxy.ping < best.ping) ? proxy : best;
                probe(candidates, index + 1, next, token, callback);
            }));
        } catch (Exception ignored) {
            nativeProbeActive = false;
            handler.removeCallbacks(timeout);
            completed[0] = true;
            record(proxy, -1);
            if (callback != null) callback.done(best);
        }
    }

    private void record(SharedConfig.ProxyInfo proxy, long duration) {
        IcecoreProxyHealth result = health.get(proxy);
        if (result == null) { result = new IcecoreProxyHealth(); health.put(proxy, result); }
        result.record(System.currentTimeMillis(), duration);
        proxy.available = duration >= 0;
        proxy.ping = Math.max(0, duration);
        proxy.availableCheckTime = SystemClock.elapsedRealtime();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyCheckDone, proxy);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) { manualChoice(); return; }
        if (UserConfig.getInstance(account).isClientActivated()
                && ConnectionsManager.getInstance(account).getConnectionState() == ConnectionsManager.ConnectionStateConnected) {
            if (IcecoreConfig.enabled(CHECK_CONNECTION)) connectedAt[account] = System.currentTimeMillis();
            if (IcecoreConfig.enabled(REMEMBER_ROUTE) && XrayController.isEndpoint(ProxyController.getInstance().getCurrentProxy() == null ? null : ProxyController.getInstance().getCurrentProxy().settings)) {
                IcecoreConfig.preferences().edit().putString("lastWorkingXray", XrayController.getInstance().getSelectedId()).apply();
            }
            busy = false;
        }
        observe();
    }
}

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
    private final Map<String, IcecoreProxyHealth> health = new java.util.concurrent.ConcurrentHashMap<>();
    private final long[] connectedAt = new long[UserConfig.MAX_ACCOUNT_COUNT];
    private final Runnable recover = this::recover;
    private int generation;
    private boolean initialized;
    private boolean busy;
    private boolean applying;
    private boolean nativeProbeActive;
    private long lastProxyRound = -300_000;
    private String diagnostic = "Unknown";
    private ProxySettings observedSettings;
    private boolean observedEnabled;
    private final java.util.Set<String> attemptedNodes = new java.util.HashSet<>();
    private final java.util.Set<String> attemptedProxies = new java.util.HashSet<>();

    private IcecoreConnectivity() {}
    public static IcecoreConnectivity getInstance() { return INSTANCE; }
    public static boolean ownsRecovery() { return IcecoreConfig.enabled(AUTO_XRAY) || IcecoreConfig.enabled(AUTO_MTPROTO); }

    public void initialize() {
        if (initialized) return;
        initialized = true;
        captureRoute();
        loadHealth();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.didUpdateConnectionState);
        }
    }

    public void settingsChanged(boolean rearm) {
        generation++;
        busy = false;
        if (rearm) { recovery.settingsChanged(); attemptedNodes.clear(); attemptedProxies.clear(); }
        handler.removeCallbacks(recover);
        org.icegram.messenger.xray.XrayVpnController.settingsChanged();
        if (initialized) handler.post(this::onForeground);
    }

    public void manualChoice() {
        IcecoreLabDiagnostics.route("manual");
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
        IcecoreProxyHealth left = health.get(healthKey(first)), right = health.get(healthKey(second));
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
                controller.refreshSubscriptionsForIcecore(success -> diagnostic = success ? "Subscriptions updated: " + controller.getSnapshot().optString("subscriptionRoute", "unknown") : "Subscription update failed: " + controller.getSnapshot().optString("status", "unknown"));
            }
        }
        if (IcecoreConfig.enabled(AUTO_CHECK_PROXY)) checkProxies(false, null);
        observe();
    }

    private boolean anyConnected() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated()) continue;
            int state = ConnectionsManager.getInstance(account).getConnectionState();
            if (state == ConnectionsManager.ConnectionStateConnected || state == ConnectionsManager.ConnectionStateUpdating) return true;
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
        if (anyConnected()) {
            recovery.connected();
            attemptedNodes.clear();
            attemptedProxies.clear();
            if (busy) { generation++; busy = false; }
            handler.removeCallbacks(recover);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        recovery.disconnected(now);
        handler.removeCallbacks(recover);
        long delay = recovery.delay(now);
        if (delay >= 0 && (ownsRecovery() || IcecoreConfig.enabled(AUTO_RECONNECT))) handler.postDelayed(recover, delay);
    }

    private void recover() {
        if (busy || !recovery.begin(SystemClock.elapsedRealtime(), ApplicationLoader.isNetworkOnline(), anyConnected())) return;
        int account = activeAccount();
        if (account < 0) return;
        if (IcecoreConfig.enabled(AUTO_RECONNECT)) ConnectionsManager.getInstance(account).resumeNetworkMaybe();
        int token = ++generation;
        busy = true;
        if (!ownsRecovery()) { finish("Native transport resumed", token); return; }
        diagnostic = "Testing configured routes";
        IcecoreLabDiagnostics.route("recovery");
        XrayController controller = XrayController.getInstance();
        if (IcecoreConfig.enabled(AUTO_XRAY) && XrayController.isSupported() && !controller.isBusy()) {
            controller.probeForIcecore(account, success -> {
                if (!valid(token)) return;
                String best = success ? bestNode(controller.getSnapshot()) : "";
                if (best.isEmpty()) { fallback(token); return; }
                attemptedNodes.add(best);
                controller.activateForIcecore(best, () -> valid(token), activated -> {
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
            if (attemptedNodes.contains(id)) continue;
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
            attemptedProxies.add(healthKey(proxy));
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
        recovery.finished(SystemClock.elapsedRealtime());
        handler.removeCallbacks(recover);
        if (!anyConnected()) {
            long delay = recovery.delay(SystemClock.elapsedRealtime());
            if (delay >= 0) handler.postDelayed(recover, delay);
        }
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
            if (mtprotoOnly && attemptedProxies.contains(healthKey(proxy))) continue;
            candidates.add(proxy);
            if (candidates.size() >= 8) break;
        }
        probe(candidates, 0, null, generation, callback);
    }

    private void probe(ArrayList<SharedConfig.ProxyInfo> candidates, int index, SharedConfig.ProxyInfo best, int token, ProxyCallback callback) {
        if (token != generation || index >= candidates.size()) { if (callback != null) callback.done(best); return; }
        SharedConfig.ProxyInfo proxy = candidates.get(index);
        org.icegram.messenger.xray.XrayCheckBudget.Lease lease = org.icegram.messenger.xray.XrayCheckBudget.acquire();
        if (lease == null) { if (callback != null) callback.done(best); return; }
        nativeProbeActive = true;
        long started = SystemClock.elapsedRealtime();
        boolean[] completed = {false};
        Runnable timeout = () -> {
            completed[0] = true;
            if (token != generation) return;
            record(proxy, -1);
            diagnostic = "Telegram proxy handshake timed out";
            if (callback != null) callback.done(best);
        };
        handler.postDelayed(timeout, 10_000);
        try {
            ConnectionsManager.getInstance(activeAccount()).checkProxy(proxy.settings, ping -> {
                lease.close();
                handler.post(() -> {
                nativeProbeActive = false;
                if (completed[0]) return;
                completed[0] = true;
                handler.removeCallbacks(timeout);
                if (token != generation) return;
                long duration = ping < 0 ? -1 : Math.max(1, SystemClock.elapsedRealtime() - started);
                record(proxy, duration);
                SharedConfig.ProxyInfo next = duration >= 0 && (best == null || proxy.ping < best.ping) ? proxy : best;
                probe(candidates, index + 1, next, token, callback);
                });
            });
        } catch (Exception ignored) {
            lease.close();
            nativeProbeActive = false;
            handler.removeCallbacks(timeout);
            completed[0] = true;
            record(proxy, -1);
            if (callback != null) callback.done(best);
        }
    }

    private void record(SharedConfig.ProxyInfo proxy, long duration) {
        String key = healthKey(proxy);
        IcecoreProxyHealth result = health.get(key);
        if (result == null) { result = new IcecoreProxyHealth(); health.put(key, result); }
        result.record(System.currentTimeMillis(), duration);
        saveHealth();
        proxy.available = duration >= 0;
        proxy.ping = Math.max(0, duration);
        proxy.availableCheckTime = SystemClock.elapsedRealtime();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyCheckDone, proxy);
    }

    public void clearHealth() { health.clear(); }

    private void captureRoute() {
        SharedConfig.ProxyInfo proxy = ProxyController.getInstance().getCurrentProxy();
        observedSettings = proxy == null ? null : proxy.settings;
        observedEnabled = ProxyController.getInstance().isProxyEnabled();
    }

    private String healthKey(SharedConfig.ProxyInfo proxy) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(proxy.settings.getLink().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder();
            for (byte value : digest) key.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return key.toString();
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException("SHA-256 unavailable"); }
    }

    private void loadHealth() {
        try {
            JSONObject stored = new JSONObject(IcecoreConfig.preferences().getString("proxyHealth", "{}"));
            java.util.Iterator<String> keys = stored.keys();
            while (keys.hasNext() && health.size() < 256) {
                String key = keys.next();
                if (!key.matches("[0-9a-f]{64}")) continue;
                JSONObject row = stored.optJSONObject(key);
                if (row == null) continue;
                IcecoreProxyHealth value = new IcecoreProxyHealth();
                value.checkedAt = Math.max(0, row.optLong("checkedAt"));
                value.elapsed = row.optLong("elapsed", -1);
                value.successes = Math.max(0, Math.min(32, row.optInt("successes")));
                value.failures = Math.max(0, Math.min(32, row.optInt("failures")));
                value.available = row.optBoolean("available");
                health.put(key, value);
            }
        } catch (Exception ignored) { health.clear(); }
    }

    private void saveHealth() {
        try {
            JSONObject stored = new JSONObject();
            for (Map.Entry<String, IcecoreProxyHealth> entry : health.entrySet()) {
                IcecoreProxyHealth value = entry.getValue();
                if (value.status(System.currentTimeMillis()) == IcecoreProxyHealth.Status.UNKNOWN) continue;
                if (stored.length() >= 256) break;
                stored.put(entry.getKey(), new JSONObject().put("checkedAt", value.checkedAt).put("elapsed", value.elapsed)
                        .put("successes", value.successes).put("failures", value.failures).put("available", value.available));
            }
            IcecoreConfig.preferences().edit().putString("proxyHealth", stored.toString()).apply();
        } catch (Exception ignored) {}
    }

    public JSONArray healthSnapshot() {
        JSONArray rows = new JSONArray();
        for (SharedConfig.ProxyInfo proxy : ProxyController.getInstance().getProxyList()) {
            if (proxy.xray) continue;
            String key = healthKey(proxy);
            IcecoreProxyHealth value = health.get(key);
            try {
                rows.put(new JSONObject().put("id", key.substring(0, 8)).put("status", value == null ? "UNKNOWN" : value.status(System.currentTimeMillis()).name())
                        .put("checkedAt", value == null ? 0 : value.checkedAt).put("elapsed", value == null ? -1 : value.elapsed));
            } catch (Exception ignored) {}
            if (rows.length() >= 32) break;
        }
        return rows;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) IcecoreLabDiagnostics.route("changed");
        if (id == NotificationCenter.proxySettingsChanged) {
            SharedConfig.ProxyInfo proxy = ProxyController.getInstance().getCurrentProxy();
            ProxySettings settings = proxy == null ? null : proxy.settings;
            boolean enabled = ProxyController.getInstance().isProxyEnabled();
            if (enabled != observedEnabled || !java.util.Objects.equals(settings, observedSettings)) {
                captureRoute();
                if (!applying && !XrayController.getInstance().isIcecoreApplying()) manualChoice();
            }
            return;
        }
        if (UserConfig.getInstance(account).isClientActivated()
                && ConnectionsManager.getInstance(account).getConnectionState() == ConnectionsManager.ConnectionStateConnected) {
            if (IcecoreConfig.enabled(CHECK_CONNECTION)) connectedAt[account] = System.currentTimeMillis();
            if (IcecoreConfig.enabled(REMEMBER_ROUTE) && XrayController.isEndpoint(ProxyController.getInstance().getCurrentProxy() == null ? null : ProxyController.getInstance().getCurrentProxy().settings)) {
                IcecoreConfig.preferences().edit().putString("lastWorkingXray", XrayController.getInstance().getSelectedId()).apply();
            }
        }
        observe();
    }
}

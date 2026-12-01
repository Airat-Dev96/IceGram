import android.os.Handler;
import android.os.SystemClock;
import com.exteragram.messenger.proxy.ProxyController;
import org.icegram.messenger.icecore.*;
import org.icegram.messenger.xray.XrayController;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.*;
import org.telegram.tgnet.*;
import org.telegram.utils.proxy.ProxySettings;
import java.util.*;
import static org.icegram.messenger.icecore.IcecoreConfig.Option.*;

public final class IcecoreJvmTest {
    private static int assertions;
    private static void check(boolean value, String label) {
        assertions++;
        if (!value) throw new AssertionError(label);
    }

    private static void reset() {
        IcecoreConfig.reset();
        Handler.clear();
        Utilities.stageQueue.drain();
        ProxyController proxies = ProxyController.getInstance();
        proxies.list.clear(); proxies.current = null; proxies.enabled = false;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig.getInstance(account).active = account == 0;
            ConnectionsManager.getInstance(account).state = 1;
        }
        UserConfig.selectedAccount = 0;
        ApplicationLoader.online = true;
        ConnectionsManager.checks = 0; ConnectionsManager.maxActive = 0;
        ConnectionsManager.results.clear(); ConnectionsManager.hold = false;
        XrayController xray = XrayController.getInstance();
        xray.snapshot = new JSONObject(); xray.probes = 0; xray.activations = 0;
        xray.probeSuccess = true; xray.activateSuccess = true; xray.defer = false;
    }

    private static void changed(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.didUpdateConnectionState);
    }

    private static SharedConfig.ProxyInfo proxy(String id, long ping) {
        SharedConfig.ProxyInfo proxy = new SharedConfig.ProxyInfo(new ProxySettings(id, ProxySettings.Type.MTPROTO));
        ProxyController.getInstance().list.add(proxy);
        ConnectionsManager.results.put(id, ping);
        return proxy;
    }

    private static void node() throws Exception {
        XrayController.getInstance().snapshot.put("nodes", new JSONArray().put(new JSONObject()
                .put("id", "working-node").put("ping", 20).put("checkedAt", System.currentTimeMillis()).put("service", false)));
    }

    private static void config() throws Exception {
        reset();
        ApplicationLoader.applicationContext.getSharedPreferences("telegram", 0).edit().putString("sentinel", "keep").apply();
        for (IcecoreConfig.Option option : IcecoreConfig.Option.values()) {
            check(!IcecoreConfig.enabled(option), "default off " + option);
            IcecoreConfig.set(option, true);
            check(IcecoreConfig.preferences().getBoolean(option.name(), false), "stored " + option);
            java.lang.reflect.Field selected = IcecoreConfig.class.getDeclaredField("selected");
            selected.setAccessible(true); selected.set(null, null);
            check(IcecoreConfig.enabled(option), "reload " + option);
            IcecoreConfig.set(option, false);
            check(!IcecoreConfig.enabled(option), "independently disabled " + option);
        }
        IcecoreConfig.reset();
        check("keep".equals(ApplicationLoader.applicationContext.getSharedPreferences("telegram", 0).getString("sentinel", "")), "reset isolated from Telegram");
        Handler.clear();
    }

    private static void queue() {
        IcecoreQueue queue = new IcecoreQueue();
        List<String> order = new ArrayList<>();
        queue.add(5, null, () -> order.add("history"));
        queue.add(3, "0:peer", () -> order.add("media"));
        queue.add(0, "0:peer", () -> order.add("text-after-media"));
        queue.add(0, "1:peer", () -> order.add("other-account"));
        queue.add(1, null, () -> order.add("reaction"));
        Runnable action;
        while ((action = queue.poll()) != null) action.run();
        check(order.equals(Arrays.asList("other-account", "reaction", "media", "text-after-media", "history")), "priority and per-chat/account FIFO");
        check(queue.poll() == null, "no replay from drained queue");
        check(IcecoreQueue.priority("TL_messages_sendMessage", true, true) == 0, "text priority");
        check(IcecoreQueue.priority("TL_messages_sendReaction", true, true) == 1, "reaction priority");
        check(IcecoreQueue.priority("TL_upload_saveFilePart", true, true) == 2, "send support priority");
        check(IcecoreQueue.priority("TL_upload_getFile", true, true) == 4, "downloads cannot outrank media");
        check(IcecoreQueue.priority("TL_messages_sendEncryptedFile", true, true) == 3, "encrypted media priority");
        check(IcecoreQueue.priority("TL_messages_getHistory", true, true) == 5, "history last");
        for (int index = 0; index < 1000; index++) queue.add(index % 6, "peer", () -> order.add("once"));
        while ((action = queue.poll()) != null) action.run();
        check(Collections.frequency(order, "once") == 1000, "all queued tasks execute exactly once");
        reset(); IcecoreConfig.set(PRIORITY_SEND, true); IcecoreConfig.set(OPTIMIZED_QUEUE, true);
        order.clear();
        TLRPC.TL_messages_sendMessage text = new TLRPC.TL_messages_sendMessage(); text.peer = new TLRPC.InputPeer(); text.peer.user_id = 42;
        IcecoreMessaging.dispatch(0, 1, new TLRPC.TL_messages_getHistory(), () -> order.add("history"));
        IcecoreMessaging.dispatch(0, 2, text, () -> order.add("text"));
        Utilities.stageQueue.drain();
        check(order.equals(Arrays.asList("text", "history")), "production dispatch sends while history queued");
        order.clear();
        TLRPC.TL_messages_sendMedia media = new TLRPC.TL_messages_sendMedia(); media.peer = text.peer;
        IcecoreMessaging.dispatch(0, 3, media, () -> order.add("media"));
        IcecoreConfig.set(PRIORITY_SEND, false); IcecoreConfig.set(OPTIMIZED_QUEUE, false);
        IcecoreMessaging.dispatch(0, 2, text, () -> order.add("text")); Utilities.stageQueue.drain();
        check(order.equals(Arrays.asList("media", "text")), "toggle does not bypass pending FIFO");
        check(IcecoreMessaging.pendingTasks() == 0, "dispatch recovers empty queue");
        IcecoreConfig.set(PRIORITY_SEND, true);
        IcecoreMessaging.dispatch(0, 10, text, () -> order.add("cancelled"));
        check(IcecoreMessaging.cancel(0, 10), "cancel queued request before native enqueue");
        IcecoreMessaging.dispatch(0, 11, text, () -> order.add("closed-chat"));
        IcecoreMessaging.bind(0, 11, 7);
        IcecoreMessaging.dispatch(1, 11, text, () -> order.add("other-account-guid"));
        IcecoreMessaging.bind(1, 11, 7);
        IcecoreMessaging.cancelGuid(0, 7);
        IcecoreMessaging.dispatch(2, 12, text, () -> order.add("logged-out"));
        IcecoreMessaging.cancelAccount(2);
        Utilities.stageQueue.drain();
        check(!order.contains("cancelled") && !order.contains("closed-chat") && !order.contains("logged-out"), "cancel, chat-close and account cleanup retained");
        check(order.contains("other-account-guid"), "GUID cancellation account isolated");
    }

    private static void recovery() {
        IcecoreRecovery policy = new IcecoreRecovery(); policy.disconnected(1000);
        check(!policy.begin(12999, true, false), "brief failure held");
        check(!policy.begin(13000, false, false), "offline cannot probe");
        check(!policy.begin(13000, true, true), "working account preserved");
        check(policy.begin(13000, true, false), "sustained failure begins");
        check(!policy.begin(14000, true, false), "cooldown");
        check(policy.delay(14000) == 59000, "remaining cooldown scheduled");
        check(policy.begin(73000, true, false), "second attempt");
        check(policy.begin(133000, true, false), "third attempt");
        check(!policy.begin(193000, true, false) && policy.delay(193000) < 0, "no switching loop");
        policy.settingsChanged(); policy.manualChoice();
        check(!policy.begin(999999, true, false), "manual choice authoritative");
        policy.settingsChanged(); policy.connected(); policy.disconnected(300000);
        check(policy.begin(312000, true, false), "stable connection resets episode");
        policy.finished(402000);
        check(!policy.begin(402001, true, false) && policy.delay(402001) == 59999, "cooldown begins after long probe completes");
    }

    private static void routes() throws Exception {
        reset(); IcecoreConfig.set(AUTO_XRAY, true); node();
        ConnectionsManager.getInstance(0).state = ConnectionsManager.ConnectionStateConnected;
        changed(0); Handler.advance(12000);
        check(XrayController.getInstance().probes == 0, "current working route never probed or replaced");
        ConnectionsManager.getInstance(0).state = ConnectionsManager.ConnectionStateUpdating;
        changed(0); Handler.advance(12000);
        check(XrayController.getInstance().probes == 0, "connected transport syncing history is working route");
        ConnectionsManager.getInstance(0).state = 1; changed(0); Handler.advance(11999);
        check(XrayController.getInstance().activations == 0, "sustained failure delay enforced");
        Handler.advance(1);
        check(XrayController.getInstance().activations == 1 && XrayController.getInstance().account == 0, "real recovery selects tested Xray with correct account");
        check(!IcecoreConnectivity.getInstance().diagnostic().contains("Manual"), "automatic Xray broadcasts not manual");
        Handler.advance(59000); check(XrayController.getInstance().activations == 1, "native cooldown prevents churn");
        reset(); IcecoreConfig.set(AUTO_XRAY, true); IcecoreConfig.set(AUTO_MTPROTO, true); node();
        SharedConfig.ProxyInfo reserve = proxy("reserve", 20);
        changed(0); Handler.advance(12000);
        check(XrayController.isEndpoint(ProxyController.getInstance().current.settings), "Xray attempted before reserve");
        Handler.advance(60000);
        check(ProxyController.getInstance().current == reserve, "failed selected Xray not repeatedly selected; MTProto reserve used");
        reset(); IcecoreConfig.set(AUTO_XRAY, true); IcecoreConfig.set(AUTO_MTPROTO, true);
        SharedConfig.ProxyInfo working = proxy("working-proxy", 30); proxy("dead-proxy", -1);
        changed(0); Handler.advance(12000);
        check(ProxyController.getInstance().current == working, "all Xray failures fall back to working MTProto");
        check(ConnectionsManager.maxActive == 1, "bounded sequential proxy checks");
        check(!IcecoreConfig.preferences().getString("proxyHealth", "").contains("test-password"), "health storage no credentials");
        check(!IcecoreConfig.preferences().getString("proxyHealth", "").contains("working-proxy"), "health storage no address");
        check(IcecoreConnectivity.getInstance().healthSnapshot().length() == 2, "native proxy result snapshot");
        int checked = ConnectionsManager.checks;
        IcecoreConnectivity.getInstance().checkNow(); Handler.advance(0);
        check(ConnectionsManager.checks == checked, "frequency limited");
        reset(); IcecoreConfig.set(AUTO_MTPROTO, true); proxy("bad", -1); changed(0); Handler.advance(300000);
        check(ConnectionsManager.checks == 3, "all failed routes exhaust three attempts");
        reset(); IcecoreConfig.set(AUTO_XRAY, true); node(); XrayController.getInstance().defer = true;
        changed(0); Handler.advance(12000);
        IcecoreConnectivity.getInstance().manualChoice(); IcecoreConfig.set(HIDE_GIFT_CARDS, true);
        XrayController.getInstance().pending.run(); Handler.advance(300000);
        check(XrayController.getInstance().activations == 0, "manual override during async activation and unrelated UI change");
        reset(); IcecoreConfig.set(AUTO_XRAY, true); node(); XrayController.getInstance().defer = true;
        changed(0); Handler.advance(12000);
        ConnectionsManager.getInstance(0).state = ConnectionsManager.ConnectionStateConnected; changed(0);
        ConnectionsManager.getInstance(0).state = 1; changed(0);
        XrayController.getInstance().pending.run(); Handler.advance(0);
        check(XrayController.getInstance().activations == 0, "connected episode invalidates old asynchronous activation before a new brief drop");
        reset(); IcecoreConfig.set(AUTO_XRAY, true); UserConfig.getInstance(1).active = true;
        ConnectionsManager.getInstance(1).state = ConnectionsManager.ConnectionStateConnected;
        changed(0); Handler.advance(300000); check(XrayController.getInstance().probes == 0, "multi-account global route stays stable");
        ConnectionsManager.getInstance(1).state = 1; UserConfig.selectedAccount = 1; node(); changed(1); Handler.advance(12000);
        check(XrayController.getInstance().account == 1, "selected active account used for probe");
        reset(); IcecoreConfig.set(AUTO_MTPROTO, true); proxy("slow", 20); ConnectionsManager.hold = true;
        changed(0); Handler.advance(22000);
        check(IcecoreConnectivity.getInstance().busy(), "native timeout retains active check until callback");
        IcecoreConnectivity.getInstance().checkNow(); check(ConnectionsManager.checks == 1, "no overlapping uncancellable native probe");
        ConnectionsManager.held.remove(0).done(10); Handler.advance(0);
        check(ProxyController.getInstance().current == null, "late timed-out result never selects route");
        ConnectionsManager.hold = false;
    }

    private static void healthAndDirect() throws Exception {
        IcecoreProxyHealth health = new IcecoreProxyHealth();
        check(health.status(1000) == IcecoreProxyHealth.Status.UNKNOWN, "unmeasured unknown");
        health.record(1000, 20); check(health.status(1000) == IcecoreProxyHealth.Status.WORKING, "handshake working");
        long working = health.rank(1000); health.record(1000, -1);
        check(health.status(1000) == IcecoreProxyHealth.Status.UNAVAILABLE && working < health.rank(1000), "unavailable last");
        health.record(1000, 25); check(health.status(1000) == IcecoreProxyHealth.Status.UNSTABLE, "history stability");
        check(health.status(2000000) == IcecoreProxyHealth.Status.UNKNOWN, "stale unknown");
        check(health.status(999) == IcecoreProxyHealth.Status.UNKNOWN, "clock reversal unknown");
        android.content.Context context = new android.content.Context(); android.net.Network vpn = new android.net.Network(); vpn.capabilities.vpn = true;
        android.net.Network direct = new android.net.Network(); context.networks.available = new android.net.Network[]{vpn, direct};
        check(IcecoreDirectNetwork.find(context) == direct, "VPN excluded, direct network selected");
        IcecoreDirectNetwork.open(direct, new java.net.URL("https://subscription.invalid"));
        check(direct.opened == 1 && vpn.opened == 0, "socket and DNS network bound");
        direct.lockdown = true;
        try { IcecoreDirectNetwork.open(direct, new java.net.URL("https://subscription.invalid")); throw new AssertionError("lockdown bypass"); }
        catch (java.io.IOException expected) { check(vpn.opened == 0, "lockdown cannot fallback through VPN"); }
        context.networks.available = new android.net.Network[]{vpn};
        try { IcecoreDirectNetwork.find(context); throw new AssertionError("direct unavailable"); }
        catch (java.io.IOException expected) { check(true, "no direct network fails closed"); }
    }

    private static void uiAndLifecycle() {
        reset();
        MessageObject message = new MessageObject();
        check(IcecoreUi.forwardDate(message) == null, "forward date default off");
        IcecoreConfig.set(FORWARD_DATE, true); check(IcecoreUi.forwardDate(message) == null, "no fwd_from");
        message.messageOwner.fwd_from = new TLRPC.Forward(); message.messageOwner.fwd_from.date = 1796056955;
        String date = IcecoreUi.forwardDate(message);
        check(date.startsWith("↪ ") && date.matches(".*:[0-9]{2}:[0-9]{2}.*"), "localized original seconds");
        check(message.messageOwner.fwd_from.date == 1796056955, "TL date unchanged");
        check(IcecoreForwardDate.format(0, Locale.US, TimeZone.getTimeZone("UTC")) == null, "invalid original date absent");
        check(!IcecoreForwardDate.format(1796056955, Locale.US, TimeZone.getTimeZone("UTC")).equals(IcecoreForwardDate.format(1796056955, Locale.US, TimeZone.getTimeZone("GMT+05:00"))), "local timezone applied");
        message.messageOwner.fwd_from = null; check(IcecoreUi.forwardDate(message) == null, "cell rebind clears absent forward");
        for (IcecoreConfig.Option option : Arrays.asList(HIDE_GIFT_CARDS, HIDE_TRANSFER_CARDS, HIDE_GIVEAWAY_CARDS, HIDE_SPONSORED, HIDE_COMMUNITY_CARDS)) {
            MessageObject card = new MessageObject();
            if (option == HIDE_GIFT_CARDS) card.messageOwner.action = new TLRPC.TL_messageActionGiftPremium();
            if (option == HIDE_TRANSFER_CARDS) card.messageOwner.action = new TLRPC.TL_messageActionPaymentSent();
            if (option == HIDE_GIVEAWAY_CARDS) card.type = MessageObject.TYPE_GIVEAWAY;
            if (option == HIDE_SPONSORED) card.sponsored = true;
            if (option == HIDE_COMMUNITY_CARDS) card.type = MessageObject.TYPE_COMMUNITY_CHANGED;
            IcecoreConfig.set(option, true); check(IcecoreUi.hideCard(card), "native card hidden " + option);
            IcecoreConfig.set(option, false); check(!IcecoreUi.hideCard(card), "native card restored " + option);
        }
        IcecoreConfig.set(HIDE_PREMIUM_ROW, true); check(IcecoreUi.hideText("TelegramPremium"), "localized native menu title");
        check(!IcecoreUi.hideText("DeleteAccount"), "required/unrelated menus retained");
        TLRPC.Document free = new TLRPC.Document(); free.free = true; TLRPC.Document paid = new TLRPC.Document(); paid.premium = true;
        ArrayList<TLRPC.Document> documents = new ArrayList<>(Arrays.asList(free, paid));
        IcecoreConfig.set(HIDE_PREMIUM_STICKERS, true); check(IcecoreUi.filterStickers(documents).size() == 1 && documents.size() == 2, "sticker filter copied not canonical");
        check(!IcecoreUi.premiumEmoji(0, "animated_404"), "unknown emoji not declared premium");
        IcecoreEngine.initialize(); IcecoreEngine engine = IcecoreEngine.getInstance();
        IcecoreConfig.set(LIGHT_BACKGROUND, true); check(IcecoreEngine.deferOptionalWork(), "background optional work deferred");
        android.app.Activity activity = new android.app.Activity(); engine.onActivityStarted(activity);
        check(!IcecoreEngine.deferOptionalWork(), "foreground restores load");
        IcecoreConfig.set(ADAPTIVE_MEMORY, true); engine.onTrimMemory(80);
        check(ImageLoader.clears == 0, "foreground images retained on memory callback");
        Handler.advance(15000); check(engine.state() == IcecoreEngine.State.FOREGROUND, "memory pressure state recovers");
        engine.onActivityStopped(activity); engine.onTrimMemory(20);
        check(ImageLoader.clears == 0, "UI hidden alone is not memory pressure");
        engine.onTrimMemory(80); check(ImageLoader.clears == 1, "background low memory releases cache");
        Handler.advance(30000); check(engine.state() == IcecoreEngine.State.IDLE, "idle lifecycle");
        IcecoreConfig.set(FAST_RETURN, true); engine.onActivityStarted(activity);
        check(engine.state() == IcecoreEngine.State.RETURNING, "fast return grace");
        Handler.advance(700); check(engine.state() == IcecoreEngine.State.FOREGROUND, "return grace ends");
    }

    public static void main(String[] args) throws Exception {
        IcecoreConnectivity.getInstance().initialize();
        config(); queue(); recovery(); routes(); healthAndDirect(); uiAndLifecycle(); lab();
        System.out.println("PASS: " + assertions + " ICECORE assertions against production Java (Android/transport doubles; not device tests)");
    }

    private static void lab() throws Exception {
        reset();
        for (IcecoreLabConfig.Flag flag : IcecoreLabConfig.Flag.values()) {
            check(!IcecoreLabConfig.enabled(flag), "lab default off " + flag);
            IcecoreLabConfig.set(flag, true);
            check(IcecoreConfig.preferences().getBoolean(flag.key(), false), "lab persisted " + flag);
            IcecoreLabConfig.reload();
            check(IcecoreLabConfig.enabled(flag), "lab reload " + flag);
            IcecoreLabConfig.reset(flag);
            check(!IcecoreLabConfig.enabled(flag), "lab reset default " + flag);
        }
        IcecoreLabDiagnostics.route("manual");
        check(IcecoreLabDiagnostics.routes().isEmpty(), "disabled journal records nothing");
        IcecoreLabConfig.set(IcecoreLabConfig.Flag.ROUTE_JOURNAL, true);
        for (int index = 0; index < 80; index++) IcecoreLabDiagnostics.route("changed");
        check(IcecoreLabDiagnostics.routes().size() == 30, "route memory bounded");
        IcecoreLabDiagnostics.route("https://secret.invalid/token");
        check(IcecoreLabDiagnostics.routes().stream().noneMatch(event -> event.contains("secret")), "route journal rejects secrets");
        IcecoreLabConfig.set(IcecoreLabConfig.Flag.MEMORY_SAMPLES, true);
        for (int index = 0; index < 80; index++) IcecoreLabDiagnostics.sampleMemory(index);
        long[] samples = IcecoreLabDiagnostics.sampleMemory(80);
        check(samples[0] == 30 && samples[1] == 51 && samples[2] == 80, "memory bounded with real min max");
        IcecoreLabConfig.set(IcecoreLabConfig.Flag.CACHE_LOOKUPS, true);
        IcecoreLabDiagnostics.cacheLookup(true); IcecoreLabDiagnostics.cacheLookup(false);
        check(Arrays.equals(IcecoreLabDiagnostics.cache(), new long[]{1, 1}), "cache counters work");
        IcecoreLabConfig.set(IcecoreLabConfig.Flag.MESSAGE_METRICS, true);
        IcecoreLabDiagnostics.dispatched(); IcecoreLabDiagnostics.executed(); IcecoreLabDiagnostics.cancelled();
        check(Arrays.equals(IcecoreLabDiagnostics.messages(), new long[]{1, 1, 1}), "queue counters work");
        IcecoreLabConfig.reset(IcecoreLabConfig.Flag.ROUTE_JOURNAL);
        check(IcecoreLabDiagnostics.routes().isEmpty(), "flag reset clears its samples");
        check(IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.CACHE_LOOKUPS) && IcecoreLabDiagnostics.cache()[0] == 1,
                "flag reset does not affect other flag or samples");
        ApplicationLoader.applicationContext.getSharedPreferences("icegram", 0).edit().putBoolean("ayugram_message_history", true).apply();
        IcecoreConfig.reset();
        check(ApplicationLoader.applicationContext.getSharedPreferences("icegram", 0).getBoolean("ayugram_message_history", false), "core reset preserves local history setting");
        for (IcecoreLabConfig.Flag flag : IcecoreLabConfig.Flag.values()) check(!IcecoreLabConfig.enabled(flag), "core reset includes lab " + flag);
    }
}

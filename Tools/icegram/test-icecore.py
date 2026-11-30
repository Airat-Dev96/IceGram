"""Execute production ICECORE policies with deterministic Android/transport doubles."""
import hashlib
import re
import subprocess
import tempfile
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
CORE = JAVA / "org/icegram/messenger/icecore"
STUBS = {
    "android/content/SharedPreferences.java": """package android.content;
public interface SharedPreferences {
 boolean getBoolean(String key, boolean fallback); long getLong(String key, long fallback); String getString(String key, String fallback); Editor edit();
 interface Editor { Editor putBoolean(String key, boolean value); Editor putLong(String key, long value); Editor putString(String key, String value); Editor clear(); void apply(); }
}""",
    "android/content/Context.java": """package android.content;
public class Context {
 public static final int MODE_PRIVATE=0; public static final String CONNECTIVITY_SERVICE="connectivity";
 public static final java.util.Map<String,Memory> stores=new java.util.HashMap<>();
 public final android.net.ConnectivityManager networks=new android.net.ConnectivityManager();
 public Object getSystemService(String name) { return networks; }
 public SharedPreferences getSharedPreferences(String name,int mode) { return stores.computeIfAbsent(name,key->new Memory()); }
 public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
 public String getPackageName() { return "org.icegram.messenger"; }
 public static class Memory implements SharedPreferences,SharedPreferences.Editor {
  public final java.util.Map<String,Object> data=new java.util.HashMap<>();
  public boolean getBoolean(String key,boolean fallback) { return (boolean)data.getOrDefault(key,fallback); }
  public long getLong(String key,long fallback) { return (long)data.getOrDefault(key,fallback); }
  public String getString(String key,String fallback) { return (String)data.getOrDefault(key,fallback); }
  public SharedPreferences.Editor edit() { return this; }
  public SharedPreferences.Editor putBoolean(String key,boolean value) { data.put(key,value); return this; }
  public SharedPreferences.Editor putLong(String key,long value) { data.put(key,value); return this; }
  public SharedPreferences.Editor putString(String key,String value) { data.put(key,value); return this; }
  public SharedPreferences.Editor clear() { data.clear(); return this; } public void apply() {}
 }
}""",
    "android/content/res/Resources.java": """package android.content.res;
public class Resources { public int getIdentifier(String name,String type,String app) { return name.hashCode() & 0x7fffffff; } }""",
    "android/content/res/Configuration.java": "package android.content.res; public class Configuration {}",
    "android/content/ComponentCallbacks2.java": """package android.content;
public interface ComponentCallbacks2 { int TRIM_MEMORY_RUNNING_LOW=10,TRIM_MEMORY_UI_HIDDEN=20,TRIM_MEMORY_COMPLETE=80; void onTrimMemory(int level); void onLowMemory(); void onConfigurationChanged(android.content.res.Configuration config); }""",
    "android/app/Activity.java": "package android.app; public class Activity {}",
    "android/app/Application.java": """package android.app;
public class Application extends android.content.Context {
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {} public void registerComponentCallbacks(android.content.ComponentCallbacks2 callback) {}
 public interface ActivityLifecycleCallbacks { void onActivityStarted(Activity activity); void onActivityStopped(Activity activity); void onActivityCreated(Activity activity,android.os.Bundle bundle); void onActivityResumed(Activity activity); void onActivityPaused(Activity activity); void onActivitySaveInstanceState(Activity activity,android.os.Bundle bundle); void onActivityDestroyed(Activity activity); }
}""",
    "android/os/Bundle.java": "package android.os; public class Bundle {}",
    "android/os/Looper.java": "package android.os; public class Looper { public static Looper getMainLooper() { return new Looper(); } }",
    "android/os/SystemClock.java": "package android.os; public class SystemClock { public static long now=1000000; public static long elapsedRealtime() { return now; } }",
    "android/os/Handler.java": """package android.os;
public class Handler {
 private static class Task { long when; Runnable action; Task(long when,Runnable action) { this.when=when; this.action=action; } }
 private static final java.util.List<Task> tasks=new java.util.ArrayList<>();
 public Handler(Looper looper) {} public void post(Runnable action) { postDelayed(action,0); }
 public void postDelayed(Runnable action,long delay) { tasks.add(new Task(SystemClock.now+delay,action)); }
 public void removeCallbacks(Runnable action) { tasks.removeIf(task->task.action==action); }
 public static void advance(long duration) {
  long target=SystemClock.now+duration; int budget=10000;
  while(true) { Task first=null; for(Task task:tasks) if(task.when<=target && (first==null||task.when<first.when)) first=task;
   if(first==null) break; if(--budget==0) throw new AssertionError("Unbounded handler loop"); tasks.remove(first); SystemClock.now=first.when; first.action.run(); }
  SystemClock.now=target;
 }
 public static void clear() { tasks.clear(); }
}""",
    "android/net/NetworkCapabilities.java": """package android.net;
public class NetworkCapabilities {
 public static final int TRANSPORT_VPN=4,NET_CAPABILITY_NOT_VPN=15,NET_CAPABILITY_INTERNET=12,NET_CAPABILITY_VALIDATED=16;
 public boolean vpn,validated=true,internet=true,notVpn=true;
 public boolean hasTransport(int value) { return vpn; }
 public boolean hasCapability(int value) { return value==15?notVpn:value==12?internet:validated; }
}""",
    "android/net/Network.java": """package android.net;
public class Network {
 public final NetworkCapabilities capabilities=new NetworkCapabilities(); public boolean lockdown; public int opened;
 public java.net.URLConnection openConnection(java.net.URL url) throws java.io.IOException { opened++; if(lockdown) throw new java.io.IOException("OS denied");
  return new java.net.HttpURLConnection(url) { public void connect() {} public void disconnect() {} public boolean usingProxy() { return false; } }; }
}""",
    "android/net/ConnectivityManager.java": """package android.net;
public class ConnectivityManager { public Network[] available=new Network[0]; public Network[] getAllNetworks() { return available; } public NetworkCapabilities getNetworkCapabilities(Network network) { return network.capabilities; } }""",
    "android/text/TextUtils.java": """package android.text;
public class TextUtils { public static boolean isEmpty(CharSequence text) { return text==null||text.length()==0; } public static boolean equals(CharSequence left,CharSequence right) { return java.util.Objects.equals(left==null?null:left.toString(),right==null?null:right.toString()); } }""",
    "org/telegram/messenger/ApplicationLoader.java": """package org.telegram.messenger;
public class ApplicationLoader { public static android.app.Application applicationContext=new android.app.Application(); public static boolean online=true; public static boolean isNetworkOnline() { return online; } }""",
    "org/telegram/messenger/UserConfig.java": """package org.telegram.messenger;
public class UserConfig { public static final int MAX_ACCOUNT_COUNT=3; public static int selectedAccount; private static final UserConfig[] accounts={new UserConfig(),new UserConfig(),new UserConfig()}; public boolean active; public static UserConfig getInstance(int account) { return accounts[account]; } public boolean isClientActivated() { return active; } }""",
    "org/telegram/messenger/NotificationCenter.java": """package org.telegram.messenger;
public class NotificationCenter {
 public static final int proxySettingsChanged=1,didUpdateConnectionState=2,updateInterfaces=3,dialogsNeedReload=4,proxyCheckDone=5;
 public interface NotificationCenterDelegate { void didReceivedNotification(int id,int account,Object...args); }
 private final java.util.List<NotificationCenterDelegate> observers=new java.util.ArrayList<>(); private int account;
 private static final NotificationCenter global=new NotificationCenter(); private static final NotificationCenter[] accounts={new NotificationCenter(),new NotificationCenter(),new NotificationCenter()};
 public static NotificationCenter getGlobalInstance() { return global; } public static NotificationCenter getInstance(int account) { accounts[account].account=account; return accounts[account]; }
 public void addObserver(NotificationCenterDelegate observer,int id) { if(!observers.contains(observer)) observers.add(observer); }
 public void postNotificationName(int id,Object...args) { for(NotificationCenterDelegate observer:new java.util.ArrayList<>(observers)) observer.didReceivedNotification(id,account,args); }
}""",
    "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger;
public class MessagesController { public static android.content.SharedPreferences getGlobalMainSettings() { return ApplicationLoader.applicationContext.getSharedPreferences("telegram",0); } }""",
    "org/telegram/utils/proxy/ProxySettings.java": """package org.telegram.utils.proxy;
public class ProxySettings {
 public enum Type { MTPROTO,SOCKS5,WEB } public final String address; public final Type type;
 public ProxySettings(String address,Type type) { this.address=address; this.type=type; } public Type getType() { return type; }
 public boolean isValid() { return !address.isEmpty(); } public String getLink() { return address+"/test-password"; }
 public void toSharedPreferences(android.content.SharedPreferences.Editor editor) { editor.putString("proxy",address); }
}""",
    "org/telegram/messenger/SharedConfig.java": """package org.telegram.messenger;
public class SharedConfig { public static class ProxyInfo { public org.telegram.utils.proxy.ProxySettings settings; public long ping,availableCheckTime; public boolean xray,available; public ProxyInfo(org.telegram.utils.proxy.ProxySettings settings) { this.settings=settings; } } }""",
    "com/exteragram/messenger/proxy/ProxyController.java": """package com.exteragram.messenger.proxy;
public class ProxyController {
 private static final ProxyController instance=new ProxyController(); public static ProxyController getInstance() { return instance; }
 public final java.util.ArrayList<org.telegram.messenger.SharedConfig.ProxyInfo> list=new java.util.ArrayList<>(); public org.telegram.messenger.SharedConfig.ProxyInfo current; public boolean enabled;
 public java.util.ArrayList<org.telegram.messenger.SharedConfig.ProxyInfo> getProxyList() { return list; }
 public org.telegram.messenger.SharedConfig.ProxyInfo getCurrentProxy() { return current; } public void setCurrentProxy(org.telegram.messenger.SharedConfig.ProxyInfo value) { current=value; }
 public boolean isProxyEnabled() { return enabled; }
}""",
    "org/telegram/tgnet/ConnectionsManager.java": """package org.telegram.tgnet;
public class ConnectionsManager {
 public static final int ConnectionStateConnected=3,ConnectionStateUpdating=5; private static final ConnectionsManager[] accounts={new ConnectionsManager(),new ConnectionsManager(),new ConnectionsManager()};
 public interface Callback { void done(long ping); } public static final java.util.List<Callback> held=new java.util.ArrayList<>();
 public static int checks,maxActive,active,resumed,checkedAccount=-1; public static boolean hold;
 public static final java.util.Map<String,Long> results=new java.util.HashMap<>(); public int state=1;
 public static ConnectionsManager getInstance(int account) { return accounts[account]; } public int getConnectionState() { return state; }
 public void resumeNetworkMaybe() { resumed++; }
 public void checkProxy(org.telegram.utils.proxy.ProxySettings settings,Callback callback) {
  for(int index=0;index<accounts.length;index++) if(accounts[index]==this) checkedAccount=index;
  checks++; active++; maxActive=Math.max(maxActive,active);
  Callback wrapped=ping->{ active--; callback.done(ping); }; if(hold) held.add(wrapped); else wrapped.done(results.getOrDefault(settings.address,-1L));
 }
 public static void setProxySettings(boolean enabled,org.telegram.utils.proxy.ProxySettings settings) { com.exteragram.messenger.proxy.ProxyController.getInstance().enabled=enabled; }
}""",
    "org/icegram/messenger/xray/XrayController.java": """package org.icegram.messenger.xray;
public class XrayController {
 public interface Callback { void onComplete(boolean success); } private static final XrayController instance=new XrayController(); public static XrayController getInstance() { return instance; }
 public org.json.JSONObject snapshot=new org.json.JSONObject(); public boolean probeSuccess=true,activateSuccess=true,applying,defer; public Runnable pending; public int probes,activations,account=-1; public String selected="";
 public static boolean isSupported() { return true; } public static boolean isEndpoint(org.telegram.utils.proxy.ProxySettings settings) { return settings!=null&&settings.address.equals("local-xray"); }
 public boolean isBusy() { return false; } public boolean isIcecoreApplying() { return applying; } public boolean hasSubscriptions() { return false; }
 public void refreshSubscriptionsForIcecore(Callback callback) { callback.onComplete(true); } public org.json.JSONObject getSnapshot() { return snapshot; } public String getSelectedId() { return selected; }
 public void probeForIcecore(int account,Callback callback) { probes++; this.account=account; callback.onComplete(probeSuccess); }
 public void activateForIcecore(String id,java.util.function.BooleanSupplier allowed,Callback callback) {
  Runnable action=()->{ if(!allowed.getAsBoolean()) { callback.onComplete(false); return; } activations++;
   if(activateSuccess) { applying=true; selected=id; com.exteragram.messenger.proxy.ProxyController proxies=com.exteragram.messenger.proxy.ProxyController.getInstance();
    proxies.current=new org.telegram.messenger.SharedConfig.ProxyInfo(new org.telegram.utils.proxy.ProxySettings("local-xray",org.telegram.utils.proxy.ProxySettings.Type.SOCKS5)); proxies.current.xray=true; proxies.enabled=true;
    org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(1); applying=false; }
   callback.onComplete(activateSuccess); }; if(defer) pending=action; else action.run();
 }
}""",
    "org/icegram/messenger/xray/XrayVpnController.java": "package org.icegram.messenger.xray; public class XrayVpnController { public static void settingsChanged() {} }",
    "org/telegram/messenger/Utilities.java": """package org.telegram.messenger;
public class Utilities { public static final Dispatch stageQueue=new Dispatch(); public static class Dispatch {
 public final java.util.LinkedList<Runnable> tasks=new java.util.LinkedList<>(); public void postRunnable(Runnable action) { tasks.addLast(action); } public void postToFrontRunnable(Runnable action) { tasks.addFirst(action); }
 public void drain() { int budget=10000; while(!tasks.isEmpty()) { if(--budget==0) throw new AssertionError("unbounded dispatch"); tasks.removeFirst().run(); } }
} }""",
    "org/telegram/tgnet/TLObject.java": "package org.telegram.tgnet; public class TLObject {}",
    "org/telegram/tgnet/TLRPC.java": """package org.telegram.tgnet;
public class TLRPC {
 public static class InputPeer { public long user_id,chat_id,channel_id; }
 public static class TL_messages_sendMessage extends TLObject { public InputPeer peer; public Object reply_to; }
 public static class TL_messages_sendMedia extends TLObject { public InputPeer peer; }
 public static class TL_messages_sendMultiMedia extends TLObject { public InputPeer peer; }
 public static class TL_messages_forwardMessages extends TLObject { public InputPeer to_peer; }
 public static class TL_messages_getHistory extends TLObject {} public static class TL_messages_sendEncrypted extends TLObject {}
 public static class Document { public boolean free,premium; }
 public static class Forward { public int date; } public static class Message { public Object action; public Forward fwd_from; }
 public static class TL_messageActionGiftPremium {} public static class TL_messageActionPaymentSent {}
}""",
    "org/telegram/messenger/MessageObject.java": """package org.telegram.messenger;
public class MessageObject { public static final int TYPE_GIVEAWAY=50,TYPE_GIVEAWAY_RESULTS=51,TYPE_COMMUNITY_CHANGED=37; public int type; public boolean sponsored; public org.telegram.tgnet.TLRPC.Message messageOwner=new org.telegram.tgnet.TLRPC.Message(); public boolean isSponsored() { return sponsored; }
 public static boolean isPremiumSticker(org.telegram.tgnet.TLRPC.Document document) { return document.premium; } public static boolean isFreeEmoji(org.telegram.tgnet.TLRPC.Document document) { return document!=null&&document.free; } }""",
    "org/telegram/messenger/LocaleController.java": """package org.telegram.messenger;
public class LocaleController { public static LocaleController getInstance() { return new LocaleController(); } public java.util.Locale getCurrentLocale() { return java.util.Locale.forLanguageTag("ru"); } public static String getString(String name,int resource) { return name; } }""",
    "org/telegram/ui/Components/AnimatedEmojiDrawable.java": """package org.telegram.ui.Components;
public class AnimatedEmojiDrawable { public static final java.util.Map<Long,org.telegram.tgnet.TLRPC.Document> documents=new java.util.HashMap<>(); public static org.telegram.tgnet.TLRPC.Document findDocument(int account,long id) { return documents.get(id); } }""",
    "org/telegram/messenger/ImageLoader.java": "package org.telegram.messenger; public class ImageLoader { public static int clears; public static ImageLoader getInstance() { return new ImageLoader(); } public void clearMemory() { clears++; } }",
    "org/telegram/ui/Components/ForegroundDetector.java": "package org.telegram.ui.Components; public class ForegroundDetector { public static ForegroundDetector getInstance() { return null; } public boolean isForeground() { return false; } }",
}


def boundaries():
    config = (CORE / "IcecoreConfig.java").read_text()
    options = re.findall(r'^        ([A-Z_]+)\("', config, re.M)
    all_java = "\n".join(path.read_text() for path in (JAVA / "org/telegram").rglob("*.java"))
    consumers = all_java + "\n" + "\n".join(path.read_text() for path in (JAVA / "org/icegram").rglob("*.java") if path.name != "IcecoreConfig.java")
    consumers += "\n".join(path.read_text() for path in (JAVA / "com/exteragram/messenger").rglob("*.java"))
    for option in options:
        assert option in consumers, f"No native consumer: {option}"
    assert 'getBoolean(option.name(), false)' in config
    assert 'getSharedPreferences("icecore"' in config
    for locale in ("values", "values-ru"):
        entries = {entry.get("name") for entry in ET.parse(ROOT / f"TMessagesProj/src/main/res/{locale}/icecore.xml").getroot()}
        for option in options:
            assert "Icecore" + option + "Title" in entries
            assert "Icecore" + option + "Info" in entries
    core_text = "\n".join(path.read_text() for path in CORE.glob("*.java"))
    for forbidden in ("FileLog", "Log.d(", "WakeLock", "startForeground(", "setExact(", "setDefaultHostnameVerifier", "setSSLSocketFactory", "Runtime.getRuntime().exec"):
        assert forbidden not in core_text, forbidden
    connection = (JAVA / "org/telegram/tgnet/ConnectionsManager.java").read_text()
    assert "IcecoreMessaging.dispatch(currentAccount, requestToken, object" in connection
    assert "Icecore" not in (JAVA / "org/telegram/messenger/PushListenerController.java").read_text()
    assert "Icecore" not in (JAVA / "org/telegram/messenger/NotificationsController.java").read_text()
    cells = (JAVA / "org/telegram/ui/Cells/ChatMessageCell.java").read_text()
    assert cells.count("IcecoreUi.forwardDate(messageObject)") == 2
    assert "icecoreRevision" in cells and "IcecoreUi.hideCard(currentMessageObject)" in cells
    counter = (JAVA / "com/exteragram/messenger/utils/ui/ChatMessageCellUiHelper.java").read_text()
    assert "messageOwner.forwards" in counter and "MESSAGE_FLAG_HAS_VIEWS" in counter
    assert "FORWARDS_COUNTER" in counter and "showForwardsCount" not in counter.split("getCount(", 1)[0]
    direct = (CORE / "IcecoreDirectNetwork.java").read_text()
    assert "network.openConnection(url)" in direct and "bindProcessToNetwork" not in direct
    subscription = (JAVA / "org/icegram/messenger/xray/XraySubscription.java").read_text()
    assert "factory.open(url)" in subscription and "setInstanceFollowRedirects(false)" in subscription
    probe = (JAVA / "org/icegram/messenger/xray/XrayProbeService.java").read_text()
    assert '"direct_unavailable_or_lockdown"' in probe and '"not_updated"' in probe
    assert "LiteGram-MIT.txt" in (JAVA / "com/exteragram/messenger/preferences/IcecorePreferencesActivity.kt").read_text()
    notice = (ROOT / "TMessagesProj/src/main/assets/icecore/LiteGram-MIT.txt").read_text()
    assert "Copyright (c) 2026 repinek" in notice and "Permission is hereby granted" in notice
    print(f"PASS: {len(options)} independent default-OFF options, consumers, EN/RU descriptions, safety/push/TL/license boundaries")


def execute():
    jar = ROOT / "build/icegram-xray-tests/json.jar"
    if not jar.exists():
        jar.parent.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen("https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar", timeout=30) as response:
            jar.write_bytes(response.read())
    assert hashlib.sha256(jar.read_bytes()).hexdigest() == "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796"
    with tempfile.TemporaryDirectory(prefix="icecore-") as directory:
        temp = Path(directory)
        stubs = dict(STUBS)
        keys = sorted(set(re.findall(r'R\.string\.(\w+)', (CORE / "IcecoreConfig.java").read_text())))
        stubs["org/telegram/messenger/R.java"] = "package org.telegram.messenger; public class R { public static class string {" + "".join(f"public static final int {key}={index+1};" for index, key in enumerate(keys)) + "} }"
        for name, content in stubs.items():
            path = temp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        sources = list(temp.rglob("*.java")) + list(CORE.glob("*.java"))
        sources += [JAVA / "org/icegram/messenger/xray/XrayCheckBudget.java", ROOT / "Tools/icegram/tests/IcecoreJvmTest.java"]
        classes = temp / "classes"
        subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(classes), *map(str, sources)], check=True)
        subprocess.run(["java", "-ea", "-cp", str(classes) + ":" + str(jar), "IcecoreJvmTest"], check=True)


if __name__ == "__main__":
    boundaries()
    execute()

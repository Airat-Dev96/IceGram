"""Run real configuration/search Java plus structural unified-navigation checks."""
import argparse
import csv
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
PREFS = JAVA / "com/exteragram/messenger/preferences"


def boundaries():
    resource_root = ROOT / "TMessagesProj/src/main/res"
    drawable_names = {path.name.split(".")[0] for folder in resource_root.glob("drawable*") for path in folder.iterdir() if path.is_file()}
    for name in ("MainPreferencesActivity.kt", "BasePreferencesActivity.kt", "IcegramSettingsSearchActivity.kt", "IcegramCategoryPreferencesActivity.kt", "IcegramPrivacyPreferencesActivity.kt", "IcecoreLabPreferencesActivity.kt"):
        text = (PREFS / name).read_text()
        for drawable in re.findall(r"R\.drawable\.(\w+)", text):
            assert drawable in drawable_names, f"{name}: missing drawable {drawable}"
    assert "setOnDismissListener(Runnable {" in (PREFS / "OtherPreferencesActivity.kt").read_text()
    root = (PREFS / "MainPreferencesActivity.kt").read_text()
    categories = (PREFS / "IcegramCategoryPreferencesActivity.kt").read_text()
    privacy = (PREFS / "IcegramPrivacyPreferencesActivity.kt").read_text()
    ghost = (PREFS / "AyugramPreferencesActivity.kt").read_text()
    registry = (PREFS / "utils/SettingsRegistry.java").read_text()
    assert all("Item." + name in root for name in ("ICECORE", "PRIVACY", "MESSAGES", "INTERFACE", "NOTIFICATIONS", "EXTENSIONS", "ADDITIONAL"))
    assert "Item.EXTERAGRAM" not in root and "Item.AYUGRAM" not in root
    assert "getSettingsPageKey()" in registry and "pageFactories" in registry and "openSearchHit" in registry
    assert "entriesAccount == UserConfig.selectedAccount" in registry and "entriesLangCode" in registry
    assert '"lab:${page.name}"' in (PREFS / "IcecoreLabPreferencesActivity.kt").read_text()
    assert '"general:$section"' in (PREFS / "GeneralPreferencesActivity.kt").read_text()
    for handler in ("setOnlineHidden", "setTypingHidden", "setReadReceiptsHidden", "setStoryViewsHidden"):
        assert "GhostModeController." + handler + "(it)" in ghost
    for handler in ("setMessageHistoryEnabled", "setReadOnSendEnabled", "setDeletedMessageMarkingEnabled", "setDeletedProjectionEnabled"):
        assert "IcegramConfig." + handler + "(it)" in privacy
    assert "showSaveMessageButton" not in root + categories + privacy
    assert "hidePhoneNumber" not in root + categories + privacy
    assert "new AyugramPreferencesActivity()" not in (JAVA / "org/telegram/ui/SettingsActivity.java").read_text()
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "exteraRow = rowCount++" not in profile and "ayugramRow = rowCount++" not in profile
    backup = (JAVA / "com/exteragram/messenger/backup/PreferencesUtils.java").read_text()
    assert "UnifiedSettingsBackup.ICEGRAM" in backup and "UnifiedSettingsBackup.ICECORE" in backup
    assert "GhostModeController.onSettingsImported()" in backup and "IcecoreConfig.reloadSettings()" in backup
    assert "getSharedPreferences(\"icecore_lab\"" not in "\n".join(path.read_text() for path in (JAVA / "org/icegram").rglob("*.java"))
    schema = (JAVA / "org/icegram/messenger/UnifiedSettingsBackup.java").read_text()
    keys = re.findall(r'Map.entry\("([^"]+)"', schema)
    assert len(keys) == len(set(keys))
    config = (JAVA / "org/icegram/messenger/IcegramConfig.java").read_text()
    for key in keys:
        assert '"' + key + '"' in config, "Invented backup preference " + key
    for path in PREFS.rglob("*.kt"):
        imports = re.findall(r"^import .+$", path.read_text(), re.M)
        assert len(imports) == len(set(imports)), "Duplicate imports in " + str(path)
    inventory = list(csv.DictReader((ROOT / "Tools/icegram/settings-audit.tsv").open(), delimiter="\t"))
    assert len(inventory) >= 440 and all(row["store"] and row["key"] and row["declaration"] for row in inventory)
    for locale in ("values", "values-ru"):
        resource = ET.parse(ROOT / f"TMessagesProj/src/main/res/{locale}/unified_settings.xml").getroot()
        names = [entry.get("name") for entry in resource]
        assert len(names) == len(set(names))
    print("PASS: canonical seven-category navigation, retained handlers, no duplicated UI controls/stores, safe backup schema and complete inventory")


def execute():
    sources = [JAVA / "org/icegram/messenger" / (name + ".java") for name in ("IcegramConfig", "SettingsSearchMatcher", "UnifiedSettingsBackup")]
    sources += [JAVA / "org/icegram/messenger/icecore" / (name + ".java") for name in ("IcecoreConfig", "IcecoreLabConfig", "IcecoreLabDiagnostics")]
    keys = sorted(set(re.findall(r"R\.string\.(\w+)", "\n".join(path.read_text() for path in sources))))
    stubs = {
        "android/content/SharedPreferences.java": """package android.content; public interface SharedPreferences {
boolean getBoolean(String key,boolean fallback); int getInt(String key,int fallback); long getLong(String key,long fallback);
String getString(String key,String fallback); java.util.Set<String> getStringSet(String key,java.util.Set<String> fallback); Editor edit();
interface Editor { Editor putBoolean(String key,boolean value); Editor putInt(String key,int value); Editor putLong(String key,long value); Editor putString(String key,String value); Editor putStringSet(String key,java.util.Set<String> value); Editor remove(String key); Editor clear(); void apply(); boolean commit(); } }""",
        "android/content/Context.java": """package android.content; import java.util.*; import java.nio.file.*;
public class Context { public static final int MODE_PRIVATE=0; private static final Map<String,Store> stores=new HashMap<>();
public SharedPreferences getSharedPreferences(String name,int mode) { return stores.computeIfAbsent(name,Store::new); }
static final class Store implements SharedPreferences,SharedPreferences.Editor {
private final Properties values=new Properties(); private final Path file;
Store(String name) { file=Path.of(System.getProperty("prefsRoot"),name+".properties"); if(Files.exists(file)) try(var input=Files.newInputStream(file)){values.load(input);}catch(Exception exception){throw new RuntimeException(exception);} }
public boolean getBoolean(String key,boolean fallback){return Boolean.parseBoolean(values.getProperty(key,""+fallback));}
public int getInt(String key,int fallback){return Integer.parseInt(values.getProperty(key,""+fallback));}
public long getLong(String key,long fallback){return Long.parseLong(values.getProperty(key,""+fallback));}
public String getString(String key,String fallback){return values.getProperty(key,fallback);}
public Set<String> getStringSet(String key,Set<String> fallback){String value=values.getProperty(key);return value==null?fallback:new HashSet<>(value.isEmpty()?Set.of():Arrays.asList(value.split(",")));}
public SharedPreferences.Editor edit(){return this;} public SharedPreferences.Editor putBoolean(String key,boolean value){values.setProperty(key,""+value);return this;}
public SharedPreferences.Editor putInt(String key,int value){values.setProperty(key,""+value);return this;}
public SharedPreferences.Editor putLong(String key,long value){values.setProperty(key,""+value);return this;}
public SharedPreferences.Editor putString(String key,String value){values.setProperty(key,value);return this;}
public SharedPreferences.Editor putStringSet(String key,Set<String> value){values.setProperty(key,String.join(",",value));return this;}
public SharedPreferences.Editor remove(String key){values.remove(key);return this;} public SharedPreferences.Editor clear(){values.clear();return this;}
public void apply(){commit();} public boolean commit(){try(var output=Files.newOutputStream(file)){values.store(output,"");return true;}catch(Exception exception){throw new RuntimeException(exception);}}
} }""",
        "org/telegram/messenger/ApplicationLoader.java": "package org.telegram.messenger; public class ApplicationLoader { public static final android.content.Context applicationContext=new android.content.Context(); }",
        "org/telegram/messenger/UserConfig.java": "package org.telegram.messenger; public class UserConfig { public static final int MAX_ACCOUNT_COUNT=2; private static final UserConfig[] accounts={new UserConfig(1000),new UserConfig(1001)}; public long uid; private UserConfig(long value){uid=value;} public static UserConfig getInstance(int account){return accounts[account];} public long getClientUserId(){return uid;} public boolean isClientActivated(){return true;} }",
        "org/telegram/messenger/NotificationCenter.java": "package org.telegram.messenger; public class NotificationCenter { public static final int updateInterfaces=1,dialogsNeedReload=2; public static NotificationCenter getInstance(int account){return new NotificationCenter();} public void postNotificationName(int id,Object... values){} }",
        "org/telegram/messenger/DialogObject.java": "package org.telegram.messenger; public class DialogObject { public static boolean isEncryptedDialog(long value){return (value & 0x4000000000000000L)!=0;} }",
        "org/icegram/messenger/UltraEconomyController.java": "package org.icegram.messenger; public class UltraEconomyController { public static void setEnabled(boolean value){IcegramConfig.storeUltraEconomyModeEnabled(value);} }",
        "org/icegram/messenger/IcegramStatisticsStore.java": "package org.icegram.messenger; public class IcegramStatisticsStore { public static void setEnabled(boolean value){} }",
        "org/icegram/messenger/gifts/ProfileGiftArchiveController.java": "package org.icegram.messenger.gifts; public class ProfileGiftArchiveController { public static void onSettingsChanged(){} }",
        "org/icegram/messenger/icecore/IcecoreConnectivity.java": "package org.icegram.messenger.icecore; public class IcecoreConnectivity { public static IcecoreConnectivity getInstance(){return new IcecoreConnectivity();} public void settingsChanged(boolean rearm){} public void clearHealth(){} }",
        "org/telegram/messenger/R.java": "package org.telegram.messenger; public class R { public static class string {" + "".join(f"public static final int {key}={index+1};" for index,key in enumerate(keys)) + "} }",
    }
    with tempfile.TemporaryDirectory(prefix="unified-settings-") as directory:
        temp = Path(directory)
        for name, content in stubs.items():
            path = temp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        classes = temp / "classes"
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(classes), *map(str,temp.rglob("*.java")), *map(str,sources), str(ROOT / "Tools/icegram/tests/UnifiedSettingsJvmTest.java")], check=True)
        for mode in ("seed", "verify"):
            subprocess.run(["java", "-ea", f"-DprefsRoot={temp}", "-cp", str(classes), "UnifiedSettingsJvmTest", mode], check=True)


def syntax():
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1"
    artifacts = ("org.jetbrains.kotlin/kotlin-compiler-embeddable/2.3.0", "org.jetbrains.kotlin/kotlin-stdlib/2.3.0", "org.jetbrains.kotlin/kotlin-reflect/2.3.0", "org.jetbrains/annotations/13.0", "org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0")
    jars = [next((cache / artifact).glob("*/*.jar")) for artifact in artifacts]
    classpath = ":".join(map(str,jars))
    with tempfile.TemporaryDirectory(prefix="settings-kotlin-") as directory:
        subprocess.run(["javac", "-cp", classpath, "-d", directory, str(ROOT / "Tools/icegram/tests/KotlinSettingsSyntaxTest.java")], check=True)
        files = list(PREFS.rglob("*.kt"))
        subprocess.run(["java", "-cp", directory + ":" + classpath, "KotlinSettingsSyntaxTest", *map(str,files)], check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--syntax", action="store_true")
    args = parser.parse_args()
    boundaries()
    execute()
    if args.syntax:
        syntax()

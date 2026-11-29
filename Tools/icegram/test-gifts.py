"""Production gift policy/reconciliation on JVM plus SQL/privacy guards; no device claims."""
import re
import sqlite3
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
GIFT = JAVA / "org/icegram/messenger/gifts"


def main():
    with tempfile.TemporaryDirectory(prefix="icegram-gifts-") as directory:
        temp = Path(directory)
        sources = {
            "org/junit/Test.java": "package org.junit; import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) public @interface Test {}",
            "org/junit/Assert.java": """package org.junit;
public class Assert {
    public static void assertTrue(boolean value) { if (!value) throw new AssertionError("Expected true"); }
    public static void assertFalse(boolean value) { assertTrue(!value); }
    public static void assertEquals(long expected, long actual) { if (expected != actual) throw new AssertionError(expected + " != " + actual); }
    public static void assertEquals(Object expected, Object actual) { if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual); }
}""",
            "RunTests.java": """public class RunTests {
    public static void main(String[] names) throws Exception {
        int count = 0;
        for (String name : names) {
            Class<?> type = Class.forName(name);
            Object instance = type.getDeclaredConstructor().newInstance();
            for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(org.junit.Test.class)) {
                    try { method.invoke(instance); } catch (java.lang.reflect.InvocationTargetException error) {
                        throw new AssertionError(name + "." + method.getName(), error.getCause());
                    }
                    count++;
                }
            }
        }
        System.out.println("PASS: " + count + " production gift JVM test methods (minimal local assertion runner)");
    }
}""",
        }
        for name, text in sources.items():
            path = temp / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        tests = sorted((ROOT / "TMessagesProj/src/test/java/org/icegram/messenger/gifts").glob("*.java"))
        subprocess.run(["javac", "-d", str(temp), *map(str, temp.rglob("*.java")),
                        str(GIFT / "ProfileGiftArchivePolicy.java"), str(GIFT / "ProfileGiftArchiveReconciler.java"),
                        *map(str, tests)], check=True)
        subprocess.run(["java", "-cp", str(temp), "RunTests",
                        *["org.icegram.messenger.gifts." + path.stem for path in tests]],
                       cwd=ROOT / "TMessagesProj", check=True)
    store = (GIFT / "ProfileGiftArchiveStore.java").read_text()
    expressions = re.findall(r"db\.execSQL\((.*?)\);", store, re.S)
    statements = [eval("(" + expression.replace("Math.max(1, perProfileLimit)", "str(2)")
                       .replace("Math.max(1, totalLimit)", "str(3)") + ")",
                       {"__builtins__": {}, "TABLE": "profile_gift_archive", "str": str}) for expression in expressions]
    with sqlite3.connect(":memory:") as db:
        for statement in statements:
            if statement.startswith("CREATE"):
                db.execute(statement)
        rows = [(0, 100, "a", 10), (0, 100, "b", 20), (0, 100, "c", 30), (1, 100, "a", 40)]
        for account, owner, key, seen in rows:
            db.execute("INSERT INTO profile_gift_archive VALUES (?, ?, ?, 'Gift', '', 1, 0, 1, '', 1, ?, 'visible', 0)",
                       (account, owner, key, seen))
        for statement in statements:
            if statement.startswith("DELETE"):
                db.execute(statement)
        assert db.execute("SELECT account_id, gift_key FROM profile_gift_archive ORDER BY account_id, gift_key").fetchall() == [(0, "b"), (0, "c"), (1, "a")]
        db.execute("DELETE FROM profile_gift_archive WHERE account_id = ? AND owner_id = ?", (0, 100))
        assert db.execute("SELECT account_id FROM profile_gift_archive").fetchall() == [(1,)]
    controller = (GIFT / "ProfileGiftArchiveController.java").read_text()
    stars = (JAVA / "org/telegram/ui/Stars/StarsController.java").read_text()
    assert "!archiveTraversalFailed" in stars and "gifts.size() == totalCount" in stars
    assert "archiveExpectedCount != rez.count" in stars
    assert "if (!lastLoadSucceeded) archiveTraversalFailed = true" in stars
    container = (JAVA / "org/telegram/ui/Gifts/ProfileGiftsContainer.java").read_text()
    screen = (JAVA / "com/exteragram/messenger/preferences/ProfileGiftArchiveActivity.kt").read_text()
    assert "profileId <= 0 && item.id == Item.REMEMBER.id" not in screen
    assert "IcegramProfileGiftArchiveDisabled" in screen and "IcegramProfileGiftArchiveDisabled" in container
    assert "UItem.asCheck(ARCHIVE_TOGGLE" in container
    assert "setProfileGiftArchiveEnabled(enabled)" in container
    assert "getProfileGiftsList(profileId, false)" in screen
    assert "getProfileGiftsList(dialogId)" in container
    load = stars.split("public static class GiftsList", 1)[1].split("public void load()", 1)[1].split("public void cancel()", 1)[0]
    assert "new TL_stars.getSavedStarGifts()" in load
    assert load.count(".sendRequest(") == 1
    assert load.index("gifts.addAll(rez.gifts)") < load.index("ProfileGiftArchiveController.onProfileGiftsLoaded")
    assert "if (lastLoadSucceeded || archiveProfileUnavailable)" in load
    assert "first && !isCollection && craftingGiftId == 0 && !hasFilters()" in load
    assert "lastOffset == null || lastOffset.isEmpty()" in load
    assert "list.canAppendArchivedGifts()" in controller
    assert "QUEUE.postRunnable(batch, 1500)" in controller
    assert "identity == 0" in controller and "getClientUserId() != identity" in controller
    assert "context.getNoBackupFilesDir()" in store
    assert 'getBoolean("profile_gift_archive_enabled", false)' in (JAVA / "org/icegram/messenger/IcegramConfig.java").read_text()
    for source in GIFT.glob("*.java"):
        text = source.read_text()
        for forbidden in ("sendRequest", "ConnectionsManager", "HttpURLConnection", "startForeground", "WakeLock", "AlarmManager"):
            assert forbidden not in text, (source, forbidden)
    print("PASS: production additive gift SQL, account isolation, limits, full-traversal, opt-in and no-backup/network guards")


if __name__ == "__main__":
    main()

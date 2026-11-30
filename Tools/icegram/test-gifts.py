"""Production gift policy/reconciliation on JVM plus SQL/privacy guards; no device claims."""
import re
import sqlite3
import subprocess
import sys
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
    public static void assertNull(Object value) { if (value != null) throw new AssertionError("Expected null"); }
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
                        str(GIFT / "ProfileGiftArchivePolicy.java"), str(GIFT / "ProfileGiftArchiveDiagnostic.java"),
                        str(GIFT / "ProfileGiftArchiveReconciler.java"),
                        str(GIFT / "ProfileGiftArchiveDetails.java"),
                        str(GIFT / "ProfileGiftArchiveIdentity.java"),
                        str(GIFT / "ProfileGiftArchivePresentation.java"),
                        str(GIFT / "ProfileGiftArchiveOverlay.java"),
                        *map(str, tests)], check=True)
        subprocess.run(["java", "-cp", str(temp), "RunTests",
                        *["org.icegram.messenger.gifts." + path.stem for path in tests]],
                       cwd=ROOT / "TMessagesProj", check=True)
    store = (GIFT / "ProfileGiftArchiveStore.java").read_text()
    expressions = re.findall(r"db\.execSQL\((.*?)\);", store, re.S)
    statements = [eval("(" + expression.replace("Math.max(1, perProfileLimit)", "str(2)")
                       .replace("Math.max(1, totalLimit)", "str(3)") + ")",
                       {"__builtins__": {}, "TABLE": "profile_gift_archive", "DIAGNOSTICS": "profile_gift_archive_diagnostics", "str": str}) for expression in expressions]
    with sqlite3.connect(":memory:") as db:
        for statement in statements:
            if statement.startswith(("CREATE", "ALTER")):
                db.execute(statement)
        rows = [(0, 100, "a", 10), (0, 100, "b", 20), (0, 100, "c", 30), (1, 100, "a", 40)]
        for account, owner, key, seen in rows:
            db.execute("INSERT INTO profile_gift_archive (account_id,owner_id,gift_key,title,slug,gift_date,sender_id,sender_hidden,preview_path,first_seen_at,last_seen_at,status,missing_since) VALUES (?, ?, ?, 'Gift', '', 1, 0, 1, '', 1, ?, 'visible', 0)",
                       (account, owner, key, seen))
        for statement in statements:
            if statement.startswith("DELETE"):
                db.execute(statement)
        assert db.execute("SELECT account_id, gift_key FROM profile_gift_archive ORDER BY account_id, gift_key").fetchall() == [(0, "b"), (0, "c"), (1, "a")]
        db.execute("DELETE FROM profile_gift_archive WHERE account_id = ? AND owner_id = ?", (0, 100))
        assert db.execute("SELECT account_id FROM profile_gift_archive").fetchall() == [(1,)]
    for old_version in (1, 2, 3):
        with sqlite3.connect(":memory:") as db:
            for statement in statements:
                if statement.startswith("CREATE") and (old_version == 2 or "diagnostics" not in statement):
                    db.execute(statement)
            if old_version == 3:
                for statement in statements:
                    if statement.startswith("ALTER") and "saved_gift_" not in statement:
                        db.execute(statement)
            db.execute("INSERT INTO profile_gift_archive (account_id,owner_id,gift_key,title,slug,gift_date,sender_id,sender_hidden,preview_path,first_seen_at,last_seen_at,status,missing_since) VALUES (1,100,'saved:9','Old title','old-slug',7,0,1,'',2,3,'missing',4)")
            for statement in statements:
                if (statement.startswith("ALTER") and (old_version < 3 or "saved_gift_" in statement)) or (old_version == 1 and statement.startswith("CREATE TABLE profile_gift_archive_diagnostics")):
                    db.execute(statement)
            assert db.execute("SELECT title,slug,gift_date,first_seen_at,last_seen_at,status,missing_since,stars,convert_stars,gift_type,gift_text,gift_entities FROM profile_gift_archive").fetchone() == (
                "Old title", "old-slug", 7, 2, 3, "missing", 4, -1, -1, "", "", b"")
            assert len(db.execute("PRAGMA table_info(profile_gift_archive)").fetchall()) == 36
            assert db.execute("SELECT saved_gift_tl,saved_gift_version FROM profile_gift_archive").fetchone() == (b"", 0)
            db.execute("UPDATE profile_gift_archive SET saved_gift_tl=?,saved_gift_version=1", (b"saved TL",))
            assert db.execute("SELECT title,first_seen_at,status,missing_since,saved_gift_tl FROM profile_gift_archive").fetchone() == (
                "Old title", 2, "missing", 4, b"saved TL")
    print("PASS: production v1/v2/v3 ADD COLUMN migrations preserve legacy rows, TL updates and unknown defaults")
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
    assert "onProfileGiftsLoaded(currentAccount, profileId" not in screen
    cell = (JAVA / "org/telegram/ui/Gifts/GiftSheet.java").read_text().split("public void setArchivedGift(", 1)[1].split("public void removeImage()", 1)[0]
    assert "if (!entry.senderHidden && entry.senderId != 0)" in cell
    assert "avatarView.setImageDrawable(avatarDrawable)" in cell
    assert "getPathToAttach(location, true).getAbsolutePath()" in cell
    assert 'imageView.setImage(entry.previewPath, "80_80", placeholder)' in cell
    assert "setAllowStartLottieAnimation(false)" in cell and "setAllowDecodeSingleFrame(true)" in cell
    assert "IcegramProfileGiftArchiveHidden" in cell and "new ColoredImageSpan(R.drawable.msg_views)" in cell
    for forbidden in ("getForDocument", "getForUser", "setForUserOrChat", "setGiftImage", "sendRequest", "ConnectionsManager"):
        assert forbidden not in cell, forbidden
    overlay = container.split("private java.util.List<org.icegram.messenger.gifts.ProfileGiftArchiveReconciler.Entry> archivedTiles", 1)[1].split("private final ViewPagerFixed", 1)[0]
    assert "!hasArchivedGifts()" in overlay and "source.loading" in overlay and "source.hasFilters()" in overlay
    assert "!source.canAppendArchivedGifts()" in overlay and "source != list" in overlay
    fill = container.split("public void fillItems(", 1)[1].split("public void onItemClick(", 1)[0]
    assert fill.index("for (TL_stars.SavedStarGift userGift") < fill.index("parent.archivedTiles(list)") < fill.index("UItem.asCheck(ARCHIVE_TOGGLE")
    assert "ProfileGiftArchiveUi.showEntry" in container and "ProfileGiftArchiveUi.showRemove" in container
    assert "addListener(archiveListener)" in container and "removeListener(archiveListener)" in container
    assert "GIFT_ID_START + index" in screen and "uButton(-20" not in screen
    shared = (JAVA / "org/telegram/ui/Components/SharedMediaLayout.java").read_text()
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "giftsContainer.hasArchivedGifts()" in shared and "giftsContainer.hasArchivedGifts()" in profile
    for path in (JAVA / "org/icegram/ui/gifts").glob("*.java"):
        ui = path.read_text()
        for forbidden in ("sendRequest", "ConnectionsManager", "HttpURLConnection", "startForeground", "WakeLock", "AlarmManager", "loadFullUser"):
            assert forbidden not in ui, (path, forbidden)
    assert '"account_id = ? AND owner_id = ? AND gift_key = ?"' in store
    assert store.count("ALTER TABLE") == 23 and "DROP TABLE" not in store
    assert "getProfileGiftsList(dialogId)" in container
    load = stars.split("public static class GiftsList", 1)[1].split("public void load()", 1)[1].split("public void cancel()", 1)[0]
    assert "new TL_stars.getSavedStarGifts()" in load
    assert load.count(".sendRequest(") == 1
    assert load.index("gifts.addAll(rez.gifts)") < load.index("ProfileGiftArchiveController.onProfileGiftsLoaded")
    assert "if (archiveRequest)" in load
    assert "new TL_stars.getSavedStarGifts()" in load
    assert "ProfileGiftArchiveController.onUserFullLoaded(currentAccount, userFull)" in (JAVA / "org/telegram/messenger/MessagesController.java").read_text()
    assert "isFinalGiftPage" in load
    assert "ProfileGiftArchivePolicy.isFinalGiftPage" in stars
    assert "canMarkEmptyFromUserFull" in controller
    assert "onProfileGiftsLoaded(currentAccount, parent.dialogId, list)" not in container
    assert "ProfileGiftArchiveDiagnostic.decision" in controller
    assert "GIFT_ARCHIVE_NO_DIFF" in (JAVA / "org/icegram/messenger/IcegramStatistics.java").read_text()
    assert "loadDiagnostic" in screen and "IcegramGiftArchiveDiagnostics" in screen
    assert 'CREATE TABLE " + DIAGNOSTICS' in store and "reason_code TEXT NOT NULL" in store
    assert "owner_id INTEGER NOT NULL" in store and "gift_text" in store
    assert "requestFreshProfileGifts" in screen and "FORCED_REFRESH_INTERVAL_MS" in controller
    assert "archiveEmptyConfirmedAt" in stars and "archiveEmptyConfirmedAt" in controller
    assert "onProfileGiftsLoaded(currentAccount, dialogId, GiftsList.this)" in load
    assert "onProfileGiftsLoaded(currentAccount, parent.dialogId, list)" not in container
    assert "list.canAppendArchivedGifts()" in controller
    assert "QUEUE.postRunnable(batch, 1500)" in controller
    assert "identity == 0" in controller and "getClientUserId() != identity" in controller
    assert "context.getNoBackupFilesDir()" in store
    assert 'getBoolean("profile_gift_archive_enabled", false)' in (JAVA / "org/icegram/messenger/IcegramConfig.java").read_text()
    complete_method = re.search(r"public boolean isCompleteUnfilteredProfileSnapshot\(\) \{.*?\n        \}", stars, re.S).group(0)
    append_method = re.search(r"public boolean canAppendArchivedGifts\(\) \{.*?\n        \}", stars, re.S).group(0)
    with tempfile.TemporaryDirectory(prefix="icegram-gift-traversal-") as directory:
        temp = Path(directory)
        harness = temp / "TraversalTest.java"
        harness.write_text("""public class TraversalTest {
    boolean lastLoadSucceeded = true, archiveTraversalFailed, endReached = true, isCollection, filtered;
    long craftingGiftId, archiveEmptyConfirmedAt;
    int totalCount;
    String lastOffset;
    java.util.ArrayList<Object> gifts = new java.util.ArrayList<>();
    boolean hasFilters() { return filtered; }
""" + complete_method + "\n" + append_method + """
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) {
        TraversalTest list = new TraversalTest();
        check(list.isCompleteUnfilteredProfileSnapshot());
        list.lastOffset = ""; check(list.isCompleteUnfilteredProfileSnapshot());
        list.lastOffset = "next"; check(list.isCompleteUnfilteredProfileSnapshot()); list.lastOffset = null;
        list.endReached = false; check(!list.canAppendArchivedGifts()); list.endReached = true;
        list.lastLoadSucceeded = false; check(!list.canAppendArchivedGifts()); list.lastLoadSucceeded = true;
        list.archiveTraversalFailed = true; check(!list.canAppendArchivedGifts()); list.archiveTraversalFailed = false;
        list.filtered = true; check(!list.canAppendArchivedGifts()); list.filtered = false;
        list.isCollection = true; check(!list.canAppendArchivedGifts()); list.isCollection = false;
        list.craftingGiftId = 1; check(!list.canAppendArchivedGifts()); list.craftingGiftId = 0;
        list.totalCount = 1; check(!list.canAppendArchivedGifts()); list.gifts.add(new Object());
        check(list.canAppendArchivedGifts());
        list.archiveTraversalFailed = true;
        check(!list.canAppendArchivedGifts());
        check(org.icegram.messenger.gifts.ProfileGiftArchivePolicy.isFinalGiftPage(1, 15, "next"));
        check(org.icegram.messenger.gifts.ProfileGiftArchivePolicy.isFinalGiftPage(15, 15, ""));
        check(!org.icegram.messenger.gifts.ProfileGiftArchivePolicy.isFinalGiftPage(15, 15, "next"));
        System.out.println("PASS: production GiftsList traversal completion/error/filter/count/offset predicates");
    }
}""")
        subprocess.run(["javac", "-d", str(temp), str(harness),
                        str(GIFT / "ProfileGiftArchiveDiagnostic.java"),
                        str(GIFT / "ProfileGiftArchivePolicy.java")], check=True)
        subprocess.run(["java", "-cp", str(temp), "TraversalTest"], check=True)
    for source in GIFT.glob("*.java"):
        text = source.read_text()
        for forbidden in ("sendRequest", "ConnectionsManager", "HttpURLConnection", "startForeground", "WakeLock", "AlarmManager"):
            assert forbidden not in text, (source, forbidden)
    print("PASS: production additive gift SQL, account isolation, limits, full-traversal, opt-in and no-backup/network guards")
    subprocess.run([sys.executable, str(ROOT / "Tools/icegram/test-gift-details.py")], check=True)
    subprocess.run([sys.executable, str(ROOT / "Tools/icegram/test-gift-native-sheet.py")], check=True)


if __name__ == "__main__":
    main()

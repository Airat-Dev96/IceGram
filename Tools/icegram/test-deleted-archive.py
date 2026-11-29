"""Standalone deleted archive SQL/structure and media policy; not an Android device test."""
import re
import sqlite3
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"


def main():
    storage = (JAVA / "org/telegram/messenger/MessagesStorage.java").read_text()
    screen = (JAVA / "com/exteragram/messenger/preferences/DeletedChatArchiveActivity.kt").read_text()
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    schema = re.search(r'"(CREATE TABLE icegram_deleted_messages\([^";]+);', storage).group(1)
    method = storage.split("public void loadDeletedMessagesPage(", 1)[1].split("public void captureExternallyDeletedMessages", 1)[0]
    expression = re.search(r'String query = (.*?);', method, re.S).group(1)
    expression = expression.replace('(dialogId == 0 ? "" : " AND dialog_id = ?")', '" AND dialog_id = ?"')
    select = eval("(" + expression + ")", {"__builtins__": {}})
    delete_one = re.search(r'"(DELETE FROM icegram_deleted_messages WHERE account_id = \? AND dialog_id = \? AND id = \?)"', storage).group(1)
    delete_chat = re.search(r'"(DELETE FROM icegram_deleted_messages WHERE account_id = \? AND dialog_id = \?)"', storage).group(1)
    with sqlite3.connect(":memory:") as db:
        db.execute(schema)
        for index, account, dialog, removed in [(1,0,10,5), (2,0,10,9), (3,0,20,20), (4,1,10,30), (5,0,10,9)]:
            db.execute("INSERT INTO icegram_deleted_messages(id, account_id, dialog_id, mid, message_date, deleted_at, sender_id, text, media_type) VALUES (?, ?, ?, ?, 1, ?, 2, 'caption', 'photo')", (index,account,dialog,index,removed))
        assert [row[0] for row in db.execute(select,(0,10,40,0))] == [5,2,1]
        assert [row[0] for row in db.execute(select,(0,10,1,1))] == [2]
        db.execute(delete_one,(0,20,2))
        assert len(list(db.execute(select,(0,10,40,0)))) == 3
        db.execute(delete_one,(0,10,2))
        assert [row[0] for row in db.execute(select,(0,10,40,0))] == [5,1]
        db.execute(delete_chat,(0,10))
        assert not list(db.execute(select,(0,10,40,0)))
        assert db.execute("SELECT COUNT(*) FROM icegram_deleted_messages").fetchone()[0] == 2
    for forbidden in ("readHistory", "readMessageContents", "setTyping", "ChatActivity", "ConnectionsManager", "sendRequest", "messages_v2", "getLatestIncomingMessageId", "startForeground", "WakeLock"):
        assert forbidden not in screen, forbidden
    assert "ownerDialogId, entry.id" in screen
    assert "clearDeletedMessageSnapshots(ownerDialogId)" in screen
    assert "setVideoPath(path)" in screen and "getForPath" not in screen
    assert "isDeletedMessageMarkingEnabled()" in chat[chat.index("private void updateDeletedArchiveMenu"):chat.index("private void applyHeaderMenuGlass")]
    menu = chat[chat.index("private void updateDeletedArchiveMenu"):chat.index("private void applyHeaderMenuGlass")]
    assert "lazilyAddSubItem(730102" in menu and "getSubItem(" not in menu and ".addSubItem(" not in menu
    assert menu.index("lazilyAddSubItem") < menu.index("countDeletedMessagesForDialog")
    assert "DeletedArchiveAccessPolicy.visible" in menu and "chatMode == MODE_DEFAULT" in menu
    assert "DialogObject.isEncryptedDialog(dialog_id)" in menu
    assert "if (headerItem != target" in menu and "dialog_id != ownerDialogId" in menu
    assert "deletedArchiveMenuCount = count" in menu
    assert all(name in screen and name in menu for name in ("IcegramDeletedOptionOff", "IcegramDeletedExcluded", "IcegramDeletedEmpty"))
    assert "setDeletedMessageMarkingEnabled(true)" in screen and "const val ENABLE" in screen
    history = (JAVA / "com/exteragram/messenger/preferences/MessageHistoryActivity.kt").read_text()
    assert "DeletedChatArchiveActivity(entry.dialogId, currentAccount)" in history
    controller = (JAVA / "org/telegram/messenger/MessagesController.java").read_text()
    for marker in ("currentAccount, 0, messageId", "currentAccount, dialogId, messageId"):
        assert "consumeLocalDeleteForUpdate(" + marker in controller
        assert "markExternalDelete(" + marker in controller
    capture_order = controller.split("getMessagesStorage().captureExternallyDeletedMessages(key, externalIds)", 1)
    assert "saveDeletedMessagesToHistory(key, arrayList)" in capture_order[0][-400:]
    assert "markMessagesAsDeleted" in capture_order[1][:250]
    queue = storage.split("private void executeInStorageQueue(Runnable runnable)", 1)[1][:220]
    assert "Thread.currentThread() != storageQueue" in queue and "runnable.run()" in queue
    capture = storage.split("private void captureExternallyDeletedMessagesInternal", 1)[1].split("public void saveDeletedMessagesToHistory", 1)[0]
    assert "DeletedMessageCapturePolicy.shouldCapture" in capture and "consumeLocalDelete(currentAccount, messageDialogId, message.id)" in capture
    assert "isMessageHistoryExcluded(currentAccount, messageDialogId)" in capture
    assert "state.bindInteger(1, currentAccount)" in capture and "state.bindLong(2, messageDialogId)" in capture
    assert "getPeerName(entry.senderId)" in screen and "mediaLabel(type)" in screen
    count_sql = re.search(r'"(SELECT COUNT\(\*\) FROM icegram_deleted_messages WHERE account_id = \? AND dialog_id = \?)"', storage).group(1)
    with sqlite3.connect(":memory:") as database:
        database.execute(schema)
        for account, dialog in ((0, -100), (0, -100), (1, -100), (0, -101)):
            database.execute("INSERT INTO icegram_deleted_messages(account_id, dialog_id, mid, message_date, deleted_at, sender_id) VALUES (?, ?, ?, 1, 1, 1)", (account, dialog, database.total_changes + 1))
        assert database.execute(count_sql, (0, -100)).fetchone()[0] == 2
        assert database.execute(count_sql, (1, -100)).fetchone()[0] == 1
    with tempfile.TemporaryDirectory(prefix="icegram-deleted-") as directory:
        temp = Path(directory)
        harness = temp / "TestMedia.java"
        harness.write_text("""import org.icegram.messenger.DeletedArchiveMedia;
public class TestMedia {
    static void check(int expected, String kind, String path) {
        if (DeletedArchiveMedia.type(kind, path) != expected) throw new AssertionError(kind + ":" + path);
    }
    public static void main(String[] args) {
        check(0, null, null); check(0, "TL_messageMediaEmpty", "");
        check(1, "photo", ""); check(1, "TL_messageMediaPhoto", null);
        check(2, "video", null); check(2, "TL_messageMediaDocument", "/local/test.MP4");
        check(1, "TL_messageMediaDocument", "/local/image.webp");
        check(3, "TL_messageMediaDocument", ""); check(3, "file", "/local/test.pdf");
        System.out.println("PASS: 9 production deleted media classifier assertions");
    }
}""")
        subprocess.run(["javac", "-d", str(temp), str(JAVA / "org/icegram/messenger/DeletedArchiveMedia.java"), str(harness)], check=True)
        subprocess.run(["java", "-cp", str(temp), "TestMedia"], check=True)
        access = temp / "TestAccess.java"
        access.write_text("""import org.icegram.messenger.DeletedArchiveAccessPolicy;
public class TestAccess {
    public static void main(String[] args) {
        for (long dialog : new long[]{100, -100}) {
            if (!DeletedArchiveAccessPolicy.visible(dialog, false, true)) throw new AssertionError();
            if (DeletedArchiveAccessPolicy.visible(dialog, true, true)) throw new AssertionError();
            if (DeletedArchiveAccessPolicy.visible(dialog, false, false)) throw new AssertionError();
        }
        if (DeletedArchiveAccessPolicy.visible(0, false, true)) throw new AssertionError();
        for (int count : new int[]{0, 1, 40}) {
            if (DeletedArchiveAccessPolicy.reason(false, false, count) != 1) throw new AssertionError();
            if (DeletedArchiveAccessPolicy.reason(true, true, count) != 2) throw new AssertionError();
            if (DeletedArchiveAccessPolicy.reason(true, false, count) != (count > 0 ? 0 : 3)) throw new AssertionError();
        }
        System.out.println("PASS: deleted menu visibility and disabled/excluded/empty/ready states");
    }
}""")
        subprocess.run(["javac", "-d", str(temp), str(JAVA / "org/icegram/messenger/DeletedArchiveAccessPolicy.java"), str(access),
                        str(JAVA / "org/icegram/messenger/DeletedMessageTracker.java"),
                        str(JAVA / "org/icegram/messenger/DeletedMessageCapturePolicy.java"),
                        str(ROOT / "Tools/icegram/tests/DeletedMessageCapturePolicyTest.java")], check=True)
        subprocess.run(["java", "-cp", str(temp), "TestAccess"], check=True)
        subprocess.run(["java", "-cp", str(temp), "org.icegram.messenger.DeletedMessageCapturePolicyTest"], check=True)
    print("PASS: production deleted SQL dialog/account isolation, newest-first/ties/page, snapshot-only removals and no-network/feed guards")


if __name__ == "__main__":
    main()

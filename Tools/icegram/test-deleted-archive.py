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
    assert "count > 0" in chat[chat.index("private void updateDeletedArchiveMenu"):chat.index("private void applyHeaderMenuGlass")]
    assert "if (headerItem != target" in chat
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
    print("PASS: production deleted SQL dialog/account isolation, newest-first/ties/page, snapshot-only removals and no-network/feed guards")


if __name__ == "__main__":
    main()

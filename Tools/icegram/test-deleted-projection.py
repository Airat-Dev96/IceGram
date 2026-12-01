"""Executable production merge/positions, SQLite restart and UI/network boundaries; not a device test."""
import re
import sqlite3
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"


def source(path):
    return (JAVA / path).read_text()


def body(text, signature):
    start = text.index(signature)
    opening = text.index("{", start)
    masked = re.sub(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*.*?\*/',
                    lambda match: " " * len(match.group()), text, flags=re.S)
    depth = 1
    end = opening + 1
    while depth:
        depth += (masked[end] == "{") - (masked[end] == "}")
        end += 1
    return text[opening:end]


def check_structure():
    projection = source("org/icegram/messenger/DeletedMessageProjection.java")
    actions = source("org/icegram/messenger/DeletedProjectionActions.java")
    chat = source("org/telegram/ui/ChatActivity.java")
    message = source("org/telegram/messenger/MessageObject.java")
    storage = source("org/telegram/messenger/MessagesStorage.java")
    migration = source("org/telegram/messenger/DatabaseMigrationHelper.java")
    config = source("org/icegram/messenger/IcegramConfig.java")
    assert 'getBoolean("icegram_deleted_projection", false)' in config
    assert 'return isDeletedMessageMarkingEnabled() && enabled' in config
    assert "public boolean isIceDeletedProjection;" in message
    for forbidden in ("messages_v2", '"dialogs"', "sendRequest", "readHistory", "readMessageContents", "setTyping", "setOnline", "postNotificationName", "INSERT", "UPDATE", "markDialogAsRead"):
        assert forbidden not in projection + actions, forbidden
    for forbidden in ("messagesDict.put", "messagesByDays.put", "minMessageId[", "maxMessageId[", "endReached[", "forwardEndReached[", "pts", "seq"):
        assert forbidden not in projection, forbidden
    loader = body(storage, "public void loadDeletedProjectionSnapshots(")
    assert "executeInStorageQueue" in loader and "LIMIT 200" in loader
    assert "account_id = ? AND dialog_id = ?" in loader
    assert "ORDER BY message_date DESC, mid DESC" in loader
    assert "messages_v2" not in loader and "dialogs" not in loader
    assert "loadDeletedProjectionSnapshots" in projection and "AndroidUtilities.runOnUIThread" in projection
    assert "cachedSnapshots.get(entry.id)" in projection
    assert "owner != UserConfig.getInstance(account).getClientUserId()" in projection
    assert "generation != request" in projection and "positions.clear()" in projection
    factory = body(projection, "private static MessageObject create(")
    for required in ("TLdeserialize", "readAttachPath", "fallback(account, dialog, entry)", "message.ttl != 0", "message.ttl_period != 0", "media.ttl_seconds", "isSecretMedia", "isEphemeral", "forum_topic", "result.isIceDeletedProjection = true", "new MessageObject", "message.unread = false", "message.media_unread = false", "message.mentioned = false", "message.reply_markup = null", "isFile()"):
        assert required in factory, required
    assert "TL_messageMediaPhoto" in projection and "TL_messageMediaDocument" in projection
    assert "localGroupId" in factory and "Long.MIN_VALUE" in factory
    assert "localPath = message.attachPath;" in factory
    capture = body(storage, "private void captureExternallyDeletedMessagesInternal(")
    assert "state.bindByteBuffer(10, data)" in capture and "data.rewind()" in capture
    assert "tl_blob, tl_layer" in capture and "DeletedMessageCapturePolicy.shouldCapture" in capture
    assert "new File(message.attachPath).isFile()" in capture
    assert 'LAST_DB_VERSION = 184' in storage
    assert "if (version == 183)" in migration
    assert "icegram_deleted_messages_date_idx" in migration
    for text in (storage, migration):
        for statement in re.findall(r'"(ALTER TABLE [^"]+)"', text):
            if "tl_blob" in statement or "tl_layer" in statement:
                assert statement.startswith("ALTER TABLE icegram_deleted_messages ADD COLUMN ")
    adapter = chat[chat.index("public class ChatActivityAdapter "):]
    assert "return iceTimelineMessages;" in body(adapter, "public ArrayList<MessageObject> getMessages()")
    rows = body(adapter, "private void updateRowsInternal()")
    assert "iceDeletedProjection.merge(ChatActivity.this.messages, endReached[0], forwardEndReached[0])" in rows
    assert "messages = iceTimelineMessages;" in rows
    assert "iceDeletedProjection.realIndex" in body(adapter, "public int realAdapterPosition(")
    unread_anchor = body(adapter, "public void updateRowAtPosition(")
    assert "positionForMessageIndex(unreadMessageIndex)" in unread_anchor
    assert "messagesStartRow + messages.indexOf" not in unread_anchor
    scroll_callback = chat[chat.index("public class ChatScrollCallback "):]
    scroll_end = body(scroll_callback, "public void onEndAnimation()")
    assert "chatAdapter.getMessages().indexOf(scrollTo)" in scroll_end
    assert "if (messageIndex >= 0)" in scroll_end
    assert "displayedMessages = chatAdapter.getMessages()" in body(chat, "private void updateVisibleWallpaperActions()")
    assert "int position = index + chatAdapter.messagesStartRow;" not in chat
    paging = body(chat, "private void checkScrollForLoad(")
    assert "realAdapterPosition(position)" in paging and "realAdapterPosition(chatAdapter.getItemCount())" in paging
    assert "maxMessageId[0]" in paging and "minMessageId[0]" in paging
    assert "messagesDict[loadIndex]" in body(chat, "private void processDeletedMessages(ArrayList<Integer> markAsDeletedMessages, long channelId, boolean sent, boolean thanos)")
    assert "iceDeletedProjection == null && DeletedMessageCapturePolicy" in chat
    lifecycle = body(chat, "private void updateIceDeletedProjection()")
    for required in ("MODE_DEFAULT", "isThreadChat()", "getTopicId() != 0", "mergeDialogId != 0", "ChatObject.isForum", "isMonoForum", "UserObject.isBotForum", "isFeedSearch"):
        assert required in lifecycle, required
    assert "updateIceDeletedProjection()" in body(chat, "public void onResume()")
    assert "iceDeletedProjection.close()" in body(chat, "public void onFragmentDestroy()")
    assert "iceDeletedProjection.find(id)" in body(chat, "public void scrollToMessageId(int id, int fromMessageId, boolean select, int loadIndex, boolean forceScroll, int forcePinnedMessageId, Integer taskId, byte[] pollOptionId, Runnable inCaseLoading)")
    assert "isIceDeletedProjection" in body(chat, "public void onPause()")
    assert "DeletedProjectionActions.show" in body(chat, "private boolean showIceDeletedProjection(")
    assert "showIceDeletedProjection(message)" in body(chat, "private boolean createMenu(View v, boolean single, boolean listView, float x, float y, boolean searchGroup, boolean longpress, boolean suggestEdit)")
    audits = {
        "org/telegram/ui/ChatActivity.java": [
            "private int getLatestIncomingMessageId()", "public void updateMessagesVisiblePart(",
            "private void processRowSelect(", "private void addToSelectedMessages(MessageObject messageObject, boolean outside, boolean last)",
            "private void startMultiselect(", "private int getMessageType(", "private void performMessageAction(",
            "private List<SwipeAction> collectSwipeActions(",
            "public void showFieldPanel(boolean show, MessageObject messageObjectToReply, MessageObject messageObjectToEdit, ArrayList<MessageObject> messageObjectsToForward, TLRPC.WebPage webPage, boolean notify, int scheduleDate, ReplyQuote quote, boolean cancel, long payStars, MessageSuggestionParams suggestionParams, boolean animated)",
            "public void didPressReaction(View cell,", "public void didPressVoteButtons(", "public void didPressBotButton(ChatMessageCell cell,",
            "public void didPressReplyMessage(ChatMessageCell cell,", "public void fillMessageMenu(",
        ],
        "org/telegram/messenger/MessageObject.java": ["public boolean isUnread()", "public boolean isContentUnread()", "public boolean canSetReaction()", "public boolean canForwardMessage()", "public boolean canEditMedia()", "public boolean canEditMessage(TLRPC.Chat chat)", "public boolean canEditMessageAnytime(TLRPC.Chat chat)", "public boolean canEditMessageScheduleTime(TLRPC.Chat chat)", "public boolean canDeleteMessage(boolean inScheduleMode,", "public boolean canStreamVideo()", "public void loadAnimatedEmojiDocument()"],
        "org/telegram/messenger/MessagesController.java": ["public void markMessageContentAsRead(", "public void addToViewsQueue(MessageObject"],
        "org/telegram/messenger/ChatMessagesMetadataController.java": ["public void checkMessages("],
        "org/telegram/messenger/MediaController.java": ["public boolean playMessage(final MessageObject messageObject, boolean silent)", "public boolean setPlaylist(ArrayList<MessageObject> messageObjects, MessageObject current, long mergeDialogId, boolean loadMusic, PlaylistGlobalSearchParams params, long topicId)"],
        "org/telegram/messenger/TranslateController.java": ["public static boolean isTranslatable(", "private void checkTranslation(MessageObject messageObject, boolean onScreen, boolean keepReply)"],
        "org/telegram/messenger/SendMessagesHelper.java": ["public void sendMessage(SendMessageParams", "public int sendMessage(\n", "public void sendReaction(", "public int sendVote(final MessageObject messageObject, final ArrayList<TLRPC.PollAnswer> answers, final Runnable finishRunnable, boolean processUpdates)", "public void sendCallback(final boolean cache, final MessageObject messageObject, final TL_keyboard.KeyboardButtonProto button, TLRPC.InputCheckPasswordSRP", "public int editMessage(MessageObject messageObject, String message,", "public void editMessage(MessageObject messageObject, TLRPC.TL_inputPollAnswer"],
        "org/telegram/messenger/FileLoader.java": ["private void loadFile(final TLRPC.Document"],
        "org/telegram/messenger/DownloadController.java": ["public boolean canDownloadMedia(MessageObject", "public int canDownloadMediaType(MessageObject messageObject)", "public int canDownloadMediaType(MessageObject messageObject, long overrideSize)"],
        "org/telegram/ui/Components/AnimatedEmojiSpan.java": ["public static EmojiGroupedSpans update(int cacheType, View view, boolean invalidateParent, EmojiGroupedSpans prev, boolean clone, Layout... layouts)"],
        "org/telegram/ui/Components/ReplyMessageLine.java": ["public int check(MessageObject messageObject,"],
        "org/telegram/ui/PhotoViewer.java": ["public boolean openPhoto(final MessageObject messageObject, final TLRPC.FileLocation"],
        "org/telegram/ui/Cells/ChatMessageCell.java": ["public boolean onTouchEvent(", "protected boolean onLongPress()", "void didPressButton(boolean animated, boolean video)", "private void setMessageContent(", "public boolean setCurrentDiceValue(", "public void setAvatar("],
    }
    count = 0
    for path, methods in audits.items():
        text = source(path)
        for method in methods:
            assert "isIceDeletedProjection" in body(text, method), (path, method)
            count += 1
    attached = body(adapter, "public void onViewAttachedToWindow(")
    assert "!message.isIceDeletedProjection" in attached
    assert "markMentionMessageAsRead" in attached
    image = source("org/telegram/messenger/ImageLoader.java")
    assert "boolean onlyCache = iceCacheOnly" in image and "boolean notCreateStream = cacheImage.iceCacheOnly" in image
    assert "isIceCacheOnly()" in image
    assert "isIceDeletedProjection" in body(source("org/telegram/messenger/ImageReceiver.java"), "public boolean isIceCacheOnly()")
    assert "isIceDeletedProjection ?" in source("org/telegram/ui/Cells/ChatMessageCell.java")
    assert "setVideoPath(path)" in actions and 'image.setImage(path,' in actions
    assert "removeDeletedMessageSnapshot(entry.dialogId, entry.id" in actions
    log = (ROOT / "STAGEB2_LOG.md").read_text()
    assert "Потребитель | Проверка флага | Принятое решение" in log
    assert log.count(" | ") >= 30
    print(f"PASS: {count} action/read/media/metadata consumer guards, canonical/UI isolation, TL and lifecycle boundaries")


def check_sql_and_jvm():
    storage = source("org/telegram/messenger/MessagesStorage.java")
    migration = source("org/telegram/messenger/DatabaseMigrationHelper.java")
    schema = re.search(r'"(CREATE TABLE icegram_deleted_messages\([^"]+)"', storage).group(1)
    query = re.search(r'"(SELECT id, account_id, dialog_id, mid, message_date, deleted_at, sender_id, text, media_type, media_path, tl_blob, tl_layer FROM icegram_deleted_messages[^"]+)"', storage).group(1)
    with tempfile.TemporaryDirectory(prefix="icegram-projection-") as directory:
        temp = Path(directory)
        classes = temp / "classes"
        classes.mkdir()
        subprocess.run(["javac", "-d", str(classes),
                        str(JAVA / "org/icegram/messenger/DeletedTimelineMerge.java"),
                        str(JAVA / "org/icegram/messenger/DeletedTimelinePositions.java"),
                        str(JAVA / "org/icegram/messenger/DeletedTimelineViewport.java"),
                        str(ROOT / "Tools/icegram/tests/DeletedTimelineViewportTest.java"),
                        str(ROOT / "Tools/icegram/tests/DeletedTimelineMergeTest.java")], check=True)
        subprocess.run(["java", "-cp", str(classes), "DeletedTimelineMergeTest"], check=True)
        subprocess.run(["java", "-cp", str(classes), "DeletedTimelineViewportTest"], check=True)
        database_path = temp / "archive.db"
        with sqlite3.connect(database_path) as database:
            database.execute("CREATE TABLE messages_v2(uid INTEGER, mid INTEGER, data BLOB)")
            database.execute("CREATE TABLE dialogs(did INTEGER, last_mid INTEGER, unread_count INTEGER)")
            database.execute("INSERT INTO messages_v2 VALUES(50,40,X'010203')")
            database.execute("INSERT INTO dialogs VALUES(50,40,7)")
            old_schema = schema.replace(", tl_blob BLOB, tl_layer INTEGER NOT NULL DEFAULT 0", "")
            database.execute(old_schema)
            database.execute("INSERT INTO icegram_deleted_messages(account_id,dialog_id,mid,message_date,deleted_at,sender_id,text) VALUES(0,50,20,200,500,9,'old caption')")
            for statement in re.findall(r'"(ALTER TABLE icegram_deleted_messages ADD COLUMN [^"]+)"', migration):
                database.execute(statement)
            assert database.execute("SELECT text,tl_blob,tl_layer FROM icegram_deleted_messages").fetchone() == ("old caption", None, 0)
            for statement in re.findall(r'"(CREATE INDEX IF NOT EXISTS icegram_deleted_messages_date_idx [^"]+)"', storage):
                database.execute(statement)
            for account, dialog, mid, date in [(0,50,30,200),(0,50,50,400),(0,50,5,50),(1,50,60,800),(0,51,70,900)]:
                database.execute("INSERT INTO icegram_deleted_messages(account_id,dialog_id,mid,message_date,deleted_at,sender_id,text,tl_blob,tl_layer) VALUES(?,?,?,?,500,9,'original',?,233)", (account, dialog, mid, date, b"saved-tl"))
            assert [row[3] for row in database.execute(query, (0,50,100,300))] == [30,20]
            assert [row[3] for row in database.execute(query, (1,50,0,2147483647))] == [60]
            assert [row[3] for row in database.execute(query, (0,51,0,2147483647))] == [70]
        with sqlite3.connect(database_path) as restarted:
            rows = list(restarted.execute(query, (0,50,0,2147483647)))
            assert [row[3] for row in rows] == [50,30,20,5]
            assert rows[0][10:] == (b"saved-tl", 233)
            fixture = temp / "snapshots.csv"
            fixture.write_text("\n".join(f"{row[3]},{row[4]}" for row in rows))
            command = ["java", "-cp", str(classes), "DeletedTimelineMergeTest", str(fixture)]
            first_open = subprocess.check_output(command, text=True)
            restarted_open = subprocess.check_output(command, text=True)
            assert first_open == restarted_open == "50,400\n40,300\n30,200\n20,200\n10,100\n5,50\n"
            for mid in range(1000, 1600):
                restarted.execute("INSERT INTO icegram_deleted_messages(account_id,dialog_id,mid,message_date,deleted_at,sender_id) VALUES(0,50,?,?,1,9)", (mid, mid))
            assert len(list(restarted.execute(query, (0,50,0,2147483647)))) == 200
            plan = str(list(restarted.execute("EXPLAIN QUERY PLAN " + query, (0,50,0,2147483647))))
            assert "icegram_deleted_messages_date_idx" in plan
            assert restarted.execute("SELECT * FROM messages_v2").fetchall() == [(50,40,b"\x01\x02\x03")]
            assert restarted.execute("SELECT * FROM dialogs").fetchall() == [(50,40,7)]
    print("PASS: actual additive migration/query/index, old text and blob persistence, account/dialog isolation, 200 cap; two fresh JVM restorations")


def check_scroll_regression():
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    projection = (JAVA / "org/icegram/messenger/DeletedMessageProjection.java").read_text()
    adapter = chat[chat.index("public class ChatActivityAdapter "):]
    apply = body(adapter, "private void applyIceTimeline(")
    assert apply.index("iceViewport.defer(scrolling || computing)") < apply.index("updateRowsInternal()")
    assert "getScrollState() != RecyclerView.SCROLL_STATE_IDLE" in apply
    assert "DiffUtil.calculateDiff" in apply and "super.notifyDataSetChanged" not in apply
    assert "setItemAnimator(null)" in apply and "super.notifyItemRangeInserted" in apply
    assert apply.count("scrollTo") == 1 and "iceViewport.offset()" in apply
    assert "iceCommittedKeys" in apply and "candidate.isIceDeletedProjection" in apply
    assert "getChildAdapterPosition(child)" in apply
    refresh = body(chat, "private void refreshIceDeletedProjection(")
    assert "scrollTo" not in refresh and "notifyDataSetChanged" not in refresh
    assert "scrollTo" not in projection
    merge = body(projection, "public ArrayList<MessageObject> merge(")
    assert "mergedReal.equals(real)) return display" in merge and "display = new ArrayList<>(real)" in merge
    assert "snapshots.equals(prepared)" in projection
    assert "NEXT_STABLE_ID.getAndDecrement()" in projection
    scrolled = body(chat, "public void onScrolled(RecyclerView recyclerView, int dx, int dy)")
    assert "refreshIceDeletedProjection" not in scrolled and "applyIceTimeline" not in scrolled
    assert "flushIceTimeline()" in body(chat, "public void onScrollStateChanged(RecyclerView recyclerView, int newState)")
    assert "iceDeletedProjection == null && !postponedScroll && scrollToMessageObject != null" in chat
    print("PASS: IDLE/coalescing, immutable display, one anchor restoration, range diff, merge cache and native-load double-scroll guards")


def main():
    check_scroll_regression()
    check_sql_and_jvm()
    check_structure()


if __name__ == "__main__":
    main()

package org.icegram.messenger;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

public final class DeletedMessageProjection {
    private final int account;
    private final long dialog;
    private final long owner;
    private final ArrayList<MessageObject> snapshots = new ArrayList<>();
    private final HashMap<Integer, MessageObject> dates = new HashMap<>();
    private final HashMap<Long, MessageObject.GroupedMessages> groups = new HashMap<>();
    private final IdentityHashMap<MessageObject, Integer> displayPositions = new IdentityHashMap<>();
    private final IdentityHashMap<MessageObject, Integer> realPositions = new IdentityHashMap<>();
    private ArrayList<MessageObject> display = new ArrayList<>();
    private List<MessageObject> real = new ArrayList<>();
    private int generation;
    private int requestedMin = -1;
    private int requestedMax = -1;
    private boolean closed;

    private static final DeletedTimelineMerge.Access<MessageObject> ACCESS = new DeletedTimelineMerge.Access<MessageObject>() {
        public int id(MessageObject message) { return message.getId(); }
        public int date(MessageObject message) { return message.messageOwner.date; }
        public boolean history(MessageObject message) {
            return message != null && message.messageOwner != null && message.getId() > 0
                    && !message.isDateObject && !message.isSponsored();
        }
    };

    public DeletedMessageProjection(int account, long dialog) {
        this.account = account;
        this.dialog = dialog;
        owner = UserConfig.getInstance(account).getClientUserId();
    }

    public static boolean allowed(int account, long dialog, boolean ambiguous) {
        return DeletedTimelineMerge.eligible(IcegramConfig.isDeletedProjectionEnabled(),
                IcegramConfig.isDeletedMessageMarkingEnabled(), DialogObject.isEncryptedDialog(dialog),
                false, IcegramConfig.isMessageHistoryExcluded(account, dialog), ambiguous,
                account, account, dialog, dialog);
    }

    public void refresh(List<MessageObject> real, boolean olderComplete, boolean newerComplete, boolean force, Runnable changed) {
        if (closed || !allowed(account, dialog, false)) return;
        int minimum = Integer.MAX_VALUE;
        int maximum = 0;
        for (MessageObject message : real) {
            if (!ACCESS.history(message)) continue;
            minimum = Math.min(minimum, message.messageOwner.date);
            maximum = Math.max(maximum, message.messageOwner.date);
        }
        int from = olderComplete ? 0 : minimum;
        int to = newerComplete ? Integer.MAX_VALUE : maximum;
        if (!force && from == requestedMin && to == requestedMax) return;
        requestedMin = from;
        requestedMax = to;
        int request = ++generation;
        HashMap<Long, MessageObject> cachedSnapshots = new HashMap<>();
        for (MessageObject object : snapshots) cachedSnapshots.put(object.iceDeletedSnapshot.id, object);
        MessagesStorage.getInstance(account).loadDeletedProjectionSnapshots(dialog, from, to, entries -> {
            ArrayList<MessageObject> prepared = new ArrayList<>();
            for (DeletedMessageEntry entry : entries) {
                MessageObject object = cachedSnapshots.get(entry.id);
                if (object == null) object = create(account, dialog, entry);
                if (object != null) prepared.add(object);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (closed || generation != request || owner != UserConfig.getInstance(account).getClientUserId()
                        || !allowed(account, dialog, false)) return;
                snapshots.clear();
                snapshots.addAll(prepared);
                changed.run();
            });
        });
    }

    public ArrayList<MessageObject> merge(ArrayList<MessageObject> real, boolean olderComplete, boolean newerComplete) {
        this.real = real;
        realPositions.clear();
        for (int index = 0; index < real.size(); index++) realPositions.put(real.get(index), index);
        if (snapshots.isEmpty()) {
            display = real;
        } else {
            ArrayList<MessageObject> content = new ArrayList<>();
            for (MessageObject message : real) {
                if (message.isDateObject) dates.put(message.dateKeyInt, message);
                else content.add(message);
            }
            content = DeletedTimelineMerge.merge(content, snapshots, ACCESS, olderComplete, newerComplete, DeletedTimelineMerge.LIMIT);
            display = new ArrayList<>();
            for (int index = 0; index < content.size(); index++) {
                MessageObject message = content.get(index);
                display.add(message);
                if (message.contentType == 2 || message.dateKey == null) continue;
                MessageObject next = index + 1 < content.size() ? content.get(index + 1) : null;
                if (next == null || next.dateKey != null && !message.dateKey.equals(next.dateKey)) {
                    MessageObject header = dates.get(message.dateKeyInt);
                    if (header == null) {
                        TLRPC.TL_message date = new TLRPC.TL_message();
                        date.date = message.messageOwner.date;
                        date.message = LocaleController.formatDateChat(date.date);
                        header = new MessageObject(account, date, false, false);
                        header.type = MessageObject.TYPE_DATE;
                        header.contentType = 1;
                        header.isDateObject = true;
                        header.stableId = -1800000000 + message.dateKeyInt;
                        dates.put(message.dateKeyInt, header);
                    }
                    display.add(header);
                }
            }
        }
        displayPositions.clear();
        groups.clear();
        for (int index = 0; index < display.size(); index++) {
            MessageObject message = display.get(index);
            displayPositions.put(message, index);
            if (message.isIceDeletedProjection && message.getGroupId() != 0) {
                MessageObject.GroupedMessages group = groups.get(message.getGroupId());
                if (group == null) {
                    group = new MessageObject.GroupedMessages();
                    group.groupId = message.getGroupId();
                    groups.put(group.groupId, group);
                }
                group.messages.add(message);
            }
        }
        for (MessageObject.GroupedMessages group : groups.values()) group.calculate();
        return display;
    }

    public int displayIndex(int realIndex) {
        if (realIndex < 0) return realIndex;
        if (realIndex >= real.size()) return display.size() + realIndex - real.size();
        Integer position = displayPositions.get(real.get(realIndex));
        return position == null ? Math.min(realIndex, display.size()) : position;
    }

    public int realIndex(int displayIndex) {
        if (displayIndex < 0) return displayIndex;
        if (displayIndex >= display.size()) return real.size() + displayIndex - display.size();
        for (int index = displayIndex; index < display.size(); index++) {
            Integer position = realPositions.get(display.get(index));
            if (position != null) return position;
        }
        return Math.max(0, real.size() - 1);
    }

    public MessageObject find(int messageId) {
        for (MessageObject message : display) {
            if (message.isIceDeletedProjection && message.getId() == messageId) return message;
        }
        return null;
    }

    public MessageObject.GroupedMessages group(MessageObject message) {
        MessageObject.GroupedMessages group = groups.get(message.getGroupId());
        return group != null && group.messages.size() > 1 ? group : null;
    }

    public void close() {
        closed = true;
        generation++;
        snapshots.clear();
        dates.clear();
        groups.clear();
        displayPositions.clear();
        realPositions.clear();
        display = new ArrayList<>();
        real = new ArrayList<>();
    }

    private static MessageObject create(int account, long dialog, DeletedMessageEntry entry) {
        if (entry.accountId != account || entry.dialogId != dialog || entry.messageId <= 0) return null;
        TLRPC.Message message = null;
        NativeByteBuffer buffer = null;
        try {
            if (entry.tlBlob != null && entry.tlBlob.length > 0 && entry.tlBlob.length <= 4 * 1024 * 1024 && entry.tlLayer > 0 && entry.tlLayer <= TLRPC.LAYER) {
                try {
                    buffer = new NativeByteBuffer(entry.tlBlob.length);
                    buffer.writeBytes(entry.tlBlob);
                    buffer.rewind();
                    message = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(false), false);
                    if (message != null) message.readAttachPath(buffer, UserConfig.getInstance(account).getClientUserId());
                } catch (Exception exception) {
                    message = null;
                    FileLog.e(exception);
                }
            }
            if (message != null) {
                TLRPC.MessageMedia media = MessageObject.getMedia(message);
                if (message.id != entry.messageId || message.ttl != 0 || message.ttl_period != 0
                        || media != null && media.ttl_seconds != 0 || MessageObject.isSecretMedia(message)
                        || MessageObject.isEphemeral(message) || message.reply_to != null && message.reply_to.forum_topic) return null;
            }
            if (message == null || message instanceof TLRPC.TL_messageService || message instanceof TLRPC.TL_messageEmpty) message = fallback(account, dialog, entry);
            message.dialog_id = dialog;
            message.id = entry.messageId;
            message.date = entry.messageDate;
            message.unread = false;
            message.media_unread = false;
            message.mentioned = false;
            message.reactions = null;
            message.reply_markup = null;
            message.replies = null;
            message.replyStory = null;
            message.send_state = 0;
            message.entities.removeIf(entity -> entity instanceof TLRPC.TL_messageEntityCustomEmoji);
            String localPath = entry.mediaPath;
            if (localPath == null || !new File(localPath).isFile()) {
                File cached = FileLoader.getInstance(account).getPathToMessage(message, false, false);
                localPath = cached != null && cached.isFile() ? cached.getAbsolutePath() : null;
            }
            message.attachPath = localPath == null ? "" : localPath;
            if (localPath == null && (message.media instanceof TLRPC.TL_messageMediaPhoto || message.media instanceof TLRPC.TL_messageMediaDocument)) {
                message.message = (message.message == null || message.message.isEmpty() ? "" : message.message + "\n")
                        + LocaleController.getString(R.string.IcegramDeletedMediaUnavailable);
            }
            MessageObject result = new MessageObject(account, message, false, true);
            result.isIceDeletedProjection = true;
            result.iceDeletedSnapshot = entry;
            if (message.grouped_id != 0) result.localGroupId = message.grouped_id ^ Long.MIN_VALUE;
            result.deletedExternally = true;
            result.stableId = (int) (-1000000000L - entry.id % 500000000L);
            result.mediaExists = localPath != null;
            result.attachPathExists = localPath != null;
            return result;
        } catch (Exception exception) {
            FileLog.e(exception);
            return null;
        } finally {
            if (buffer != null) buffer.reuse();
        }
    }

    private static TLRPC.Message fallback(int account, long dialog, DeletedMessageEntry entry) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.peer_id = MessagesController.getInstance(account).getPeer(dialog);
        message.from_id = MessagesController.getInstance(account).getPeer(entry.senderId);
        message.out = entry.senderId == UserConfig.getInstance(account).getClientUserId();
        message.message = entry.text == null ? "" : entry.text;
        int type = DeletedArchiveMedia.type(entry.mediaType, entry.mediaPath);
        if (type == DeletedArchiveMedia.PHOTO) {
            TLRPC.TL_messageMediaPhoto media = new TLRPC.TL_messageMediaPhoto();
            TLRPC.TL_photo photo = new TLRPC.TL_photo();
            photo.file_reference = new byte[0];
            TLRPC.TL_photoSize size = new TLRPC.TL_photoSize();
            size.type = "x";
            size.w = size.h = 512;
            size.location = new TLRPC.TL_fileLocationUnavailable();
            photo.sizes.add(size);
            media.photo = photo;
            message.media = media;
        } else if (type != DeletedArchiveMedia.NONE) {
            TLRPC.TL_messageMediaDocument media = new TLRPC.TL_messageMediaDocument();
            TLRPC.TL_document document = new TLRPC.TL_document();
            document.file_reference = new byte[0];
            document.mime_type = type == DeletedArchiveMedia.VIDEO ? "video/mp4" : "application/octet-stream";
            TLRPC.TL_documentAttributeFilename filename = new TLRPC.TL_documentAttributeFilename();
            filename.file_name = entry.mediaPath == null ? entry.mediaType : new File(entry.mediaPath).getName();
            document.attributes.add(filename);
            if (type == DeletedArchiveMedia.VIDEO) {
                TLRPC.TL_documentAttributeVideo video = new TLRPC.TL_documentAttributeVideo();
                video.w = video.h = 512;
                document.attributes.add(video);
            }
            media.document = document;
            message.media = media;
        }
        if (message.message.isEmpty() && type == DeletedArchiveMedia.NONE) message.message = LocaleController.getString(R.string.IcegramDeletedMark);
        return message;
    }
}

"""Exercise extracted production TL codecs and gift capture with explicit JVM client doubles."""
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
GIFT = JAVA / "org/icegram/messenger/gifts"


def class_source(source, name):
    match = re.search(r"    public static class " + re.escape(name) + r"\s", source)
    assert match, name
    start = source.index("{", match.start())
    depth = 1
    end = start + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


def dispatcher(base, names):
    cases = "".join(f"case {name}.constructor: result = new {name}(); break;" for name in names)
    return f"""public static {base} TLdeserialize(InputSerializedData input, int constructor, boolean exception) {{
        {base} result = null; switch(constructor) {{ {cases} }}
        return TLdeserialize({base}.class, result, input, constructor, exception);
    }} }}"""


def main():
    source = (JAVA / "org/telegram/tgnet/tl/TL_stars.java").read_text()
    tlrpc = (JAVA / "org/telegram/tgnet/TLRPC.java").read_text()
    gift_names = re.findall(r"public static class (TL_starGift(?:Unique)?(?:_layer\w+)?) extends", source)
    saved_names = re.findall(r"public static class (TL_savedStarGift(?:_layer\w+)?) extends", source)
    gift_base = class_source(source, "StarGift").split("        public AmountUtils.Amount", 1)[0]
    saved_base = class_source(source, "SavedStarGift").split("        public static SavedStarGift TLdeserialize", 1)[0]
    stars = """package org.telegram.tgnet.tl;
import java.util.ArrayList; import androidx.annotation.Nullable; import org.telegram.tgnet.*;
public class TL_stars {
""" + gift_base + 'public long getResellStars() { throw new AssertionError("optional resale not tested"); }' + dispatcher("StarGift", gift_names) + saved_base + dispatcher("SavedStarGift", saved_names)
    stars += "\n".join(class_source(source, name) for name in gift_names + saved_names)
    stars += class_source(source, "TL_starGiftBackground")
    stars += """
    public static class StarGiftAttribute extends TLObject {
        public int flags; public boolean crafted; public String name;
        public StarGiftAttributeRarity rarity;
        public static StarGiftAttribute TLdeserialize(InputSerializedData input, int constructor, boolean exception) {
            StarGiftAttribute result = constructor == starGiftAttributeModel.constructor ? new starGiftAttributeModel() : null;
            return TLdeserialize(StarGiftAttribute.class, result, input, constructor, exception);
        }
    }
    public static class StarGiftAttributeRarity extends TLObject {
        public static StarGiftAttributeRarity TLdeserialize(InputSerializedData input, int constructor, boolean exception) { return new StarGiftAttributeRarity(); }
        public void serializeToStream(OutputSerializedData output) { output.writeInt32(0x12345678); }
    }
    public static class StarsAmount extends TLObject {
        public static StarsAmount ofStars(long value) { return new StarsAmount(); }
        public static StarsAmount TLdeserialize(InputSerializedData input, int constructor, boolean exception) { throw new AssertionError("unused optional resale amount"); }
    }
""" + class_source(source, "starGiftAttributeModel") + "\n}"
    peer = class_source(tlrpc, "TL_peerUser")
    message = class_source(tlrpc, "TL_textWithEntities").split("        public static TL_textWithEntities TLJsonDeserialize", 1)[0] + "}"
    bold = class_source(tlrpc, "TL_messageEntityBold").split("        @Override public void serializeToJson", 1)[0] + "}"
    message = message.replace(" implements TLJsonBuilder.Serializable, TLJsonParser.Deserializable", "")
    bold = bold.replace(" implements TLJsonBuilder.Serializable, TLJsonParser.Deserializable", "")
    rpc = """package org.telegram.tgnet; import java.util.ArrayList;
public class TLRPC {
    public static class Peer extends TLObject {
        public long user_id, chat_id;
        public static Peer TLdeserialize(InputSerializedData input, int constructor, boolean exception) {
            return TLdeserialize(Peer.class, constructor == TL_peerUser.constructor ? new TL_peerUser() : null, input, constructor, exception);
        }
    }
    public static class PeerColor extends TLObject {
        public static PeerColor TLdeserialize(InputSerializedData input, int constructor, boolean exception) { throw new AssertionError("unused optional peer color"); }
    }
    public static class Document extends TLObject {
        public long id;
        public static Document TLdeserialize(InputSerializedData input, int constructor, boolean exception) {
            Document result = new Document(); result.id = input.readInt64(exception); return result;
        }
        public void serializeToStream(OutputSerializedData output) { output.writeInt32(0x11223344); output.writeInt64(id); }
    }
    public static class User { public String first_name, last_name, username; }
    public static class Chat { public String title, username; }
    public static class MessageEntity extends TLObject {
        public int offset, length;
        public static MessageEntity TLdeserialize(InputSerializedData input, int constructor, boolean exception) {
            return TLdeserialize(MessageEntity.class, constructor == TL_messageEntityBold.constructor ? new TL_messageEntityBold() : null, input, constructor, exception);
        }
    }
""" + peer + message + bold + "\n}"
    constants = "\n".join(re.findall(r"    public static final int FLAG_\d+\s*=.*?;", (JAVA / "org/telegram/tgnet/TLObject.java").read_text()))
    stubs = {
        "org/telegram/tgnet/tl/TL_stars.java": stars,
        "org/telegram/tgnet/TLRPC.java": rpc,
        "org/telegram/tgnet/TLObject.java": """package org.telegram.tgnet; public class TLObject {
""" + constants + """
            public static int setFlag(int flags, int flag, boolean value) { return value ? flags | flag : flags & ~flag; }
            public static boolean hasFlag(int flags, int flag) { return (flags & flag) != 0; }
            public void readParams(InputSerializedData input, boolean exception) {}
            public void serializeToStream(OutputSerializedData output) {}
            protected static <T extends TLObject> T TLdeserialize(Class<T> type, T value, InputSerializedData input, int constructor, boolean exception) {
                if (value == null) throw new RuntimeException("unexpected TL constructor " + constructor);
                value.readParams(input, exception); return value;
            }
        }""",
        "org/telegram/tgnet/NativeByteBuffer.java": "package org.telegram.tgnet; public class NativeByteBuffer {}",
        "org/telegram/tgnet/TlUtils.java": "package org.telegram.tgnet; public class TlUtils { public static void validateEntities(Object entities, String text) {} }",
        "org/telegram/tgnet/TLParseException.java": "package org.telegram.tgnet; public class TLParseException { public static void doThrowOrLog(InputSerializedData input, String type, int constructor, boolean exception) { throw new RuntimeException(type); } }",
        "org/telegram/messenger/BuildVars.java": "package org.telegram.messenger; public class BuildVars { public static final boolean LOGS_ENABLED = false; }",
        "org/telegram/messenger/FileLog.java": "package org.telegram.messenger; public class FileLog { public static void e(Object value) {} }",
        "org/telegram/messenger/Utilities.java": "package org.telegram.messenger; public class Utilities { public interface Callback<T> { void run(T value); } public interface CallbackReturn<T,R> { R run(T value); } }",
        "org/telegram/messenger/ContactsController.java": "package org.telegram.messenger; public class ContactsController { public static String formatName(String first, String last) { return first + \" \" + last; } }",
        "org/telegram/messenger/FileLoader.java": "package org.telegram.messenger; public class FileLoader { public static String getAttachFileName(org.telegram.tgnet.TLRPC.Document document) { return document.id + \".tgs\"; } }",
        "org/telegram/messenger/MessageObject.java": "package org.telegram.messenger; public class MessageObject { public static long getPeerId(org.telegram.tgnet.TLRPC.Peer peer) { return peer.user_id != 0 ? peer.user_id : -peer.chat_id; } }",
        "org/telegram/messenger/UserObject.java": "package org.telegram.messenger; public class UserObject { public static String getPublicUsername(org.telegram.tgnet.TLRPC.User user) { return user.username; } }",
        "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger; import org.telegram.tgnet.TLRPC;
public class MessagesController {
    public static int lookups;
    public static boolean cached = true;
    public static final TLRPC.User user = new TLRPC.User();
    public static MessagesController getInstance(int account) { return new MessagesController(); }
    public TLRPC.User getUser(long id) { lookups++; return cached ? user : null; }
    public TLRPC.Chat getChat(long id) { lookups++; return null; }
}""",
        "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    }
    with tempfile.TemporaryDirectory(prefix="icegram-gift-details-") as directory:
        temp = Path(directory)
        for path, text in stubs.items():
            target = temp / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)
        for name in ("SerializedData", "AbstractSerializedData", "InputSerializedData", "OutputSerializedData", "TLDataSourceType", "Vector"):
            shutil.copy(JAVA / f"org/telegram/tgnet/{name}.java", temp / f"org/telegram/tgnet/{name}.java")
        shutil.copy(ROOT / "Tools/icegram/tests/GiftDetailsJvmTest.java", temp / "GiftDetailsJvmTest.java")
        subprocess.run(["javac", "-d", str(temp), *map(str, temp.rglob("*.java")),
                        *[str(GIFT / (name + ".java")) for name in ("ProfileGiftArchiveTl", "ProfileGiftArchiveSender", "ProfileGiftArchiveCapture", "ProfileGiftArchiveDetails", "ProfileGiftArchiveIdentity", "ProfileGiftArchiveReconciler", "ProfileGiftArchivePresentation")]], check=True)
        subprocess.run(["java", "-cp", str(temp), "GiftDetailsJvmTest"], check=True)
    ui = JAVA / "org/icegram/ui/gifts"
    tile = (ui / "ProfileGiftArchiveTile.java").read_text()
    row = (ui / "ProfileGiftArchiveRow.java").read_text()
    card = (ui / "ProfileGiftArchiveUi.java").read_text()
    assert "setOrientation(VERTICAL)" in tile and "GiftSheet.GiftCell" not in tile
    assert tile.index("caption = line") < tile.index("sender = line") < tile.index("badge = line")
    for value in (tile, row):
        assert "LayoutHelper.WRAP_CONTENT" in value and "setOrientation(VERTICAL)" in value
        assert "sender.setClickable(canOpen)" in value
        assert "senderCanOpen(entry)" in value
        for forbidden in ("setTranslationY", "topMargin", "setY("):
            assert forbidden not in value
    assert "text.setSingleLine(true)" in tile and "text.setEllipsize(TextUtils.TruncateAt.END)" in tile
    assert "message.setMaxLines(2)" in row and "new ScrollView" in card
    assert "TypedValue.COMPLEX_UNIT_SP" in card and 'canvas.drawText("🎁"' in card
    assert "AndroidUtilities.addToClipboard(details.text)" in card
    assert 'message = field(content, fragment, details.text)' in card
    assert card.index("if (entry.senderHidden)") < card.index("getUser(entry.senderId)")
    assert "new File(entry.previewPath).isFile()" in card
    capture = (GIFT / "ProfileGiftArchiveCapture.java").read_text()
    assert "copy.from_id = null" in capture and "copy.flags &= ~2" in capture
    controller = (GIFT / "ProfileGiftArchiveController.java").read_text()
    assert "shouldArchiveGift(!saved.unsaved" not in controller
    for path in list(ui.glob("*.java")) + list(GIFT.glob("*.java")):
        text = path.read_text()
        for forbidden in ("sendRequest", "ConnectionsManager", "HttpURLConnection", "loadFullUser", "startForeground", "WakeLock", "AlarmManager", "readHistory", "messages_v2"):
            assert forbidden not in text, (path, forbidden)
    print("PASS: flow-layout/ellipsis/SP guards, exact gift text, hidden-sender short-circuit and no new network/service entry points")
    print(f"Production TL codec coverage: {len(gift_names)} gift variants, {len(saved_names)} saved-gift variants compiled; document/cache/user doubles are not Android/device tests")


if __name__ == "__main__":
    main()

"""Check the production offline native-sheet boundary; these are not Android/device tests."""
import hashlib
import re
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
SHEET = JAVA / "org/telegram/ui/Stars/StarGiftSheet.java"


def body(source, signature):
    start = source.index(signature) + len(signature)
    assert source[start:].lstrip().startswith("{"), signature
    start = source.index("{", start)
    depth = 1
    end = start + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start + 1:end - 1]


def digest(text):
    return hashlib.sha256(re.sub(r"\s+", " ", text).strip().encode()).hexdigest()


def main():
    sheet = SHEET.read_text()
    ui = (JAVA / "org/icegram/ui/gifts/ProfileGiftArchiveUi.java").read_text()
    content = (JAVA / "org/icegram/ui/gifts/ProfileGiftArchiveSheetContent.java").read_text()
    sender = (JAVA / "org/icegram/messenger/gifts/ProfileGiftArchiveSender.java").read_text()
    codec = (JAVA / "org/icegram/messenger/gifts/ProfileGiftArchiveTl.java").read_text()
    config = (JAVA / "org/icegram/messenger/IcegramConfig.java").read_text()
    screen = (JAVA / "com/exteragram/messenger/preferences/ProfileGiftArchiveActivity.kt").read_text()
    container = (JAVA / "org/telegram/ui/Gifts/ProfileGiftsContainer.java").read_text()
    archive = sheet.split("    private void bindArchive(", 1)[1].split("    @Override", 1)[0]
    factory = sheet.split("    public static StarGiftSheet forArchive(", 1)[1].split("    private void bindArchive(", 1)[0]
    top = body(sheet, "private void setArchiveGift(int account, TL_stars.StarGift gift)")
    forbidden = (
        "sendRequest", "ConnectionsManager", "StarsController.getInstance", "getInputPeer", "getInputUser",
        "saveStarGift", "convertStarGift", "upgradeStarGift", "transferStarGift", "updateStarGiftPrice",
        "toggleStarGiftPinned", "togglePinned", "sendStarsForm", "getPaymentForm", "new GiftSheet(",
        "SendGiftSheet", "UserSelectorBottomSheet", "loadFullUser", "resolveUsername", "loadUser",
        "getUserStarGift", "getUniqueStarGift", "setGiftImage", ".setGift(", "addRowUser", "replaceAnimatedEmoji",
        "getForDocument", "getForUser", "getForPhoto", "setForUserOrChat", "startForeground", "WakeLock", "AlarmManager",
    )
    for label, source in (("binder", archive), ("factory", factory), ("top", top), ("content", content), ("sender", sender), ("codec", codec)):
        for token in forbidden:
            assert token not in source, (label, token)
    assert "resources, null, true)" in factory and "sheet.bindArchive(" in factory
    assert "private final boolean archiveMode;" in sheet
    assert "resourcesProvider, parentDecorView, false);" in sheet
    assert "if (archiveMode) {\n            super.show();\n            return;\n        }" in body(sheet, "public void show()")
    assert "if (!archiveMode) NotificationCenter" in body(sheet, "public void onAttachedToWindow()")
    assert "!archiveMode && (backdrop[0] != null || showOptions)" in sheet
    assert "if (archiveMode && page != PAGE_INFO) return;" in sheet
    assert "if (archiveMode) return null;" in body(sheet, "private TL_stars.InputSavedStarGift getInputStarGift()")
    for name in ("openCrafting", "onMenuPressed", "showGiftOfferSheet", "openSetAsTheme", "onWearPressed", "toggleWear",
                 "onSharePressed", "onUpdatePriceClick", "onResellPressed", "onWalletCardPressed", "onWalletColorPressed",
                 "showDeleteDescriptionAlert", "repollMessage", "repollSavedStarGift", "openAsLearnMore", "convert",
                 "deleteGift", "toggleShow", "openUpgrade", "openUpgradeAfter", "openUpgradePrices", "doUpgrade",
                 "onTransferClick", "openTransfer", "toggleWalletDisplay", "setWalletDisplayed", "openWalletTransfer",
                 "openTransferAlert", "doTransfer", "onBuyPressed", "didReceivedNotification"):
        assert re.search(r"    (?:public|private) void " + name + r"\([^\n]*\) \{\n        if \(archiveMode\) return;", sheet), name
    for signature in (
        "public StarGiftSheet set(TL_stars.SavedStarGift savedStarGift, StarsController.IGiftsList list)",
        "public StarGiftSheet set(MessageObject messageObject, StarsController.IGiftsList list)",
        "public StarGiftSheet set(String slug, TL_stars.TL_starGiftUnique gift, StarsController.IGiftsList list)",
    ):
        assert body(sheet, signature).lstrip().startswith("if (archiveMode) return this;"), signature
    for name in ("hasNeighbour", "canTransfer", "showCraft", "canCraft", "canSomeoneConvert", "canConvert", "canDelete"):
        assert re.search(r"    (?:public|private) boolean " + name + r"\([^\n]*\) \{\n        if \(archiveMode\) return false;", sheet), name
    for action in ("buttons", "colorButton", "optionsView", "craftView", "resellPriceView", "collectionReleasedView"):
        assert action in top and "setOnClickListener(null)" in top
    assert "walletDisplayLayout.setOnClickListener(null)" in archive and "actionView.setVisibility(View.GONE)" in archive
    assert "IcegramGiftArchiveCopyGiftText" in archive and "IcegramProfileGiftArchiveRemove" in archive
    assert "button.setText(getString(R.string.OK)" in archive and "AndroidUtilities.addToClipboard(text)" in archive
    assert "afterTableTextView.setText(org.icegram.ui.gifts.ProfileGiftArchiveSheetContent.notice(entry))" in archive
    assert "entry.isMissing() ? entry.missingAt : entry.lastSeenAt" in content
    assert "cached.isFile()" in content and "ImageLocation.getForPath(cached.getAbsolutePath())" in content
    assert '"application/x-tgsticker".equals(document.mime_type) ? "tgs"' in content
    assert "setAllowStartLottieAnimation(true)" in content and "ProfileGiftArchiveUi.placeholder()" in content
    assert "avatar.setImageDrawable(" in content and "new AvatarDrawable(" in content
    assert "table.addFullRow(message)" in content and "TL_messageEntityCustomEmoji" not in content
    assert sender.index("if (entry.senderHidden || gift.name_hidden)") < sender.index("cache.getUser(sender)")
    assert "sender != entry.senderId" in sender and "user != null || chat != null" in sender
    assert "entry.details.senderUsername" in sender
    assert "StarsTransactionHidden" in content and "IcegramGiftArchiveSenderChoice" in content
    assert "sender.username.isEmpty()" in content and "IcegramGiftArchiveUnknownSender" in content
    dispatch = body(ui, "public static void showEntry(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry)")
    assert dispatch.index("isProfileGiftArchiveNativeViewEnabled()") < dispatch.index("ProfileGiftArchiveTl.deserialize(")
    assert dispatch.index("if (gift != null)") < dispatch.index("StarGiftSheet.forArchive(") < dispatch.index("showTextEntry(")
    assert "catch (RuntimeException invalid)" in dispatch and "getUserOrChat(senderId) == null" in dispatch
    assert 'getBoolean("profile_gift_archive_native_view", true)' in config
    setter = body(config, "public static void setProfileGiftArchiveNativeViewEnabled(boolean enabled)")
    assert "putBoolean" in setter and "Controller" not in setter and "onSettingsChanged" not in setter
    assert screen.count("uCheck(Item.NATIVE_VIEW") == 2 and "setProfileGiftArchiveNativeViewEnabled(enabled)" in screen
    assert "ProfileGiftArchiveUi.showEntry" in container and "ProfileGiftArchiveUi.showEntry" in screen
    press = container.split("public boolean onItemLongPress(", 1)[1]
    assert press.index("ProfileGiftArchiveUi.showRemove") < press.index("if (list == null) return false;")
    assert "ProfileGiftArchiveUi.showRemove" in screen
    assert "version != FORMAT_VERSION" in codec and "input.remaining() != 0" in codec and "Arrays.equals(blob, serialize(gift))" in codec
    assert codec.count("catch (Exception invalid)") == 2
    for locale, notice, hidden in (("values", "From the local archive:", "The sender chose to hide their name"),
                                  ("values-ru", "Из локального архива:", "Отправитель выбрал скрыть имя")):
        resources = {item.get("name"): "".join(item.itertext()) for item in ET.parse(ROOT / "TMessagesProj/src/main/res" / locale / "icegram.xml").getroot()}
        assert resources["IcegramGiftArchiveNativeNotice"].startswith(notice)
        assert "%1$s" in resources["IcegramGiftArchiveNativeNotice"]
        assert resources["IcegramGiftArchiveSenderChoice"] == hidden
        assert resources["IcegramGiftArchiveCopyGiftText"] and resources["IcegramGiftArchiveNativeView"]
    normal_hashes = {
        'public StarGiftSheet(Context context, int currentAccount, long dialogId, Theme.ResourcesProvider resourcesProvider)': 'cba78c0ed5fed5c5179002d7b3bde3be0e6fb37960316530e9910de40f4c3d86',
        'private StarGiftSheet(Context context, int currentAccount, long dialogId, Theme.ResourcesProvider resourcesProvider, View parentDecorView, boolean archiveMode)': 'bb36f8ab172f399213c7271d2d1727f925e7d444a44bcd2f9f8608e17fb4d74e',
        'public StarGiftSheet set(TL_stars.SavedStarGift savedStarGift, StarsController.IGiftsList list)': 'e0db70fc9aeeda25a3e047893cc18f7172d2fa4ae656b01a5b0231a9cb7a87a1',
        'public StarGiftSheet set(MessageObject messageObject, StarsController.IGiftsList list)': 'fab328b18007fac9610fa014707fab5a5458f90c98e8fc5fa2e5689891a423eb',
        'public void set(TL_stars.TL_starGiftUnique gift, boolean refunded, TLObject fromObject, TLRPC.TL_textWithEntities message)': '1fc6d6ef544e33d5c9c9b459376e8a42051adb6457cbf7570207c4b6feda2214',
        'public void show()': 'f237935d8d2746e5dd244d59855ba3e081e98d732f83b41f000eb3288e7e32da',
    }
    for signature, expected in normal_hashes.items():
        actual = body(sheet, signature).replace("\n        if (archiveMode) return this;", "", 1).replace("\n        if (archiveMode) return;", "", 1)
        actual = actual.replace("\n        this.archiveMode = archiveMode;", "", 1)
        if signature == "public void show()":
            actual = actual.replace("\n        if (archiveMode) {\n            super.show();\n            return;\n        }", "", 1)
        assert digest(actual) == expected, ("non-archive path changed", signature)
    fallback = body(ui, "private static void showTextEntry(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry)")
    assert digest(fallback) == "193e136013db2a3cda6c54f353b960b3bf7cee7e71f542395239a2ba2a440986", "legacy dialog content changed"
    print("PASS: native archive actions/requests unreachable, local sticker only, sender cache/hidden guards, notice/buttons, default/off/fallback and both entry points")
    print(f"PASS: {len(normal_hashes)} normal constructor/set/show method bodies match pre-FEATURES6 digests after removing archive-only guards; legacy text dialog unchanged")


if __name__ == "__main__":
    main()

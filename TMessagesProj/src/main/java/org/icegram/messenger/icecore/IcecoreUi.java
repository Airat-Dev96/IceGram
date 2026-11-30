package org.icegram.messenger.icecore;

import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.AnimatedEmojiDrawable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static org.icegram.messenger.icecore.IcecoreConfig.Option.*;

public final class IcecoreUi {
    private static final Map<IcecoreConfig.Option, String[]> LABELS = new HashMap<>();

    static {
        LABELS.put(HIDE_PREMIUM_ROW, new String[]{"TelegramPremium"});
        LABELS.put(HIDE_STARS_ROW, new String[]{"TelegramStars", "MyStars"});
        LABELS.put(HIDE_WALLET, new String[]{"Wallet", "WalletTitle", "GramWallet", "TonWallet"});
        LABELS.put(HIDE_BUSINESS, new String[]{"TelegramBusiness", "Business", "BusinessLocation", "BusinessHours", "BusinessHoursProfile", "BusinessGreetingMessages"});
        LABELS.put(HIDE_SEND_GIFT, new String[]{"SendAGift", "ProfileSendAGift", "ProfileSendAGiftToChannel"});
        LABELS.put(HIDE_PROFILE_BALANCE, new String[]{"GramEarnings", "StarsBalance", "BotStarsBalance", "BotTonBalance", "Monetization"});
        LABELS.put(HIDE_BOOST_GROUP, new String[]{"BoostingBoostGroup", "BoostingBoostChannel", "Boosts", "BoostChannel"});
        LABELS.put(HIDE_LIVE_STREAM, new String[]{"StartVoipChannel", "StartVoipChat", "StartVideoChat", "LiveStream"});
        LABELS.put(HIDE_ARCHIVED_STORIES, new String[]{"ArchivedStories", "OpenChannelArchiveStories", "ProfileStoriesArchive"});
        LABELS.put(HIDE_ADD_SHORTCUT, new String[]{"AddShortcut"});
        LABELS.put(HIDE_ACTION_REPORT, new String[]{"ReportChat", "ReportChatTitle", "Report"});
        LABELS.put(HIDE_ACTION_CLEAR, new String[]{"ClearHistory", "ClearHistoryForTheseDays"});
        LABELS.put(HIDE_HELP, new String[]{"SettingsHelp", "AskAQuestion", "TelegramFAQ", "PrivacyPolicy"});
        LABELS.put(HIDE_DRAWER_CONTACTS, new String[]{"Contacts"});
        LABELS.put(HIDE_DRAWER_CALLS, new String[]{"Calls"});
        LABELS.put(HIDE_DRAWER_SAVED, new String[]{"SavedMessages"});
        LABELS.put(HIDE_TODO, new String[]{"TodoList", "Todo", "Checklist"});
        LABELS.put(HIDE_ARTICLES, new String[]{"Article", "CreateArticle", "Articles"});
        LABELS.put(HIDE_AI_SUMMARIZE, new String[]{"Summarize", "SummarizeChat", "AiSummarize"});
    }

    private IcecoreUi() {}

    public static boolean hideText(CharSequence text) {
        if (TextUtils.isEmpty(text)) return false;
        for (Map.Entry<IcecoreConfig.Option, String[]> entry : LABELS.entrySet()) {
            if (!IcecoreConfig.enabled(entry.getKey())) continue;
            for (String name : entry.getValue()) {
                int resource = ApplicationLoader.applicationContext.getResources().getIdentifier(name, "string", ApplicationLoader.applicationContext.getPackageName());
                if (resource != 0 && TextUtils.equals(text, LocaleController.getString(name, resource))) return true;
            }
        }
        return false;
    }

    public static boolean hideCard(MessageObject message) {
        if (message == null || message.messageOwner == null) return false;
        if (IcecoreConfig.enabled(HIDE_COMMUNITY_CARDS) && message.type == MessageObject.TYPE_COMMUNITY_CHANGED) return true;
        if (IcecoreConfig.enabled(HIDE_SPONSORED) && message.isSponsored()) return true;
        String action = message.messageOwner.action == null ? "" : message.messageOwner.action.getClass().getSimpleName();
        if (IcecoreConfig.enabled(HIDE_GIFT_CARDS) && action.contains("Gift")) return true;
        if (IcecoreConfig.enabled(HIDE_TRANSFER_CARDS) && (action.contains("Transfer") || action.contains("PaymentSent"))) return true;
        return IcecoreConfig.enabled(HIDE_GIVEAWAY_CARDS) && (action.contains("Giveaway") || message.type == MessageObject.TYPE_GIVEAWAY || message.type == MessageObject.TYPE_GIVEAWAY_RESULTS);
    }

    public static String forwardDate(MessageObject message) {
        if (!IcecoreConfig.enabled(FORWARD_DATE) || message == null || message.messageOwner == null || message.messageOwner.fwd_from == null) return null;
        return IcecoreForwardDate.format(message.messageOwner.fwd_from.date, LocaleController.getInstance().getCurrentLocale(), java.util.TimeZone.getDefault());
    }

    public static boolean hideStories() { return IcecoreConfig.enabled(HIDE_STORIES); }

    public static boolean premiumEmoji(int account, String code) {
        if (code == null || !code.startsWith("animated_")) return false;
        try {
            TLRPC.Document document = AnimatedEmojiDrawable.findDocument(account, Long.parseLong(code.substring(9)));
            return document != null && !MessageObject.isFreeEmoji(document);
        } catch (NumberFormatException ignored) { return false; }
    }

    public static ArrayList<TLRPC.Document> filterStickers(ArrayList<TLRPC.Document> documents) {
        if (!IcecoreConfig.enabled(HIDE_PREMIUM_STICKERS)) return documents;
        ArrayList<TLRPC.Document> filtered = new ArrayList<>(documents);
        filtered.removeIf(MessageObject::isPremiumSticker);
        return filtered;
    }
}

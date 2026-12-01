package org.icegram.messenger.icecore;

import android.content.Context;
import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import java.util.EnumSet;

public final class IcecoreConfig {
    public enum Option {
        LIGHT_BACKGROUND("Background", R.string.IcecoreLIGHT_BACKGROUNDTitle, R.string.IcecoreLIGHT_BACKGROUNDInfo),
        ADAPTIVE_MEMORY("Background", R.string.IcecoreADAPTIVE_MEMORYTitle, R.string.IcecoreADAPTIVE_MEMORYInfo),
        SMART_HISTORY("Background", R.string.IcecoreSMART_HISTORYTitle, R.string.IcecoreSMART_HISTORYInfo),
        FAST_RETURN("Background", R.string.IcecoreFAST_RETURNTitle, R.string.IcecoreFAST_RETURNInfo),
        PRIORITY_SEND("Sending", R.string.IcecorePRIORITY_SENDTitle, R.string.IcecorePRIORITY_SENDInfo),
        OPTIMIZED_QUEUE("Sending", R.string.IcecoreOPTIMIZED_QUEUETitle, R.string.IcecoreOPTIMIZED_QUEUEInfo),
        RESUME_SEND("Sending", R.string.IcecoreRESUME_SENDTitle, R.string.IcecoreRESUME_SENDInfo),
        AUTO_XRAY("Connection", R.string.IcecoreAUTO_XRAYTitle, R.string.IcecoreAUTO_XRAYInfo),
        AUTO_MTPROTO("Connection", R.string.IcecoreAUTO_MTPROTOTitle, R.string.IcecoreAUTO_MTPROTOInfo),
        CHECK_CONNECTION("Connection", R.string.IcecoreCHECK_CONNECTIONTitle, R.string.IcecoreCHECK_CONNECTIONInfo),
        REMEMBER_ROUTE("Connection", R.string.IcecoreREMEMBER_ROUTETitle, R.string.IcecoreREMEMBER_ROUTEInfo),
        AUTO_RECONNECT("Connection", R.string.IcecoreAUTO_RECONNECTTitle, R.string.IcecoreAUTO_RECONNECTInfo),
        AUTO_CHECK_PROXY("Proxies", R.string.IcecoreAUTO_CHECK_PROXYTitle, R.string.IcecoreAUTO_CHECK_PROXYInfo),
        AUTO_SUBSCRIPTIONS("Proxies", R.string.IcecoreAUTO_SUBSCRIPTIONSTitle, R.string.IcecoreAUTO_SUBSCRIPTIONSInfo),
        DIRECT_SUBSCRIPTIONS("Proxies", R.string.IcecoreDIRECT_SUBSCRIPTIONSTitle, R.string.IcecoreDIRECT_SUBSCRIPTIONSInfo),
        SORT_PROXIES("Proxies", R.string.IcecoreSORT_PROXIESTitle, R.string.IcecoreSORT_PROXIESInfo),
        FORWARD_DATE("Extensions", R.string.IcecoreFORWARD_DATETitle, R.string.IcecoreFORWARD_DATEInfo),
        FORWARDS_COUNTER("Extensions", R.string.IcecoreFORWARDS_COUNTERTitle, R.string.IcecoreFORWARDS_COUNTERInfo),
        HIDE_PREMIUM_ROW("Paid", R.string.IcecoreHIDE_PREMIUM_ROWTitle, R.string.IcecoreHIDE_PREMIUM_ROWInfo),
        HIDE_STARS_ROW("Paid", R.string.IcecoreHIDE_STARS_ROWTitle, R.string.IcecoreHIDE_STARS_ROWInfo),
        HIDE_WALLET("Paid", R.string.IcecoreHIDE_WALLETTitle, R.string.IcecoreHIDE_WALLETInfo),
        HIDE_BUSINESS("Paid", R.string.IcecoreHIDE_BUSINESSTitle, R.string.IcecoreHIDE_BUSINESSInfo),
        HIDE_SEND_GIFT("Paid", R.string.IcecoreHIDE_SEND_GIFTTitle, R.string.IcecoreHIDE_SEND_GIFTInfo),
        HIDE_PREMIUM_BADGE("Paid", R.string.IcecoreHIDE_PREMIUM_BADGETitle, R.string.IcecoreHIDE_PREMIUM_BADGEInfo),
        HIDE_BOOST_BADGE("Paid", R.string.IcecoreHIDE_BOOST_BADGETitle, R.string.IcecoreHIDE_BOOST_BADGEInfo),
        HIDE_PREMIUM_SUGGESTIONS("Paid", R.string.IcecoreHIDE_PREMIUM_SUGGESTIONSTitle, R.string.IcecoreHIDE_PREMIUM_SUGGESTIONSInfo),
        HIDE_PREMIUM_SEARCH("Paid", R.string.IcecoreHIDE_PREMIUM_SEARCHTitle, R.string.IcecoreHIDE_PREMIUM_SEARCHInfo),
        HIDE_PREMIUM_EMOJI_KEYBOARD("Paid", R.string.IcecoreHIDE_PREMIUM_EMOJI_KEYBOARDTitle, R.string.IcecoreHIDE_PREMIUM_EMOJI_KEYBOARDInfo),
        HIDE_PREMIUM_EMOJI_REACTIONS("Paid", R.string.IcecoreHIDE_PREMIUM_EMOJI_REACTIONSTitle, R.string.IcecoreHIDE_PREMIUM_EMOJI_REACTIONSInfo),
        HIDE_PREMIUM_STICKERS("Paid", R.string.IcecoreHIDE_PREMIUM_STICKERSTitle, R.string.IcecoreHIDE_PREMIUM_STICKERSInfo),
        HIDE_STARS_RATING("Paid", R.string.IcecoreHIDE_STARS_RATINGTitle, R.string.IcecoreHIDE_STARS_RATINGInfo),
        HIDE_PROFILE_BALANCE("Profile", R.string.IcecoreHIDE_PROFILE_BALANCETitle, R.string.IcecoreHIDE_PROFILE_BALANCEInfo),
        HIDE_PROFILE_MUSIC("Profile", R.string.IcecoreHIDE_PROFILE_MUSICTitle, R.string.IcecoreHIDE_PROFILE_MUSICInfo),
        HIDE_STORIES_TAB("Profile", R.string.IcecoreHIDE_STORIES_TABTitle, R.string.IcecoreHIDE_STORIES_TABInfo),
        HIDE_GIFTS_TAB("Profile", R.string.IcecoreHIDE_GIFTS_TABTitle, R.string.IcecoreHIDE_GIFTS_TABInfo),
        HIDE_PROFILE_STORIES("Profile", R.string.IcecoreHIDE_PROFILE_STORIESTitle, R.string.IcecoreHIDE_PROFILE_STORIESInfo),
        HIDE_PROFILE_GIFT("Profile", R.string.IcecoreHIDE_PROFILE_GIFTTitle, R.string.IcecoreHIDE_PROFILE_GIFTInfo),
        HIDE_PROFILE_STREAM("Profile", R.string.IcecoreHIDE_PROFILE_STREAMTitle, R.string.IcecoreHIDE_PROFILE_STREAMInfo),
        HIDE_EDITOR_GIFTS("Profile", R.string.IcecoreHIDE_EDITOR_GIFTSTitle, R.string.IcecoreHIDE_EDITOR_GIFTSInfo),
        HIDE_PINNED_GIFTS("Profile", R.string.IcecoreHIDE_PINNED_GIFTSTitle, R.string.IcecoreHIDE_PINNED_GIFTSInfo),
        HIDE_PROFILE_BACKGROUND("Profile", R.string.IcecoreHIDE_PROFILE_BACKGROUNDTitle, R.string.IcecoreHIDE_PROFILE_BACKGROUNDInfo),
        HIDE_PROFILE_EMOJI("Profile", R.string.IcecoreHIDE_PROFILE_EMOJITitle, R.string.IcecoreHIDE_PROFILE_EMOJIInfo),
        HIDE_COLLECTIBLE_STATUS("Profile", R.string.IcecoreHIDE_COLLECTIBLE_STATUSTitle, R.string.IcecoreHIDE_COLLECTIBLE_STATUSInfo),
        HIDE_BOT_VERIFICATION("Profile", R.string.IcecoreHIDE_BOT_VERIFICATIONTitle, R.string.IcecoreHIDE_BOT_VERIFICATIONInfo),
        HIDE_GIFT_CARDS("Chat", R.string.IcecoreHIDE_GIFT_CARDSTitle, R.string.IcecoreHIDE_GIFT_CARDSInfo),
        HIDE_GIVEAWAY_CARDS("Chat", R.string.IcecoreHIDE_GIVEAWAY_CARDSTitle, R.string.IcecoreHIDE_GIVEAWAY_CARDSInfo),
        HIDE_TRANSFER_CARDS("Chat", R.string.IcecoreHIDE_TRANSFER_CARDSTitle, R.string.IcecoreHIDE_TRANSFER_CARDSInfo),
        HIDE_STAR_REACTION("Chat", R.string.IcecoreHIDE_STAR_REACTIONTitle, R.string.IcecoreHIDE_STAR_REACTIONInfo),
        HIDE_SPONSORED("Chat", R.string.IcecoreHIDE_SPONSOREDTitle, R.string.IcecoreHIDE_SPONSOREDInfo),
        HIDE_CHAT_GIFT("Chat", R.string.IcecoreHIDE_CHAT_GIFTTitle, R.string.IcecoreHIDE_CHAT_GIFTInfo),
        HIDE_ACTION_REPORT("Chat", R.string.IcecoreHIDE_ACTION_REPORTTitle, R.string.IcecoreHIDE_ACTION_REPORTInfo),
        HIDE_ACTION_CLEAR("Chat", R.string.IcecoreHIDE_ACTION_CLEARTitle, R.string.IcecoreHIDE_ACTION_CLEARInfo),
        HIDE_STORIES("Stories", R.string.IcecoreHIDE_STORIESTitle, R.string.IcecoreHIDE_STORIESInfo),
        HIDE_COMMUNITIES("Stories", R.string.IcecoreHIDE_COMMUNITIESTitle, R.string.IcecoreHIDE_COMMUNITIESInfo),
        HIDE_COMMUNITY_CARDS("Stories", R.string.IcecoreHIDE_COMMUNITY_CARDSTitle, R.string.IcecoreHIDE_COMMUNITY_CARDSInfo),
        HIDE_COMMUNITY_BADGES("Stories", R.string.IcecoreHIDE_COMMUNITY_BADGESTitle, R.string.IcecoreHIDE_COMMUNITY_BADGESInfo),
        HIDE_BOOST_GROUP("Menus", R.string.IcecoreHIDE_BOOST_GROUPTitle, R.string.IcecoreHIDE_BOOST_GROUPInfo),
        HIDE_LIVE_STREAM("Menus", R.string.IcecoreHIDE_LIVE_STREAMTitle, R.string.IcecoreHIDE_LIVE_STREAMInfo),
        HIDE_ARCHIVED_STORIES("Menus", R.string.IcecoreHIDE_ARCHIVED_STORIESTitle, R.string.IcecoreHIDE_ARCHIVED_STORIESInfo),
        HIDE_ADD_SHORTCUT("Menus", R.string.IcecoreHIDE_ADD_SHORTCUTTitle, R.string.IcecoreHIDE_ADD_SHORTCUTInfo),
        HIDE_GREETING("Menus", R.string.IcecoreHIDE_GREETINGTitle, R.string.IcecoreHIDE_GREETINGInfo),
        HIDE_HELP("Menus", R.string.IcecoreHIDE_HELPTitle, R.string.IcecoreHIDE_HELPInfo),
        HIDE_DRAWER_CONTACTS("Menus", R.string.IcecoreHIDE_DRAWER_CONTACTSTitle, R.string.IcecoreHIDE_DRAWER_CONTACTSInfo),
        HIDE_DRAWER_CALLS("Menus", R.string.IcecoreHIDE_DRAWER_CALLSTitle, R.string.IcecoreHIDE_DRAWER_CALLSInfo),
        HIDE_DRAWER_SAVED("Menus", R.string.IcecoreHIDE_DRAWER_SAVEDTitle, R.string.IcecoreHIDE_DRAWER_SAVEDInfo),
        HIDE_AI_BUTTON("Additional", R.string.IcecoreHIDE_AI_BUTTONTitle, R.string.IcecoreHIDE_AI_BUTTONInfo),
        HIDE_AI_SUMMARIZE("Additional", R.string.IcecoreHIDE_AI_SUMMARIZETitle, R.string.IcecoreHIDE_AI_SUMMARIZEInfo),
        HIDE_TODO("Additional", R.string.IcecoreHIDE_TODOTitle, R.string.IcecoreHIDE_TODOInfo),
        HIDE_ARTICLES("Additional", R.string.IcecoreHIDE_ARTICLESTitle, R.string.IcecoreHIDE_ARTICLESInfo),
        SIMPLE_ARTICLES("Additional", R.string.IcecoreSIMPLE_ARTICLESTitle, R.string.IcecoreSIMPLE_ARTICLESInfo),
        HIDE_EMOJI_SEARCH("Additional", R.string.IcecoreHIDE_EMOJI_SEARCHTitle, R.string.IcecoreHIDE_EMOJI_SEARCHInfo),
        HIDE_GROUP_STICKERS("Additional", R.string.IcecoreHIDE_GROUP_STICKERSTitle, R.string.IcecoreHIDE_GROUP_STICKERSInfo);

        public final String group;
        public final int title;
        public final int description;

        Option(String group, int title, int description) {
            this.group = group;
            this.title = title;
            this.description = description;
        }
    }

    private static volatile EnumSet<Option> selected;
    private static volatile int revision;

    private IcecoreConfig() {}

    public static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("icecore", Context.MODE_PRIVATE);
    }

    public static synchronized void initialize() {
        if (selected != null) return;
        EnumSet<Option> values = EnumSet.noneOf(Option.class);
        SharedPreferences preferences = preferences();
        for (Option option : Option.values()) if (preferences.getBoolean(option.name(), false)) values.add(option);
        selected = values;
    }

    public static boolean enabled(Option option) {
        if (selected == null) initialize();
        return selected.contains(option);
    }

    public static int revision() { return revision; }

    public static synchronized void reloadSettings() {
        selected = null;
        initialize();
        IcecoreLabConfig.reload();
        changed(null);
    }

    public static synchronized void set(Option option, boolean enabled) {
        initialize();
        EnumSet<Option> values = selected.clone();
        if (enabled) values.add(option); else values.remove(option);
        preferences().edit().putBoolean(option.name(), enabled).apply();
        selected = values;
        changed(option);
    }

    public static synchronized void reset() {
        preferences().edit().clear().apply();
        selected = EnumSet.noneOf(Option.class);
        IcecoreLabConfig.reload();
        IcecoreConnectivity.getInstance().clearHealth();
        changed(null);
    }

    private static void changed(Option option) {
        revision++;
        if (option == null || option.group.equals("Connection") || option.group.equals("Proxies")) {
            IcecoreConnectivity.getInstance().settingsChanged(option == null || option.group.equals("Connection"));
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated()) continue;
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, ~0);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
        }
    }
}

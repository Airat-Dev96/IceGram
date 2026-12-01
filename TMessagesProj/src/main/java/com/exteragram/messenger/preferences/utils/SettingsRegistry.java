/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.utils;

import android.text.TextUtils;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.ai.ui.activities.AiPreferencesActivity;
import com.exteragram.messenger.feed.ui.FeedChannelsActivity;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.ui.PluginsInfoActivity;
import com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity;
import com.exteragram.messenger.preferences.AutoProxyPreferencesActivity;
import com.exteragram.messenger.preferences.BasePreferencesActivity;
import com.exteragram.messenger.preferences.GeneralPreferencesActivity;
import com.exteragram.messenger.preferences.ExteraGramPreferencesActivity;
import com.exteragram.messenger.preferences.OtherPreferencesActivity;
import com.exteragram.messenger.preferences.*;
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity;
import com.exteragram.messenger.preferences.appearance.AppNavigationPreferencesActivity;
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity;
import com.exteragram.messenger.preferences.chats.InlineResultsPreferencesActivity;
import com.exteragram.messenger.preferences.chats.SwipeActionsPreferencesActivity;
import com.exteragram.messenger.utils.text.LocaleUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.icegram.messenger.SettingsSearchMatcher;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.ProfileActivity.SearchAdapter;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class SettingsRegistry {

    public static final String deeplinkPrefix = "exteraSettings";
    public static final String deeplinkPluginIdQueryKey = "p";
    public static final String deeplinkSettingQueryKey = "s";
    public static final String SHRUG_MAN = "🤷‍♂️";

    private final ConcurrentHashMap<Integer, Entry> preparedEntries = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Entry> entriesStringAlias = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, String> primaryAliases = new ConcurrentHashMap<>();
    private final Map<String, Supplier<? extends BasePreferencesActivity>> pageFactories = new LinkedHashMap<>();
    private static final Map<Class<? extends BaseFragment>, Integer> categoriesIcons = Map.ofEntries(
            Map.entry(ExteraGramPreferencesActivity.class, R.drawable.extera_outline),
            Map.entry(GeneralPreferencesActivity.class, R.drawable.msg_media),
            Map.entry(AppearancePreferencesActivity.class, R.drawable.msg_theme),
            Map.entry(ChatsPreferencesActivity.class, R.drawable.msg_discussion),
            Map.entry(PluginsInfoActivity.class, R.drawable.msg_plugins),
            Map.entry(OtherPreferencesActivity.class, R.drawable.msg_fave),
            Map.entry(AiPreferencesActivity.class, R.drawable.msg_bot),
            Map.entry(AppNavigationPreferencesActivity.class, R.drawable.msg_list),
            Map.entry(PillStackPreferencesActivity.class, R.drawable.outline_header_search),
            Map.entry(FeedChannelsActivity.class, R.drawable.ic_feed),
            Map.entry(SwipeActionsPreferencesActivity.class, R.drawable.menu_reply),
            Map.entry(InlineResultsPreferencesActivity.class, R.drawable.msg_calculator),
            Map.entry(AutoProxyPreferencesActivity.class, R.drawable.proxy_check)
    );

    public static List<String> newFeatures = List.of(
            // General
            "customSavePath",
            "defaultProfileTab",
            "disableNotificationDelay",

            // Chats
            "Camera-ExtendedSettings-StartWithWideAngle",
            "zoomSlider",
            "widePosts",
            "swipeActions",
            "swipeActionsLoop",
            "swipeActionsReversed",
            "aiFeatures",
            "inlineMathResult",
            "inlineCurrencyRates",
            "inlineUnitConversion",
            "inlineTimeZones",
            "stickerTime",

            // Appearance
            "hideDialogsSearchBar",
            "Appearance-M3Styles-ChatHeader",
            "Appearance-M3Styles-NavigationBar",
            "hideNavigationBarLabels",
            "Appearance-M3Styles-FloatingButton",
            "Appearance-Sections",
            "glassOutlineStyle",
            "glassMessageMenu",
            "pillStackCustom",

            // Feed
            "feedBottomTab",

            // AI
            "aiTemperature",
            "AI-Service-Reasoning"
    );

    private boolean entriesFetched;
    private String entriesLangCode;
    private int entriesAccount = -1;
    private boolean indexing;

    private void registerPage(Supplier<? extends BasePreferencesActivity> factory) {
        BasePreferencesActivity page = factory.get();
        pageFactories.put(page.getSettingsPageKey(), factory);
    }

    private void registerUnifiedPages() {
        pageFactories.clear();
        registerPage(MainPreferencesActivity::new);
        registerPage(ExteraGramPreferencesActivity::new);
        registerPage(IcegramPrivacyPreferencesActivity::new);
        registerPage(IcegramGhostPreferencesActivity::new);
        registerPage(MessageHistoryActivity::new);
        registerPage(GhostModeExceptionsActivity::new);
        registerPage(MessageHistoryExceptionsActivity::new);
        registerPage(DeletedMessagesActivity::new);
        registerPage(IcecorePreferencesActivity::new);
        registerPage(MemoryDownloadsPreferencesActivity::new);
        registerPage(UltraEconomyPreferencesActivity::new);
        registerPage(XrayPreferencesActivity::new);
        registerPage(XrayAutomationPreferencesActivity::new);
        for (IcegramCategoryPreferencesActivity.Page page : IcegramCategoryPreferencesActivity.Page.values()) {
            registerPage(() -> new IcegramCategoryPreferencesActivity(page));
        }
        for (String section : List.of("messages", "translation", "downloads", "profile", "archive", "notifications")) {
            registerPage(() -> new GeneralPreferencesActivity(section));
        }
        for (String group : List.of("Background", "Memory", "Sending", "Connection", "Proxies", "Extensions")) {
            registerPage(() -> new IcecorePreferencesActivity(false, group));
        }
        registerPage(() -> new IcecorePreferencesActivity(true, null));
        for (String group : List.of("Paid", "Profile", "Chat", "Stories", "Menus", "Additional")) {
            registerPage(() -> new IcecorePreferencesActivity(true, group));
        }
        for (IcecoreLabPreferencesActivity.Page page : IcecoreLabPreferencesActivity.Page.values()) {
            registerPage(() -> new IcecoreLabPreferencesActivity(page));
        }
        for (Class<? extends BaseFragment> type : categoriesIcons.keySet()) {
            if (type == GeneralPreferencesActivity.class || type == ExteraGramPreferencesActivity.class ||
                    !BasePreferencesActivity.class.isAssignableFrom(type)) continue;
            registerPage(() -> {
                try { return (BasePreferencesActivity) type.getDeclaredConstructor().newInstance(); }
                catch (Exception exception) { throw new IllegalStateException(exception); }
            });
        }
    }

    public void retainVisibleEntries(BasePreferencesActivity page, List<UItem> items) {
        Set<Integer> visible = items.stream().map(item -> item.id).collect(Collectors.toSet());
        preparedEntries.entrySet().removeIf(entry -> entry.getValue().pageKey.equals(page.getSettingsPageKey()) &&
                !visible.contains(entry.getValue().itemId));
    }

    public record SearchHit(int id, String title, String category, int icon, String pageKey, int itemId) { }

    public List<SearchHit> search(String query) {
        createEntriesIfNeeded();
        return preparedEntries.values().stream()
                .filter(entry -> !TextUtils.isEmpty(query) || entry.pageKey.equals(MainPreferencesActivity.class.getName()))
                .filter(entry -> SettingsSearchMatcher.matches(query, entry.title + " " + entry.subtext + " " + entry.keywords))
                .sorted(Comparator.comparing(Entry::subtext).thenComparing(Entry::title))
                .limit(150).map(entry -> new SearchHit(entry.guid, entry.title, entry.subtext, entry.icon, entry.pageKey, entry.itemId))
                .collect(Collectors.toList());
    }

    public void openSearchHit(SearchHit hit) { openPage(hit.pageKey, hit.itemId); }

    public static SettingsRegistry getInstance() {
        return SingletonHolder.INSTANCE;
    }

    public static boolean isValidForSearch(UItem item) {
        if (item.id == 0 || TextUtils.isEmpty(item.text)) {
            FileLog.e(String.format(
                    "[Extera] UItems with ID 0 or empty text cannot be added as search result. (UItem ID: %s; View type: %s; View: %s; Text: %s; Subtext: %s)",
                    item.id, item.viewType, item.view == null ? null : item.view.getClass().getName(), item.text, TextUtils.concat(item.subtext, item.animatedText)
            ));
            return false;
        }
        return true;
    }

    public static boolean isValidForLinkAliases(UItem item) {
        if (item.id == 0) {
            FileLog.e(String.format(
                    "[Extera] Cannot set link aliases for UItems with ID 0. (UItem ID: %s; View type: %s; View: %s; Text: %s; Subtext: %s)",
                    item.id, item.viewType, item.view == null ? null : item.view.getClass().getName(), item.text, TextUtils.concat(item.subtext, item.animatedText)
            ));
            return false;
        }
        return true;
    }

    public void addSearchEntry(BaseFragment fragment, UItem item) {
        if (!isValidForSearch(item))
            return;

        var entry = Entry.fromUItem(fragment, item);
        var guid = generateGUIDForUItem(fragment, item);
        if (!preparedEntries.containsKey(guid))
            FileLog.d("[Extera] Added an entry: " + entry);
        preparedEntries.putIfAbsent(entry.guid, entry);
    }

    public static boolean markAsNewFeature(String alias) {
        if (!newFeatures.contains(alias) || ExteraConfig.getDoNotMarkAsNew().contains(alias)) return false;

        Long timestamp = ExteraConfig.getNewFeaturesShowedAt().get(alias);
        if (timestamp == null || timestamp == 0L) {
            ExteraConfig.getNewFeaturesShowedAt().put(alias, System.currentTimeMillis());
            ExteraConfig.getEditor().putString("newFeaturesShowedAt", ExteraConfig.getGSON().toJson(ExteraConfig.getNewFeaturesShowedAt())).apply();
        } else if (Math.abs(System.currentTimeMillis() - timestamp) > TimeUnit.DAYS.toMillis(1)) {
            ExteraConfig.getNewFeaturesShowedAt().remove(alias);
            ExteraConfig.getEditor().putString("newFeaturesShowedAt", ExteraConfig.getGSON().toJson(ExteraConfig.getNewFeaturesShowedAt()));

            ExteraConfig.getDoNotMarkAsNew().add(alias);
            ExteraConfig.getEditor().putString("doNotMarkAsNew", ExteraConfig.getGSON().toJson(ExteraConfig.getDoNotMarkAsNew())).apply();
            return false;
        }
        return true;
    }

    public void addLinkAliasForOption(String alias, BaseFragment fragment, UItem item) {
        if (!isValidForLinkAliases(item))
            return;

        if (markAsNewFeature(alias) && item.text != null && item.text.length() > 0 && item.text.toString().charAt(item.text.toString().length() - 1) != 'd')
            item.text = LocaleUtils.applyNewSpan(item.text.toString());

        if (entriesStringAlias.containsKey(alias)) {
            FileLog.d("[Extera] Key '" + alias + "' already linked to an entry.");
            return;
        }

        var guid = generateGUIDForUItem(fragment, item);
        var entry = preparedEntries.get(guid);
        if (entry == null)
            entry = Entry.fromUItem(fragment, item);

        FileLog.d(String.format("[Extera] Added link alias %s for an entry %s", alias, entry));
        entriesStringAlias.put(alias, entry);
        primaryAliases.putIfAbsent(entry.guid, alias);
    }

    public void handleLink(String alias, String pluginId) {
        FileLog.d("[Extera] Setting link handler called with alias " + alias);
        if (pluginId != null && !TextUtils.isEmpty(pluginId)) {
            PluginsController.openPluginSettings(pluginId, alias);
            return;
        }

        createEntriesIfNeeded();

        var entry = entriesStringAlias.get(alias);
        if (entry == null) {
            onSettingNotFound();
            return;
        }

        FileLog.d("[Extera] Found entry for alias: " + entry);
        FileLog.d("[Extera] Opening fragment...");
        openPage(entry.pageKey, entry.itemId);
    }

    public void onSettingNotFound() {
        onSettingNotFound(LaunchActivity.getLastFragment());
    }

    public void onSettingNotFound(BaseFragment fragment) {
        BulletinFactory.of(fragment).createEmojiBulletin(SHRUG_MAN, LocaleController.getString(R.string.NoSuchSetting)).show();
    }

    public String getFirstSettingLink(BaseFragment fragment, UItem item) {
        var alias = primaryAliases.get(generateGUIDForUItem(fragment, item));
        if (alias == null)
            return null;
        return "https://t.me/" + deeplinkPrefix + "?" + deeplinkSettingQueryKey + "=" + alias;
    }

    public SearchAdapter.SearchResult[] getSearchResults(SearchAdapter searchAdapter) {
        createEntriesIfNeeded();
        return preparedEntries.values().stream()
                .map(e -> e.toSearchResult(searchAdapter))
                .toArray(SearchAdapter.SearchResult[]::new);
    }

    private int getCategoryIcon(Class<? extends BaseFragment> activity) {
        return Objects.requireNonNullElse(categoriesIcons.get(activity), R.drawable.ic_icegram_settings);
    }

    private BaseFragment initiateFragment(Class<? extends BaseFragment> fragmentClass) {
        try {
            var lastFragment = LaunchActivity.getLastFragment();
            if (lastFragment == null)
                return null;

            var fragment = fragmentClass.getDeclaredConstructor().newInstance();
            fragment.setParentFragment(lastFragment);
            fragment.createActionBar(lastFragment.getContext());
            return fragment;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private void openPage(String pageKey, Integer itemId) {
        var lastFragment = LaunchActivity.getLastFragment();
        if (lastFragment == null)
            return;

        BaseFragment openFragment;
        try {
            Supplier<? extends BasePreferencesActivity> factory = pageFactories.get(pageKey);
            openFragment = factory != null ? factory.get() : (BaseFragment) Class.forName(pageKey).getDeclaredConstructor().newInstance();
            openFragment.setCurrentAccount(lastFragment.getCurrentAccount());
        } catch (Exception e) {
            FileLog.e(e);
            return;
        }

        if (itemId != null && openFragment instanceof BasePreferencesActivity prefs)
            prefs.scrollToItem(itemId);
        AndroidUtilities.runOnUIThread(() -> lastFragment.presentFragment(openFragment));
    }

    public boolean isSearchIndexReady() {
        return entriesFetched && entriesAccount == UserConfig.selectedAccount && TextUtils.equals(entriesLangCode, getCurrentLangCode());
    }

    private static String getCurrentLangCode() {
        var localeInfo = LocaleController.getInstance().getCurrentLocaleInfo();
        return localeInfo == null ? "" : localeInfo.getKey();
    }

    private void createEntriesIfNeeded() {
        if (indexing) return;
        var langCode = getCurrentLangCode();
        if (isSearchIndexReady()) return;
        var host = LaunchActivity.getLastFragment();
        if (host == null || host.getParentLayout() == null || host.getContext() == null) return;
        indexing = true;
        try {
            preparedEntries.clear();
            entriesStringAlias.clear();
            primaryAliases.clear();
            registerUnifiedPages();
            for (Supplier<? extends BasePreferencesActivity> factory : pageFactories.values()) {
                try {
                    BasePreferencesActivity page = factory.get();
                    page.setCurrentAccount(host.getCurrentAccount());
                    page.setParentLayout(host.getParentLayout());
                    page.prepareSettingsSearch(host.getContext());
                } catch (Exception exception) { FileLog.e(exception); }
            }
            entriesFetched = true;
            entriesLangCode = langCode;
            entriesAccount = UserConfig.selectedAccount;
        } finally { indexing = false; }
    }

    private static int generateGUIDForUItem(BaseFragment fragment, UItem item) {
        return Objects.hash(fragment instanceof BasePreferencesActivity page ? page.getSettingsPageKey() : fragment.getClass().getName(), item.id);
    }

    private record Entry(int guid, int itemId, String title, String subtext, int icon,
                         String pageKey, String keywords) {

        public static Entry fromUItem(BaseFragment fragment, UItem item) {
            var fragmentClass = fragment.getClass();
            var text = item.text == null ? null : String.valueOf(item.text);
            var subtext = (fragment instanceof BasePreferencesActivity p) ? p.getTitle() : null;
            var icon = SettingsRegistry.getInstance().getCategoryIcon(fragmentClass);
            return new Entry(
                    generateGUIDForUItem(fragment, item), item.id, text, subtext == null ? "" : subtext, icon,
                    fragment instanceof BasePreferencesActivity page ? page.getSettingsPageKey() : fragmentClass.getName(),
                    String.valueOf(item.subtext) + (fragment instanceof IcegramGhostPreferencesActivity || fragment instanceof IcegramPrivacyPreferencesActivity
                            ? " AyuGram Аюграм ghost privacy призрак приватность локальная история" : "")
            );
        }

        public SearchAdapter.SearchResult toSearchResult(SearchAdapter adapter) {
            return adapter.new SearchResult(
                    guid, title, String.valueOf(itemId), subtext, icon,
                    () -> SettingsRegistry.getInstance().openPage(pageKey, itemId)
            );
        }
    }

    private static class SingletonHolder {
        private static final SettingsRegistry INSTANCE = new SettingsRegistry();
    }
}

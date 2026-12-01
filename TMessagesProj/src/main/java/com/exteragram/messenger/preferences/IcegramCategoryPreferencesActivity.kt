package com.exteragram.messenger.preferences

import android.view.View
import com.exteragram.messenger.*
import com.exteragram.messenger.ai.ui.activities.AiPreferencesActivity
import com.exteragram.messenger.feed.ui.FeedChannelsActivity
import com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.ui.PluginsActivity
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity
import org.icegram.messenger.IcegramConfig
import org.telegram.messenger.LiteMode
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.LiteModeSettingsActivity
import org.telegram.ui.NotificationsSettingsActivity
import java.util.ArrayList

class IcegramCategoryPreferencesActivity(private val page: Page = Page.MESSAGES) : BasePreferencesActivity() {
    enum class Page(val title: Int) {
        MESSAGES(R.string.UnifiedMessages), INTERFACE(R.string.UnifiedInterface),
        NOTIFICATIONS(R.string.NotificationsAndSounds), EXTENSIONS(R.string.UnifiedExtensions),
        ADDITIONAL(R.string.UnifiedAdditional)
    }
    private enum class Item {
        CHAT, DISPLAY, TRANSLATION, FORWARDING, SILENT, APPEARANCE, FILTERS, PROFILE,
        ARCHIVE, GIFTS, CLASSIC, ANIMATIONS, SPONSORED, NOTIFICATIONS, NOTIFICATION_OPTIONS,
        PLUGINS, AI, PILL, FEED, OTHER, STATS, XRAY_LICENSES, SOURCE, NOTICE
    }

    override fun getTitle(): String = getString(page.title)
    override fun getSettingsPageKey(): String = "icegram:${page.name}"

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        when (page) {
            Page.MESSAGES -> {
                items.add(uButton(Item.DISPLAY, getString(R.string.UnifiedMessageDisplay), R.drawable.msg_discussion, linkAlias = "general"))
                items.add(uButton(Item.CHAT, getString(R.string.UnifiedChatBehavior), R.drawable.msg_settings,
                    subtext = getString(R.string.UnifiedChatBehaviorInfo), linkAlias = "chats"))
                items.add(uButton(Item.FORWARDING, getString(R.string.UnifiedForwarding), R.drawable.msg_settings))
                items.add(uButton(Item.TRANSLATION, getString(R.string.TranslateMessages), R.drawable.msg_translate))
                items.add(uCheck(Item.SILENT, getString(R.string.IcegramSilentSend), IcegramConfig.isSilentSendEnabled(),
                    getString(R.string.IcegramSilentSendInfo)))
            }
            Page.INTERFACE -> {
                items.add(uButton(Item.APPEARANCE, getString(R.string.Appearance), R.drawable.msg_theme,
                    subtext = getString(R.string.UnifiedAppearanceInfo), linkAlias = "appearance"))
                items.add(uButton(Item.FILTERS, getString(R.string.UnifiedTelegramElements), R.drawable.msg_list,
                    subtext = getString(R.string.IcecoreUiInfo)))
                items.add(uButton(Item.PROFILE, getString(R.string.MainTabsProfile), R.drawable.msg_settings))
                items.add(uButton(Item.ARCHIVE, getString(R.string.ArchivedChats), R.drawable.msg_archive))
                items.add(uButton(Item.GIFTS, getString(R.string.IcegramProfileGiftArchive),
                    subtext = getString(R.string.IcegramProfileGiftArchiveInfo)))
                items.add(uButton(Item.CLASSIC, getString(R.string.IcegramClassicInterface), R.drawable.msg_theme,
                    subtext = getString(R.string.IcegramClassicInterfaceInfo)))
                items.add(uButton(Item.ANIMATIONS, getString(R.string.IcegramAnimationSettings), R.drawable.settings_power))
                items.add(uCheck(Item.SPONSORED, getString(R.string.IcegramHideChannelSponsored),
                    IcegramConfig.isHideChannelSponsoredMessagesEnabled(), getString(R.string.IcegramHideChannelSponsoredInfo)))
            }
            Page.NOTIFICATIONS -> {
                items.add(uButton(Item.NOTIFICATIONS, getString(R.string.NotificationsAndSounds), R.drawable.msg2_notifications,
                    subtext = getString(R.string.UnifiedNativeNotificationsInfo)))
                items.add(uButton(Item.NOTIFICATION_OPTIONS, getString(R.string.UnifiedNotificationOptions), R.drawable.msg_settings))
                items.add(UItem.asShadow(getString(R.string.UnifiedNotificationsAccountInfo)))
            }
            Page.EXTENSIONS -> {
                if (PluginsController.isPluginEngineSupported()) {
                    items.add(uButton(Item.PLUGINS, getString(R.string.Plugins), R.drawable.msg_plugins,
                        subtext = getString(R.string.IcegramPluginsKept), linkAlias = "plugins"))
                }
                items.add(uButton(Item.AI, getString(R.string.UnifiedAi), R.drawable.msg_bot))
                items.add(uButton(Item.PILL, getString(R.string.UnifiedWidgets), R.drawable.msg_settings))
                items.add(uButton(Item.FEED, getString(R.string.UnifiedFeed), R.drawable.ic_feed))
            }
            Page.ADDITIONAL -> {
                items.add(uButton(Item.OTHER, getString(R.string.UnifiedBackupCompatibility), R.drawable.msg_settings,
                    subtext = getString(R.string.UnifiedBackupCompatibilityInfo), linkAlias = "other"))
                items.add(uButton(Item.STATS, getString(R.string.IcegramStatsTitle), R.drawable.msg_settings))
                items.add(uButton(Item.XRAY_LICENSES, getString(R.string.IcegramXrayCredits), R.drawable.msg_info))
                items.add(uButton(Item.SOURCE, getString(R.string.IcegramAttribution), R.drawable.msg_info,
                    subtext = IcegramConfig.UPSTREAM_URL, linkAlias = "sourceCode"))
                items.add(uButton(Item.NOTICE, getString(R.string.UnifiedCredits), R.drawable.msg_info))
                items.add(UItem.asShadow(getString(R.string.IcegramForkInfo)))
            }
        }
        if (items.lastOrNull()?.viewType != UniversalAdapter.VIEW_TYPE_SHADOW) items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (Item.entries.getOrNull(item.id - 1)) {
            Item.CHAT -> presentFragment(ChatsPreferencesActivity())
            Item.DISPLAY -> presentFragment(GeneralPreferencesActivity("messages"))
            Item.TRANSLATION -> presentFragment(GeneralPreferencesActivity("translation"))
            Item.FORWARDING -> presentFragment(IcecorePreferencesActivity(false, "Extensions"))
            Item.SILENT -> toggleBooleanSettingAndRefresh(item) { IcegramConfig.setSilentSendEnabled(it) }
            Item.APPEARANCE -> presentFragment(AppearancePreferencesActivity())
            Item.FILTERS -> presentFragment(IcecorePreferencesActivity(true))
            Item.PROFILE -> presentFragment(GeneralPreferencesActivity("profile"))
            Item.ARCHIVE -> presentFragment(GeneralPreferencesActivity("archive"))
            Item.GIFTS -> presentFragment(ProfileGiftArchiveActivity(0L, currentAccount))
            Item.CLASSIC -> {
                newLoadingStyle = false
                newSliderStyle = false
                newSwitchStyle = false
                newChatHeaderStyle = false
                newNavigationBarStyle = false
                newFabStyle = false
                newProfileActionsStyle = false
                newPlayerStyle = false
                gooeyAvatarAnimation = false
                glassMessageMenu = false
                glassOutlineStyle = GlassOutlineStyle.HIDDEN
                headerBlurStyle = HeaderBlurStyle.DEFAULT
                dividerStyle = DividerStyle.LINE
                sectionRadius = 4f
                squareFab = true
                LiteMode.setAllFlags(LiteMode.getValue(true) and LiteMode.FLAG_LIQUID_GLASS.inv() and LiteMode.FLAG_CHAT_BLUR.inv())
                listView.adapter?.update(false)
                showRestartBulletin()
            }
            Item.ANIMATIONS -> presentFragment(LiteModeSettingsActivity())
            Item.SPONSORED -> toggleBooleanSettingAndRefresh(item) { IcegramConfig.setHideChannelSponsoredMessagesEnabled(it) }
            Item.NOTIFICATIONS -> presentFragment(NotificationsSettingsActivity())
            Item.NOTIFICATION_OPTIONS -> presentFragment(GeneralPreferencesActivity("notifications"))
            Item.PLUGINS -> if (PluginsController.isPluginEngineSupported()) presentFragment(PluginsActivity())
            Item.AI -> presentFragment(AiPreferencesActivity())
            Item.PILL -> presentFragment(PillStackPreferencesActivity())
            Item.FEED -> presentFragment(FeedChannelsActivity())
            Item.OTHER -> presentFragment(OtherPreferencesActivity())
            Item.STATS -> presentFragment(IcegramStatisticsActivity(currentAccount))
            Item.XRAY_LICENSES -> presentFragment(XrayLicensesActivity())
            Item.SOURCE -> Browser.openUrl(parentActivity, IcegramConfig.UPSTREAM_URL)
            Item.NOTICE -> presentFragment(ExteraGramPreferencesActivity())
            else -> Unit
        }
    }
}

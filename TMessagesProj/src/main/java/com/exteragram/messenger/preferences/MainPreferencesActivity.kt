/* icegram additions. Licensed under GPL-3.0-or-later. */
package com.exteragram.messenger.preferences

import android.view.View
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

open class MainPreferencesActivity : BasePreferencesActivity() {
    private enum class Item {
        ICECORE, PRIVACY, MESSAGES, INTERFACE, NOTIFICATIONS, EXTENSIONS, ADDITIONAL
    }

    override fun getTitle(): String = getString(R.string.IcegramSettings)

    override fun getSettingsPageKey(): String = MainPreferencesActivity::class.java.name

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.Categories)))
        items.add(uButton(Item.ICECORE, getString(R.string.IcecoreTitle), R.drawable.settings_power,
            subtext = getString(R.string.UnifiedCoreInfo), linkAlias = "icecore"))
        items.add(uButton(Item.PRIVACY, getString(R.string.IcegramPrivacy), R.drawable.msg2_secret,
            subtext = getString(R.string.UnifiedPrivacyInfo), linkAlias = "icegramPrivacy"))
        items.add(uButton(Item.MESSAGES, getString(R.string.UnifiedMessages), R.drawable.msg_discussion,
            subtext = getString(R.string.UnifiedMessagesInfo), linkAlias = "icegramMessages"))
        items.add(uButton(Item.INTERFACE, getString(R.string.UnifiedInterface), R.drawable.msg_theme,
            subtext = getString(R.string.UnifiedInterfaceInfo), linkAlias = "icegramInterface"))
        items.add(uButton(Item.NOTIFICATIONS, getString(R.string.NotificationsAndSounds), R.drawable.msg2_notifications,
            subtext = getString(R.string.UnifiedNotificationsInfo), linkAlias = "icegramNotifications"))
        items.add(uButton(Item.EXTENSIONS, getString(R.string.UnifiedExtensions), R.drawable.msg_plugins,
            subtext = getString(R.string.UnifiedExtensionsInfo), linkAlias = "icegramExtensions"))
        items.add(uButton(Item.ADDITIONAL, getString(R.string.UnifiedAdditional), R.drawable.msg_settings,
            subtext = getString(R.string.UnifiedAdditionalInfo), linkAlias = "icegramAdditional"))
        items.add(UItem.asShadow(getString(R.string.UnifiedCompatibilityInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.ICECORE.ordinal + 1 -> presentFragment(IcecorePreferencesActivity())
            Item.PRIVACY.ordinal + 1 -> presentFragment(IcegramPrivacyPreferencesActivity())
            Item.MESSAGES.ordinal + 1 -> presentFragment(IcegramCategoryPreferencesActivity(IcegramCategoryPreferencesActivity.Page.MESSAGES))
            Item.INTERFACE.ordinal + 1 -> presentFragment(IcegramCategoryPreferencesActivity(IcegramCategoryPreferencesActivity.Page.INTERFACE))
            Item.NOTIFICATIONS.ordinal + 1 -> presentFragment(IcegramCategoryPreferencesActivity(IcegramCategoryPreferencesActivity.Page.NOTIFICATIONS))
            Item.EXTENSIONS.ordinal + 1 -> presentFragment(IcegramCategoryPreferencesActivity(IcegramCategoryPreferencesActivity.Page.EXTENSIONS))
            Item.ADDITIONAL.ordinal + 1 -> presentFragment(IcegramCategoryPreferencesActivity(IcegramCategoryPreferencesActivity.Page.ADDITIONAL))
        }
    }
}

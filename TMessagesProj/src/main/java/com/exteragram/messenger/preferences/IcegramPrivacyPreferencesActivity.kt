package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.GhostModeController
import org.icegram.messenger.IcegramConfig
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.PrivacySettingsActivity
import java.util.ArrayList

class IcegramPrivacyPreferencesActivity : BasePreferencesActivity() {
    private enum class Item {
        GHOST, GHOST_OPTIONS, GHOST_EXCEPTIONS, READ_ON_SEND, HISTORY_ENABLED,
        HISTORY, HISTORY_EXCEPTIONS, DELETED_MARKING, DELETED_PROJECTION, DELETED, TELEGRAM
    }

    override fun getTitle(): String = getString(R.string.IcegramPrivacy)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.AyugramGhostMode)))
        items.add(uCheck(Item.GHOST, getString(R.string.AyugramGhostMode), GhostModeController.isEnabled(),
            getString(R.string.IcegramGhostQuickInfo), linkAlias = "ghostMode"))
        items.add(uButton(Item.GHOST_OPTIONS, getString(R.string.IcegramGhostOptions), R.drawable.msg_settings,
            subtext = getString(R.string.AyugramGhostModeInfo)))
        items.add(uButton(Item.GHOST_EXCEPTIONS, getString(R.string.IcegramGhostExceptions),
            subtext = getString(R.string.IcegramGhostExceptionsInfo)))
        items.add(uCheck(Item.READ_ON_SEND, getString(R.string.IcegramReadOnSend), IcegramConfig.isReadOnSendEnabled(),
            getString(R.string.IcegramReadOnSendInfo), linkAlias = "readOnSend"))
        items.add(UItem.asShadow())
        items.add(UItem.asHeader(getString(R.string.AyugramMessageHistory)))
        items.add(uCheck(Item.HISTORY_ENABLED, getString(R.string.AyugramMessageHistoryEnabled),
            IcegramConfig.isMessageHistoryEnabled(), getString(R.string.AyugramMessageHistoryEnabledInfo), linkAlias = "messageHistory"))
        items.add(uButton(Item.HISTORY, getString(R.string.AyugramMessageHistory),
            subtext = getString(R.string.AyugramMessageHistoryInfo)))
        items.add(uButton(Item.HISTORY_EXCEPTIONS, getString(R.string.IcegramHistoryExceptions),
            subtext = getString(R.string.IcegramHistoryExceptionsInfo)))
        items.add(uCheck(Item.DELETED_MARKING, getString(R.string.IcegramDeletedMarking),
            IcegramConfig.isDeletedMessageMarkingEnabled(), getString(R.string.IcegramDeletedMarkingInfo)))
        items.add(uCheck(Item.DELETED_PROJECTION, getString(R.string.IcegramDeletedProjection),
            IcegramConfig.isDeletedProjectionEnabled(), getString(R.string.IcegramDeletedProjectionInfo))
            .setEnabled(IcegramConfig.isDeletedMessageMarkingEnabled()))
        items.add(uButton(Item.DELETED, getString(R.string.IcegramDeletedMessages),
            subtext = getString(R.string.IcegramDeletedMessagesInfoShort)))
        items.add(UItem.asShadow())
        items.add(uButton(Item.TELEGRAM, getString(R.string.PrivacySettings), R.drawable.msg2_secret,
            subtext = getString(R.string.UnifiedTelegramPrivacyInfo)))
        items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (Item.entries.getOrNull(item.id - 1)) {
            Item.GHOST -> toggleBooleanSettingAndRefresh(item) { GhostModeController.setEnabled(it) }
            Item.GHOST_OPTIONS -> presentFragment(IcegramGhostPreferencesActivity())
            Item.GHOST_EXCEPTIONS -> presentFragment(GhostModeExceptionsActivity())
            Item.READ_ON_SEND -> toggleBooleanSettingAndRefresh(item) { IcegramConfig.setReadOnSendEnabled(it) }
            Item.HISTORY_ENABLED -> toggleBooleanSettingAndRefresh(item) { IcegramConfig.setMessageHistoryEnabled(it) }
            Item.HISTORY -> presentFragment(MessageHistoryActivity())
            Item.HISTORY_EXCEPTIONS -> presentFragment(MessageHistoryExceptionsActivity())
            Item.DELETED_MARKING -> toggleBooleanSettingAndRefresh(item) { IcegramConfig.setDeletedMessageMarkingEnabled(it) }
            Item.DELETED_PROJECTION -> if (IcegramConfig.isDeletedMessageMarkingEnabled()) {
                toggleBooleanSettingAndRefresh(item) { IcegramConfig.setDeletedProjectionEnabled(it) }
            }
            Item.DELETED -> presentFragment(DeletedMessagesActivity())
            Item.TELEGRAM -> presentFragment(PrivacySettingsActivity())
            else -> Unit
        }
    }
}

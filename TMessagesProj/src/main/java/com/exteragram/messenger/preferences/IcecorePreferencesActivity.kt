package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.IcegramConfig
import org.icegram.messenger.icecore.IcecoreConfig
import org.icegram.messenger.icecore.IcecoreConnectivity
import org.telegram.messenger.LiteMode
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.CacheControlActivity
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.DataSettingsActivity
import org.telegram.ui.ProxyListActivity
import java.util.ArrayList

class IcecorePreferencesActivity(
    private val interfaceOnly: Boolean = false,
    private val category: String? = null
) : BasePreferencesActivity() {
    private val groups = linkedMapOf(
        "Background" to R.string.IcecoreGroupBackground,
        "Memory" to R.string.UnifiedMemory,
        "Sending" to R.string.UnifiedSmartMessaging,
        "Connection" to R.string.UnifiedSmartConnectivity,
        "Proxies" to R.string.UnifiedProxyIntelligence,
        "Extensions" to R.string.UnifiedForwarding,
        "Paid" to R.string.IcecoreGroupPaid,
        "Profile" to R.string.IcecoreGroupProfile,
        "Chat" to R.string.IcecoreGroupChat,
        "Stories" to R.string.IcecoreGroupStories,
        "Menus" to R.string.IcecoreGroupMenus,
        "Additional" to R.string.IcecoreGroupAdditional
    )
    private val interfaceGroups = listOf("Paid", "Profile", "Chat", "Stories", "Menus", "Additional")
    private val coreGroups = listOf("Background", "Memory", "Sending", "Connection", "Proxies")

    override fun getTitle(): String = category?.let { groups[it]?.let(::getString) }
        ?: getString(if (interfaceOnly) R.string.UnifiedTelegramElements else R.string.IcecoreTitle)

    override fun getSettingsPageKey(): String = "icecore:${if (interfaceOnly) "ui" else "core"}:${category ?: "root"}"

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (category == null) {
            if (!interfaceOnly) {
                items.add(uButton(1002, getString(R.string.IcecoreMonitor), R.drawable.settings_power))
                items.add(uButton(1010, getString(R.string.IcecoreLabTitle), R.drawable.msg_settings,
                    subtext = getString(R.string.IcecoreLabInfo), linkAlias = "icecoreLab"))
                items.add(UItem.asShadow())
            }
            (if (interfaceOnly) interfaceGroups else coreGroups).forEachIndexed { index, group ->
                items.add(uButton(2000 + index, getString(groups.getValue(group)), R.drawable.msg_settings))
            }
            if (interfaceOnly) {
                items.add(UItem.asShadow(getString(R.string.IcecoreUiInfo)))
                items.add(uButton(1005, "LiteGram — MIT"))
            } else {
                items.add(uButton(1011, getString(R.string.IcegramXray), R.drawable.proxy_check, linkAlias = "xraySubscriptions"))
                items.add(uButton(1012, "MTProto / SOCKS", R.drawable.proxy_check))
                items.add(uButton(1013, getString(R.string.IcegramMemoryDownloads), R.drawable.msg_media))
                items.add(uButton(1014, getString(R.string.IcegramDataSettings), R.drawable.msg_media))
                items.add(UItem.asShadow())
                items.add(uButton(1004, getString(R.string.IcecoreReset), red = true))
                items.add(UItem.asShadow(getString(R.string.IcecoreResetInfo)))
            }
            return
        }
        for (option in IcecoreConfig.Option.values()) {
            val optionGroup = when (option) {
                IcecoreConfig.Option.ADAPTIVE_MEMORY, IcecoreConfig.Option.SMART_HISTORY -> "Memory"
                else -> option.group
            }
            if (optionGroup != category) continue
            items.add(uCheck(option, getString(option.title), IcecoreConfig.enabled(option), getString(option.description),
                linkAlias = "icecore.${option.name}"))
        }
        if (category == "Background") items.add(uButton(1020, getString(R.string.IcegramUltraEconomy), R.drawable.settings_power,
            subtext = getString(R.string.IcegramUltraEconomyInfo)))
        if (category == "Memory") {
            items.add(uCheck(1021, getString(R.string.IcegramCompactCache), IcegramConfig.isCompactCacheEnabled(),
                getString(R.string.IcegramCompactCacheInfo)))
            items.add(uCheck(1022, getString(R.string.IcegramLazyWidgets), IcegramConfig.isLazyWidgetsEnabled(),
                getString(R.string.IcegramLazyWidgetsInfo)))
            items.add(uButton(1023, getString(R.string.IcegramApplyPreset), R.drawable.settings_power,
                subtext = getString(R.string.IcegramPresetInfo)))
            items.add(uButton(1024, getString(R.string.IcegramCacheManage), R.drawable.msg_media))
            items.add(uButton(1025, getString(R.string.UnifiedDownloadOptions), R.drawable.msg_media))
        }
        if (category == "Proxies") {
            items.add(uButton(1026, getString(R.string.IcegramAutoProxy), R.drawable.proxy_check, linkAlias = "autoProxy"))
            items.add(uButton(1003, getString(R.string.IcecoreCheckNow)))
            items.add(UItem.asShadow(getString(R.string.IcecoreNoDeviceTest)))
        } else items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val option = IcecoreConfig.Option.values().getOrNull(item.id - 1)
        if (option != null) {
            if (option == IcecoreConfig.Option.DIRECT_SUBSCRIPTIONS && !IcecoreConfig.enabled(option)) {
                showDialog(AlertDialog.Builder(parentActivity).setTitle(getString(option.title))
                    .setMessage(getString(R.string.IcecoreDirectWarning))
                    .setPositiveButton(getString(R.string.IcecoreEnable)) { _, _ ->
                        IcecoreConfig.set(option, true)
                        listView.adapter?.update(false)
                    }.setNegativeButton(getString(R.string.Cancel), null).create())
            } else {
                IcecoreConfig.set(option, !IcecoreConfig.enabled(option))
                listView.adapter?.update(false)
            }
            return
        }
        when (item.id) {
            1002 -> presentFragment(IcecoreMonitorActivity())
            1003 -> IcecoreConnectivity.getInstance().checkNow()
            1004 -> showDialog(AlertDialog.Builder(parentActivity).setTitle(getString(R.string.IcecoreReset))
                .setMessage(getString(R.string.IcecoreResetInfo))
                .setPositiveButton(getString(R.string.IcecoreResetButton)) { _, _ ->
                    IcecoreConfig.reset()
                    listView.adapter?.update(false)
                }.setNegativeButton(getString(R.string.Cancel), null).create())
            1005 -> {
                val notice = parentActivity?.assets?.open("icecore/LiteGram-MIT.txt")?.bufferedReader()?.use { it.readText() } ?: return
                showDialog(AlertDialog.Builder(parentActivity).setTitle("LiteGram — MIT").setMessage(notice)
                    .setPositiveButton(getString(R.string.OK), null).create())
            }
            1010 -> presentFragment(IcecoreLabPreferencesActivity())
            1011 -> presentFragment(XrayPreferencesActivity())
            1012 -> presentFragment(ProxyListActivity())
            1013 -> presentFragment(MemoryDownloadsPreferencesActivity())
            1014 -> presentFragment(DataSettingsActivity())
            1020 -> presentFragment(UltraEconomyPreferencesActivity())
            1021 -> {
                toggleBooleanSettingAndRefresh(item) { IcegramConfig.setCompactCacheEnabled(it) }
                showRestartBulletin()
            }
            1022 -> {
                toggleBooleanSettingAndRefresh(item) { IcegramConfig.setLazyWidgetsEnabled(it) }
                showRestartBulletin()
            }
            1023 -> {
                LiteMode.setAllFlags(0)
                LiteMode.setPowerSaverFollowSystem(true)
                listView.adapter?.update(false)
            }
            1024 -> presentFragment(CacheControlActivity())
            1025 -> presentFragment(GeneralPreferencesActivity("downloads"))
            1026 -> presentFragment(AutoProxyPreferencesActivity())
            else -> if (item.id >= 2000) {
                val group = (if (interfaceOnly) interfaceGroups else coreGroups).getOrNull(item.id - 2000) ?: return
                presentFragment(IcecorePreferencesActivity(interfaceOnly, group))
            }
        }
    }
}

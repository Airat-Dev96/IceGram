package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.icecore.IcecoreConfig
import org.icegram.messenger.icecore.IcecoreConnectivity
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class IcecorePreferencesActivity(
    private val interfaceOnly: Boolean = false,
    private val category: String? = null
) : BasePreferencesActivity() {
    private val groups = linkedMapOf(
        "Background" to R.string.IcecoreGroupBackground,
        "Sending" to R.string.IcecoreGroupSending,
        "Connection" to R.string.IcecoreGroupConnection,
        "Proxies" to R.string.IcecoreGroupProxies,
        "Extensions" to R.string.IcecoreGroupExtensions,
        "Paid" to R.string.IcecoreGroupPaid,
        "Profile" to R.string.IcecoreGroupProfile,
        "Chat" to R.string.IcecoreGroupChat,
        "Stories" to R.string.IcecoreGroupStories,
        "Menus" to R.string.IcecoreGroupMenus,
        "Additional" to R.string.IcecoreGroupAdditional
    )
    private val coreGroups = setOf("Background", "Sending", "Connection", "Proxies", "Extensions")

    override fun getTitle(): String = category?.let { groups[it]?.let(::getString) }
        ?: getString(if (interfaceOnly) R.string.IcecoreInterface else R.string.IcecoreTitle)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (interfaceOnly && category == null) {
            groups.keys.filter { it !in coreGroups }.forEachIndexed { index, group ->
                items.add(UItem.asButton(2000 + index, R.drawable.msg_settings, getString(groups.getValue(group))))
            }
            items.add(UItem.asShadow(getString(R.string.IcecoreUiInfo)))
            items.add(UItem.asButton(1005, "LiteGram — MIT"))
            return
        }
        var previous: String? = null
        for (option in IcecoreConfig.Option.values()) {
            if (if (interfaceOnly) option.group != category else option.group !in coreGroups) continue
            if (option.group != previous) {
                if (previous != null) items.add(UItem.asShadow())
                items.add(UItem.asHeader(getString(groups.getValue(option.group))))
                previous = option.group
            }
            items.add(uCheck(option, getString(option.title), IcecoreConfig.enabled(option), getString(option.description)))
        }
        items.add(UItem.asShadow())
        if (!interfaceOnly) {
            items.add(UItem.asButton(1001, R.drawable.msg_settings, getString(R.string.IcecoreInterface)))
            items.add(UItem.asButton(1002, R.drawable.msg_settings, getString(R.string.IcecoreMonitor)))
            items.add(UItem.asButton(1003, getString(R.string.IcecoreCheckNow)))
            items.add(UItem.asShadow(getString(R.string.IcecoreNoDeviceTest)))
            items.add(UItem.asButton(1004, getString(R.string.IcecoreReset)))
            items.add(UItem.asShadow(getString(R.string.IcecoreResetInfo)))
        }
    }

    override fun onResume() {
        super.onResume()
        listView.adapter?.update(false)
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val option = IcecoreConfig.Option.values().getOrNull(item.id - 1)
        if (option != null) {
            if (option == IcecoreConfig.Option.DIRECT_SUBSCRIPTIONS && !IcecoreConfig.enabled(option)) {
                showDialog(AlertDialog.Builder(parentActivity)
                    .setTitle(getString(option.title)).setMessage(getString(R.string.IcecoreDirectWarning))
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
            1001 -> presentFragment(IcecorePreferencesActivity(true))
            1002 -> presentFragment(IcecoreMonitorActivity())
            1003 -> IcecoreConnectivity.getInstance().checkNow()
            1004 -> showDialog(AlertDialog.Builder(parentActivity)
                .setTitle(getString(R.string.IcecoreReset)).setMessage(getString(R.string.IcecoreResetInfo))
                .setPositiveButton(getString(R.string.IcecoreResetButton)) { _, _ ->
                    IcecoreConfig.reset()
                    listView.adapter?.update(false)
                }.setNegativeButton(getString(R.string.Cancel), null).create())
            1005 -> {
                val notice = parentActivity?.assets?.open("icecore/LiteGram-MIT.txt")?.bufferedReader()?.use { it.readText() } ?: return
                showDialog(AlertDialog.Builder(parentActivity).setTitle("LiteGram — MIT").setMessage(notice)
                    .setPositiveButton(getString(R.string.OK), null).create())
            }
            else -> if (item.id >= 2000) {
                val group = groups.keys.filter { it !in coreGroups }.getOrNull(item.id - 2000) ?: return
                presentFragment(IcecorePreferencesActivity(true, group))
            }
        }
    }
}

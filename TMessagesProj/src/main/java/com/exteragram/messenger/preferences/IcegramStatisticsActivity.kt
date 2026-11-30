package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.IcegramConfig
import org.icegram.messenger.IcegramStatistics
import org.icegram.messenger.IcegramStatisticsStore
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class IcegramStatisticsActivity(account: Int) : BasePreferencesActivity() {
    init { setCurrentAccount(account) }
    private var period = 0
    private var values: Array<LongArray>? = null
    private var closed = false
    override fun getTitle(): String = getString(R.string.IcegramStatsTitle)
    override fun onResume() { super.onResume(); refresh() }
    override fun onFragmentDestroy() { closed = true; super.onFragmentDestroy() }
    private fun periods() = arrayOf(getString(R.string.IcegramStatsToday), getString(R.string.IcegramStatsWeek), getString(R.string.IcegramStatsAll))
    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(uCheck(1, getString(R.string.IcegramStatsEnabled), IcegramConfig.isStatisticsEnabled(), getString(R.string.IcegramStatsPrivacy)))
        items.add(uButton(2, getString(R.string.IcegramStatsPeriod), value = periods()[period]))
        items.add(UItem.asShadow(getString(R.string.IcegramStatsScope)))
        val names = intArrayOf(R.string.IcegramStatsReads, R.string.IcegramStatsTyping, R.string.IcegramStatsOnline,
            R.string.IcegramStatsStories, R.string.IcegramStatsDeleted, R.string.IcegramStatsEdits,
            R.string.IcegramStatsProxy, R.string.IcegramStatsXrayNodes, R.string.IcegramStatsLadder,
            R.string.IcegramStatsCacheBytes, R.string.IcegramStatsCacheFiles, R.string.IcegramStatsDownloads,
            R.string.IcegramStatsXrayTime, R.string.IcegramStatsGiftArchiveIncomplete,
            R.string.IcegramStatsGiftArchiveError, R.string.IcegramStatsGiftArchiveCache,
            R.string.IcegramStatsGiftArchiveTab, R.string.IcegramStatsGiftArchiveOption,
            R.string.IcegramStatsGiftArchiveAge, R.string.IcegramStatsGiftArchiveVisited,
            R.string.IcegramStatsGiftArchiveNoDiff)
        IcegramStatistics.Event.values().forEachIndexed { index, event ->
            val value = values?.get(period)?.get(index) ?: 0L
            val formatted = when (event) {
                IcegramStatistics.Event.CACHE_BYTES -> AndroidUtilities.formatFileSize(value)
                IcegramStatistics.Event.XRAY_SECONDS -> LocaleController.formatString(R.string.IcegramStatsSeconds, value)
                else -> java.text.NumberFormat.getIntegerInstance().format(value)
            }
            items.add(uButton(100 + index, getString(names[index]), value = formatted, searchable = false))
        }
        items.add(UItem.asShadow(getString(R.string.IcegramStatsObserved)))
        items.add(uButton(3, getString(R.string.IcegramStatsReset), red = true))
    }
    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            1 -> { toggleBooleanSettingAndRefresh(item) { IcegramConfig.setStatisticsEnabled(it) }; refresh() }
            2 -> showDialog(AlertDialog.Builder(context, resourceProvider).setTitle(getString(R.string.IcegramStatsPeriod))
                .setItems(periods()) { _, which -> if (which in 0..2) { period = which; refresh() } }.create())
            3 -> showDialog(AlertDialog.Builder(context, resourceProvider).setTitle(getString(R.string.IcegramStatsReset))
                .setMessage(getString(R.string.IcegramStatsResetInfo))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.IcegramStatsReset)) { _, _ -> IcegramStatisticsStore.reset { refresh() } }.create())
        }
    }
    private fun refresh() {
        if (closed) return
        IcegramStatisticsStore.snapshot { result ->
            if (!closed) { values = result; listView.adapter?.update(true) }
        }
    }
}

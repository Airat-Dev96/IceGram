package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.SmartMediaController
import org.icegram.messenger.SmartMediaPolicy
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.CacheControlActivity
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class MemoryDownloadsPreferencesActivity : BasePreferencesActivity() {
    private enum class Item { ENABLED, DAYS, EXCEPTIONS, SIZE, REFRESH, MANAGE }
    private val controller get() = SmartMediaController.getInstance(currentAccount)
    private val thresholds = intArrayOf(7, 14, 30, 60)
    @Volatile private var visible = false
    @Volatile private var generation = 0
    private var cacheBytes: Long? = null

    override fun getTitle(): String = getString(R.string.IcegramMemoryDownloads)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val media = controller
        items.add(UItem.asHeader(getString(R.string.IcegramSmartMedia)))
        items.add(uCheck(Item.ENABLED, getString(R.string.IcegramSmartMediaEnabled), media.isEnabled())
            .setEnabled(media.isReady))
        items.add(uButton(Item.DAYS, getString(R.string.IcegramSmartMediaAge),
            value = LocaleController.formatPluralString("Days", media.days))
            .setEnabled(media.isReady))
        items.add(uButton(Item.EXCEPTIONS, getString(R.string.IcegramSmartMediaExceptions),
            value = media.exceptions.size.toString()).setEnabled(media.isReady))
        items.add(UItem.asShadow(getString(R.string.IcegramSmartMediaInfo)))
        if (!media.isReady) {
            items.add(UItem.asShadow(getString(R.string.IcegramSmartMediaNotReady)))
        } else if (media.isEnabled && media.startedAt > 0) {
            val remaining = media.startedAt + media.days * SmartMediaPolicy.DAY_MS - System.currentTimeMillis()
            if (remaining > 0) {
                val days = ((remaining + SmartMediaPolicy.DAY_MS - 1) / SmartMediaPolicy.DAY_MS).toInt()
                items.add(UItem.asShadow(LocaleController.formatString(R.string.IcegramSmartMediaGrace,
                    LocaleController.formatPluralString("Days", days))))
            }
        }
        items.add(UItem.asHeader(getString(R.string.IcegramCacheStorage)))
        items.add(uButton(Item.SIZE, getString(R.string.IcegramCacheCurrentSize),
            value = cacheBytes?.let { AndroidUtilities.formatFileSize(it) } ?: getString(R.string.CalculatingSize)))
        items.add(uButton(Item.REFRESH, getString(R.string.Refresh)))
        items.add(uButton(Item.MANAGE, getString(R.string.IcegramCacheManage),
            subtext = getString(R.string.IcegramCacheManageInfo)))
        items.add(UItem.asShadow(getString(R.string.IcegramCacheSizeInfo)))
        items.add(UItem.asHeader(getString(R.string.IcegramAutoCacheCleanup)))
        items.add(UItem.asShadow(getString(R.string.IcegramAutoCacheUnavailable)))
        items.add(UItem.asShadow(getString(R.string.IcegramAutoCacheNoReport)))
    }

    override fun onResume() {
        visible = true
        super.onResume()
        controller.whenReady {
            if (visible) listView.adapter?.update(false)
        }
        measureCache()
    }

    override fun onPause() {
        visible = false
        generation++
        super.onPause()
    }

    override fun onFragmentDestroy() {
        visible = false
        generation++
        super.onFragmentDestroy()
    }

    private fun measureCache() {
        val request = ++generation
        CacheControlActivity.calculateTotalSize({ bytes ->
            if (visible && generation == request) {
                cacheBytes = bytes
                listView.adapter?.update(false)
            }
        }, { !visible || generation != request })
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.ENABLED.ordinal + 1 -> {
                controller.setEnabled(!controller.isEnabled)
                listView.adapter?.update(false)
            }
            Item.DAYS.ordinal + 1 -> showListDialog(item,
                thresholds.map { LocaleController.formatPluralString("Days", it) }.toTypedArray(),
                getString(R.string.IcegramSmartMediaAge), thresholds.indexOf(controller.days)) { index ->
                controller.setDays(thresholds[index])
            }
            Item.EXCEPTIONS.ordinal + 1 -> presentFragment(SmartMediaExceptionsActivity())
            Item.REFRESH.ordinal + 1, Item.SIZE.ordinal + 1 -> {
                CacheControlActivity.resetCalculatedTotalSIze()
                measureCache()
            }
            Item.MANAGE.ordinal + 1 -> presentFragment(CacheControlActivity())
        }
    }
}

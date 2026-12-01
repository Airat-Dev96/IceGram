package com.exteragram.messenger.preferences

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.view.View
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity
import org.icegram.messenger.icecore.IcecoreConnectivity
import org.icegram.messenger.icecore.IcecoreEngine
import org.icegram.messenger.icecore.IcecoreLabConfig
import org.icegram.messenger.icecore.IcecoreLabDiagnostics
import org.icegram.messenger.icecore.IcecoreMessaging
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.ImageLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.CacheControlActivity
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.text.DateFormat
import java.util.ArrayList
import java.util.Date

class IcecoreLabPreferencesActivity(private val page: Page = Page.ROOT) : BasePreferencesActivity() {
    enum class Page(val title: Int) {
        ROOT(R.string.IcecoreLabTitle), PERFORMANCE(R.string.LabPerformance), MEMORY(R.string.LabMemory),
        NETWORK(R.string.LabNetwork), MESSAGE(R.string.LabMessage), CACHE(R.string.LabCache),
        UI(R.string.LabUi), FLAGS(R.string.LabFlags)
    }
    @Volatile private var visible = false
    private var historyResult: String? = null
    private var checkingHistory = false
    private var generation = 0
    private val refresh = object : Runnable {
        override fun run() {
            if (!visible) return
            listView.adapter?.update(false)
            AndroidUtilities.runOnUIThread(this, 2000)
        }
    }

    override fun getTitle(): String = getString(page.title)
    override fun getSettingsPageKey(): String = "lab:${page.name}"

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (page == Page.ROOT) {
            Page.entries.filter { it != Page.ROOT }.forEach {
                items.add(uButton(2000 + it.ordinal, getString(it.title), R.drawable.msg_settings))
            }
            items.add(UItem.asShadow(getString(R.string.IcecoreLabInfo)))
            return
        }
        if (page == Page.FLAGS) {
            for (flag in IcecoreLabConfig.Flag.values()) {
                items.add(uCheck(flag, getString(flag.title), IcecoreLabConfig.enabled(flag),
                    getString(flag.description) + "\n" + LocaleController.formatString(R.string.LabFlagMetadata,
                        categoryName(flag.category), getString(if (IcecoreLabConfig.enabled(flag)) R.string.LabOn else R.string.LabOff),
                        getString(if (flag.restartRequired) R.string.LabRestartYes else R.string.LabRestartNo)),
                    linkAlias = "icecore.lab.${flag.name}"))
                items.add(uButton(100 + flag.ordinal, getString(R.string.LabRestoreDefault), red = true, searchable = false))
            }
            items.add(UItem.asShadow(getString(R.string.LabFlagsInfo)))
            return
        }
        val category = when (page) {
            Page.PERFORMANCE, Page.MEMORY -> "Performance"
            Page.NETWORK -> "Network"
            Page.MESSAGE -> "Message"
            Page.CACHE -> "Cache"
            else -> "UI"
        }
        IcecoreLabConfig.Flag.values().filter { it.category == category }.forEach { flag ->
            items.add(uButton(300 + flag.ordinal, getString(flag.title), value = getString(
                if (IcecoreLabConfig.enabled(flag)) R.string.LabOn else R.string.LabOff)))
        }
        items.add(UItem.asShadow())
        when (page) {
            Page.PERFORMANCE -> {
                items.add(uButton(1000, getString(R.string.LabLivePerformance), R.drawable.settings_power))
                if (!preparingSettingsSearch) memoryMetrics(items)
                items.add(UItem.asShadow(getString(R.string.LabVisibleOnly)))
            }
            Page.MEMORY -> {
                items.add(uButton(1001, getString(R.string.UnifiedMemory), R.drawable.msg_settings))
                items.add(uButton(1002, getString(R.string.IcegramMemoryDownloads), R.drawable.msg_media))
                items.add(uButton(1003, getString(R.string.LabReleaseResources), R.drawable.msg_clearcache,
                    subtext = getString(R.string.LabReleaseResourcesInfo)))
                if (!preparingSettingsSearch) memoryMetrics(items)
            }
            Page.NETWORK -> {
                items.add(uButton(1000, getString(R.string.LabConnectionDiagnostics), R.drawable.proxy_check))
                items.add(uButton(1004, getString(R.string.IcegramXray), R.drawable.proxy_check))
                items.add(uButton(1005, getString(R.string.IcecoreCheckNow), R.drawable.proxy_check))
                if (!preparingSettingsSearch) {
                    metric(items, getString(R.string.IcecoreActiveTasks), if (IcecoreConnectivity.getInstance().busy()) "1" else "0")
                    items.add(UItem.asHeader(getString(R.string.LabRouteHistory)))
                    val routes = IcecoreLabDiagnostics.routes()
                    if (routes.isEmpty()) items.add(UItem.asShadow(getString(R.string.LabNoSamples)))
                    for (route in routes.asReversed()) {
                        val parts = route.split('|', limit = 2)
                        if (parts.size != 2) continue
                        val event = when (parts[1]) {
                            "manual" -> R.string.LabManualRoute
                            "recovery" -> R.string.LabRecoveryRoute
                            else -> R.string.LabChangedRoute
                        }
                        metric(items, DateFormat.getTimeInstance().format(Date(parts[0].toLong())), getString(event))
                    }
                }
                items.add(UItem.asShadow(getString(R.string.IcecoreNoDeviceTest)))
            }
            Page.MESSAGE -> {
                items.add(uButton(1006, getString(R.string.UnifiedSmartMessaging), R.drawable.msg_settings))
                items.add(uButton(1007, getString(R.string.LabValidateHistory), R.drawable.msg_settings,
                    subtext = historyResult ?: getString(R.string.LabValidateHistoryInfo)).setEnabled(!checkingHistory))
                if (!preparingSettingsSearch) {
                    metric(items, getString(R.string.IcecoreStageQueue), IcecoreMessaging.pendingTasks().toString())
                    for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                        if (!UserConfig.getInstance(account).isClientActivated) continue
                        metric(items, LocaleController.formatString(R.string.LabAccountQueue, account + 1),
                            SendMessagesHelper.getInstance(account).icecorePendingCount.toString())
                    }
                    val values = IcecoreLabDiagnostics.messages()
                    metric(items, getString(R.string.LabDispatched), values[0].toString())
                    metric(items, getString(R.string.LabExecuted), values[1].toString())
                    metric(items, getString(R.string.LabCancelled), values[2].toString())
                }
                items.add(UItem.asShadow(getString(R.string.LabNoResend)))
            }
            Page.CACHE -> {
                items.add(uButton(1008, getString(R.string.IcegramCacheManage), R.drawable.msg_media))
                items.add(uButton(1002, getString(R.string.IcegramSmartMedia), R.drawable.msg_settings))
                items.add(uButton(1001, getString(R.string.IcegramCompactCache), R.drawable.msg_settings))
                if (!preparingSettingsSearch) {
                    val values = IcecoreLabDiagnostics.cache()
                    metric(items, getString(R.string.LabCacheHits), values[0].toString())
                    metric(items, getString(R.string.LabCacheMisses), values[1].toString())
                    metric(items, getString(R.string.LabCacheRatio), if (values.sum() == 0L) getString(R.string.LabNoSamples)
                        else String.format(LocaleController.getInstance().currentLocale, "%.1f%%", values[0] * 100.0 / values.sum()))
                }
                items.add(UItem.asShadow(getString(R.string.LabCacheScope)))
            }
            Page.UI -> {
                items.add(uButton(1009, getString(R.string.Appearance), R.drawable.msg_theme))
                items.add(UItem.asShadow(getString(R.string.LabUiInfo)))
            }
            else -> Unit
        }
    }

    private fun categoryName(category: String): String = getString(when (category) {
        "Performance" -> R.string.LabPerformance
        "Network" -> R.string.LabNetwork
        "Message" -> R.string.LabMessage
        "Cache" -> R.string.LabCache
        else -> R.string.LabUi
    })

    private fun metric(items: ArrayList<UItem>, name: String, value: String) {
        items.add(UItem.asButton(0, name, value).setEnabled(false).setMultiline(true))
        if (!IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.COMPACT_DIAGNOSTICS)) items.add(UItem.asShadow())
    }

    private fun memoryMetrics(items: ArrayList<UItem>) {
        val info = ActivityManager.MemoryInfo()
        (ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        fun bytes(value: Long) = AndroidUtilities.formatFileSize(value)
        metric(items, getString(R.string.IcecoreRam), "${bytes(info.availMem)} / ${bytes(info.totalMem)}")
        metric(items, getString(R.string.IcecoreJavaHeap), "${bytes(runtime.totalMemory() - runtime.freeMemory())} / ${bytes(runtime.maxMemory())}")
        metric(items, getString(R.string.IcecoreNativeHeap), bytes(Debug.getNativeHeapAllocatedSize()))
        metric(items, getString(R.string.IcecorePss), bytes(Debug.getPss().toLong() * 1024))
        metric(items, getString(R.string.LabBackgroundState), IcecoreMonitorActivity.stateName(IcecoreEngine.getInstance().state()))
        val samples = IcecoreLabDiagnostics.sampleMemory(runtime.totalMemory() - runtime.freeMemory())
        metric(items, getString(R.string.LabMemoryRange), if (samples[0] == 0L) getString(R.string.LabNoSamples)
            else "${bytes(samples[1])} – ${bytes(samples[2])} (${samples[0]})")
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (page !in listOf(Page.ROOT, Page.FLAGS, Page.UI)) refresh.run()
    }

    override fun onPause() {
        visible = false
        generation++
        checkingHistory = false
        AndroidUtilities.cancelRunOnUIThread(refresh)
        super.onPause()
    }

    override fun onFragmentDestroy() {
        visible = false
        generation++
        AndroidUtilities.cancelRunOnUIThread(refresh)
        super.onFragmentDestroy()
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (page == Page.ROOT) {
            Page.entries.getOrNull(item.id - 2000)?.let { presentFragment(IcecoreLabPreferencesActivity(it)) }
            return
        }
        if (page == Page.FLAGS) {
            val flag = IcecoreLabConfig.Flag.values().getOrNull(item.id - 1)
            if (flag != null) IcecoreLabConfig.set(flag, !IcecoreLabConfig.enabled(flag))
            else IcecoreLabConfig.Flag.values().getOrNull(item.id - 100)?.let { IcecoreLabConfig.reset(it) }
            listView.adapter?.update(false)
            return
        }
        if (item.id in 300 until 300 + IcecoreLabConfig.Flag.values().size) {
            val flags = IcecoreLabPreferencesActivity(Page.FLAGS)
            flags.scrollToItem(item.id - 300 + 1)
            presentFragment(flags)
            return
        }
        when (item.id) {
            1000 -> presentFragment(IcecoreMonitorActivity())
            1001 -> presentFragment(IcecorePreferencesActivity(false, "Memory"))
            1002 -> presentFragment(MemoryDownloadsPreferencesActivity())
            1003 -> showDialog(AlertDialog.Builder(parentActivity).setTitle(getString(R.string.LabReleaseResources))
                .setMessage(getString(R.string.LabReleaseResourcesInfo))
                .setPositiveButton(getString(R.string.OK)) { _, _ ->
                    ImageLoader.getInstance().clearMemory()
                    listView.adapter?.update(false)
                }.setNegativeButton(getString(R.string.Cancel), null).create())
            1004 -> presentFragment(XrayPreferencesActivity())
            1005 -> IcecoreConnectivity.getInstance().checkNow()
            1006 -> presentFragment(IcecorePreferencesActivity(false, "Sending"))
            1007 -> {
                if (checkingHistory) return
                checkingHistory = true
                val request = ++generation
                val account = currentAccount
                MessagesStorage.getInstance(account).validateIcegramLocalHistory { result ->
                    if (!visible || request != generation || account != currentAccount) return@validateIcegramLocalHistory
                    checkingHistory = false
                    historyResult = if (result[0] < 0) getString(R.string.LabHistoryUnavailable)
                        else LocaleController.formatString(R.string.LabHistoryResult, result[0], result[1])
                    listView.adapter?.update(false)
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info, historyResult).show()
                }
                listView.adapter?.update(false)
            }
            1008 -> presentFragment(CacheControlActivity())
            1009 -> presentFragment(AppearancePreferencesActivity())
        }
    }
}

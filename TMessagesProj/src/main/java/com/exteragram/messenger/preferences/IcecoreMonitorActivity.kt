package com.exteragram.messenger.preferences

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.view.View
import com.exteragram.messenger.proxy.ProxyController
import org.icegram.messenger.icecore.IcecoreConnectivity
import org.icegram.messenger.icecore.IcecoreEngine
import org.icegram.messenger.icecore.IcecoreMessaging
import org.icegram.messenger.xray.XrayController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.ConnectionsManager
import org.telegram.ui.CacheControlActivity
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.text.DateFormat
import java.util.ArrayList
import java.util.Date

class IcecoreMonitorActivity : BasePreferencesActivity() {
    @Volatile private var visible = false
    @Volatile private var generation = 0
    private var cacheBytes: Long? = null
    private val refresh = object : Runnable {
        override fun run() {
            if (!visible) return
            listView.adapter?.update(false)
            AndroidUtilities.runOnUIThread(this, 2000)
        }
    }

    override fun getTitle(): String = getString(R.string.IcecoreMonitor)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val memory = ActivityManager.MemoryInfo()
        (ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(memory)
        val runtime = Runtime.getRuntime()
        fun metric(name: String, value: String) { items.add(UItem.asButton(0, name, value)) }
        fun bytes(value: Long) = AndroidUtilities.formatFileSize(value)
        metric("ICECORE", stateName(IcecoreEngine.getInstance().state()))
        metric(getString(R.string.IcecoreRam), "${bytes(memory.availMem)} / ${bytes(memory.totalMem)}")
        metric(getString(R.string.IcecorePss), bytes(Debug.getPss().toLong() * 1024))
        metric(getString(R.string.IcecoreJavaHeap), "${bytes(runtime.totalMemory() - runtime.freeMemory())} / ${bytes(runtime.maxMemory())}")
        metric(getString(R.string.IcecoreNativeHeap), bytes(Debug.getNativeHeapAllocatedSize()))
        metric(getString(R.string.IcegramCacheCurrentSize), cacheBytes?.let(::bytes) ?: getString(R.string.IcecoreCalculating))
        items.add(UItem.asShadow())
        val proxies = ProxyController.getInstance()
        val proxy = proxies.currentProxy
        val route = if (!proxies.isProxyEnabled || proxy == null) getString(R.string.IcecoreSystemRoute)
            else if (XrayController.isEndpoint(proxy.settings)) getString(R.string.IcecoreSocksRoute)
            else proxy.settings.type.name
        metric(getString(R.string.IcecoreRoute), route)
        metric(getString(R.string.IcecoreXrayProfile), if (XrayController.isEndpoint(proxy?.settings)) XrayController.getInstance().selectedId else "—")
        metric("MTProto", if (proxies.isProxyEnabled && proxy?.settings?.type?.name == "MTPROTO") getString(R.string.IcecoreUserProxy) else "—")
        for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            if (!UserConfig.getInstance(account).isClientActivated) continue
            val manager = ConnectionsManager.getInstance(account)
            val state = when (manager.connectionState) {
                ConnectionsManager.ConnectionStateConnected -> getString(R.string.LabConnected)
                ConnectionsManager.ConnectionStateConnecting -> getString(R.string.LabConnecting)
                ConnectionsManager.ConnectionStateConnectingToProxy -> getString(R.string.LabConnectingProxy)
                ConnectionsManager.ConnectionStateWaitingForNetwork -> getString(R.string.LabWaitingNetwork)
                ConnectionsManager.ConnectionStateUpdating -> getString(R.string.LabUpdating)
                else -> getString(R.string.LabUnknown) + " (${manager.connectionState})"
            }
            metric(LocaleController.formatString(R.string.LabTelegramAccount, account + 1), state)
            val connected = IcecoreConnectivity.getInstance().connectedAt(account)
            metric(LocaleController.formatString(R.string.LabLastConnected, account + 1), if (connected > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, LocaleController.getInstance().currentLocale).format(Date(connected)) else getString(R.string.LabUnknown))
            metric(LocaleController.formatString(R.string.LabAccountQueue, account + 1), SendMessagesHelper.getInstance(account).icecorePendingCount.toString())
        }
        metric(getString(R.string.IcecoreStageQueue), IcecoreMessaging.pendingTasks().toString())
        metric(getString(R.string.IcecoreActiveTasks), if (IcecoreConnectivity.getInstance().busy()) "1" else "0")
        metric(getString(R.string.IcecoreProxyResults), IcecoreConnectivity.getInstance().proxySummary())
        val checks = IcecoreConnectivity.getInstance().healthSnapshot()
        for (index in 0 until checks.length()) {
            val check = checks.optJSONObject(index) ?: continue
            val timestamp = check.optLong("checkedAt")
            val checked = if (timestamp > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(timestamp)) else "—"
            val elapsed = check.optLong("elapsed", -1)
            metric("Proxy #${check.optString("id")}", "${check.optString("status")} · ${if (elapsed >= 0) "$elapsed ms" else "—"} · $checked")
        }
        metric(getString(R.string.IcecoreSubscriptionRoute), XrayController.getInstance().snapshot.optString("subscriptionRoute", "Unknown"))
        items.add(UItem.asShadow(IcecoreConnectivity.getInstance().diagnostic()))
        items.add(UItem.asShadow(getString(R.string.IcecoreNoDeviceTest)))
    }

    override fun onResume() {
        super.onResume()
        visible = true
        AndroidUtilities.cancelRunOnUIThread(refresh)
        refresh.run()
        val request = ++generation
        CacheControlActivity.calculateTotalSize({ size ->
            if (visible && request == generation) {
                cacheBytes = size
                listView.adapter?.update(false)
            }
        }, { !visible || generation != request })
    }

    override fun onPause() {
        visible = false
        generation++
        AndroidUtilities.cancelRunOnUIThread(refresh)
        super.onPause()
    }

    override fun onFragmentDestroy() {
        visible = false
        generation++
        AndroidUtilities.cancelRunOnUIThread(refresh)
        super.onFragmentDestroy()
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {}

    companion object {
        fun stateName(state: IcecoreEngine.State): String = getString(when (state) {
            IcecoreEngine.State.FOREGROUND -> R.string.LabForeground
            IcecoreEngine.State.BACKGROUND -> R.string.LabBackground
            IcecoreEngine.State.IDLE -> R.string.LabIdle
            IcecoreEngine.State.HEAVY_LOAD -> R.string.LabHeavyLoad
            IcecoreEngine.State.LOW_MEMORY -> R.string.LabLowMemory
            IcecoreEngine.State.RETURNING -> R.string.LabReturning
        })
    }
}

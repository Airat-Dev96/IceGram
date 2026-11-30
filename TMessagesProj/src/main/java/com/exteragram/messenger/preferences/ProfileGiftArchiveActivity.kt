/* icegram additions. Licensed under GPL-3.0-or-later. */
package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.IcegramConfig
import org.icegram.messenger.gifts.ProfileGiftArchiveController
import org.icegram.messenger.gifts.ProfileGiftArchiveDiagnostic
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler
import org.icegram.messenger.gifts.ProfileGiftArchiveStore
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.icegram.ui.gifts.ProfileGiftArchiveUi
import java.util.ArrayList

class ProfileGiftArchiveActivity(private val profileId: Long = 0L,
    account: Int = org.telegram.messenger.UserConfig.selectedAccount) : BasePreferencesActivity() {
    init { setCurrentAccount(account) }
    private enum class Item {
        REMEMBER, PROFILE_LIMIT, TOTAL_LIMIT, DELETE_AFTER, CLEAR_ALL, CLEAR_PROFILE, DIAGNOSTICS;
        val id: Int = ordinal + 1
    }

    private companion object {
        const val PROFILE_ID_START = 1000
        const val GIFT_ID_START = 2000
    }

    private val profiles = ArrayList<ProfileGiftArchiveStore.ProfileSummary>()
    private val entries = ArrayList<ProfileGiftArchiveReconciler.Entry>()
    private var loading = false
    private var closed = false
    private var diagnosticsExpanded = false
    private var diagnostic: ProfileGiftArchiveDiagnostic? = null
    private val archiveListener = ProfileGiftArchiveController.Listener { account, owner ->
        if (!closed && (account < 0 || account == currentAccount) && (profileId <= 0 || owner == 0L || owner == profileId)) refresh()
    }

    override fun getTitle(): String = if (profileId > 0) {
        getString(R.string.IcegramProfileGiftArchiveProfileTitle)
    } else {
        getString(R.string.IcegramProfileGiftArchive)
    }

    override fun onResume() {
        super.onResume()
        ProfileGiftArchiveController.addListener(archiveListener)
        refresh()
    }

    override fun onPause() {
        ProfileGiftArchiveController.removeListener(archiveListener)
        super.onPause()
    }

    override fun onFragmentDestroy() {
        closed = true
        ProfileGiftArchiveController.removeListener(archiveListener)
        super.onFragmentDestroy()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (profileId <= 0) {
            items.add(UItem.asHeader(getString(R.string.IcegramProfileGiftArchiveSettings)))
            items.add(uCheck(Item.REMEMBER, getString(R.string.IcegramProfileGiftArchiveRemember),
                IcegramConfig.isProfileGiftArchiveEnabled(), getString(R.string.IcegramProfileGiftArchivePrivacyInfo)))
            items.add(uButton(Item.PROFILE_LIMIT, getString(R.string.IcegramProfileGiftArchivePerProfile),
                value = IcegramConfig.getProfileGiftArchiveLimit().toString()))
            items.add(uButton(Item.TOTAL_LIMIT, getString(R.string.IcegramProfileGiftArchiveTotal),
                value = IcegramConfig.getProfileGiftArchiveTotalLimit().toString()))
            items.add(uButton(Item.DELETE_AFTER, getString(R.string.IcegramProfileGiftArchiveRetention),
                value = retentionLabel(IcegramConfig.getProfileGiftArchiveDeleteAfterDays()),
                subtext = getString(R.string.IcegramProfileGiftArchiveRetentionInfo)))
            items.add(uButton(Item.CLEAR_ALL, getString(R.string.IcegramProfileGiftArchiveClearAll), red = true))
            items.add(UItem.asShadow())
            items.add(UItem.asHeader(getString(R.string.IcegramProfileGiftArchiveProfiles)))
            when {
                loading -> items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveLoading)))
                profiles.isEmpty() -> items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveEmpty)))
                else -> profiles.forEachIndexed { index, profile ->
                    val peerName = MessagesController.getInstance(currentAccount).getPeerName(profile.profileId)
                    val title = peerName.takeIf { it.isNotBlank() }
                        ?: LocaleController.formatString(R.string.IcegramProfileGiftArchiveProfileFallback, profile.profileId)
                    val subtitle = LocaleController.formatString(
                        R.string.IcegramProfileGiftArchiveProfileCount, profile.missingCount)
                    items.add(uButton(PROFILE_ID_START + index, title, subtext = subtitle))
                }
            }
            return
        }

        items.add(uCheck(Item.REMEMBER, getString(R.string.IcegramProfileGiftArchiveRemember),
            IcegramConfig.isProfileGiftArchiveEnabled(), getString(R.string.IcegramProfileGiftArchivePrivacyInfo)))
        if (!IcegramConfig.isProfileGiftArchiveEnabled()) items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveDisabled)))
        items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveInfo)))
        if (IcegramConfig.isProfileGiftArchiveEnabled()) {
            items.add(uButton(Item.DIAGNOSTICS, getString(R.string.IcegramGiftArchiveDiagnostics),
                value = if (diagnosticsExpanded) "−" else "+"))
            if (diagnosticsExpanded) fillDiagnostics(items)
        }
        if (loading) {
            items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveLoading)))
        } else if (entries.isEmpty()) {
            items.add(UItem.asShadow(getString(R.string.IcegramProfileGiftArchiveProfileEmpty)))
        } else {
            if (entries.any { !it.isMissing } && ProfileGiftArchiveController.giftsNotDisplayed(currentAccount, profileId)) {
                items.add(uButton(-10, getString(R.string.IcegramProfileGiftArchiveNotDisplayed), R.drawable.msg_views))
            }
            for (missing in listOf(false, true)) {
                items.add(UItem.asHeader(getString(if (missing) R.string.IcegramProfileGiftArchiveMissing else R.string.IcegramProfileGiftArchiveVisible)))
                entries.withIndex().filter { it.value.isMissing == missing }.forEach { (index, entry) ->
                    val title = entry.title.takeIf { it.isNotBlank() } ?: getString(R.string.IcegramProfileGiftArchiveGiftFallback)
                    val sender = if (entry.senderHidden) getString(R.string.IcegramProfileGiftArchiveHiddenSender)
                        else MessagesController.getInstance(currentAccount).getPeerName(entry.senderId).takeIf { it.isNotBlank() }
                            ?: getString(R.string.IcegramProfileGiftArchiveSenderUnavailable)
                    val date = if (entry.giftDate > 0) LocaleController.formatDateTime(entry.giftDate.toLong(), true) else ""
                    val disappeared = if (entry.isMissing) LocaleController.formatString(R.string.IcegramProfileGiftArchiveMissingSince,
                        LocaleController.formatDateTime(entry.missingAt, true)) else ""
                    items.add(uButton(GIFT_ID_START + index, title, if (missing || entry.senderHidden) R.drawable.msg_views else 0,
                        subtext = listOf(date, sender, disappeared).filter { it.isNotEmpty() }.joinToString("\n")))
                }
            }
        }
        items.add(uButton(Item.CLEAR_PROFILE, getString(R.string.IcegramProfileGiftArchiveClearProfile), red = true))
    }

    private fun fillDiagnostics(items: ArrayList<UItem>) {
        val value = diagnostic
        fun row(id: Int, title: Int, text: String) {
            items.add(uButton(-100 - id, getString(title), value = text, searchable = false))
        }
        row(1, R.string.IcegramGiftArchiveDiagOption,
            getString(if (value?.optionEnabled == true) R.string.IcegramGiftArchiveDiagYes else R.string.IcegramGiftArchiveDiagNo))
        row(2, R.string.IcegramGiftArchiveDiagTime, value?.collectedAt?.takeIf { it > 0 }?.let {
            LocaleController.formatDateTime(it, true)
        } ?: getString(R.string.IcegramGiftArchiveDiagNever))
        row(3, R.string.IcegramGiftArchiveDiagSource, when (value?.source) {
            ProfileGiftArchiveDiagnostic.Source.TAB_LIST -> getString(R.string.IcegramGiftArchiveDiagTab)
            ProfileGiftArchiveDiagnostic.Source.USER_FULL -> getString(R.string.IcegramGiftArchiveDiagUserFull)
            else -> getString(R.string.IcegramGiftArchiveDiagOther)
        })
        row(4, R.string.IcegramGiftArchiveDiagCounts,
            "${value?.visibleCount ?: entries.count { !it.isMissing }} / ${value?.missingCount ?: entries.count { it.isMissing }}")
        row(5, R.string.IcegramGiftArchiveDiagResponseCount, (value?.responseGiftCount ?: 0).toString())
        row(6, R.string.IcegramGiftArchiveDiagPagination,
            getString(if (value?.paginationComplete == true) R.string.IcegramGiftArchiveDiagYes else R.string.IcegramGiftArchiveDiagNo))
        row(7, R.string.IcegramGiftArchiveDiagCache, when (value?.cache) {
            ProfileGiftArchiveDiagnostic.Cache.SERVER -> getString(R.string.IcegramGiftArchiveDiagServer)
            ProfileGiftArchiveDiagnostic.Cache.CLIENT -> getString(R.string.IcegramGiftArchiveDiagClientCache)
            else -> getString(R.string.IcegramGiftArchiveDiagUnknown)
        })
        row(8, R.string.IcegramGiftArchiveDiagReason,
            if (value?.missingMarked == true) getString(R.string.IcegramGiftArchiveDiagMarked)
            else value?.reason?.code ?: ProfileGiftArchiveDiagnostic.Reason.NOT_VISITED_BEFORE.code)
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when {
            profileId > 0 && item.id == Item.DIAGNOSTICS.id -> {
                diagnosticsExpanded = !diagnosticsExpanded
                listView.adapter?.update(true)
            }
            item.id == Item.REMEMBER.id -> {
                toggleBooleanSettingAndRefresh(item) { enabled ->
                    IcegramConfig.setProfileGiftArchiveEnabled(enabled)
                    if (enabled && profileId > 0) ProfileGiftArchiveController.requestFreshProfileGifts(currentAccount, profileId)
                }
                refresh()
            }
            profileId <= 0 && item.id == Item.PROFILE_LIMIT.id -> showChoice(
                R.string.IcegramProfileGiftArchivePerProfile, intArrayOf(25, 50, 100, 250, 500),
                IcegramConfig.getProfileGiftArchiveLimit()) {
                IcegramConfig.setProfileGiftArchiveLimit(it)
                ProfileGiftArchiveController.trimToCurrentLimits()
                listView.adapter?.update(true)
            }
            profileId <= 0 && item.id == Item.TOTAL_LIMIT.id -> showChoice(
                R.string.IcegramProfileGiftArchiveTotal, intArrayOf(100, 250, 500, 1000, 2500),
                IcegramConfig.getProfileGiftArchiveTotalLimit()) {
                IcegramConfig.setProfileGiftArchiveTotalLimit(it)
                ProfileGiftArchiveController.trimToCurrentLimits()
                listView.adapter?.update(true)
            }
            profileId <= 0 && item.id == Item.DELETE_AFTER.id -> showRetentionChoice()
            profileId <= 0 && item.id == Item.CLEAR_ALL.id -> showClearAllConfirmation()
            profileId <= 0 && item.id >= PROFILE_ID_START -> {
                val index = item.id - PROFILE_ID_START
                if (index in profiles.indices) presentFragment(ProfileGiftArchiveActivity(profiles[index].profileId, currentAccount))
            }
            profileId > 0 && item.id == Item.CLEAR_PROFILE.id -> showClearProfileConfirmation()
            profileId > 0 && item.id >= GIFT_ID_START -> entries.getOrNull(item.id - GIFT_ID_START)?.let {
                ProfileGiftArchiveUi.showEntry(this, currentAccount, profileId, it)
            }
        }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        if (profileId > 0 && item.id >= GIFT_ID_START) {
            entries.getOrNull(item.id - GIFT_ID_START)?.let {
                ProfileGiftArchiveUi.showRemove(this, currentAccount, profileId, it)
                return true
            }
        }
        return super.onLongClick(item, view, position, x, y)
    }

    private fun refresh() {
        if (closed) return
        loading = true
        listView.adapter?.update(true)
        if (profileId > 0) {
            ProfileGiftArchiveController.loadEntries(currentAccount, profileId) { result ->
                if (closed) return@loadEntries
                entries.clear()
                entries.addAll(result)
                loading = false
                listView.adapter?.update(true)
            }
            ProfileGiftArchiveController.loadDiagnostic(currentAccount, profileId) { result ->
                if (closed) return@loadDiagnostic
                diagnostic = result
                listView.adapter?.update(true)
            }
        } else {
            ProfileGiftArchiveController.loadProfiles(currentAccount) { result ->
                if (closed) return@loadProfiles
                profiles.clear()
                profiles.addAll(result)
                loading = false
                listView.adapter?.update(true)
            }
        }
    }

    private fun showChoice(titleRes: Int, values: IntArray, selected: Int, onSelected: (Int) -> Unit) {
        val labels = values.map(Int::toString).toTypedArray()
        showDialog(AlertDialog.Builder(context, resourceProvider)
            .setTitle(getString(titleRes))
            .setItems(labels) { _, which ->
                if (which in values.indices) onSelected(values[which])
            }
            .create())
    }

    private fun showRetentionChoice() {
        val days = intArrayOf(0, 30, 90, 180, 365)
        val labels = days.map(::retentionLabel).toTypedArray()
        showDialog(AlertDialog.Builder(context, resourceProvider)
            .setTitle(getString(R.string.IcegramProfileGiftArchiveRetention))
            .setItems(labels) { _, which ->
                if (which in days.indices) {
                    IcegramConfig.setProfileGiftArchiveDeleteAfterDays(days[which])
                    ProfileGiftArchiveController.trimToCurrentLimits()
                    listView.adapter?.update(true)
                }
            }
            .create())
    }

    private fun retentionLabel(days: Int): String = if (days == 0) {
        getString(R.string.IcegramProfileGiftArchiveRetentionOff)
    } else {
        LocaleController.formatString(R.string.IcegramProfileGiftArchiveDays, days)
    }

    private fun showClearAllConfirmation() {
        showDialog(AlertDialog.Builder(context, resourceProvider)
            .setTitle(getString(R.string.IcegramProfileGiftArchiveClearAll))
            .setMessage(getString(R.string.IcegramProfileGiftArchiveClearAllConfirm))
            .setNegativeButton(getString(R.string.Cancel), null)
            .setPositiveButton(getString(R.string.IcegramProfileGiftArchiveClearAll)) { _, _ ->
                ProfileGiftArchiveController.clearAll()
                profiles.clear()
                listView.adapter?.update(true)
            }
            .create())
    }

    private fun showClearProfileConfirmation() {
        showDialog(AlertDialog.Builder(context, resourceProvider)
            .setTitle(getString(R.string.IcegramProfileGiftArchiveClearProfile))
            .setMessage(getString(R.string.IcegramProfileGiftArchiveClearProfileConfirm))
            .setNegativeButton(getString(R.string.Cancel), null)
            .setPositiveButton(getString(R.string.IcegramProfileGiftArchiveClearProfile)) { _, _ ->
                ProfileGiftArchiveController.clearProfile(currentAccount, profileId)
                entries.clear()
                listView.adapter?.update(true)
            }
            .create())
    }
}

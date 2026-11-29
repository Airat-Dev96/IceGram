package com.exteragram.messenger.preferences

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import org.icegram.messenger.IcegramConfig
import org.icegram.messenger.DeletedArchiveMedia
import org.icegram.messenger.DeletedMessageEntry
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.io.File
import java.util.ArrayList

class DeletedChatArchiveActivity(private val ownerDialogId: Long, account: Int) : BasePreferencesActivity() {
    init { setCurrentAccount(account) }
    private val snapshots = ArrayList<DeletedMessageEntry>()
    private val localPaths = HashMap<Long, String>()
    private var page = 0
    private var hasNext = false
    private var loading = false
    private var closed = false
    private var video: VideoView? = null
    private companion object {
        const val PAGE_SIZE = 40
        const val ENTRY_START = 1000
        const val PREVIOUS = 1
        const val NEXT = 2
        const val CLEAR = 3
        const val ENABLE = 4
    }

    override fun getTitle(): String = getString(R.string.IcegramDeletedInChat)
    override fun onResume() {
        super.onResume()
        loadPage()
    }
    override fun onPause() {
        video?.stopPlayback()
        video = null
        super.onPause()
    }
    override fun onFragmentDestroy() {
        closed = true
        video?.stopPlayback()
        video = null
        super.onFragmentDestroy()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asShadow(getString(R.string.IcegramDeletedLocalInfo)))
        val enabled = IcegramConfig.isDeletedMessageMarkingEnabled()
        val excluded = IcegramConfig.isMessageHistoryExcluded(currentAccount, ownerDialogId)
        if (!enabled) {
            items.add(UItem.asShadow(getString(R.string.IcegramDeletedOptionOff)))
            items.add(uButton(ENABLE, getString(R.string.IcegramDeletedEnable)))
        } else if (excluded) items.add(UItem.asShadow(getString(R.string.IcegramDeletedExcluded)))
        if (loading) items.add(UItem.asShadow(getString(R.string.AyugramMessageHistoryLoading)))
        else if (snapshots.isEmpty()) {
            if (enabled && !excluded) items.add(UItem.asShadow(getString(R.string.IcegramDeletedEmpty)))
        }
        else snapshots.forEachIndexed { index, entry ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(10f), AndroidUtilities.dp(16f), AndroidUtilities.dp(10f))
                setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider))
            }
            val path = localPaths[entry.id]
            val type = DeletedArchiveMedia.type(entry.mediaType, path)
            if (path != null && (type == DeletedArchiveMedia.PHOTO || type == DeletedArchiveMedia.VIDEO)) {
                val image = BackupImageView(context)
                image.setImage(if (type == DeletedArchiveMedia.VIDEO) "vthumb://0:$path" else path, "64_64", null)
                row.addView(image, LinearLayout.LayoutParams(AndroidUtilities.dp(64f), AndroidUtilities.dp(64f)).apply {
                    marginEnd = AndroidUtilities.dp(12f)
                })
            }
            val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val sender = MessagesController.getInstance(currentAccount).getPeerName(entry.senderId)
                .takeIf { it.isNotBlank() } ?: getString(R.string.IcegramDeletedUnknownSender)
            text.addView(label(sender, true))
            text.addView(label(LocaleController.formatString(R.string.IcegramDeletedDates,
                LocaleController.formatDateTime(entry.messageDate.toLong(), true),
                LocaleController.formatDateTime(entry.deletedAt.toLong(), true)), false))
            val content = entry.text.orEmpty().ifEmpty { mediaLabel(type) }
            text.addView(label(content, false).apply { maxLines = 6 })
            if (type != DeletedArchiveMedia.NONE) text.addView(label(mediaLabel(type) + " · " +
                getString(if (path == null) R.string.IcegramDeletedMediaUnavailable else R.string.IcegramDeletedOpenLocal), false))
            row.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.setOnClickListener { showEntry(entry) }
            row.setOnLongClickListener { showActions(entry); true }
            items.add(UItem.asCustom(ENTRY_START + index, row))
        }
        if (page > 0) items.add(uButton(PREVIOUS, getString(R.string.AyugramMessageHistoryPrevious)))
        if (hasNext) items.add(uButton(NEXT, getString(R.string.AyugramMessageHistoryNext)))
        items.add(uButton(CLEAR, getString(R.string.IcegramDeletedClearChat), red = true))
    }

    private fun label(value: String, title: Boolean): TextView = TextView(context).apply {
        text = value
        textSize = if (title) 16f else 14f
        setTextColor(Theme.getColor(if (title) Theme.key_windowBackgroundWhiteBlackText else Theme.key_windowBackgroundWhiteGrayText, resourceProvider))
        if (title) setTypeface(typeface, Typeface.BOLD)
    }
    private fun mediaLabel(type: Int): String = getString(when (type) {
        DeletedArchiveMedia.PHOTO -> R.string.IcegramDeletedPhoto
        DeletedArchiveMedia.VIDEO -> R.string.IcegramDeletedVideo
        DeletedArchiveMedia.NONE -> R.string.IcegramDeletedNoText
        else -> R.string.IcegramDeletedFile
    })
    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            ENABLE -> {
                IcegramConfig.setDeletedMessageMarkingEnabled(true)
                page = 0
                loadPage()
            }
            PREVIOUS -> if (!loading && page > 0) { page--; loadPage() }
            NEXT -> if (!loading && hasNext) { page++; loadPage() }
            CLEAR -> showDialog(AlertDialog.Builder(context, resourceProvider)
                .setTitle(getString(R.string.IcegramDeletedClearChat))
                .setMessage(getString(R.string.IcegramDeletedClearConfirm))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.IcegramDeletedClearChat)) { _, _ ->
                    MessagesStorage.getInstance(currentAccount).clearDeletedMessageSnapshots(ownerDialogId) {
                        if (!closed) { page = 0; loadPage() }
                    }
                }.create())
            else -> snapshots.getOrNull(item.id - ENTRY_START)?.let(::showEntry)
        }
    }
    private fun loadPage() {
        if (closed || loading || ownerDialogId == 0L) return
        loading = true
        listView.adapter?.update(true)
        MessagesStorage.getInstance(currentAccount).loadDeletedMessagesPage(page * PAGE_SIZE, PAGE_SIZE + 1, ownerDialogId) { result ->
            Utilities.globalQueue.postRunnable {
                val paths = HashMap<Long, String>()
                result.take(PAGE_SIZE).forEach { entry ->
                    entry.mediaPath?.let { path -> if (path.isNotEmpty() && File(path).isFile) paths[entry.id] = path }
                }
                AndroidUtilities.runOnUIThread {
                    if (!closed) {
                        snapshots.clear()
                        snapshots.addAll(result.take(PAGE_SIZE))
                        localPaths.clear()
                        localPaths.putAll(paths)
                        hasNext = result.size > PAGE_SIZE
                        loading = false
                        listView.adapter?.update(true)
                    }
                }
            }
        }
    }
    private fun showEntry(entry: DeletedMessageEntry) {
        showDialog(AlertDialog.Builder(context, resourceProvider)
            .setTitle(getString(R.string.IcegramDeletedInChat))
            .setMessage(entry.text.orEmpty().ifEmpty { mediaLabel(DeletedArchiveMedia.type(entry.mediaType, entry.mediaPath)) })
            .setPositiveButton(getString(R.string.IcegramDeletedActions)) { _, _ -> showActions(entry) }
            .setNegativeButton(getString(R.string.Close), null).create())
    }
    private fun showActions(entry: DeletedMessageEntry) {
        val actions = ArrayList<String>()
        val callbacks = ArrayList<() -> Unit>()
        if (!entry.text.isNullOrEmpty()) {
            actions.add(getString(R.string.IcegramDeletedCopy))
            callbacks.add { AndroidUtilities.addToClipboard(entry.text) }
        }
        localPaths[entry.id]?.let { path ->
            actions.add(getString(R.string.IcegramDeletedOpenLocal))
            callbacks.add { openLocal(entry, path) }
        }
        actions.add(getString(R.string.IcegramDeletedRemove))
        callbacks.add {
            MessagesStorage.getInstance(currentAccount).removeDeletedMessageSnapshot(ownerDialogId, entry.id) {
                if (!closed) { if (snapshots.size == 1 && page > 0) page--; loadPage() }
            }
        }
        showDialog(AlertDialog.Builder(context, resourceProvider).setItems(actions.toTypedArray()) { _, which ->
            callbacks.getOrNull(which)?.invoke()
        }.create())
    }
    private fun openLocal(entry: DeletedMessageEntry, path: String) {
        try {
            when (DeletedArchiveMedia.type(entry.mediaType, path)) {
                DeletedArchiveMedia.PHOTO -> {
                    val image = BackupImageView(context)
                    image.setImage(path, "1024_1024", null)
                    showDialog(AlertDialog.Builder(context, resourceProvider).setView(image,
                        AndroidUtilities.dp(320f))
                        .setPositiveButton(getString(R.string.Close), null).create())
                }
                DeletedArchiveMedia.VIDEO -> {
                    val player = VideoView(context)
                    player.setVideoPath(path)
                    player.setOnPreparedListener { if (!closed) player.start() }
                    video = player
                    val dialog = AlertDialog.Builder(context, resourceProvider).setView(player,
                        AndroidUtilities.dp(320f))
                        .setPositiveButton(getString(R.string.Close), null).create()
                    dialog.setOnDismissListener { player.stopPlayback(); video = null }
                    showDialog(dialog)
                }
                else -> parentActivity?.let { AndroidUtilities.openForView(File(path), File(path).name,
                    null, it, resourceProvider, true) }
            }
        } catch (_: Exception) {
            showDialog(AlertDialog.Builder(context, resourceProvider)
                .setMessage(getString(R.string.IcegramDeletedMediaUnavailable))
                .setPositiveButton(getString(R.string.Close), null).create())
        }
    }
}

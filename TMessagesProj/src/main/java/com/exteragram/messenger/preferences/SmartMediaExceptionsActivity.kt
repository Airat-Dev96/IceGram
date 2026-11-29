package com.exteragram.messenger.preferences

import android.os.Bundle
import android.view.View
import org.icegram.messenger.SmartMediaController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.DialogsActivity
import java.util.ArrayList

class SmartMediaExceptionsActivity : BasePreferencesActivity() {
    private val dialogs = ArrayList<Long>()
    private val controller get() = SmartMediaController.getInstance(currentAccount)

    override fun getTitle(): String = getString(R.string.IcegramSmartMediaExceptions)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        dialogs.clear()
        dialogs.addAll(controller.exceptions.sorted())
        items.add(uButton(1, getString(R.string.IcegramSmartMediaAddException), R.drawable.msg_add))
        items.add(UItem.asShadow(getString(R.string.IcegramSmartMediaExceptionsInfo)))
        dialogs.forEachIndexed { index, dialog ->
            items.add(uButton(100 + index, MessagesController.getInstance(currentAccount).getPeerName(dialog),
                subtext = getString(R.string.IcegramSmartMediaRemoveException)))
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id == 1) {
            val selector = DialogsActivity(Bundle().apply {
                putBoolean("onlySelect", true)
                putBoolean("checkCanWrite", false)
            })
            selector.setDelegate { fragment, selected, _, _, _, _, _, _ ->
                selected.forEach { controller.setExcluded(it.dialogId, true) }
                fragment.finishFragment()
                listView.adapter?.update(true)
                true
            }
            presentFragment(selector)
        } else if (item.id - 100 in dialogs.indices) {
            val dialog = dialogs[item.id - 100]
            showDialog(AlertDialog.Builder(context, resourceProvider).apply {
                setTitle(getString(R.string.IcegramSmartMediaRemoveException))
                setMessage(getString(R.string.IcegramSmartMediaRemoveExceptionInfo))
                setNegativeButton(getString(R.string.Cancel), null)
                setPositiveButton(getString(R.string.OK)) { _, _ ->
                    controller.setExcluded(dialog, false)
                    listView.adapter?.update(true)
                }
            }.create())
        }
    }
}

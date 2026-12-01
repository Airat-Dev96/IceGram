package com.exteragram.messenger.preferences

import android.content.Context
import android.view.View
import android.widget.EditText
import com.exteragram.messenger.preferences.utils.SettingsRegistry
import com.exteragram.messenger.preferences.components.UnifiedSettingsCell
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class IcegramSettingsSearchActivity : BasePreferencesActivity() {
    override val supportsSettingsSearch = false
    private var query = ""
    private var results: List<SettingsRegistry.SearchHit> = emptyList()

    override fun getTitle(): String = getString(R.string.UnifiedSearch)

    override fun createView(context: Context): View {
        val result = super.createView(context)
        val search = actionBar.menu.addItem(1, R.drawable.outline_header_search).setIsSearchField(true)
            .setActionBarMenuItemSearchListener(object : ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                override fun onTextChanged(editText: EditText) {
                    query = editText.text.toString().trim()
                    listView.adapter?.update(false)
                }
                override fun onSearchCollapse() { finishFragment() }
            })
        search.setSearchFieldHint(getString(R.string.UnifiedSearch))
        search.openSearch(true)
        return result
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        results = SettingsRegistry.getInstance().search(query)
        items.add(UItem.asHeader(getString(if (query.isEmpty()) R.string.Categories else R.string.Search)))
        results.forEachIndexed { index, hit ->
            items.add(UnifiedSettingsCell.of(index + 1, hit.icon(), hit.title(), hit.category()))
        }
        items.add(UItem.asShadow(getString(if (results.isEmpty()) R.string.UnifiedSearchEmpty else R.string.UnifiedSearchInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        results.getOrNull(item.id - 1)?.let { SettingsRegistry.getInstance().openSearchHit(it) }
    }
}

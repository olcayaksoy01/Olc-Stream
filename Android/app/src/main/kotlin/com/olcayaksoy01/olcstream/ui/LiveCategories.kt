package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olcayaksoy01.olcstream.core.searchKey

/** Yayın açıkken üst çubuk durmaz. Onun düğmeleri ve bütün kategoriler bu sayfadadır. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllCategoriesButton(navigator: Navigator, chips: List<ScreenChip>, selected: String?, onRefresh: () -> Unit, choose: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    BarButton(Icons.AutoMirrored.Rounded.FormatListBulleted, tr("Bütün kategoriler")) { isOpen = true }
    if (!isOpen) return
    val close = { isOpen = false }
    var query by remember { mutableStateOf("") }
    val key = query.searchKey
    val found = remember(chips, key) { if (key.isEmpty()) chips else chips.filter { key in it.title.searchKey } }
    val quiet = remember { FocusRequester() }
    ModalBottomSheet(close) {
        // Odak önce buraya gelir, yoksa klavye kendiliğinden açılıp sayfayı örter.
        Spacer(Modifier.focusRequester(quiet).focusable())
        LaunchedEffect(Unit) { runCatching { quiet.requestFocus() } }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text(tr("Kategori ara")) }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
            if (key.isEmpty()) {
                item { SheetLine(tr("Çoklu ekran"), icon = Icons.Rounded.GridView) { close(); navigator.open(Page.Screens) } }
                item { SheetLine(tr("TV rehberi"), icon = Icons.Rounded.CalendarViewDay) { close(); navigator.open(Page.Guide) } }
                item { SheetLine(tr("Ara"), icon = Icons.Rounded.Search) { close(); navigator.open(Page.Search) } }
                item { SheetLine(tr("Listeleri yenile"), icon = Icons.Rounded.Refresh) { close(); onRefresh() } }
                item { HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
            }
            if (found.isEmpty()) item { Text(tr("Bu adla kategori yok"), Modifier.padding(24.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
            items(found, key = { it.id }) { chip -> SheetLine(chip.title, chip.count, chip.id == selected) { close(); if (chip.id != selected) choose(chip.id) } }
        }
    }
}

@Composable
private fun SheetLine(title: String, count: Int? = null, isOn: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val color = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().tap(CardShape, onClick = onClick).heightIn(min = 50.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.weight(1f), color, fontSize = 16.sp, fontWeight = if (isOn) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        if (count != null) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}

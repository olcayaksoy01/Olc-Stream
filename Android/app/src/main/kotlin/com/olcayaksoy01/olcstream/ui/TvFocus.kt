package com.olcayaksoy01.olcstream.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Televizyon, kutu ve dokunmatiği olmayan cihazlar. */
fun Context.isTelevision(): Boolean =
    (getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)

/** Uygulama kumandayla mı kullanılıyor. */
val LocalIsTv = staticCompositionLocalOf { false }

/** Sayfada kumandanın en son durduğu yer. Alt sayfadan geri dönünce oraya gidilir. */
class PageFocus(var last: String? = null) {
    var wanted = last
    /** Sayfada henüz hiçbir yere gelinmedi. */
    val isFresh get() = last == null

    fun reset() { last = null; wanted = null }

    companion object { val Saver = Saver<PageFocus, String>({ it.last.orEmpty() }, { PageFocus(it.ifEmpty { null }) }) }
}

/** Menüde üstüne gelinen sekme tıklanmadan açılır. O sırada kumanda menüde kalır, açılan sayfa onu kapmaz. */
class MenuFocus {
    var holds = false
    /** Kumanda menüde, açık sekmenin üstünde mi. */
    var isInMenu by mutableStateOf(false)
    /** Menüden sayfaya her geçişte artar, sayfa kumandayı o zaman alır. */
    var entries by mutableStateOf(0)
    /** Kumandanın menüden önce durduğu sayfa, kumanda menüdeyken boştur. */
    var place: Pair<Tab, Page?>? = null
    /** Üstünde durulan kart liste yenilenince kalktı, sayfanın ilk kartı kumandayı alır. */
    var isLost = false
}

val LocalMenuFocus = staticCompositionLocalOf { MenuFocus() }

val LocalPageFocus = staticCompositionLocalOf<PageFocus?> { null }

/**
 * Kumandayla gelinen yeri kalın çerçeveyle gösterir ve hatırlar. Düğmenin ve kartın tıklama niteliğinden önce yazılır.
 * `first`: sayfa açılınca kumanda burada başlar.
 */
fun Modifier.tvFocus(shape: Shape = CardShape, first: Boolean = false) = composed {
    if (!LocalIsTv.current) return@composed Modifier
    val page = LocalPageFocus.current
    val menu = LocalMenuFocus.current
    val id = rememberSaveable { Random.nextLong().toString(36) }
    val requester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    LaunchedEffect(page, first, menu.entries) {
        if (page == null || menu.holds) return@LaunchedEffect
        if (first && menu.isLost) {
            menu.isLost = false
            page.wanted = null
            runCatching { requester.requestFocus() }
            return@LaunchedEffect
        }
        // Son durulan yer artık yoksa (ilk hesap eklenince "Hesap ekle" düğmesi gibi) yine ilk yerden başlanır.
        if (first && page.wanted != null && page.wanted != id) {
            delay(500)
            if (menu.holds) return@LaunchedEffect
            if (page.wanted != null) page.reset()
        }
        if (page.wanted == id || (first && page.isFresh)) {
            page.wanted = null
            runCatching { requester.requestFocus() }
        }
    }
    focusRequester(requester)
        .onFocusChanged { isFocused = it.isFocused; if (it.isFocused) { page?.last = id; page?.wanted = null } }
        .then(if (isFocused) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, shape) else Modifier)
}

/** Yazı kutusundan yukarı ve aşağı okla çıkılır. */
fun Modifier.leavesWithArrows() = composed {
    val focus = LocalFocusManager.current
    onPreviewKeyEvent { event ->
        val direction = when (event.key) { Key.DirectionUp -> FocusDirection.Up; Key.DirectionDown -> FocusDirection.Down; else -> return@onPreviewKeyEvent false }
        if (event.type == KeyEventType.KeyDown) focus.moveFocus(direction)
        true
    }
}

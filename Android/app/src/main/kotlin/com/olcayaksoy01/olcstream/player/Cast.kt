package com.olcayaksoy01.olcstream.player

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.RendererDiscoverer
import org.videolan.libvlc.RendererItem

/** Ev ağındaki Chromecast'ler. Arama yalnızca sayfası açıkken ya da yayın televizyondayken sürer. */
class Cast(private val context: Context) {
    private val mutableTargets = MutableStateFlow<List<RendererItem>>(emptyList())
    val targets: StateFlow<List<RendererItem>> = mutableTargets
    /** Bulunan televizyonlar yalnızca onları bulan kitaplıkla kullanılabilir, oynatıcı da bununla kurulur. */
    var vlc: LibVLC? = null
        private set
    private var searches: List<RendererDiscoverer> = emptyList()
    private val lock by lazy {
        (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("olcstream").apply { setReferenceCounted(false) }
    }

    fun search() {
        if (searches.isNotEmpty()) return
        val vlc = vlc ?: LibVLC(context, arrayListOf("--no-video-title-show", "--quiet")).also { vlc = it }
        lock.acquire()
        searches = RendererDiscoverer.list(vlc).orEmpty().map { kind ->
            RendererDiscoverer(vlc, kind.name).apply {
                setEventListener { event ->
                    val item = event.item ?: return@setEventListener
                    if (event.type == RendererDiscoverer.Event.ItemAdded) { item.retain(); mutableTargets.update { list -> list.filter { it.name != item.name } + item } }
                    else if (event.type == RendererDiscoverer.Event.ItemDeleted) mutableTargets.update { list -> list.filter { it.name != item.name } }
                }
                start()
            }
        }
    }

    fun stop() {
        if (searches.isEmpty()) return
        for (search in searches) { search.setEventListener(null); search.stop(); search.release() }
        searches = emptyList()
        mutableTargets.value = emptyList()
        lock.release()
    }
}

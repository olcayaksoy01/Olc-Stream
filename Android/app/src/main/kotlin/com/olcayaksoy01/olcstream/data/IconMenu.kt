package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.content.ComponentName
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.ui.isTelevision

/** Uygulamanın simgesine basılı tutunca çıkabilen seçenekler. Kimlikler iPhone yedeğindekilerle aynıdır. */
enum class IconMenu(val id: String, val title: String, private val icon: Int, internal val link: String? = null) {
    Continue("devamEt", tr("İzlemeye devam et"), R.mipmap.ikon_tema_perde), Newest("yeniEklenenler", tr("Yeni eklenenler"), R.mipmap.ikon_tema_yildizlar, "yeni"),
    Live("canli", tr("Canlı TV"), R.mipmap.ikon_tema_retrotv, "sekme:Live"), Movies("filmler", tr("Filmler"), R.mipmap.ikon_tema_misir, "sekme:Movie"),
    Series("diziler", tr("Diziler"), R.mipmap.ikon_tema_perde, "sekme:Series"), Radio("radyo", tr("Radyo"), R.mipmap.ikon_tema_plak, "sekme:Radio"),
    LastChannel("sonKanal", tr("Son kanal"), R.mipmap.ikon_tema_retrotv), Calendar("takvim", tr("Takvim"), R.mipmap.ikon_tema_gundogumu, "takvim"),
    Library("kitaplik", tr("Kitaplık"), R.mipmap.ikon_tema_inci, "kitaplik"), Favorites("favoriKanallar", tr("Favori kanallar"), R.mipmap.ikon_tema_yildizlar),
    Cameras("kameralar", tr("Kameralar"), R.mipmap.ikon_tema_bogaz, "sekme:Cameras"), Suggestions("neIzlesem", tr("Ne izlesem?"), R.mipmap.ikon_tema_neon, "oneri"),
    Followed("takip", tr("Takip ettiklerim"), R.mipmap.ikon_tema_ay, "takip"), Weather("hava", tr("Hava durumu"), R.mipmap.ikon_tema_gunes, "hava"),
    Radar("radar", tr("Hava radarı"), R.mipmap.ikon_tema_yagmurmavisi, "radar"), Sports("spor", tr("Spor radarı"), R.mipmap.ikon_tema_orman, "sekme:Sports");

    companion object {
        /** Android'in çoğu ana ekranı en çok dördünü gösterir. */
        const val LIMIT = 4
        val standard = listOf(Continue, Newest, Live, Movies, Series, Radio)
        fun of(saved: List<String>?): List<IconMenu> = saved?.mapNotNull { id -> entries.firstOrNull { it.id == id } }?.distinct() ?: standard

        /** Menü yalnızca uygulamadan çıkınca görülebilir, o sırada yenilenir. Gösterecek içeriği olmayanın yerini sıradaki alır. */
        fun publish(app: OlcStreamApp) {
            if (app.isTelevision()) return
            val library = app.library
            val chosen = of(library.look.value.iconMenu)
            fun make(id: String, title: String, icon: Int, link: String) = ShortcutInfoCompat.Builder(app, id).setShortLabel(title.take(40)).setIcon(IconCompat.createWithResource(app, icon))
                .setActivity(ComponentName(app.packageName, "com.olcayaksoy01.olcstream.simge.${AppIcon.current(app)}"))
                .setIntent(Intent("ac:$link", null, app, MainActivity::class.java).putExtra(Notifier.LINK, link)).build()
            fun to(entry: IconMenu, item: MediaItem) = make(entry.id, item.shownName, entry.icon, "icerik:${item.id}")
            val all = chosen.mapNotNull { entry ->
                when (entry) {
                    Favorites -> null
                    Continue -> library.progress.value.firstOrNull()?.let { to(entry, it.item) }
                    LastChannel -> library.recentChannels.value.firstOrNull()?.let { to(entry, it) }
                    else -> make(entry.id, entry.title, entry.icon, entry.link!!)
                }
            } + if (Favorites in chosen) library.favorites.value.filter { it.kind == MediaKind.Live }.take(LIMIT).map { make("kanal-${it.id}", it.shownName, Favorites.icon, "icerik:${it.id}") } else emptyList()
            // Bazı ana ekranlar sık yenilemeyi ya da kapalı simgeyi geri çevirir, menü eski hâliyle kalır.
            try { ShortcutManagerCompat.setDynamicShortcuts(app, all.take(minOf(LIMIT, ShortcutManagerCompat.getMaxShortcutCountPerActivity(app)))) } catch (_: IllegalArgumentException) { } catch (_: IllegalStateException) { }
        }
    }
}

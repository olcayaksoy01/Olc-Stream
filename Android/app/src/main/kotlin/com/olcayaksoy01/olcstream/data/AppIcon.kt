package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.content.ComponentName
import android.content.pm.PackageManager
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.IconPace
import com.olcayaksoy01.olcstream.ui.iconPictures

/** Ana ekrandaki simge. Her simge manifestte ayrı bir girişdir, yalnızca seçileni açıktır. */
object AppIcon {
    enum class Group(val id: String, val title: String, val icons: List<Pair<String, String>>) {
        Art("sanat", tr("Sanat"), listOf("ataturk" to tr("Atatürk"), "fatih" to tr("Fatih Sultan Mehmet"), "inci" to tr("İnci Küpeli Kız"), "monalisa" to "Mona Lisa", "kaplumbaga" to tr("Kaplumbağa Terbiyecisi"), "yildizli" to tr("Yıldızlı Gece"), "vangogh" to "Van Gogh",
            "aycicek" to tr("Ayçiçekleri"), "kargalar" to tr("Buğday Tarlası"), "dalga" to tr("Büyük Dalga"), "gundogumu" to tr("Gün Doğumu"), "semsiye" to tr("Şemsiyeli Kadın"), "ciglik" to tr("Çığlık"), "opucuk" to tr("Öpücük")).themes),
        Classic("klasik", tr("Klasik"), listOf("ay" to tr("Ay"), "gunes" to tr("Güneş"), "yildizlar" to tr("Yıldızlar"), "aydinlik" to tr("Aydınlık"), "orman" to tr("Orman"), "col" to tr("Çöl"), "yelkenli" to tr("Yelkenli"), "karli" to tr("Karlı köy")).themes),
        Moons("ay", tr("Ay ve yıldız"), listOf("ayplay" to tr("Ay play"), "ayyildiz" to tr("Ay yıldız"), "ayplaymor" to tr("Mor ay play"), "ayyildizmor" to tr("Mor ay yıldız"), "hilal" to tr("Hilal")).themes),
        Views("manzara", tr("Manzaralar"), listOf("kapadokya" to tr("Kapadokya"), "bogaz" to tr("Boğaz"), "kizkulesi" to tr("Kız Kulesi"), "kutup" to tr("Kutup ışığı"), "fener" to tr("Deniz feneri"), "bahar" to tr("Bahar")).themes),
        Sky("gokyuzu", tr("Gökyüzü renkleri"), listOf("seftali" to tr("Şeftali"), "alev" to tr("Alev"), "gecemoru" to tr("Gece moru"), "yagmurmavisi" to tr("Yağmur mavisi"), "bulutgrisi" to tr("Bulut grisi"), "gunisigi" to tr("Gün ışığı"), "bulutsu" to tr("Bulutsu"),
            "bulutsuisik" to tr("Bulutsu ışığı"), "parlayangece" to tr("Parlayan gece"), "kuzeymavisi" to tr("Kuzey mavisi")).themes),
        Screen("ekran", tr("Ekran ve müzik"), listOf("perde" to tr("Perde"), "misir" to tr("Mısır"), "retrotv" to tr("Eski TV"), "neon" to "Neon", "uzay" to tr("Uzay"), "plak" to tr("Plak")).themes),
        Colors("renk", tr("Renkler"), listOf("mor" to tr("Mor"), "mavi" to tr("Mavi"), "kirmizi" to tr("Kırmızı"), "yesil" to tr("Yeşil"), "turuncu" to tr("Turuncu"), "pembe" to tr("Pembe"), "altin" to tr("Altın"), "turkuaz" to tr("Turkuaz"), "lacivert" to tr("Lacivert"),
            "bordo" to tr("Bordo"), "lila" to tr("Lila"), "gumus" to tr("Gümüş"), "siyah" to tr("Siyah"))),
    }

    /** Uygulama ekrandayken simge değişmez, bazı cihazlar açık uygulamayı kapatır. */
    @Volatile var isOpen = false

    private fun isOn(app: OlcStreamApp, icon: String) = when (app.packageManager.getComponentEnabledSetting(ComponentName(app.packageName, "com.olcayaksoy01.olcstream.simge.$icon"))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == "mor"
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    /** Ana ekranda şu an duran simge. */
    fun current(app: OlcStreamApp) = iconPictures.keys.firstOrNull { isOn(app, it) } ?: "mor"

    /** Uygulamadan çıkarken ve arkada yenilenirken: süresi dolduysa sıradaki simgeyi seçer, seçileni ana ekrana uygular. */
    fun settle(app: OlcStreamApp) {
        if (isOpen) return
        val library = app.library
        val now = System.currentTimeMillis()
        if (library.look.value.let { it.shufflesIcon && IconPace.isDue(it.iconHours, it.iconChangedAt, now) }) library.updateLook { look ->
            val all = Group.entries.filter { it.id !in look.skippedIcons }.flatMap { it.icons }.map { it.first }
            look.copy(icon = IconPace.next(look.iconMode, all, look.icon) ?: look.icon, iconChangedAt = now)
        }
        val chosen = library.look.value.shownIcon.takeIf { it in iconPictures } ?: "mor"
        val packages = app.packageManager
        fun name(icon: String) = ComponentName(app.packageName, "com.olcayaksoy01.olcstream.simge.$icon")
        fun isOn(icon: String) = isOn(app, icon)
        if (isOn(chosen)) return
        // Önce yenisi açılır, uygulama bir an bile ana ekransız kalmaz.
        packages.setComponentEnabledSetting(name(chosen), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (icon in iconPictures.keys) if (icon != chosen && isOn(icon)) packages.setComponentEnabledSetting(name(icon), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}

private val List<Pair<String, String>>.themes get() = map { "tema_${it.first}" to it.second }

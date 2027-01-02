package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr

import com.olcayaksoy01.olcstream.core.searchKey

/** Aranabilen bir ayar sayfası ve içindeki ayarlar. */
class SettingsEntry(val title: String, val page: Page, private val onTv: Boolean? = null, vararg val topics: String) {
    fun isShown(isTv: Boolean) = onTv == null || onTv == isTv
}

private val settingsEntries = listOf(
    SettingsEntry(tr("Hesaplar"), Page.Accounts, null, tr("Hesap ekle"), tr("IPTV karşılaştırması"), tr("Listeleri yenile"), tr("Yayın akışını (EPG) yenile"), tr("Şimdi güncelle"), tr("Hesap girişinde kategori sor"), tr("DNS sunucusu")),
    SettingsEntry(tr("Kategoriler"), Page.Categories, null, tr("Kategori gizle"), tr("Kategori sırası")),
    SettingsEntry(tr("Profiller"), Page.Profiles, null, tr("Profil ekle"), tr("Açılışta profil sor")),
    SettingsEntry(tr("Çocuk modu"), Page.ChildSettings, null, tr("Ebeveyn şifresi"), tr("Günlük süre sınırı"), tr("Kategori kilidi")),
    SettingsEntry(tr("Eklentiler"), Page.Addons, null, tr("Eklenti ekle")),
    SettingsEntry(tr("Oynatıcı"), Page.Players, null, "ExoPlayer", "VLC", "mpv", tr("Film ve dizileri şununla aç"), "Just Player"),
    SettingsEntry(
        tr("Oynatma ve Canlı TV"), Page.PlayerSettings, null, tr("Olc Enhance görüntü iyileştirme"), tr("Küçük pencere (PiP)"), tr("Ekran kilitliyken ses"), tr("Oynatıcı düğmeleri"), tr("Jeneriği / özeti atla düğmesi"), tr("Sonraki bölüm"),
        tr("Atlama süresi"), tr("Oynatıcıyı yatay başlat"), tr("Ses dili"), tr("Sessizde otomatik altyazı"), tr("Türler menüsü"), tr("Film bilgi barı"), tr("Yayın akışı adresleri"), tr("Ülke seç"), "User-Agent", tr("Canlı TV açılışı"), tr("Kanalı kendiliğinden başlat"),
        tr("Ön izleme"), tr("Ön izlemelerin sesi"), tr("Başlangıç tamponu (buffer)"), tr("Temiz kanal açılışı"), tr("Canlı yayın akış formatı"), tr("Açılış animasyonu")),
    SettingsEntry(tr("Saat ve hava durumu"), Page.WeatherSettings, null, tr("Saati göster"), tr("Tarihi göster"), tr("Hava durumunu göster"), tr("İzlerken yeri"), tr("Hava kaynağı"), tr("Hava anahtarları"), tr("Bağlantı bilgisini göster"), tr("Bağlantı bilgisi konumu")),
    SettingsEntry(tr("Altyazı"), Page.Subtitles, null, tr("Yazı boyutu"), tr("Yazı rengi"), tr("Yazı tipi"), tr("Harf kenarı"), tr("Konum"), tr("Altyazıyı sesli oku"), tr("Arama dili")),
    SettingsEntry(tr("Film bilgisi"), Page.TitleSettings, null, tr("TMDB anahtarı")),
    SettingsEntry(tr("Listeler"), Page.Lists, null, tr("Favorileri sırala"), tr("Başlıkları sadeleştir"), tr("Silinecek kelimeler")),
    SettingsEntry("Trakt", Page.Trakt, null, tr("Trakt hesabı"), tr("İzleme geçmişi eşitleme")),
    SettingsEntry(tr("Dil"), Page.Language, null, "Language", *AppLanguage.entries.map { it.title }.toTypedArray()),
    SettingsEntry(tr("Görünüm"), Page.Appearance, null, tr("Arayüz"), tr("Yeni"), tr("Klasik"), tr("Tema"), tr("Arka plan rengi"), tr("Ekran tasarımı"), tr("Ana sayfa tasarımı"), tr("Gece modu"), tr("Yazı stili"), tr("Yazı boyutu"), tr("Afiş boyutu"), tr("Dizi bölümleri"), tr("Menü rengi")),
    SettingsEntry(tr("Ana sayfa"), Page.HomeRows, null, tr("Sade ana sayfa"), tr("Ana sayfa satırları"), tr("Ana sayfaya kategori ekle"), tr("Hesap durumu")),
    SettingsEntry(tr("Sekmeler"), Page.Tabs, null, tr("Sekme çubuğu"), tr("Sekme ekle"), tr("Keşfet sekmesi"), tr("Sekme sırası")),
    SettingsEntry(tr("Uygulama simgesi"), Page.Icons, null, tr("Simge değişimi"), tr("Otomatik simge")),
    SettingsEntry(tr("Simge menüsü"), Page.IconMenuPage, false, tr("Simgeye basılı tutunca çıkan menü")),
    SettingsEntry(tr("Bildirimler"), Page.Alerts, null, tr("Yaklaşan yağmur ve kar"), tr("Şiddetli hava uyarıları"), tr("Dizilerin yeni bölümleri"), tr("Yeni eklenen filmler"), tr("Maç bildirimleri")),
    SettingsEntry(tr("Erişilebilirlik"), Page.Accessibility, null, "TalkBack", tr("Oynatıcı düğmeleri kalsın")),
    SettingsEntry(tr("Televizyon ve ekran koruyucu"), Page.Television, true, tr("Ekran koruyucuyu şimdi aç"), tr("Ekran koruyucunun resimleri")),
    SettingsEntry(tr("Widget'lar"), Page.Widgets, false, tr("Widget ekle")),
    SettingsEntry(tr("Yedekle ve geri yükle"), Page.Backup, null, tr("Yedek al"), tr("Otomatik yedek"), tr("Yedekten dön"), "pCloud"),
    SettingsEntry(tr("Hakkında"), Page.About, null, tr("Sürüm")))

/** Yazılan sözlerin hepsini adında ya da bir ayarında taşıyan sayfalar, uyan ayarlarıyla. */
fun foundSettings(query: String, isTv: Boolean): List<Pair<SettingsEntry, List<String>>> {
    val words = query.searchKey.split(' ').filter { it.isNotEmpty() }
    fun fits(name: String) = name.searchKey.let { key -> words.all { it in key } }
    return if (words.isEmpty()) emptyList() else settingsEntries.filter { it.isShown(isTv) }.mapNotNull { entry ->
        val topics = entry.topics.filter(::fits)
        if (topics.isEmpty() && !fits(entry.title)) null else entry to topics
    }
}

package com.olcayaksoy01.olcstream.core

/** Sayfalardaki hava ve saat satırının yeri. `phone`: iPhone yedeğindeki adı. */
enum class PageSpot(val phone: String, val title: String) {
    AboveBar("aboveBar", tr("En üstte")), Top("top", tr("Üst düğmelerin altında")), Bottom("bottom", tr("En altta")), Hidden("hidden", tr("Kapalı"))
}

/** İzlerken hava ve saatin görüntüdeki yeri. */
enum class PlayerSpot(val phone: String, val title: String) {
    Automatic("automatic", tr("Kendiliğinden")), TopStart("topLeading", tr("Sol üst")), Top("top", tr("Üst orta")), TopEnd("topTrailing", tr("Sağ üst")),
    BottomStart("bottomLeading", tr("Sol alt")), Bottom("bottom", tr("Alt orta")), BottomEnd("bottomTrailing", tr("Sağ alt")), Hidden("hidden", tr("Kapalı"))
}

/** İzlerken hesabın bağlantı sayısının durduğu köşe. */
enum class ConnectionSpot(val phone: String, val title: String) { TopStart("solUst", tr("Sol üst")), TopEnd("sagUst", tr("Sağ üst")), BottomStart("solAlt", tr("Sol alt")), BottomEnd("sagAlt", tr("Sağ alt")) }

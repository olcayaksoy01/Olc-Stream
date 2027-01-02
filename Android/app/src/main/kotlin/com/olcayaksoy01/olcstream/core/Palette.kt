package com.olcayaksoy01.olcstream.core

/** Uygulamanın zemin ve vurgu renkleri, iPhone'dakilerle aynı. Tema listesinden ya da "Arka plan rengi" sayfasından seçilir. `background` boşsa uygulamanın kendi renkleri kalır. */
class Palette private constructor(val id: String, val title: String, val background: Long?, val card: Long, val raised: Long, val accent: Long?, val isLight: Boolean = false) {
    companion object {
        val standard = Palette("", tr("Carbon (Varsayılan)"), null, 0, 0, null)

        val themes = listOf(
            standard,
            Palette("oled", tr("OLED Siyah"), 0xFF000000, 0xFF121214, 0xFF1F1F22, null),
            Palette("gece", tr("Gece Mavisi"), 0xFF0A1428, 0xFF14233F, 0xFF1E3154, 0xFF5B9DFF),
            Palette("gunbatimi", tr("Gün Batımı"), 0xFF24101A, 0xFF3A1B26, 0xFF4D2732, 0xFFFF8A5B),
            Palette("orman", tr("Orman"), 0xFF0B1C14, 0xFF142E21, 0xFF1D3F2E, 0xFF5FD08A),
            Palette("cam", tr("Cam"), 0xFF1B2733, 0xFF2A3947, 0xFF384A5A, 0xFF8FD6F5),
            Palette("acik", tr("Açık"), 0xFFF4F4F8, 0xFFFFFFFF, 0xFFE9E9EF, null, isLight = true))

        val backgrounds = listOf(
            Palette("z-siyah", tr("Siyah"), 0xFF000000, 0xFF141416, 0xFF222226, 0xFF3FC8E4),
            Palette("z-gece", tr("Gece Mavisi"), 0xFF0B1630, 0xFF15254A, 0xFF1F3460, 0xFF4D94FF),
            Palette("z-murdum", tr("Mürdüm"), 0xFF1E0F2B, 0xFF301B43, 0xFF40275A, 0xFFC07BFF),
            Palette("z-grafit", tr("Grafit"), 0xFF1C1C1E, 0xFF2C2C2F, 0xFF3B3B3F, 0xFFC9C9D1),
            Palette("z-zumrut", tr("Zümrüt"), 0xFF06231A, 0xFF0E3829, 0xFF174B38, 0xFF3DDC97),
            Palette("z-bordo", tr("Bordo"), 0xFF2A0B12, 0xFF43151F, 0xFF58202C, 0xFFFF8F4D),
            Palette("z-petrol", tr("Petrol"), 0xFF06222A, 0xFF0F3640, 0xFF194954, 0xFF35D0C8),
            Palette("z-kahve", tr("Kahve"), 0xFF22170F, 0xFF36271B, 0xFF483527, 0xFFD9A876),
            Palette("z-gul", tr("Gül Kurusu"), 0xFF2B151D, 0xFF43242F, 0xFF573240, 0xFFFF8FB4),
            Palette("z-zeytin", tr("Zeytin"), 0xFF1B1F0C, 0xFF2D3316, 0xFF3D4521, 0xFFC5DB4A),
            Palette("z-indigo", tr("İndigo"), 0xFF15133A, 0xFF232055, 0xFF312D6E, 0xFFA7A0FF),
            Palette("z-celik", tr("Çelik"), 0xFF16202A, 0xFF243240, 0xFF324454, 0xFF7FB2DC),
            Palette("z-bronz", tr("Bronz"), 0xFF241B08, 0xFF3A2D12, 0xFF4D3D1C, 0xFFE8BC4C))

        fun find(id: String) = (themes + backgrounds).firstOrNull { it.id == id } ?: standard
    }
}

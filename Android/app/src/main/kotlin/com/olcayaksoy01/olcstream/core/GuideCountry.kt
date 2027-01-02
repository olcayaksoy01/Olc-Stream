package com.olcayaksoy01.olcstream.core

import java.text.Collator

/** Herkese açık hazır yayın akışları, ülke ülke. [channel]: ülke değil tek bir kanalın akışıysa kanalın adı. */
class GuideCountry(val code: String, private val files: List<String>, private val channel: String? = null) {
    val addresses get() = files.map { "https://epgshare01.online/epgshare01/epg_ripper_$it.xml.gz" }
    val name get() = channel ?: RadioCountry.name(code)
    val symbol get() = if (channel != null) "⚽️" else code.map { String(Character.toChars(127_397 + it.code)) }.joinToString("")
    /** Türk kanalları başta aranır, aynı adlı yabancı kanalın akışı onların yerine geçmez. */
    val isTurkish get() = channel != null || code == "TR"

    fun isIn(list: List<String>) = list.containsAll(addresses)
    fun addedTo(list: List<String>): List<String> { val new = addresses - list.toSet(); return if (isTurkish) new + list else list + new }

    companion object {
        val turkish = listOf(GuideCountry("TR", listOf("TR3", "TR1")), GuideCountry("SSPORTPLUS", listOf("SSPORTPLUS1"), "S Sport Plus"))
        private val others = ("AE1 AL1 AR1 AT1 AU1 BA1 BE2 BG1 BR1 CA2 CH1 CY1 CZ1 DE1 DK1 ES1 FI1 FR1 GR1 HR1 HU1 IL1 IN1 IT1 JP1 KR1 MX1 NL1 NO1 PL1 PT1 RO1 " +
            "RS1 SA2 SE1 UA1 UK1 US2").split(" ").map { GuideCountry(it.take(2).replace("UK", "GB"), listOf(it)) }

        fun sortedOthers(): List<GuideCountry> = Collator.getInstance(AppLanguage.locale).let { rule -> others.sortedWith { a, b -> rule.compare(a.name, b.name) } }
        fun of(address: String) = (turkish + others).firstOrNull { address in it.addresses }
    }
}

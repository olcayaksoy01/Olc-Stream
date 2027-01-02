package com.olcayaksoy01.olcstream.core

import kotlinx.serialization.Serializable

/** Uygulamayı kullanan kişi. Her birinin favorileri ve izledikleri ayrıdır, hesaplar ve ayarlar ortaktır. */
@Serializable
data class Profile(val id: String, val name: String, val emoji: String, /** `COLORS` içindeki sıra. */ val color: Int = 0) {
    val isMain get() = id == MAIN
    val tint get() = COLORS[color.coerceIn(COLORS.indices)]

    /** Listenin diskteki adı. İlk profil, profiller gelmeden önceki dosyaları kullanır. */
    fun file(name: String) = if (isMain) name else "profil-$id-$name"

    companion object {
        /** İlk profil silinemez, Trakt hesabı yalnızca onundur. */
        const val MAIN = "00000000-0000-0000-0000-000000000001"
        val first = Profile(MAIN, "Ben", "😀")
        val COLORS = listOf(0xFF3B82F6, 0xFF8B5CF6, 0xFFEC4899, 0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF22C55E, 0xFF14B8A6)
        val EMOJIS = listOf("😀", "😎", "🤓", "🥳", "😇", "🤠", "👨", "👩", "👦", "👧", "👶", "👴", "👵", "🦁", "🐯", "🐼", "🦊", "🐱", "🐶", "🦄", "⚽️", "🏀", "🎮", "🎬", "🎧", "🚀", "🌟", "🌸", "🔥", "👑")

        /** Dosya adı kimlikten kurulduğu için yalnızca UUID biçimindekiler alınır. */
        private val isValid = Regex("[0-9A-Fa-f-]{36}")
        fun complete(saved: List<Profile>) = saved.filter { isValid.matches(it.id) }.distinctBy { it.id }.let { list -> if (list.any { it.isMain }) list else listOf(first) + list }
    }
}

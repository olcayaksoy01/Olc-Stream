package com.olcayaksoy01.olcstream.core

/** Çocuk modunda bugün kullanılan süre. `day`: hangi gün sayıldığı, yeni günde süre baştan başlar. */
data class ChildTime(val day: String = "", val seconds: Long = 0) {
    fun on(today: String) = if (today == day) this else ChildTime(today)
    fun plus(more: Long, today: String) = on(today).let { it.copy(seconds = it.seconds + more) }
    /** `minutes`: günlük sınır, 0 ise sınır yoktur. */
    fun isOver(minutes: Int, today: String) = minutes > 0 && on(today).seconds >= minutes * 60L

    companion object {
        const val STEP = 15
        const val MOST = 480

        fun name(minutes: Int): String {
            val (hours, rest) = minutes / 60 to minutes % 60
            return if (minutes == 0) tr("Kapalı") else listOfNotNull(tr("{1} saat", hours).takeIf { hours > 0 }, tr("{1} dakika", rest).takeIf { rest > 0 }).joinToString(" ")
        }
    }
}

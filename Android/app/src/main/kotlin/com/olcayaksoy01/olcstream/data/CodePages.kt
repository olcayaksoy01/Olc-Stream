package com.olcayaksoy01.olcstream.data

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.olcayaksoy01.olcstream.core.Pace
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Az bellekli televizyon uygulamanın kodunu diskten parça parça okur. Bir sekmeye ilk girişte ekran bu okumaları bekliyor, Radyo'da
 * 0,3 saniye kaybediyordu. Kod dosyaları burada, kumanda dururken arka planda önceden okunur. Sistem bellek isterse bunları geri alır.
 */
object CodePages {
    private var readAt = 0L

    fun read(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (readAt != 0L && now - readAt < 5 * 60_000) return
        readAt = now
        thread(name = "kod-okuma", isDaemon = true) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            // Açılışın kendi işleri bitsin.
            SystemClock.sleep(3_000)
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val files = files(context.packageName)
            val size = files.sumOf { it.length() }
            // Kod sığmayacaksa okumak öteki uygulamaların belleğini boşaltırdı.
            if (memory.lowMemory || size > (memory.availMem - memory.threshold) / 2) { Log.i("OlcStream", "Kod okunmadı: ${size shr 20} MB, boş ${memory.availMem shr 20} MB"); return@thread }
            val began = SystemClock.elapsedRealtime()
            val buffer = ByteArray(1 shl 17)
            for (file in files) try {
                file.inputStream().use { stream -> while (stream.read(buffer) >= 0) while (Pace.isBusy(600_000_000L)) SystemClock.sleep(50) }
            } catch (_: IOException) {}
            Log.i("OlcStream", "Kod okundu: ${size shr 20} MB, ${SystemClock.elapsedRealtime() - began} ms")
        }
    }

    /** Sistemin bu uygulama için derlediği dosyalar. Yerleri sürüme göre değişir, uygulamanın kendi bellek haritasından bulunur. */
    private fun files(name: String): List<File> = try {
        File("/proc/self/maps").useLines { lines ->
            lines.mapNotNull { line -> line.indexOf('/').takeIf { it > 0 }?.let(line::substring) }.filter { name in it && (it.endsWith(".odex") || it.endsWith(".vdex")) }.toSet().map(::File)
        }
    } catch (_: IOException) { emptyList() }
}

package com.olcayaksoy01.olcstream.core

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** Listelerin telefonda saklanan hâli. Kayıtlar bellekte de bu düzende durur, okurken öğe öğe kurulmaz. */
object CatalogFile {
    private const val VERSION = 1
    /** Dosyanın sonunda açılmış boyut yazar, okurken dizi bir kez ayrılır. Önceki sürümlerin dosyalarında yoktur. */
    private const val MARK = 0x4F4C4342

    /** İçerik diskteki ile aynıysa dosyaya dokunmaz ve `false` verir. */
    fun write(file: File, catalog: RawCatalog): Boolean {
        val temporary = File(file.path + ".yeni")
        val head = Packer("").apply {
            int(VERSION); int(catalog.categories.size)
            for (category in catalog.categories) { text(category.id); text(category.name) }
            int(catalog.items.size)
        }.bytes()
        val items = catalog.packed
        temporary.outputStream().use { raw ->
            val deflater = Deflater(Deflater.BEST_SPEED)
            try {
                val out = DeflaterOutputStream(raw, deflater, 1 shl 16)
                out.write(head)
                var at = items.from
                while (at < items.end) { Pace.rest(0); val size = minOf(1 shl 16, items.end - at); out.write(items.data, at, size); at += size }
                out.finish()
            } finally { deflater.end() }
            raw.write(Packer("").apply { int(MARK); int(head.size + items.end - items.from) }.bytes())
        }
        if (isSame(temporary, file)) { temporary.delete(); return false }
        if (!temporary.renameTo(file)) throw IOException("Liste kaydedilemedi")
        return true
    }

    private fun isSame(one: File, other: File): Boolean {
        if (!other.exists() || one.length() != other.length()) return false
        one.inputStream().buffered(1 shl 16).use { first -> other.inputStream().buffered(1 shl 16).use { second ->
            while (true) { val byte = first.read(); if (byte != second.read()) return false; if (byte < 0) return true }
        } }
        @Suppress("UNREACHABLE_CODE") return true
    }

    fun read(file: File, account: String): RawCatalog? {
        if (!file.exists()) return null
        return try {
            val data = inflate(file)
            if (data.intAt(0) != VERSION) return null
            var at = 8
            fun text(): String { val size = data.intAt(at); return data.textAt(at)!!.also { at += 4 + size } }
            val categories = List(data.intAt(4)) { Category(text(), text()) }
            RawCatalog(categories, Packed(account, data, at + 4, data.intAt(at)))
        } catch (_: IOException) { null } catch (_: RuntimeException) { null }
    }

    private fun inflate(file: File): ByteArray {
        val known = java.io.RandomAccessFile(file, "r").use { if (it.length() < 8) throw EOFException(); it.seek(it.length() - 8); if (it.readInt() == MARK) it.readInt() else -1 }
        var data = ByteArray(if (known >= 0) known else file.length().toInt() * 4)
        var end = 0
        val inflater = Inflater()
        try {
            InflaterInputStream(file.inputStream(), inflater, 1 shl 16).use { input ->
                while (true) {
                    Pace.rest(0)
                    if (end == data.size) { if (known >= 0) break; data = data.copyOf(data.size + data.size / 2) }
                    val read = input.read(data, end, minOf(1 shl 18, data.size - end))
                    if (read < 0) break
                    end += read
                }
            }
        } finally { inflater.end() }
        if (known >= 0 && end < known) throw EOFException()
        return if (data.size - end > data.size / 8) data.copyOf(end) else data
    }
}

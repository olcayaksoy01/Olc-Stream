package com.olcayaksoy01.olcstream.core

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** XMLTV yayın akışı. Kanallar adlarıyla bulunur, yalnızca yakın günler bellekte tutulur. */
class GuideFile(val programmes: Map<String, List<Programme>>, val channels: Int) {
    fun of(channel: MediaItem): List<Programme> = programmes[key(channel.name)].orEmpty()

    companion object {
        private fun key(name: String) = name.channelKey ?: name.searchKey

        fun read(stream: InputStream, now: Long = System.currentTimeMillis() / 1000): GuideFile {
            val input = BufferedInputStream(stream).apply { mark(4) }
            val isPacked = input.read() == 0x1f && input.read() == 0x8b
            input.reset()
            val names = HashMap<String, MutableList<String>>()
            val found = HashMap<String, MutableList<Programme>>()
            // Aynı program günde birkaç kez yayınlanır, adı bellekte bir kez durur.
            val titles = HashMap<String, String>()
            val handler = object : DefaultHandler() {
                private val text = StringBuilder()
                private var channel = ""
                private var times: Pair<Long, Long>? = null
                private var title: String? = null

                // Dosyanın dışarıdaki tanım dosyası indirilmez.
                override fun resolveEntity(publicId: String?, systemId: String?) = InputSource("".reader())

                override fun startElement(uri: String?, local: String?, name: String, attributes: Attributes) {
                    text.setLength(0)
                    when (name) {
                        "channel" -> channel = attributes.getValue("id").orEmpty()
                        "programme" -> {
                            channel = attributes.getValue("channel").orEmpty()
                            title = null
                            val (start, end) = time(attributes.getValue("start")) to time(attributes.getValue("stop"))
                            times = if (start != null && end != null && end > now - 3 * 3600 && start < now + 48 * 3600) start to end else null
                        }
                    }
                }

                override fun characters(characters: CharArray, start: Int, length: Int) { text.appendRange(characters, start, start + length) }

                override fun endElement(uri: String?, local: String?, name: String) {
                    when (name) {
                        "display-name" -> names.getOrPut(channel) { ArrayList() } += text.trim().toString()
                        "title" -> if (title == null) title = text.trim().toString().let { titles.getOrPut(it) { it } }
                        "programme" -> times?.let { (start, end) -> found.getOrPut(channel) { ArrayList() } += Programme(title.orEmpty().ifEmpty { "Program" }, start, end) }
                    }
                }
            }
            try { SAXParserFactory.newInstance().newSAXParser().parse(if (isPacked) GZIPInputStream(input) else input, handler) } catch (_: SAXException) {
                if (found.isEmpty()) throw SourceException(tr("Bu adresteki dosya yayın akışı (XMLTV) değil."))
            }
            val result = HashMap<String, List<Programme>>()
            for ((id, list) in found) { val sorted = list.sortedBy { it.start }; for (name in names[id].orEmpty() + id) result.getOrPut(key(name)) { sorted } }
            return GuideFile(result, found.size)
        }

        /** Bütün dünyanın akışını taşıyan tek dosya birkaç GB'a açılır, yarıda bırakılır. */
        fun copy(from: InputStream, to: OutputStream) {
            val buffer = ByteArray(1 shl 16)
            var size = 0L
            var limit = 0L
            while (true) {
                val count = from.read(buffer)
                if (count < 0) return
                if (limit == 0L && count > 0) limit = if (buffer[0] == 0x1f.toByte()) 30_000_000 else 250_000_000
                size += count
                if (size > limit) throw SourceException(tr("Bu dosya telefon için çok büyük. Ülke seç'ten ülkeleri tek tek aç."))
                to.write(buffer, 0, count)
            }
        }

        /** "20261231203000 +0300" */
        private fun time(text: String?): Long? {
            val digits = text?.trim()?.takeWhile(Char::isDigit)?.takeIf { it.length >= 12 } ?: return null
            val zone = text.trim().drop(digits.length).trim().replace(":", "")
            // Büyük dosyada on binlerce kez çalışır, bu yüzden tarih çözücü kurulmaz.
            fun part(from: Int, to: Int) = digits.substring(from, to).toInt()
            val day = runCatching { LocalDate.of(part(0, 4), part(4, 6), part(6, 8)) }.getOrNull() ?: return null
            val value = day.toEpochDay() * 86_400 + part(8, 10) * 3600 + part(10, 12) * 60
            val offset = if (zone.length == 5 && zone[0] in "+-") (zone.substring(1, 3).toInt() * 3600 + zone.substring(3).toInt() * 60) * (if (zone[0] == '-') -1 else 1) else 0
            return value - offset
        }
    }
}

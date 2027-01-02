package com.olcayaksoy01.olcstream.core

import java.io.InputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Dizi hâlindeki büyük listeyi kayıt kayıt okur ve yalnızca istenen alanları verir. Konusu, oyuncuları gibi kullanılmayan alanlar için
 * metin kurulmaz: yüz bin kayıtta yüzlerce megabayt çöp çıkar, zayıf televizyonda ekran onun temizlenmesini beklerdi.
 */
internal class JsonRecords(private val stream: InputStream, fields: List<String>) {
    /** Yazım beklenen gibi değil. Liste o zaman hoşgörülü okuyucuyla baştan okunur. */
    class Unexpected : Exception()

    private val names = fields.toTypedArray()
    private val keys = Array(fields.size) { fields[it].toByteArray() }
    private val buffer = ByteArray(1 shl 16)
    private var place = 0
    private var end = 0
    private var text = ByteArray(512)
    private var length = 0

    private fun peek(): Int {
        if (place == end) { end = stream.read(buffer, 0, buffer.size); place = 0; if (end <= 0) { end = 0; throw Unexpected() } }
        return buffer[place].toInt()
    }
    private fun next(): Int = peek().also { place++ }
    private fun sign(): Int { while (true) { val byte = peek(); if (byte > ' '.code || byte < 0) return byte; place++ } }
    private fun expect(character: Char) { if (sign() != character.code) throw Unexpected(); place++ }

    /** `use` her kayıt için aynı sözlüğü alır, saklamamalıdır. */
    fun read(use: (JsonObject) -> Unit) {
        val values = HashMap<String, JsonElement>()
        val record = JsonObject(values)
        if (sign() == 0xEF.toByte().toInt()) place += 3
        expect('[')
        if (sign() == ']'.code) return
        var index = 0
        while (true) {
            Pace.rest(index++)
            if (sign() == '{'.code) { values.clear(); fields(values); use(record) } else skip()
            when (sign()) { ','.code -> place++; ']'.code -> return; else -> throw Unexpected() }
        }
    }

    private fun fields(into: HashMap<String, JsonElement>) {
        expect('{')
        if (sign() == '}'.code) { place++; return }
        while (true) {
            sign(); string(true)
            val key = keys.indexOfFirst { isText(it) }
            expect(':')
            if (key < 0) skip() else value()?.let { into[names[key]] = it }
            when (sign()) { ','.code -> place++; '}'.code -> { place++; return }; else -> throw Unexpected() }
        }
    }

    private fun isText(key: ByteArray): Boolean {
        if (key.size != length) return false
        for (index in key.indices) if (key[index] != text[index]) return false
        return true
    }

    private fun value(): JsonElement? = when (sign()) {
        '"'.code -> { string(true); JsonPrimitive(String(text, 0, length, Charsets.UTF_8)) }
        '{'.code -> { skip(); null }
        '['.code -> {
            place++
            val list = ArrayList<JsonElement>()
            if (sign() == ']'.code) place++ else while (true) {
                value()?.let(list::add)
                when (sign()) { ','.code -> place++; ']'.code -> { place++; break }; else -> throw Unexpected() }
            }
            JsonArray(list)
        }
        else -> { word(); String(text, 0, length, Charsets.ISO_8859_1).let { if (it == "null") JsonNull else JsonPrimitive(it) } }
    }

    /** Sayı, `true`, `false` veya `null`. */
    private fun word() {
        length = 0
        while (true) { val byte = peek(); if (byte.toChar().isLetterOrDigit() || byte == '-'.code || byte == '+'.code || byte == '.'.code) { put(byte); place++ } else break }
        if (length == 0) throw Unexpected()
    }

    private fun skip() {
        var depth = 0
        do {
            when (sign()) {
                '"'.code -> string(false)
                '{'.code, '['.code -> { depth++; place++ }
                '}'.code, ']'.code -> { depth--; place++ }
                ','.code, ':'.code -> { if (depth == 0) throw Unexpected(); place++ }
                else -> word()
            }
        } while (depth > 0)
    }

    private fun put(byte: Int) { if (length == text.size) text = text.copyOf(length * 2); text[length++] = byte.toByte() }

    private fun string(keeps: Boolean) {
        if (next() != '"'.code) throw Unexpected()
        length = 0
        while (true) {
            val byte = next()
            if (byte == '"'.code) return
            if (byte != '\\'.code) { if (keeps) put(byte); continue }
            when (val kind = next().toChar()) {
                'u' -> letter(hex(), keeps)
                'n', 'r', 't', 'b', 'f' -> if (keeps) put(when (kind) { 'n' -> 10; 'r' -> 13; 't' -> 9; 'b' -> 8; else -> 12 })
                '"', '\\', '/' -> if (keeps) put(kind.code)
                else -> throw Unexpected()
            }
        }
    }

    private fun hex(): Int { var code = 0; repeat(4) { val digit = Character.digit(next(), 16); if (digit < 0) throw Unexpected(); code = code * 16 + digit }; return code }

    private fun letter(first: Int, keeps: Boolean) {
        var code = first
        // Simgeler iki parça hâlinde yazılır.
        if (code in 0xD800..0xDBFF) {
            if (next() != '\\'.code || next() != 'u'.code) throw Unexpected()
            val second = hex()
            if (second !in 0xDC00..0xDFFF) throw Unexpected()
            code = 0x10000 + ((code - 0xD800) shl 10) + (second - 0xDC00)
        } else if (code in 0xDC00..0xDFFF) throw Unexpected()
        if (!keeps) return
        when {
            code < 0x80 -> put(code)
            code < 0x800 -> { put(0xC0 or (code shr 6)); put(0x80 or (code and 63)) }
            code < 0x10000 -> { put(0xE0 or (code shr 12)); put(0x80 or ((code shr 6) and 63)); put(0x80 or (code and 63)) }
            else -> { put(0xF0 or (code shr 18)); put(0x80 or ((code shr 12) and 63)); put(0x80 or ((code shr 6) and 63)); put(0x80 or (code and 63)) }
        }
    }
}

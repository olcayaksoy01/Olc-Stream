package com.olcayaksoy01.olcstream.core

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageTest {
    private val folder = File("src/main/assets/diller")
    private val others = AppLanguage.entries.filter { it.code.isNotEmpty() && it != AppLanguage.Turkish }
    private fun texts(name: String) = AppLanguage.parse(File(folder, name).readText())
    private fun use(language: AppLanguage) = AppLanguage.use(language, emptyList()) { File(folder, it).readText() }

    @After fun turkish() = use(AppLanguage.Turkish)

    /** Koddaki her yazının yedi dilde de karşılığı vardır, yoksa ekranda Türkçe kalır. */
    @Test fun everyTextIsTranslated() {
        val call = Regex("\\btr\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        val used = File("src/main/kotlin").walk().filter { it.extension == "kt" }.flatMap { call.findAll(it.readText()).map { found -> found.groupValues[1] } }
            .map { it.replace("\\n", "\n").replace("\\\"", "\"").replace("\\$", "$").replace("\\\\", "\\") }.toSet()
        assertTrue(used.size > 1_500)
        for (language in others) {
            val known = texts("dil-${language.code}.json").keys + texts("android-${language.code}.json").keys
            assertEquals(language.code, emptyList<String>(), used.filter { it !in known })
        }
    }

    @Test fun placeholdersStay() {
        val slot = Regex("\\{\\d\\}|%[+.\\d]*[df]")
        for (language in others) for ((key, text) in texts("dil-${language.code}.json") + texts("android-${language.code}.json"))
            assertEquals("${language.code}: $key", slot.findAll(key).map { it.value }.toSet(), slot.findAll(text).map { it.value }.toSet())
    }

    @Test fun choosesAndFills() {
        assertEquals(AppLanguage.German, AppLanguage.preferred(listOf("ja-JP", "de-AT")))
        assertEquals(AppLanguage.English, AppLanguage.preferred(listOf("ja-JP")))
        use(AppLanguage.English)
        assertEquals("Season 2, episode 5", tr("{1}. sezon {2}. bölüm", 2, 5))
        assertEquals("Bilinmeyen kategori adı", tr("Bilinmeyen kategori adı"))
    }
}

package com.olcayaksoy01.olcstream.data

import android.content.Context
import android.content.res.Resources
import android.provider.Settings
import com.olcayaksoy01.olcstream.core.AppLanguage

/** Seçilen dil. Başlıklar açılışta bir kez kurulduğu için dil, uygulama yeniden başlatılarak değişir. */
object LanguageStore {
    private fun saved(context: Context) = context.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    fun choice(context: Context) = AppLanguage.of(saved(context).getString(AppLanguage.KEY, ""))

    /** Her şeyden önce, uygulama açılırken çağrılır. */
    fun start(context: Context) {
        val saved = saved(context)
        // Dil seçimi gelmeden önce kurulmuş uygulama Türkçe kalır, yeni kurulan cihazın dilinde açılır.
        if (AppLanguage.KEY !in saved) saved.edit().putString(AppLanguage.KEY, if (saved.all.isEmpty()) AppLanguage.System.code else AppLanguage.Turkish.code).apply()
        // Denemede sanal cihazın dili değiştirilmesin diye adb ile verilebilir.
        val asked = try { Settings.Global.getString(context.contentResolver, "olcstream_dil") } catch (_: SecurityException) { null }
        val languages = asked?.let(::listOf) ?: Resources.getSystem().configuration.let { now ->
            @Suppress("DEPRECATION") if (android.os.Build.VERSION.SDK_INT >= 24) (0 until now.locales.size()).map { now.locales[it].toLanguageTag() } else listOf(now.locale.toLanguageTag())
        }
        AppLanguage.use(choice(context), languages) { name -> context.assets.open("diller/$name").use { it.reader().readText() } }
    }

    /** Ana ekrandaki widget'lar eski dilde çizilmiş mi? Yalnızca bir kez doğru döner. */
    fun isWidgetStale(context: Context): Boolean {
        val code = AppLanguage.current.code
        if (saved(context).getString("widgetDili", AppLanguage.Turkish.code) == code) return false
        saved(context).edit().putString("widgetDili", code).apply()
        return true
    }

    fun choose(context: Context, language: AppLanguage) { saved(context).edit().putString(AppLanguage.KEY, language.code).commit() }
}

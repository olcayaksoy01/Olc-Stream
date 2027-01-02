package com.olcayaksoy01.olcstream.core

import java.net.URLEncoder
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Ekranda gösterilebilecek hatalar. Adreslerde parola bulunduğu için hiçbiri adres taşımaz. */
class SourceException(message: String) : Exception(message)

/** Kullanıcının eklediği hesap. `playlist` doluysa M3U bağlantısı, boşsa Xtream hesabıdır. */
@Serializable
data class Account(
    val id: String,
    val name: String,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val playlist: String? = null,
    val isHidden: Boolean = false,
    /** Boşsa Xtream veya M3U, doluysa `AccountType` kimliği. Alanların anlamı türe göre değişir, sunucuların kendi sınıfında yazar. */
    val kind: String? = null,
    /** Jellyfin ve Plex'in bu cihaza verdiği kimlik. */
    val extra: String = "",
) {
    val type get() = AccountType.of(kind)
    val isXtream get() = playlist == null && kind == null
    val isAddon get() = type == AccountType.Addon
    val typeTitle get() = type?.title ?: if (isXtream) tr("Xtream hesabı") else tr("M3U listesi")

    /** Parolanın günlüklere düşmesini önler. */
    override fun toString() = "Account(gizli)"

    fun api(action: String? = null, vararg parameters: Pair<String, String>): String =
        "$server/player_api.php?" + (listOf("username" to username, "password" to password) + listOfNotNull(action?.let { "action" to it }) + parameters)
            .joinToString("&") { (key, value) -> "$key=${value.encoded}" }

    fun live(id: Int, extension: String) = stream("live", id, extension)
    fun movie(id: Int, extension: String) = stream("movie", id, extension)
    fun episode(id: Int, extension: String) = stream("series", id, extension)

    private fun stream(folder: String, id: Int, extension: String) =
        "$server/$folder/${username.encoded}/${password.encoded}/$id.${extension.encoded}"

    companion object {
        /** `http://` veya `https://` yazılmamışsa güvenli bağlantı varsayılır. */
        fun normalizedServer(address: String): String {
            val text = address.trim().let { if ("://" in it) it else "https://$it" }
            val url = text.takeIf { ' ' !in it }?.toHttpUrlOrNull() ?: throw SourceException(tr("Sunucu adresi geçersiz. Örnek: http://sunucu.com:8080"))
            val path = url.encodedPath.removeSuffix("/player_api.php").removeSuffix("/get.php").removeSuffix("/xmltv.php").trimEnd('/')
            val hasPort = Regex("://[^/?#]*:\\d+").containsMatchIn(text)
            val host = if (':' in url.host) "[${url.host}]" else url.host
            return "${url.scheme}://$host${if (hasPort) ":${url.port}" else ""}$path"
        }

        /** Sağlayıcıların verdiği `.../get.php?username=...&password=...` bağlantısını Xtream hesabına çevirir. */
        fun fromPlaylistLink(id: String, name: String, link: String): Account? {
            val url = link.trim().toHttpUrlOrNull() ?: return null
            if (!url.encodedPath.endsWith("/get.php")) return null
            val username = url.queryParameter("username")?.ifEmpty { null } ?: return null
            val password = url.queryParameter("password")?.ifEmpty { null } ?: return null
            return Account(id, name, normalizedServer(link.trim().substringBefore('?')), username, password)
        }
    }
}

internal val String.encoded: String get() = URLEncoder.encode(this, "UTF-8").replace("+", "%20").replace("%7E", "~").replace("*", "%2A")

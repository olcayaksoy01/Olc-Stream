package com.olcayaksoy01.olcstream.core

import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class PCloudException(val kind: Kind, val code: Int = 0) : Exception("pCloud: $kind $code") {
    enum class Kind { /** Kullanıcı pCloud sayfasında izin vermedi. */ Denied, /** İzin pCloud'dan kaldırılmış. */ SignedOut, Full, Refused, Unexpected }

    val text: String get() = when (kind) {
        Kind.Denied -> tr("pCloud'da izin verilmedi.")
        Kind.SignedOut -> tr("pCloud bağlantısı sona ermiş. Yeniden bağlan.")
        Kind.Full -> tr("pCloud'da yer kalmamış.")
        Kind.Refused -> tr("Sunucu hata verdi ({1}).", code)
        Kind.Unexpected -> tr("Sunucunun yanıtı okunamadı.")
    }
}

/** pCloud oturumu. Hesap Avrupa'daysa istekler ayrı sunucuya gider. */
@Serializable
data class PCloudSession(val token: String, val host: String)

data class PCloudFile(val id: Long, val name: String, val modified: Instant?)

/** pCloud'da yalnızca uygulamanın kendi klasörüne yedek koyar ve oradan okur. `send` isteği yollar, yanıtın gövdesini verir. */
class PCloudClient(private val send: suspend (url: String, body: RequestBody?) -> ByteArray) {
    /** Oturum anahtarı adrese yazılmaz, istek gövdesinde gider. */
    private suspend fun <T> call(session: PCloudSession, method: String, serializer: kotlinx.serialization.KSerializer<T>, vararg values: Pair<String, String>): T {
        val body = FormBody.Builder().add("access_token", session.token).apply { for ((name, value) in values) add(name, value) }.build()
        return read(send("https://${session.host}/$method", body), serializer)
    }

    suspend fun email(session: PCloudSession) = call(session, "userinfo", User.serializer()).email

    private suspend fun folder(session: PCloudSession) = call(session, "createfolderifnotexists", Folder.serializer(), "path" to "/Olc Stream").metadata.folderid

    /** Klasördeki yedekler, en yenisi başta. */
    suspend fun backups(session: PCloudSession): List<PCloudFile> =
        call(session, "listfolder", Folder.serializer(), "folderid" to folder(session).toString()).metadata.contents
            .filter { !it.isfolder && it.fileid != null && it.name.endsWith(CloudBackupName.END) }
            .map { PCloudFile(it.fileid!!, it.name, date(it.modified)) }
            .sortedByDescending { it.modified ?: Instant.MIN }

    /** Aynı adlı dosya varsa yenisi yerine geçer, pCloud eskisini önceki sürüm olarak tutar. */
    suspend fun upload(session: PCloudSession, name: String, data: ByteArray) {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("access_token", session.token).addFormDataPart("folderid", folder(session).toString()).addFormDataPart("nopartial", "1")
            .addFormDataPart("file", name, data.toRequestBody("application/octet-stream".toMediaType())).build()
        if (read(send("https://${session.host}/uploadfile", body), Uploaded.serializer()).fileids.isEmpty()) throw PCloudException(PCloudException.Kind.Unexpected)
    }

    suspend fun download(session: PCloudSession, file: PCloudFile): ByteArray {
        val link = call(session, "getfilelink", Link.serializer(), "fileid" to file.id.toString())
        val host = link.hosts.firstOrNull { it.endsWith(".pcloud.com") } ?: throw PCloudException(PCloudException.Kind.Unexpected)
        return send("https://$host${link.path}", null)
    }

    suspend fun delete(session: PCloudSession, file: PCloudFile) { call(session, "deletefile", JsonObject.serializer(), "fileid" to file.id.toString()) }

    /** Başka cihazda verilen izni bekler. Sunucu izin verilene kadar yanıtı tutar, izin yoksa boş döner. */
    suspend fun waiting(host: String, request: String): PCloudSession? {
        val body = FormBody.Builder().add("client_id", ID).add("request_id", request).build()
        val answer = try { read(send("https://$host/oauth2_token", body), Granted.serializer()) } catch (error: PCloudException) { if (error.kind == PCloudException.Kind.Unexpected || error.kind == PCloudException.Kind.Refused) return null else throw error }
        return PCloudSession(answer.access_token, place(null, answer.locationid?.toString()) ?: host)
    }

    @Serializable private class User(val email: String)
    @Serializable private class Entry(val name: String = "", val isfolder: Boolean = false, val fileid: Long? = null, val folderid: Long = 0, val modified: String? = null, val contents: List<Entry> = emptyList())
    @Serializable private class Folder(val metadata: Entry)
    @Serializable private class Uploaded(val fileids: List<Long>)
    @Serializable private class Link(val hosts: List<String>, val path: String)
    @Suppress("PropertyName") @Serializable private class Granted(val access_token: String, val locationid: Int? = null)

    companion object {
        /** pCloud'daki uygulama kaydının herkese açık numarası, gizli değildir. */
        const val ID = "OppMEsO3iVp"
        /** pCloud'daki uygulama kaydında da bu adres yazar. */
        const val REDIRECT = "olcstream://pcloud"
        val hosts = listOf("api.pcloud.com", "eapi.pcloud.com")

        /** Girişi bu cihazda yapanın açacağı sayfa. */
        fun page(state: String) = "https://my.pcloud.com/oauth2/authorize?client_id=$ID&response_type=token&redirect_uri=${URLEncoder.encode(REDIRECT, "UTF-8")}&state=$state"
        /** Girişi başka cihazda yapanın açacağı sayfa. İzin verilince `waiting` oturumu alır. */
        fun pageElsewhere(request: String) = "https://my.pcloud.com/oauth2/authorize?client_id=$ID&response_type=poll_token&request_id=$request"

        private fun place(host: String?, location: String?): String? = host ?: when (location) { "1" -> hosts[0]; "2" -> hosts[1]; else -> null }

        /** pCloud'un geri döndüğü adresteki oturum. Başka bir isteğe ait cevap kabul edilmez. */
        fun session(address: String, state: String): PCloudSession {
            val values = (address.substringAfter('#', "") + "&" + address.substringBefore('#').substringAfter('?', "")).split('&')
                .filter { '=' in it }.asReversed().associate { it.substringBefore('=') to try { URLDecoder.decode(it.substringAfter('='), "UTF-8") } catch (_: IllegalArgumentException) { "" } }
            if (values["state"] != state) throw PCloudException(PCloudException.Kind.Unexpected)
            if ("error" in values) throw PCloudException(PCloudException.Kind.Denied)
            val token = values["access_token"].orEmpty()
            val host = place(values["hostname"], values["locationid"]) ?: hosts[0]
            if (token.isEmpty() || host !in hosts) throw PCloudException(PCloudException.Kind.Unexpected)
            return PCloudSession(token, host)
        }

        private fun <T> read(data: ByteArray, serializer: kotlinx.serialization.KSerializer<T>): T = try {
            val answer = lenientJson.decodeFromString(JsonObject.serializer(), data.toString(Charsets.UTF_8))
            when (val result = (answer["result"] as? JsonPrimitive)?.intOrNull ?: throw PCloudException(PCloudException.Kind.Unexpected)) {
                0 -> lenientJson.decodeFromJsonElement(serializer, answer)
                1000, 2000, 2094, 2095 -> throw PCloudException(PCloudException.Kind.SignedOut)
                2008 -> throw PCloudException(PCloudException.Kind.Full)
                else -> throw PCloudException(PCloudException.Kind.Refused, result)
            }
        } catch (_: SerializationException) { throw PCloudException(PCloudException.Kind.Unexpected) }

        /** Örnek: "Wed, 02 Oct 2013 14:29:11 +0000". */
        private val dates = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)
        private fun date(text: String?) = try { text?.let { OffsetDateTime.parse(it, dates).toInstant() } } catch (_: DateTimeParseException) { null }
    }
}

/** Buluttaki yedeklerin adları: her güne bir dosya, yalnızca son yedi gün kalır. iPhone'un, telefonun ve televizyonun yedekleri birbirinin yerine geçmez. */
object CloudBackupName {
    const val KEPT = 7
    const val END = ".olcyedek"
    private fun start(isTv: Boolean) = if (isTv) "Olc Stream Android TV " else "Olc Stream Android "

    fun name(day: LocalDate, isTv: Boolean) = start(isTv) + day + END

    /** Silinecek eski yedekler. Adı bu cihaz türünün verdiği gibi olmayan dosyaya dokunulmaz. */
    fun expired(files: List<PCloudFile>, isTv: Boolean): List<PCloudFile> {
        val own = Regex(Regex.escape(start(isTv)) + "\\d{4}-\\d{2}-\\d{2}" + Regex.escape(END))
        return files.filter { own.matches(it.name) }.sortedByDescending { it.name }.drop(KEPT)
    }
}

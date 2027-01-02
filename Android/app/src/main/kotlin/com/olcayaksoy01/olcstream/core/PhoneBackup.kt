package com.olcayaksoy01.olcstream.core

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okio.ByteString.Companion.decodeBase64
import org.w3c.dom.Element
import org.xml.sax.SAXException

/**
 * iPhone'daki Olc Stream'in yedek dosyası: hesaplar, favoriler, izleme geçmişi ve ayarlar.
 * Dosya düzeni: 5 bayt imza, 16 bayt tuz, 12 bayt sayaç, ardından AES-256-GCM ile şifrelenmiş JSON ve etiketi.
 */
object PhoneBackup {
    private val signature = "OLCY1".toByteArray()
    private const val SALT = 16
    private const val NONCE = 12

    class Person(val profile: Profile, val favorites: List<MediaItem>, val recents: List<MediaItem>, val marks: List<Mark>)

    class Result(
        val accounts: List<Account>, /** Android'de henüz açılmayan hesap türleri (Plex, Stalker…). */ val skipped: Int,
        val favorites: List<MediaItem> = emptyList(), val recents: List<MediaItem> = emptyList(), val marks: List<Mark> = emptyList(),
        /** Dosyadan eklenen listelerin içeriği, hesabın kimliğiyle. */
        val playlists: Map<String, ByteArray> = emptyMap(),
        /** iPhone'daki ayarlar, oradaki adlarıyla: metin, sayı, doğru/yanlış, liste, sözlük veya ham veri. */
        val settings: Map<String, Any> = emptyMap(),
        /** İlk profilin dışındakiler. */ val profiles: List<Person> = emptyList(),
    )

    /** İzlenen film veya bölüm. Süreler milisaniyedir. */
    class Mark(val item: MediaItem, val season: Int?, val episode: Int?, val position: Long, val duration: Long, val watchedAt: Long) {
        /** Sonuna kadar izlendi. */ val isOver get() = duration > 0 && position >= duration * 0.93
    }

    fun isBackup(data: ByteArray) = data.size > signature.size && data.copyOf(signature.size).contentEquals(signature)

    /** Dosyadan eklenen liste cihazda saklanır, adresi yerine bu yazılır. */
    const val LOCAL_PLAYLIST = "dosya:"
    private const val APPLE_EPOCH = 978_307_200L

    fun open(data: ByteArray, password: String): Result {
        val header = signature.size + SALT + NONCE
        if (data.size <= header || !isBackup(data)) throw SourceException(tr("Bu dosya bir Olc Stream yedeği değil."))
        val salt = data.copyOfRange(signature.size, signature.size + SALT)
        val plain = try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key(password, salt), "AES"), GCMParameterSpec(128, data, signature.size + SALT, NONCE))
                updateAAD(signature)
                doFinal(data, header, data.size - header)
            }
        } catch (_: GeneralSecurityException) {
            throw SourceException(tr("Yedek parolası yanlış."))
        }
        return try { read(lenientJson.parseToJsonElement(plain.toString(Charsets.UTF_8))) } catch (_: SerializationException) { throw SourceException(tr("Yedek okunamadı.")) }
    }

    /** PBKDF2-HMAC-SHA256, tek blok (32 bayt). Android 7'de hazır sınıfı yoktur. */
    internal fun key(password: String, salt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password.toByteArray().ifEmpty { ByteArray(1) }, "HmacSHA256")) }
        var block = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val result = block.copyOf()
        repeat(600_000 - 1) {
            block = mac.doFinal(block)
            for (index in result.indices) result[index] = (result[index].toInt() xor block[index].toInt()).toByte()
        }
        return result
    }

    private fun ByteArray.ifEmpty(other: () -> ByteArray) = if (isEmpty()) other() else this

    private fun read(root: JsonElement): Result {
        val body = root as? JsonObject ?: return Result(emptyList(), 0)
        val entries = body["entries"] as? JsonArray ?: return Result(emptyList(), 0)
        val playlists = HashMap<String, ByteArray>()
        val accounts = entries.mapNotNull { entry ->
            val source = (entry as? JsonObject)?.get("source") as? JsonObject ?: return@mapNotNull null
            val (id, name) = (source.text("id") ?: return@mapNotNull null) to (source.text("name") ?: tr("Hesap"))
            val secret = entry["secret"] as? JsonObject
            val xtream = (secret?.get("xtream") as? JsonObject)?.get("_0") as? JsonObject
            val playlist = ((secret?.get("playlist") as? JsonObject)?.get("_0") as? JsonPrimitive)?.contentOrNull
            fun secret(kind: String) = secret?.child(kind)?.child("_0")
            val (stalker, media, plex) = listOf(secret("stalker"), secret("mediaServer"), secret("plex"))
            val addon = secret?.child("addon")?.text("_0")
            val stored = if (secret == null) entry.text("playlist")?.let(::base64) else null
            when {
                xtream != null -> Account(id, name, xtream.text("server") ?: return@mapNotNull null, xtream.text("username").orEmpty(), xtream.text("password").orEmpty())
                playlist != null -> Account(id, name, playlist = playlist)
                stalker != null -> Account(id, name, stalker.text("portal") ?: return@mapNotNull null, stalker.text("mac") ?: return@mapNotNull null, kind = AccountType.Stalker.id)
                media != null -> Account(id, name, media.text("server") ?: return@mapNotNull null, media.text("userID") ?: return@mapNotNull null, media.text("token") ?: return@mapNotNull null, kind = AccountType.Media.id, extra = media.text("deviceID").orEmpty())
                plex != null -> Account(id, name, "", plex.text("serverID") ?: return@mapNotNull null, plex.text("userToken") ?: return@mapNotNull null, kind = AccountType.Plex.id, extra = plex.child("device")?.text("clientID").orEmpty())
                addon != null -> Account(id, name, addon, kind = AccountType.Addon.id)
                stored != null -> { playlists[id] = stored; Account(id, name, playlist = LOCAL_PLAYLIST + id) }
                else -> null
            }
        }
        return Result(
            accounts, entries.size - accounts.size, items(body, "favorites"), items(body, "recents"), marks(body["progress"]), playlists,
            body.text("settings")?.let(::base64)?.let(PropertyList::read).orEmpty(),
            (body["profiles"] as? JsonArray).orEmpty().mapNotNull { entry ->
                val (profile, library) = ((entry as? JsonObject)?.child("profile") ?: return@mapNotNull null) to (entry.child("library") ?: return@mapNotNull null)
                Person(Profile(profile.text("id") ?: return@mapNotNull null, profile.text("name") ?: "Profil", profile.text("emoji") ?: "😀", profile.integer("color")?.toInt() ?: 0), items(library, "favorites"), items(library, "recents"), marks(entry["progress"]))
            })
    }

    private fun marks(progress: JsonElement?): List<Mark> = ((progress as? JsonObject)?.get("entries") as? JsonObject)?.values.orEmpty().mapNotNull { value ->
            val entry = value as? JsonObject ?: return@mapNotNull null
            val item = (entry["item"] as? JsonObject)?.let(::item) ?: return@mapNotNull null
            val episode = entry["episode"] as? JsonObject
            Mark(
                item, episode?.integer("season")?.toInt(), episode?.integer("number")?.toInt(), milliseconds(entry, "position"), milliseconds(entry, "length"),
                milliseconds(entry, "date") + APPLE_EPOCH * 1000)
        }

    private fun milliseconds(record: JsonObject, key: String) = ((record.text(key)?.toDoubleOrNull() ?: 0.0) * 1000).toLong()

    private fun items(body: JsonObject, key: String) = (body[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::item) }

    /** iPhone'daki kimlik "HESAP/live-12", buradaki "HESAP/Live-12". */
    fun localId(id: String): String {
        val cut = id.indexOf('/') + 1
        return if (cut > 0 && cut < id.length) id.substring(0, cut) + id[cut].uppercaseChar() + id.substring(cut + 1) else id
    }

    private fun item(record: JsonObject): MediaItem? {
        // Eklentilerden gelenler bir hesaba bağlı değildir, burada açılamaz.
        val account = record.text("sourceID") ?: return null
        val kind = when (record.text("kind")) { "live" -> MediaKind.Live; "movie" -> MediaKind.Movie; "series" -> MediaKind.Series; else -> return null }
        return MediaItem(
            localId(record.text("id") ?: return null), account, kind, record.text("name") ?: return null, record.text("artworkURL"),
            remoteId = record.integer("remoteID")?.toInt() ?: 0, extension = record.text("fileExtension"), addedAt = record.integer("addedAt") ?: 0)
    }

}

/** Telefonun ayarları yazdığı Apple özellik listesi (XML). */
internal object PropertyList {
    fun read(data: ByteArray): Map<String, Any> = try {
        // Belge türü satırı internetteki bir dosyayı gösterir, okunmasın diye çıkarılır.
        val text = data.toString(Charsets.UTF_8).replaceFirst(Regex("<!DOCTYPE[^>]*>"), "")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream()).documentElement
        @Suppress("UNCHECKED_CAST")
        (root.children().firstOrNull()?.let(::value) as? Map<String, Any>).orEmpty()
    } catch (_: SAXException) {
        emptyMap()
    }

    private fun Element.children(): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun value(element: Element): Any? = when (element.tagName) {
        "string", "date" -> element.textContent
        "integer" -> element.textContent.trim().toLongOrNull()
        "real" -> element.textContent.trim().toDoubleOrNull()
        "true" -> true
        "false" -> false
        "data" -> base64(element.textContent)
        "array" -> element.children().mapNotNull(::value)
        "dict" -> element.children().chunked(2).mapNotNull { pair -> pair.getOrNull(1)?.let(::value)?.let { pair[0].textContent to it } }.toMap()
        else -> null
    }
}

/** Android 7'de hazır sınıfı yoktur. Satır sonları ve boşluklar atlanır. */
internal fun base64(text: String): ByteArray? = text.filterNot(Char::isWhitespace).decodeBase64()?.toByteArray()

package com.olcayaksoy01.olcstream.core

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** Bu uygulamanın kendi yedeği. Dosya düzeni iPhone'unkiyle aynıdır, yalnızca imzası ve içi başkadır. */
@Serializable
data class AppBackup(
    /** Parola içeren dosyalar, açık hâlleriyle. */ val secrets: Map<String, String> = emptyMap(),
    /** Base64. */ val files: Map<String, String> = emptyMap(),
    val settings: Map<String, Map<String, Value>> = emptyMap(),
) {
    /** Ayarın değeri, türüyle. */
    @Serializable
    data class Value(val text: String? = null, val whole: Int? = null, val long: Long? = null, val decimal: Float? = null, val switch: Boolean? = null, val set: Set<String>? = null)

    /** Paroladan üretilen anahtar. Otomatik yedek parolayı değil bunu saklar. */
    @Serializable
    class Key(val salt: ByteArray, val bytes: ByteArray)

    /** İçerik değişti mi diye bakmak için. Sıralar ve son yenileme zamanı sonucu değiştirmez. */
    fun digest(): String {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        fun add(text: String) { hash.update(text.toByteArray()); hash.update(0) }
        for ((name, text) in secrets.toSortedMap()) { add(name); add(text) }
        for ((name, text) in files.toSortedMap()) { add(name); add(text) }
        for ((name, values) in settings.toSortedMap()) for ((key, value) in values.toSortedMap()) if (key != "yenilendi") { add("$name/$key"); add(value.copy(set = value.set?.toSortedSet()).toString()) }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    fun seal(key: Key): ByteArray {
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val sealed = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.bytes, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(signature)
            doFinal(lenientJson.encodeToString(serializer(), this@AppBackup).toByteArray())
        }
        return signature + key.salt + nonce + sealed
    }

    companion object {
        private val signature = "OLCA1".toByteArray()

        fun key(password: String) = ByteArray(16).also(SecureRandom()::nextBytes).let { Key(it, PhoneBackup.key(password, it)) }
        fun isBackup(data: ByteArray) = data.size > 33 && data.copyOf(5).contentEquals(signature)

        fun open(data: ByteArray, password: String): AppBackup {
            if (!isBackup(data)) throw SourceException(tr("Bu dosya bir Olc Stream yedeği değil."))
            val plain = try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(PhoneBackup.key(password, data.copyOfRange(5, 21)), "AES"), GCMParameterSpec(128, data, 21, 12))
                    updateAAD(signature)
                    doFinal(data, 33, data.size - 33)
                }
            } catch (_: GeneralSecurityException) {
                throw SourceException(tr("Yedek parolası yanlış."))
            }
            return try { lenientJson.decodeFromString(serializer(), plain.toString(Charsets.UTF_8)) } catch (_: SerializationException) { throw SourceException(tr("Yedek okunamadı.")) }
        }
    }
}

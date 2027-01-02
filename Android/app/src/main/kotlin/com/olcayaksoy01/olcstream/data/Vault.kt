package com.olcayaksoy01.olcstream.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Hesap bilgilerini telefonun anahtar kasasındaki anahtarla şifreleyip saklar. Anahtar telefondan çıkmaz. */
class Vault(private val file: File) {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun write(text: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        file.writeAtomically(byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(text.toByteArray()))
    }

    /** Dosya yoksa ya da anahtar silinmişse (telefon sıfırlanınca) boştur. */
    fun read(): String? = try {
        val data = AtomicFile(file).readFully()
        val length = data[0].toInt()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 1, length)) }
        cipher.doFinal(data, 1 + length, data.size - 1 - length).toString(Charsets.UTF_8)
    } catch (_: FileNotFoundException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    }

    private companion object {
        const val ALIAS = "hesaplar"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Yazarken kapanırsa eski dosya sağlam kalır. */
fun File.writeAtomically(data: ByteArray) {
    val target = AtomicFile(this)
    val stream = target.startWrite()
    try {
        stream.write(data)
        target.finishWrite(stream)
    } catch (error: java.io.IOException) {
        target.failWrite(stream)
        throw error
    }
}

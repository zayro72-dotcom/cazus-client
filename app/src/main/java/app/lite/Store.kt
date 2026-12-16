package app.lite

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Профили хранятся в приватном файле приложения, зашифрованные ключом из Android Keystore.
// Формат: 'L' '1' <длина IV> <IV> <шифротекст>. Если шифрование недоступно — обычный JSON.
class Store(private val context: Context) {
    private val file = File(context.filesDir, "profiles.dat")
    private val alias = "lite-profiles"

    fun load(): String? {
        if (!file.exists()) return null
        return runCatching {
            val data = file.readBytes()
            if (data.size > 3 && data[0] == 'L'.code.toByte() && data[1] == '1'.code.toByte()) {
                val ivSize = data[2].toInt() and 0xFF
                if (data.size <= 3 + ivSize) return@runCatching ""
                val iv = data.copyOfRange(3, 3 + ivSize)
                val body = data.copyOfRange(3 + ivSize, data.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(body), Charsets.UTF_8)
            } else {
                String(data, Charsets.UTF_8)
            }
        }.getOrElse {
            // Ключ шифрования мог быть аннулирован системой — файл не трогаем, но и не падаем.
            runCatching { file.renameTo(File(context.filesDir, "profiles.broken")) }
            null
        }
    }

    fun save(text: String) {
        runCatching {
            val tmp = File(context.filesDir, "profiles.tmp")
            tmp.writeBytes(seal(text))
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeBytes(seal(text))
                tmp.delete()
            }
        }
    }

    private fun seal(text: String): ByteArray {
        val plain = text.toByteArray(Charsets.UTF_8)
        val sealed = runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val body = cipher.doFinal(plain)
            val iv = cipher.iv
            val out = ByteArrayOutputStream()
            out.write('L'.code)
            out.write('1'.code)
            out.write(iv.size)
            out.write(iv)
            out.write(body)
            out.toByteArray()
        }
        return sealed.getOrElse { plain }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getEntry(alias, null)
        if (existing is KeyStore.SecretKeyEntry) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}

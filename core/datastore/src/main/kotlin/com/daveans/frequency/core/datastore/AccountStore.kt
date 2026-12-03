package com.daveans.frequency.core.datastore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The YouTube Music sign-in kept on this phone. The cookie is the credential; the rest is for display. */
@Serializable
data class StoredAccount(
    val cookie: String,
    val name: String? = null,
    val handle: String? = null,
    val photoUrl: String? = null,
    /** When the library last synced with YouTube Music; null until the first sync. */
    val lastSyncAt: Long? = null,
)

/**
 * Keeps the YouTube Music sign-in encrypted with an Android Keystore key that never leaves the
 * phone. The file sits in no-backup storage, so neither Android's cloud backup nor Frequency's
 * backup file ever contains it.
 */
class AccountStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "youtube-account.bin")
    private val json = Json { ignoreUnknownKeys = true }
    private val _account = MutableStateFlow(read())

    val account: StateFlow<StoredAccount?> = _account.asStateFlow()

    suspend fun save(account: StoredAccount) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.doFinal(json.encodeToString(StoredAccount.serializer(), account).toByteArray())
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + sealed)
        tmp.renameTo(file)
        _account.value = account
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
        _account.value = null
    }

    private fun read(): StoredAccount? = runCatching {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val ivSize = bytes[0].toInt()
        val iv = bytes.copyOfRange(1, 1 + ivSize)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        json.decodeFromString(StoredAccount.serializer(), String(cipher.doFinal(bytes.copyOfRange(1 + ivSize, bytes.size))))
    }.getOrNull()

    private fun keyStore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "frequency-youtube-account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

package com.shiftandchangemedia.filemi.data.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.model.VaultItem
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-256-GCM Encrypted File Vault.
 * Encrypts private files using a key stored in AndroidKeyStore and protects vault access via
 * BiometricPrompt + fallback SHA-256 salted PIN.
 */
class VaultManager(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val vaultDir: File
        get() = File(context.filesDir, "filemi_vault").apply { mkdirs() }

    private val indexFile: File
        get() = File(vaultDir, "vault_index.json")

    fun isPinConfigured(): Boolean = prefs.vaultPinHash.isNotBlank()

    fun setPin(pin: String) {
        require(pin.length >= 4) { "PIN must be at least 4 digits" }
        prefs.vaultPinHash = hashPin(pin)
    }

    fun verifyPin(pin: String): Boolean {
        val stored = prefs.vaultPinHash
        if (stored.isBlank()) return true
        return stored == hashPin(pin)
    }

    suspend fun listItems(): List<VaultItem> = withContext(Dispatchers.IO) {
        loadIndex().filter { File(vaultDir, it.encryptedFileName).exists() }
            .sortedByDescending { it.lockedAtMs }
    }

    suspend fun lockFile(sourcePath: String, removeOriginal: Boolean = true): Result<VaultItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(sourcePath)
                require(src.exists() && src.isFile) { "Only files can be encrypted into the Vault" }

                val id = UUID.randomUUID().toString()
                val encFileName = "$id.fvault"
                val dest = File(vaultDir, encFileName)

                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
                val iv = cipher.iv

                FileInputStream(src).use { fis ->
                    CipherOutputStream(FileOutputStream(dest), cipher).use { cos ->
                        fis.copyTo(cos, bufferSize = 64 * 1024)
                    }
                }

                val item = VaultItem(
                    id = id,
                    originalName = src.name,
                    originalPath = src.absolutePath,
                    encryptedFileName = encFileName,
                    mimeType = Formatters.guessMimeType(src.name),
                    originalSizeBytes = src.length(),
                    lockedAtMs = System.currentTimeMillis(),
                    ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
                )
                saveIndex(loadIndex() + item)
                if (removeOriginal) {
                    src.delete()
                }
                item
            }
        }

    suspend fun unlockFile(item: VaultItem, restoreToOriginal: Boolean = true): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encFile = File(vaultDir, item.encryptedFileName)
                require(encFile.exists()) { "Encrypted vault file missing" }

                val target = if (restoreToOriginal) {
                    val orig = File(item.originalPath)
                    orig.parentFile?.mkdirs()
                    if (!orig.exists()) orig else File(orig.parentFile, "unlocked_${item.originalName}")
                } else {
                    val tempDir = File(context.cacheDir, "vault_preview").apply { mkdirs() }
                    File(tempDir, item.originalName)
                }

                val iv = Base64.decode(item.ivBase64, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))

                CipherInputStream(FileInputStream(encFile), cipher).use { cis ->
                    FileOutputStream(target).use { fos ->
                        cis.copyTo(fos, bufferSize = 64 * 1024)
                    }
                }

                if (restoreToOriginal) {
                    encFile.delete()
                    saveIndex(loadIndex().filterNot { it.id == item.id })
                }
                target
            }
        }

    suspend fun deleteVaultItem(item: VaultItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(vaultDir, item.encryptedFileName).delete()
            saveIndex(loadIndex().filterNot { it.id == item.id })
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun hashPin(pin: String): String {
        val salted = "filemi_vault_salt_v1:$pin"
        val digest = MessageDigest.getInstance("SHA-256").digest(salted.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun loadIndex(): List<VaultItem> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                VaultItem(
                    id = o.getString("id"),
                    originalName = o.getString("originalName"),
                    originalPath = o.getString("originalPath"),
                    encryptedFileName = o.getString("encryptedFileName"),
                    mimeType = o.optString("mimeType", "application/octet-stream"),
                    originalSizeBytes = o.getLong("originalSizeBytes"),
                    lockedAtMs = o.getLong("lockedAtMs"),
                    ivBase64 = o.getString("ivBase64")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveIndex(items: List<VaultItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("originalName", item.originalName)
                put("originalPath", item.originalPath)
                put("encryptedFileName", item.encryptedFileName)
                put("mimeType", item.mimeType)
                put("originalSizeBytes", item.originalSizeBytes)
                put("lockedAtMs", item.lockedAtMs)
                put("ivBase64", item.ivBase64)
            })
        }
        indexFile.writeText(arr.toString())
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "filemi_aes256_vault_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

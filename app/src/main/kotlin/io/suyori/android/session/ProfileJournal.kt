package io.suyori.android.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Contains pending mutations only. Session tokens and playback URLs remain in memory. */
@Serializable
internal data class JournalState(
    val playback: String? = null,
    val library: String? = null,
    val stops: Set<String> = emptySet(),
    val leaves: Set<String> = emptySet(),
)

/** File name and authenticated context include the origin, account and profile. Backups are disabled. */
internal class ProfileJournal(context: Context, endpoint: String, userId: String, profileId: String) {
    private val scope = MessageDigest.getInstance("SHA-256")
        .digest("$endpoint\u0000$userId\u0000$profileId".toByteArray())
    private val name = "queue-" + scope.joinToString("") { "%02x".format(it) }
    private val file = AtomicFile(File(context.noBackupFilesDir, name))

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(name, null)
        if (existing is SecretKey) return existing
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(spec)
        }.generateKey()
    }

    fun read(): JournalState {
        val bytes = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return JournalState()
        }
        require(bytes.size >= IV_SIZE + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOf(IV_SIZE)))
        cipher.updateAAD(scope)
        val plaintext = cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
        return Json.decodeFromString<JournalState>(plaintext.decodeToString())
    }

    fun write(state: JournalState) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(scope)
        check(cipher.iv.size == IV_SIZE)
        val encrypted = cipher.doFinal(Json.encodeToString(state).toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private companion object {
        const val IV_SIZE = 12
    }
}

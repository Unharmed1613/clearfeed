package eu.clearfeed.app.backup.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** [label] is a name and the same in every language. */
enum class CloudService(val label: String) { KOOFR("Koofr"), GOOGLE_DRIVE("Google Drive"), DROPBOX("Dropbox") }

/** Small secrets that stay on this phone. */
interface Vault {
    operator fun get(key: String): String?
    /** Null removes. */
    fun put(vararg values: Pair<String, String?>)
}

/** What is in [secrets] is encrypted with a key that never leaves the phone. Nothing here is part of any backup. */
class PhoneVault(context: Context, private val secrets: Set<String> = setOf(CloudBackup.SECRET, BrowserSignIn.PENDING)) : Vault {
    private val stored = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    /** What cannot be decrypted counts as missing; then the user connects again. */
    override fun get(key: String): String? = stored.getString(key, null)?.let { text ->
        if (key in secrets) decrypt(key, text) else text
    }

    private fun decrypt(name: String, text: String): String? =
        try {
            val bytes = Base64.decode(text, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV))
            cipher.updateAAD(name.toByteArray())
            String(cipher.doFinal(bytes, IV, bytes.size - IV))
        } catch (_: GeneralSecurityException) { null } catch (_: IllegalArgumentException) { null } catch (_: ProviderException) { null }

    override fun put(vararg values: Pair<String, String?>) = stored.edit(commit = true) {
        for ((name, value) in values) if (value == null) remove(name) else putString(name, if (name in secrets) encrypt(name, value) else value)
    }

    private fun encrypt(name: String, value: String): String {
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance(STORE).apply { load(null) }
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val spec = KeyGenParameterSpec.Builder(ALIAS, purposes).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "cloud"
        const val AES = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

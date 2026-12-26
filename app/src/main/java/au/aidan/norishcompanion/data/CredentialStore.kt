package au.aidan.norishcompanion.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.first

private val Context.credentials by preferencesDataStore("connection")

class CredentialStore(context: Context) {
    private val store = context.applicationContext.credentials
    private val url = stringPreferencesKey("server")
    private val identity = stringPreferencesKey("connection-id")
    private val http = booleanPreferencesKey("http")
    private val ciphertext = byteArrayPreferencesKey("key")
    private val iv = byteArrayPreferencesKey("iv")
    private val alias = "norish-credentials"

    private fun secret(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    suspend fun read(): Connection? {
        val data = store.data.first()
        val address = data[url] ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, requireNotNull(data[iv])))
        cipher.updateAAD(address.toByteArray())
        val key = cipher.doFinal(requireNotNull(data[ciphertext])).decodeToString()
        return Connection(
            requireNotNull(serverUrl(address)),
            key,
            data[http] == true,
            data[identity] ?: "initial"
        )
    }

    suspend fun save(connection: Connection?) {
        store.edit { data ->
            data.clear()
            if (connection != null) {
                val address = connection.server.toString()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secret())
                cipher.updateAAD(address.toByteArray())
                data[url] = address
                data[identity] = connection.id
                data[http] = connection.allowHttp
                data[iv] = cipher.iv
                data[ciphertext] = cipher.doFinal(connection.key.toByteArray())
            }
        }
    }
}

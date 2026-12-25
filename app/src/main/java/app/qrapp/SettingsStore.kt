package app.qrapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Called on an IO dispatcher. Seal the complete profile to bind the key to its intended endpoint. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("vision", Context.MODE_PRIVATE)
    private val alias = "qrapp.vision.profile"
    private val androidStore = "AndroidKeyStore"

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance(androidStore).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, androidStore)
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return generator.generateKey()
    }

    fun load(): VisionSettings {
        val record = prefs.getString("record", null) ?: return VisionSettings()
        val iv = Base64.getDecoder().decode(prefs.getString("iv", "")!!)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv))
        val data = JSONObject(String(cipher.doFinal(Base64.getDecoder().decode(record)), Charsets.UTF_8))
        return VisionSettings(data.getString("url"), data.getString("model"), data.getString("key"))
    }

    fun save(settings: VisionSettings) {
        require(settings.valid())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val payload = JSONObject().put("url", settings.endpoint).put("model", settings.model)
            .put("key", settings.key).toString().toByteArray()
        val sealed = cipher.doFinal(payload)
        val encoder = Base64.getEncoder()
        check(prefs.edit().putString("iv", encoder.encodeToString(cipher.iv))
            .putString("record", encoder.encodeToString(sealed)).commit())
    }

    fun clear() {
        check(prefs.edit().clear().commit())
        KeyStore.getInstance(androidStore).apply { load(null); deleteEntry(alias) }
    }
}

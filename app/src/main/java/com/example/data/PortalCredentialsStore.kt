package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.UserRole
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.NoSuchProviderException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

data class SavedPortalCredentials(
    val role: UserRole,
    val email: String = "",
    val password: String = "",
    val uid: String = "",
) {
    val hasCredentials: Boolean
        get() = email.isNotBlank() && password.isNotBlank()
}

interface PortalCredentialsStore {
    fun getPortalCredentials(role: UserRole): SavedPortalCredentials
    fun getAllPortalCredentials(): Map<UserRole, SavedPortalCredentials>
    fun savePortalCredentials(role: UserRole, email: String, password: String, uid: String)
    fun clearPortalCredentials(role: UserRole)
    fun clearForAccount(uid: String?, activeRole: UserRole?)
    fun clearAll()
}

class InMemoryPortalCredentialsStore : PortalCredentialsStore {
    private val portalCredentials = mutableMapOf<UserRole, SavedPortalCredentials>()

    override fun getPortalCredentials(role: UserRole): SavedPortalCredentials =
        portalCredentials[role] ?: SavedPortalCredentials(role = role)

    override fun getAllPortalCredentials(): Map<UserRole, SavedPortalCredentials> =
        UserRole.entries.associateWith { getPortalCredentials(it) }

    override fun savePortalCredentials(role: UserRole, email: String, password: String, uid: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isEmpty()) {
            clearPortalCredentials(role)
            return
        }
        portalCredentials[role] = SavedPortalCredentials(
            role = role,
            email = cleanEmail,
            password = password,
            uid = uid.trim(),
        )
    }

    override fun clearPortalCredentials(role: UserRole) {
        portalCredentials.remove(role)
    }

    override fun clearForAccount(uid: String?, activeRole: UserRole?) {
        if (activeRole != null) {
            portalCredentials.remove(activeRole)
        }
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isNotEmpty()) {
            UserRole.entries.forEach { role ->
                if (portalCredentials[role]?.uid == cleanUid) {
                    portalCredentials.remove(role)
                }
            }
        }
    }

    override fun clearAll() {
        portalCredentials.clear()
    }
}

/**
 * Persists saved login credentials (email, password, uid) per portal role
 * encrypted with AES-256-GCM backed by AndroidKeyStore inside private SharedPreferences.
 * Never stores plaintext credentials on disk.
 */
class EncryptedPortalCredentialsStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME,
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : PortalCredentialsStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()
    private val lock = Any()

    override fun getPortalCredentials(role: UserRole): SavedPortalCredentials = synchronized(lock) {
        val rawEncrypted = prefs.getString(portalKey(role), null)
            ?: return@synchronized SavedPortalCredentials(role = role)
        val decryptedJson = decrypt(rawEncrypted) ?: run {
            clearPortalCredentials(role)
            return@synchronized SavedPortalCredentials(role = role)
        }
        return@synchronized runCatching {
            val obj = JSONObject(decryptedJson)
            val storedRole = obj.optString(KEY_ROLE, role.name).trim()
            val email = obj.optString(KEY_EMAIL, "").trim()
            val password = obj.optString(KEY_PASSWORD, "")
            val uid = obj.optString(KEY_UID, "").trim()
            if (storedRole != role.name || email.isBlank() || password.isEmpty()) {
                SavedPortalCredentials(role = role)
            } else {
                SavedPortalCredentials(
                    role = role,
                    email = email,
                    password = password,
                    uid = uid,
                )
            }
        }.getOrElse {
            clearPortalCredentials(role)
            SavedPortalCredentials(role = role)
        }
    }

    override fun getAllPortalCredentials(): Map<UserRole, SavedPortalCredentials> = synchronized(lock) {
        UserRole.entries.associateWith { getPortalCredentials(it) }
    }

    override fun savePortalCredentials(role: UserRole, email: String, password: String, uid: String) = synchronized(lock) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isEmpty()) {
            clearPortalCredentials(role)
            return@synchronized
        }
        val payload = JSONObject().apply {
            put(KEY_ROLE, role.name)
            put(KEY_EMAIL, cleanEmail)
            put(KEY_PASSWORD, password)
            put(KEY_UID, uid.trim())
        }.toString()
        val encrypted = encryptWithRecovery(payload) ?: return@synchronized
        prefs.edit().putString(portalKey(role), encrypted).apply()
    }

    override fun clearPortalCredentials(role: UserRole) = synchronized(lock) {
        prefs.edit().remove(portalKey(role)).apply()
    }

    override fun clearForAccount(uid: String?, activeRole: UserRole?) = synchronized(lock) {
        val editor = prefs.edit()
        if (activeRole != null) {
            editor.remove(portalKey(activeRole))
        }
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isNotEmpty()) {
            UserRole.entries.forEach { role ->
                val stored = getPortalCredentials(role)
                if (stored.uid == cleanUid) {
                    editor.remove(portalKey(role))
                }
            }
        }
        editor.apply()
    }

    override fun clearAll() = synchronized(lock) {
        prefs.edit().clear().apply()
    }

    private fun encryptWithRecovery(plaintext: String): String? {
        return encrypt(plaintext, forceRecreateKey = false)
            ?: encrypt(plaintext, forceRecreateKey = true)
    }

    private fun encrypt(plaintext: String, forceRecreateKey: Boolean): String? = runCatching {
        val (secretKey, usesAndroidKeyStore) = getOrCreateSecretKey(forceRecreate = forceRecreateKey)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        if (usesAndroidKeyStore) {
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        } else {
            val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        }
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        PAYLOAD_VERSION_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(encodedPayload: String): String? {
        if (!encodedPayload.startsWith(PAYLOAD_VERSION_PREFIX)) return null
        return runCatching {
            val raw = Base64.decode(
                encodedPayload.removePrefix(PAYLOAD_VERSION_PREFIX),
                Base64.NO_WRAP,
            )
            if (raw.size <= GCM_IV_LENGTH_BYTES) return null
            val iv = raw.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val ciphertext = raw.copyOfRange(GCM_IV_LENGTH_BYTES, raw.size)
            val (secretKey, _) = getOrCreateSecretKey(forceRecreate = false)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateSecretKey(forceRecreate: Boolean): Pair<SecretKey, Boolean> {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            if (forceRecreate && keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
            val existing = if (!forceRecreate) {
                runCatching { keyStore.getKey(keyAlias, null) as? SecretKey }.getOrNull()
            } else {
                null
            }
            if (existing != null) {
                existing to true
            } else {
                val generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE_PROVIDER,
                )
                val spec = KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                generator.init(spec)
                generator.generateKey() to true
            }
        } catch (_: KeyStoreException) {
            getOrCreateJvmTestFallbackKey() to false
        } catch (_: NoSuchProviderException) {
            getOrCreateJvmTestFallbackKey() to false
        }
    }

    private fun getOrCreateJvmTestFallbackKey(): SecretKey {
        synchronized(jvmFallbackKeys) {
            return jvmFallbackKeys.getOrPut(keyAlias) {
                val keyGen = KeyGenerator.getInstance("AES")
                keyGen.init(256, secureRandom)
                SecretKeySpec(keyGen.generateKey().encoded, "AES")
            }
        }
    }

    private fun portalKey(role: UserRole): String = "enc_portal_${role.name}"

    companion object {
        const val DEFAULT_PREFS_NAME = "arun_bazaar_portal_credentials_secure_prefs"
        private const val DEFAULT_KEY_ALIAS = "arun_bazaar_portal_credentials_aes_key"
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val PAYLOAD_VERSION_PREFIX = "v1:"
        private const val KEY_ROLE = "role"
        private const val KEY_EMAIL = "email"
        private const val KEY_PASSWORD = "password"
        private const val KEY_UID = "uid"

        private val jvmFallbackKeys = mutableMapOf<String, SecretKey>()
    }
}

package app.anygoal.data

import app.anygoal.model.*
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Vault file format (versioned):
 *  - standard:  {"format":"anygoal-vault","schemaVersion":1,"encrypted":false,"data":{...}}
 *  - encrypted: {"format":"anygoal-vault","schemaVersion":1,"encrypted":true,"kdf":"PBKDF2WithHmacSHA256",
 *                "iterations":...,"salt":b64,"iv":b64,"ciphertext":b64}   (AES-256-GCM, authenticated)
 */
object VaultCodec {
    const val DEFAULT_ITERATIONS = 210_000
    private const val AAD = "anygoal-vault-v1"
    private const val KDF = "PBKDF2WithHmacSHA256"

    val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val rng = SecureRandom()

    class VaultException(message: String) : Exception(message)

    @Serializable
    data class Envelope(
        val format: String = VAULT_FORMAT,
        val schemaVersion: Int = SCHEMA_VERSION,
        val encrypted: Boolean = false,
        val exportedAt: Long = 0,
        val data: Vault? = null,
        val kdf: String? = null,
        val iterations: Int? = null,
        val salt: String? = null,
        val iv: String? = null,
        val ciphertext: String? = null,
    )

    class VaultKey internal constructor(val salt: ByteArray, val iterations: Int, internal val key: SecretKeySpec)

    private fun randomBytes(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
    private fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String?): ByteArray = try {
        Base64.getDecoder().decode(s ?: throw VaultException("The vault file is damaged."))
    } catch (e: IllegalArgumentException) {
        throw VaultException("The vault file is damaged.")
    }

    fun deriveKey(pass: CharArray, salt: ByteArray = randomBytes(16), iterations: Int = DEFAULT_ITERATIONS): VaultKey {
        val spec = PBEKeySpec(pass, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
            return VaultKey(salt, iterations, SecretKeySpec(raw, "AES"))
        } finally {
            spec.clearPassword()
        }
    }

    fun encodeStandard(v: Vault, now: Long = System.currentTimeMillis()): String =
        json.encodeToString(Envelope.serializer(), Envelope(encrypted = false, exportedAt = now, data = v))

    fun encodeEncrypted(v: Vault, key: VaultKey, now: Long = System.currentTimeMillis()): String {
        val plain = json.encodeToString(Vault.serializer(), v).toByteArray(Charsets.UTF_8)
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key.key, GCMParameterSpec(128, iv))
        cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(plain)
        return json.encodeToString(
            Envelope.serializer(),
            Envelope(
                encrypted = true, exportedAt = now, kdf = KDF, iterations = key.iterations,
                salt = b64(key.salt), iv = b64(iv), ciphertext = b64(ct),
            ),
        )
    }

    fun parse(text: String): Envelope {
        val env = try {
            json.decodeFromString(Envelope.serializer(), text)
        } catch (e: SerializationException) {
            throw VaultException("This file is not a valid Any Goal vault.")
        } catch (e: IllegalArgumentException) {
            throw VaultException("This file is not a valid Any Goal vault.")
        }
        if (env.format != VAULT_FORMAT) throw VaultException("This file is not a valid Any Goal vault.")
        if (env.schemaVersion > SCHEMA_VERSION) {
            throw VaultException("This file was made by a newer version of Any Goal. Please update the app.")
        }
        return env
    }

    fun isEncrypted(text: String): Boolean = parse(text).encrypted

    fun migrate(v: Vault): Vault {
        if (v.meta.schemaVersion > SCHEMA_VERSION) {
            throw VaultException("This file was made by a newer version of Any Goal. Please update the app.")
        }
        // Future versions: add `if (cur.meta.schemaVersion < 2) cur = ...` steps here.
        return v.copy(meta = v.meta.copy(schemaVersion = SCHEMA_VERSION))
    }

    fun decode(text: String, pass: CharArray?): Vault {
        val env = parse(text)
        if (!env.encrypted) return migrate(env.data ?: throw VaultException("The vault file contains no data."))
        if (pass == null) throw VaultException("A passphrase is required.")
        return decodeEncrypted(text, pass).first
    }

    fun decodeEncrypted(text: String, pass: CharArray): Pair<Vault, VaultKey> {
        val env = parse(text)
        if (!env.encrypted) throw VaultException("This vault is not encrypted.")
        val iter = env.iterations ?: throw VaultException("The vault file is damaged.")
        if (iter < 1_000 || iter > 2_000_000) throw VaultException("The vault file is damaged.")
        val key = deriveKey(pass, unb64(env.salt), iter)
        return decrypt(env, key) to key
    }

    fun decryptWithKey(text: String, key: VaultKey): Vault = decrypt(parse(text), key)

    private fun decrypt(env: Envelope, key: VaultKey): Vault {
        val iv = unb64(env.iv)
        val ct = unb64(env.ciphertext)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key.key, GCMParameterSpec(128, iv))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            cipher.doFinal(ct)
        } catch (e: GeneralSecurityException) {
            throw VaultException("Wrong passphrase, or the file was changed or damaged.")
        }
        val vault = try {
            json.decodeFromString(Vault.serializer(), plain.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            throw VaultException("The vault file is damaged.")
        } catch (e: IllegalArgumentException) {
            throw VaultException("The vault file is damaged.")
        }
        return migrate(vault)
    }
}

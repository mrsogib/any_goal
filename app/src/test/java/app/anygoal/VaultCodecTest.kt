package app.anygoal

import app.anygoal.data.VaultCodec
import app.anygoal.model.*
import org.junit.Assert.*
import org.junit.Test

class VaultCodecTest {
    private val fast = 1_000 // low iteration count only to keep tests quick

    private fun sample(): Vault {
        val v = fullVault()
        return v.copy(goals = v.goals.map { it.copy(title = "Learn 微積分 & \"limits\"") })
    }

    @Test fun standard_roundTrip() {
        val v = sample()
        val text = VaultCodec.encodeStandard(v, 1L)
        assertFalse(VaultCodec.isEncrypted(text))
        assertEquals(v, VaultCodec.decode(text, null))
        assertTrue(text.contains("\"schemaVersion\""))
    }

    @Test fun unknownKeys_areIgnored() {
        val text = VaultCodec.encodeStandard(sample(), 1L).replaceFirst("\"format\"", "\"futureField\": 1, \"format\"")
        assertNotNull(VaultCodec.decode(text, null))
    }

    @Test fun newerSchema_isRejectedSafely() {
        val text = VaultCodec.encodeStandard(sample(), 1L).replaceFirst("\"schemaVersion\": 2", "\"schemaVersion\": 99")
        val e = assertThrowsVault { VaultCodec.decode(text, null) }
        assertTrue(e.message!!.contains("newer version"))
    }

    @Test fun garbage_isRejectedSafely() {
        assertThrowsVault { VaultCodec.decode("not json at all", null) }
        assertThrowsVault { VaultCodec.decode("{\"format\":\"something-else\"}", null) }
    }

    @Test fun oldVersionOneFile_isConvertedToAGoalAndTask() {
        val legacy = """{"format":"anygoal-vault","schemaVersion":1,"encrypted":false,"exportedAt":1,"data":{
            "meta":{"schemaVersion":1,"createdAt":1,"updatedAt":1},
            "objective":{"id":"x","title":"Old goal","why":"because","createdAt":1,"updatedAt":1},
            "actions":[
              {"id":"a","outcomeId":"o","title":"Old open action","status":"ACTIVE","createdAt":1,"updatedAt":1},
              {"id":"b","outcomeId":"o","title":"Dropped one","status":"DROPPED","createdAt":1,"updatedAt":1}]}}"""
        val v = VaultCodec.decode(legacy, null)
        assertEquals(SCHEMA_VERSION, v.meta.schemaVersion)
        assertEquals("Old goal", v.goals.single().title)
        assertEquals(listOf("Old open action"), v.tasks.map { it.title })
    }

    @Test fun encrypted_roundTrip() {
        val v = sample()
        val key = VaultCodec.deriveKey("correct horse battery".toCharArray(), iterations = fast)
        val text = VaultCodec.encodeEncrypted(v, key, 1L)
        assertTrue(VaultCodec.isEncrypted(text))
        assertFalse("plaintext must not appear", text.contains("calculus") || text.contains("limits"))
        assertEquals(v, VaultCodec.decode(text, "correct horse battery".toCharArray()))
        assertEquals(v, VaultCodec.decryptWithKey(text, key))
    }

    @Test fun encrypted_wrongPassphrase_fails() {
        val key = VaultCodec.deriveKey("right-pass-1".toCharArray(), iterations = fast)
        val text = VaultCodec.encodeEncrypted(sample(), key, 1L)
        val e = assertThrowsVault { VaultCodec.decode(text, "wrong-pass-1".toCharArray()) }
        assertTrue(e.message!!.contains("Wrong passphrase"))
    }

    @Test fun encrypted_tampering_isDetected() {
        val key = VaultCodec.deriveKey("right-pass-1".toCharArray(), iterations = fast)
        val text = VaultCodec.encodeEncrypted(sample(), key, 1L)
        val env = VaultCodec.parse(text)
        val bytes = java.util.Base64.getDecoder().decode(env.ciphertext)
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        val tampered = text.replace(env.ciphertext!!, java.util.Base64.getEncoder().encodeToString(bytes))
        assertThrowsVault { VaultCodec.decode(tampered, "right-pass-1".toCharArray()) }
    }

    @Test fun encrypted_needsPassphrase() {
        val key = VaultCodec.deriveKey("right-pass-1".toCharArray(), iterations = fast)
        val text = VaultCodec.encodeEncrypted(sample(), key, 1L)
        assertThrowsVault { VaultCodec.decode(text, null) }
    }

    @Test fun encrypted_freshIvEachTime() {
        val key = VaultCodec.deriveKey("right-pass-1".toCharArray(), iterations = fast)
        val a = VaultCodec.parse(VaultCodec.encodeEncrypted(sample(), key, 1L)).iv
        val b = VaultCodec.parse(VaultCodec.encodeEncrypted(sample(), key, 1L)).iv
        assertNotEquals(a, b)
    }

    private fun assertThrowsVault(block: () -> Unit): VaultCodec.VaultException {
        try {
            block()
        } catch (e: VaultCodec.VaultException) {
            return e
        }
        fail("Expected VaultException")
        throw IllegalStateException()
    }
}

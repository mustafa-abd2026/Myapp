package com.example

import com.example.data.cloud.MessagingRepository
import com.example.security.ArabicTextNormalizer
import com.example.security.E2eeManager
import com.example.security.PasscodeManager
import com.example.security.SecretGateway
import com.example.util.ExportUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import javax.crypto.AEADBadTagException

class AlMufakiraUnitTest {

    @Test
    fun arabicNormalizer_matchesVariantsAndDiacritics() {
        assertTrue(ArabicTextNormalizer.matches("احمد", "أحمد يكتب مُلاحَظَة"))
        assertTrue(ArabicTextNormalizer.matches("مكتبه", "زيارة المكتبة اليوم"))
        assertTrue(ArabicTextNormalizer.matches("على", "سلام على الجميع"))
        assertFalse(ArabicTextNormalizer.matches("البرمجة", "قائمة المشتريات"))
    }

    @Test
    fun secretGateway_stripsOnlyPasscodeAndPreservesSurroundingText() {
        val code = "s3cr3t99"
        val text = "ملاحظة قبل $code وبعدها"
        val cursorAfterCode = text.indexOf(code) + code.length
        val res = SecretGateway.scanAtCursor(text, cursorAfterCode) { it == code }
        assertTrue(res.matched)
        assertEquals("ملاحظة قبل  وبعدها", res.cleanedText)
        assertEquals(code, res.matchedCode)
    }

    @Test
    fun secretGateway_validatesPasscodeRules() {
        assertNotNull(SecretGateway.validateNewPasscode("123", "123"))
        assertNotNull(SecretGateway.validateNewPasscode(" 1234", " 1234"))
        assertNotNull(SecretGateway.validateNewPasscode("1234", "1235"))
        assertNull(SecretGateway.validateNewPasscode("mySecret123", "mySecret123"))
    }

    @Test
    fun pbkdf2_producesDeterministicSaltedHashAndRecoveryCode() {
        val salt = ByteArray(16) { it.toByte() }
        val h1 = PasscodeManager.pbkdf2("test-pass", salt, 10_000)
        val h2 = PasscodeManager.pbkdf2("test-pass", salt, 10_000)
        val hWrong = PasscodeManager.pbkdf2("wrong-pass", salt, 10_000)
        assertTrue(MessageDigest.isEqual(h1, h2))
        assertFalse(MessageDigest.isEqual(h1, hWrong))

        val recovery = PasscodeManager.generateRecoveryCode()
        assertEquals(19, recovery.length) // XXXX-XXXX-XXXX-XXXX
        assertEquals(16, PasscodeManager.normalizeRecoveryCode(recovery).length)
    }

    @Test
    fun e2ee_roundtripEncryptDecryptAndSafetyNumberSymmetry() {
        val alice = E2eeManager.generateIdentityKeyPair()
        val bob = E2eeManager.generateIdentityKeyPair()
        val eve = E2eeManager.generateIdentityKeyPair()

        val aliceShared = E2eeManager.deriveSharedAesKey(alice.private, bob.public)
        val bobShared = E2eeManager.deriveSharedAesKey(bob.private, alice.public)
        val eveShared = E2eeManager.deriveSharedAesKey(eve.private, alice.public)

        val message = "مرحباً! هذه رسالة مشفرة بالكامل 🔐"
        val enc = E2eeManager.encryptText(message, aliceShared)
        assertEquals(message, E2eeManager.decryptText(enc, bobShared))

        // Attachment bytes roundtrip
        val rawBytes = byteArrayOf(1, 2, 3, 4, 5, 99, -12, 42)
        val encBytes = E2eeManager.encryptBytes(rawBytes, bobShared)
        assertArrayEquals(rawBytes, E2eeManager.decryptBytes(encBytes, aliceShared))

        // Third party CANNOT decrypt
        var failed = false
        try {
            E2eeManager.decryptText(enc, eveShared)
        } catch (_: AEADBadTagException) {
            failed = true
        }
        assertTrue("Eve must fail AES-GCM authentication tag verification", failed)

        // Symmetric Safety Number
        val alicePubB64 = java.util.Base64.getEncoder().encodeToString(alice.public.encoded)
        val bobPubB64 = java.util.Base64.getEncoder().encodeToString(bob.public.encoded)
        assertEquals(
            E2eeManager.computeSafetyNumber(alicePubB64, bobPubB64),
            E2eeManager.computeSafetyNumber(bobPubB64, alicePubB64),
        )
    }

    @Test
    fun attachmentValidation_blocksUnsafeExtensionsAndOversizedFiles() {
        assertNotNull(ExportUtils.validateSafeAttachment("malware.apk", 1024, 3_500_000))
        assertNotNull(ExportUtils.validateSafeAttachment("script.sh", 120, 3_500_000))
        assertNotNull(ExportUtils.validateSafeAttachment("photo.jpg", 4_000_000, 3_500_000))
        assertNull(ExportUtils.validateSafeAttachment("document.pdf", 250_000, 3_500_000))
    }

    @Test
    fun inviteAndUsernameHelpers_enforceSecurityFormat() {
        val code = MessagingRepository.generateInviteCode()
        assertTrue(MessagingRepository.INVITE_REGEX.matches(code))
        assertEquals("ahmed_01", MessagingRepository.sanitizeUsername("  Ahmed_01!  "))
        assertTrue(MessagingRepository.USERNAME_REGEX.matches("ahmed_01"))
    }
}

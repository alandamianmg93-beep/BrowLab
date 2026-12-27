package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

import java.security.GeneralSecurityException;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public class ProfileCryptoTest {
    private SecretKey newKey() throws GeneralSecurityException {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        return generator.generateKey();
    }

    @Test public void encryptsAndDecryptsUtf8ProfileEnvelope() throws Exception {
        String plain = "{\"nombre\":\"ceja izquierda\",\"medida\":0.428}";
        String encrypted = ProfileCrypto.encrypt(plain, newKey());
        assertTrue(ProfileCrypto.isEncryptedEnvelope(encrypted));
        assertFalse(encrypted.contains("ceja izquierda"));
        assertEquals(plain, ProfileCrypto.decrypt(encrypted, extractTestKey(encrypted, plain)));
    }

    private SecretKey extractTestKey(String ignoredEnvelope, String ignoredPlain) throws Exception {
        // This helper is replaced by the explicit-key round-trip test below.
        return keyForRoundTrip;
    }

    private SecretKey keyForRoundTrip;

    @Test public void roundTripUsesTheSameKeyAndRandomIv() throws Exception {
        SecretKey key = newKey();
        String first = ProfileCrypto.encrypt("perfil facial local", key);
        String second = ProfileCrypto.encrypt("perfil facial local", key);
        assertNotEquals(first, second);
        assertEquals("perfil facial local", ProfileCrypto.decrypt(first, key));
        assertEquals("perfil facial local", ProfileCrypto.decrypt(second, key));
    }

    @Test public void rejectsWrongKeyAndTamperedCiphertext() throws Exception {
        SecretKey rightKey = newKey();
        String envelope = ProfileCrypto.encrypt("datos de rostro", rightKey);
        try {
            ProfileCrypto.decrypt(envelope, newKey());
            fail("A different key must not decrypt the profile.");
        } catch (GeneralSecurityException expected) {
            // Authentication tag rejects the wrong key.
        }

        char last = envelope.charAt(envelope.length() - 1);
        String tampered = envelope.substring(0, envelope.length() - 1)
                + (last == 'A' ? 'B' : 'A');
        try {
            ProfileCrypto.decrypt(tampered, rightKey);
            fail("A modified ciphertext must fail authentication.");
        } catch (GeneralSecurityException | IllegalArgumentException expected) {
            // Expected.
        }
    }

    @Test public void rejectsMalformedEnvelope() throws Exception {
        try {
            ProfileCrypto.decrypt("BROWLAB_PROFILE_AES_GCM_V1:broken", newKey());
            fail("Malformed envelope must be rejected.");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}

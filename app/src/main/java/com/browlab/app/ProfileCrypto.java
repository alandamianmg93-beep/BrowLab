package com.browlab.app;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** AES-GCM envelope codec used for derived facial data stored locally. */
public final class ProfileCrypto {
    private static final String PREFIX = "BROWLAB_PROFILE_AES_GCM_V1:";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private ProfileCrypto() { }

    public static boolean isEncryptedEnvelope(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static String encrypt(String plainText, SecretKey key) throws GeneralSecurityException {
        if (plainText == null || key == null) throw new IllegalArgumentException("plaintext/key");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        if (iv == null || iv.length != IV_LENGTH_BYTES) {
            throw new GeneralSecurityException("Android AES-GCM provider returned an invalid IV.");
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(iv)
                + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted);
    }

    public static String decrypt(String envelope, SecretKey key) throws GeneralSecurityException {
        if (!isEncryptedEnvelope(envelope) || key == null) {
            throw new IllegalArgumentException("Unsupported encrypted profile envelope.");
        }
        String[] fields = envelope.substring(PREFIX.length()).split(":", -1);
        if (fields.length != 2) throw new IllegalArgumentException("Malformed encrypted profile envelope.");
        byte[] iv;
        byte[] encrypted;
        try {
            iv = Base64.getUrlDecoder().decode(fields[0]);
            encrypted = Base64.getUrlDecoder().decode(fields[1]);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Invalid Base64 in encrypted profile envelope.", error);
        }
        if (iv.length != IV_LENGTH_BYTES || encrypted.length < 16) {
            throw new IllegalArgumentException("Invalid AES-GCM IV or authentication tag.");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }
}

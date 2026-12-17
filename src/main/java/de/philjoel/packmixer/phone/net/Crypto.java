package de.philjoel.packmixer.phone.net;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;

/**
 * End-to-end encryption for the phone, only with what the JDK has (no extra library).
 * <p>
 * Every player has an X25519 key pair. Two players derive the same secret from their own private key and the other's
 * public key; from it comes an AES-256-GCM key. Only the two of them can read what they send each other, even though
 * the messages travel over a public relay. Who wrote a message is proven by the same thing: only the holder of the
 * private key can produce a valid message for that pair.
 */
public final class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getEncoder();
    private static final Base64.Decoder B64D = Base64.getDecoder();

    private Crypto() {}

    public static KeyPair newKeyPair() {
        try {
            return KeyPairGenerator.getInstance("X25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String encodePublic(PublicKey k) { return B64.encodeToString(k.getEncoded()); }
    public static String encodePrivate(PrivateKey k) { return B64.encodeToString(k.getEncoded()); }

    public static PublicKey decodePublic(String b64) {
        try {
            return KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(B64D.decode(b64)));
        } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    public static PrivateKey decodePrivate(String b64) {
        try {
            return KeyFactory.getInstance("X25519").generatePrivate(new PKCS8EncodedKeySpec(B64D.decode(b64)));
        } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    /** The AES key two players share (the same on both sides). */
    public static byte[] sharedKey(PrivateKey mine, PublicKey theirs) {
        try {
            KeyAgreement ka = KeyAgreement.getInstance("X25519");
            ka.init(mine);
            ka.doPhase(theirs, true);
            return hkdf(ka.generateSecret(), "testo-phone-v1".getBytes(StandardCharsets.UTF_8), 32);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    /** HKDF-SHA256 (extract with an empty salt, then expand). */
    public static byte[] hkdf(byte[] ikm, byte[] info, int len) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
            byte[] prk = mac.doFinal(ikm);
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            byte[] out = new byte[len], t = new byte[0];
            int pos = 0;
            for (int i = 1; pos < len; i++) {
                mac.update(t);
                mac.update(info);
                mac.update((byte) i);
                t = mac.doFinal();
                int n = Math.min(t.length, len - pos);
                System.arraycopy(t, 0, out, pos, n);
                pos += n;
            }
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** AES-GCM: random 12 byte nonce + ciphertext (with tag). {@code aad} is bound to it (e.g. sender and receiver). */
    public static byte[] seal(byte[] key, byte[] plain, byte[] aad) {
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        byte[] c = gcm(Cipher.ENCRYPT_MODE, key, nonce, plain, aad);
        byte[] out = new byte[12 + c.length];
        System.arraycopy(nonce, 0, out, 0, 12);
        System.arraycopy(c, 0, out, 12, c.length);
        return out;
    }

    /** The plain text, or null if the message is broken, forged or not for us. */
    public static byte[] open(byte[] key, byte[] sealed, byte[] aad) {
        if (key == null || sealed == null || sealed.length < 12 + 16) return null;
        byte[] nonce = java.util.Arrays.copyOf(sealed, 12);
        byte[] c = java.util.Arrays.copyOfRange(sealed, 12, sealed.length);
        try {
            return gcm(Cipher.DECRYPT_MODE, key, nonce, c, aad);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** AES-GCM with a given nonce (for the call's audio packets, where the nonce is the packet number). */
    public static byte[] gcm(int mode, byte[] key, byte[] nonce, byte[] data, byte[] aad) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            if (aad != null) c.updateAAD(aad);
            return c.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] b) { return HexFormat.of().formatHex(b); }

    /** The phone number of a key: 9 digits, the same for everybody who sees the key. */
    public static String number(String publicKeyB64) {
        byte[] h = sha256("testo-phone-number:" + publicKeyB64);
        long v = 0;
        for (int i = 0; i < 8; i++) v = (v << 8) | (h[i] & 0xFF);
        return String.format("%09d", Math.floorMod(v, 1_000_000_000L));
    }

    public static String b64(byte[] b) { return B64.encodeToString(b); }

    public static byte[] unb64(String s) {
        try {
            return s == null ? null : B64D.decode(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

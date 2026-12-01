package io.taghaven.protect;

import java.security.MessageDigest;
import java.util.Arrays;

/** Compatibility pairing matches a public NFC-A identifier, not a secret. */
final class TagIdentifier {
    private TagIdentifier() {}
    static boolean eligible(byte[] id) {
        return id != null && (id.length == 7 || id.length == 10 ||
            (id.length == 4 && id[0] != 0x08)); // NFC-A random-ID marker
    }
    static boolean repeats(byte[] first, byte[] next) {
        return eligible(first) && eligible(next) && Arrays.equals(first, next);
    }
    static byte[] fingerprint(byte[] id) {
        if (!eligible(id)) throw new IllegalArgumentException("Unsupported NFC-A identifier");
        byte[] input = Arrays.copyOf(id, id.length+1);
        input[id.length] = (byte)0xa1;
        try { return MessageDigest.getInstance("SHA-256").digest(input); }
        catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static boolean matches(byte[] id, byte[] fingerprint) {
        return eligible(id) && fingerprint != null && MessageDigest.isEqual(fingerprint(id), fingerprint);
    }
}

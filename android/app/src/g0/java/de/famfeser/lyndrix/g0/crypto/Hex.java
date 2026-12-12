package de.famfeser.lyndrix.g0.crypto;

/** Hex and unpadded base64url, written out so the same code runs on the JVM and on Android API 23+. */
public final class Hex {

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final String B64URL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private Hex() {
    }

    public static String hex(byte[] data) {
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            out[2 * i] = HEX[(data[i] >> 4) & 0xf];
            out[2 * i + 1] = HEX[data[i] & 0xf];
        }
        return new String(out);
    }

    public static byte[] fromHex(String s) {
        if (s.length() % 2 != 0) {
            throw new IllegalArgumentException("odd hex length");
        }
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(s.charAt(2 * i), 16);
            int lo = Character.digit(s.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("bad hex digit");
            }
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    /** base64url without padding (RFC 4648 section 5), the encoding the design uses for nonces. */
    public static String base64Url(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 4 + 2) / 3);
        int i = 0;
        for (; i + 2 < data.length; i += 3) {
            int n = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8) | (data[i + 2] & 0xff);
            sb.append(B64URL.charAt(n >> 18)).append(B64URL.charAt((n >> 12) & 63))
                    .append(B64URL.charAt((n >> 6) & 63)).append(B64URL.charAt(n & 63));
        }
        int rest = data.length - i;
        if (rest == 1) {
            int n = (data[i] & 0xff) << 16;
            sb.append(B64URL.charAt(n >> 18)).append(B64URL.charAt((n >> 12) & 63));
        } else if (rest == 2) {
            int n = ((data[i] & 0xff) << 16) | ((data[i + 1] & 0xff) << 8);
            sb.append(B64URL.charAt(n >> 18)).append(B64URL.charAt((n >> 12) & 63))
                    .append(B64URL.charAt((n >> 6) & 63));
        }
        return sb.toString();
    }

    /** Standard base64 with padding, for DER blobs people paste into tools. */
    public static String base64(byte[] data) {
        String url = base64Url(data);
        StringBuilder sb = new StringBuilder(url.replace('-', '+').replace('_', '/'));
        while (sb.length() % 4 != 0) {
            sb.append('=');
        }
        return sb.toString();
    }

    /** Decodes base64url, with or without padding (RFC 4648 section 5); also accepts the standard alphabet. */
    public static byte[] fromBase64Url(String text) {
        String s = text.trim();
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '=') {
            end--;
        }
        int bits = 0;
        int acc = 0;
        byte[] out = new byte[end * 3 / 4];
        int n = 0;
        for (int i = 0; i < end; i++) {
            char c = s.charAt(i);
            int v = c == '+' ? 62 : c == '/' ? 63 : B64URL.indexOf(c);
            if (v < 0) {
                throw new IllegalArgumentException("bad base64 character at " + i);
            }
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[n++] = (byte) ((acc >> bits) & 0xff);
            }
        }
        if (end % 4 == 1) {
            throw new IllegalArgumentException("bad base64 length");
        }
        return java.util.Arrays.copyOf(out, n);
    }
}

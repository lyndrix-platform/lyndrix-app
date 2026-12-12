package de.famfeser.lyndrix.g0.crypto;

/**
 * Fixed test vectors produced by a reference implementation (Python with pycryptodome, the
 * dependency the core declares; the version is not recorded) and cross-checked with the Python "cryptography" package. All keys
 * here are throwaway values derived from a label; they protect nothing and are public on purpose.
 */
public final class KnownAnswers {

    private KnownAnswers() {
    }

    /** RFC 5869 appendix A.1 (basic case). */
    public static final String RFC5869_1_IKM = "0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b";
    public static final String RFC5869_1_SALT = "000102030405060708090a0b0c";
    public static final String RFC5869_1_INFO = "f0f1f2f3f4f5f6f7f8f9";
    public static final String RFC5869_1_OKM =
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865";

    /** RFC 5869 appendix A.3 (empty salt and info), the form the sealed box uses. */
    public static final String RFC5869_3_OKM =
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8";

    // --- Sealed box -----------------------------------------------------------------------------
    public static final String SEAL_RECIPIENT_D = "8336d454c5a78e6044184a45b81184485255a5be2dc3d22c95b6ce0dd30e8dae";
    public static final String SEAL_RECIPIENT_X = "02a9116f25f9c4be2cabb99046bfec706b3b7ef2fae65e553d99a44256f752d6";
    public static final String SEAL_RECIPIENT_Y = "3de558cc74edce1a9ff7e0b8887e6279895e6f86eb2c24174878e281f68f8c9c";
    public static final String SEAL_EPHEMERAL_D = "4b5d9727382630ec1602bcfa3cd179d0bb1de32b8962fceae1fe6a9709d7b1db";
    public static final String SEAL_NONCE = "0102030405060708090a0b0c";
    public static final String SEAL_CONTEXT = "sub-00000000-0000-4000-8000-000000000001";
    public static final String SEAL_PLAINTEXT = "{\"seq\":7,\"value\":\"test\"}";
    public static final String SEAL_ECDH_X_HEX = "1b76df985da05c2e28c0e1db4078c6cdd97d48fd32b4199ec7983a374ffb0d18";
    public static final String SEAL_AES_KEY = "6ce659b3ba776604bebc23ee959b6f0c2f4422e31fb3b4a03a50ab216cce19a2";
    public static final String SEAL_BLOB =
            "0490fb64ff858906eaf34d66488fdb7235f5fd7106e716d0f627216f454acd3ecd6284813031679953fbd9e0b48ce2"
                    + "62325579018dc2494876ed3d72e308a5d1ed0102030405060708090a0b0c0c425a7bc138a70b6c3db14325"
                    + "02dda4e0c8758f41d2422bc099c8ea78d14adbd2f034bd83dd2c9c";

    // --- ECDSA P-256 / SHA-256 signature ---------------------------------------------------------
    public static final String SIG_PUBLIC_X = "86314aa895dc935c18f551f57fa14d7bf8ea884b97f613f4e01681b0aad17e06";
    public static final String SIG_PUBLIC_Y = "d155186a898819aee6e7338796f449e09261b5c654e2c86f1ad65ecd677a997d";
    public static final String SIG_MESSAGE =
            "{\"challenge_id\":\"c1\",\"decision\":\"approve\",\"nonce\":\"n\",\"payload_hash\":\"h\","
                    + "\"purpose\":\"approval\"}";
    public static final String SIG_DER =
            "30440220074068874e2dabafbf0bb2f6b36581eeec7e8ef740dde7149b5a5eed1c669caf02200a445467eea178a04be07"
                    + "b23cd285b26bfc1284ef212c339820ca4b980cbb6f6";
}

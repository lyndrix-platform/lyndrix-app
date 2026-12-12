package de.famfeser.lyndrix.g0.crypto;

/**
 * Classifies what happened when a key that needs a per-use authentication was used without one. The
 * negative test of G0-13 may only count as "refused" for the one reason that proves the design: the
 * platform said the user is not authenticated. A missing key, an invalidated key or any other provider
 * failure refuses the operation too, but proves nothing, so it is "inconclusive".
 */
public final class UnauthenticatedUse {

    /** Result of one attempt to sign without authentication. */
    public enum Outcome {
        /** Refused because the user is not authenticated: the expected, meaningful refusal. */
        REFUSED_NOT_AUTHENTICATED("true"),
        /** The key signed without authentication: the design assumption is false. */
        SIGNED("false"),
        /** Refused or failed for another reason (no key, invalidated key, provider error): proves nothing. */
        INCONCLUSIVE("inconclusive");

        private final String value;

        Outcome(String value) {
            this.value = value;
        }

        /** Value written to the report: "true" (refused as required), "false" or "inconclusive". */
        public String value() {
            return value;
        }
    }

    private static final int MAX_CAUSES = 8;

    private UnauthenticatedUse() {
    }

    /** Classifies the exception the keystore threw. Matches by simple class name so tests need no Android classes. */
    public static Outcome classify(Throwable error) {
        if (error == null) {
            return Outcome.SIGNED;
        }
        boolean notAuthenticated = false;
        Throwable t = error;
        for (int i = 0; t != null && i < MAX_CAUSES; i++) {
            String name = t.getClass().getSimpleName();
            if (name.equals("KeyPermanentlyInvalidatedException")) {
                return Outcome.INCONCLUSIVE;
            }
            if (name.equals("UserNotAuthenticatedException")) {
                notAuthenticated = true;
            } else if (isKeystoreFailure(name) && mentionsNotAuthenticated(t.getMessage())) {
                // KeyMint error KEY_USER_NOT_AUTHENTICATED (-26) arrives as a plain keystore failure.
                notAuthenticated = true;
            }
            t = t.getCause() == t ? null : t.getCause();
        }
        return notAuthenticated ? Outcome.REFUSED_NOT_AUTHENTICATED : Outcome.INCONCLUSIVE;
    }

    private static boolean isKeystoreFailure(String simpleName) {
        return simpleName.equals("KeyStoreException")
                || simpleName.equals("SignatureException")
                || simpleName.equals("InvalidKeyException")
                || simpleName.equals("ProviderException");
    }

    static boolean mentionsNotAuthenticated(String message) {
        return message != null && message.toLowerCase(java.util.Locale.ROOT).contains("not authenticated");
    }
}

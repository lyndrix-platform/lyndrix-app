package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;

import de.famfeser.lyndrix.g0.crypto.UnauthenticatedUse.Outcome;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyStoreException;
import java.security.SignatureException;
import org.junit.Test;

public class UnauthenticatedUseTest {

    // Same simple class names as the Android classes; the classifier matches by simple name.
    static class UserNotAuthenticatedException extends InvalidKeyException {
        UserNotAuthenticatedException() {
            super("User not authenticated");
        }
    }

    static class KeyPermanentlyInvalidatedException extends InvalidKeyException {
        KeyPermanentlyInvalidatedException() {
            super("Key permanently invalidated");
        }
    }

    @Test
    public void userNotAuthenticatedIsTheMeaningfulRefusal() {
        assertEquals(Outcome.REFUSED_NOT_AUTHENTICATED, UnauthenticatedUse.classify(new UserNotAuthenticatedException()));
    }

    @Test
    public void keyMintNotAuthenticatedMessageCounts() {
        assertEquals(Outcome.REFUSED_NOT_AUTHENTICATED,
                UnauthenticatedUse.classify(new KeyStoreException("Key user not authenticated")));
        assertEquals(Outcome.REFUSED_NOT_AUTHENTICATED,
                UnauthenticatedUse.classify(new SignatureException("Failed to sign", new KeyStoreException("Key user not authenticated (-26)"))));
    }

    @Test
    public void missingKeyInvalidatedKeyAndProviderErrorsProveNothing() {
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(new GeneralSecurityException("no key under alias g0")));
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(new KeyPermanentlyInvalidatedException()));
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(new SignatureException("provider failed")));
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(new RuntimeException("boom")));
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(new KeyStoreException("Key not found")));
    }

    @Test
    public void invalidationWinsOverANotAuthenticatedMessageInTheChain() {
        assertEquals(Outcome.INCONCLUSIVE, UnauthenticatedUse.classify(
                new SignatureException("x", new KeyPermanentlyInvalidatedException())));
    }

    @Test
    public void noExceptionMeansTheKeySigned() {
        assertEquals(Outcome.SIGNED, UnauthenticatedUse.classify(null));
        assertEquals("false", Outcome.SIGNED.value());
        assertEquals("true", Outcome.REFUSED_NOT_AUTHENTICATED.value());
        assertEquals("inconclusive", Outcome.INCONCLUSIVE.value());
    }
}

package de.famfeser.lyndrix.g0.crypto;

import static org.junit.Assert.assertEquals;

import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class PresenceStatementsTest {

    private static String s(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    @Test
    public void decisionStatementLayout() {
        assertEquals("{\"challenge_id\":\"c1\",\"decision\":\"approve\",\"nonce\":\"n\",\"payload_hash\":\"h\","
                        + "\"purpose\":\"approval\"}",
                s(PresenceStatements.decision("approval", "c1", "n", "h", "approve")));
    }

    @Test
    public void registrationProofLayout() {
        assertEquals("{\"device_id\":\"d-1\",\"presence_pub\":\"AAA\",\"purpose\":\"presence_key_registration\"}",
                s(PresenceStatements.registrationProof("d-1", "AAA")));
    }

    @Test
    public void approvalPayloadHashIsSha256OfJcs() {
        // Reference value: Python hashlib.sha256 over the same canonical bytes.
        assertEquals("16e1a5e8f54c6ae20f97e476a147e049ff1de74dc807d456b9f4b56faca999e4",
                PresenceStatements.approvalPayloadHash("a-1", "h-1"));
    }

    @Test
    public void keyPayloadHashIsSha256OfJcs() {
        assertEquals("cca6454cdb3b4ca35b883add2bc307972b39cb5532d40d63ad35b87cc81c4cf1", PresenceStatements.keyPayloadHash("d-1", "AAA"));
    }

    @Test
    public void sha256OfEmptyInput() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                PresenceStatements.sha256Hex(new byte[0]));
    }
}

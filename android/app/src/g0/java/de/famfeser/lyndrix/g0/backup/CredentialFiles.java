package de.famfeser.lyndrix.g0.backup;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;
import de.famfeser.lyndrix.g0.crypto.Hex;
import de.famfeser.lyndrix.g0.report.ReportWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Test credentials stored the way the design's device-credential storage is described (ADR-0002, device-bridge
 * section 6): an Android Keystore AES-GCM key plus an own encrypted file, the file in a folder the backup
 * rules exclude. Two more files make the restore test meaningful: a <em>canary</em> that the rules deliberately
 * keep in the backup (if it does not come back, no restore happened and an absent credential proves nothing) and
 * a <em>control</em> file, encrypted with the same keystore key but not excluded (it shows that a restored
 * ciphertext is useless without the key). Nothing here is product code and nothing is a real credential.
 */
public final class CredentialFiles {

    public static final String DIR = "g0_backup_test";
    public static final String CREDENTIAL = DIR + "/credentials/credential.enc";
    public static final String CANARY = DIR + "/canary.txt";
    public static final String CONTROL = DIR + "/control.enc";
    public static final String KEY_ALIAS = "g0_credential_key";
    /** Alias of the G0-13 presence key; it must never come back through a restore. */
    public static final String PRESENCE_ALIAS = "g0_presence_key";
    static final String PROVIDER = "AndroidKeyStore";
    private static final String INSTALL_ID_FILE = "g0_install_id";
    private static final String CONTROL_TEXT = "g0 control file: useless without the keystore key";

    private final Context ctx;

    public CredentialFiles(Context c) {
        this.ctx = c.getApplicationContext();
    }

    public File file(String relative) {
        return new File(ctx.getFilesDir(), relative);
    }

    // --- install identity (kept out of every backup) -------------------------------------------------------

    private File installIdFile() {
        return new File(ctx.getNoBackupFilesDir(), INSTALL_ID_FILE);
    }

    /** The random id of this install, or null if none was made yet; it lives in the no-backup folder. */
    public String installIdOrNull() {
        File f = installIdFile();
        if (!f.isFile()) {
            return null;
        }
        try {
            return new String(readAll(f), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return null;
        }
    }

    public String installId() throws IOException {
        String id = installIdOrNull();
        if (id == null) {
            byte[] b = new byte[8];
            new SecureRandom().nextBytes(b);
            id = Hex.hex(b);
            write(installIdFile(), id.getBytes(StandardCharsets.UTF_8));
        }
        return id;
    }

    /** Install id written into the canary, or null if there is no canary. */
    public String canaryInstallId() {
        File f = file(CANARY);
        if (!f.isFile()) {
            return null;
        }
        try {
            for (String line : new String(readAll(f), StandardCharsets.UTF_8).split("\n")) {
                if (line.startsWith("install_id=")) {
                    return line.substring("install_id=".length()).trim();
                }
            }
        } catch (IOException ignored) {
            // unreadable canary: treated as absent
        }
        return null;
    }

    /** True when the canary was written by another install: backup and restore really happened. */
    public boolean canaryFromOtherInstall() {
        String canary = canaryInstallId();
        return canary != null && !canary.equals(installIdOrNull());
    }

    // --- keystore --------------------------------------------------------------------------------------------

    public static KeyStore keyStoreFor() throws GeneralSecurityException, IOException {
        return keyStore();
    }

    static KeyStore keyStore() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(PROVIDER);
        ks.load(null);
        return ks;
    }

    public boolean keyExists() throws GeneralSecurityException, IOException {
        return keyStore().containsAlias(KEY_ALIAS);
    }

    public boolean presenceKeyExists() throws GeneralSecurityException, IOException {
        return keyStore().containsAlias(PRESENCE_ALIAS);
    }

    /** Creates a fresh key under the alias (a lost or never-restored key is replaced by a new one: re-enroll). */
    public SecretKey createKey() throws GeneralSecurityException, IOException {
        keyStore().deleteEntry(KEY_ALIAS);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    /** @return the key, or null if the alias does not exist */
    public SecretKey key() throws GeneralSecurityException, IOException {
        return (SecretKey) keyStore().getKey(KEY_ALIAS, null);
    }

    public void deleteKey() throws GeneralSecurityException, IOException {
        keyStore().deleteEntry(KEY_ALIAS);
    }

    /** Hardware backing of the key as the platform states it. */
    public String keyInfo(SecretKey key) {
        try {
            KeyInfo info = (KeyInfo) SecretKeyFactory.getInstance(key.getAlgorithm(), PROVIDER)
                    .getKeySpec(key, KeyInfo.class);
            String level = android.os.Build.VERSION.SDK_INT >= 31 ? "security_level=" + info.getSecurityLevel() + ", " : "";
            return level + "inside_secure_hardware=" + info.isInsideSecureHardware();
        } catch (GeneralSecurityException e) {
            return "not readable: " + e.getClass().getSimpleName();
        }
    }

    // --- files -------------------------------------------------------------------------------------------------

    /** Encrypts with the key; the file is the 12-byte nonce followed by the ciphertext and tag. */
    public static byte[] seal(SecretKey key, byte[] plain) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain);
        byte[] out = Arrays.copyOf(iv, iv.length + ct.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    public static byte[] open(SecretKey key, byte[] file) throws GeneralSecurityException {
        if (key == null) {
            throw new GeneralSecurityException("no keystore key");
        }
        if (file.length < 12 + 16) {
            throw new GeneralSecurityException("file too short");
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Arrays.copyOf(file, 12)));
        return c.doFinal(file, 12, file.length - 12);
    }

    /**
     * Writes the credential and the control file with the current key (creating one if needed) and the canary
     * with this install's id. The canary of another install is never overwritten, it is the restore evidence.
     */
    public void writeAll() throws GeneralSecurityException, IOException {
        SecretKey k = key();
        if (k == null) {
            k = createKey();
        }
        write(file(CREDENTIAL), seal(k, credentialPlain()));
        write(file(CONTROL), seal(k, CONTROL_TEXT.getBytes(StandardCharsets.UTF_8)));
        if (!canaryFromOtherInstall()) {
            write(file(CANARY), ("install_id=" + installId() + "\nwritten_at=" + ReportWriter.iso(System.currentTimeMillis())
                    + "\nnote=kept in the backup on purpose; proves a restore when it comes back on another install\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Test credential: random, so a restored copy could be told apart from a rewritten one. */
    private byte[] credentialPlain() throws IOException {
        byte[] r = new byte[16];
        new SecureRandom().nextBytes(r);
        return ("g0-test-credential:" + installId() + ":" + Hex.hex(r)).getBytes(StandardCharsets.UTF_8);
    }

    public boolean credentialReadable() {
        try {
            byte[] plain = open(key(), readAll(file(CREDENTIAL)));
            return new String(plain, StandardCharsets.UTF_8).startsWith("g0-test-credential:");
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            return false;
        }
    }

    /** @return null when the file decrypts; otherwise the reason it does not */
    public String whyUnreadable(String relative) {
        try {
            File f = file(relative);
            if (!f.isFile()) {
                return "file absent";
            }
            open(key(), readAll(f));
            return null;
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
    }

    public static byte[] readAll(File f) throws IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    public static void write(File f, byte[] data) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        }
    }
}

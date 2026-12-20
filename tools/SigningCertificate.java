import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

/** Derive the expected public certificate without putting a password or alias on the command line. */
final class SigningCertificate {
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        char[] password = Files.readString(directory.resolve("store-password")).replaceFirst("[\\r\\n]+$", "").toCharArray();
        try {
            KeyStore store = KeyStore.getInstance(directory.resolve("release.jks").toFile(), password);
            String alias = Files.readString(directory.resolve("alias")).replaceFirst("[\\r\\n]+$", "");
            if (!store.isKeyEntry(alias)) {
                throw new IllegalStateException("Expected a signing key entry.");
            }
            var certificate = store.getCertificate(alias);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
            Files.writeString(directory.resolve("certificate.sha256"), HexFormat.of().formatHex(digest));
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}

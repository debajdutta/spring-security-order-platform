package io.github.debajdutta.orderservice.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/**
 * Test certificates, created once per test run in memory (EC P-256, like certs/generate-dev-certs.sh), so no private
 * key is ever committed:
 * <pre>
 *   ca                 "test CA": the platform CA the services trust
 *   inventoryService   server certificate (localhost, 127.0.0.1), signed by ca
 *   orderService       client certificate CN=order-service, signed by ca           -&gt; allowed
 *   reportingService   client certificate CN=reporting-service, signed by ca       -&gt; our CA, but not allowed
 *   foreignCa          another CA
 *   foreignClient      client certificate CN=order-service, signed by foreignCa    -&gt; refused in the handshake
 *   foreignServer      server certificate (localhost), signed by foreignCa         -&gt; not trusted by order-service
 * </pre>
 * The same helper exists in both services' tests (no shared test module).
 * {@link #pemDirectory()} writes the files the application reads (same names as certs/dev/); see
 * {@link TestCertificates}.
 */
public final class TestPki {

    /** A certificate with its private key. */
    public record Issued(X509Certificate certificate, PrivateKey key) {
    }

    private static final TestPki INSTANCE = new TestPki();

    private static final char[] PASSWORD = "test".toCharArray();

    private final Issued ca;
    private final Issued inventoryService;
    private final Issued orderService;
    private final Issued reportingService;
    private final Issued foreignCa;
    private final Issued foreignClient;
    private final Issued foreignServer;
    private Path pemDirectory;

    private TestPki() {
        try {
            ca = caCertificate("test CA");
            inventoryService = leaf("inventory-service", ca, KeyPurposeId.id_kp_serverAuth,
                    new GeneralName(GeneralName.dNSName, "localhost"), new GeneralName(GeneralName.iPAddress, "127.0.0.1"));
            orderService = leaf("order-service", ca, KeyPurposeId.id_kp_clientAuth);
            reportingService = leaf("reporting-service", ca, KeyPurposeId.id_kp_clientAuth);
            foreignCa = caCertificate("foreign CA");
            foreignClient = leaf("order-service", foreignCa, KeyPurposeId.id_kp_clientAuth);
            foreignServer = leaf("inventory-service", foreignCa, KeyPurposeId.id_kp_serverAuth,
                    new GeneralName(GeneralName.dNSName, "localhost"), new GeneralName(GeneralName.iPAddress, "127.0.0.1"));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not create test certificates", ex);
        }
    }

    public static TestPki get() {
        return INSTANCE;
    }

    public Issued ca() {
        return ca;
    }

    public Issued inventoryService() {
        return inventoryService;
    }

    public Issued orderService() {
        return orderService;
    }

    public Issued reportingService() {
        return reportingService;
    }

    public Issued foreignClient() {
        return foreignClient;
    }

    public Issued foreignServer() {
        return foreignServer;
    }

    /**
     * A folder with ca.crt, inventory-service.crt/.key and order-service.crt/.key in PEM, as the generate script
     * writes them. Created on first use, deleted when the JVM exits.
     */
    public synchronized Path pemDirectory() {
        if (pemDirectory == null) {
            try {
                Path dir = Files.createTempDirectory("test-certs");
                writePem(dir.resolve("ca.crt"), "CERTIFICATE", ca.certificate().getEncoded());
                for (String name : new String[] { "inventory-service", "order-service" }) {
                    Issued issued = name.equals("inventory-service") ? inventoryService : orderService;
                    writePem(dir.resolve(name + ".crt"), "CERTIFICATE", issued.certificate().getEncoded());
                    writePem(dir.resolve(name + ".key"), "PRIVATE KEY", issued.key().getEncoded()); // PKCS#8
                }
                try (var files = Files.list(dir)) {
                    files.forEach(f -> f.toFile().deleteOnExit());
                }
                dir.toFile().deleteOnExit();
                pemDirectory = dir;
            } catch (IOException | GeneralSecurityException ex) {
                throw new IllegalStateException("Could not write test certificates", ex);
            }
        }
        return pemDirectory;
    }

    /** A TLS server context with {@code server}'s certificate, trusting only {@code trusted} for client certificates. */
    public SSLContext serverContext(Issued server, X509Certificate trusted) {
        return clientContext(server, trusted);
    }

    /**
     * A TLS client context: presents {@code client} (none if null) and trusts only {@code trusted}, as order-service
     * does for inventory-service.
     */
    public SSLContext clientContext(Issued client, X509Certificate trusted) {
        try {
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(keyStore(client), PASSWORD);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore(trusted));
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
            return context;
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** A key store holding {@code issued} with its key (empty if null); password {@code "test"}. */
    public KeyStore keyStore(Issued issued) {
        try {
            KeyStore keys = KeyStore.getInstance("PKCS12");
            keys.load(null, null);
            if (issued != null) {
                keys.setKeyEntry("key", issued.key(), PASSWORD, new Certificate[] { issued.certificate() });
            }
            return keys;
        } catch (GeneralSecurityException | IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** A trust store holding only {@code trusted}. */
    public KeyStore trustStore(X509Certificate trusted) {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setCertificateEntry("ca", trusted);
            return store;
        } catch (GeneralSecurityException | IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Issued caCertificate(String name) throws Exception {
        KeyPair keys = newKeyPair();
        X500Name subject = new X500Name("CN=" + name);
        X509v3CertificateBuilder builder = builder(subject, subject, keys);
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(0));
        builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        return new Issued(sign(builder, keys.getPrivate()), keys.getPrivate());
    }

    private static Issued leaf(String name, Issued issuer, KeyPurposeId purpose, GeneralName... altNames)
            throws Exception {
        KeyPair keys = newKeyPair();
        X500Name issuerName = X500Name.getInstance(issuer.certificate().getSubjectX500Principal().getEncoded());
        X509v3CertificateBuilder builder = builder(issuerName, new X500Name("CN=" + name), keys);
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
        builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(purpose));
        if (altNames.length > 0) {
            builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(altNames));
        }
        return new Issued(sign(builder, issuer.key()), keys.getPrivate());
    }

    private static X509v3CertificateBuilder builder(X500Name issuer, X500Name subject, KeyPair keys) {
        Instant now = Instant.now();
        return new JcaX509v3CertificateBuilder(issuer, new BigInteger(64, new SecureRandom()),
                Date.from(now.minus(Duration.ofMinutes(5))), Date.from(now.plus(Duration.ofDays(1))), subject,
                keys.getPublic());
    }

    private static X509Certificate sign(X509v3CertificateBuilder builder, PrivateKey issuerKey) throws Exception {
        return new JcaX509CertificateConverter()
                .getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(issuerKey)));
    }

    private static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    private static void writePem(Path file, String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der);
        try {
            Files.writeString(file, "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}

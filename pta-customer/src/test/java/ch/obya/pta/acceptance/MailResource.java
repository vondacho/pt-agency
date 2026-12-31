package ch.obya.pta.acceptance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.restassured.path.json.JsonPath;

import static io.restassured.RestAssured.given;

/** A mail server (Mailpit) the e-mails really go through, over STARTTLS and signed in, as in production. */
public class MailResource implements QuarkusTestResourceLifecycleManager {

    private static final int SMTP = 1025;
    private static final int API = 8025;
    private static final String STORE = "for-the-tests-only";

    private static final GenericContainer<?> MAILPIT = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.28.0"))
            .withEnv(Map.of("MP_SMTP_TLS_CERT", "/tls.pem", "MP_SMTP_TLS_KEY", "/tls.pem", "MP_SMTP_REQUIRE_STARTTLS", "true", "MP_SMTP_AUTH_ACCEPT_ANY", "true"))
            .withExposedPorts(SMTP, API).waitingFor(Wait.forHttp("/readyz").forPort(API));

    private String key;
    private String certificate;
    private Path trusted;

    @Override
    public Map<String, String> start() {
        makeCertificate();
        MAILPIT.withCopyToContainer(Transferable.of(key + certificate), "/tls.pem").start();
        return Map.of("quarkus.mailer.host", MAILPIT.getHost(), "quarkus.mailer.port", String.valueOf(MAILPIT.getMappedPort(SMTP)),
                "quarkus.mailer.username", "platform", "quarkus.mailer.password", "for-the-tests-only",
                "quarkus.mailer.from", "no-reply@operhythm.test",
                // its certificate is made here, signed by nobody else: the only one accepted
                "quarkus.mailer.tls-configuration-name", "mail", "quarkus.mailer.tls", "false",
                "quarkus.tls.mail.trust-store.pem.certs", trusted.toString());
    }

    /** A new key and its certificate for localhost, by the JDK's keytool, as PEM. */
    private void makeCertificate() {
        try {
            var folder = Files.createTempDirectory("mail");
            var store = folder.resolve("tls.p12");
            var made = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair", "-alias", "mail",
                    "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=localhost", "-ext", "san=dns:localhost", "-validity", "2",
                    "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", STORE).inheritIO().start().waitFor();
            if (made != 0) throw new IllegalStateException("keytool made no certificate");
            var keys = KeyStore.getInstance(store.toFile(), STORE.toCharArray());
            key = pem("PRIVATE KEY", keys.getKey("mail", STORE.toCharArray()).getEncoded());
            certificate = pem("CERTIFICATE", keys.getCertificate("mail").getEncoded());
            trusted = Files.writeString(folder.resolve("certificate.pem"), certificate);
        } catch (IOException | GeneralSecurityException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pem(String what, byte[] bytes) {
        return "-----BEGIN %1$s-----\n%2$s\n-----END %1$s-----\n".formatted(what, Base64.getMimeEncoder().encodeToString(bytes));
    }

    @Override
    public void stop() {
        MAILPIT.stop();
    }

    /** What this address received, the latest first: each with its Subject, From, ReplyTo, Text and HTML. */
    static List<JsonPath> receivedBy(String address) {
        List<String> ids = given().queryParam("query", "to:\"" + address + "\"").get(api("search")).then().statusCode(200).extract().path("messages.ID");
        return ids.stream().map(id -> given().get(api("message/" + id)).then().statusCode(200).extract().jsonPath()).toList();
    }

    private static String api(String path) {
        return "http://%s:%d/api/v1/%s".formatted(MAILPIT.getHost(), MAILPIT.getMappedPort(API), path);
    }
}

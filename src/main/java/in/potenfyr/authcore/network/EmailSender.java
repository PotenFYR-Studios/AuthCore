package in.potenfyr.authcore.network;


import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import in.potenfyr.authcore.AuthCoreServer;

/**
 * Minimal dependency-free SMTP client used for login alerts and password recovery emails.
 *
 * <p>Supports implicit TLS (port 465) and STARTTLS (port 587). All operations are safe to call
 * from any thread; network I/O happens on the caller's thread with hard timeouts. No passwords
 * are ever logged.
 */
public final class EmailSender {

  private static final int TIMEOUT_MS = 10_000;

  private EmailSender() {}

  /** Whether SMTP is configured (enabled + host + from). */
  public static boolean isEnabled() {
    if (AuthCoreServer.config == null || !AuthCoreServer.config.session.email.enabled) return false;
    var cfg = AuthCoreServer.config.session.email;
    return cfg.host != null && !cfg.host.isBlank() && cfg.from != null && !cfg.from.isBlank();
  }

  /**
   * Sends an email asynchronously on the shared I/O executor.
   *
   * @param to recipient address
   * @param subject email subject
   * @param body plain-text body
   */
  public static void sendAsync(String to, String subject, String body) {
    AuthCoreServer.IO_EXECUTOR.execute(() -> send(to, subject, body));
  }

  /** Sends an email synchronously. Returns {@code true} on success. */
  public static boolean send(String to, String subject, String body) {
    if (!isEnabled() || to == null || to.isBlank()) return false;
    // SMTP command/header injection: a CR/LF (or any control character) in an address or header
    // value would let a crafted registration address append extra SMTP commands/headers. The
    // recipient and sender must be syntactically valid addresses (the validator rejects control
    // characters); the remaining fields are sanitised below.
    if (!in.potenfyr.authcore.security.Security.EmailRecovery.isValidEmail(to)) return false;
    var cfg = AuthCoreServer.config.session.email;
    if (cfg.from == null
        || !in.potenfyr.authcore.security.Security.EmailRecovery.isValidEmail(cfg.from)) {
      return false;
    }

    try {
      InetSocketAddress address = new InetSocketAddress(cfg.host, cfg.port);

      SSLSocket socket = null;
      BufferedWriter writer;
      BufferedReader reader;

      if (cfg.useSsl) {
        // Implicit TLS (e.g. port 465)
        socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
        try {
          socket.connect(address, TIMEOUT_MS);
          socket.setSoTimeout(TIMEOUT_MS);
          verifyServerIdentity(socket, cfg.host);
        } catch (java.io.IOException | RuntimeException err) {
          socket.close();
          throw err;
        }
        writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
      } else {
        // Plain socket + STARTTLS upgrade (e.g. port 587)
        java.net.Socket plain = new java.net.Socket();
        boolean secured = false;
        try {
          plain.connect(address, TIMEOUT_MS);
          plain.setSoTimeout(TIMEOUT_MS);
          writer = new BufferedWriter(new OutputStreamWriter(plain.getOutputStream(), StandardCharsets.UTF_8));
          reader = new BufferedReader(new InputStreamReader(plain.getInputStream(), StandardCharsets.UTF_8));
          expect(reader, 220);
          sendLine(writer, "EHLO AuthCore");
          expect(reader, 250);
          sendLine(writer, "STARTTLS");
          expect(reader, 220);
          socket =
              (SSLSocket)
                  ((SSLSocketFactory) SSLSocketFactory.getDefault())
                      .createSocket(plain, cfg.host, cfg.port, true);
          socket.setSoTimeout(TIMEOUT_MS);
          verifyServerIdentity(socket, cfg.host);
          writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
          reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
          secured = true;
        } finally {
          if (!secured) plain.close();
        }
      }

      try {
        if (cfg.useSsl) expect(reader, 220);
        sendLine(writer, "EHLO AuthCore");
        expect(reader, 250);

        if (cfg.username != null && !cfg.username.isEmpty()) {
          sendLine(writer, "AUTH LOGIN");
          expect(reader, 334);
          sendLine(writer, Base64.getEncoder().encodeToString(cfg.username.getBytes(StandardCharsets.UTF_8)));
          expect(reader, 334);
          sendLine(writer, Base64.getEncoder().encodeToString(cfg.password.getBytes(StandardCharsets.UTF_8)));
          expect(reader, 235);
        }

        sendLine(writer, "MAIL FROM:<" + cfg.from + ">");
        expect(reader, 250);
        sendLine(writer, "RCPT TO:<" + to + ">");
        expect(reader, 250);
        sendLine(writer, "DATA");
        expect(reader, 354);

        writer.write("From: AuthCore <" + cfg.from + ">");
        writer.write("\r\n");
        writer.write("To: <" + to + ">");
        writer.write("\r\n");
        // Header values must stay single-line: strip anything control-character-like.
        writer.write("Subject: " + in.potenfyr.authcore.util.Sanitizer.sanitize(subject, 200));
        writer.write("\r\n");
        writer.write("MIME-Version: 1.0");
        writer.write("\r\n");
        writer.write("Content-Type: text/plain; charset=UTF-8");
        writer.write("\r\n");
        writer.write("\r\n");
        // SMTP dot-stuffing: a body line consisting of "." would terminate DATA early and let the
        // rest of the body be interpreted as SMTP commands.
        writer.write(dotStuff(body));
        writer.write("\r\n");
        writer.write(".");
        writer.write("\r\n");
        writer.flush();
        expect(reader, 250);

        sendLine(writer, "QUIT");
        return true;
      } finally {
        try {
          writer.close();
          reader.close();
        } catch (Exception ignored) {
          // closing best-effort
        }
        if (socket != null && !socket.isClosed()) socket.close();
      }
    } catch (Exception err) {
      AuthCoreServer.LOGGER.debug(null, "Failed to send email:", err);
      return false;
    }
  }

  /**
   * Turns on hostname verification and completes the TLS handshake.
   *
   * <p>A raw {@link SSLSocket} validates the certificate CHAIN but - unlike HTTPS clients - does
   * not check that the certificate belongs to the host being contacted unless an endpoint
   * identification algorithm is set. Without it anyone on the network path holding ANY publicly
   * trusted certificate could impersonate the mail server and read the SMTP password and every
   * recovery / login code sent through it.
   */
  private static void verifyServerIdentity(SSLSocket socket, String host)
      throws java.io.IOException {
    javax.net.ssl.SSLParameters parameters = socket.getSSLParameters();
    parameters.setEndpointIdentificationAlgorithm("HTTPS");
    try {
      parameters.setServerNames(
          java.util.List.of(new javax.net.ssl.SNIHostName(host.trim())));
    } catch (IllegalArgumentException ipLiteral) {
      // an IP literal has no SNI name - the certificate is then matched against the address
    }
    socket.setSSLParameters(parameters);
    socket.startHandshake();
  }

  /** Writes a command line and flushes. */
  private static void sendLine(BufferedWriter writer, String line) throws java.io.IOException {
    writer.write(line);
    writer.write("\r\n");
    writer.flush();
  }

  /**
   * SMTP data dot-stuffing (RFC 5321 §4.5.2): any line that starts with "." is prefixed with an
   * extra ".", so a body line of "." can never terminate the DATA section early. Lines end in CRLF.
   */
  static String dotStuff(String body) {
    if (body == null) return "";
    String normalized = body.replace("\r\n", "\n").replace('\r', '\n');
    StringBuilder out = new StringBuilder(normalized.length() + 16);
    boolean lineStart = true;
    for (int i = 0; i < normalized.length(); i++) {
      char character = normalized.charAt(i);
      if (lineStart && character == '.') out.append('.');
      if (character == '\n') out.append('\r');
      out.append(character);
      lineStart = character == '\n';
    }
    return out.toString();
  }

  /** Reads one (possibly multi-line) reply and fails at once unless it carries the expected code. */
  private static void expect(BufferedReader reader, int code) throws java.io.IOException {
    String line;
    while ((line = reader.readLine()) != null) {
      if (line.length() >= 4 && line.charAt(3) == '-') continue; // "250-..." continuation
      if (line.startsWith(String.valueOf(code))) return;
      throw new java.io.IOException("SMTP: expected " + code + " but got: " + line);
    }
    throw new java.io.IOException("SMTP: connection closed before code " + code);
  }
}

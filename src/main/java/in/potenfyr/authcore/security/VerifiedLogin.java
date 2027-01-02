package in.potenfyr.authcore.security;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.util.Database;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.UUID;

/** Server-side account links. Offline fingerprints are never verified identities. */
public final class VerifiedLogin {
  private VerifiedLogin() {}

  public static String proof(UUID id, String name, UUID verifiedId, String ip, String credential) {
    if (id == null || name == null || name.isBlank() || verifiedId == null || ip == null
        || ip.isBlank() || credential == null || credential.isBlank()) return null;
    return digest(id.toString(), name, verifiedId.toString(), ip, credential);
  }

  public interface ClientDetails {
    String authCore$brand();
    String authCore$settings();
  }

  public static String offlineProof(UUID id, String name, String ip, String credential,
      String brand, String settings) {
    if (id == null || name == null || name.isBlank() || ip == null || ip.isBlank()
        || credential == null || credential.isBlank() || brand == null || brand.isBlank()
        || brand.length() > 64 || settings == null || settings.isBlank() || settings.length() > 512)
      return null;
    return digest("offline-v1", id.toString(), name, ip, credential, brand, settings);
  }

  private static String digest(String... parts) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      for (String part : parts) {
        byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
        digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (java.security.NoSuchAlgorithmException unavailable) {
      return null;
    }
  }

  public static boolean matches(UUID id, String proof) {
    return proof != null && change(id, proof, false);
  }

  public static boolean replace(UUID id, String proof) {
    return change(id, proof, true);
  }

  private static boolean change(UUID id, String proof, boolean replace) {
    synchronized (Database.monitor()) {
      if (Database.migrationBlocked || !Database.connect()) return false;
      try (var statement = Database.connection.prepareStatement(
          replace ? "DELETE FROM VERIFIED_LOGINS WHERE uuid = ?"
                    : "SELECT 1 FROM VERIFIED_LOGINS WHERE uuid = ? AND proof = ?")) {
        statement.setString(1, id.toString());
        if (!replace) {
          statement.setString(2, proof);
          try (var rows = statement.executeQuery()) { return rows.next(); }
        }
        statement.executeUpdate();
        if (proof == null) return true;
        try (var save = Database.connection.prepareStatement(
            "INSERT INTO VERIFIED_LOGINS (uuid, proof) VALUES (?, ?)")) {
          save.setString(1, id.toString());
          save.setString(2, proof);
          return save.executeUpdate() == 1;
        }
      } catch (SQLException unavailable) {
        AuthCoreServer.LOGGER.warn(false, "[Login] Verified login storage unavailable. Check database access and schema.");
        return false;
      }
    }
  }
}

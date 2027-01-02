package in.potenfyr.authcore.models;

import in.potenfyr.authcore.AuthCoreServer;
import in.potenfyr.authcore.security.Security;
import in.potenfyr.authcore.util.Database;

import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

// Messages class containing all configurable message templates for the AuthCoreServer mod
@ConfigSerializable
public class Messages {

  @Comment("Java login disconnects. Service failures and rejected sessions are different failures.")
  public LoginDenials loginDenials = new LoginDenials();

  @ConfigSerializable
  public static class LoginDenials {
    public String invalidPolicy = "The server login settings are invalid. Please contact a server admin.";
    public String noRoute = "The server is not accepting Java logins. Please contact a server admin.";
    public String recoveryUnavailable = "Offline password access is unavailable for this login. Use a verified Minecraft session or contact the server admins.";
    public String verifiedDisabled = "This server does not allow verified Java sessions. Please contact a server admin.";
    public String onlineOnly = "This server requires a verified Minecraft session. Sign in through the launcher and reconnect.";
    public String offlineDisabled = "Offline logins are disabled on this server. Use a verified Minecraft session or contact a server admin.";
    public String outageOnlineOnly = "Minecraft authentication is unavailable. This online server requires verification. Try again later or contact a server admin.";
    public String outageOfflineDisabled = "Minecraft authentication is unavailable and this server does not allow offline players. Please contact a server admin.";
    public String outageReconnect = "Minecraft authentication is unavailable. This connection could not be verified. Try again later or contact a server admin about local login.";
    public String sessionRejected = "Minecraft could not verify your session. Sign out of the launcher, sign back in and reconnect.";
    public String profileMismatch = "The verified profile does not match your login. Check the account selected in the launcher.";

    public String unavailable(Config.Session policy, boolean online) {
      if (!policy.validLoginPolicy()) return invalidPolicy;
      if (policy.acceptsOffline(online)) return outageReconnect;
      return online && "server".equals(policy.offlinePlayers) ? outageOnlineOnly : outageOfflineDisabled;
    }

    public String denied(Config.Session policy, boolean online, boolean verified) {
      if (!policy.validLoginPolicy()) return invalidPolicy;
      boolean local = policy.acceptsOffline(online);
      if (!local && (!policy.allowsOnlinePlayers() || (!online && !policy.verifiesPremium()))) return noRoute;
      if (verified) return policy.allowsOnlinePlayers() ? null : verifiedDisabled;
      if (local) return null;
      return online && "server".equals(policy.offlinePlayers) ? onlineOnly : offlineDisabled;
    }
  }


  @Comment(
      """
            Message shown to a player who has not yet registered.
            • Encourages the player to register using /register <password> <confirm-password>.
            • Default display: Title in RED with action bar in RED""")
  public ColTemplate promptUserNotRegistered =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to register";
                  color = "RED";
                  clickCommand = "/register ";
                }
              };
          title =
              new Title() {
                {
                  text = "You are Not Registered!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Use /register <password> <confirm-password>";
                          color = "RED";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text =
                      "You are not registered on the server. Please register again in the Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Warning shown when a player attempts to reuse an existing password during registration.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserDuplicatePassword =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Given password already exists!. Please try again";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Success message displayed when a player logs in correctly.
            • Default display: Title in GREEN with subtitle and action bar in GREEN""")
  public ColTemplate promptUserLoggedInSuccessfully =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Logged In!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "Welcome to the Server, %authcore_nickname%!";
                          color = "GREEN";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Error message shown when a player provides an incorrect password during login.
            • Default display: Title in RED with action bar in RED""")
  public ColTemplate promptUserWrongPassword =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to try logging in again";
                  color = "RED";
                  clickCommand = "/login ";
                }
              };
          title =
              new Title() {
                {
                  text = "Incorrect Password!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Try again with /login <password>";
                          color = "RED";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Incorrect Password! Try again.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Message displayed when a player is successfully logged out (e.g., via /logout).
            • Default display: Title with subtitle in GREEN/WHITE""")
  public ColTemplate promptUserLoggedOut =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Successfully Logging You Out!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "You will be logged out after 5 seconds!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Warning shown to an already authenticated player who attempts to /register or /login again.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserAlreadyRegistered =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "You are already registered on the server.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Shown when a logged-in player uses a command that only works before logging in (/register, /login, /account recover).
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserAlreadyLoggedIn =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "You are already logged in.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Shown when a player who has not logged in yet uses a command that needs a logged-in account.
            • Default display: Chat in RED""")
  public ColTemplate promptUserLoginRequired =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Please log in first.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Shown when a player with an existing account uses /register.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserAlreadyRegisteredUseLogin =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "You already have an account - use /login <password>.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Shown when a command belongs to a feature that is not enabled on this server or not set up for this account.
            • Default display: Chat in RED""")
  public ColTemplate promptUserFeatureUnavailable =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "This feature is not available here.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Shown for password commands on an account that logs in automatically (online-mode, no password).
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserNoPasswordAccount =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your account logs in automatically and has no password.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Shown when /account set-mode online is used by an account that already logs in automatically.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserModeAlreadyOnline =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your account already logs in automatically.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Shown when /account set-mode offline is used by an account that already logs in with a password.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserModeAlreadyOffline =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your account already logs in with a password.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Disconnect reason for a join with a malformed username.
            • Default display: Disconnect screen in RED""")
  public KickTemplate promptUserInvalidUsername =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Invalid username";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Clickable hint shown to a registered player in the login limbo.
            • %1$s = the command usage, %2$s = the 2FA hint (promptUserLobby2faHint) or empty
            • Default display: clickable Chat line + Action bar in YELLOW""")
  public ColTemplate promptUserLobbyLoginButton =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to login";
                  color = "YELLOW";
                  clickCommand = "/login ";
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Command: %1$s - authenticate your account%2$s";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Clickable hint shown to a new player in the login limbo.
            • %1$s = the command usage, %2$s = the 2FA hint (promptUserLobby2faHint) or empty
            • Default display: clickable Chat line + Action bar in YELLOW""")
  public ColTemplate promptUserLobbyRegisterButton =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to register";
                  color = "YELLOW";
                  clickCommand = "/register ";
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Command: %1$s - create your account%2$s";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Appended (as %2$s) to the limbo hint when a 2FA code is part of the command.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserLobby2faHint =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = " A 2FA code is required.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Captcha task: hold sneak. %1$s = seconds
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserCaptchaTaskSneak =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Hold SNEAK (Shift) for %1$s seconds!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Captcha task: jump. %1$s = number of jumps
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserCaptchaTaskJump =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Jump %1$s times!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Captcha task: look at the sky. %1$s = seconds
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserCaptchaTaskLookUp =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Look UP at the sky for %1$s seconds!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Captcha task: generic fallback.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptUserCaptchaTaskMove =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Move to prove you are human!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Shown when the human-verification task is completed.
            • Default display: Chat in GREEN""")
  public ColTemplate promptUserCaptchaPassed =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Captcha passed - verified as human!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            /authcore maintenance on.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptAdminMaintenanceEnabled =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Maintenance mode ENABLED - joins are blocked.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            /authcore maintenance off.
            • Default display: Chat in GREEN""")
  public ColTemplate promptAdminMaintenanceDisabled =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Maintenance mode disabled.";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            /authcore backup on a non-SQLite database. %1$s = database type
            • Default display: Chat in RED""")
  public ColTemplate promptAdminBackupUnsupported =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Database backup is only supported for SQLite. Use your %1$s server's own backup tooling.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Admin lookup of a player AuthCore has no data for. %1$s = player
            • Default display: Chat in RED""")
  public ColTemplate promptAdminUserNotCached =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "User '%1$s' is not in the AuthCore cache.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Admin command given a malformed username. %1$s = name
            • Default display: Chat in RED""")
  public ColTemplate promptAdminInvalidUsername =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Invalid username: %1$s";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Network-ban command without Redis.
            • Default display: Chat in RED""")
  public ColTemplate promptAdminRedisRequired =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Network bans need Redis - enable database.redis in the config first.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Redis did not accept a network-ban change.
            • Default display: Chat in RED""")
  public ColTemplate promptAdminRedisUnreachable =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Redis is unreachable - the change was NOT stored.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            /authcore network-ban result. %1$s = name, %2$s = duration
            • Default display: Chat in GREEN""")
  public ColTemplate promptAdminNetworkBanned =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "%1$s is now banned network-wide (%2$s).";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            /authcore network-unban result. %1$s = name
            • Default display: Chat in GREEN""")
  public ColTemplate promptAdminNetworkUnbanned =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "%1$s is no longer banned network-wide.";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            /authcore import with a missing argument.
            • Default display: Chat in YELLOW""")
  public ColTemplate promptAdminImportUsage =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Usage: /authcore import authme <path-to-authme.db>";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Success message shown after a player successfully registers for the first time.
            • Default display: Title in GREEN with subtitle and action bar in GREEN""")
  public ColTemplate promptUserRegisteredSuccessfully =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Registered!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "Your account has been created!";
                          color = "GREEN";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "You are now Registered!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Notification sent to administrators when a registered player is currently inactive (not logged in).
            • Default display: Action bar in RED""")
  public ColTemplate promptAdminUserIsNotActive =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "User is not Active in the Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Notification sent to administrators when a player's session is forcibly destroyed (e.g., via admin command).
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Player username""")
  public ColTemplate promptAdminUserSessionDestroyed =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "User %1$s session has been destroyed and kicked from the Server!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Message sent to administrators listing players of a specific type (e.g., registered, online, etc.).
            • Default display: Chat message in GREEN
            • Placeholders:
              • %1$s - Type/category of players
              • %2$s - Comma-separated list of player names""")
  public ColTemplate promptAdminListOfPlayers =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "List of '%1$s' in Authcore: %2$s";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Confirmation message shown to a player after successfully changing their password.
            • Default display: Title in GREEN with subtitle and action bar in GREEN""")
  public ColTemplate promptUserPasswordChangedSuccessfully =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Password Changed!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "Your new password is now active!";
                          color = "GREEN";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Your password has been changed successfully!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Notification sent to administrators when a player's password has been changed via admin command.
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Player username""")
  public ColTemplate promptAdminUserPasswordChangedSuccessfully =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "User %1$s's password has been changed successfully!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Detailed player information shown to administrators via '/authcore whois <username>' or similar command.
            • Default display: Chat message in GREEN
            • Placeholders:
              • %1$s - Username
              • %2$s - UUID
              • %3$s - Platform type (Java/Bedrock)
              • %4$s - Mode (online/offline)
              • %5$s - IP address
              • %6$s - Status
              • %7$s - Registration date
              • %8$s - Country
              • %9$s - User Creation Time
              • %10$s - Authentication Status""")
  public ColTemplate promptAdminWhoIsUser =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "Information about '%1$s':\nUUID: %2$s\nPlatform: %3$s\nMode: %4$s\nIP-Address: %5$s\nStatus: %6$s\nOffline Registered: %7$s\nCountry: %8$s\nuser Created (date): %9$s\nAuthenticated: %10$s";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Confirmation sent to administrators after changing a player's account mode (online/offline).
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Player username
              • %2$s - New mode (automatic login / password login)""")
  public ColTemplate promptAdminChangeUserMode =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "User %1$s is now set to %2$s!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Confirmation sent to administrators after updating the limbo/lobby spawn location.
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Dimension
              • %2$s - X Coordinate
              • %3$s - Y Coordinate
              • %4$s - Z Coordinate""")
  public ColTemplate promptAdminSpawnLocationUpdated =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text =
                      "New Spawn Location for Limbo has been configured with World: %1$s | X Coordinate: %2$s | Y Coordinate: %3$s | Z Coordinate: %4$s";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Validation error: The password field was left empty.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserPasswordIsBlank =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Password field <password> cannot be empty!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Prompt shown when a player is signed in automatically (verified account auto-login).
            • Default display: Title in GREEN with subtitle and action bar""")
  public ColTemplate promptUserPremiumAutoLogin =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Welcome to the Server!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "You have been signed in automatically. Enjoy your stay!";
                          color = "GREEN";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "You have been logged in automatically!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Prompt shown when an active session is resumed successfully.
            • Default display: Title in GREEN with subtitle and action bar""")
  public ColTemplate promptUserSessionResumed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Active Session Detected!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text = "Enjoy! Your session has been resumed into the Server!";
                          color = "GREEN";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Your session has been resumed!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Validation error: The confirm-password field was left empty.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserConfirmPasswordIsBlank =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Confirm Password field <confirm-password> cannot be empty!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Validation error: The password and confirmation do not match.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserPasswordDoesNotMatch =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text =
                      "Password <password> and Confirm Password <confirm-password> fields do not match!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Validation error: Password does not contain enough uppercase letters.
            • Default display: Action bar in RED
            • Placeholders:
              • %1$d - Minimum required uppercase letters
              • %2$d - Maximum allowed uppercase letters""")
  public ColTemplate promptUserUpperCaseNotPresent =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Password must contain between %1$d - %2$d uppercase letter!";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Validation error: Password does not contain enough lowercase letters.
            • Default display: Action bar in RED
            • Placeholders:
              • %1$d - Minimum required lowercase letters
              • %2$d - Maximum allowed lowercase letters""")
  public ColTemplate promptUserLowerCaseNotPresent =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Password must contain between %1$d - %2$d lowercase letter";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Validation error: Password does not contain enough digits.
            • Default display: Action bar in RED
            • Placeholders:
              • %1$d - Minimum required digits
              • %2$d - Maximum allowed digits""")
  public ColTemplate promptUserDigitNotPresent =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Password must contain between %1$d - %2$d digits";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Validation error: Password length is outside the allowed range.
            • Default display: Action bar in RED
            • Placeholders:
              • %1$d - Minimum password length
              • %2$d - Maximum password length""")
  public ColTemplate promptUserPasswordLengthIssue =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Password length should be between %1$d - %2$d!";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
              Prompt shown when a user with 2FA enabled logs in but no valid TOTP code is provided.
              • Default display: Title in RED with a RED subtitle
              """)
  public ColTemplate promptUserMissing2faCode =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "2FA Code Not Found";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text =
                              "Provide the \"<2fa-code>\" from your authenticator while executing the command.";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
             Prompt shown when a user with 2FA enabled provides an incorrect TOTP code.
             • Default display: Title in RED with a RED subtitle
             """)
  public ColTemplate promptUserWrong2faCode =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "2FA Code is Wrong";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text =
                              "Provide the correct \"<2fa-code>\" from your authenticator when executing the command.";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
             Setup message shown to players when 2FA (TOTP) support is enabled.
             • Chat message in BLUE
             • Placeholders:
               • %1$s - QR/OTP setup URL""")
  public ColTemplate promptUser2faSetup =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "2FA is enabled on this server! Scan the QR code with your authenticator app (e.g. Google Authenticator, Authy, Microsoft Authenticator): %1$s";
                  color = "BLUE";
                }
              };
        }
      };

  @Comment(
      """
             Generic error shown when a login/register attempt cannot be matched to an account.
             • Deliberately identical to the wrong-password message to avoid account enumeration.
             • Default display: Title in RED""")
  public ColTemplate promptUserInvalidCredentials =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Invalid Credentials!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown when the action captcha challenge is issued (risk-triggered after login).
             No code needs to be typed - the player must finish the physical task
             (sneak / jump / look at the sky) shown in chat.""")
  public ColTemplate promptUserCaptchaActionRequired =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Human Verification Required!";
                  color = "YELLOW";
                  subtitle =
                      new Template() {
                        {
                          text = "Complete the task shown in chat";
                          color = "YELLOW";
                        }
                      };
                }
              };
          message =
              new Message() {
                {
                  text = "Complete the physical task shown in chat to verify you are human!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
             Kick reason: the player did not complete the action captcha within the time limit.""")
  public KickTemplate promptUserCaptchaActionExpired =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Captcha expired. Rejoin and complete the task to verify you are human.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown when an account is temporarily locked after too many failed logins.
             • Placeholders:
               • %1$s - Remaining lock duration
             • Default display: Title in RED""")
  public ColTemplate promptUserAccountLocked =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Account Locked!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "Too many failed attempts. Try again in %1$s.";
                          color = "RED";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
             Shows the account's backup recovery codes.
             • Placeholders:
               • %1$s - Comma separated recovery codes
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserRecoveryCodes =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your backup recovery codes: %1$s - store them somewhere safe!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
             Shows the recent login history for a player (admin command).
             • Placeholders:
               • %1$s - Username
               • %2$s - Multi-line login history
             • Default display: Chat message in GREEN""")
  public ColTemplate promptAdminLoginHistory =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Login history for '%1$s':\n%2$s";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
             Confirmation shown after a successful database backup (admin command).
             • Placeholders:
               • %1$s - Backup file path
             • Default display: Chat message in GREEN""")
  public ColTemplate promptAdminBackupDone =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Database backup created: %1$s";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
             Confirmation shown after the account email was set.
             • Placeholders:
               • %1$s - The email address
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserEmailSet =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your email has been set to %1$s - it will be used for login alerts and password recovery.";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
             Shown when an invalid email address is provided.
             • Default display: Action bar in RED""")
  public ColTemplate promptUserEmailInvalid =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "That does not look like a valid email address!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown after requesting a password recovery code (never reveals whether the email
             matched an account).
             • Placeholders:
               • %1$s - The email address
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserEmailRecoverySent =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "If %1$s is registered to your account, a recovery code has been sent to it.";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
             Shown when a recovery code is wrong or expired.
             • Default display: Action bar in RED""")
  public ColTemplate promptUserRecoveryInvalid =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Invalid or expired recovery code! Request a new one with /account recover.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Confirmation shown after the password was recovered via email code.
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserRecoveryCompleted =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your password has been recovered! You can now log in with your new password.";
                  color = "GREEN";
                }
              };
        }
      };

  public ColTemplate promptInvitationRequired =
      new ColTemplate() {
        {
          message.text = "Ask an operator for a registration invitation for this connection.";
        }
      };

  public ColTemplate promptInvitationIssued =
      new ColTemplate() {
        {
          message.text = "Registration approved for this connection for five minutes.";
        }
      };

  public ColTemplate promptModeProof =
      new ColTemplate() {
        {
          message.text = "Online mode needs a verified join. Offline mode needs a registered password.";
        }
      };

  public ColTemplate promptUserRegistrationLimit =
      new ColTemplate() {
        {
          message.text = "Registration from this address is unavailable. Contact the server operator.";
          message.color = "RED";
        }
      };

  public ColTemplate promptUserNameLookupUnavailable =
      new ColTemplate() {
        {
          message.text = "Minecraft name lookup is unavailable. Please try registering again later.";
          message.color = "RED";
        }
      };

  @Comment(
      """
             Shown when /register is used with a name that does not match
             client-guard.allowed-name-regex.
             • Default display: Chat message in RED""")
  public ColTemplate promptUserNameNotAllowed =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "This username is not allowed on this server. Please join with a name of "
                          + "3-16 letters, digits or underscores.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown when a credential-changing command (/account set-password, /account unregister)
             is used in a session that was RESUMED (session resume / SSO) instead of unlocked with
             the password on this connection.
             • Default display: Chat message in RED""")
  public ColTemplate promptUserReauthRequired =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "For your security, log in with your password first: /account logout, "
                          + "rejoin and /login <password>, then run this command again.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown after the next join to a player who was killed by the combat-log punishment
             (they disconnected while still in combat). Without it the player only sees a death
             screen with no cause and assumes the authentication killed them.
             • Default display: Chat message in RED""")
  public ColTemplate promptUserKilledForCombatLog =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "You were killed because you disconnected during combat (combat-log "
                          + "punishment). Your items were dropped where you logged out.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown when a command is used too quickly again (command cooldown).
             • Placeholders:
               • %1$s - Remaining wait time
             • Default display: Action bar in RED""")
  public ColTemplate promptUserCommandCooldown =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Please wait %1$s before using that command again!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Confirmation shown after the display nickname was set.
             • Placeholders:
               • %1$s - The new nickname
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserNicknameSet =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your nickname has been set to %1$s!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Error shown when the requested display nickname is invalid (too short/long or
            contains spaces).
            • Default display: Action bar in RED""")
  public ColTemplate promptUserNicknameInvalid =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Invalid nickname - use 2-24 characters without spaces!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Error shown when the requested display nickname is already used by another player.
            • Default display: Action bar in RED""")
  public ColTemplate promptUserNicknameTaken =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "That nickname is already in use - choose another one!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Discord link code shown to the player (Discord account linking).
             • Placeholders:
               • %1$s - The link code to send to the server's Discord bot
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserDiscordLinkCode =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text =
                      "Discord link code: %1$s - send it to the server's Discord bot to link your account (valid 10 minutes)!";
                  color = "GREEN";
                  clickCommand = "/discord link";
                }
              };
        }
      };

  @Comment(
      """
             Shown when the account is already linked to a Discord account.
             • Default display: Action bar in RED""")
  public ColTemplate promptUserDiscordAlreadyLinked =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your account is already linked to a Discord account! Click here to unlink.";
                  color = "RED";
                  clickCommand = "/discord unlink";
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Your account is already linked to a Discord account! Use /discord unlink first.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Shown when the account is not linked to any Discord account.
             • Default display: Action bar in RED""")
  public ColTemplate promptUserDiscordNotLinked =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Your account is not linked to a Discord account! Use /discord link first.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
             Confirmation shown after the Discord link was removed.
             • Default display: Chat message in GREEN""")
  public ColTemplate promptUserDiscordUnlinked =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Your Discord link has been removed!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Confirmation message sent to administrators after reloading the AuthCoreServer configuration.
            • Default display: Action bar in GREEN""")
  public ColTemplate promptAdminReloadedConfiguration =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "AuthCoreServer configuration files has been reloaded successfully!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to break a block while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserBreakBlockNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to break blocks in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to place or interact with a block while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserUseBlockNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to place or use blocks in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to use an item while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserUseItemNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to use items in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to shift-use or move items while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserShiftItemNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to move items in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to sleep while in lobby/limbo.
            • Default display: Title + subtitle (RED/WHITE)""")
  public ColTemplate promptUserSleepNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to sleep in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack another player while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackPlayerNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack players in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack a hostile mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackHostileMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack hostile mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack a passive/friendly mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackFriendlyMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack friendly mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack an animal while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackAnimalNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack animals in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack a neutral mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackNeutralMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack neutral mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with another player while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractPlayersNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with players in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with an animal while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractAnimalsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with animals in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with a friendly mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractFriendlyMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with friendly mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with any other entity while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractEntityNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with other entities in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with a neutral mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractNeutralMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with neutral mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with a hostile mob while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractHostileMobsNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with hostile mobs in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to interact with a mountable entity while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserInteractMountableEntityNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to interact with mountable entities in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to send a chat message while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserChatNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to chat in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to attack another player currently in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserAttackLobbyUserNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "You are not Allowed.";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to attack lobby users in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to drop an item while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserDropItemNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to drop items from your Inventory!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to change their game mode while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserChangeGameModeNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to change game mode in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to move while movement is restricted in lobby/limbo.
            • Default display: Title + subtitle (WHITE)""")
  public ColTemplate promptUserPlayerMovementNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to move in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Restricted mode violation: Player attempted to execute a command while in lobby/limbo.
            • Default display: Title + subtitle (WHITE)
            • Placeholders:
              • %1$s - Command name""")
  public ColTemplate promptUserCommandExecutionNotAllowed =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Violation Detected!";
                  color = "RED";
                  subtitle =
                      new Template() {
                        {
                          text = "You are not allowed to use the command '%1$s' in Lobby!";
                          color = "WHITE";
                        }
                      };
                }
              };
        }
      };

  @Comment(
      """
            Periodic reminder shown in the action bar to unregistered players in lobby/limbo.
            • Encourages registration.
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Time Left for Timeout!""")
  public ColTemplate promptUserRegisterCommandReminderInterval =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to register";
                  color = "YELLOW";
                  clickCommand = "/register ";
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text =
                      "You are not registered yet. Click the button above or use '/register <password> <confirm>'. Time left: %1$s!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Periodic reminder shown in the action bar to registered but unauthenticated players in lobby/limbo.
            • Encourages login.
            • Default display: Action bar in GREEN
            • Placeholders:
              • %1$s - Time Left for Timeout!""")
  public ColTemplate promptUserLoginCommandReminderInterval =
      new ColTemplate() {
        {
          message =
              new Message() {
                {
                  text = "Click here to login";
                  color = "YELLOW";
                  clickCommand = "/login ";
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text =
                      "You need to authenticate to play. Click the button above or use '/login <password>'. Time left: %1$s!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Welcome message displayed when a player enters the lobby/limbo area.
            • Default display: Title in GREEN with subtitle and action bar""")
  public ColTemplate promptUserWelcomeLobbyUser =
      new ColTemplate() {
        {
          title =
              new Title() {
                {
                  text = "Welcome to the Server!";
                  color = "GREEN";
                  subtitle =
                      new Template() {
                        {
                          text =
                              "Please authenticate to play. Click the chat button above, or type /login or /register.";
                          color = "GREEN";
                        }
                      };
                }
              };
          actionBar =
              new ActionBar() {
                {
                  text = "Authenticate with /login or /register to play!";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Error message shown when a command is used with missing required arguments.
            • Default display: Action bar in RED
            • Placeholders:
              • %1$s - Missing parameter name
              • %2$s - Command name""")
  public ColTemplate promptMissingParameter =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "You are missing '%1$s' parameter in '%2$s' command!";
                  color = "RED";
                }
              };
        }
      };

  // ==================== Kick Templates ====================

  @Comment(
      """
            Kick reason: A proxy or VPN connection was detected and blocked.
            • Displayed on the disconnect screen.
            • Delay: 0 seconds""")
  public KickTemplate promptUserProxyNotAllowed =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Proxy connections are not allowed on the server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player logged in from a foreign country that differs from their
            previous login country.
            • Only used when session.intelligence.blockOnNewCountry is enabled.
            • Previously this path reused the different-IP message, which was misleading.
            • Delay: 0 seconds""")
  public KickTemplate promptUserNewCountryLoginNotAllowed =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Login from a different country is not allowed!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player's data has been deleted from the server/database.
            • Request based interaction with User!.
            • Placeholders:
               • %1$s - Data Source (deleted from!)
            • Delay: 0 seconds""")
  public KickTemplate promptUserDataDeleted =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your Data has been deleted! From the %1$s!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Bedrock/Floodgate players are not permitted on this Java server.
            • Delay: 0 seconds""")
  public KickTemplate promptUserBedrockPlayersNotAllowed =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Bedrock Players are not allowed in the Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Confirmation message shown after a player has been successfully unregistered.
            • Default display: Action bar in GREEN""")
  public KickTemplate promptUserUnRegisteredSuccessfully =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "You have been unregistered successfully!";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player rejoined too quickly after a previous kick (anti-spam protection).
            • Placeholders:
              • %1$s - Remaining cooldown time
            • Delay: 0 seconds""")
  public KickTemplate promptUserCooldownAfterKickNotExpired =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "You cannot login until the %1$s cooldown expires!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Maximum number of players allowed in lobby/limbo has been reached.
            • Delay: 0 seconds""")
  public KickTemplate promptUserMaxLobbyUsersReached =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "The Queue is full. Maximum number of lobby users reached!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player must rejoin after successful registration to log in.
            • Delay: 5 seconds""")
  public KickTemplate promptUserReJoinAfterRegister =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "You must re-join the server and login with your credentials!";
                  color = "GREEN";
                  delaySec = 5;
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player session expired due to inactivity timeout.
            • Delay: 5 seconds""")
  public KickTemplate promptUserSessionExpired =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your session has expired. Please re-login to the server!";
                  color = "WHITE";
                  delaySec = 5;
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player logged out via /account logout (or was logged out by an admin).
            • Rejoin puts the player back into the lobby to re-authenticate.
            • Delay: 5 seconds""")
  public KickTemplate promptUserLogoutComplete =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text =
                      "You have been logged out! Re-join the server and login with your credentials!";
                  color = "GREEN";
                  delaySec = 5;
                }
              };
        }
      };

  @Comment(
      """
            Warning shown after each lobby restriction violation: how many violations remain
            before the player is kicked.
            • Placeholders:
              • %1$d - Remaining violations before the kick""")
  public ColTemplate promptUserViolationRemaining =
      new ColTemplate() {
        {
          actionBar =
              new ActionBar() {
                {
                  text = "Warning: %1$d more violation(s) until you are kicked!";
                  color = "GOLD";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player exceeded the configured violation limit in the lobby.
            • Delay: 0 seconds""")
  public KickTemplate promptUserViolationsExceeded =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "You have been kicked for repeated violations in the lobby!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Authentication timeout expired (player took too long to /register OR /login).
            • Placeholders:
              • %1$s - Session duration
            • Delay: 5 seconds""")
  public KickTemplate promptUserAuthenticationExpiredTimeout =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Authentication session has been expired after %1$s!";
                  color = "RED";
                  delaySec = 5;
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player account data could not be loaded or found.
            • Delay: 0 seconds""")
  public KickTemplate promptUserNotFoundData =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your data could not be found. Please re-login to the server.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Targeted player's data could not be found (admin command feedback shown as kick message).
            • Placeholders:
              • %1$s - Username | UUID (Unique ID)
            • Delay: 0 seconds""")
  public KickTemplate promptAdminUserNotFound =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text =
                      "User %1$s's data could not be found. Please tell them to register to the server.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player exceeded the maximum allowed login attempts.
            • Places player back into lobby/limbo.
            • Placeholders:
              • %1$d - Maximum allowed attempts
              • %2$s - Cooldown duration
            • Delay: 0 seconds""")
  public KickTemplate promptUserExceededLoginAttempts =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text =
                      "You have exceeded the maximum login attempts (%1$d). Please re-join the server after %2$s.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: the account is banned network-wide (/authcore network-ban, Redis).
            • Delay: 0 seconds""")
  public KickTemplate promptUserNetworkBanned =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "You are banned from this network.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Player was forcibly kicked by an administrator (session destroyed).
            • Delay: 0 seconds""")
  public KickTemplate promptUserKickedByAdmin =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your session has been destroyed by an Admin!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Another client logged in with the same account (concurrent login/session detected).
            • Delay: 0 seconds""")
  public KickTemplate promptUserAnotherAccountSession =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Account with your username is already logged in the Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason: Another client registering with the same account (concurrent register detected).
            • Delay: 0 seconds""")
  public KickTemplate promptUserAnotherAccountIsRegistering =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Account with your username is already registering in the Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to admin as feedback): Targeted player's account has been deleted.
            • Placeholders:
              • %1$s - Username
            • Delay: 0 seconds""")
  public KickTemplate promptAdminUserDataDeleted =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "User '%1$s' account has been deleted from the Database & Server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): User switched their own account to automatic login.
            • Tells the player they will be signed in automatically on the next join.
            • Delay: 0 seconds""")
  public KickTemplate promptUserModeSetToOnline =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your account is now set to automatic login! You will be signed in automatically on your next join.";
                  color = "GREEN";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): User switched their own account to password login.
            • Tells the player they must register a password on the next join (shown when the
              account has NO stored password yet, e.g. an auto-login online-mode account).
            • Delay: 0 seconds""")
  public KickTemplate promptUserModeSetToOffline =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your account now uses a password to log in. Please register with /register <password> when you rejoin.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): User switched their own account to password login.
            • Tells the player to log in with their existing password on the next join (shown
              when the account already has a stored password).
            • Delay: 0 seconds""")
  public KickTemplate promptUserModeSetToOfflineLogin =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "Your account now uses a password to log in. Use /login <password> when you rejoin.";
                  color = "YELLOW";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): UUID of the Online-Mode user is different from the database!.
            • Delay: 0 seconds""")
  public KickTemplate promptUserPremiumDifferentUUID =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text =
                      "Your Authentication Token is invalid! Player with the same name is already present in the server!";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): offline (cracked) players are not allowed on this server.
            • Shown when session.offline-players is disable and the server did
              not verify the player as a genuine premium (Mojang) account.
            • Delay: 0 seconds""")
  public KickTemplate promptUserOfflinePlayersNotAllowed =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text = "This server only allows verified online-mode accounts. Please join with a genuine Minecraft account.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Kick reason (shown to user as feedback): the name belongs to a premium (online-mode)
            account on an offline-mode server, but this session was not verified with Mojang.
            • Shown instead of the register prompt, so nobody else can register a password onto a
              premium player's account (and take over their inventory).
            • Also shown when Mojang's session servers are unreachable.
            • Delay: 0 seconds""")
  public KickTemplate promptUserPremiumSessionUnverified =
      new KickTemplate() {
        {
          logout =
              new LogoutTemplate() {
                {
                  text =
                      "This name belongs to a premium Minecraft account, but your session could not be verified with Mojang. Join with the official account, or try again in a moment.";
                  color = "RED";
                }
              };
        }
      };

  @Comment(
      """
            Help screen for players in the login lobby (Minecraft 1.21.6+).
            • Turn it or its parts off in lobby.conf: help-dialog""")
  public HelpDialog promptUserHelpDialog = new HelpDialog();

  // ==================== Inner Classes ====================

  /** Text of the lobby help screen. Its on/off switches are in lobby.conf (help-dialog). */
  @ConfigSerializable
  public static class HelpDialog {

    @Comment("Title for registered players.")
    public String loginTitle =
        "AuthCore • Sign in";

    @Comment("Title for new players.")
    public String registerTitle =
        "AuthCore • Create an account";

    @Comment("Main text.")
    public String text =
        "Close this screen and follow the account prompt in chat. Never send a password as a chat message. Commands may be saved.";

    @Comment("Time limit line. %1$s = the time.")
    public String timeLimit =
        "Time limit from entry: %1$s";

    @Comment("Password rules button.")
    public String rulesButton =
        "Password rules";

    @Comment("First line of the password rules.")
    public String rulesText =
        "Choose a unique, nonblank password.";

    @Comment("Rule label: the allowed range is added after it.")
    public String ruleLength =
        "Length";

    @Comment("Rule label.")
    public String ruleUppercase =
        "Uppercase (A-Z)";

    @Comment("Rule label.")
    public String ruleLowercase =
        "Lowercase (a-z)";

    @Comment("Rule label.")
    public String ruleDigits =
        "Digits";

    @Comment("Privacy tips button.")
    public String privacyButton =
        "Privacy tips";

    @Comment("Privacy tips text.")
    public String privacyText =
        "Check the server address before signing in. Use a unique password for this server. Never share your password, verification codes or recovery codes with staff. Commands may be saved in client history or server logs.";

    @Comment(
        """
                Your own extra button, for example "Server rules".
                • Shown only when both custom-button and custom-text are filled in.
                • Use \\n for a new line.""")
    public String customButton = "";

    @Comment("Text shown by your own extra button.")
    public String customText = "";
  }

  @ConfigSerializable
  public static class KickTemplate extends ColTemplate {

    @Comment(
        """
                Message displayed on the player's disconnect/kick screen.
                • Uses LogoutTemplate (plain text only, no title or action bar).
                • delaySec controls how long the message is shown before full disconnect.""")
    public LogoutTemplate logout = new LogoutTemplate();
  }

  @ConfigSerializable
  public static class ColTemplate {

    @Comment(
        """
                Standard chat message sent to the player.
                • Appears in the regular chat window.
                • Supports a delay (in seconds) before sending.""")
    public Message message = new Message();

    @Comment(
        """
                Large centered title message.
                • Can include a subtitle and custom fade timings.""")
    public Title title = new Title();

    @Comment(
        """
                Small message displayed above the hotbar (action bar).
                • Ideal for quick, unobtrusive notifications.""")
    public ActionBar actionBar = new ActionBar();
  }

  @ConfigSerializable
  public static class Message extends Template {

    @Comment(
        """
                Delay in seconds before sending the chat message.
                • Default: 0 (immediate)""")
    public int delay = 0;

    @Comment(
        """
                Makes the chat message a clickable "button" that runs a command when clicked.
                • Commands WITHOUT spaces run directly (RUN_COMMAND): e.g. "/discord link".
                • Commands WITH arguments fill the chat input instead (SUGGEST_COMMAND):
                  e.g. "/login " - the player just types the password and presses Enter.
                • Leave empty (default) for a plain non-clickable message.
                • Fallback: on versions/loaders without the click API the message still
                  renders as plain text.""")
    public String clickCommand = "";
  }

  @ConfigSerializable
  public static class Title extends Template {

    @Comment("Optional subtitle shown below the main title.")
    public Template subtitle =
        new Template() {
          {
            this.bold = false;
          }
        };

    @Comment(
        """
                Delay in seconds before the title appears.
                • Default: 0 (immediate)""")
    public int delay = 0;

    @Comment(
        """
                Fade-in duration in seconds.
                • Default: 1 second""")
    public int fadeInSec = 1;

    @Comment(
        """
                Duration the title remains fully visible in seconds.
                • Default: 3 seconds""")
    public int staySec = 3;

    @Comment(
        """
                Fade-out duration in seconds.
                • Default: 1 second""")
    public int fadeOutSec = 1;
  }

  @ConfigSerializable
  public static class ActionBar extends Template {

    @Comment(
        """
                Delay in seconds before showing the action bar message.
                • Default: 0 (immediate)""")
    public int delay = 0;
  }

  @ConfigSerializable
  public static class LogoutTemplate extends Template {

    @Comment(
        """
                Delay in seconds before the client is fully disconnected after displaying the kick message.
                • Allows the player time to read the reason.
                • Default: 0 (immediate disconnect)""")
    public int delaySec = 0;
  }

  @ConfigSerializable
  public static class Template {

    @Comment(
        """
                The text content to display.
                • Example: 'Welcome to the Server!'""")
    public String text = "";

    @Comment(
        """
                Font resources to apply (in order of preference).
                • First available font will be used.
                • Default: ["minecraft", "default"]""")
    public String[] font = new String[] {"minecraft", "default"};

    @Comment(
        """
                Text color.
                • Accepts Minecraft color names (RED, GREEN, etc.) or hex codes (#RRGGBB).
                • Default: GREEN""")
    public String color = "GREEN";

    @Comment(
        """
                Strength of the drop shadow behind the text.
                • Higher values produce a stronger shadow.
                • Default: 10""")
    public int shadowStrength = 10;

    @Comment(
        """
                Whether to render a drop shadow behind the text.
                • Default: true""")
    public boolean shadow = true;

    @Comment("Apply bold styling. Default: false")
    public boolean bold = true;

    @Comment("Apply italic styling. Default: false")
    public boolean italic = false;

    @Comment("Apply underline styling. Default: false")
    public boolean underline = false;

    @Comment("Apply strikethrough styling. Default: false")
    public boolean strikethrough = false;

    @Comment("Apply obfuscated (randomly changing characters) effect. Default: false")
    public boolean obfuscate = false;
  }
}

<!-- markdownlint-disable -->
<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:8b5cf6,50:ec4899,100:f97316&height=220&section=header&text=AuthCore&fontSize=52&fontColor=ffffff&fontAlignY=34&desc=The%20Fortress%20Framework%20for%20Minecraft%20Servers%20%C2%B7%20Fabric%20%C2%B7%20Forge%20%C2%B7%20NeoForge&descSize=18&descAlignY=55&animation=twinkling" width="100%" alt="AuthCore Banner"/>

[![Typing SVG](https://readme-typing-svg.demolab.com?font=Fira+Code&weight=600&size=20&pause=1200&color=8B5CF6&center=true&vCenter=true&width=800&lines=The+Fortress+Framework+for+Minecraft+Servers+%F0%9F%8F%B0;One+Codebase+for+Minecraft+1.16+%E2%86%92+26.3;Fabric+%C2%B7+Forge+%C2%B7+NeoForge+%C2%B7+BungeeCord+%C2%B7+Velocity;By+PotenFYR+Studios)](https://github.com/PotenFYR-Studios/AuthCore)

<p align="center">
  <a href="https://potenfyr.in"><img src="https://img.shields.io/badge/Website-potenfyr.in-8b5cf6?style=for-the-badge&logo=googlechrome&logoColor=white&labelColor=1c1e26" alt="Website" /></a>
  <a href="https://docs.potenfyr.in/repo/authcore"><img src="https://img.shields.io/badge/Docs-docs.potenfyr.in-8b5cf6?style=for-the-badge&logo=gitbook&logoColor=white&labelColor=1c1e26" alt="Documentation" /></a>
  <a href="https://discord.com/invite/zUaN2FPBec"><img src="https://img.shields.io/badge/Discord-Join%20us-5865F2?style=for-the-badge&logo=discord&logoColor=white&labelColor=1c1e26" alt="Discord" /></a>
  <a href="https://modrinth.com/mod/authCore"><img src="https://img.shields.io/badge/Modrinth-authCore-1bd96a?style=for-the-badge&logo=modrinth&logoColor=white&labelColor=1c1e26" alt="Modrinth" /></a>
  <a href="mailto:support@potenfyr.in"><img src="https://img.shields.io/badge/Email-support%40potenfyr.in-f97316?style=for-the-badge&logo=gmail&logoColor=white&labelColor=1c1e26" alt="Email" /></a>
  <a href="https://github.com/PotenFYR-Studios/AuthCore"><img src="https://komarev.com/ghpvc/?username=PotenFYR-Studios-AuthCore&color=ec4899&style=for-the-badge&label=VIEW&labelColor=1c1e26" alt="View" /></a>
</p>

[![Release](https://img.shields.io/github/v/release/PotenFYR-Studios/AuthCore?style=flat-square&display_name=release&labelColor=1c1e26&color=2ea043)](https://github.com/PotenFYR-Studios/AuthCore/releases/latest)
[![CI Build](https://img.shields.io/github/actions/workflow/status/PotenFYR-Studios/AuthCore/ci.yml?style=flat-square&labelColor=1c1e26&color=2ea043)](https://github.com/PotenFYR-Studios/AuthCore/actions/workflows/ci.yml)
[![Minecraft Versions](https://img.shields.io/badge/Minecraft-1.16.0%20%E2%86%92%2026.3-5865F2?style=flat-square&logo=minecraft&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-which-jar-do-i-need)
[![Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge%20%7C%20Velocity-f97316?style=flat-square&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-multi-version--multi-loader-compatibility)
[![Java](https://img.shields.io/badge/Java-17%20%7C%2021%20%7C%2025-b07219?style=flat-square&logo=openjdk&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-building-from-source)
[![Security Tests](https://img.shields.io/badge/Security%20Suite-357%20Checks%20Passed-2ea043?style=flat-square&logo=shield&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-security-testing)
[![License: Apache-2.0 + Commons Clause](https://img.shields.io/badge/License-Apache--2.0%20%2B%20Commons%20Clause-8b5cf6?style=flat-square&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore/blob/master/LICENSE)

<p align="center">
  <b>The Fortress Framework for Minecraft Servers. One unified codebase for 1.16.0 → 26.3 on Fabric, Forge, and NeoForge.</b><br>
  Server-side Minecraft authentication that works in both online-mode and offline-mode (cracked) environments, hardened against bypasses, race-condition-free under burst load, and engineered to hold <b>500k+ registered accounts</b> and thousands of concurrent players with flat, spike-free resource usage.
</p>

<p align="center">
  <a href="#-quick-start-in-5-minutes">Quick Start</a> •
  <a href="#-what-is-authcore">What Is AuthCore?</a> •
  <a href="#-which-jar-do-i-need">Jar Matrix</a> •
  <a href="#%EF%B8%8F-commands">Commands</a> •
  <a href="#%EF%B8%8F-configuration">Configuration</a> •
  <a href="#%EF%B8%8F-detection-bypass-resistance">Security Model</a> •
  <a href="#-documentation">Docs</a> •
  <a href="#-community--contributing">Community</a>
</p>

---

</div>

## 📑 Contents

<details open>
<summary><b>Click to expand / collapse contents</b></summary>

- [What Is AuthCore?](#-what-is-authcore)
- [✨ What's New in 1.0.3](#-whats-new-in-103)
- [🚀 Quick Start in 5 Minutes](#-quick-start-in-5-minutes)
- [📦 Which Jar Do I Need?](#-which-jar-do-i-need)
- [🔐 Player Sign-In & Privacy](#-player-sign-in--privacy)
- [🧩 Architecture & Authentication Lifecycle](#-architecture--authentication-lifecycle)
- [🛡️ 7-Layer Detection Bypass Resistance](#%EF%B8%8F-detection-bypass-resistance)
- [🛠️ Commands Reference](#%EF%B8%8F-commands)
- [⚙️ Split Configuration Architecture](#%EF%B8%8F-configuration)
- [🚦 Complete Feature Setup Matrix](#-feature-setup-at-a-glance)
- [🌍 Multi-Language Localization](#-languages)
- [🔁 Proxy & Network Integration (Velocity / BungeeCord)](#-proxy--network-velocity--bungeecord)
- [⚡ Performance & Resource Tuning](#-performance)
- [🔮 Multi-Version & Multi-Loader Compatibility](#-multi-version--multi-loader-compatibility)
- [🧑‍💻 Building From Source](#-building-from-source)
- [🧪 Security Testing](#-security-testing)
- [🐳 Docker Verification (Host Tests)](#-docker-verification-host-tests)
- [📚 Comprehensive Documentation Portal](#-documentation)
- [❓ Frequently Asked Questions (FAQ)](#-faq)
- [🗺️ Roadmap & Shipped Milestones](#%EF%B8%8F-roadmap)
- [🤝 Community & Contributing](#-community--contributing)
- [📜 License](#-license)

</details>

---

## 🔎 What Is AuthCore?

**AuthCore is a universal, server-side authentication and security framework for Minecraft servers.** It solves the problem every server operator eventually faces: Minecraft's account system alone cannot protect your server. Offline-mode servers have no password protection at all, mixed communities of premium and cracked players are hard to serve safely, and bot farms, credential stuffing, and session hijacking are constant threats on both modes.

AuthCore answers with one framework that:

- **Authenticates players** with `/register` and `/login`, per-account passwords, TOTP 2FA, and email recovery, or automatically verifies premium accounts against Mojang session servers so legitimate players never type a password.
- **Runs in both online-mode and offline-mode** (`allow-offline-players`): on an online-mode server, verified premium players auto-login while offline/cracked players authenticate with passwords; on offline-mode servers everyone gets full password protection.
- **Defends the join path** with a 7-layer detection stack, risk-score captchas, brute-force lockouts, rate limits, honeypots, and CIDR IP rules.
- **Scales**: O(1) UUID-keyed lookups, bounded caches, zero per-tick work, and no database queries on hot paths keep memory and CPU flat during join storms.

Each released jar is dual-role: a native **Fabric / Forge / NeoForge** server mod *and* a **BungeeCord / Velocity** proxy plugin, with network-wide SSO over Redis. Players never install anything: AuthCore is 100% server-side.

---

## ✨ What's New in 1.0.3

| Area | Change |
|:---|:---|
| **Lobby help dialog** | On by default. On Minecraft 1.21.6+, unauthenticated players get a help screen with the server's password rules, privacy tips and their time limit. See [Player Sign-In & Privacy](#-player-sign-in--privacy) |
| **Forge 1.18 → 26.3** | Three new Forge jars cover 1.20.2 – 1.20.4, 1.20.6 – 1.21.11 and 26.1 – 26.3 |
| **Premium on offline-mode servers** | Verified premium players skip the lobby and keep their real skin. Real Mojang UUIDs are opt-in |
| **Stricter premium protection** | On offline-mode servers, a premium account without a password can only be joined by its verified owner, even while verification is unavailable |
| **Stricter proxy sessions** | Malformed login messages and Redis session records never count as a login |
| **Private logs** | Email addresses are kept out of the security log and mail failure messages |
| **Safer lobby exit** | Players return to their exact saved position, and leaving the lobby no longer kills them |
| **Minecraft 26.4.1** | Experimental build targets, not part of the release. The 26.1 – 26.3 jars do not load on 26.4 or later |

> [!IMPORTANT]
> 1.0.3 is updated in place, so an older 1.0.3 jar may be missing some of these changes. Download it again and compare it with `SHA256SUMS` on the [release page](https://github.com/PotenFYR-Studios/AuthCore/releases/latest). Upgrade steps and the full list are in the [changelog](changelogs/changelog.md).

---

## 🚀 Quick Start in 5 Minutes

```mermaid
graph LR
    A[Pick Range Jar] --> B[Drop into mods/ or plugins/]
    B --> C[Start Server]
    C --> D[Auto-Generated Config & DB]
    D --> E[Players Join & Authenticate]
```

1. **Pick the Right Jar**: Select the jar matching your server loader and Minecraft version from the [Jar Matrix](#-which-jar-do-i-need) via [Modrinth](https://modrinth.com/mod/authCore) or [GitHub Releases](https://github.com/PotenFYR-Studios/AuthCore/releases).
2. **Install**: Drop the jar file directly into your server's `mods/` directory (or your proxy's `plugins/` directory).
3. **Start the Server**: AuthCore boots out of the box with zero required configuration. An embedded SQLite database (`authCore-db.sqlite`) is automatically provisioned under `config/authcore/database/`.
4. **First Join Experience**:
   - **Premium Players**: Verified asynchronously against Mojang session servers with background retry resilience. Auto-logged in without requiring passwords.
   - **Cracked / Offline Players**: Anchored inside the secure limbo lobby, prompted with interactive chat buttons or commands: `/register <password> <confirm>` or `/login <password>`.
5. **Administer**: Run `/authcore validate` to dry-run configuration integrity. For remote administration, enable the optional web panel (disabled by default) and reach it at `http://127.0.0.1:25570` with your access token.

> [!NOTE]
> New to AuthCore? Check out the full [Server Admin Guide](https://docs.potenfyr.in/repo/authcore/guide) for visual step-by-step walkthroughs, permission setups, and proxy topologies.

---

## 📦 Which Jar Do I Need?

Each compiled jar performs **both roles**: a native server mod (Fabric, Forge, or NeoForge) and a BungeeCord/Velocity proxy plugin (automatically detected upon startup). Select the jar corresponding to your Minecraft version range and loader:

| Jar Artifact | Minecraft Versions | Loader | Target Java | Era & Architecture |
|:---|:---|:---:|:---:|:---|
| `authcore-1.16-1.18-fabric-<v>.jar` | **1.16.0 – 1.18.2** | Fabric | 17 | Intermediary mappings era |
| `authcore-1.16-1.18-forge-<v>.jar` | **1.18 – 1.18.2** | Forge | 17 | SRG mappings era (see the Forge note below for 1.16 / 1.17) |
| `authcore-1.19-1.20-fabric-<v>.jar` | **1.19.0 – 1.20.1** | Fabric | 17 | Intermediary mappings era |
| `authcore-1.19-1.20-forge-<v>.jar` | **1.19.0 – 1.20.1** | Forge (also NeoForge 1.20.1) | 17 | SRG mappings era - the big-modpack versions |
| `authcore-1.20.2-1.20.4-forge-<v>.jar` | **1.20.2 – 1.20.4** | Forge | 17 | Last SRG-named Forge line |
| `authcore-1.20.2-1.21-fabric-<v>.jar` | **1.20.2 – 1.21.11** | Fabric | 21 | Intermediary mappings era |
| `authcore-1.20.6-1.21-forge-<v>.jar` | **1.20.6 – 1.21.11** | Forge | 21 | Mojang names at runtime (Forge has no 1.20.5 build) |
| `authcore-1.20.2-1.21-neoforge-<v>.jar` | **1.20.2 – 1.21.11** | NeoForge | 21 | Mojang names at runtime |
| `authcore-26.1-26.3-fabric-<v>.jar` | **26.1 – 26.3** | Fabric | 25 | Official Mojang names |
| `authcore-26.1-26.3-forge-<v>.jar` | **26.1 – 26.3** | Forge | 25 | Official Mojang names |
| `authcore-26.1-26.3-neoforge-<v>.jar` | **26.1 – 26.3** | NeoForge | 25 | Official Mojang names |

> [!NOTE]
> **Every loader, every version it exists on, from 1.16 up** - with two Forge exceptions that are limits of old Forge itself, not of AuthCore: **Forge 1.16.x** cannot start on Java 17 (AuthCore requires Java 17 or newer), and **Forge 1.17.x** has no jar-in-jar support, so AuthCore's bundled libraries cannot load there. Use the Fabric jar on 1.16 / 1.17. NeoForge begins at 1.20.1.

> [!WARNING]
> **Minecraft 26.4 and later:** no released jar supports it yet. Developers can [build the experimental 26.4.1 jars](#-building-from-source).

> [!TIP]
> **Why range jars?** Minecraft 26.0+ ships completely **unobfuscated code** and Fabric intermediary is deprecated for 26.x onwards (see [Fabric announcement](https://fabricmc.net/2025/10/31/obfuscation)). The Docker harness lists target endpoints. Loader availability alone does not verify AuthCore runtime compatibility.

---

## 🔐 Player Sign-In & Privacy

Players who still need to log in or register wait in the limbo lobby, where chat prompts show the exact command to use. On **Minecraft 1.21.6 and later**, AuthCore also opens a help screen. It is **on by default** for both new and returning players. To turn it off, set `lobby.help-dialog.enabled = false` in `lobby.conf`.

| Button | Shown to | What it shows |
|:---|:---|:---|
| **Password rules** | New players | The length and character rules currently set in `password-rules.conf` |
| **Privacy tips** | Everyone | How to sign in safely on this server |

In `lobby.conf`, use `for-new-players` and `for-returning-players` under `lobby.help-dialog` to choose who sees the screen. Set `show-password-rules`, `show-privacy-tips` or `show-time-limit` to `false` to hide individual items. Hiding the timer leaves the deadline unchanged.

Edit `prompt-user-help-dialog` in `messages-<lang>.conf` to change the wording. Keep `%1$s` in `time-limit` for the duration. To add a page, set both `custom-button` and `custom-text` in that section.

- **Time limit**: the screen shows how long the player has to authenticate. The limit comes from `lobby.timeout` and is longer for players with high ping. Reading the help does not pause it.
- **No passwords in the dialog**: it has no input fields and runs no commands. Minecraft's own text fields cannot hide a password as it is typed.
- **Closing it changes nothing**: Done and Escape return the player to the lobby, still unauthenticated.
- **Older versions**: players use the same chat prompts as before.

> [!TIP]
> Commands can stay in a player's client history, and other mods may log them. Ask players to use a unique password and never to type it as a normal chat message. If that is not acceptable, run the server in online mode with verified accounts only, so nobody needs a password command.

---

## 🧩 Architecture & Authentication Lifecycle

```mermaid
flowchart TD
    subgraph Connect["1. Handshake & Threat Interception"]
        Join([Player Joins Server]) --> DetectProxy["Detect Proxy & Forwarding\n(BungeeCord / Velocity legacy)"]
        DetectProxy --> Intercept["ClientGuard Inspection\nPacket Floods · Ghost Anomaly · Look Variance"]
        Intercept --> RateLimit{"Exceeds Rate Limits\nor Denied IP CIDR?"}
        RateLimit -->|Yes| KickDrop["Drop Connection / Honeypot Alert"]
        RateLimit -->|No| Limbo["Anchor Player in Limbo\nInert Inventory · Zero Drift · Throttled Teleport"]
    end

    subgraph AuthEval["2. Authentication & Verification"]
        Limbo --> CheckMode{"Server / Account Mode"}
        CheckMode -->|Premium Auto-Login| MojangCheck["Async Mojang Session Verification\n(Resilient to Mojang API Outages)"]
        MojangCheck -->|Verified| PassAuth["Bypass Password Auth"]
        CheckMode -->|Offline / Cracked| PromptAuth["Display Dynamic Title / Action Bar\nPrompt /register or /login"]
        PromptAuth --> CaptchaCheck{"Risk Score Triggered?"}
        CaptchaCheck -->|High Risk| TaskCaptcha["Enforce Action Captcha\n(Sneak / Jump / Head Turn)"]
        CaptchaCheck -->|Normal| CredentialCheck["Verify Hash (Argon2id/BCrypt/SCRAM)\nOr TOTP 2FA / Email OTP"]
        TaskCaptcha --> CredentialCheck
    end

    subgraph SessionBind["3. Session Binding & In-Game Release"]
        CredentialCheck -->|Success| PassAuth
        PassAuth --> SessionIssue["Issue Session Token & Redis SSO Broadcast"]
        SessionIssue --> RestoreState["Restore Player Position, Inventory & Capabilities"]
        RestoreState --> InGame([Full Game Access Granted])
    end
```

---

## 🛡️ Detection Bypass Resistance

AuthCore deploys a **7-layer defense-in-depth security stack** designed to make automated client bypasses, bot farm attacks, and credential stuffing attacks mathematically and practically infeasible:

| Layer | Mechanism | Threat Vectors Mitigated |
|:---:|:---|:---|
| **1. Session Binding** | Per-server random 32-byte companion attestation key rotated on reload | Companion spoofing, replay attacks, session token theft |
| **2. Packet Sequence Validation** | Strict `HELLO` → `SETTINGS` → `READY` login state machine | Headless clients skipping initialization packets, out-of-order exploits |
| **3. Behavioral Profiling** | ClientGuard risk engine: client brand anomalies, ghost clients, tab probing | Macro injection, automated scanners, packet flooders |
| **4. Look-Pattern Analysis** | Camera rotation delta variance (coefficient of variation profiling) | Bots with frozen pitch/yaw or robotic linear camera movement |
| **5. Login Timing Distribution** | IP-level login timestamp CV analysis (60s rolling window, ≥3 samples) | Synchronized botnets, scripted credential stuffing bursts |
| **6. Farm Fingerprinting** | Detection of ≥3 distinct usernames connecting from identical IP within 5s | Distributed proxy rotators, mass alt farm coordination |
| **7. Login Intelligence** | Device fingerprints, GeoIP country alerts, and strict 2FA attempt limits (5/min/IP) | Account takeovers, credential reuse, brute-force attacks |

### Architectural Security Guarantees
- **Fail-Closed Defaults**: Proxy authentication mandates Redis synchronization; an empty `trusted-proxies` list automatically turns off insecure proxy ingestion.
- **Cryptographic Independence**: No hardcoded keys exist in the binary; attestation secrets are dynamically generated with high-entropy CSPRNG on first boot.
- **State Integrity & Memory Protection**: All detection and IP tracking maps have enforced cardinality bounds and auto-cleanse on tick to thwart memory-exhaustion attacks.
- **No Single Point of Failure**: Each defense layer executes independently; even if an attacker bypasses client branding checks, packet timing and behavioral analysis remain active.

---

## 🛠️ Commands

### Player Commands

| Command | Syntax & Usage | Purpose |
|:---|:---|:---|
| `/register` | `/register <password> [<confirm>] [<2fa>]` | Create and bind a new player account with password rules enforcement |
| `/login` | `/login <password> [<2fa>]` | Authenticate the account and exit the limbo lobby |
| `/account` | `/account logout` · `set-password <new>` · `codes` | Manage active sessions, update password, or generate one-time recovery codes |
| `/account` | `/account email <address>` · `nickname <name>` | Configure password recovery email or set localized display nickname |
| `/account` | `/account set-mode online\|offline` | Toggle player's authentication mode between automatic Mojang login and password login |
| `/account` | `/account recover <email> [<code> <new-password>]` | Self-service password recovery via one-time SMTP email verification |
| `/account` | `/account unregister` | Permanently wipe account credentials (subject to server policies) |
| `/discord` | `/discord link` · `/discord unlink` | Generate Discord account link code to synchronize with DiscordSRV or panel |

### Admin Commands

> Access requires Minecraft OP level 3+, LuckPerms permission node, or server console execution. Every command's permission node and OP level is configurable in `commands.conf`.

| Command | Syntax & Usage | Purpose |
|:---|:---|:---|
| `/authcore reload` | `/authcore reload` | Hot-reload all split configuration blocks and locale files |
| `/authcore validate` | `/authcore validate` | Perform dry-run validation of configuration files and database connections |
| `/authcore compat` | `/authcore compat` | Generate system report: loader environment, config versions, DiscordSRV/InteractiveChat status |
| `/authcore import` | `/authcore import authme <file>` | Import legacy AuthMe SQLite database (non-destructive; legacy hashes auto-upgrade on login) |
| `/authcore whois` | `/authcore whois <player>` | Inspect detailed account state: UUID, registration date, IP, 2FA status, last mode |
| `/authcore history` | `/authcore history <player>` | Inspect player's recent 10 login attempts with calculated risk scores and GeoIP data |
| `/authcore list` | `/authcore list players` · `list online/offline-players` | Query database-backed player accounts with filtering |
| `/authcore destroy-session` | `/authcore destroy-session <player>` | Invalidate an active session across all network instances and kick the player |
| `/authcore set-password` | `/authcore set-password <player> <new>` *(alias: `resetpw`)* | Administratively reset a player's password |
| `/authcore set-mode` | `/authcore set-mode online\|offline <player>` | Override an account's authentication mode |
| `/authcore delete` | `/authcore delete player <player>` | Delete an account and purge records from the database |
| `/authcore set-spawn` | `/authcore set-spawn limbo <x> <y> <z>` | Set exact world coordinates for the unauthenticated limbo lobby |
| `/authcore backup` | `/authcore backup` · `export` | Trigger immediate database snapshot backup or export full JSON dump |
| `/authcore maintenance` | `/authcore maintenance on\|off` | Toggle maintenance mode to restrict server access to administrators |
| `/authcore map-image` | `map-image show\|clear <player>` · `map-image qr <player> <text>` · `map-image captcha <player>` · `map-image captcha-verify <player> <code>` | Give a player a map showing a rendered 128x128 image (test pattern, a generated QR code, or a captcha code) and take it back; cleanup is automatic on logout/crash. Enabled by default (`lobby.map-image`) |
| `/authcore simulate` | `/authcore simulate` | Run the built-in self-test / simulation suite inside the live server (21 checks: hashing, live DB, landing geometry, landing clearance, restore health clamp, session flow, proxy gate, SRG runtime, bounded caches, map rendering, map give/take lifecycle, map content/QR/captcha, crash-snapshot serialization). **Owner-only and disabled by default** (`commands.admin.simulate`) |

---

## ⚙️ Configuration

AuthCore generates all configuration files inside `config/authcore/`. The architecture utilizes **one file per configuration domain**, guaranteeing clean version control diffs and zero credential leakage into gameplay configs:

| Configuration File | Domain Scope | Primary Settings |
|:---|:---|:---|
| `settings.conf` | Root Settings | `language`, `debug-mode`, `logging`, `cache-max-users`, schema `version` |
| `session.conf` | Session & Security | Session TTLs, account locking, SSO, web panel, SMTP email, ClientGuard |
| `lobby.conf` | Limbo Lobby & Captcha | Limbo restrictions, timeouts, action captcha tuning, anti-vibration intervals |
| `password-rules.conf` | Password Rules | Minimum length, required character classes, hashing algorithm (Argon2id/BCrypt) |
| `commands.conf` | Command Permissions | Command LuckPerms permission nodes, aliases, and OP level overrides |
| `database.conf` | Database Storage | SQLite, MySQL, PostgreSQL, and Redis connection strings & pool sizing |
| `ip-rules.conf` | CIDR IP Rules | One `allow`/`deny` rule per line - exact IPv4/IPv6 addresses or CIDR ranges (first match wins) |
| `messages-<lang>.conf` | Localization | UI messages, titles, action bars, chat text (English is built in) |

### Example Configuration Snippet

```hocon
# settings.conf
language = "en"              # en | zh | es | de | fr | pt | ru
cache-max-users = 20000      # Bounded LRU cache size

# session.conf
session {
    # Server online/offline mode is automatically detected from server.properties!
    timeout-ms = 3600000     # Active session validity (60 minutes)

    account-lock {
        enabled = true
        max-failed-logins = 8
        lock-duration-ms = 600000
    }

    security {
        webhook-url = "https://discord.com/api/webhooks/..." # Discord security alerts
    }

    proxy-support {
        enabled = false       # Enable when placed behind Velocity or BungeeCord
        protocol = "auto"     # "auto" / "bungeecord" = legacy forwarding; "velocity" = modern (handled by FabricProxy-Lite / Proxy-Compatible-Forge)
        trusted-proxies = ["10.0.0.5"] # Only these sources may claim a forwarded IP (empty = reject all)
    }

    web-panel {
        enabled = false       # REST administration dashboard (token mandatory)
        host = "127.0.0.1"
        port = 25570          # HTTPS (optional, self-signed) on 25571
        token = "CHANGE_ME"   # Generate via: openssl rand -hex 16
    }

    email {
        enabled = false       # SMTP recovery codes and login alerts
        host = "smtp.gmail.com"
        port = 587
        username = "admin@example.com"
        password = "app-password"
        from = "AuthCore Security <admin@example.com>"
    }
}

# lobby.conf
lobby {
    help-dialog {
        enabled = true
        for-new-players = true
        for-returning-players = true
        show-password-rules = true
        show-privacy-tips = true
        show-time-limit = true
    }
    movement-correction-radius = 1.5      # Distance before non-jittery snap-back
    movement-correction-interval-ms = 600 # Minimum time between position corrections
}
```

Explore all ~180 parameters with defaults and use-cases in the [Configuration Reference](https://docs.potenfyr.in/repo/authcore/config).

---

## 🚦 Feature Setup at a Glance

All features in AuthCore are **modular and optional**. Zero setup is required for basic SQLite usage. Activate only what your network demands:

| Feature | Configuration Block | Rationale & Protection | Quick Setup Command / Key |
|:---|:---|:---|:---|
| **Human Action Captcha** | `lobby.captcha` | Eliminates 99% of login bots by assigning physical tasks (sneak/jump/look) to suspicious joins | `lobby { captcha { enabled = true } }` |
| **2FA / MFA (TOTP & Email)** | `session.authentication` | Shields high-value staff and player accounts from stolen/leaked passwords | `session { authentication { allow-totp-support = true } }` |
| **Account Lock & Brute-Force** | `session.account-lock` | Halts dictionary attacks by temporarily locking accounts after repeated bad passwords | `session { account-lock { enabled = true } }` |
| **Persistent Sessions** | `session.enable-sessions` | Enhances player UX by remembering verified logins on reconnect from the same IP | `session { enable-sessions = true }` |
| **ClientGuard Risk Engine** | `session.client-guard` | Detects macro injection, ghost clients, and packet floods using 0-100 risk scores | `session { client-guard { enabled = true } }` |
| **AuthIntelligence** | `session.auth-intelligence` | Identifies credential stuffing bursts, multi-account bot farms, and IP rotation | `session { auth-intelligence { ... } }` |
| **Lobby Help Dialog** (1.21.6+) | On by default | Shows password rules, privacy tips and the time limit to players who still need to log in or register | `lobby.conf` under `lobby.help-dialog` and `messages-<lang>.conf` under `prompt-user-help-dialog` |
| **Network Rate Limits** | `session.rate-limit` | Absorbs connection and login floods per IP address without crashing the main thread | `session { rate-limit { enabled = true } }` |
| **CIDR IP Rules** | `ip-rules.conf` | Explicitly whitelist or blacklist IPv4/IPv6 addresses and CIDR ranges (e.g. VPN/hosting ranges); any `allow` line switches to whitelist mode | `deny 45.155.0.0/16` · `deny 2001:db8::/32` |
| **Network-Wide SSO** | `session.sso` + Redis | Single sign-on across multi-server proxy networks; authenticate once, play anywhere | `database { redis { enabled = true } }` + `sso { enabled = true }` |
| **Web Administration Panel** | `session.web-panel` | Secure token-authenticated browser interface and REST API for remote management | `session { web-panel { enabled = true; token = "..." } }` |
| **Honeypot Scanner Trap** | `session.honeypot` | Listens on a dummy port, automatically trapping and blocking malicious network scanners | `session { honeypot { enabled = true; port = 25599 } }` |
| **Hybrid Auto-Login** | `session.authentication` | Automatically logs in verified Mojang accounts while allowing cracked clients | `session { authentication { premium-auto-login = true } }` |
| **Premium Skins (offline servers)** | `session.authentication` | Verified premium players get their real Mojang skin on offline-mode servers; the offline UUID and all player data stay untouched | `session { authentication { premium-skins = true } }` |
| **Premium Real UUID (offline servers)** | `session.authentication` | Opt-in: verified premium players join with their real Mojang UUID. Vanilla player data is moved once with `.authcore-bak` backups; data other mods store per UUID is not migrated - read the changelog notes first | `session { authentication { premium-real-uuid = false } }` |
| **Proxy Forwarding** | `session.proxy-support` | Unpacks the real client IP from BungeeCord / Velocity-legacy forwarding payloads, with trusted-source validation | `session { proxy-support { enabled = true; protocol = "auto"; trusted-proxies = ["10.0.0.5"] } }` |
| **Maintenance Mode** | `session.maintenance` | Restricts player access to administrators during database upgrades or server updates | `/authcore maintenance on` |
| **Automatic Whitelist** | `session.auto-whitelist` | Automatically whitelists players on the native vanilla whitelist once registered | `session { auto-whitelist { enabled = true } }` |
| **Shadow-Ban** | `session.shadow-ban` | Silently isolates malicious actors without alerting them to detection | `session { shadow-ban { enabled = true } }` |
| **Automated Backups** | `session.backup` | Periodically captures atomic backups of user credentials and database tables | `session { backup { interval-hours = 24; keep = 10 } }` |
| **Discord Linking** | `session.discord-link` | Associates Minecraft profiles with Discord IDs for community role verification | `session { discord-link { enabled = true } }` |
| **Webhooks & Email Alerts** | `session.security` | Transmits real-time security alerts to Discord channels or admin inboxes | `session { security { webhook-url = "https://..." } }` |

---

## 🌍 Languages

AuthCore ships with **7 languages**: English is built in, plus 6 bundled community translations. The active language is controlled via `language = "en"` in `settings.conf`:

| Code | Language | Code | Language |
|:---:|:---|:---:|:---|
| `en` | English *(built in)* | `de` | Deutsch (German) |
| `zh` | 简体中文 (Simplified Chinese) | `fr` | Français (French) |
| `es` | Español (Spanish) | `pt` | Português (Portuguese) |
| `ru` | Русский (Russian) | | |

> [!TIP]
> **Custom Locales**: Place a custom `messages-<lang>.conf` file into `config/authcore/`. AuthCore automatically loads your strings and logs any missing keys against the English fallback template.

---

## 🔁 Proxy & Network (Velocity / BungeeCord)

AuthCore natively supports Minecraft proxy architectures, whether deployed as a backend mod or directly on the proxy:

- **Universal IP Forwarding**: Automatically parses BungeeCord and Velocity-legacy (`ip\0uuid\0properties`) handshake payloads. The authentic remote IP address is immediately applied to GeoIP lookup, session validation, rate limiting, and login intelligence. Forwarded data is only accepted from an address in `trusted-proxies` (an empty list rejects every forwarded claim), because the handshake address is client-controlled.
- **Velocity Modern Forwarding**: not performed by AuthCore - pair it with FabricProxy-Lite (Fabric) or Proxy-Compatible-Forge (Forge/NeoForge), or use Velocity legacy (bungeecord) forwarding, which AuthCore reads natively. Setting `protocol = "velocity"` logs one startup notice so the gap is visible.
- **Cross-Mod Interop Channel (`authcore:auth`)**: Emits `AUTH_CHANGED|<uuid>|<username>|<1|0>` network packets on every 1.16-26.x loader, allowing AuthCore to run alongside foreign backend auth plugins.
- **Proxy Session Bridge (BungeeCord + Velocity)**: The bundled proxy plugin registers `authcore:auth` and `bungeecord:main` (subchannel `AuthCore`), consumes client-sent messages on them so they can never be spoofed or forwarded, and only accepts a well-formed `AUTH_CHANGED` with a canonical UUID.
- **Redis SSO Hub-to-Game Transfers**: Players authenticated in hub/limbo servers maintain session validity when transferred across backend game nodes without being re-prompted for passwords.
- **Fail-Closed Proxy Enforcement**: Direct connections bypassing the proxy are rejected outright when proxy support is active.
- **Blocking Unauthenticated Transfers**: Off by default. Turn it on in `authcore-proxy.properties`, in the proxy plugin's data folder:

```properties
# Players must log in before switching servers
block-unauthenticated=true
# Default: refuse when no session can be confirmed
fail-closed=true
# The proxy's name for the backend where players log in
auth-server=lobby
```

> [!NOTE]
> **Custom Redis writers:** the proxy only accepts session records in AuthCore's own format, `<8 hex digits of the server ID>:<player name>`, for example `deadbeef:Steve`. Anything else counts as not logged in.

---

## ⚡ Performance

Engineered from inception to scale to **500,000+ registered accounts** and **thousands of concurrent logins** without thread contention or memory spikes:

- **O(1) Lockless User Resolvers**: Hot path events (packet interception, movement checks, inventory clicks, and chat events) resolve the player in O(1) time through a UUID-keyed `ConcurrentHashMap` (`User.getUser(player)`). Zero string allocations and zero database queries occur on hot paths.
- **Concurrency Without Deadlocks**: Thread-safe canonical in-memory user cache guarantees exactly one `User` instance exists per account. Cache-miss database fetches serialize under fine-grained locks; background I/O operations execute on a bounded daemon pool.
- **Flat Memory Curves & Throttled Packets**: User activity timestamps update at most once per minute rather than per packet. Limbo position corrections enforce a minimum interval, preventing position packet flooding and eliminating camera screen jitter.
- **Zero Per-Tick Workload**: The plugin conducts no tick-based polling loops. All lifecycle logic is strictly event-driven upon network packet, join, login, or disconnect triggers.
- **High-Speed Cache Optimization**: SQLite operates in `WAL` journal mode with `synchronous=NORMAL` and tuned page caches. MySQL and PostgreSQL utilize connection pools with automatic query preparation.

### 🪶 Low-Resource Servers (≤ 250 MB RAM / 1 Core)

For ultra-compact nodes (e.g. VPS or low-cost cloud containers with 256MB RAM), add these flags to your launch script:

```bash
java -Xmx192M -Xms64M -XX:+UseSerialGC -XX:TieredStopAtLevel=1 \
     -XX:-UsePerfData -XX:MaxMetaspaceSize=96M -jar fabric-server.jar nogui
```

*Optimization recommendations:* Keep `cache-max-users = 5000` in `settings.conf`, utilize default embedded SQLite storage (avoids external DB network drivers), and keep the web panel disabled.

---

## 🔮 Multi-Version & Multi-Loader Compatibility

AuthCore maintains a single unified codebase utilizing **Stonecutter** and **Stonecraft** conditional compilation:

```text
src/
├── main/java/in/potenfyr/authcore/  --> Shared canonical source tree (Mojang mappings)
│   ├── AuthCoreServer.java          --> Universal engine: core bootstrap & lifecycle
│   ├── api/                         --> AuthCoreApi public developer API
│   ├── command/                     --> Cross-platform command handlers (/register, /login, /account, ...)
│   ├── compat/                      --> Loader & version compatibility shims
│   ├── entrypoint/                  --> Shared loader entrypoint base
│   ├── events/                      --> Block, entity & server event listeners
│   ├── integration/                 --> Third-party mod integrations (LuckPerms, DiscordSRV, ...)
│   ├── mixin/                       --> Universal platform mixins (login/auth network stages only)
│   ├── models/                      --> User & session data models, Config/Lobby/Messages
│   ├── network/                     --> Web panel, webhooks, SMTP, GeoIP, Redis, proxy support
│   ├── proxy/                       --> BungeeCord & Velocity plugin entrypoints, SSO session cache
│   ├── security/                    --> Hashing & 2FA, rate limits, ClientGuard, captcha, honeypot, IP rules
│   └── util/                        --> HOCON config engine, database drivers, AuthMe importer, scheduler
├── fabric/java/.../entrypoint/      --> FabricEntry (per-loader thin entrypoints)
└── neoforge/java/.../entrypoint/    --> NeoForgeEntry
```

- **Loader Independence**: Thin entrypoints (`FabricEntry`, `ForgeEntry`, `NeoForgeEntry`) bridge native loader hooks into AuthCore's universal engine.
- **Unobfuscated 26.x Compatibility**: The 26.x jars use official Mojang names and need no remapping. They stop before 26.4, which replaced the login protocol; 26.4.1 has its own experimental build target.
- **Non-Invasive Mixins**: Mixins touch only login and authentication network stages, ensuring zero incompatibilities with performance optimization mods including **Lithium, C2ME, Krypton, ModernFix, FerriteCore**, and **Spark**.

---

## 🧑‍💻 Building From Source

Gradle toolchains auto-provision **JDK 17, 21, and 25** (one per version group), so any installed JDK 17+ can launch the build. If portable JDKs are preferred, run `test/install-java-and-provided-jars.sh` to install Adoptium JDKs and the vendored proxy/API jars automatically. See [CONTRIBUTING.md](CONTRIBUTING.md) for the full developer guide.

```bash
# Build ALL 11 release variants (jars staged automatically into dist/)
./gradlew buildAll

# Build the currently active variant (1.21.11-fabric)
./gradlew build

# Build a specific loader and version target
./gradlew :1.18.2-fabric:build      # -> authcore-1.16-1.18-fabric-1.0.3.jar
./gradlew :1.18.2-forge:build       # -> authcore-1.16-1.18-forge-1.0.3.jar
./gradlew :1.20.1-fabric:build      # -> authcore-1.19-1.20-fabric-1.0.3.jar
./gradlew :1.20.1-forge:build       # -> authcore-1.19-1.20-forge-1.0.3.jar
./gradlew :1.20.4-forge:build       # -> authcore-1.20.2-1.20.4-forge-1.0.3.jar
./gradlew :1.21.11-fabric:build     # -> authcore-1.20.2-1.21-fabric-1.0.3.jar
./gradlew :1.21.11-forge:build      # -> authcore-1.20.6-1.21-forge-1.0.3.jar
./gradlew :1.21.11-neoforge:build   # -> authcore-1.20.2-1.21-neoforge-1.0.3.jar
./gradlew :26.3-fabric:build        # -> authcore-26.1-26.3-fabric-1.0.3.jar
./gradlew :26.3-forge:build         # -> authcore-26.1-26.3-forge-1.0.3.jar
./gradlew :26.3-neoforge:build      # -> authcore-26.1-26.3-neoforge-1.0.3.jar
```

### Experimental: Minecraft 26.4.1

These targets are opt-in and not part of the release. They compile and pass the standalone tests, but have not been run on a real server.

```bash
./gradlew -Pinclude2641 --configure-on-demand :26.4.1-fabric:build   # or -forge / -neoforge

# After building all three loaders (requires Docker)
test/docker/run-tests.sh --groups 26.4.1
```

- **Built against**: Fabric Loader 0.20.1 with Fabric API 0.170.1, Forge 68.0.2 and NeoForge 26.4.1.7-beta.
- **No premium auto-login on offline-mode servers**: 26.4 changed the login protocol. Use online mode to verify premium players; accounts that need verification stay locked otherwise.

---

## 🧪 Security Testing

AuthCore features an autonomous security testing harness located in [`test/`](test/) with **357 automated logic and security checks**, 18 config-migration checks, dedicated session-state and privacy tests, plus a 21-check in-mod simulation suite:

```bash
# Compile and execute the full security test suite
./gradlew buildAll
test/run-security-tests.sh

# Run end-to-end local validation (compile + security suite + Docker host smoke tests)
./gradlew testAll
```

Audited components include:
- **Hashing Algorithms**: Argon2id, BCrypt, SCrypt, PBKDF2, SHA-256, SHA-512, and legacy hash transparent auto-upgrading.
- **Cryptographic Security**: CSPRNG salt uniqueness, constant-time comparisons, and timing leak prevention.
- **Exploit & Abuse Defenses**: Captcha state machine lifecycle, SMTP token expiry, camera look-pattern variance, and bot farm concurrency detection.
- **Proxy Security**: Trusted-proxy source validation, spoofed-forwarding rejection, fail-closed empty trust lists, and a client-spoofing guard on the interop plugin-message channels.
- **Session State & Privacy**: Session expiry and malformed-message rejection, plus checks that passwords, 2FA secrets and email addresses stay out of prompts, login history and logs.
- **Migration Engine**: Automated checks validating legacy single-file to split-configuration migrations.
- **Map images (new)**: palette discovery, map-data round-trip, locked-map behaviour, the give/take lifecycle (death, offhand, crash recovery, rate limits), an in-mod QR encoder verified against two independent decoders, captcha single-use/expiry/attempt limits, and the input bounds of every entry point. The map-content path is pure computation over bounded inputs - no file, network, process or reflection access and no client-controlled input - so it adds no RCE or bypass surface; QR payloads are never logged.

---

## 🐳 Docker Verification (Host Tests)

To guarantee flawless runtime stability, our test harness boots every range jar across real Minecraft server containers in parallel using official **Eclipse Temurin** JRE images:

```bash
# Execute smoke matrix across all loader targets
test/docker/run-tests.sh --smoke

# Execute full matrix across all range endpoints
test/docker/run-tests.sh --all

# Run specific version brackets
test/docker/run-tests.sh --groups 1.16-1.18 --java 17
test/docker/run-tests.sh --groups 1.20.2-1.21 --java 21
test/docker/run-tests.sh --groups 26.1-26.3 --java 25
test/docker/run-tests.sh --loaders forge --all      # every Forge endpoint
```

Each automated test validates:
1. Clean server startup with **0 errors and 0 severe warnings**.
2. Banner accuracy (compiled version string, target loader, and Java runtime).
3. Admin console command execution (`/authcore validate`, `/authcore reload`, `/authcore backup`).
4. Configuration generation, SQLite database initialization, and network port binding.
5. The in-mod simulation suite (**21/21 checks**): hashing, live database, landing geometry, landing clearance, restore health clamp, session flow, proxy gate, SRG runtime, bounded caches, map rendering, the map give/take lifecycle, map content/QR/captcha and crash-snapshot serialization.

The full matrix (`--all`) covers **31 (version, loader) combinations**: Fabric 1.16.5/1.17.1/1.18.2/1.19.2/1.19.4/1.20.1/1.20.6/1.21.1/1.21.11/26.1.2/26.2/26.3, Forge 1.18.2/1.19.2/1.19.4/1.20.1/1.20.2/1.20.4/1.20.6/1.21.1/1.21.5/1.21.11/26.1.2/26.2/26.3 and NeoForge 1.20.6/1.21.1/1.21.11/26.1.2/26.2/26.3. Two SKIPs are genuine platform limits, not harness gaps: Forge 1.16.5 cannot start on Java 17, and Forge 1.17.1 has no jar-in-jar support for the bundled libraries.

---

## 📚 Documentation

Detailed documentation guides are hosted at [https://docs.potenfyr.in/repo/authcore](https://docs.potenfyr.in/repo/authcore):

| Guide | Description |
|:---|:---|
| [🏠 **Documentation Home**](https://docs.potenfyr.in/repo/authcore) | Project portal, release downloads, and version switchers |
| [🧭 **Server Admin Guide**](https://docs.potenfyr.in/repo/authcore/guide) | Complete step-by-step setup guide: jar selection, installation, commands, and troubleshooting |
| [🔀 **Authentication Flows**](https://docs.potenfyr.in/repo/authcore/flows) | Reference for join handshakes, limbo anchors, TOTP validation, and session lifecycles |
| [📖 **Configuration Reference**](https://docs.potenfyr.in/repo/authcore/config) | Exhaustive parameter reference (~180 settings) with defaults and usage scenarios |
| [🔌 **Developer API**](https://docs.potenfyr.in/repo/authcore/api) | `AuthCoreApi` integration guide, event bus hooks, and custom database schemas |
| [⚙️ **Development & Architecture**](https://docs.potenfyr.in/repo/authcore/development) | Gradle build pipeline, Stonecutter conditional compiling, and test harnesses |
| [🌐 **Web Admin Panel**](https://docs.potenfyr.in/repo/authcore/webpanel) | Web dashboard configuration, TLS/HTTPS setup, and REST API endpoints |
| [🔁 **Proxy Setup Guide**](https://docs.potenfyr.in/repo/authcore/proxy) | Configuring BungeeCord / Velocity-legacy forwarding, the AUTH_CHANGED interop bridge, and Redis SSO networks |
| [🛡️ **Security Threat Model**](https://docs.potenfyr.in/repo/authcore/security) | Comprehensive threat model aligning with OWASP and Minecraft network architecture |
| [📦 **26.x Builds & Migration**](https://docs.potenfyr.in/repo/authcore/26x) | Guide to unobfuscated 26.x Mojang mappings, forward compatibility, and setup |
| [📜 **Changelog**](https://docs.potenfyr.in/repo/authcore/changelog) | Complete history of releases, feature additions, and security patches |

---

## ❓ FAQ

<details>
<summary><b>Can offline and premium players both play on an online-mode server?</b></summary>
<br>
Yes. AuthCore features a built-in hybrid mode. On online-mode servers, ensure <code>enable-secure-profile=false</code> in <code>server.properties</code> so clients without Mojang chat signatures can connect. With <code>allow-offline-players = true</code> (the default, in <code>session.conf</code>), both cracked and premium players can connect. Premium players auto-authenticate via async Mojang verification, while cracked players authenticate with passwords.
</details>

<details>
<summary><b>Does AuthCore work in LAN or offline test environments?</b></summary>
<br>
Yes. Private and loopback IP addresses (<code>127.0.0.1</code>, <code>10.x.x.x</code>, <code>192.168.x.x</code>) are never forwarded to external Mojang or GeoIP APIs. The server boots without requiring active internet connectivity.
</details>

<details>
<summary><b>Are there known incompatibilities with other mods?</b></summary>
<br>
None known. AuthCore has been extensively tested against performance optimization and utility mods including <b>C2ME, Chunky, Lithium, Krypton, Ledger, ModernFix, FerriteCore</b>, and <b>Spark</b>.
</details>

<details>
<summary><b>Can multiple servers share a single player credentials database?</b></summary>
<br>
Yes. Configure a shared MySQL or PostgreSQL database in <code>database.conf</code>, and activate Redis in <code>session.conf</code> for network-wide SSO session syncing and the cross-server security event bus.
</details>

<details>
<summary><b>Do players need to install client mods to connect?</b></summary>
<br>
No. AuthCore operates 100% server-side. Players connect using vanilla Minecraft clients or standard modded clients without installing any additional client-side software.
</details>

---

## 🗺️ Roadmap

- [x] **Universal Multi-Loader Support**: One codebase targeting Fabric, Forge, and NeoForge across 1.16.0 → 26.3.
- [x] **7-Layer Defense-in-Depth**: Behavioral profiling, packet state machines, look-pattern analysis, and honeypots.
- [x] **Multi-Factor Authentication**: TOTP authenticator apps, backup recovery codes, and one-time SMTP email verification.
- [x] **Anti-Abuse Engine**: Brute-force lockouts, dynamic action captchas, CIDR IP filters, and shadow-bans.
- [x] **Enterprise Storage**: High-performance SQLite (WAL), MySQL, PostgreSQL, and Redis SSO event buses.
- [x] **Browser Web Panel**: Token-authenticated REST administration interface with live metrics.
- [x] **Proxy Parity**: Legacy BungeeCord / Velocity forwarding with trusted-source validation, a working `AUTH_CHANGED` proxy bridge on both proxies, and fail-closed enforcement.
- [x] **Automated Test Rigor**: 357 automated logic and security checks, a 21-check in-mod simulation suite, and a 31-endpoint parallel Docker matrix.
- [x] **Split Configuration Architecture**: Separate domain configs (`lobby.conf`, `session.conf`, `database.conf`) with automatic legacy migration.

---

## 🤝 Community & Contributing

We warmly welcome community contributions, bug reports, and feature proposals!

- **Found a bug?** Please [open a GitHub Issue](https://github.com/PotenFYR-Studios/AuthCore/issues/new/choose) using the bug report form; include your AuthCore version, loader, and Minecraft/Java versions.
- **Have an idea?** Open a feature request issue or start a thread in [Discussions](https://github.com/PotenFYR-Studios/AuthCore/discussions).
- **Want to submit code?** Read [CONTRIBUTING.md](CONTRIBUTING.md) first; it covers the Stonecutter workspace, real build/test commands, branch guidance, and PR expectations, then fork and open a Pull Request.
- **Found a security vulnerability?** Do **not** open a public issue; follow [SECURITY.md](SECURITY.md) and report it privately.
- **Need community support?** Join us on Discord!

<div align="center">

[![Discord Server](https://img.shields.io/badge/Discord-Community_Server-5865F2?style=for-the-badge&logo=discord&logoColor=white&labelColor=1c1e26)](https://discord.com/invite/zUaN2FPBec)
[![Support Server](https://img.shields.io/badge/Support-Discord_Server-5865F2?style=for-the-badge&logo=discord&logoColor=white&labelColor=1c1e26)](https://discord.com/invite/PRJASTKqwD)
[![Website](https://img.shields.io/badge/Official_Website-potenfyr.in-8b5cf6?style=for-the-badge&logo=googlechrome&logoColor=white&labelColor=1c1e26)](https://potenfyr.in)

</div>

---

## 📜 License

**AuthCore** is licensed under the **Apache License 2.0** with the **Commons Clause** condition, kept as two files:

| File | What it holds |
|:---|:---|
| [`LICENSE`](LICENSE) | The Apache License 2.0, full and unmodified text |
| [`COMMONS-CLAUSE`](COMMONS-CLAUSE) | The Commons Clause v1.0 condition that applies on top of it |

- ✅ **Free** to use, study, fork, modify, self-host and redistribute, including commercially and inside larger products or services you build around it.
- ❌ **Not allowed:** selling AuthCore itself, or a product or service whose value derives entirely or substantially from it (paid hosting of AuthCore alone included).
- ❌ Using PotenFYR names, logos or trademarks to imply endorsement (Apache-2.0 §6).

The two files are the authoritative legal text; this section is a plain-English summary. A longer breakdown lives on the [docs site](https://docs.potenfyr.in/repo/authcore/license).

---

Built by **[PotenFYR Studios](https://github.com/PotenFYR-Studios)** · [potenfyr.in](https://potenfyr.in) · Part of the **PotenFYR Studios** open-source ecosystem.

## 🌍 PotenFYR Studios Community

Contributions make the open-source community such an amazing place to learn, inspire and create. Any contributions you make are **greatly appreciated** - see [CONTRIBUTING.md](CONTRIBUTING.md) and the [good first issues](https://github.com/PotenFYR-Studios/AuthCore/labels/good%20first%20issue). Security concerns: please use [SECURITY.md](SECURITY.md) (private vulnerability reporting), not public issues.

<a href="https://github.com/PotenFYR-Studios/AuthCore/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=PotenFYR-Studios/AuthCore" alt="AuthCore contributors" />
</a>
<a href="https://github.com/PotenFYR-Studios/AuthCore/stargazers">
  <img src="https://img.shields.io/github/stars/PotenFYR-Studios/AuthCore?style=social&label=Stars" alt="Live star count" />
</a>
<a href="https://github.com/PotenFYR-Studios/AuthCore/network/members">
  <img src="https://img.shields.io/github/forks/PotenFYR-Studios/AuthCore?style=social&label=Forks" alt="Live fork count" />
</a>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/PotenFYR-Studios/.github/output/github-snake-dark.svg" />
  <source media="(prefers-color-scheme: light)" srcset="https://raw.githubusercontent.com/PotenFYR-Studios/.github/output/github-snake.svg" />
  <img alt="Contribution snake animation" src="https://raw.githubusercontent.com/PotenFYR-Studios/.github/output/github-snake.svg" width="100%" />
</picture>

---

## ⭐ Star History

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=PotenFYR-Studios/AuthCore&type=Date&theme=dark" />
  <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=PotenFYR-Studios/AuthCore&type=Date" />
  <img alt="Star history chart for AuthCore" src="https://api.star-history.com/svg?repos=PotenFYR-Studios/AuthCore&type=Date" width="80%" />
</picture>

Live star history for **AuthCore**, served by [star-history.com](https://star-history.com).

---

<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:f97316,50:ec4899,100:8b5cf6&height=120&section=footer&text=Made%20with%20%E2%9D%A4%EF%B8%8F%20by%20PotenFYR%20Studios&fontSize=22&fontColor=ffffff&animation=twinkling" width="100%" alt="footer"/>

</div>
<!-- markdownlint-enable -->

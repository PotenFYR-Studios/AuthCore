<!-- markdownlint-disable -->
<p align="center"><img src="docs/assets/logo.png" width="88" height="88" alt="AuthCore logo"></p>

<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:8b5cf6,50:ec4899,100:f97316&height=220&section=header&text=AuthCore&fontSize=52&fontColor=ffffff&fontAlignY=34&desc=The%20Fortress%20Framework%20for%20Minecraft%20Servers%20%C2%B7%20Fabric%20%C2%B7%20Forge%20%C2%B7%20NeoForge&descSize=18&descAlignY=55&animation=twinkling" width="100%" alt="AuthCore Banner"/>

[![Typing SVG](https://readme-typing-svg.demolab.com?font=Fira+Code&weight=600&size=20&pause=1200&color=8B5CF6&center=true&vCenter=true&width=800&lines=The+Fortress+Framework+for+Minecraft+Servers+%F0%9F%8F%B0;One+Codebase+for+Minecraft+1.16+%E2%86%92+26.4.1;Fabric+%C2%B7+Forge+%C2%B7+NeoForge+%C2%B7+BungeeCord+%C2%B7+Velocity;By+PotenFYR+Studios)](https://github.com/PotenFYR-Studios/AuthCore)

<p align="center">
  <a href="https://potenfyr.in"><img src="https://img.shields.io/badge/Website-potenfyr.in-8b5cf6?style=for-the-badge&logo=googlechrome&logoColor=white&labelColor=1c1e26" alt="Website" /></a>
  <a href="#-documentation"><img src="https://img.shields.io/badge/Docs-Server%20Guide-8b5cf6?style=for-the-badge&logo=gitbook&logoColor=white&labelColor=1c1e26" alt="Documentation" /></a>
  <a href="https://discord.com/invite/3G558gAbzZ"><img src="https://img.shields.io/badge/Discord-Join%20us-5865F2?style=for-the-badge&logo=discord&logoColor=white&labelColor=1c1e26" alt="Discord" /></a>
  <a href="https://modrinth.com/mod/authcore/versions"><img src="https://img.shields.io/badge/Modrinth-Download-1bd96a?style=for-the-badge&logo=modrinth&logoColor=white&labelColor=1c1e26" alt="Modrinth" /></a>
  <a href="mailto:support@potenfyr.in"><img src="https://img.shields.io/badge/Email-support%40potenfyr.in-f97316?style=for-the-badge&logo=gmail&logoColor=white&labelColor=1c1e26" alt="Email" /></a>
  <a href="https://github.com/PotenFYR-Studios/AuthCore"><img src="https://komarev.com/ghpvc/?username=PotenFYR-Studios-AuthCore&color=ec4899&style=for-the-badge&label=VIEW&labelColor=1c1e26" alt="View" /></a>
</p>

[![Release](https://img.shields.io/github/v/release/PotenFYR-Studios/AuthCore?style=flat-square&display_name=release&labelColor=1c1e26&color=2ea043)](https://github.com/PotenFYR-Studios/AuthCore/releases/latest)
[![CI Build](https://img.shields.io/github/actions/workflow/status/PotenFYR-Studios/AuthCore/ci.yml?style=flat-square&labelColor=1c1e26&color=2ea043)](https://github.com/PotenFYR-Studios/AuthCore/actions/workflows/ci.yml)
[![Minecraft Versions](https://img.shields.io/badge/Minecraft-1.16%20%E2%86%92%2026.4.1%20experimental-5865F2?style=flat-square&logo=minecraft&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-which-jar-do-i-need)
[![Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge%20%7C%20Velocity-f97316?style=flat-square&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-multi-version--multi-loader-compatibility)
[![Java](https://img.shields.io/badge/Java-17%20%7C%2021%20%7C%2025-b07219?style=flat-square&logo=openjdk&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#%E2%80%8D-building-from-source)
[![Security Tests](https://img.shields.io/badge/Security%20Suite-459%20Checks-2ea043?style=flat-square&logo=shield&logoColor=white&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore#-security-testing)
[![License: Apache-2.0 + Commons Clause](https://img.shields.io/badge/License-Apache--2.0%20%2B%20Commons%20Clause-8b5cf6?style=flat-square&labelColor=1c1e26)](https://github.com/PotenFYR-Studios/AuthCore/blob/master/LICENSE)

<p align="center">
  <b>AuthCore · Server-side Minecraft authentication for Fabric, Forge and NeoForge</b><br>
  Protect player accounts with password login, verified Java sessions and optional two-factor authentication. Share logins across Velocity or BungeeCord servers with Redis. Players don't need to install AuthCore.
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

<!-- walkthrough -->
## Visual walkthrough

The AuthCore web panel shows registered players and login states. Filtering for Fern narrows the table to one session. Sample data.

[![Player sessions followed by filter by name](docs/assets/walkthrough.gif)](https://docs.potenfyr.in/repo/authcore/)

[1. Player sessions](docs/assets/preview.png) · [2. Filter by name](docs/assets/detail.png) · [Open documentation](https://docs.potenfyr.in/repo/authcore/)
<!-- /walkthrough -->

## 📑 Contents

<details open>
<summary><b>Click to expand / collapse contents</b></summary>

- [What Is AuthCore?](#-what-is-authcore)
- [Release highlights](#release-highlights)
- [Login modes and account migration](#login-modes-and-account-migration)
- [✨ What's New in 1.0.3](#-whats-new-in-103)
- [🚀 Quick Start in 5 Minutes](#-quick-start-in-5-minutes)
- [📦 Which Jar Do I Need?](#-which-jar-do-i-need)
- [🔐 Player Sign-In & Privacy](#-player-sign-in--privacy)
- [🧩 Architecture & Authentication Lifecycle](#-architecture--authentication-lifecycle)
- [🛡️ Detection Bypass Resistance](#%EF%B8%8F-detection-bypass-resistance)
- [🛠️ Commands Reference](#%EF%B8%8F-commands)
- [⚙️ Split Configuration Architecture](#%EF%B8%8F-configuration)
- [🚦 Complete Feature Setup Matrix](#-feature-setup-at-a-glance)
- [🌍 Multi-Language Localization](#-languages)
- [🔁 Proxy & Network Integration (Velocity / BungeeCord)](#-proxy--network-velocity--bungeecord)
- [⚡ Performance & Resource Tuning](#-performance)
- [🔮 Multi-Version & Multi-Loader Compatibility](#-multi-version--multi-loader-compatibility)
- [🧑‍💻 Building From Source](#%E2%80%8D-building-from-source)
- [🧪 Security Testing](#-security-testing)
- [🐳 Docker Verification (Host Tests)](#-docker-verification-host-tests)
- [📚 Documentation](#-documentation)
- [❓ Frequently Asked Questions (FAQ)](#-faq)
- [🗺️ Roadmap & Shipped Milestones](#%EF%B8%8F-roadmap)
- [🤝 Community & Contributing](#-community--contributing)
- [📜 License](#-license)

</details>

---

## 🚀 Quick Start in 5 Minutes

1. **Match the loader and Minecraft version.** Download one [server jar](#-which-jar-do-i-need). For example, a Fabric server on 1.21.4 uses `authcore-1.20.2-1.21-fabric-1.0.3.jar` with Java 21. On Fabric, install the matching Fabric API for event and command integration.
2. **Stop the server.** Back up the world and accounts together. Replace any older AuthCore jar in `mods/`. For a Velocity or BungeeCord network, follow the [proxy setup](#-proxy--network-velocity--bungeecord) before opening the backend to players.
3. **Start once to generate `config/authcore/`.** SQLite works locally by default. Choose a [login policy](#login-modes-and-account-migration) in `session.conf` and restart. Direct online-mode servers default to verified Java accounts only.
4. **Run `/authcore validate` and test a join.** On a password server, follow the registration prompt, disconnect and reconnect to test `/login`. A verified player may skip the prompt when automatic login is enabled.

> **Upgrading 1.0.3?** Builds share a version number. Check the [changelog](changelogs/changelog.md) and use the checksum from the same download source. Forge 1.16.5 and Minecraft 26.4–26.4.1 are experimental. [Forge 1.16.5 needs extra Java flags](#experimental-forge-1165).

## 🔎 What Is AuthCore?

| Server setup | What players and staff can do |
|---|---|
| Small private server | Approve new registrations by invitation and store accounts in SQLite. |
| Public survival server | Add authenticator app codes (TOTP), email recovery, login limits and risk-based CAPTCHA challenges. |
| Mixed community | Use password logins alongside verified Java sessions. Review UUID settings before migrating existing inventories. |
| Proxy network | Share sessions over Redis so players can switch servers without repeating their login. |
| Modded server | Use LuckPerms authentication contexts or check sessions through the [Java API](src/main/java/in/potenfyr/authcore/api/AuthCoreApi.java). |

## Release highlights

The January 2 update replaces all 15 JARs in **1.0.3**. An earlier download can have the same filename. Use the [loader table](#-which-jar-do-i-need) to select the current Modrinth entry or compare your file with [SHA256SUMS](https://github.com/PotenFYR-Studios/AuthCore/releases/download/v1.0.3/SHA256SUMS). The [server test report](test/verified-1.0.3.csv) lists the exact loader, Java version and hash for each of the 100 combinations.

| Area | What changed |
|---|---|
| Session outages | Try [ordered verification routes](#choosing-how-to-check-premium-claims-with-mojang-auth), trace the result with `[Login]` and [customize the disconnect message](#customizing-disconnect-messages). |
| Returning players | `password-less` remembers eligible logins across restarts. [Offline fingerprints](#offline-fingerprint-login-private-servers-only) are opt-in and can be imitated. |
| Login | Strict online verification remains the default on online servers. Mixed access requires opt-in. Direct offline servers can accept passwords and verified Java sessions together. |
| Registration | Optional invitations, registration limits by address, premium name reservation and short aliases. Type `/authcore invite <player>` while the player is in limbo. Approval lasts five minutes and ends on disconnect or successful registration. |
| Credential changes | Registration and password changes wait for database confirmation. Failed resets preserve the current credential. Admin and panel resets end the session and clear resume credentials. A password change in progress is discarded if its owner disconnects or the credential changes. |
| Staff access | LuckPerms receives live authentication contexts. Commands from players require an authenticated session for administration. Non-player sources must meet the configured vanilla permission level. |
| Integrations | Optional Floodgate login, temporary Vanish during sign-in, observer-aware player lists, Carpet actor handling and an API for checking the active connection. |
| Compatibility | Dedicated Java 25 builds for Minecraft 26.4 and 26.4.1 on Fabric, Forge and NeoForge. Command checks use the dispatcher signature for each build target. |

### Security and reliability update (January 2, 2027)

**Downloaded 1.0.3 before January 3, 2027? Download it again.** The JARs were replaced under the same version number. Compare your file with `SHA256SUMS` on the [release page](https://github.com/PotenFYR-Studios/AuthCore/releases/tag/v1.0.3). The [changelog](changelogs/changelog.md) has the full list.

| Area | What changed |
|---|---|
| Account safety | With `block-duplicate-session`, a second login under the same name from another address can no longer disconnect a signed-in player. `/deop` on a player in limbo now sticks. |
| Proxies | Legacy forwarding reads the player's real address, so IP rules and rate limits apply to it. The Velocity login gate now runs. **Update the backend and proxy JARs together**, because the plugin message format changed. |
| Configuration | A broken file no longer resets the others, and a failed reload keeps the running settings. `password-rules.conf` is now applied. The 2FA setting also accepts `allow-totp-support`. |
| Accounts and databases | Failed writes are retried. Servers sharing a database pick up password, 2FA and deletion changes when a player joins. PostgreSQL upgrades add missing columns. |
| Web panel | The action buttons work again, and `/authcore reload` restarts the panel. |

## Login modes and account migration

Minecraft reads `online-mode` from `server.properties`. For direct Java connections, put these three keys inside the existing `session` block of `config/authcore/session.conf` and restart.

```hocon
online-players = password
offline-players = password
mojang-auth = [session, retry]
```

This **mixed-access example** asks both groups for a password on every join. On an online server it also requires a compatible login hook and `enforce-secure-profile=false`. For verified players only, change `offline-players` to `disable`. The defaults are `auth`, `server` and `[session]`, respectively.

### Choosing who can join

The two player settings apply to the **current connection**. A paid account using an offline launcher can arrive unverified. Disabling verified logins cannot identify every person who owns a paid account.

| Value | `online-players` (verified Java session) | `offline-players` (no verified Java session) |
|---|---|---|
| `auth` | **Default.** Automatically sign in eligible players after Minecraft verifies this connection. Existing local accounts keep their ownership checks. | Invalid. Unverified connections cannot claim premium sign-in. |
| `password-less` | Link a verified Minecraft profile after password login. Require a matching IP and fresh verification on return. | **High risk, opt-in.** Remember direct offline Java players by IP, brand and client settings after password login. Trusted Floodgate uses verified links. |
| `password` | Verify the session first, then require registration or a password on every join. Keeps the verified account’s premium status. | Require registration or a password on every join, even from the same IP. |
| `disable` | Reject verified Java players. With `[session]`, AuthCore still checks premium claims on offline servers. | Reject unverified players. Use this for verified-only servers. |
| `server` | Only valid for `offline-players`. | **Default.** Follow `server.properties`. Accept password accounts on offline servers and require verification on online servers. |

**Server-side password-less sign-in**

No client installation is needed. Choose `auth` for automatic Minecraft sign-in on eligible accounts. Choose `password-less` to require a successful local password login first. Registration also qualifies when automatic login after registration is enabled. AuthCore saves a link to the verified account in the database. For verified accounts, each return requires fresh verification of the same Minecraft profile, the same local UUID, exact name, IP and unchanged password hash. The link survives restarts and has no time limit. A changed IP requires a new password login to replace the link. Accounts with TOTP or email OTP still go through the login challenge.

An offline-mode server can verify Minecraft profiles with `mojang-auth=[session]`. Trusted Floodgate accounts use their verified identity when Floodgate auto-login is enabled. Vanilla [Minecraft cookies](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-20-5) are discarded on disconnect.

#### Offline fingerprint login (private servers only)

**Anyone on the same public IP who reproduces another player's name and client details could access their account and inventory.** These values are client-controlled. Two people behind the same router or VPN can also share them by accident. A fingerprint cannot identify a physical device or prove ownership. Use `offline-players=password` for public mixed servers or `disable` for verified-only access. The default `server` never enables fingerprint login.

To accept this risk, explicitly set `offline-players=password-less`. On an online server this also opens mixed access on supported versions. Existing offline accounts must first sign in with their password. Registration counts when it logs the player in. AuthCore stores one digest per account covering the exact name, offline UUID, password hash, IP, client brand and serialized settings, including language, view distance and skin preferences. It requires all of them on return, even after a restart or a year. A client update, changed settings or IP may require a fresh password. Signing in again replaces the saved match.

AuthCore waits up to five seconds in the restricted lobby for missing client data. You can enter the password immediately. Missing data, an operator account, proxy support, an active second factor or elevated risk prevent fingerprint login. Permission plugins may grant privileges outside the vanilla operator list. Keep privileged accounts off this mode. Fingerprint matches never grant premium status, Redis SSO or fresh password proof for sensitive actions. Log out and log back in with a password to perform those actions.

During a Mojang outage an unverified login still follows the configured admission policy. A verified account link cannot be used as an offline fingerprint. With `[none]` an offline server cannot verify Java ownership, so consider the same shared-IP risks.

`password` prompts every join. Under `offline-players=server`, a short reconnect requires a fresh trusted identity and a matching cached password login and IP. `timeout-ms` defaults to one hour. Zero disables short reconnects. Restarting clears that cache. Neither affects persistent links. Logout, password changes and `/authcore destroy-session <player>` clear links. Protect database backups because restoring a backup can restore a link.

**Examples for direct Java servers**

| Goal | `online-players` | `offline-players` | `mojang-auth` |
|---|---|---|---|
| Verified players only, automatic sign-in | `auth` | `disable` | `[session]` |
| Verified players only, plus a local password | `password` | `disable` | `[session]` |
| Automatic verified sign-in and local passwords for others | `auth` | `password` | `[session, retry]` |
| Password every join for both groups, with name protection | `password` | `password` | `[session, retry, profile]` |
| Remember verified players only, require offline passwords | `password-less` | `password` | `[session]` |
| Reject verified sessions, accept local password logins | `disable` | `password` | `[session]` |
| Local passwords without any Mojang verification (native login check suppressed) | `disable` | `password` | `[none]` |

Setting both player options to `disable` blocks all direct Java logins. On an offline server, combining `[none]` with `offline-players=disable` also leaves no direct login route.

On an **online server**, setting `offline-players` to `password` or `password-less` explicitly opens mixed access. This requires `enforce-secure-profile=false` and a compatible hook. Only the standard offline UUID for the name takes that route. For verified players only, set `offline-players=disable`.

### Choosing how to check premium claims with `mojang-auth`

For a direct Java client presenting a premium-style UUID, these are the session checks before local login.

| `mojang-auth` | `online-mode=true` | `online-mode=false` |
|---|---|---|
| `[session]` (default) | Minecraft verifies the session. | AuthCore requests verification for eligible premium claims. |
| `[native]` | Minecraft verifies the session. `online-players=auth` can sign in verified players. | No session check. The offline policy applies. |
| `[none]` | AuthCore suppresses Minecraft's native login verification, skips all session and identity checks, and treats every join as offline. | No session check, no premium identity checks. The offline policy applies to everyone, including premium accounts. [Temporary password access](#temporary-password-access-for-existing-premium-accounts) is available by explicit opt-in. |

| List in `session.conf` | Benefit | Limitation |
|---|---|---|
| `[session]` | Checks ownership with Mojang’s `hasJoined` for premium claims, even if verified players are disabled. | Needs a working session service and a signed-in client. |
| `[native]` or `[native, profile]` | Minecraft handles session verification. With `online-mode=true`, verified sessions follow `online-players`, including automatic sign-in with `auth`. | With `online-mode=false`, no Java session is verified. Retry and proxy routes apply only to native session checks. Premium password recovery stays off. |
| `[session, retry]` | Retries the same unavailable session check once. | Adds latency. It cannot fix a persistent IP block or a rejected session. |
| `[session, "http://127.0.0.1:3128"]` | Try the official check through a trusted HTTP CONNECT proxy when the first route is unavailable. | Requires a configured proxy with a working outbound network and HTTPS tunnelling. |
| `[session, "socks://127.0.0.1:1080"]` | Try the official check through a trusted SOCKS proxy. | Requires a working SOCKS service and may still depend on local DNS. |
| `[session, profile]` or `[session, retry, profile]` | Adds a Minecraft Services name check before unverified Java registration. Protects paid names even when the session service is down. | Sends the submitted name to Minecraft Services. A reserved name or failed lookup blocks new registration. |
| `[none]` or `[none, profile]` | Disables all session and native login verification and uses local passwords on any `online-mode`, optionally protecting new registrations. | No premium identification. Without `profile`, unclaimed names can be registered locally. |

**Combining routes** — Start with `native` or `session`. Both support retry and proxy routes. Combining them uses the shared session check once. **`none` takes precedence over every other route:** AuthCore ignores other verification routes, logs the effective list and suppresses Minecraft's native check. For example, `[none, native, retry]` works like `[none]`, while `[none, profile]` keeps registration name protection. `[profile]` alone keeps only registration name protection. The ports below are examples for proxies you operate. No proxy is enabled by default.

```hocon
mojang-auth = [session, "http://127.0.0.1:3128", "socks://127.0.0.1:1080", retry, profile]
```

Use at most one each of `retry`, HTTP CONNECT and SOCKS. The effective list accepts up to five entries, including an optional final `profile`. A fallback needs a primary route, so a list such as `[retry]` is invalid; with `none` the fallback entries are ignored. After an unavailable service response, AuthCore tries the listed routes in order. `retry` repeats the original route once. A rejected session stops verification. `profile` must come last and only protects registration. The proxy entries require a host and port without credentials, paths or query parameters. Use trusted infrastructure. Proxies can observe connection metadata. Each additional attempt adds latency and Minecraft can time out first. Both routes use the server’s authlib session API and preserve TLS, the original session proof and the client address supplied by Minecraft. They cannot solve a service-wide outage.

A public profile proves a name exists. It cannot identify the person connecting. **Only a verified session can grant premium access.** Eligible returning players can still use an existing local password if the offline policy and stored UUID allow it. Passwordless premium accounts cannot use this fallback.

**`profile` pros and cons**

- **Pros:** Protects paid names from being claimed locally during registration, even when session checks are unavailable. It works alongside `session`, `native`, or `[none, profile]`.
- **Cons:** A public lookup only proves the name exists, never who is connecting. It sends the submitted name to Minecraft Services, treats lookup failures as unavailable and can block new registrations during an outage. It applies only to registration; existing accounts are not verified by it.

Other Mojang endpoints return public profile or texture data without proving account ownership, so AuthCore does not offer them as verification routes.

If a loader lacks the session-service hook, its vanilla check remains in effect. Older clients without a UUID use stored account preferences.

### What happens with `mojang-auth=[none]`?

`[none]` turns off all premium verification and identity checks in AuthCore, and its login mixin suppresses Minecraft's native verification path even on an online-mode server. It applies on every connection, including when Microsoft is reachable. Every direct Java join uses the vanilla offline profile flow, follows `offline-players`, and existing premium accounts are treated as offline accounts. **`server.properties` itself is not changed:** other mods or plugins that read `online-mode` may still see an online server, so set `online-mode=false` as well if you want the whole server to report offline mode. Read the account and network precautions below first.

- **`online-mode=true`** — AuthCore redirects the login hello into the offline flow before Minecraft's session check, so `[none]` does not depend on Mojang session service availability. The player joins with the offline UUID and follows `offline-players`.
- **`online-mode=false`** — The same offline flow applies. Choose `password` for a local password every join, `server` for the default reconnect rules, or `disable` to deny all direct Java joins. Existing premium accounts can log in with their password and are rebound to their offline UUID. The optional `password-less` fingerprint can be imitated. No setting here proves ownership of a Minecraft account.

**If Microsoft blocks your server IP**, check outbound access with your host. To keep verified identities, use `[session, retry]` for temporary failures or add a trusted HTTP CONNECT or SOCKS route with working outbound access, or use `[native]` for Minecraft’s own verification on an online-mode server. A rejected session stops retries. A proxy cannot fix a service-wide outage or a client that cannot sign in.

**For independent local passwords**, back up the world and AuthCore database first. Test `online-mode=false` in `server.properties` with `mojang-auth=[none]` and `offline-players=password` in `session.conf` on a private copy, then restart. Check UUIDs, inventories, permissions and existing passwords before reopening. Premium accounts switch to their offline UUID after password login, so UUID-based data can differ. Restrict registration to prevent others claiming unregistered names. `[none, profile]` still contacts Minecraft Services for new registrations and can block them during an outage.

For a proxy, keep the backend restricted to trusted proxies. AuthCore skips direct premium verification behind a proxy.

### Temporary password access for existing premium accounts

`premium-password-recovery` is **off by default**. It lets a returning player use their existing AuthCore password on an eligible offline connection. It never converts a failed Minecraft session check into an offline connection. A client disconnected before the lobby must reconnect through a supported offline login path. Older clients that send no UUID cannot use the mixed path on an online server.

To **skip recovery**, leave `premium-password-recovery = false` in the `session` block of `config/authcore/session.conf` and restart. With `[none]`, premium accounts then join as ordinary offline accounts and are rebound to the offline UUID after a successful password login. Ordinary offline password accounts keep their usual login rules. When recovery is enabled, players denied it are asked to contact the server admins. You can add your support address to `login-denials.recovery-unavailable` in the active messages file.

To enable recovery on a direct Java server, put these values inside the same block and restart.

```hocon
mojang-auth = [none]
offline-players = password
premium-password-recovery = true
```

- With `[none]`, `offline-players=server` also allows recovery, and the native login check is suppressed when `online-mode=true`. Setting `offline-players=disable` blocks it in either mode.
- The direct Java connection must present the exact stored name and its standard offline UUID. The premium account must already have a local password. Conflicting identities, active sessions and proxy connections are excluded. Only the exact list `[none]` enables recovery. It applies whenever configured, even while Microsoft is reachable.
- Use `/login` with the **server password** and any configured second factor on every join. Recovery sessions cannot register, reset credentials, change account mode or use automatic login, fingerprints or SSO. They carry no verified premium status.
- AuthCore keeps the original premium account and UUID. Minecraft uses the offline UUID for this session. Inventory, location and UUID-based permissions can differ. Items and progress are never copied between UUIDs. Reconnect normally with a verified session to use the premium profile again.

**Before enabling**, restrict access to a trusted encrypted network. Offline connections can expose passwords. Use a unique server password. Allowing offline players also admits other offline names under your usual registration policy, so consider invitation-only registration. Review name-based permissions. After an outage, restore your previous login settings and restart.

### Upgrading an existing server

AuthCore reads the old switches when their replacements are missing. Explicit new settings take precedence. Restart after editing `config/authcore/session.conf`.

| Old key under `session.authentication` | Replacement |
|---|---|
| `premium-auto-login=true` | `online-players=auth` and `mojang-auth=[session]` |
| `premium-auto-login=false` | `online-players=password` and `mojang-auth=[none]` to preserve the previous offline-server behavior. Use `[session]` to verify before asking for a password. |
| `allow-offline-players=false` | `offline-players=disable`, even if hybrid access was enabled |
| `allow-offline-players=true` | `offline-players=server` unless hybrid access was enabled |
| `online-mode-hybrid=true` with offline access | `offline-players=password` |
| `reserve-premium-names=true` | Append `profile` to the verification list, including `[none, profile]` for local password servers |

The obsolete `enable` value migrates to `password`. An upgrade never enrolls players in indefinite trust automatically. The old `session.enable-sessions=false` disables normal reconnects under `server` with `timeout-ms=0`. An explicit `password-less` policy is independent of this setting. The old `session-from-same-ip-only`, `require-token-for-resume` and `vanilla-resume-risk` options are retired. Local reconnects always require matching IP and proof. Minecraft’s `online-mode` stays in `server.properties`.

### Customizing disconnect messages

Edit the `login-denials` block in `config/authcore/messages.conf` or the active `messages-<language>.conf`. For example, change this entry in the existing block.

```hocon
outage-offline-disabled = "Minecraft authentication is unavailable and this server does not allow offline players. Please contact a server admin."
```

| Message key | When players see it |
|---|---|
| `online-only` | An online server follows the default policy and rejects an offline login. |
| `offline-disabled` | The operator explicitly disabled offline players. |
| `recovery-unavailable` | Offline access is allowed but password recovery is disabled or this connection is ineligible. |
| `verified-disabled` | A verified player joins when only unverified logins are allowed. |
| `outage-online-only` | Minecraft authentication is unavailable on a strict online server. |
| `outage-offline-disabled` | Verification is unavailable and offline access was explicitly disabled, including on offline servers. |
| `outage-reconnect` | Local accounts are allowed but Minecraft cannot finish this connection. |
| `session-rejected` | The session service did not confirm the session. This alone does not establish an outage or an IP block. |
| `profile-mismatch` | The verified account differs from the claimed profile. |
| `no-route` | The configured rules leave no direct Java login path. |
| `invalid-policy` | A setting or route list is invalid. |

If AuthCore can continue after a service outage, the connection remains unverified and the offline rules apply. An outage never grants premium privileges. Protected accounts can still require proof. The client launcher can also reject a session before the server has a chance to send a message.

Keep proxy support disabled for direct connections. Run `/authcore validate` to check the current policy or preview `premium`, `hybrid` or `proxy`. Back up the world and accounts together before enabling `premium-real-uuid`. A UUID change can affect inventories, claims and permissions.

### Troubleshooting session failures

With debug logging enabled, look for `attempting fallback` and the route name. An ordinary rejection never triggers retries. Minecraft-controlled verification still requires a valid session. If Minecraft reports that authentication is unavailable, AuthCore warns once per minute while failures continue. Check service status, DNS and outbound HTTPS to `sessionserver.mojang.com` from the server host. If a different network works, check routing and IP restrictions on the side that changed. A username rejection alone cannot confirm an IP block.

Set `debug-mode=true` in `config/authcore/settings.conf` and restart. Search for `[Login]`. A missing client response points to the launcher or its connection. A failure after the client responds warrants checking the server's connection too. Verification failures never grant premium access. For a direct server that should use passwords only, use online-mode=false, mojang-auth=[none] and offline-players=password. Plan account migration first, since changing server mode can change player UUIDs and lock out passwordless accounts.

* **Lobby commands** use exact allowlist entries. For a namespaced command such as `other:help`, add that full name if you intend to make it available before login. `/l` and `/reg` need `session.authentication.short-aliases=true`, a restart and unclaimed aliases.
* **Bedrock** requires Geyser and Floodgate on a trusted deployment. The optional `floodgate-auto-login` path requires an unlinked player, a matching dot-prefixed name and an XUID-derived UUID. Linked players and existing password accounts receive no automatic grant.
* **LuckPerms** can gate staff grants on `authcore:authenticated=true`. Use `authcore:online_account=true` for an authenticated Java session verified on this join. Integrations should check `AuthCoreApi.isAuthenticated(player)` and the relevant permission on every action. Use `AuthCoreApi.onSessionChange` to close menus on logout.
* **Account migration** uses the offline [`PlayerEntryImporter`](src/main/java/in/potenfyr/authcore/util/PlayerEntryImporter.java) for PlayerEntryV1 SQLite, read-only MySQL or PostgreSQL sources and MongoDB JSON exports. The target is a stopped staging SQLite database. Preview first, resolve conflicts and review the permission mapping separately.
* **Permission migration** uses a local LuckPerms export and the [read-only preview](test/PermissionPreview.java). Run `java -cp "test/security-libs/26.3-fabric/*" test/PermissionPreview.java permissions.json.gz legacy` after exporting the test libraries. Replace `legacy` with your original permission namespace. The preview reports grants, denies, shared targets and ambiguous contexts without applying changes.
* **Mod integrations** should call `AuthCoreApi.register` and `deleteAccount` on the server thread. Registration checks the password policy and is disabled through this API when premium name reservation is active.
* **Upgrade scripts** should set `AUTHCORE_IMPORT_SOURCE`, `AUTHCORE_IMPORT_USER` and `AUTHCORE_IMPORT_PASSWORD`. A rehearsal created with an earlier import ledger should be repeated on a fresh empty staging target. Existing imported passwords remain readable.

## ✨ What's New in 1.0.3

| Area | Change |
|:---|:---|
| **Lobby help dialog** | On by default. On Minecraft 1.21.6+, unauthenticated players get a help screen with the server's password rules, privacy tips and their time limit. See [Player Sign-In & Privacy](#-player-sign-in--privacy) |
| **Forge releases** | The [loader table](#-which-jar-do-i-need) includes the separate Forge 1.16.5 build and experimental 26.4–26.4.1 builds. |
| **Premium on offline-mode servers** | Eligible verified players can skip the password with `online-players=auth`. Real Mojang UUIDs are opt-in. |
| **Stricter premium protection** | On offline-mode servers, a premium account without a password can only be joined by its verified owner, even while verification is unavailable |
| **Stricter proxy sessions** | Malformed login messages and Redis session records never count as a login |
| **Private logs** | Email addresses are kept out of the security log and mail failure messages |
| **Safer lobby exit** | Players return to their exact saved position, and leaving the lobby no longer kills them |
| **Minecraft 26.4 and 26.4.1** | [GitHub Releases](https://github.com/PotenFYR-Studios/AuthCore/releases/tag/v1.0.3) includes dedicated experimental Fabric, Forge and NeoForge jars. All three require Java 25. |

> [!IMPORTANT]
> 1.0.3 is updated in place, so an older 1.0.3 jar may be missing some of these changes. For GitHub downloads, compare the jar with `SHA256SUMS` on the [release page](https://github.com/PotenFYR-Studios/AuthCore/releases/latest). Upgrade steps and the full list are in the [changelog](changelogs/changelog.md).

---

## 📦 Which Jar Do I Need?

Each filename links to its **Modrinth 1.0.3 version page**. You can also [filter all releases](https://modrinth.com/mod/authcore/versions) by loader and game version. For example, Forge 1.20.4 needs the 1.20.2–1.20.4 jar, while Fabric 1.20.4 uses the 1.20.2–1.21 jar. Each jar also works as a Velocity or BungeeCord proxy plugin.

| Modrinth download | Minecraft versions | Loader | Java | Notes |
|:---|:---|:---:|:---:|:---|
| [`authcore-1.16-1.18-fabric-1.0.3.jar`](https://modrinth.com/mod/authcore/version/Zbs80pQP) | **1.16 – 1.18.2** | Fabric | 17 | Intermediary mappings era |
| [`authcore-1.16.5-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/dW6HnHyk) | **1.16.5** | Forge | 17 | Experimental, use Forge 36.2.42 and the JVM flags below |
| [`authcore-1.16-1.18-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/q3U5pifb) | **1.17.1 – 1.18.2** | Forge | 17 | Use Forge 37.1.1 on 1.17.1 |
| [`authcore-1.19-1.20-fabric-1.0.3.jar`](https://modrinth.com/mod/authcore/version/D4zm88fv) | **1.19 – 1.20.1** | Fabric | 17 | Intermediary mappings era |
| [`authcore-1.19-1.20-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/TBOSPx7U) | **1.19 – 1.20.1** | Forge | 17 | Use Forge 41.1.0 on 1.19 |
| [`authcore-1.20.2-1.20.4-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/R8TP0zvL) | **1.20.2 – 1.20.4** | Forge | 17 | Last SRG-named Forge line |
| [`authcore-1.20.2-1.21-fabric-1.0.3.jar`](https://modrinth.com/mod/authcore/version/1TCbtyKp) | **1.20.2 – 1.21.11** | Fabric | 21 | Intermediary mappings era |
| [`authcore-1.20.6-1.21-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/P8k7d7aE) | **1.20.6 – 1.21.11** | Forge | 21 | Forge has no 1.20.5 or 1.21.2 build. |
| [`authcore-1.20.2-1.21-neoforge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/kVNnbUx5) | **1.20.2 – 1.21.11** | NeoForge | 21 | Mojang names at runtime |
| [`authcore-26.1-26.3-fabric-1.0.3.jar`](https://modrinth.com/mod/authcore/version/IfpmJ8c0) | **26.1 – 26.3** | Fabric | 25 | Official Mojang names |
| [`authcore-26.1-26.3-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/oeOC1IGo) | **26.1 – 26.3** | Forge | 25 | Official Mojang names |
| [`authcore-26.1-26.3-neoforge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/pMiJSsHu) | **26.1 – 26.3** | NeoForge | 25 | Official Mojang names |
| [`authcore-26.4.1-fabric-1.0.3.jar`](https://modrinth.com/mod/authcore/version/I2qkitRk) | **26.4 and 26.4.1** | Fabric | 25 | Experimental |
| [`authcore-26.4.1-forge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/TimwPTN7) | **26.4 and 26.4.1** | Forge | 25 | Experimental |
| [`authcore-26.4.1-neoforge-1.0.3.jar`](https://modrinth.com/mod/authcore/version/FOWAvx1Q) | **26.4 and 26.4.1** | NeoForge | 25 | Experimental |

> [!NOTE]
> **Fabric 1.16.4** was tested with Fabric API `0.42.0+1.16`. Use this build on 1.16.4. With `0.29.3+1.16`, Fabric API’s login networking registry kept disconnected players in memory after repeated joins.

> **Legacy Forge** requires Java 17. Use the matching jar for 1.17.1 through 1.20.1. Use Fabric for 1.16 through 1.16.4 and for 1.17. See the [loader matrix](test/README.md#matrix) for exact versions.

### Experimental Forge 1.16.5

Install Forge 36.2.42 and place only `authcore-1.16.5-forge-1.0.3.jar` from this release in `mods/` alongside your trusted mods. The broader `1.16-1.18` Forge jar starts at 1.17.1. On Java 17, launch the 1.16.5 server from its installation directory with the following command.

```sh
java -Dlog4j2.formatMsgNoLookups=true --add-exports=java.base/sun.security.util=ALL-UNNAMED --add-opens=java.base/java.util.jar=ALL-UNNAMED -jar forge-1.16.5-36.2.42.jar nogui
```

Use these flags only on this server. They grant every classpath mod access to Java internals. Test a private copy of your modpack and back up your world and accounts before deploying. Both `online-mode` settings are supported. The online test checks the session challenge and stops before account verification.

> [!WARNING]
> **Minecraft 26.4 and 26.4.1** share the experimental Java 25 JARs in this release. The filename retains the `26.4.1` build target. For 26.4, check the jar metadata before deploying. Earlier 1.0.3 downloads only accept 26.4.1.

> [!TIP]
> **Why range jars?** Minecraft 26.0+ ships completely **unobfuscated code** and Fabric intermediary is deprecated for 26.x onwards (see [Fabric announcement](https://fabricmc.net/2025/10/31/obfuscation)). The Docker harness lists each supported release. Loader availability alone does not verify AuthCore runtime compatibility.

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
        RateLimit -->|No| Verify["Check the session according to mojang-auth"]
        Verify --> Policy{"Apply online-players or offline-players"}
        Policy -->|Denied| Reject["Disconnect with the configured reason"]
        Policy -->|Allowed| Eligibility{"Eligible for automatic sign-in?"}
    end

    subgraph AuthEval["2. Authentication & Verification"]
        Eligibility -->|Verified auth or eligible returning account| PassAuth["Grant account access"]
        Eligibility -->|Password or challenge required| PromptAuth["Restrict actions in the lobby and request credentials"]
        PromptAuth --> CaptchaCheck{"Risk Score Triggered?"}
        CaptchaCheck -->|High Risk| TaskCaptcha["Enforce Action Captcha\n(Sneak / Jump / Head Turn)"]
        CaptchaCheck -->|Normal| CredentialCheck["Verify Hash (Argon2id/BCrypt/SCrypt)\nOr TOTP 2FA / Email OTP"]
        TaskCaptcha --> CredentialCheck
    end

    subgraph SessionBind["3. Session Binding & In-Game Release"]
        CredentialCheck -->|Success| PassAuth
        PassAuth --> SessionIssue["Save eligible password links and publish SSO only with verified proof"]
        SessionIssue --> RestoreState["Restore Player Position, Inventory & Capabilities"]
        RestoreState --> InGame([Full Game Access Granted])
    end
```

---

## 🛡️ Detection Bypass Resistance

AuthCore deploys a **7-layer defense-in-depth security stack** that raises the cost of automated client bypasses, bot farms and credential stuffing:

| Layer | Mechanism | Threat Vectors Mitigated |
|:---:|:---|:---|
| **1. Session Binding** | Fresh verified identity, account, IP and password hash | Reuse of a name or IP without verified ownership |
| **2. Packet Sequence Validation** | Strict `HELLO` → `SETTINGS` → `READY` login state machine | Headless clients skipping initialization packets, out-of-order exploits |
| **3. Behavioral Profiling** | ClientGuard risk engine: client brand anomalies, ghost clients, tab probing | Macro injection, automated scanners, packet flooders |
| **4. Look-Pattern Analysis** | Camera rotation delta variance (coefficient of variation profiling) | Bots with frozen pitch/yaw or robotic linear camera movement |
| **5. Login Timing Distribution** | IP-level login timestamp CV analysis (60s rolling window, ≥3 samples) | Synchronized botnets, scripted credential stuffing bursts |
| **6. Farm Fingerprinting** | Detection of ≥3 distinct usernames connecting from identical IP within 5s | Distributed proxy rotators, mass alt farm coordination |
| **7. Login Intelligence** | Device fingerprints, GeoIP country alerts, and strict 2FA attempt limits (5/min/IP) | Account takeovers, credential reuse, brute-force attacks |

### Security controls
- **Fail-closed defaults**: When the proxy login gate is on, it refuses players whose session it cannot confirm. An empty `trusted-proxies` list turns proxy support off.
- **Account links** persist in the server database. No client keys or tokens are needed.
- **Rate limits** track repeated requests and expire old entries.
- **Lobby restrictions** apply at the packet and command dispatcher layers. Test both with your modpack.

---

## 🛠️ Commands

### Player Commands

| Command | Syntax & Usage | Purpose |
|:---|:---|:---|
| `/register` | `/register <password> [<confirm>] [<2fa>]` | Create and bind a new player account with password rules enforcement |
| `/login` | `/login <password> [<2fa>]` | Authenticate the account and exit the limbo lobby |
| `/account` | `/account logout` · `set-password <new>` · `codes` | Manage active sessions, update password, or generate one-time recovery codes |
| `/account` | `/account email <address>` · `nickname <name>` | Configure password recovery email or set localized display nickname |
| `/account` | `/account set-mode online\|offline confirm` | Toggle player's authentication mode between automatic Mojang login and password login |
| `/account` | `/account recover <email> [<code> <new-password>]` | Self-service password recovery via one-time SMTP email verification |
| `/account` | `/account unregister confirm` | Permanently wipe account credentials (subject to server policies) |
| `/discord` | `/discord link` · `/discord unlink` | Generate Discord account link code to link the account through your Discord bot and the web panel API |

### Admin Commands

> Players must authenticate first. Configure the permission node and fallback operator level per command in `commands.conf`. An explicit LuckPerms denial takes precedence. Console and other non-player sources use the configured permission level.

| Command | Syntax & Usage | Purpose |
|:---|:---|:---|
| `/authcore reload` | `/authcore reload` | Reload every configuration and locale file and restart the web panel. If a file is broken, the running settings stay active. Login policy changes need a restart |
| `/authcore validate` | `/authcore validate [premium\|hybrid\|proxy]` | Perform dry-run validation of configuration files and database connections |
| `/authcore compat` | `/authcore compat` | Check loader and optional integration status, including LuckPerms, Floodgate, Vanish and Carpet |
| `/authcore import` | `/authcore import authme <file>` | Import accounts from an AuthMe SQLite file. The source file is not changed, and old hashes are upgraded on login |
| `/authcore whois` | `/authcore whois <name\|uuid>` | Inspect detailed account state: UUID, registration date, 2FA status and last mode |
| `/authcore history` | `/authcore history <player>` | Inspect player's recent 10 login attempts with calculated risk scores and GeoIP data |
| `/authcore list` | `/authcore list players [page]` or `online-players`, `offline-players`, `sessions` | List accounts by mode or authenticated sessions, 20 per page |
| `/authcore invite` | `/authcore invite <player>` | Approve one registration for the current connection for five minutes |
| `/authcore destroy-session` | `/authcore destroy-session <player>` | End the local session, clear resume credentials and request Redis session and SSO removal |
| `/authcore set-password` | `/authcore set-password <player> <new>` *(alias: `resetpw`)* | Reset a password and end the session after the new credential is saved |
| `/authcore set-mode` | `/authcore set-mode online\|offline <player> confirm` | Override an account's authentication mode |
| `/authcore delete` | `/authcore delete player <player> confirm` | Delete an account and purge records from the database |
| `/authcore network-ban` | `/authcore network-ban <name> [minutes]` · `/authcore network-unban <name>` | Ban a player on every server that shares the Redis instance. Requires Redis |
| `/authcore set-spawn` | `/authcore set-spawn limbo <x> <y> <z>` | Set exact world coordinates for the unauthenticated limbo lobby |
| `/authcore backup` | `/authcore backup` · `export` | Create a SQLite snapshot or export the metadata of every account as JSON. The JSON omits credentials and cannot restore a login database |
| `/authcore maintenance` | `/authcore maintenance on\|off` | Toggle maintenance mode to restrict server access to administrators |
| `/authcore map-image` | `map-image show\|clear <player>` · `map-image qr <player> <text>` · `map-image captcha <player>` · `map-image captcha-verify <player> <code>` | Give a player a map showing a rendered 128x128 image (test pattern, a generated QR code, or a captcha code) and take it back; cleanup is automatic on logout/crash. Enabled by default (`lobby.map-image`) |
| `/authcore simulate` | `/authcore simulate` | Run the built-in self-test / simulation suite inside the live server (21 checks: hashing, live DB, landing geometry, landing clearance, restore health clamp, session flow, proxy gate, SRG runtime, bounded caches, map rendering, map give/take lifecycle, map content/QR/captcha, crash-snapshot serialization). **Owner-only and disabled by default** (`commands.admin.simulate`) |

---

## ⚙️ Configuration

AuthCore stores separate configuration files in `config/authcore/`. Keep the directory private because it can contain service credentials, backups and personal data.

| Configuration File | Domain Scope | Primary Settings |
|:---|:---|:---|
| `settings.conf` | Root Settings | `language`, `debug-mode`, `logging`, `cache-max-users`, schema `version` |
| `session.conf` | Session & Security | [Login rules](#login-modes-and-account-migration), `timeout-ms`, account locking, SSO, web panel, SMTP, ClientGuard |
| `lobby.conf` | Limbo Lobby & Captcha | Limbo restrictions, timeouts, action captcha tuning, anti-vibration intervals |
| `password-rules.conf` | Password Rules | Minimum length, required character classes, hashing algorithm (Argon2id/BCrypt) |
| `commands.conf` | Command Permissions | Command LuckPerms permission nodes and OP level overrides |
| `database.conf` | Database Storage | SQLite, MySQL, PostgreSQL and Redis connection settings |
| `ip-rules.conf` | CIDR IP Rules | One `allow`/`deny` rule per line - exact IPv4/IPv6 addresses or CIDR ranges (first match wins) |
| `messages.conf` or `messages-<lang>.conf` | Localization | [Login denials](#customizing-disconnect-messages), titles, action bars and chat text |

### Example Configuration Snippet

```hocon
# settings.conf
language = "en"              # en | zh | es | de | fr | pt | ru
cache-max-users = 20000      # Bounded LRU cache size

# session.conf
session {
    # Server online/offline mode is automatically detected from server.properties!
    online-players = auth
    offline-players = server
    mojang-auth = [session]
    premium-password-recovery = false  # Temporary offline access with [none] only
    timeout-ms = 3600000     # Ordinary reconnects only (60 minutes)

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
        https-enabled = true  # Default: HTTPS with a self-signed certificate
        https-port = 25571
        port = 25570          # Used only when https-enabled = false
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


---

## 🚦 Feature Setup at a Glance

All features in AuthCore are **modular and optional**. Zero setup is required for basic SQLite usage. Activate only what your network demands:

| Feature | Configuration Block | Rationale & Protection | Quick Setup Command / Key |
|:---|:---|:---|:---|
| **Human Action Captcha** | `lobby.captcha` | Challenges suspicious joins with movement tasks such as sneaking, jumping or looking around | `lobby { captcha { enabled = true } }` |
| **2FA / MFA (TOTP & Email)** | `session.authentication` | Shields high-value staff and player accounts from stolen/leaked passwords | `session { authentication { allow-t-o-t-p-support = true } }` (see the note below) |
| **Account Lock & Brute-Force** | `session.account-lock` | Halts dictionary attacks by temporarily locking accounts after repeated bad passwords | `session { account-lock { enabled = true } }` |
| **Linked sign-in** | `session.online-players` | Remember a verified profile after password login | `session { online-players = password-less }` |
| **ClientGuard Risk Engine** | `session.client-guard` | Detects macro injection, ghost clients, and packet floods using 0-100 risk scores | `session { client-guard { enabled = true } }` |
| **AuthIntelligence** | `session.auth-intelligence` | Identifies credential stuffing bursts, multi-account bot farms, and IP rotation | `session { auth-intelligence { ... } }` |
| **Lobby Help Dialog** (1.21.6+) | On by default | Shows password rules, privacy tips and the time limit to players who still need to log in or register | `lobby.conf` under `lobby.help-dialog` and `messages-<lang>.conf` under `prompt-user-help-dialog` |
| **Network Rate Limits** | `session.rate-limit` | Absorbs connection and login floods per IP address without crashing the main thread | `session { rate-limit { enabled = true } }` |
| **CIDR IP Rules** | `ip-rules.conf` | Explicitly whitelist or blacklist IPv4/IPv6 addresses and CIDR ranges (e.g. VPN/hosting ranges); any `allow` line switches to whitelist mode | `deny 45.155.0.0/16` · `deny 2001:db8::/32` |
| **Network-Wide SSO** | `session.sso` + Redis | Requires fresh identity verification and matching account, IP and password hash | `database { redis { enabled = true } }` + `session { sso { enabled = true } }` |
| **Web Administration Panel** | `session.web-panel` | Secure token-authenticated browser interface and REST API for remote management | `session { web-panel { enabled = true; token = "..." } }` |
| **Honeypot Scanner Trap** | `session.honeypot` | Listens on a dummy port, automatically trapping and blocking malicious network scanners | `session { honeypot { enabled = true; port = 25599 } }` |
| **Hybrid Auto-Login** | `session` | Allow eligible verified accounts to sign in automatically and require local passwords for unverified players | `session { online-players = auth, offline-players = password, mojang-auth = [session] }` |
| **Premium Skins (offline servers)** | `session.authentication` | Verified premium players get their real Mojang skin on offline-mode servers; the offline UUID and all player data stay untouched | `session { authentication { premium-skins = true } }` |
| **Premium Real UUID (offline servers)** | `session.authentication` | Opt-in: verified premium players join with their real Mojang UUID. Vanilla player data is moved once with `.authcore-bak` backups; data other mods store per UUID is not migrated - read the changelog notes first | `session { authentication { premium-real-uuid = false } }` |
| **Proxy Forwarding** | `session.proxy-support` | Unpacks the real client IP from BungeeCord / Velocity-legacy forwarding payloads, with trusted-source validation | `session { proxy-support { enabled = true; protocol = "auto"; trusted-proxies = ["10.0.0.5"] } }` |
| **Maintenance Mode** | `session.maintenance` | Restricts player access to administrators during database upgrades or server updates | `/authcore maintenance on` |
| **Automatic Whitelist** | `session.auto-whitelist` | Automatically whitelists players on the native vanilla whitelist once registered | `session { auto-whitelist { enabled = true } }` |
| **Shadow-Ban** | `session.shadow-ban` | Shows a generic disconnect reason for IP rule, network ban and new-country blocks, so the player does not learn why | `session { shadow-ban { enabled = true } }` |
| **Automated Backups** | `session.backup` | Periodically captures atomic backups of user credentials and database tables | `session { backup { interval-hours = 24; keep = 10 } }` |
| **Discord Linking** | No setting, needs Redis | A player runs `/discord link` and gives the code to your Discord bot, which completes the link through the web panel API | `/discord link` · `/discord unlink` |
| **Webhooks & Email Alerts** | `session.security` | Transmits real-time security alerts to Discord channels or admin inboxes | `session { security { webhook-url = "https://..." } }` |

> [!WARNING]
> **Check your 2FA setting.** 1.0.3 JARs downloaded before January 3, 2027 only read the spelling they generate, `allow-t-o-t-p-support`. Earlier versions of this page named `allow-totp-support`, which those JARs ignore without a message. The startup summary shows `2FA (TOTP) : ENABLED` when it is on. The current JARs accept both spellings.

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

- **Universal IP Forwarding**: Automatically parses BungeeCord and Velocity-legacy (`host\0ip\0uuid\0properties`) handshake payloads. The authentic remote IP address is immediately applied to GeoIP lookup, session validation, rate limiting, and login intelligence. Forwarded data is only accepted from an address in `trusted-proxies` (an empty list rejects every forwarded claim), because the handshake address is client-controlled.
- **Velocity Modern Forwarding**: not performed by AuthCore - pair it with FabricProxy-Lite (Fabric) or Proxy-Compatible-Forge (Forge/NeoForge), or use Velocity legacy (bungeecord) forwarding, which AuthCore reads natively. Setting `protocol = "velocity"` logs one startup notice so the gap is visible.
- **Cross-Mod Interop Channel (`authcore:auth`)**: Emits `AUTH_CHANGED|<uuid>|<username>|<1|0>` network packets on every 1.16-26.x loader, allowing AuthCore to run alongside foreign backend auth plugins.
- **Proxy Session Bridge (BungeeCord + Velocity)**: The bundled proxy plugin registers `authcore:auth` and `bungeecord:main` (subchannel `AuthCore`), consumes client-sent messages on them so they can never be spoofed or forwarded, and only accepts a well-formed `AUTH_CHANGED` with a canonical UUID.
- **Redis SSO** requires the same verified identity, address and shared account data on each backend. Explicit password policies and second-factor checks take precedence.
- **Protect the backend port**: AuthCore ignores forwarded data from untrusted addresses, but it does not refuse direct connections. Use a firewall so that only the proxy can reach the backend.
- **Player IDs**: AuthCore reads only the address from legacy forwarding, not the player UUID. If the proxy verifies Minecraft accounts, use modern forwarding with one of the mods above to keep the real UUIDs on the backend.
- **Update both sides together**: Use the same AuthCore build on the proxy and every backend.
- **Blocking Unauthenticated Transfers**: Off by default. Turn it on in `config/authcore-proxy.properties`, in the directory the proxy starts from, and restart the proxy:

```properties
# Players must log in before switching servers
block-unauthenticated=true
# Default: refuse when no session can be confirmed
fail-closed=true
# The proxy's name for the backend where players log in
auth-server=lobby
```

> [!NOTE]
> **Custom Redis writers:** the proxy only accepts session records in AuthCore's own format, `<8 hex digits of the server ID>:<player name>`, for example `deadbeef:Steve`. Anything else counts as not logged in. Keys expire after three minutes, and AuthCore refreshes them every minute while the player is online.

---

## ⚡ Performance

Account lookups use a UUID cache and a case-insensitive name index. A cache miss can require a database query. A single writer coalesces ordinary account updates. Registration and password resets wait for the database transaction. On a remote database, measure the latency of those operations before deployment.

The server tick handles scheduled work such as reminders and expiry. Login verification uses the I/O pool with up to four concurrent password checks. Size memory for the selected password algorithm as well as the game and other mods.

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
- **Unobfuscated 26.x Compatibility**: The 26.x jars use official Mojang names and need no remapping. The login protocol changed in 26.4. Use the dedicated experimental jars for 26.4 and 26.4.1.
- **Compatibility checks** cover login, commands, lobby movement, inventories and portal travel. Test your combination of mods and server settings before rollout.

---

## 🧑‍💻 Building From Source

Gradle toolchains auto-provision **JDK 17, 21, and 25** (one per version group), so any installed JDK 17+ can launch the build. If portable JDKs are preferred, run `test/install-java-and-provided-jars.sh` to install Adoptium JDKs and the vendored proxy/API jars automatically. See [CONTRIBUTING.md](CONTRIBUTING.md) for the full developer guide.

```bash
# Build all 15 release variants (jars staged automatically into dist/)
./gradlew buildAll

# Build the currently active variant (1.21.11-fabric)
./gradlew build

# Build a specific loader and version target
./gradlew :1.18.2-fabric:build      # -> authcore-1.16-1.18-fabric-1.0.3.jar
./gradlew :1.16.5-forge:build      # -> authcore-1.16.5-forge-1.0.3.jar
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

These Java 25 jars target 26.4.1 and also accept 26.4. The [January 2 release checks](#-security-testing) used local offline servers. Test your modpack on a disposable server before upgrading.

```bash
./gradlew --configure-on-demand :26.4.1-fabric:collectJar :26.4.1-forge:collectJar :26.4.1-neoforge:collectJar

# After building all three loaders (requires Docker)
test/docker/run-tests.sh --groups 26.4.1 --all
```

- **Built against**: Fabric Loader 0.20.1 with Fabric API 0.170.1, Forge 68.0.2 and NeoForge 26.4.1.7-beta.
- On offline servers with `mojang-auth=[session]`, AuthCore requests vanilla session verification for version 4 UUIDs. Some launchers send a random version 4 UUID even in offline mode. If the client reports **Invalid session**, use the password accounts settings above for a password-only server, or launch with the standard offline UUID. A failed verification never grants password access on that connection.
- For **Failed to verify username** with `online-mode=true`, sign back in through the launcher and retry against the same server with AuthCore temporarily removed on a test copy. Strict online mode uses vanilla verification. Enable AuthCore debug logging to see which login path was selected before the failure.

#### Troubleshoot a 26.4 or 26.4.1 login

Set `debug-mode=true` in `config/authcore/settings.conf`, restart, reproduce the issue once and search `logs/latest.log` for `[Login]` and the player name. The first line shows the active login settings and the UUID version. A version 4 UUID alone does not prove account ownership.

| Log message | What to check |
|---|---|
| `No session response received` | The client disconnected before answering. Check its log for an invalid session or network error. The server cannot see the client-side reason. |
| `No matching session was confirmed` | Sign back in through the launcher. On an offline server, check whether the launcher sent a random version 4 UUID and the configured session check requested verification. |
| `Authentication service unavailable` | Check the server's connectivity and authentication service status. |
| `Minecraft denied access at the whitelist` | Check the whitelist entry for the active profile. If you also see `session verified`, authentication succeeded. |

After testing, turn debug mode off and restart. Share only the relevant lines and remove player names, addresses and other identifying details.

A new offline player who needs to register can produce the following trace.

```text
[Login] Alex | +42 ms | checking server admission, including bans and whitelist
[Login] Alex | +46 ms | client acknowledged login, entering server configuration
[Login] Alex | entered play | online-mode=false, checking client and maintenance policy
[Login] Alex | account lookup in 2 ms | new player
[Login] Alex | identity | verified Java session=false, Bedrock=false, proxy support=false
[Login] Alex | entering restricted lobby | registration required
[Login] Alex | account state | SIGNED_OUT -> LIMBO
```

On a separate returning connection, `offline fingerprint matched (unverified)` means the stored fingerprint matched. It does not confirm Minecraft account ownership. During an outage, look for `Session unavailable | attempting fallback` and `Session fallback` to see which route ran and whether it received a response.

If the trace ends at server configuration, check the loader's network messages before troubleshooting passwords. In `LIMBO`, look for registration, password or second-factor checks. `AUTHENTICATED` confirms that AuthCore granted access. A return to `SIGNED_OUT` ends the session.

NeoForge 26.4.1.7-beta and 26.4.1.9-beta can disconnect vanilla clients during configuration when two threads update `neoforge:vanilla_filter` concurrently. The AuthCore NeoForge 26.4.x JAR schedules that update on the connection’s Netty thread. If you still see this error, include the loader version and the first exception from the server log when reporting it.

---

## 🧪 Security Testing

The current release passes **459 security and logic checks** and **215 migration and localization checks** on 1.21.11 Fabric. The [test harness](test/README.md) also covers credential privacy, session state and permission mapping.

For the first January 2 build, all [100 local server combinations](test/verified-1.0.3.csv) passed 21 simulation checks each, registration, three matching fingerprint returns, password challenges after changing settings or brand, post-disconnect memory checks and clean shutdown. These tests used synthetic offline clients. They did not test live Microsoft sign-in or long-term memory stability.

The current build with the audit fixes ran on the same 100 server combinations in Docker on January 2, 2027. Every server started without AuthCore errors and passed the admin command, web panel, honeypot and 21 simulation checks. This run used no game client, so it did not repeat the registration and fingerprint tests. The fixes were also checked against PostgreSQL 16 and Redis 7. Live Velocity 3.5.1, Velocity 4.4.2 and BungeeCord proxies passed login gate, address forwarding and server switch checks with Fabric 1.20.1 or 1.20.4 backends and offline accounts. Proxies that verify Microsoft accounts have not been tested with them.

```bash
# Select a JDK for the target. These examples use Java 25.
bash test/run-security-tests.sh 26.3-fabric --migration
bash test/run-security-tests.sh 26.4.1-fabric --migration
bash test/run-security-tests.sh 26.4.1-forge --migration
bash test/run-security-tests.sh 26.4.1-neoforge --migration

# Build all 15 JARs, including the dedicated Forge 1.16.5 build.
./gradlew buildAll
```

Audited components include:
- **Hashing Algorithms**: Argon2id, BCrypt, SCrypt, PBKDF2, SHA-256, SHA-512, and legacy hash transparent auto-upgrading.
- **Cryptographic Security**: CSPRNG salt uniqueness, constant-time comparisons, and timing leak prevention.
- **Exploit & Abuse Defenses**: Captcha state machine lifecycle, SMTP token expiry, camera look-pattern variance, and bot farm concurrency detection.
- **Proxy Security**: Trusted-proxy source validation, spoofed-forwarding rejection, fail-closed empty trust lists, and a client-spoofing guard on the interop plugin-message channels.
- **Session State & Privacy**: Session expiry and malformed-message rejection, plus checks that passwords, 2FA secrets and email addresses stay out of prompts, login history and logs.
- **Migration tests** cover PlayerEntryV1 imports, replay, transaction rollback, credential changes, snapshots and split configuration upgrades.
- **Map images (new)**: palette discovery, map-data round-trip, locked-map behaviour, the give/take lifecycle (death, offhand, crash recovery, rate limits), an in-mod QR encoder verified against two independent decoders, captcha single-use/expiry/attempt limits, and the input bounds of every entry point. The map-content path is pure computation over bounded inputs - no file, network, process or reflection access and no client-controlled input - so it adds no RCE or bypass surface; QR payloads are never logged.

---

## 🐳 Docker Verification (Host Tests)

The Docker harness boots selected Minecraft server versions in Eclipse Temurin containers. Use a disposable environment. The tests accept the Minecraft EULA and download server dependencies.

```bash
# Execute smoke matrix across all loader targets
test/docker/run-tests.sh --smoke

# Run all 100 version and loader combinations
test/docker/run-tests.sh --all

# Run specific version brackets
test/docker/run-tests.sh --groups 1.16-1.18 --java 17
test/docker/run-tests.sh --groups 1.20.2-1.21 --java 21
test/docker/run-tests.sh --groups 26.1-26.3 --java 25
test/docker/run-tests.sh --loaders forge --all      # all 34 Forge versions
```

Each automated test validates:
1. Server startup and log checks for unexpected errors and warnings.
2. Banner accuracy (compiled version string, target loader, and Java runtime).
3. Admin console command execution (`/authcore validate`, `/authcore reload`, `/authcore backup`).
4. Configuration generation, SQLite database initialization, and network port binding.
5. The in-mod simulation suite (**21/21 checks**): hashing, live database, landing geometry, landing clearance, restore health clamp, session flow, proxy gate, SRG runtime, bounded caches, map rendering, the map give/take lifecycle, map content/QR/captcha and crash-snapshot serialization.

Seven build targets produce 15 jars. The full matrix schedules 100 combinations across 42 Minecraft releases. Preview the selection with `bash test/docker/run-tests.sh --list --all` or run both 26.4.x versions with `--groups 26.4.1 --all`. Repeat with `AUTHCORE_ONLINE_MODE=true` to check strict online startup. These tests do not establish ownership of a paid account or verify a live Bedrock connection.

---

## 📚 Documentation

| Task | Guide |
|---|---|
| Choose a release | [Jar matrix](#-which-jar-do-i-need) · [Tested configurations and test commands](test/README.md) |
| Configure a server | [Login policies](#login-modes-and-account-migration) · [Configuration files](#%EF%B8%8F-configuration) · [Features](#-feature-setup-at-a-glance) |
| Upgrade or migrate | [Changelog](changelogs/changelog.md) · [Account migration](#login-modes-and-account-migration) |
| Build an integration | [API source](src/main/java/in/potenfyr/authcore/api/AuthCoreApi.java) · [Contributing](CONTRIBUTING.md) |
| Report a vulnerability | [Private reporting instructions](SECURITY.md) |

---

## ❓ FAQ

<details>
<summary><b>Can offline and premium players both play on an online-mode server?</b></summary>
<br>
For direct mixed access, use <code>session.offline-players=password</code> and choose <code>session.online-players=auth</code>, <code>password-less</code> or <code>password</code>. Online mixed access requires a compatible hook and <code>enforce-secure-profile=false</code>. See the <a href="#login-modes-and-account-migration">login modes</a> before changing existing servers.
</details>

<details>
<summary><b>Does AuthCore work in LAN or offline test environments?</b></summary>
<br>
Yes. Private and loopback IP addresses (<code>127.0.0.1</code>, <code>10.x.x.x</code>, <code>192.168.x.x</code>) are never forwarded to external Mojang or GeoIP APIs. The server boots without requiring active internet connectivity.
</details>

<details>
<summary><b>Are there known incompatibilities with other mods?</b></summary>
<br>
Run <code>/authcore compat</code> and rehearse your modpack on an isolated server. Check Vanish visibility during login and after logout, Carpet actors and staff permissions. On 26.4.1, the shared command parser can display a command even if execution is denied.
</details>

<details>
<summary><b>Can multiple servers share a single player credentials database?</b></summary>
<br>
Yes. Configure shared MySQL or PostgreSQL in <code>database.conf</code>. For optional single sign-on, enable <code>database.redis.enabled</code> in <code>database.conf</code> and <code>session.sso.enabled</code> in <code>session.conf</code>. Verify the trust policy and Redis availability on every backend.
</details>

<details>
<summary><b>Do players need to install client mods to connect?</b></summary>
<br>
No. AuthCore operates 100% server-side. Players connect using vanilla Minecraft clients or standard modded clients without installing any additional client-side software.
</details>

---

## 🗺️ Roadmap

- [x] **Universal Multi-Loader Support**: One codebase targeting Fabric, Forge, and NeoForge across 1.16 → 26.4.1.
- [x] **7-Layer Defense-in-Depth**: Behavioral profiling, packet state machines, look-pattern analysis, and honeypots.
- [x] **Multi-Factor Authentication**: TOTP authenticator apps, backup recovery codes, and one-time SMTP email verification.
- [x] **Anti-Abuse Engine**: Brute-force lockouts, dynamic action captchas, CIDR IP filters, and shadow-bans.
- [x] **Enterprise Storage**: High-performance SQLite (WAL), MySQL, PostgreSQL, and Redis SSO event buses.
- [x] **Browser Web Panel**: Token-authenticated REST administration interface with live server status.
- [x] **Proxy Parity**: Legacy BungeeCord / Velocity forwarding with trusted-source validation, a working `AUTH_CHANGED` proxy bridge on both proxies, and fail-closed enforcement.
- [x] **Automated tests** cover security, migrations, credential privacy, in-server simulation and the [loader matrix](test/README.md#matrix).
- [x] **Split Configuration Architecture**: Separate domain configs (`lobby.conf`, `session.conf`, `database.conf`) with automatic legacy migration.

---

## 🤝 Community & Contributing

We warmly welcome community contributions, bug reports, and feature proposals!

- **Found a bug?** Please [open a GitHub Issue](https://github.com/PotenFYR-Studios/AuthCore/issues/new/choose) using the bug report form; include your AuthCore version, loader, and Minecraft/Java versions.
- **Have an idea?** Open a feature request issue or start a thread in [Discussions](https://github.com/PotenFYR-Studios/AuthCore/discussions).
- **Want to submit code?** Read [CONTRIBUTING.md](CONTRIBUTING.md) first; it covers the Stonecutter workspace, real build/test commands, branch guidance, and PR expectations, then fork and open a Pull Request.
- **Found a security vulnerability?** Do **not** open a public issue; follow [SECURITY.md](SECURITY.md) and report it privately.
- **Need help with setup?** Join [PotenFYR Studios on Discord](https://discord.gg/3G558gAbzZ). Include the loader, Minecraft version and jar filename. Remove passwords, tokens and player addresses from logs before sharing them.

<div align="center">

[![Discord Server](https://img.shields.io/badge/Discord-Community_Server-5865F2?style=for-the-badge&logo=discord&logoColor=white&labelColor=1c1e26)](https://discord.com/invite/3G558gAbzZ)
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

See both files for the full license terms.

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

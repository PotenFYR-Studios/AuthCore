# AuthCore test suite

Two independent verification layers, both runnable from Docker with zero local
toolchain (or from a local JDK if you have one):

## 1. Security / business-logic tests - `test/run-security-tests.sh`

Compiles `test/security-src` against the EXACT classpath of a built variant
(exported by the Gradle task `exportSecurityTestLibs`) and runs the security +
migration assertions on the host JVM. With `--migration`, the suite also checks PlayerEntryV1 fixtures, password rollback and session revocation, SQLite snapshots and LuckPerms permission previews.

```bash
test/build.sh                          # build all variants (docker, temurin)
bash test/run-security-tests.sh 26.3-fabric --migration # JDK 25, Git Bash on Windows
```

The runner defaults to 1.21.11-fabric. It runs Gradle compileJava and exports the selected variant dependencies into its own directory before compiling tests. Set JAVA_HOME to the matching JDK. No manual provided-JAR bootstrap is needed.

To test the packaged jar, set `AUTHCORE_TEST_JAR=dist/authcore-26.1-26.3-fabric-1.0.3.jar` before the Git Bash command. To exercise vanilla online startup, run `AUTHCORE_ONLINE_MODE=true bash test/docker/run-tests.sh --groups 26.1-26.3`. The default is offline. Add `--all` to cover every verification version in that group. Use `--groups 26.4.1` to isolate the three experimental jars.

For 26.4 and 26.4.1, build the three dedicated jars with the command in [the README](../README.md#experimental-minecraft-2641). Run these three cases in an isolated Docker environment.

```bash
bash test/docker/run-tests.sh --groups 26.4.1 --all
AUTHCORE_ONLINE_MODE=true bash test/docker/run-tests.sh --groups 26.4.1 --all
AUTHCORE_ONLINE_MODE=true AUTHCORE_HYBRID=true bash test/docker/run-tests.sh --groups 26.4.1 --all
```

The harness waits for the maintenance cycle, then sends two synthetic login hellos over loopback. It checks that a premium claim always receives a challenge, and that the whitelisted offline identity receives a challenge only under strict online policy. The clients disconnect before session verification or gameplay. The hybrid case requires `AUTHCORE_HYBRID=true` with `AUTHCORE_ONLINE_MODE=true`. Before the in-server simulation, the harness waits for the tagged zombie and cow to be visible to the entity selector.

The migration CI job creates disposable MySQL 8.4 and PostgreSQL 16 services. See `RemoteMigrationTest.java` for the schema, read-only account, denied update, rollback, retry and replay assertions. Never run the fixture setup with production credentials.

Coverage includes password hashing (all algorithms plus legacy/AuthMe import
fallbacks), password generation, email recovery anti-abuse (account-bound codes), rate limiter (bucket isolation, sliding window, IPv6 /64), proxy
IP-forwarding spoof guard, trusted-proxy source + IPv4/IPv6 CIDR validation, ip-rules parsing, Velocity modern
forwarding (HMAC), proxy auth gate (fail-closed), proxy config parsing strictness,
interop message parsing (proxy <-> backend), proxy-side session cache, device
fingerprints, attestation keys, concurrent-farm / look-pattern / login-timing bot
detection, packet-sequence validation, Minecraft version detection, and the premium identity
rules for offline-mode servers (real-UUID decision, in-file UUID rewrite, player-data move).

## 2. Docker host-compatibility harness - `test/docker/run-tests.sh`

Boots REAL Minecraft servers (Fabric / Forge / NeoForge) with the AuthCore jar
in isolated containers - one container per (version, loader), the whole matrix
IN PARALLEL - on the official **eclipse-temurin** JRE images (17 / 21 / 25,
matching each Minecraft version group).

Every container provisions itself (Fabric server launcher from the Fabric
meta API, Fabric API from Modrinth, pinned Forge/NeoForge installers from
their mavens - cached in `test/docker/.cache`) and verifies AuthCore works as
intended:

- mod loads with **no errors and no warnings** (curated severity scan)
- the **banner shows correct information**: AuthCore version matches the
  built jar, detected Minecraft matches the tested version, security summary
  printed, and the banner carries REAL loaded data (Minecraft version, database
  type - no unfilled `{}` placeholders)
- **server-type auto-detection works**: the mod reports the real offline/online
  mode from `server.properties`
- **admin commands execute**: `reload`, `list players`, `list online-players`,
  `list offline-players`, `validate`, `backup`, `maintenance on/off`
- startup artifacts exist: `settings.conf`, `messages.conf`, SQLite database
- **password-history schema is created**: the `PASSWORD_HISTORY` table and its
  `uuid` index exist in the boot-created database (dialect-aware DDL)
- **new config keys are generated**: `session.honeypot.host` (bind address) is
  present in the written `session.conf`
- **functional integration checks** (every container, opt out with
  `AUTHCORE_FUNCTIONAL=0`): the harness pre-enables the web admin panel and the
  honeypot for the first boot, then exercises the real code paths:
  - web panel auth: unauthenticated request -> 401, valid bearer token -> 200
  - web panel CORS: a cross-origin request must NOT receive a wildcard grant
  - Discord linking: a bare link code without the real `discordId` is rejected
  - in-mod simulation suite (`/authcore simulate`, owner-only and disabled by default, **20
    checks**): real hash/verify with the configured algorithm, live `PASSWORD_HISTORY` round-trip on
    the actual database, rate-limiter eviction, landing/support geometry with dummy block columns,
    the landing-clearance rule (decorated/partial blocks are landable, full blocks are not) and the
    restore-health clamp (dead/NaN/oversized snapshot values),
    the config mapping, a join -> limbo -> guard session simulation (dummy user + real summoned
    entity targets), a proxy-gate simulation (dummy proxy config, session cache,
    fail-closed/fail-open), an SRG/Forge runtime simulation (dummy command sources with unreachable
    mapping names), a real map-image render check (runtime-discovered colour palette, exact map-data
    round-trip, locked map that terrain cannot re-colour), a map give/take lifecycle simulation with
    a dummy inventory (give, replace, moved slot, restore, death/no-dupe, offhand, crash recovery,
    rate limit, config kill-switch), a map-content simulation (QR codes rendered through the map
    palette and sampled module-by-module back to the original matrix, captcha/label glyphs sampled
    cell-by-cell, the captcha state machine - single use, attempts, expiry - and the input bounds of
    every entry point), a sanitizer simulation (log injection, username/Discord validation, path
    traversal), a lobby packet-policy simulation (blocked/allowed matrix for every guarded packet
    action and a malformed action) and a concurrency simulation (8 threads hammering the shared
    limiters/caches while asserting no failures, bounded state and exactly-one captcha verification) -
    every check must pass inside the live server JVM.
    The in-mod QR encoder is additionally cross-checked outside the game against two independent
    decoders (zxing-cpp and OpenCV): 960 pinned version/ECC/mask matrices plus real-world payloads
    (Discord invite, `otpauth://` URL, UTF-8 text) all decode to the exact input, and four matrices
    are pinned as SHA-256 regression goldens in the suite.
  - honeypot: honours the configured bind address, bans the source IP once and
    dedupes repeat hits (no duplicate rule lines)
- the game port actually listens

Every boot also fails on mixin application errors/warnings, so the per-version,
per-loader mixin targets are exercised on every endpoint.

```bash
test/build.sh                        # jars first (or --jar <path>)
test/docker/run-tests.sh             # smoke: every group's BUILD target (14 runs)
test/docker/run-tests.sh --all       # full verify matrix (all range endpoints)
test/docker/run-tests.sh --list --all  # preview without Docker or built jars
test/docker/run-tests.sh --list --versions 1.20.3,1.21.8,26.4
test/docker/run-tests.sh --groups 1.20.2-1.21 --loaders fabric
test/docker/run-tests.sh --parallel 6 --timeout 600
test/docker/run-tests.sh clean       # wipe caches + work dirs + reports
```

Requires: Docker, bash 4+, jq (`winget install jqlang.jq` on Windows;
preinstalled on GitHub runners).

Reports: `test/docker/report/<timestamp>/report.md` + `report.json` + per-run
server logs (`logs/<mc>-<loader>/`), with `latest.md`/`latest.json` copies at
`test/docker/report/`.

## Matrix

Each row in `test/docker/versions.json` represents a build target. `--all` schedules the endpoints below. Use `--versions` for additional candidates. A loader pin identifies an available installer and does not establish runtime compatibility.

| Range         | Build target | Loaders                 | Verify endpoints                | Java |
|:--------------|:-------------|:------------------------|:--------------------------------|:-----|
| 1.16-1.18     | 1.18.2       | Fabric, Forge           | 1.16.5, 1.17.1, 1.18.2          | 17   |
| 1.19-1.20     | 1.20.1       | Fabric, Forge           | 1.19.2, 1.19.4, 1.20.1          | 17   |
| 1.20.2-1.20.4 | 1.20.4       | Forge                   | 1.20.2, 1.20.4                  | 17   |
| 1.20.2-1.21   | 1.21.11      | Fabric, Forge, NeoForge | 1.20.6, 1.21.1, 1.21.5, 1.21.11 | 21   |
| 26.1-26.3     | 26.3         | Fabric, Forge, NeoForge | 26.1, 26.1.1, 26.1.2, 26.2, 26.3 | 25   |
| 26.4.1        | 26.4.1       | Fabric, Forge, NeoForge | 26.4, 26.4.1                    | 25   |

Forge has three ranges between 1.19 and 1.21 because its runtime names changed twice: SRG
names with the pre-1.20.2 login flow (1.19-1.20.1), SRG names with the reworked login flow
(1.20.2-1.20.4), and Mojang names from 1.20.6 on. The 1.21.11 build group uses the narrower `1.20.6-1.21` Forge filename. `--groups 1.20.6-1.21` still selects only Forge. For 1.20.2 through 1.20.4, select the earlier Forge group. The `26.4.1` group retains its build target name and runs both protocol 778 (26.4) and 779 (26.4.1) with `--all`.

The full matrix schedules **45 version and loader combinations** across six groups. Two legacy combinations are excluded. Forge 1.16.5 cannot start on Java 17 at all
(a pristine server without any mod dies in ModLauncher), and Forge 1.17.1 has no jar-in-jar
support, so the bundled libraries cannot load - use the Fabric jar on 1.16 / 1.17.

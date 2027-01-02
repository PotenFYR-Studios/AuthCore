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
fingerprints, verified login bindings, concurrent-farm / look-pattern / login-timing bot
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
per-loader mixin targets are exercised on every selected version.

```bash
test/build.sh                        # jars first (or --jar <path>)
test/docker/run-tests.sh             # smoke: every group's BUILD target (15 runs)
test/docker/run-tests.sh --all       # all 100 combinations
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

The seven build targets produce 15 jars. `--all` schedules **100 combinations across 42 Minecraft releases**. Fabric covers all 42, Forge covers 34 and NeoForge covers 24. CI runs the full matrix before publication. Use `--versions` to select a subset. See [versions.json](docker/versions.json) for exact loader pins.

| Group | Target | Fabric | Forge | NeoForge | Java | Cases |
|:------|:-------|:-------|:------|:---------|-----:|------:|
| 1.16.5 | 1.16.5 | - | 1.16.5 (experimental) | - | 17 | 1 |
| 1.16-1.18 | 1.18.2 | 1.16 through 1.18.2 | 1.17.1 through 1.18.2 | - | 17 | 15 |
| 1.19-1.20 | 1.20.1 | 1.19 through 1.20.1 | 1.19 through 1.20.1 | - | 17 | 14 |
| 1.20.2-1.20.4 | 1.20.4 | - | 1.20.2 through 1.20.4 | - | 17 | 3 |
| 1.20.2-1.21 | 1.21.11 | 1.20.2 through 1.21.11 | 1.20.6 through 1.21.11 except 1.21.2 | 1.20.2 through 1.21.11 | 21 | 46 |
| 26.1-26.3 | 26.3 | 26.1 through 26.3 | 26.1 through 26.3 | 26.1 through 26.3 | 25 | 15 |
| 26.4.1 | 26.4.1 | 26.4 and 26.4.1 | 26.4 and 26.4.1 | 26.4 and 26.4.1 | 25 | 6 |

The 1.16.5, 1.18.2 and 1.20.1 Forge builds package libraries directly because Forge 36 through 39 lack JarJar and Forge 41 fails to open nested jars on dedicated servers. CI runs `LegacyForgeJarTest.java` on Java 17 with just the finished jar to check the manifest, Configurate, all three JDBC drivers and an in-memory SQLite query. The [Forge 1.16.5 build](../README.md#experimental-forge-1165) requires extra Java 17 flags. CI checks protocol 754 in offline and online modes with Forge 36.2.42.

The login flow changed in 1.20.2 and Forge switched from SRG to Mojang names in 1.20.6. The 1.21.11 group shares a test job across loaders while keeping the narrower `1.20.6-1.21` Forge filename. `--groups 1.20.6-1.21` still selects only Forge. For Forge 1.20.2 through 1.20.4, use `--groups 1.20.2-1.20.4`. The `26.4.1` group tests protocols 778 and 779 with `--all`.


### Offline fingerprint checks

The migration suite checks exact matches, revocation, missing client data and separation from verified links.
Run `in.potenfyr.authcore.mixin.ClientDetailsTest` separately with the mapped 26.3 classes, test server stub
and test libraries. It feeds real settings and brand packets in both orders and checks that captures stay
connection-local and disabled by default and behind a proxy. This does not apply the mixin at runtime.


### Local 1.0.3 server verification (January 2, 2027)

[Results and SHA-256 hashes](verified-1.0.3.csv) cover 42 Fabric, 34 Forge and 24 NeoForge boots, one at a time on Windows. Each row identifies the exact JAR, loader and Java major version. Fabric 1.16.4 used Fabric API `0.42.0+1.16` after `0.29.3+1.16` retained login listeners. NeoForge 26.4.1 also passed separate repeat runs on 26.4.1.7-beta and 26.4.1.9-beta.

Each fresh loopback server ran config validation and 21 simulation checks. A local protocol client registered with a password, then reconnected five times with the same offline UUID and IP. Matching settings and brand resumed the account three times. Changing the view distance or brand separately kept the account in the restricted lobby. Each server saved and exited cleanly.

The histogram columns show live counts after forced GC before login, after two disconnects, after six and, when needed, after cooldown. The final sample had no ClientGuard profiles, player and listener counts within the warm baseline, and less than 32 MiB of heap growth over the second sample. This short retention check does not establish long-term memory stability. These runs used synthetic offline clients. They did not exercise signed Microsoft sessions or prove ownership of an offline identity.

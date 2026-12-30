# AuthCore 1.0.3 local compatibility results

2026-12-29 · Windows · Gradle 9.7.1

All 14 Gradle targets built. Each ran 357 logic checks, 18 migration checks and
the standalone AuthStateTest with its own classpath and isolated test configuration.
All three suites passed on each target. The suites use a stub AuthCoreServer.

| Build target | Java | Fabric | Forge | NeoForge |
|---|---:|---|---|---|
| 1.18.2 | 17 | Fallback | Fallback | — |
| 1.20.1 | 17 | Fallback | Fallback | — |
| 1.20.4 | 17 | — | Fallback | — |
| 1.21.11 | 21 | Help passed | Bootstrap blocked | Bootstrap blocked |
| 26.3 | 25 | Help passed | Help passed | Bootstrap blocked |
| 26.4.1 | 25 | Help passed | Help passed | Bootstrap blocked |

The cells record the additional dialog check. A dash means no dedicated build.
All jars contained the expected loader metadata, mixin configuration, proxy
descriptors, session cache and lobby policy. Lobby bytecode matched the target
Java version. All five fallback jars omitted the native dialog class.

The standalone help check bootstrapped Minecraft registries, constructed the
help button and verified that it opens a dismissible notice with no inputs,
pause or action on Done. It did not render the screen or simulate a login.
On 1.21.11 Forge, Minecraft initialization raised NoSuchMethodError for the
ByteBufCodecs$11 constructor. NeoForge required an active FML loader on all
three versions. These failures occurred before the AuthCore helper ran.
The compiled helper was byte-identical across loaders for each game version
before remapping. This does not establish runtime compatibility.

## Runtime verification outstanding

No dedicated server or client was launched. Docker and Podman were unavailable.
The [host matrix](docker/versions.json) includes these additional endpoints
beyond the build targets above.

| Loader | Additional unbooted matrix endpoints |
|---|---|
| Fabric | 1.16.5, 1.17.1, 1.19.2, 1.19.4, 1.20.6, 1.21.1, 26.1.2, 26.2 |
| Forge | 1.19.2, 1.19.4, 1.20.2, 1.20.6, 1.21.1, 1.21.5, 26.1.2, 26.2 |
| NeoForge | 1.20.6, 1.21.1, 26.1.2, 26.2 |

Forge 1.16.5 and 1.17.1 were excluded from this earlier run. See the [current matrix](README.md#matrix). Other in-range
patches, including the 1.21.6 dialog boundary, NeoForge 1.20.1 using the Forge
jar, snapshots, BungeeCord and Velocity were not run. In particular, confirm
that pre-1.21.6 servers using the 1.21.11 range jar fall back to chat, and
that dismissing help never unlocks the lobby or restarts the timeout.

Gradle reported remapping warnings for performCommand, handleNetherPortal and
method_18379. Verify command and portal mixin application during server startup.
26.4.1 remains experimental and requires its dedicated jars. The local staging
build uses vanilla session authentication for premium claims.

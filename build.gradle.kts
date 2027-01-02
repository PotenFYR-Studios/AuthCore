// ============================================================================
// AuthCore - central build script (shared by every Stonecutter variant).
//
// This file is evaluated once per generated variant project in versions/<mc>-<loader>/.
// Everything that differs per variant is derived from `stonecutter.current`:
//   - version group / range label (jar naming)
//   - Java level + mixin compatibility level
//   - loader-specific dependencies
//
// Stonecraft wires the game/loader/mappings dependencies from the per-version
// files in versions/dependencies/<mc>.properties - this file only adds the
// third-party libraries and loader-specific extras.
// ============================================================================

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import net.fabricmc.loom.task.RemapJarTask
import gg.meza.stonecraft.mod
import java.util.Properties

plugins {
    id("gg.meza.stonecraft")
    id("com.gradleup.shadow") version "9.6.1" apply false
}

// ----------------------------------------------------------------------------
// Variant identification
// ----------------------------------------------------------------------------

// Loader name = the part after the last dash of the variant directory name,
// e.g. versions/1.21.11-fabric -> "fabric".
val loader: String = project.name.substringAfterLast("-")

// Range label of the released jar, e.g. "1.19-1.21" for the 1.21.11 build.
// A single jar supports the whole range - verified by the Docker host-test
// harness (test/docker) on every range endpoint.
//
// FUTURE-SNAPSHOT SUPPORT: everything from 26.x on is the unobfuscated era with stable
// Mojang names, so a FUTURE major line (e.g. building against a 27.0 snapshot) is
// detected dynamically and gets its own open-ended label ("<version>+") instead of
// being silently mislabeled as 26.1-26.3. The three known groups keep their historical
// jar names so the host-test harness and release tooling stay stable.
// NOTE: stonecutter.current.parsed is a ParsedVersion (comparable against strings);
// it must NOT be annotated as String.
val parsedVersion = stonecutter.current.parsed
val gameVersion = stonecutter.current.version
if (gameVersion == "26.4.1") {
    // Loom 1.17 cannot parse Mojang's LWJGL suffix. Keep vanilla libraries for this server build.
    net.fabricmc.loom.LoomGradleExtension.get(project).libraryProcessors.set(emptyList())
}
val modernEra: Boolean = parsedVersion >= "26"
val knownModernLine: Boolean = parsedVersion < "26.4"
// 1.19 - 1.20.1 has its own group (build target 1.20.1): 1.20.2 reworked the login /
// configuration phase and renamed or re-typed most of the methods AuthCore hooks, so a jar built
// for 1.21.11 silently lost a dozen injections there, and legacy Forge (SRG runtime names, the
// loader of most large modpacks) could not load a jar remapped for NeoForge at all.
val midEra: Boolean = parsedVersion >= "1.19" && parsedVersion < "1.20.2"
// Forge splits the 1.20.2 - 1.21 range in two, because its runtime names changed in the middle:
// 1.20.2 - 1.20.4 still run on SRG names and Java 17 (build target 1.20.4), while 1.20.6+ runs on
// Mojang names and Java 21 (build target 1.21.11; Forge skipped 1.20.5). No single jar can load
// on both, so each half is its own released jar with its own label.
val forgeSrgTail: Boolean = loader == "forge" && parsedVersion >= "1.20.2" && parsedVersion < "1.20.5"
val forgeMojangEra: Boolean = loader == "forge" && parsedVersion >= "1.20.5" && parsedVersion < "26"
val rangeLabel: String =
    when {
        parsedVersion < "1.17" -> "1.16.5"
        parsedVersion < "1.19" -> "1.16-1.18"
        midEra -> "1.19-1.20"
        forgeSrgTail -> "1.20.2-1.20.4"
        forgeMojangEra -> "1.20.6-1.21"
        parsedVersion < "26" -> "1.20.2-1.21"
        knownModernLine -> "26.1-26.3"
        gameVersion == "26.4.1" -> gameVersion
        else -> "$gameVersion+"
    }

// Minecraft version range declared in fabric.mod.json / mods.toml, so Modrinth
// resolves the exact supported versions instead of "*" (which Modrinth reads as
// "all versions"). Mirrors `rangeLabel` above and the ranges verified by
// the test/docker harness.
//   - Fabric (fabric.mod.json depends.minecraft): Modrinth matches this with
//     npm-semver `satisfies`; a bare dash like "1.19-1.21.11" parses as a
//     prerelease tag and matches NOTHING (Modrinth then pre-selects no versions
//     and the grid shows the full list). ">=1.19 <=1.21.11" is valid for both
//     npm-semver and the Fabric loader's own VersionPredicateParser.
//   - Forge/NeoForge (mods.toml versionRange): maven bracket syntax "[min,max]".
//
// 26.4 replaced the login protocol and dispatcher API despite stable Mojang names.
val minecraftRangeMin: String =
    when {
        parsedVersion < "1.19" -> "1.16"
        midEra -> "1.19"
        parsedVersion < "26" -> "1.20.2"
        knownModernLine -> "26.1"
        gameVersion == "26.4.1" -> "26.4"
        else -> gameVersion // future line: the built version is the minimum
    }
val minecraftRangeMax: String? =
    when {
        parsedVersion < "1.17" -> "1.16.5"
        parsedVersion < "1.19" -> "1.18.2"
        midEra -> "1.20.1"
        forgeSrgTail -> "1.20.4"
        parsedVersion < "26" -> "1.21.11"
        gameVersion == "26.4.1" -> gameVersion
        else -> null
    }
val minecraftRange: String =
    if (modernEra && knownModernLine) ">=$minecraftRangeMin <26.4"
    else if (minecraftRangeMax == null) ">=$minecraftRangeMin"
    else ">=$minecraftRangeMin <=$minecraftRangeMax"
// Stock Forge 1.16.5 requires extra Java 17 module options.
val forgeMinecraftMin: String =
    when {
        mod.isForge && parsedVersion < "1.17" -> "1.16.5"
        mod.isForge && parsedVersion < "1.19" -> "1.17.1"
        forgeMojangEra -> "1.20.6"
        else -> minecraftRangeMin
    }
val minecraftRangeForge: String =
    if (modernEra && knownModernLine) "[$forgeMinecraftMin,26.4)"
    else if (minecraftRangeMax == null) "[$forgeMinecraftMin,)"
    else if (forgeMinecraftMin == minecraftRangeMax) "[$forgeMinecraftMin]"
    else "[$forgeMinecraftMin,$minecraftRangeMax]"

// Dependency pins of the current variant (versions/dependencies/<mc>.properties)
// - used to declare accurate loader/API requirements in fabric.mod.json.
val variantDependencies = Properties().apply {
    rootProject.file("versions/dependencies/${stonecutter.current.version}.properties")
        .inputStream().use { load(it) }
}

// Precise loader minimums (maven range syntax) declared in mods.toml so the loader
// resolves the exact supported range. IMPORTANT: the minimum is the FIRST version that
// supports the group's LOWEST Minecraft version - never the build target, otherwise a
// server on an in-range version (e.g. 26.1 with the 26.3-built jar) is rejected.
//   G1 (1.16-1.18): Forge 37.1.1+ (1.17.1)
//   G2 (1.19-1.21): Forge 41.1.0+ (1.19), neoforge 20.2.59-beta+ (1.20.2 line)
//   G3 (26.1-26.3): neoforge 26.1.0+ (26.1 line)
//   Forge 1.20.2-1.20.4: forge 48.0.0+   Forge 1.20.6-1.21: forge 50.0.0+   Forge 26.x: forge 62.0.0+
val forgeRange: String =
    when {
        parsedVersion < "1.17" -> "[36.2.42,)"
        parsedVersion < "1.19" -> "[37.1.1,)"
        parsedVersion < "1.20.2" -> "[41.1.0,)" // 1.19 line
        parsedVersion < "1.20.5" -> "[48.0.0,)" // 1.20.2 line
        parsedVersion < "26" -> "[50.0.0,)" // 1.20.6 line
        else -> "[62.0.0,)" // 26.1 line
    }
val forgeLoaderRange: String =
    when {
        parsedVersion < "1.17" -> "[36,)"
        parsedVersion < "1.19" -> "[37,)"
        parsedVersion < "1.20.2" -> "[41,)"
        parsedVersion < "1.20.5" -> "[48,)"
        parsedVersion < "26" -> "[50,)"
        else -> "[62,)"
    }
val neoforgeRange: String =
    when {
        parsedVersion < "26" -> "[20.2.59-beta,)"
        knownModernLine -> "[26.1.0,)"
        gameVersion == "26.4.1" -> "[26.4.0.34-beta,)"
        else -> "[$gameVersion,)" // future line: minimum is the built version
    }
val fabricLoaderRange: String =
    when {
        parsedVersion < "1.19" -> ">=0.10.8"
        parsedVersion < "26" -> ">=0.14.24"
        else -> ">=0.16.0"
    }

// Fabric API minimum per group (the first version supporting the group's LOWEST
// Minecraft version - never the build target, otherwise in-range servers are rejected):
//   G1 (1.16-1.18): fabric-api 0.28.x (1.16.5 line)
//   G2 (1.19-1.21): fabric-api 0.59.x (1.19 line)
//   G3 (26.1-26.3): fabric-api 0.134.x (26.1 line)
val fabricApiRange: String =
    when {
        parsedVersion < "1.19" -> ">=0.28.0"
        midEra -> ">=0.59.0"
        parsedVersion < "26" -> ">=0.89.0"
        else -> ">=0.134.0"
    }

val modId: String = property("mod.id") as String
val modVersion: String = property("mod.version") as String
val minecraftVersion: String = stonecutter.current.version

version = modVersion
group = property("mod.group") as String

// Released jar name: authcore-<range>-<loader>-<modversion>.jar
base { archivesName.set("$modId-$rangeLabel-$loader") }

// ----------------------------------------------------------------------------
// Stonecraft settings
// ----------------------------------------------------------------------------

modSettings {
    // Shared run directory for every variant (kept out of the version dirs).
    runDirectory = rootProject.layout.projectDirectory.dir("run")

    // Per-variant placeholders expanded into resources (fabric.mod.json etc.).
    // NOTE: fabric.mod.json is parsed by Loom at configure time, so it must stay
    // valid JSON - Stonecutter preprocessor comments are NOT allowed there.
    variableReplacements =
        mapOf(
            "minecraftRange" to minecraftRange,
            "minecraftRangeForge" to minecraftRangeForge,
            "fabricLoaderVersion" to fabricLoaderRange,
            "fabricApiVersion" to fabricApiRange,
            "forgeRange" to forgeRange,
            "forgeLoaderRange" to forgeLoaderRange,
            "neoforgeRange" to neoforgeRange,
            "javaVersion" to
                when {
                    stonecutter.current.parsed < "1.20.5" -> ">=17"
                    stonecutter.current.parsed < "26" -> ">=21"
                    else -> ">=25"
                },
            // The level must be one the loader's bundled Mixin knows, or the server refuses to
            // boot ("compatibility level JAVA_25 which is not recognised"). Forge ships older
            // Mixin builds than Fabric/NeoForge of the same Minecraft version: Mixin 0.8.5 on
            // Forge 1.20.6 rejected JAVA_21 and Mixin 0.8.7 on Forge 26.x rejected JAVA_25. The
            // levels below are the ones every Forge endpoint of each jar boots with.
            "mixinCompatibilityLevel" to
                when {
                    forgeMojangEra || (mod.isNeoforge && !modernEra) -> "JAVA_17"
                    mod.isForge && modernEra -> "JAVA_21"
                    stonecutter.current.parsed < "1.17" -> "JAVA_16"
                    stonecutter.current.parsed < "1.20.5" -> "JAVA_17"
                    stonecutter.current.parsed < "26" -> "JAVA_21"
                    else -> "JAVA_25"
                },
        )
}

// ----------------------------------------------------------------------------
// Stonecutter constants + Java level
// ----------------------------------------------------------------------------

stonecutter {
    // Loader conditionals ("fabric", "forge", "neoforge", "forgeLike", "fabricLike")
    // are registered automatically by Stonecraft - usable in code as  /*? if fabric {*/

    java {
        // Java level follows the Minecraft version of each group:
        //   G1 (1.16-1.18): Java 17   G2 (1.19-1.21): Java 21   G3 (26.1-26.3): Java 25
        val javaMajor =
            when {
                stonecutter.current.parsed < "1.20.5" -> 17
                stonecutter.current.parsed < "26" -> 21
                else -> 25
            }
        sourceCompatibility = JavaVersion.toVersion(javaMajor)
        targetCompatibility = JavaVersion.toVersion(javaMajor)
        toolchain { languageVersion.set(JavaLanguageVersion.of(javaMajor)) }
    }
}

// ----------------------------------------------------------------------------
// Dependencies
// ----------------------------------------------------------------------------

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.architectury.dev")
    maven("https://maven.minecraftforge.net")
    maven("https://maven.neoforged.net/releases/")
    // Floodgate (GeyserMC) API
    maven("https://repo.opencollab.dev/main/")
    // Velocity / BungeeCord proxy APIs (Paper / md-5)
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.md-5.net/content/repositories/public/")
    // Vendored proxy/API jars that are no longer available from upstream Maven repos.
    flatDir { dirs("$rootDir/java-jars/provided") }
}

// Forge 36-39 lack JarJar and Forge 41 cannot open nested jars on dedicated servers.
val flatForge = mod.isForge && parsedVersion < "1.20.2"
val bundled = if (flatForge) configurations.create("legacyForgeLibraries") {
    isTransitive = false
    isCanBeConsumed = false
} else configurations.include.get()

dependencies {
    // Fabric loader + API are wired by Stonecraft from versions/dependencies
    // (the full fabric-api jar already contains every module, e.g. entity events).

    fun bundle(coordinates: String) {
        implementation(add(bundled.name, coordinates)!!)
    }

    bundle("com.mysql:mysql-connector-j:${property("mysql_version")}")
    bundle("org.xerial:sqlite-jdbc:${property("sqlite_version")}")
    bundle("org.postgresql:postgresql:${property("postgres_version")}")
    bundle("redis.clients:jedis:${property("jedis_version")}")
    bundle("org.apache.commons:commons-pool2:${property("commons_pool2_version")}")
    bundle("org.bouncycastle:bcpkix-jdk18on:${property("bouncycastle_version")}")
    bundle("org.bouncycastle:bcprov-jdk18on:${property("bouncycastle_version")}")
    // bcpkix also needs bcutil when Forge resolves nested jars through JPMS.
    bundle("org.bouncycastle:bcutil-jdk18on:${property("bouncycastle_version")}")
    // Forge AND NeoForge resolve nested jars through the JPMS module layer, where the game
    // already provides a com.google.gson module - a second one makes the layer ambiguous
    // ("Module mysql.connector.j reads more than one module named com.google.gson") and the
    // server fails to boot. The other loaders tolerate the shaded copy, so only forge-like
    // builds drop it (the game's gson is API-compatible for everything AuthCore uses and
    // stays on the compile classpath via Minecraft itself). Jedis also pulls gson in as a
    // TRANSITIVE dependency of the include set, so the whole configuration excludes it.
    if (!(mod.isForge || mod.isNeoforge)) {
        bundle("com.google.code.gson:gson:${property("gson_version")}")
    } else if (!flatForge) {
        bundled.exclude(group = "com.google.code.gson", module = "gson")
    }
    bundle("net.kyori:option:${property("option_version")}")
    bundle("io.leangen.geantyref:geantyref:${property("geantyref_version")}")
    if (!flatForge) bundle("org.jetbrains.kotlin:kotlin-stdlib:${property("kotlin_version")}")
    bundle("org.spongepowered:configurate-core:${property("configurate_core_version")}")
    bundle("org.spongepowered:configurate-hocon:${property("configurate_hocon_version")}")
    bundle("com.password4j:password4j:${property("password4j_version")}")
    bundle("com.j256.two-factor-auth:two-factor-auth:${property("two_factor_auth_version")}")

    // --- compile-only APIs (provided by the server, never bundled) ------------
    // Floodgate (Geyser) integration is fully reflective (Class.forName in
    // McApiManager) - no compile-time dependency needed. A compileOnly entry is
    // pointless here anyway: org.geysermc.floodgate:api has no stable release on
    // any Maven repo (snapshots only), which broke dependency resolution on CI.
    compileOnly("net.luckperms:api:${property("luckperms_version")}")
    // Proxy plugin APIs - the same jar doubles as a BungeeCord / Velocity plugin.
    compileOnly("net.md-5:bungeecord-api:${property("bungeecord_api_version")}")
    compileOnly("com.velocitypowered:velocity-api:${property("velocity_api_version")}")
}

// ----------------------------------------------------------------------------
// Loader-specific sources
// ----------------------------------------------------------------------------
// Thin entrypoints live in per-loader source roots so they only ever compile for
// their own loader (no Stonecutter comment gymnastics needed):
//   src/fabric/java     in.potenfyr.authcore.entrypoint.FabricEntry
//   src/forge/java      in.potenfyr.authcore.entrypoint.ForgeEntry
//   src/neoforge/java   in.potenfyr.authcore.entrypoint.NeoForgeEntry
sourceSets.main.get().java.srcDir(
    when {
        mod.isForge -> rootProject.file("src/forge/java")
        mod.isNeoforge -> rootProject.file("src/neoforge/java")
        else -> rootProject.file("src/fabric/java")
    }
)

// Build + collect
// ----------------------------------------------------------------------------

// The BungeeCord descriptor is not covered by Stonecraft's metadata expansion (that handles
// fabric.mod.json / mods.toml), so its version is expanded here. Otherwise the proxy plugin
// would advertise a stale version after every bump.
tasks.withType<ProcessResources>().configureEach {
    filesMatching("bungee.yml") { expand("version" to modVersion) }
    val loaderMixin = when {
        mod.isNeoforge && gameVersion == "26.4.1" -> "NeoForgeFilterMixin"
        mod.isForge && gameVersion == "1.21.11" -> "ForgeExitMixin"
        else -> null
    }
    if (loaderMixin != null) {
        doLast {
            val mixins = destinationDir.resolve("authcore.server.mixins.json")
            val config = mixins.readText().replace("\"ClientDetailsMixin\"", "\"ClientDetailsMixin\", \"$loaderMixin\"")
            check("\"$loaderMixin\"" in config)
            mixins.writeText(config)
        }
    }
    // NeoForge 20.2-20.4 discovers mods through the old descriptor name.
    if (mod.isNeoforge && gameVersion == "1.21.11") {
        doLast {
            val meta = destinationDir.resolve("META-INF")
            meta.resolve("neoforge.mods.toml").copyTo(meta.resolve("mods.toml"), overwrite = true)
            // Early NeoForge requires a pack descriptor even for a server-only mod.
            destinationDir.resolve("pack.mcmeta").writeText(
                """{"pack":{"description":"AuthCore server resources","pack_format":18,"supported_formats":[18,94],"min_format":18,"max_format":94}}""" + "\n"
            )
        }
    }
}

// Forge 1.21.9+ rejects the generated half-open range. Keep the old data-pack
// fields for 1.20.6–1.21.8 and include the newer min/max fields for 1.21.9+.
if (mod.isForge && gameVersion == "1.21.11") {
    tasks.withType<ProcessResources>().configureEach {
        doLast {
            destinationDir.resolve("pack.mcmeta").writeText(
                """{"pack":{"description":"AuthCore server resources","pack_format":41,"supported_formats":[41,94],"min_format":41,"max_format":94}}""" + "\n"
            )
        }
    }
}

// Forge 26.x: Stonecraft generates the mod's pack.mcmeta in the pre-1.21.9 shape
// ("pack_format": 97.1 plus a half-open "supported_formats"), which 26.x rejects - every boot
// logged "Error reading pack metadata ... missing mandatory fields min_format and max_format"
// with a stack trace. The file is rewritten in the current shape; the range is open-ended on
// purpose, matching the jar's open-ended Minecraft range (the pack carries no versioned content).
if (mod.isForge && modernEra) {
    tasks.withType<ProcessResources>().configureEach {
        val description = "AuthCore server resources"
        doLast {
            destinationDir.resolve("pack.mcmeta").writeText(
                """{"pack":{"description":"$description","min_format":82,"max_format":9999}}""" + "\n"
            )
        }
    }
}

// Legacy Forge (1.16 - 1.20.x FML) does NOT read the [[mixins]] block of mods.toml - that is a
// NeoForge / modern-Forge feature. Old FML only applies the mixin configs named in the jar
// MANIFEST, so the 1.16-1.18 Forge jar shipped with ZERO active mixins: no premium verification
// (online-mode players were never auto-logged-in), no packet-level limbo guards and no command
// gate. The manifest attribute is the loader's documented mechanism and is harmless where the
// toml block is also honoured (Mixin skips an already-registered config).
if (mod.isForge) {
    tasks.withType<Jar>().configureEach {
        manifest { attributes("MixinConfigs" to "authcore.server.mixins.json") }
    }
}

if (flatForge) {
    val legacyJar = tasks.register<ShadowJar>("legacyForgeJar") {
        from(sourceSets.main.get().output)
        destinationDirectory.set(layout.buildDirectory.dir("devlibs"))
        archiveClassifier.set("legacy")
        configurations.set(listOf(bundled))
        // SecureJarHandler opens META-INF/versions whenever Multi-Release is true.
        addMultiReleaseAttribute.set(false)
        exclude("META-INF/versions/**", "module-info.class", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA")
        filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
        mergeServiceFiles()
        // Keep SQLite's JNI package intact. Isolate the other packages from modpack libraries.
        for (pkg in listOf("org.spongepowered.configurate", "io.leangen.geantyref", "net.kyori.option",
                "com.password4j", "com.j256", "redis.clients", "org.apache.commons.pool2",
                "org.bouncycastle", "com.mysql", "org.postgresql")) {
            relocate(pkg, "in.potenfyr.authcore.libs.$pkg")
        }
    }
    tasks.named<RemapJarTask>("remapJar") {
        inputFile.set(legacyJar.flatMap { it.archiveFile })
    }
}

// Copies the built jar of THIS variant into the top-level dist/ folder.
// The root-level "collectJars" aggregation task (registered once during the
// active-variant evaluation) depends on every variant's "collectJar" task,
// so a single `gradlew buildAll` collects the jar of EVERY variant into dist/.
// The remapped jar is the deployable artifact on intermediary-mapped variants
// (G1/G2 fabric+forge), while the unobfuscated G3 variants only produce a plain jar.
val collectJar = tasks.register<Copy>("collectJar") {
    group = "build"
    val archiveTask = provider<org.gradle.api.tasks.bundling.AbstractArchiveTask> {
        (tasks.findByName("remapJar") ?: tasks.findByName("jar")) as org.gradle.api.tasks.bundling.AbstractArchiveTask
    }
    from(archiveTask.flatMap { it.archiveFile })
    into(rootProject.layout.projectDirectory.dir("dist"))
    dependsOn("build")
}
tasks.withType<JavaCompile> {
    options.compilerArgs.add("-Xlint:-deprecation")
}

// ----------------------------------------------------------------------------
// Standalone security-test support
// ----------------------------------------------------------------------------
// Exports the host-test classpath (compile + runtime, with the 1.18.2 SPI adjustment) into
// test/security-libs/ so test/run-security-tests.sh can compile and
// run against the exact classpath the mod was built with - WITHOUT depending on the
// developer's global Gradle cache (a CI matrix leg only resolves this one variant, so
// standalone copies of e.g. slf4j-api/commons-lang3 may simply not be cached there).
val exportSecurityTestLibs = tasks.register<Sync>("exportSecurityTestLibs") {
    group = "verification"
    description = "Exports the variant dependency jars consumed by test/run-security-tests.sh."
    dependsOn("compileJava")
    val libs = rootProject.layout.projectDirectory.dir("test/security-libs").dir(project.name)
    val jars = configurations.getByName("compileClasspath") + configurations.getByName("runtimeClasspath")
    if (project.name.startsWith("1.18.2-")) {
        // Minecraft's log4j-slf4j18-impl implements the beta SPI, incompatible with SLF4J 2.
        into(libs)
        from(jars.filter { !it.name.startsWith("slf4j-api-") })
        from(configurations.detachedConfiguration(dependencies.create("org.slf4j:slf4j-api:1.8.0-beta4")))
    } else {
        into(libs)
        from(jars)
    }
}

// ----------------------------------------------------------------------------
// Aggregate tasks (run on EVERY variant at once).
//
//   buildAll          - compiles every variant (each loader on each range it exists on)
//                       and stages the release jars into dist/ - the one command IDEs,
//                       CI and release scripts use. Usable as `gradlew buildAll`.
//   testAll           - buildAll + the standalone security/migration test suite
//                       (test/run-security-tests.sh) - full local verification.
//   dockerTest        - buildAll + the Docker host-test harness (test/docker/run-tests.sh)
//                       which boots REAL servers in parallel on the official
//                       eclipse-temurin JRE images and verifies the mod on every
//                       released range. Requires Docker.
// ----------------------------------------------------------------------------
val variantProjects = stonecutter.versions.map { it.project }

tasks.register("buildAll") {
    group = "build"
    description = "Builds every Stonecutter variant (all loaders x all ranges) and collects the jars into dist/."
    dependsOn(variantProjects.map { ":$it:build" })
    dependsOn(variantProjects.map { ":$it:collectJar" })
    dependsOn(":1.21.11-fabric:exportSecurityTestLibs")
}

// ------------------------------------------------------------------
// Root-level aggregation: collects the jar from EVERY variant into
// dist/ so `gradlew collectJars` (or any task that depends on it)
// produces every release artifact regardless of which variant is
// currently active. Each variant registers its own "collectJar" task
// above; this task simply depends on all of them.
// ------------------------------------------------------------------
tasks.register<Copy>("collectJars") {
    group = "build"
    description = "Collects ALL variant jars into dist/ (depends on every variant's collectJar)."
    into(rootProject.layout.projectDirectory.dir("dist"))
    dependsOn(variantProjects.map { ":$it:collectJar" })
}

tasks.register("testAll") {
    group = "verification"
    description = "buildAll + security & migration tests against the built classes."
    dependsOn("buildAll")
    finalizedBy("runSecurityTests")
}

tasks.register("dockerTest") {
    group = "verification"
    description = "buildAll + Docker host tests (real servers, parallel, eclipse-temurin images)."
    dependsOn("buildAll")
    finalizedBy("runDockerTests")
}

tasks.register<Exec>("runSecurityTests") {
    group = "verification"
    description = "Runs test/run-security-tests.sh (compiled against the built variant classes)."
    workingDir(rootProject.layout.projectDirectory)
    val bash = if (org.gradle.internal.os.OperatingSystem.current().isWindows) "bash" else "bash"
    dependsOn(":1.21.11-fabric:exportSecurityTestLibs")
    environment("AUTHCORE_CLASSES_READY", "1")
    commandLine(bash, "test/run-security-tests.sh")
}

tasks.register<Exec>("runDockerTests") {
    group = "verification"
    description = "Runs test/docker/run-tests.sh --smoke (boots real servers in parallel in Docker)."
    workingDir(rootProject.layout.projectDirectory)
    commandLine("bash", "test/docker/run-tests.sh", "--smoke")
}


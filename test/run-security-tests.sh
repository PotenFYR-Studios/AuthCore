#!/bin/bash
# ============================================================================
# AuthCore security & business-logic tests.
#
# Compiles test/security-src against the exact classpath of a built variant
# (exported by the Gradle task `exportSecurityTestLibs`) and runs:
#   - AuthCoreSecurityTests (always)
#   - AuthCoreMigrationTest (with --migration)
#
# Usage: test/run-security-tests.sh [variant] e.g. test/run-security-tests.sh 1.21.11-fabric
# Requires a local JDK (any >= the built classes' target, e.g. 21+).
# ============================================================================
set -eu

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$SCRIPT_DIR/.." && pwd)"

RUN_MIGRATION=0
VARIANT_ARG=""
for arg in "$@"; do
  case "$arg" in
    --migration) RUN_MIGRATION=1 ;;
    *) [ -z "$VARIANT_ARG" ] && VARIANT_ARG="$arg" ;;
  esac
done
VARIANT="${VARIANT_ARG:-1.21.11-fabric}"
# Stonecutter generates the variant directory on the first Gradle run.
[[ "$VARIANT" =~ ^[0-9.]+-(fabric|forge|neoforge)$ && -f "$REPO/versions/dependencies/${VARIANT%-*}.properties" ]] || {
  echo "Unknown variant: $VARIANT" >&2
  exit 1
}
if [ -n "${JAVA_HOME:-}" ]; then
  if command -v cygpath >/dev/null; then JAVA_HOME="$(cygpath -u "$JAVA_HOME")"; fi
  export PATH="$JAVA_HOME/bin:$PATH"
fi
command -v javac >/dev/null || { echo "Set JAVA_HOME to a JDK for $VARIANT"; exit 1; }
MAIN_CLASSES="${AUTHCORE_TEST_JAR:-$REPO/versions/$VARIANT/build/classes/java/main}"
if [ -n "${AUTHCORE_TEST_JAR:-}" ]; then
  [ -f "$MAIN_CLASSES" ] || { echo "Missing test jar: $MAIN_CLASSES"; exit 1; }
  MAIN_CLASSES="$(cd "$(dirname "$MAIN_CLASSES")" && pwd)/$(basename "$MAIN_CLASSES")"
fi
OUT="$SCRIPT_DIR/security-out/$VARIANT"
LIBS="$SCRIPT_DIR/security-libs/$VARIANT"
mkdir -p "$OUT"
if [ "${AUTHCORE_CLASSES_READY:-}" != 1 ]; then
  flags=(--configure-on-demand)
  case "$VARIANT" in 26.4.1-*) flags+=(-Pinclude2641);; esac
  (cd "$REPO" && bash gradlew "${flags[@]}" ":$VARIANT:exportSecurityTestLibs")
fi
echo "== testing against: $MAIN_CLASSES =="
[ -d "$LIBS" ] && [ -n "$(ls "$LIBS"/*.jar 2>/dev/null)" ] \
  || { echo "ERROR: no exported libs in $LIBS"; exit 1; }

# --- classpath + source paths ---------------------------------------------------
CP="$MAIN_CLASSES"
for j in "$LIBS"/*.jar; do
  # Git Bash can expand an absolute glob as D:/...; convert it back to a
  # POSIX path before joining with ':' so cygpath -wp below does not mistake
  # the drive-letter colon for a classpath separator.
  if command -v cygpath >/dev/null 2>&1; then
    j="$(cygpath -u "$j")"
  fi
  CP="$CP:$j"
done

if command -v cygpath >/dev/null 2>&1; then
  OUT_NATIVE="$(cygpath -w "$OUT")"
  # Libraries go in as a classpath WILDCARD ("dir\*"): `cygpath -wp` silently truncates the
  # converted path at 32767 characters, and the exported libs of several variants easily
  # exceed that - the cut-off jars then fail with "package ... does not exist".
  CP_NATIVE="$(cygpath -w "$MAIN_CLASSES");$(cygpath -w "$LIBS")\*"
  FULL_CP_NATIVE="$(cygpath -w "$OUT");$CP_NATIVE"
  SRC_SERVER="$(cygpath -w "$SCRIPT_DIR/security-src/in/potenfyr/authcore/AuthCoreServer.java")"
  SRC_LOGGER="$(cygpath -w "$SCRIPT_DIR/security-src/in/potenfyr/authcore/util/Logger.java")"
  SRC_TESTS="$(cygpath -w "$SCRIPT_DIR/security-src/AuthCoreSecurityTests.java")"
  SRC_MIGRATION="$(cygpath -w "$SCRIPT_DIR/security-src/AuthCoreMigrationTest.java")"
else
  OUT_NATIVE="$OUT"
  CP_NATIVE="$CP"
  FULL_CP_NATIVE="$OUT:$CP"
  SRC_SERVER="$SCRIPT_DIR/security-src/in/potenfyr/authcore/AuthCoreServer.java"
  SRC_LOGGER="$SCRIPT_DIR/security-src/in/potenfyr/authcore/util/Logger.java"
  SRC_TESTS="$SCRIPT_DIR/security-src/AuthCoreSecurityTests.java"
  SRC_MIGRATION="$SCRIPT_DIR/security-src/AuthCoreMigrationTest.java"
fi

# --- compile + run -----------------------------------------------------------------
javac -encoding UTF-8 -cp "$CP_NATIVE" -d "$OUT_NATIVE" \
  "$SRC_SERVER" \
  "$SRC_LOGGER" \
  "$SRC_TESTS" "${SRC_TESTS%AuthCoreSecurityTests.java}AuthStateTest.java" \
  "${SRC_TESTS%AuthCoreSecurityTests.java}CredentialPrivacyTest.java"

if [[ "$VARIANT" == 26.4.1-* ]]; then
  javac -encoding UTF-8 -cp "$CP_NATIVE" -d "$OUT_NATIVE" "${SRC_TESTS%AuthCoreSecurityTests.java}NativeCommandTreeTest.java"
  java -cp "$FULL_CP_NATIVE" in.potenfyr.authcore.command.NativeCommandTreeTest
fi
# The stub AuthCoreServer must shadow the real one. On Git Bash, running from OUT
# avoids a Windows drive-letter classpath entry being rewritten by MSYS at launch.
if command -v cygpath >/dev/null 2>&1; then
  (cd "$OUT" && java -cp ".;$CP_NATIVE" CredentialPrivacyTest "$(cygpath -w "$REPO")")
  (cd "$OUT" && java -cp ".;$CP_NATIVE" in.potenfyr.authcore.proxy.AuthStateTest && java "-Dauthcore.test.repo=$(cygpath -w "$REPO")" -cp ".;$CP_NATIVE" AuthCoreSecurityTests)
else
  java -cp "$FULL_CP_NATIVE" CredentialPrivacyTest "$REPO"
  java -cp "$FULL_CP_NATIVE" in.potenfyr.authcore.proxy.AuthStateTest
  java "-Dauthcore.test.repo=$REPO" -cp "$FULL_CP_NATIVE" AuthCoreSecurityTests
fi

# Dialogs exist from 1.21.6. Forge and NeoForge cannot bootstrap the registries without their loader.
case "$VARIANT" in
  *-fabric)
    notice='in/potenfyr/authcore/models/Lobby$AuthNotice.class'
    if [ -f "$MAIN_CLASSES/$notice" ] || { [ -f "$MAIN_CLASSES" ] && jar tf "$MAIN_CLASSES" | grep -Fxq "$notice"; }; then
      javac -encoding UTF-8 -cp "$FULL_CP_NATIVE" -d "$OUT_NATIVE" \
        "${SRC_TESTS%AuthCoreSecurityTests.java}DialogPrivacyTest.java"
      if command -v cygpath >/dev/null 2>&1; then
        (cd "$OUT" && java -cp ".;$CP_NATIVE" DialogPrivacyTest)
      else
        java -cp "$FULL_CP_NATIVE" DialogPrivacyTest
      fi
    fi ;;
esac

if [ "$RUN_MIGRATION" = "1" ]; then
  echo "== running AuthCoreMigrationTest =="
  javac -encoding UTF-8 -cp "$FULL_CP_NATIVE" -d "$OUT_NATIVE" "$SRC_MIGRATION" \
    "${SRC_TESTS%AuthCoreSecurityTests.java}../PermissionPreview.java" \
    "${SRC_TESTS%AuthCoreSecurityTests.java}PermissionPreviewTest.java"
  java -cp "$FULL_CP_NATIVE" PermissionPreviewTest
  if command -v cygpath >/dev/null 2>&1; then
    (cd "$OUT" && java "-Dauthcore.test.repo=$(cygpath -w "$REPO")" -cp ".;$CP_NATIVE" AuthCoreMigrationTest)
  else
    java "-Dauthcore.test.repo=$REPO" -cp "$FULL_CP_NATIVE" AuthCoreMigrationTest
  fi
fi

echo "== security tests PASSED =="

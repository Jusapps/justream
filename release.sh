#!/usr/bin/env bash
# Build the release APKs (one per ABI plus a universal one) signed with the Justream release key.
#
# The key is never in the repository. By default it is read from
# ~/.ssh/justream-release.properties (storeFile, storePassword, keyAlias, keyPassword);
# point JUSTREAM_KEY at another properties file to use one elsewhere.
# Upstream's app/build.gradle takes the key from KEY_PATH / KEY_STORE_PASSWORD /
# KEY_ALIAS / KEY_PASSWORD, so this only fills those in.
set -euo pipefail
cd "$(dirname "$0")"

props="${JUSTREAM_KEY:-$HOME/.ssh/justream-release.properties}"
[ -r "$props" ] || { echo "No release key properties at $props" >&2; exit 1; }
prop() { grep -m1 "^$1=" "$props" | cut -d= -f2-; }

export KEY_PATH="$(prop storeFile)"
export KEY_STORE_PASSWORD="$(prop storePassword)"
export KEY_ALIAS="$(prop keyAlias)"
export KEY_PASSWORD="$(prop keyPassword)"
[ -r "$KEY_PATH" ] || { echo "Keystore not found: $KEY_PATH" >&2; exit 1; }

if [ -z "${JAVA_HOME:-}" ] && ls -d "$HOME"/.jdks/jdk-25* >/dev/null 2>&1; then
    JAVA_HOME="$(ls -d "$HOME"/.jdks/jdk-25* | head -1)"
    export JAVA_HOME
fi

# low-memory settings: the build machine has little RAM to spare (MAX_WORKERS=1 for even less)
# -PuniversalApk: also one APK for every device, as upstream's releases ship
./gradlew assembleRelease -PuniversalApk --max-workers="${MAX_WORKERS:-2}" -Pkotlin.compiler.execution.strategy=in-process \
    -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m" -q "$@"

ls -1 app/build/outputs/apk/release/*.apk

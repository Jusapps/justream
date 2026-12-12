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

# The update file the app checks (AppConfig.UPDATE_FEED_URLS): attach it to the release
# (the app reads it from the latest release); libreda.cc/check-updates/ can redirect to it. APK links point at the GitHub release
# unless UPDATE_APK_BASE names another folder holding the same files.
# UPDATE_NOTES sets the short text shown in the app's "Update available" dialog.
out=app/build/outputs/apk/release
app_id="$(grep -m1 'applicationId "' app/build.gradle | sed 's/.*"\(.*\)".*/\1/')"
version="$(grep -m1 'def appVersionName' app/build.gradle | sed 's/.*"\(.*\)".*/\1/')$(grep -m1 'def forkPatch' app/build.gradle | sed 's/[^0-9]//g')"
UPDATE_APK_BASE="${UPDATE_APK_BASE:-https://github.com/Jusapps/justream/releases/download/v$version}" \
UPDATE_PAGE="${UPDATE_PAGE:-https://github.com/Jusapps/justream/releases/tag/v$version}" \
VERSION="$version" BUILD="$(git rev-list --count HEAD)" python3 - "$out" > "$out/$app_id.json" <<'PY'
import json, os, sys, glob, datetime
out = sys.argv[1]; apks = {}
for f in sorted(glob.glob(out + "/*.apk")):
    name = os.path.basename(f)
    abi = next((a for a in ("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal") if f"-{a}-" in name), None)
    if abi: apks[abi] = os.environ["UPDATE_APK_BASE"].rstrip("/") + "/" + name
print(json.dumps({"version": os.environ["VERSION"], "build": int(os.environ["BUILD"]),
                  "date": datetime.date.today().isoformat(), "notes": os.environ.get("UPDATE_NOTES", ""),
                  "page": os.environ["UPDATE_PAGE"], "apks": apks}, indent=2))
PY
echo "$out/$app_id.json"

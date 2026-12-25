#!/usr/bin/env bash
# Build an APK with a development key created on this machine.
set -euo pipefail
umask 077
cd "$(dirname "$0")"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK" ]]; then
  echo "Set ANDROID_HOME to the Android SDK directory." >&2
  exit 1
fi
TOOLS="$SDK/build-tools/35.0.1"
LIB="$SDK/platforms/android-35/android.jar"
if [[ ! -r "$LIB" || ! -x "$TOOLS/aapt2" ]]; then
  echo "Install Android SDK Platform 35 and Build Tools 35.0.1." >&2
  exit 1
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
export PATH="$TOOLS:$PATH"
export ANDROID_USER_HOME="$PWD/build/.android"
mkdir -p build/keys "$ANDROID_USER_HOME"
work=$(mktemp -d build/compile.XXXXXXXX)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work"/{classes,dex,generated}

aapt2 compile --dir res -o "$work/res.zip"
aapt2 link --manifest AndroidManifest.xml -I "$LIB" --java "$work/generated" \
  -o "$work/app.apk" -A assets "$work/res.zip"
find src "$work/generated" -name '*.java' | LC_ALL=C sort > "$work/java.list"
javac -encoding UTF-8 --release 8 -classpath "$LIB" -d "$work/classes" @"$work/java.list"
jar cf "$work/app.jar" -C "$work/classes" .
d8 --lib "$LIB" --min-api 26 --output "$work/dex" "$work/app.jar"
(cd "$work/dex" && zip -q ../app.apk classes.dex)
zipalign -f 4 "$work/app.apk" "$work/aligned.apk"

# Each checkout keeps its own key. Do not silently replace a partial key pair.
ks=build/keys/debug.p12
pass=build/keys/debug.pass
if [[ ! -e "$ks" && ! -e "$pass" ]]; then
  od -An -v -N 32 -tx1 /dev/urandom | tr -d ' \n' > "$work/password"
  [[ $(wc -c < "$work/password") -eq 64 ]]
  printf '\n' >> "$work/password"
  keytool -genkeypair -storetype PKCS12 -keystore "$work/debug.p12" \
    -storepass:file "$work/password" -keypass:file "$work/password" \
    -alias debug -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Suikan Debug"
  mv "$work/debug.p12" "$ks"
  mv "$work/password" "$pass"
fi
if [[ ! -s "$ks" || ! -s "$pass" ]]; then
  echo 'Incomplete development key. Restore both files in build/keys/.' >&2
  exit 1
fi
apksigner sign --ks "$ks" --ks-pass "file:$pass" --out "$work/suikan.apk" "$work/aligned.apk"
apksigner verify "$work/suikan.apk"
mv "$work/suikan.apk" build/suikan.apk
mv "$work/app.jar" build/app.jar
echo 'Built build/suikan.apk'

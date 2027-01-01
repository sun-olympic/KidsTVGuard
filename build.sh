#!/bin/bash
set -eu
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME_TV:-/opt/homebrew/opt/openjdk@20/libexec/openjdk.jdk/Contents/Home}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$JAVA_HOME/bin:$SDK/build-tools/35.0.0:$PATH"
ANDROID="$SDK/platforms/android-35/android.jar"
mkdir -p build .signing
chmod 700 .signing
tmp=$(mktemp -d "$PWD/build/apk.XXXXXX")
mkdir "$tmp/classes"
if [ ! -f .signing/tv.jks ]; then
  (umask 077; openssl rand -hex 24 > .signing/local
  keytool -genkeypair -keystore .signing/tv.jks -alias tvguard -storepass:file .signing/local -keypass:file .signing/local -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Family TV Guard")
fi
aapt2 compile --dir res -o "$tmp/res.zip"
aapt2 link -A assets -o "$tmp/resources.apk" --manifest AndroidManifest.xml -I "$ANDROID" "$tmp/res.zip"
javac -encoding UTF-8 --release 8 -classpath "$ANDROID:vendor/*" -d "$tmp/classes" src/cn/home/tvguard/*.java
jar cf "$tmp/code.jar" -C "$tmp/classes" .
d8 --min-api 23 --lib "$ANDROID" --output "$tmp" "$tmp/code.jar" vendor/qrcodegen-1.8.0.jar vendor/jmdns-3.5.9.jar vendor/slf4j-{api,nop}-1.7.36.jar
(cd "$tmp"; zip -q resources.apk classes.dex)
zipalign -f 4 "$tmp/resources.apk" "$tmp/aligned.apk"
apksigner sign --ks .signing/tv.jks --ks-pass file:.signing/local --out TVLock.apk "$tmp/aligned.apk"
apksigner verify --min-sdk-version 23 --verbose TVLock.apk | head -3
ls -lh TVLock.apk

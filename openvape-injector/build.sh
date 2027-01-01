#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
ROOT="$(cd .. && pwd)"

JDK_HOME="${JDK_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
JAVAC="$JDK_HOME/bin/javac"
JAR="$JDK_HOME/bin/jar"
JLINK="$JDK_HOME/bin/jlink"

PAYLOAD_JAR="${OPENVAPE_PAYLOAD_JAR:-$ROOT/OpenVape4.21-main/build/libs/vape421-product-recovery-4.21.36-injection.jar}"
AGENT_JAR="${OPENVAPE_AGENT_JAR:-$ROOT/openvape-linux-agent/build/openvape-linux-agent.jar}"
APPIMAGETOOL="${APPIMAGETOOL:-/tmp/appimagetool}"
OUTPUT_APPIMAGE="${OPENVAPE_OUTPUT:-$ROOT/vape v4 injector.AppImage}"

for file in "$PAYLOAD_JAR" "$AGENT_JAR" "$APPIMAGETOOL" "$JAVAC" "$JAR" "$JLINK"; do
  [[ -e "$file" ]] || { echo "ERROR: missing $file" >&2; exit 1; }
done

rm -rf build
mkdir -p build/classes

"$JAVAC" --release 21 --add-modules jdk.attach -encoding UTF-8 -d build/classes \
  src/main/java/gg/vape/injector/InjectorApp.java

cat > build/MANIFEST.MF <<'MANIFEST'
Manifest-Version: 1.0
Main-Class: gg.vape.injector.InjectorApp
MANIFEST
"$JAR" --create --file build/injector.jar --manifest build/MANIFEST.MF -C build/classes .

APPDIR=build/AppDir
rm -rf "$APPDIR"
mkdir -p "$APPDIR/usr/share/openvape" "$APPDIR/usr/share/icons/hicolor/512x512/apps" "$APPDIR/usr/share/applications"

"$JLINK" --add-modules java.base,java.desktop,jdk.attach \
  --strip-debug --no-man-pages --no-header-files --compress=zip-6 \
  --output "$APPDIR/usr/lib/jvm/openvape"

cp build/injector.jar "$APPDIR/usr/share/openvape/injector.jar"
cp "$AGENT_JAR" "$APPDIR/usr/share/openvape/openvape-linux-agent.jar"
cp "$PAYLOAD_JAR" "$APPDIR/usr/share/openvape/payload.jar"
cp assets/Vape.png "$APPDIR/Vape.png"
cp assets/Vape.png "$APPDIR/usr/share/icons/hicolor/512x512/apps/Vape.png"

cat > "$APPDIR/vape-v4-injector.desktop" <<'DESKTOP'
[Desktop Entry]
Type=Application
Name=Vape v4 Injector
Comment=Inject Vape v4 into a running Minecraft 1.21.11 Fabric instance
Exec=AppRun
Icon=Vape
Terminal=false
Categories=Game;Utility;
DESKTOP
cp "$APPDIR/vape-v4-injector.desktop" "$APPDIR/usr/share/applications/vape-v4-injector.desktop"

cat > "$APPDIR/AppRun" <<'APPRUN'
#!/bin/sh
set -e
HERE="$(dirname "$(readlink -f "$0")")"
exec "$HERE/usr/lib/jvm/openvape/bin/java" --add-modules jdk.attach \
  -Dopenvape.agent="$HERE/usr/share/openvape/openvape-linux-agent.jar" \
  -Dopenvape.payload="$HERE/usr/share/openvape/payload.jar" \
  -Dopenvape.icon="$HERE/Vape.png" \
  -Dawt.useSystemAAFontSettings=on \
  -cp "$HERE/usr/share/openvape/injector.jar" gg.vape.injector.InjectorApp "$@"
APPRUN
chmod +x "$APPDIR/AppRun"

mkdir -p "$(dirname "$OUTPUT_APPIMAGE")"
rm -f "$OUTPUT_APPIMAGE"
ARCH=x86_64 "$APPIMAGETOOL" --no-appstream "$APPDIR" "$OUTPUT_APPIMAGE"
chmod +x "$OUTPUT_APPIMAGE"
echo "Built: $OUTPUT_APPIMAGE"

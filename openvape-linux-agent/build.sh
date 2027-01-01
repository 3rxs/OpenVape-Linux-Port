#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
JAVAC="${JAVAC:-javac}"
JAR="${JAR:-jar}"
command -v "$JAVAC" >/dev/null || { echo "ERROR: install OpenJDK 21 (javac missing)." >&2; exit 1; }
command -v "$JAR" >/dev/null || { echo "ERROR: jar tool missing." >&2; exit 1; }
VERSION="$("$JAVAC" -version 2>&1 | awk '{print $2}')"
MAJOR="${VERSION%%.*}"
if [[ "$MAJOR" == "1" ]]; then MAJOR="$(echo "$VERSION" | cut -d. -f2)"; fi
(( MAJOR >= 21 )) || { echo "ERROR: JDK 21+ required; found $VERSION" >&2; exit 1; }
rm -rf build
mkdir -p build/classes
"$JAVAC" --release 21 --add-modules jdk.attach -encoding UTF-8 -Xlint:all \
  -d build/classes \
  src/main/java/gg/vape/linuxagent/OpenVapeAgent.java \
  src/main/java/gg/vape/linuxagent/AttachClient.java
cat > build/MANIFEST.MF <<'MANIFEST'
Manifest-Version: 1.0
Premain-Class: gg.vape.linuxagent.OpenVapeAgent
Agent-Class: gg.vape.linuxagent.OpenVapeAgent
Can-Redefine-Classes: true
Can-Retransform-Classes: true
Main-Class: gg.vape.linuxagent.AttachClient
MANIFEST
"$JAR" --create --file build/openvape-linux-agent.jar --manifest build/MANIFEST.MF -C build/classes .
echo "Built: $PWD/build/openvape-linux-agent.jar"

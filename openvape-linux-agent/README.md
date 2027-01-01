# OpenVape Linux Attach — CachyOS / Fabric 1.21.11

This is the Linux-side attach/class-path stage. It follows the relevant part of
Prestige's approach: attach to the running Minecraft JVM, find Fabric's
`FabricLauncherBase`, and add the existing OpenVape payload JAR to Fabric's
target class loader.

**Important:** this does not port the Windows native bridge or start OpenVape.
It only performs the injection transport/class-path step. The original source
contains Windows-specific native functionality; this agent does not bypass
licensing/authentication or call an unknown client bootstrap method.

## Requirements

- CachyOS / Linux x86_64
- JDK 21 (Minecraft 1.21.11 runtime)
- Fabric Loader and Minecraft 1.21.11 already running
- Run the injector as the same Linux user as Minecraft
- JVM attach must be enabled (do not use `-XX:+DisableAttachMechanism`)

## 1. Build the attach agent

```bash
./build.sh
```

Output: `build/openvape-linux-agent.jar`

## 2. Build the existing OpenVape payload

In the original OpenVape source directory:

```bash
./gradlew --no-daemon injectionJar
```

The original Gradle task names the output with the `-injection.jar` classifier.
Find the exact path with:

```bash
find build/libs -maxdepth 1 -type f -name '*-injection.jar' -print
```

## 3. Find Minecraft's PID and attach

```bash
java --add-modules jdk.attach -jar build/openvape-linux-agent.jar --list
java --add-modules jdk.attach -jar build/openvape-linux-agent.jar <PID> /absolute/path/to/the-built-injection.jar
```

Attach after Fabric has started (for example, at the title screen). The agent
waits up to 45 seconds for Fabric's launcher class if necessary. Check the
Minecraft launcher log for `Payload added to Fabric class path` and
`Verified gg.vape.Vape visibility`.

## Scope

Successful class-path injection is not proof that the client works. OpenVape's
Windows JNI/native bridge and game-version integration remain separate work.
No native `.so` is copied from Prestige, and no Prestige binary is required.

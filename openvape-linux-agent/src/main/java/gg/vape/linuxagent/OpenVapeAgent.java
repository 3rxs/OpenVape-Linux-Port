package gg.vape.linuxagent;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Dynamic Linux attach agent. It adds the existing OpenVape payload to the
 * Fabric target class loader, following the class-path injection stage used
 * by Prestige. It deliberately does not call an OpenVape bootstrap method.
 */
public final class OpenVapeAgent {
    private static final Logger LOG = Logger.getLogger("OpenVapeAttachAgent");
    private static volatile boolean injected;

    private OpenVapeAgent() { }

    private static void trace(String message) {
        try {
            Path log = Path.of("/tmp/openvape-agent-" +
                    ProcessHandle.current().pid() + ".log");
            Files.writeString(log,
                    java.time.Instant.now() + " " + message +
                    System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) { }
    }

    public static void agentmain(String args, Instrumentation instrumentation) {
        trace("agentmain gestartet; args=" + args);
        try {
            Path payload = Path.of(args == null ? "" : args).toAbsolutePath().normalize();
            if (!Files.isRegularFile(payload) || !payload.toString().endsWith(".jar")) {
                throw new IllegalArgumentException("Payload JAR does not exist: " + payload);
            }
            trace("Payload-Datei gefunden: " + payload);
            injectIntoFabric(payload, instrumentation);
        } catch (Throwable t) {
            trace("FEHLER: " + t);
            LOG.log(Level.SEVERE, "OpenVape payload class-path injection failed", t);
            throw new IllegalStateException("OpenVape injection failed: " + t, t);
        }
    }

    private static synchronized void injectIntoFabric(Path payload, Instrumentation instrumentation) throws Exception {
        if (injected) {
            LOG.info("OpenVape payload has already been added; skipping duplicate request.");
            return;
        }

        trace("Warte auf FabricLauncherBase...");
        Class<?> launcherBase = waitForLoadedClass(
                "net.fabricmc.loader.impl.launch.FabricLauncherBase",
                instrumentation, Duration.ofSeconds(45));
        Method getLauncher = launcherBase.getDeclaredMethod("getLauncher");
        getLauncher.setAccessible(true);
        trace("FabricLauncherBase gefunden: " + launcherBase);
        Object launcher = getLauncher.invoke(null);
        trace("Launcher: " + launcher);
        if (launcher == null) throw new IllegalStateException("FabricLauncherBase.getLauncher() returned null");

        Method addToClassPath = findMethod(launcher.getClass(), "addToClassPath", Path.class, String[].class);
        addToClassPath.setAccessible(true);
        addToClassPath.invoke(launcher, payload, new String[0]);
        trace("Payload zum Fabric-Classpath hinzugefügt.");

        Method getTargetClassLoader = findMethod(launcher.getClass(), "getTargetClassLoader");
        getTargetClassLoader.setAccessible(true);
        Object targetLoaderObject = getTargetClassLoader.invoke(launcher);
        if (!(targetLoaderObject instanceof ClassLoader targetLoader)) {
            throw new IllegalStateException("Fabric returned no target ClassLoader: " + targetLoaderObject);
        }

        // Resolve without initializing the class: this confirms class-path visibility only.
        trace("Prüfe gg.vape.Vape im Target-Classloader...");
        Class<?> vapeClass = Class.forName("gg.vape.Vape", false, targetLoader);
        LOG.info("Payload added to Fabric class path: " + payload);
        LOG.info("Verified gg.vape.Vape visibility through " + targetLoader + " (" + vapeClass + ")");
        trace("Installiere Instrumentation in NativeBridge...");
        Class<?> bridgeClass = Class.forName("gg.vape.runtime.NativeBridge", true, targetLoader);
        Method installInstrumentation = bridgeClass.getMethod("installInstrumentation", Instrumentation.class);
        installInstrumentation.invoke(null, instrumentation);
        trace("Instrumentation installiert; starte OpenVape-Start-Thread.");
        Thread starter = new Thread(() -> {
            try {
                Class<?> bridge = Class.forName("gg.vape.runtime.NativeBridge", true, targetLoader);
                Method start = bridge.getMethod("start");
                start.invoke(null);
                trace("NativeBridge.start() beendet.");
            } catch (Throwable throwable) {
                Throwable cause = throwable;
                if (cause instanceof java.lang.reflect.InvocationTargetException
                        && ((java.lang.reflect.InvocationTargetException) cause).getCause() != null) {
                    cause = ((java.lang.reflect.InvocationTargetException) cause).getCause();
                }
                trace("FEHLER beim Start: " + cause);
                java.io.StringWriter writer = new java.io.StringWriter();
                cause.printStackTrace(new java.io.PrintWriter(writer));
                trace(writer.toString());
                System.err.println("[OpenVapeAgent] start failed: " + cause);
            }
        }, "OpenVape-Start");
        starter.setDaemon(true);
        starter.setContextClassLoader(targetLoader);
        starter.start();
        injected = true;
        trace("ERFOLG: NativeBridge.start() angestoßen.");
    }

    private static Class<?> waitForLoadedClass(String name, Instrumentation instrumentation, Duration timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        do {
            for (Class<?> loaded : instrumentation.getAllLoadedClasses()) {
                if (loaded.getName().equals(name)) return loaded;
            }
            Thread.sleep(250L);
        } while (System.nanoTime() < deadline);
        throw new IllegalStateException("Fabric launcher class not loaded after " + timeout.toSeconds()
                + " seconds. Start Minecraft with Fabric and retry at the title screen.");
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                return current.getDeclaredMethod(name, parameters);
            } catch (NoSuchMethodException ignored) { }
        }
        for (Class<?> iface : type.getInterfaces()) {
            try {
                return findMethod(iface, name, parameters);
            } catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }
}

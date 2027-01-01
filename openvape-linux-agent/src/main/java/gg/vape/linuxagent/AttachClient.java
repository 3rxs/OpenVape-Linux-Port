package gg.vape.linuxagent;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;

/** Usage: java --add-modules jdk.attach -jar openvape-linux-agent.jar --list | <PID> <payload.jar> */
public final class AttachClient {
    private AttachClient() { }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--list")) {
            for (VirtualMachineDescriptor vm : VirtualMachine.list()) {
                System.out.printf("PID %-8s %s%n", vm.id(), vm.displayName());
            }
            return;
        }
        if (args.length != 2) {
            System.err.println("Usage: java --add-modules jdk.attach -jar openvape-linux-agent.jar --list");
            System.err.println("   or: java --add-modules jdk.attach -jar openvape-linux-agent.jar <minecraft-pid> <payload.jar>");
            System.exit(2);
        }

        String pid = args[0];
        Path payload = Path.of(args[1]).toAbsolutePath().normalize();
        if (!Files.isRegularFile(payload)) throw new IllegalArgumentException("Payload JAR not found: " + payload);
        Path agentJar = Path.of(AttachClient.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(agentJar)) throw new IllegalStateException("Could not locate agent JAR: " + agentJar);

        VirtualMachine vm = VirtualMachine.attach(pid);
        try {
            vm.loadAgent(agentJar.toString(), payload.toString());
            System.out.println("Attach request completed for PID " + pid + ". Check the Minecraft log for injection status.");
        } finally {
            vm.detach();
        }
    }
}

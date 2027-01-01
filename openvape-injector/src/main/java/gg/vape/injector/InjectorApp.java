package gg.vape.injector;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class InjectorApp {
    private static final Pattern MC_VERSION = Pattern.compile("minecraft-([0-9][^/\\\\\\s]*)-client");
    private final JFrame frame = new JFrame("Vape v4 Injector");
    private final DefaultComboBoxModel<Candidate> model = new DefaultComboBoxModel<>();
    private final JComboBox<Candidate> combo = new JComboBox<>(model);
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton injectButton = new JButton("Inject");
    private final JTextArea statusArea = new JTextArea(4, 44);
    private List<Candidate> currentCandidates = List.of();
    private boolean busy;

    private record Candidate(long pid, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public static void main(String[] args) {
        if (args.length == 2 && args[0].equals("--inject")) {
            try {
                Path[] jars = prepareJars();
                attach(Long.parseLong(args[1]), jars[0], jars[1]);
                System.out.println("Injection request completed for PID " + args[1]);
            } catch (Throwable throwable) {
                System.err.println("Injection failed: " + rootMessage(throwable));
                System.exit(1);
            }
            return;
        }
        if (args.length == 1 && args[0].equals("--list")) {
            for (Candidate candidate : findMinecraftInstances()) {
                System.out.println(candidate.label());
            }
            return;
        }
        SwingUtilities.invokeLater(() -> new InjectorApp().show());
    }

    private InjectorApp() {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Throwable ignored) {
        }
    }

    private void show() {
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(20, 22, 18, 22));
        root.setBackground(new Color(24, 24, 30));

        JLabel title = new JLabel("Vape v4 Injector");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        title.setForeground(new Color(245, 245, 250));

        JLabel subtitle = new JLabel("Select a running Minecraft instance and click Inject.");
        subtitle.setForeground(new Color(180, 180, 195));

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(title);
        header.add(Box.createVerticalStrut(4));
        header.add(subtitle);

        JLabel instanceLabel = new JLabel("Minecraft instance");
        instanceLabel.setForeground(new Color(220, 220, 230));

        combo.setPreferredSize(new Dimension(480, 32));
        combo.setMaximumRowCount(12);

        JPanel selector = new JPanel();
        selector.setOpaque(false);
        selector.setLayout(new BoxLayout(selector, BoxLayout.Y_AXIS));
        selector.add(instanceLabel);
        selector.add(Box.createVerticalStrut(6));
        selector.add(combo);

        refreshButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        injectButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        injectButton.setFont(injectButton.getFont().deriveFont(Font.BOLD, 15f));
        injectButton.setPreferredSize(new Dimension(160, 38));
        refreshButton.setPreferredSize(new Dimension(130, 38));

        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
        buttons.add(refreshButton);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(Box.createHorizontalGlue());
        buttons.add(injectButton);

        statusArea.setEditable(false);
        statusArea.setLineWrap(true);
        statusArea.setWrapStyleWord(true);
        statusArea.setOpaque(false);
        statusArea.setForeground(new Color(200, 200, 210));
        statusArea.setFont(statusArea.getFont().deriveFont(12f));
        statusArea.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        JScrollPane statusScroll = new JScrollPane(statusArea);
        statusScroll.setBorder(BorderFactory.createLineBorder(new Color(60, 60, 72)));
        statusScroll.setPreferredSize(new Dimension(480, 92));
        statusScroll.setOpaque(false);
        statusScroll.getViewport().setOpaque(false);

        root.add(header, BorderLayout.NORTH);
        root.add(selector, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(new Color(24, 24, 30));
        content.add(root, BorderLayout.NORTH);
        JPanel statusWrapper = new JPanel(new BorderLayout());
        statusWrapper.setBorder(new EmptyBorder(0, 22, 18, 22));
        statusWrapper.setBackground(new Color(24, 24, 30));
        statusWrapper.add(statusScroll, BorderLayout.CENTER);
        content.add(statusWrapper, BorderLayout.CENTER);

        frame.setContentPane(content);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(560, 330));
        frame.pack();
        frame.setLocationRelativeTo(null);

        String iconPath = System.getProperty("openvape.icon");
        if (iconPath != null && !iconPath.isBlank()) {
            try {
                Path iconFile = Path.of(iconPath);
                if (Files.isRegularFile(iconFile)) {
                    frame.setIconImage(new javax.swing.ImageIcon(iconFile.toString()).getImage());
                }
            } catch (Throwable ignored) {
            }
        }

        refreshButton.addActionListener(this::onRefresh);
        injectButton.addActionListener(this::onInject);
        combo.addActionListener(event -> updateInjectState());
        frame.setVisible(true);

        refreshCandidates();
        Timer timer = new Timer(2000, event -> refreshCandidates());
        timer.setRepeats(true);
        timer.start();
    }

    private void onRefresh(ActionEvent event) {
        refreshCandidates();
    }

    private void updateInjectState() {
        injectButton.setEnabled(!busy && combo.getSelectedItem() != null);
    }

    private void refreshCandidates() {
        if (busy) {
            return;
        }
        List<Candidate> found = findMinecraftInstances();
        if (found.equals(currentCandidates)) {
            return;
        }
        Candidate previous = (Candidate) combo.getSelectedItem();
        currentCandidates = found;
        model.removeAllElements();
        for (Candidate candidate : found) {
            model.addElement(candidate);
        }
        if (previous != null) {
            for (int index = 0; index < found.size(); index++) {
                if (found.get(index).pid() == previous.pid()) {
                    combo.setSelectedIndex(index);
                    break;
                }
            }
        }
        if (found.isEmpty()) {
            setStatus("No running Minecraft instance found.\nStart Minecraft 1.21.11 Fabric and refresh the list.", false);
        } else if (statusArea.getText().isBlank() || statusArea.getText().startsWith("Keine laufende")) {
            setStatus("Found " + found.size() + " Minecraft instance(s).", false);
        }
        updateInjectState();
    }

    private void onInject(ActionEvent event) {
        Candidate candidate = (Candidate) combo.getSelectedItem();
        if (candidate == null || busy) {
            return;
        }
        busy = true;
        updateInjectState();
        refreshButton.setEnabled(false);
        combo.setEnabled(false);
        setStatus("Injecting into PID " + candidate.pid() + " ...", false);

        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() throws Exception {
                Path[] jars = prepareJars();
                attach(candidate.pid(), jars[0], jars[1]);
                Path log = Path.of("/proc", Long.toString(candidate.pid()), "cwd", "logs", "latest.log");
                String logText = Files.isRegularFile(log) ? log.toAbsolutePath().normalize().toString() : "Minecraft log";
                return "Injection started (PID " + candidate.pid() + ").\n" +
                        "Press Right Shift in-game to open the GUI.\n" +
                        "Log: " + logText;
            }

            @Override
            protected void done() {
                busy = false;
                refreshButton.setEnabled(true);
                combo.setEnabled(true);
                try {
                    setStatus(get(), true);
                } catch (Throwable throwable) {
                    setStatus("Injection failed:\n" + rootMessage(throwable), false);
                }
                updateInjectState();
                refreshCandidates();
            }
        };
        worker.execute();
    }

    private void setStatus(String text, boolean success) {
        statusArea.setForeground(success ? new Color(130, 230, 150) : new Color(210, 210, 220));
        statusArea.setText(text);
        statusArea.setCaretPosition(0);
    }

    private static List<Candidate> findMinecraftInstances() {
        List<Candidate> result = new ArrayList<>();
        long self = ProcessHandle.current().pid();
        for (VirtualMachineDescriptor descriptor : VirtualMachine.list()) {
            long pid;
            try {
                pid = Long.parseLong(descriptor.id());
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (pid == self) {
                continue;
            }
            String cmdline = readCmdline(pid);
            String lower = (cmdline + " " + descriptor.displayName()).toLowerCase(Locale.ROOT);
            if (lower.contains("gg.vape.injector.injectorapp")) {
                continue;
            }
            boolean minecraft = lower.contains("org.prismlauncher.entrypoint")
                    || lower.contains("net.fabricmc.loader")
                    || lower.contains("net.minecraft.client.main")
                    || lower.contains("minecraft-1.21");
            if (!minecraft) {
                continue;
            }
            boolean fabric = lower.contains("fabric");
            String version = "";
            Matcher matcher = MC_VERSION.matcher(cmdline);
            if (matcher.find()) {
                version = " " + matcher.group(1);
            }
            String label = "PID " + pid + "  •  Minecraft" + version + (fabric ? " (Fabric)" : "");
            result.add(new Candidate(pid, label));
        }
        result.sort(Comparator.comparingLong(Candidate::pid));
        return result;
    }

    private static String readCmdline(long pid) {
        try {
            byte[] data = Files.readAllBytes(Path.of("/proc", Long.toString(pid), "cmdline"));
            return new String(data, StandardCharsets.UTF_8).replace('\0', ' ');
        } catch (IOException | SecurityException ignored) {
            return "";
        }
    }

    private static Path[] prepareJars() throws IOException {
        String sourceAgent = Objects.requireNonNull(System.getProperty("openvape.agent"), "openvape.agent not set");
        String sourcePayload = Objects.requireNonNull(System.getProperty("openvape.payload"), "openvape.payload not set");
        Path cacheDir = cacheDir();
        Files.createDirectories(cacheDir);
        Path agent = copyJar(Path.of(sourceAgent), cacheDir.resolve("openvape-linux-agent.jar"));
        Path payload = copyJar(Path.of(sourcePayload), cacheDir.resolve("openvape-payload.jar"));
        return new Path[]{agent, payload};
    }

    private static Path cacheDir() {
        String xdg = System.getenv("XDG_CACHE_HOME");
        Path base = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(System.getProperty("user.home"), ".cache");
        return base.resolve("openvape-injector");
    }

    private static Path copyJar(Path source, Path target) throws IOException {
        if (!Files.isRegularFile(source)) {
            throw new IOException("File not found: " + source);
        }
        Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return target;
    }

    private static void attach(long pid, Path agentJar, Path payloadJar) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(Long.toString(pid));
        try {
            vm.loadAgent(agentJar.toString(), payloadJar.toString());
        } finally {
            vm.detach();
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return current.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}

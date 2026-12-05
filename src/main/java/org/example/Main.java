package org.example;

import org.example.launcher.RiotClientLauncher;
import org.example.lifecycle.ProxyLifecycleManager;
import org.example.resolver.RiotInstallationResolver;
import org.example.yaml.SystemYamlManager;

import java.io.File;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;

public class Main {

    public static void main(String[] args) {

        // Recovery path: if the app was force-killed (taskkill/crash) before the shutdown hook ran,
        // system.yaml stays pointing at local ports and the real client can't connect. "--restore"
        // just puts the backup back, without launching proxies or touching the Riot processes.
        if (hasFlag(args, "--restore", "-restore", "restore")) {
            restoreOnly();
            return;
        }

        // Verbose auth-flow logging is OFF by default (keeps tokens/credentials out of stdout).
        if (hasFlag(args, "--debug-auth", "-debug-auth", "debug-auth")) {
            org.example.proxy.AuthLog.setEnabled(true);
            System.out.println("[Main] Auth debug logging ENABLED (sensitive values are masked).");
        }

        ProxyLifecycleManager manager = null;
        try {
            File systemYaml = RiotInstallationResolver.resolveSystemYaml();
            SystemYamlManager yamlManager = new SystemYamlManager(systemYaml);
            manager = ProxyLifecycleManager.initialize(yamlManager);

            final ProxyLifecycleManager finalManager = manager;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("[ShutdownHook] Cleanup process started...");
                finalManager.close();
            }, "Proxy-Shutdown-Hook"));

            System.out.println("[Main] Modifying system.yaml to apply local port redirections...");
            yamlManager.rewrite();

            System.out.println("[Main] Starting HTTP Config Proxy Server...");
            manager.startConfigProxy(21123);

            manager.startTunnelProxies();

            // Live per-session .txt log of every captured request (tail-able; survives a hard kill).
            org.example.ui.SessionLogger.getInstance().start();

            System.out.println("[Main] Starting request visualizer GUI...");
            javax.swing.SwingUtilities.invokeLater(() -> {
                try {
                    org.example.ui.RequestVisualizerFrame visualizer = new org.example.ui.RequestVisualizerFrame();
                    visualizer.setVisible(true);
                } catch (Exception e) {
                    System.err.println("[Main] Failed to start request visualizer GUI: " + e.getMessage());
                    e.printStackTrace();
                }
            });

            System.out.println("[Main] Launching Riot Client with config redirect...");
            try {
                RiotClientLauncher.launch(21123);
            } catch (Exception e) {
                System.err.println("[Main] Warning: Failed to launch Riot Client automatically: " + e.getMessage());
            }

            System.out.println("\n==================================================");
            System.out.println("The League client is now proxied through localhost.");
            System.out.println("To stop the proxy, restore config, and exit, type 'exit' or press Ctrl+C.");
            System.out.println("==================================================");

            boolean exitRequested = false;
            try (Scanner scanner = new Scanner(System.in)) {
                while (scanner.hasNextLine()) {
                    String line = scanner.nextLine().trim();
                    if (line.equalsIgnoreCase("exit") || line.equalsIgnoreCase("quit")) {
                        exitRequested = true;
                        break;
                    }
                }
            }

            if (!exitRequested) {
                // stdin closed or unavailable (e.g. started with javaw / double-clicked jar).
                // Keep the proxies alive; closing the GUI window or Ctrl+C shuts everything down.
                System.out.println("[Main] No console input available. Close the visualizer window to exit.");
                new CountDownLatch(1).await();
            }

            System.out.println("[Main] Exiting application normally...");

        } catch (Exception e) {
            System.err.println("\n[Main] Fatal Error during initialization: " + e.getMessage());
            if (e.getCause() != null) {
                System.err.println("Cause: " + e.getCause().getMessage());
            }
            e.printStackTrace();
        } finally {
            if (manager != null) {
                manager.close();
            }
        }
    }

    private static boolean hasFlag(String[] args, String... names) {
        for (String arg : args) {
            for (String name : names) {
                if (arg.equalsIgnoreCase(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Restores system.yaml from its backup and exits — no proxies, no GUI, no Riot relaunch. */
    private static void restoreOnly() {
        System.out.println("[Main] Restore mode: putting the original system.yaml back from backup.");
        try {
            File systemYaml = RiotInstallationResolver.resolveSystemYaml();
            SystemYamlManager yamlManager = new SystemYamlManager(systemYaml);
            yamlManager.restore();
            System.out.println("[Main] Done. You can start the League client normally now.");
        } catch (Exception e) {
            System.err.println("[Main] Could not restore system.yaml: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
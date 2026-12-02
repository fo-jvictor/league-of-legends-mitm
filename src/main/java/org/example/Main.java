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
}
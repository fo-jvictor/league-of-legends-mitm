package org.example.yaml;

import org.example.proxy.UrlRewriter;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SystemYamlManager {

    private static final int DEFAULT_LCDS_PORT = 2099;

    private final File systemYamlFile;
    private final File backupYamlFile;
    private final Map<Integer, String> portToHostMap = new HashMap<>();
    private final Map<Integer, Integer> portToRemotePortMap = new HashMap<>();
    private boolean isModified = false;

    public SystemYamlManager(File systemYamlFile) {
        this.systemYamlFile = systemYamlFile;
        this.backupYamlFile = new File(systemYamlFile.getParent(), "system.yaml.backup");
    }


    public synchronized void rewrite() throws IOException {
        if (isModified) {
            System.out.println("[YamlManager] Already modified, skipping rewrite.");
            return;
        }

        Path path = systemYamlFile.toPath();
        Path backupPath = backupYamlFile.toPath();

        if (backupYamlFile.exists()) {
            System.out.println("[YamlManager] Backup file already exists. Restoring it first to ensure clean state.");
            restore();
        }
        
        Files.copy(path, backupPath, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("[YamlManager] Created backup of system.yaml at: " + backupYamlFile.getAbsolutePath());

        List<String> originalLines = Files.readAllLines(path);
        List<String> modifiedLines = new ArrayList<>();

        // 2. Perform LCDS replacements line-by-line
        int basePort = 21110;
        int i = 0;
        while (i < originalLines.size()) {
            String line = originalLines.get(i);
            modifiedLines.add(line);

            if (line.trim().equals("lcds:")) {
                if (i + 1 < originalLines.size() && originalLines.get(i + 1).contains("lcds_host:")) {
                    String hostLine = originalLines.get(i + 1);
                    int colonIdx = hostLine.indexOf(":");
                    if (colonIdx != -1) {
                        String originalHost = hostLine.substring(colonIdx + 1).trim();
                        originalHost = originalHost.replace("\"", "").replace("'", "");

                        String relayHost = originalHost;
                        if (originalHost.contains(".")) {
                            int firstDot = originalHost.indexOf(".");
                            int secondDot = originalHost.indexOf(".", firstDot + 1);
                            if (secondDot != -1) {
                                String region = originalHost.substring(firstDot + 1, secondDot);
                                relayHost = String.format("feapp.%s.lol.pvp.net", region);
                            }
                        }

                        String indentation = hostLine.substring(0, hostLine.indexOf("lcds_host:"));
                        modifiedLines.add(indentation + "lcds_host: 127.0.0.1");

                        if (i + 2 < originalLines.size() && originalLines.get(i + 2).contains("lcds_port:")) {
                            String portLine = originalLines.get(i + 2);
                            String portIndentation = portLine.substring(0, portLine.indexOf("lcds_port:"));
                            int localPort = ++basePort;
                            int remotePort = parsePort(portLine, DEFAULT_LCDS_PORT);

                            modifiedLines.add(portIndentation + "lcds_port: " + localPort);
                            portToHostMap.put(localPort, relayHost);
                            portToRemotePortMap.put(localPort, remotePort);
                            System.out.println("[YamlManager] Redirecting " + relayHost + ":" + remotePort + " to local port " + localPort);

                            i += 3;
                            continue;
                        } else {
                            modifiedLines.remove(modifiedLines.size() - 1);
                        }
                    }
                }
            }
            i++;
        }

        String content = String.join("\n", modifiedLines);
        content = UrlRewriter.rewriteUrls(content, "[YamlManager]");

        Files.writeString(path, content);
        isModified = true;
        System.out.println("[YamlManager] Successfully rewrote system.yaml with local redirections.");
    }

    /** Reads the number after "lcds_port:" (quotes allowed); returns the fallback if it can't be parsed. */
    private static int parsePort(String portLine, int fallback) {
        String value = portLine.substring(portLine.indexOf("lcds_port:") + "lcds_port:".length())
                .replace("\"", "").replace("'", "").trim();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            System.err.println("[YamlManager] Could not parse lcds_port '" + value + "', using " + fallback);
            return fallback;
        }
    }

    /**
     * Restores the backup of system.yaml to the original file.
     */
    public synchronized void restore() {
        if (!backupYamlFile.exists()) {
            System.out.println("[YamlManager] No backup file to restore.");
            return;
        }

        try {
            Files.copy(backupYamlFile.toPath(), systemYamlFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.delete(backupYamlFile.toPath());
            isModified = false;
            System.out.println("[YamlManager] Successfully restored original system.yaml and removed backup.");
        } catch (IOException e) {
            System.err.println("[YamlManager] Error restoring system.yaml backup: " + e.getMessage());
        }
    }

    public Map<Integer, String> getPortToHostMap() {
        return portToHostMap;
    }

    /** Original lcds_port for the given local tunnel port (defaults to 2099). */
    public int getRemotePort(int localPort) {
        return portToRemotePortMap.getOrDefault(localPort, DEFAULT_LCDS_PORT);
    }

    public boolean isModified() {
        return isModified;
    }
}

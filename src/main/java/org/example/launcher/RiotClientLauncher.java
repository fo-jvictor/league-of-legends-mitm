package org.example.launcher;

import org.example.resolver.RiotInstallationResolver;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class RiotClientLauncher {

    public static void killRunningClients() {
        System.out.println("[Launcher] Closing existing Riot/League processes to force configuration reload...");
        
        String[] processesToKill = {
            "RiotClientServices.exe",
            "RiotClientUx.exe",
            "RiotClientUxRender.exe",
            "Riot Client.exe",
            "RiotClientCrashHandler.exe",
            "LeagueClient.exe",
            "LeagueClientUx.exe",
            "LeagueClientUxRender.exe",
            "LeagueCrashHandler.exe",
            "LeagueCrashHandler64.exe"
        };

        for (String proc : processesToKill) {
            try {
                new ProcessBuilder("taskkill", "/F", "/IM", proc, "/T")
                        .redirectErrorStream(true)
                        .start()
                        .waitFor();
            } catch (Exception e) {
            }
        }
        
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }


    public static void launch(int configProxyPort) throws IOException {
        killRunningClients();

        File riotClientExe = RiotInstallationResolver.resolveRiotClientServices();
        if (!riotClientExe.exists()) {
            throw new IOException("RiotClientServices.exe not found.");
        }

        List<String> command = new ArrayList<>();
        command.add(riotClientExe.getAbsolutePath());
        command.add("--client-config-url=http://127.0.0.1:" + configProxyPort);
        command.add("--launch-product=league_of_legends");
        command.add("--launch-patchline=live");
        command.add("--allow-multiple-clients");

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.directory(riotClientExe.getParentFile());
        
        System.out.println("[Launcher] Executing: " + String.join(" ", command));
        processBuilder.start();
        System.out.println("[Launcher] Riot Client launched successfully with configuration redirect.");
    }
}

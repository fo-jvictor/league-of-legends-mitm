package org.example.resolver;

import org.json.JSONObject;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

public class RiotInstallationResolver {

    private static final String RIOT_GAMES_FOLDER = "Riot Games";
    private static final String RIOT_INSTALLS_JSON = "RiotClientInstalls.json";
    private static final String METADATA_FOLDER = "Metadata";
    private static final String LOL_LIVE_FOLDER = "league_of_legends.live";
    private static final String LOL_PRODUCT_SETTINGS = "league_of_legends.live.product_settings.yaml";


    public static File resolveSystemYaml() throws IOException {
        String programData = System.getenv("ALLUSERSPROFILE");
        if (programData != null) {
            Path metadataPath = Paths.get(programData)
                    .resolve(RIOT_GAMES_FOLDER)
                    .resolve(METADATA_FOLDER)
                    .resolve(LOL_LIVE_FOLDER)
                    .resolve(LOL_PRODUCT_SETTINGS);

            File metadataFile = metadataPath.toFile();
            if (metadataFile.exists()) {
                try {
                    Yaml yaml = new Yaml();
                    try (FileReader reader = new FileReader(metadataFile)) {
                        Map<String, Object> data = yaml.load(reader);
                        if (data != null && data.containsKey("product_install_full_path")) {
                            String installPath = (String) data.get("product_install_full_path");
                            File systemYaml = Paths.get(installPath).resolve("system.yaml").toFile();
                            if (systemYaml.exists()) {
                                System.out.println("[Resolver] Located system.yaml via Riot metadata: " + systemYaml.getAbsolutePath());
                                return systemYaml;
                            }
                        }
                    }
                } catch (Exception e) {
                    System.err.println("[Resolver] Warning: Failed to parse Riot product settings YAML: " + e.getMessage());
                }
            }
        }

        String[] possibleRoots = {"C:", "D:", "E:", "F:"};
        for (String root : possibleRoots) {
            Path path = Paths.get(root, "Riot Games", "League of Legends", "system.yaml");
            File file = path.toFile();
            if (file.exists()) {
                System.out.println("[Resolver] Located system.yaml via fallback path: " + file.getAbsolutePath());
                return file;
            }
        }

        throw new FileNotFoundException("Could not locate League of Legends system.yaml file automatically.");
    }


    public static File resolveRiotClientServices() throws IOException {
        String programData = System.getenv("ALLUSERSPROFILE");
        if (programData != null) {
            Path installsJsonPath = Paths.get(programData)
                    .resolve(RIOT_GAMES_FOLDER)
                    .resolve(RIOT_INSTALLS_JSON);

            File installsJsonFile = installsJsonPath.toFile();
            if (installsJsonFile.exists()) {
                try {
                    String content = new String(Files.readAllBytes(installsJsonPath));
                    JSONObject json = new JSONObject(content);
                    // Standard keys in RiotClientInstalls.json: "rc_default", "rc_live"
                    for (String key : json.keySet()) {
                        String pathStr = json.getString(key);
                        File file = new File(pathStr);
                        if (file.exists()) {
                            System.out.println("[Resolver] Located RiotClientServices.exe via installs JSON: " + file.getAbsolutePath());
                            return file;
                        }
                    }
                } catch (Exception e) {
                    System.err.println("[Resolver] Warning: Failed to parse RiotClientInstalls.json: " + e.getMessage());
                }
            }
        }

        // Fallbacks
        String[] possibleRoots = {"C:", "D:", "E:", "F:"};
        for (String root : possibleRoots) {
            Path path = Paths.get(root, "Riot Games", "Riot Client", "RiotClientServices.exe");
            File file = path.toFile();
            if (file.exists()) {
                System.out.println("[Resolver] Located RiotClientServices.exe via fallback path: " + file.getAbsolutePath());
                return file;
            }
        }

        throw new FileNotFoundException("Could not locate RiotClientServices.exe automatically.");
    }
}

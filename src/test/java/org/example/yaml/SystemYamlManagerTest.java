package org.example.yaml;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the system.yaml rewrite/restore — the part that, if wrong, leaves the League client
 * pointing at dead local ports. The sample yaml uses only excluded URLs so the rewrite never
 * tries to spin up real reverse proxies.
 */
class SystemYamlManagerTest {

    // lcds block + an excluded (clientconfig) URL that must be left untouched.
    private static final String ORIGINAL = String.join("\n",
            "region_data:",
            "  EUW1:",
            "    servers:",
            "      lcds:",
            "        lcds_host: \"prod.euw1.lol.riotgames.com\"",
            "        lcds_port: 2099",
            "      misc:",
            "        config_url: \"https://clientconfig.rpg.riotgames.com/api/v1/config\"");

    private static File writeYaml(Path dir, String content) throws IOException {
        File file = dir.resolve("system.yaml").toFile();
        Files.writeString(file.toPath(), content);
        return file;
    }

    @Test
    void rewriteRedirectsLcdsAndBacksUp(@TempDir Path dir) throws IOException {
        File yaml = writeYaml(dir, ORIGINAL);
        SystemYamlManager manager = new SystemYamlManager(yaml);

        manager.rewrite();

        String rewritten = Files.readString(yaml.toPath());
        assertTrue(rewritten.contains("lcds_host: 127.0.0.1"), "lcds_host should point to localhost");
        assertTrue(rewritten.contains("lcds_port: 21111"), "lcds_port should be the first local port");
        assertFalse(rewritten.contains("prod.euw1.lol.riotgames.com"), "original lcds host should be gone");
        assertTrue(rewritten.contains("https://clientconfig.rpg.riotgames.com/api/v1/config"),
                "excluded URL must be left untouched");

        assertEquals("feapp.euw1.lol.pvp.net", manager.getPortToHostMap().get(21111));
        assertEquals(2099, manager.getRemotePort(21111));
        assertTrue(manager.isModified());
        assertTrue(new File(dir.toFile(), "system.yaml.backup").exists(), "backup should exist after rewrite");
    }

    @Test
    void restoreBringsBackTheOriginalAndRemovesBackup(@TempDir Path dir) throws IOException {
        File yaml = writeYaml(dir, ORIGINAL);
        SystemYamlManager manager = new SystemYamlManager(yaml);

        manager.rewrite();
        manager.restore();

        assertEquals(ORIGINAL, Files.readString(yaml.toPath()), "restore should reproduce the original byte-for-byte");
        assertFalse(new File(dir.toFile(), "system.yaml.backup").exists(), "backup should be removed after restore");
        assertFalse(manager.isModified());
    }

    @Test
    void rewriteRecoversFromAStaleModifiedYaml(@TempDir Path dir) throws IOException {
        // Simulate a force-kill: system.yaml is left modified and a backup with the original survives.
        File yaml = writeYaml(dir, "GARBAGE: left-over modified content\n");
        Files.writeString(dir.resolve("system.yaml.backup"), ORIGINAL);

        SystemYamlManager manager = new SystemYamlManager(yaml);
        manager.rewrite(); // must restore the backup first, then rewrite from the clean original

        String rewritten = Files.readString(yaml.toPath());
        assertFalse(rewritten.contains("GARBAGE"), "stale modified content must be discarded");
        assertTrue(rewritten.contains("lcds_host: 127.0.0.1"));
        assertTrue(rewritten.contains("lcds_port: 21111"));
        assertTrue(new File(dir.toFile(), "system.yaml.backup").exists());
    }
}

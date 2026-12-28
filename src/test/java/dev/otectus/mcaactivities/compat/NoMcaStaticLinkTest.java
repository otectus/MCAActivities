package dev.otectus.mcaactivities.compat;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Enforces zero static MCA Reborn or Table Top Craft bytecode linkage in compiled main classes.
 */
class NoMcaStaticLinkTest {
    private static final List<String> FORBIDDEN_SLASH_NEEDLES = List.of(
            "neoforge/net/mca",
            "neoforge/net/conczin/mca",
            "forge/net/mca",
            "forge/net/conczin/mca",
            "net/conczin/mca",
            "net/mca/",
            "andrews/table_top_craft",
            "dev/otectus/mcaconversations/",
            "com/crims/effectiveinstruments/",
            "com/otectus/runicskills/",
            "com/otectus/runic_races/",
            "com/otectus/runic_gods/",
            "com/otectus/immersivesmithing/",
            "sfiomn/legendarysurvivaloverhaul/",
            "com/pockyl/handson_fishing/"
    );

    @Test
    void compiledClassesHaveZeroStaticMcaOrTtcLinkage() throws Exception {
        String rawDirs = System.getProperty("mcaactivities.mainClasses", "");
        assertTrue(!rawDirs.isBlank(), "mcaactivities.mainClasses system property must be set");

        List<String> hits = new ArrayList<>();
        for (String dir : rawDirs.split(java.io.File.pathSeparator)) {
            Path root = Paths.get(dir.trim());
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> walk = Files.walk(root)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String bytes = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                    for (String needle : FORBIDDEN_SLASH_NEEDLES) {
                        if (bytes.contains(needle)) {
                            hits.add(root.relativize(file) + " -> " + needle);
                        }
                    }
                }
            }
        }
        assertTrue(hits.isEmpty(), "Forbidden static MCA/TTC references found: " + hits);
    }
}

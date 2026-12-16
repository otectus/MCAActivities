package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBinding;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies every Table Top Craft reflection handle against the published 1.20.1-6.1.2 jar.
 */
class TableTopCraftBindingProbeTest {

    @Test
    void bindingResolvesCleanlyAgainstPublishedTableTopCraftJar() throws Exception {
        String jarStr = System.getProperty("mcaactivities.probe.ttcJar", "");
        String expectedSha = System.getProperty("mcaactivities.probe.ttcSha256", "");
        Assumptions.assumeFalse(jarStr.isBlank(), "TTC probe jar property not provided");
        Path jar = Paths.get(jarStr);
        Assumptions.assumeTrue(Files.isRegularFile(jar), "TTC probe jar missing: " + jar);

        if (!expectedSha.isBlank()) {
            byte[] bytes = Files.readAllBytes(jar);
            String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            assertEquals(expectedSha.toLowerCase(), actual.toLowerCase(), "TTC jar SHA-256 mismatch");
        }

        try (URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()},
                TableTopCraftBindingProbeTest.class.getClassLoader())) {
            TableTopCraftBinding.Resolution res = TableTopCraftBinding.resolveAgainst(loader);
            assertEquals(List.of(), res.unresolved(), "Unresolved TTC members: " + res.unresolved());
            assertEquals(TableTopCraftBinding.Status.BOUND, res.status());
        }
    }

    @Test
    void bindingAbsentWithoutTableTopCraftJar() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            TableTopCraftBinding.Resolution res = TableTopCraftBinding.resolveAgainst(empty);
            assertEquals(TableTopCraftBinding.Status.ABSENT, res.status());
        }
    }
}

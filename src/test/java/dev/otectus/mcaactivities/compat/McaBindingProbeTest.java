package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.compat.mca.McaBinding;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McaBindingProbeTest {
    private static final String JARS_PROPERTY = "mcaactivities.probe.mcaJars";

    @Test
    void manifestResolvesAgainstEveryProbedMcaJar() throws Exception {
        List<Path> jars = probeJars();
        Assumptions.assumeFalse(jars.isEmpty(), "No MCA probe jars configured");

        for (Path jar : jars) {
            try (URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()},
                    McaBindingProbeTest.class.getClassLoader())) {
                McaBinding.Resolution res = McaBinding.resolveAgainst(loader);
                assertNotNull(res.root(), "No candidate root matched " + jar.getFileName());
                assertEquals(List.of(), res.unresolvedRequired(),
                        jar.getFileName() + " missing required MCA members: " + res.unresolvedRequired());
                assertEquals(McaBinding.Status.BOUND, res.status(), jar.getFileName().toString());
            }
        }
    }

    @Test
    void resolutionWithoutMcaIsAbsentAndNeverThrows() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            McaBinding.Resolution res = McaBinding.resolveAgainst(empty);
            assertEquals(McaBinding.Status.ABSENT, res.status());
            assertNull(res.root());
            assertTrue(res.unresolvedRequired().isEmpty());
            assertNotNull(res.handle(McaBinding.GET_VILLAGER_BRAIN));
        }
    }

    private static List<Path> probeJars() {
        List<Path> jars = new ArrayList<>();
        for (String entry : System.getProperty(JARS_PROPERTY, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path p = Paths.get(entry.trim());
                if (Files.isRegularFile(p)) jars.add(p);
            }
        }
        return jars;
    }
}

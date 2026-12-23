package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBinding;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every Table Top Craft reflection handle, feature probe, and mixin target signature
 * against the published 1.20.1-6.1.2 jar without static bytecode linkage.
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
            for (TableTopCraftBinding.Feature f : TableTopCraftBinding.Feature.values()) {
                assertTrue(res.isFeatureBound(f), "Feature should be bound: " + f + " missing=" + res.unresolvedFor(f));
            }
            assertEquals(TabletopBoardBridge.CapabilityState.OPERATIONAL, res.chessBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.OPERATIONAL, res.connectFourBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.OPERATIONAL, res.ticTacToeBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.OPERATIONAL, res.timerBindingState());
        }

        // Verify all 9 optional mixin target methods exist uniquely in the published TTC 6.1.2 jar.
        Map<String, String> mixinTargets = Map.of(
                "andrews.table_top_craft.network.server.MessageServerDoChessBoardInteraction", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerDoPawnPromotion", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerNewChessGame", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerLoadFEN", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerDoConnectFourInteraction", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerAdjustChessTimerTime", "lambda$handle$2",
                "andrews.table_top_craft.network.server.MessageServerPauseChessTimer", "lambda$handle$0",
                "andrews.table_top_craft.network.server.MessageServerResetChessTimer", "lambda$handle$0",
                "andrews.table_top_craft.block_entities.ChessTimerBlockEntity", "tick"
        );
        try (JarFile jf = new JarFile(jar.toFile())) {
            for (var entry : mixinTargets.entrySet()) {
                String path = entry.getKey().replace('.', '/') + ".class";
                JarEntry je = jf.getJarEntry(path);
                assertTrue(je != null, "Missing TTC mixin target class: " + entry.getKey());
                ClassNode cn = new ClassNode();
                try (InputStream in = jf.getInputStream(je)) {
                    new ClassReader(in).accept(cn, ClassReader.SKIP_CODE);
                }
                long matches = cn.methods.stream().filter(m -> m.name.equals(entry.getValue())).count();
                assertEquals(1L, matches, "Expected unique method " + entry.getValue() + " in " + entry.getKey());
            }
        }
    }

    @Test
    void bindingAbsentWithoutTableTopCraftJar() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            TableTopCraftBinding.Resolution res = TableTopCraftBinding.resolveAgainst(empty);
            assertEquals(TableTopCraftBinding.Status.ABSENT, res.status());
            assertEquals(TabletopBoardBridge.CapabilityState.ABSENT, res.chessBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.ABSENT, res.connectFourBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.ABSENT, res.ticTacToeBindingState());
            assertEquals(TabletopBoardBridge.CapabilityState.ABSENT, res.timerBindingState());
        }
    }

    @Test
    void publishedJarRegistersExactBoardAndClockInventoryAndExcludesDecorativeFigure() throws Exception {
        String jarStr = System.getProperty("mcaactivities.probe.ttcJar", "");
        Assumptions.assumeFalse(jarStr.isBlank(), "TTC probe jar property not provided");
        Path jar = Paths.get(jarStr);
        Assumptions.assumeTrue(Files.isRegularFile(jar), "TTC probe jar missing: " + jar);

        try (JarFile jf = new JarFile(jar.toFile())) {
            JarEntry blocksEntry = jf.getJarEntry("andrews/table_top_craft/registry/TTCBlocks.class");
            assertTrue(blocksEntry != null, "Missing TTCBlocks.class");
            ClassNode blocksNode = new ClassNode();
            try (InputStream in = jf.getInputStream(blocksEntry)) {
                new ClassReader(in).accept(blocksNode, ClassReader.SKIP_CODE);
            }
            int chess = 0;
            int connectFour = 0;
            int ticTacToe = 0;
            int timers = 0;
            int decorativeFigure = 0;
            for (FieldNode f : blocksNode.fields) {
                if (!"Lnet/minecraftforge/registries/RegistryObject;".equals(f.desc)) continue;
                if (f.name.endsWith("_CHESS_TIMER")) timers++;
                else if (f.name.endsWith("_CHESS")) chess++;
                else if (f.name.endsWith("_CONNECT_FOUR")) connectFour++;
                else if ("TIC_TAC_TOE".equals(f.name)) ticTacToe++;
                else if ("CHESS_PIECE_FIGURE".equals(f.name)) decorativeFigure++;
            }
            assertEquals(43, chess, "Expected 43 Chessboard registrations in TTC 6.1.2");
            assertEquals(43, connectFour, "Expected 43 Connect Four registrations in TTC 6.1.2");
            assertEquals(1, ticTacToe, "Expected 1 Tic-Tac-Toe registration in TTC 6.1.2");
            assertEquals(43, timers, "Expected 43 Chess Timer registrations in TTC 6.1.2");
            assertEquals(1, decorativeFigure, "Expected 1 decorative ChessPieceFigure registration in TTC 6.1.2");

            // Confirm ChessPieceFigureBlock does NOT inherit from ChessBlock, ConnectFourBlock, TicTacToeBlock, or ChessTimerBlock
            JarEntry figEntry = jf.getJarEntry("andrews/table_top_craft/objects/blocks/ChessPieceFigureBlock.class");
            assertTrue(figEntry != null, "Missing ChessPieceFigureBlock.class");
            ClassNode figNode = new ClassNode();
            try (InputStream in = jf.getInputStream(figEntry)) {
                new ClassReader(in).accept(figNode, ClassReader.SKIP_CODE);
            }
            assertFalse(figNode.superName.contains("ChessBlock"), "Decorative figure must not inherit ChessBlock");
            assertFalse(figNode.superName.contains("ConnectFourBlock"), "Decorative figure must not inherit ConnectFourBlock");
            assertFalse(figNode.superName.contains("TicTacToeBlock"), "Decorative figure must not inherit TicTacToeBlock");
            assertFalse(figNode.superName.contains("ChessTimerBlock"), "Decorative figure must not inherit ChessTimerBlock");
        }
    }

    @Test
    void locationDiscoveryRequiresExactGameCompatibilityForBridgeBoards() {
        ResourceLocation chess = new ResourceLocation("mcaactivities", "chess");
        ResourceLocation c4 = new ResourceLocation("mcaactivities", "connect_four");
        ResourceLocation ttt = new ResourceLocation("mcaactivities", "tic_tac_toe");

        assertTrue(LocationDiscoveryService.bridgeGameMatchesDesired(chess, Set.of("chess")));
        assertTrue(LocationDiscoveryService.bridgeGameMatchesDesired(chess, Set.of("chessboard")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(chess, Set.of("game_table")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(chess, Set.of("connect_four")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(chess, Set.of("tic_tac_toe")));

        assertTrue(LocationDiscoveryService.bridgeGameMatchesDesired(c4, Set.of("connect_four")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(c4, Set.of("chessboard")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(c4, Set.of("game_table")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(c4, Set.of("tic_tac_toe")));

        assertTrue(LocationDiscoveryService.bridgeGameMatchesDesired(ttt, Set.of("tic_tac_toe")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(ttt, Set.of("chessboard")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(ttt, Set.of("game_table")));
        assertFalse(LocationDiscoveryService.bridgeGameMatchesDesired(ttt, Set.of("connect_four")));
    }
}

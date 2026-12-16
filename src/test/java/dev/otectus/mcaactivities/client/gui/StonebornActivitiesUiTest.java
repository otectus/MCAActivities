package dev.otectus.mcaactivities.client.gui;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Verifies WCAG text contrast, Stoneborn shader safety, 32x32 icon atlas integrity, and 0 blue pixels.
 */
class StonebornActivitiesUiTest {

    @Test
    void paletteContrastAndShaderSafetyPass() {
        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.TITLE_GOLD, ActivitiesPalette.WALNUT_SURFACE) >= 4.5D);
        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.TEXT_PRIMARY, ActivitiesPalette.WALNUT_SURFACE) >= 4.5D);
        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.TEXT_SECONDARY, ActivitiesPalette.WALNUT_SURFACE) >= 4.5D);
        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.TEXT_DISABLED, ActivitiesPalette.WALNUT_SURFACE) >= 4.5D);

        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.PARCHMENT_INK, ActivitiesPalette.PARCHMENT_SURFACE) >= 4.5D);
        assertTrue(ActivitiesPalette.contrastRatio(ActivitiesPalette.PARCHMENT_INK_MUTED, ActivitiesPalette.PARCHMENT_SURFACE) >= 4.5D);

        assertEquals(0xFF68513A, ActivitiesPalette.PARCHMENT_INK_MUTED);
        int dis = ActivitiesPalette.TEXT_DISABLED;
        int maxChan = Math.max((dis >>> 16) & 0xFF, Math.max((dis >>> 8) & 0xFF, dis & 0xFF));
        assertTrue(maxChan > 170);
    }

    @Test
    void allGuiPngsHaveZeroBlueDominantPixelsAndExpectedAtlasDimensions() throws IOException {
        Path guiDir = Path.of("src/main/resources/assets/mcaactivities/textures/gui");
        assertTrue(Files.isDirectory(guiDir));

        checkPng(guiDir.resolve("stoneborn_ui.png"), 256, 256);
        BufferedImage icons = checkPng(guiDir.resolve("icons.png"), 256, 128);
        checkPng(guiDir.resolve("chess_pieces.png"), 192, 64);
        checkPng(guiDir.resolve("dice_faces.png"), 192, 32);

        for (ActivitiesTextures.Icon icon : ActivitiesTextures.Icon.values()) {
            int nonEmpty = 0;
            for (int ly = 0; ly < 32; ly++) {
                for (int lx = 0; lx < 32; lx++) {
                    int a = (icons.getRGB(icon.col * 32 + lx, icon.row * 32 + ly) >>> 24) & 0xFF;
                    if (a > 0) {
                        nonEmpty++;
                        assertTrue(lx > 0 && lx < 31 && ly > 0 && ly < 31,
                                "Icon " + icon.name() + " touches 32x32 border at " + lx + "," + ly);
                    }
                }
            }
            assertTrue(nonEmpty > 40, "Icon " + icon.name() + " looks empty");
        }
    }

    private static BufferedImage checkPng(Path p, int expectedW, int expectedH) throws IOException {
        assertTrue(Files.isRegularFile(p), "Missing " + p);
        BufferedImage img = ImageIO.read(p.toFile());
        assertNotNull(img);
        assertEquals(expectedW, img.getWidth(), p.getFileName().toString());
        assertEquals(expectedH, img.getHeight(), p.getFileName().toString());
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                if (a > 16 && b > r + 10 && b > g + 6) {
                    fail(p.getFileName() + " blue pixel at " + x + "," + y);
                }
            }
        }
        return img;
    }
}

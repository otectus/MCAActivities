package dev.otectus.mcaactivities.client.gui;

/**
 * Shared Stoneborn brown/bronze/gold color tokens for MCA: Activities client GUIs.
 */
public final class ActivitiesPalette {

    public static final int WALNUT_SURFACE = 0xFF242629;
    public static final int PARCHMENT_SURFACE = 0xFFD6CDBA;

    public static final int TITLE_GOLD = 0xFFE3DFD4;
    public static final int GOLD_HIGHLIGHT = 0xFFF7F4E9;
    public static final int AMBER_ACCENT = 0xFFC7B58E;

    public static final int TEXT_PRIMARY = 0xFFE3DFD4;
    public static final int TEXT_SECONDARY = 0xFFBDBAB1;
    public static final int TEXT_MUTED = 0xFFBDBAB1;
    public static final int TEXT_DISABLED = 0xFFA8AAAB;

    // Stoneborn-shader-safe parchment inks (0x68513A explicitly whitelisted)
    public static final int PARCHMENT_INK = 0xFF302D29;
    public static final int PARCHMENT_INK_MUTED = 0xFF68513A;
    public static final int PARCHMENT_GREEN = 0xFF355D35;
    public static final int PARCHMENT_RED = 0xFF802D34;

    public static final int POSITIVE_GREEN = 0xFFB2C3A9;
    public static final int ALERT_RED = 0xFFDFA9A2;

    private ActivitiesPalette() {}

    public static double contrastRatio(int fgArgb, int bgArgb) {
        double l1 = relativeLuminance(fgArgb);
        double l2 = relativeLuminance(bgArgb);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05D) / (darker + 0.05D);
    }

    private static double relativeLuminance(int argb) {
        double r = linearize(((argb >>> 16) & 0xFF) / 255.0D);
        double g = linearize(((argb >>> 8) & 0xFF) / 255.0D);
        double b = linearize((argb & 0xFF) / 255.0D);
        return 0.2126D * r + 0.7152D * g + 0.0722D * b;
    }

    private static double linearize(double srgb) {
        return srgb <= 0.03928D ? srgb / 12.92D : Math.pow((srgb + 0.055D) / 1.055D, 2.4D);
    }
}

package dev.otectus.mcaactivities.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/**
 * Client keybindings for MCA: Activities.
 */
public final class Keybinds {
    public static final String CATEGORY = "key.categories.mcaactivities";

    public static final KeyMapping OPEN_JOURNAL = new KeyMapping(
            "key.mcaactivities.open_journal",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_J,
            CATEGORY
    );

    public static final KeyMapping QUICK_INVITE = new KeyMapping(
            "key.mcaactivities.quick_invite",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_V,
            CATEGORY
    );

    public static final KeyMapping OPEN_BOARD_VIEW = new KeyMapping(
            "key.mcaactivities.open_board_view",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_G,
            CATEGORY
    );

    private Keybinds() {}
}

package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, McaActivitiesMod.MOD_ID);

    public static final RegistryObject<SoundEvent> CHESS_MOVE = reg("chess_move");
    public static final RegistryObject<SoundEvent> CHESS_CAPTURE = reg("chess_capture");
    public static final RegistryObject<SoundEvent> CHESS_CHECK = reg("chess_check");
    public static final RegistryObject<SoundEvent> DICE_ROLL = reg("dice_roll");
    public static final RegistryObject<SoundEvent> DICE_CUP_SHAKE = reg("dice_cup_shake");
    public static final RegistryObject<SoundEvent> INVITATION_CHIME = reg("invitation_chime");
    public static final RegistryObject<SoundEvent> GATHERING_CHEER = reg("gathering_cheer");

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(McaActivitiesMod.MOD_ID, name)));
    }

    private ModSounds() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}

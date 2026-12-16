package dev.otectus.mcaactivities.registry;

import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, McaActivitiesMod.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> CHESS_MOVE = reg("chess_move");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHESS_CAPTURE = reg("chess_capture");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHESS_CHECK = reg("chess_check");
    public static final DeferredHolder<SoundEvent, SoundEvent> DICE_ROLL = reg("dice_roll");
    public static final DeferredHolder<SoundEvent, SoundEvent> DICE_CUP_SHAKE = reg("dice_cup_shake");
    public static final DeferredHolder<SoundEvent, SoundEvent> INVITATION_CHIME = reg("invitation_chime");
    public static final DeferredHolder<SoundEvent, SoundEvent> GATHERING_CHEER = reg("gathering_cheer");

    private static DeferredHolder<SoundEvent, SoundEvent> reg(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, name)));
    }

    private ModSounds() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}

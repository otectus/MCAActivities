package dev.otectus.mcaactivities.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Canonical cross-mod actor identity resolver (XM-014).
 *
 * <p>Resolves {@code mcamobcompat} host/proxy pairs to a single persistent canonical character UUID
 * without static linkage to {@code mcamobcompat}, falling back cleanly to {@link Entity#getUUID()}.
 */
public final class CanonicalActorIds {
    public static final String PERSISTENT_CANONICAL_UUID_KEY = "mcamobcompat_canonical_uuid";
    private static final UUID ZERO = new UUID(0L, 0L);

    private static volatile boolean resolved;
    private static volatile Method characterUuidMethod;
    private static volatile Method characterInfoMethod;
    private static volatile Method infoCanonicalUuidMethod;

    private CanonicalActorIds() {}

    /** Returns the canonical character UUID for bridged actors, otherwise {@code entity.getUUID()}. */
    public static UUID of(Entity entity) {
        if (entity == null) {
            return ZERO;
        }
        Optional<UUID> bridged = resolveMobCompatUuid(entity);
        if (bridged.isPresent()) {
            return bridged.get();
        }
        try {
            CompoundTag persistent = entity.getPersistentData();
            if (persistent.hasUUID(PERSISTENT_CANONICAL_UUID_KEY)) {
                return persistent.getUUID(PERSISTENT_CANONICAL_UUID_KEY);
            }
        } catch (Throwable ignored) {
        }
        return entity.getUUID();
    }

    /** Resolves canonical UUID from an entity if present, otherwise returns {@code fallback}. */
    public static UUID ofOrFallback(Entity entity, UUID fallback) {
        if (entity == null) {
            return fallback != null ? fallback : ZERO;
        }
        return of(entity);
    }

    private static Optional<UUID> resolveMobCompatUuid(Entity entity) {
        ensureInit();
        if (characterUuidMethod != null) {
            try {
                Object res = characterUuidMethod.invoke(null, entity);
                if (res instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID id) {
                    return Optional.of(id);
                }
            } catch (Throwable ignored) {
            }
        }
        if (characterInfoMethod != null && infoCanonicalUuidMethod != null) {
            try {
                Object res = characterInfoMethod.invoke(null, entity);
                if (res instanceof Optional<?> opt && opt.isPresent()) {
                    Object id = infoCanonicalUuidMethod.invoke(opt.get());
                    if (id instanceof UUID uuid) {
                        return Optional.of(uuid);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return Optional.empty();
    }

    private static void ensureInit() {
        if (resolved) return;
        synchronized (CanonicalActorIds.class) {
            if (resolved) return;
            try {
                ModList mods = ModList.get();
                if (mods == null || !mods.isLoaded("mcamobcompat")) {
                    resolved = true;
                    return;
                }
                Class<?> api = Class.forName("dev.otectus.mcamobcompat.api.MobCompatibilityAPI",
                        false, CanonicalActorIds.class.getClassLoader());
                try {
                    characterUuidMethod = api.getMethod("characterUuid", Entity.class);
                } catch (NoSuchMethodException ignored) {
                    characterUuidMethod = null;
                }
                try {
                    characterInfoMethod = api.getMethod("characterInfo", Entity.class);
                    Class<?> infoCls = Class.forName("dev.otectus.mcamobcompat.api.CharacterInfo",
                            false, CanonicalActorIds.class.getClassLoader());
                    try {
                        infoCanonicalUuidMethod = infoCls.getMethod("canonicalCharacterUuid");
                    } catch (NoSuchMethodException ignored) {
                        infoCanonicalUuidMethod = infoCls.getMethod("characterUuid");
                    }
                } catch (Throwable ignored) {
                    characterInfoMethod = null;
                    infoCanonicalUuidMethod = null;
                }
            } catch (Throwable ignored) {
                characterUuidMethod = null;
                characterInfoMethod = null;
                infoCanonicalUuidMethod = null;
            }
            resolved = true;
        }
    }
}

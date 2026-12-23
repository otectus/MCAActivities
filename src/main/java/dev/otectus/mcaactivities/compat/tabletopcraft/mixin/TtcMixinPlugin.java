package dev.otectus.mcaactivities.compat.tabletopcraft.mixin;

import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Optional, signature-verified mixin config plugin for Table Top Craft server-thread mutation guards.
 *
 * <p>Uses dotted target names and ASM verification against the discovered {@code table_top_craft}
 * mod file so standalone launches without TTC pay zero cost, incompatible TTC builds cleanly skip
 * mismatched hooks without crashing, and zero static TTC references appear in compiled bytecode.
 */
public final class TtcMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = LoggerFactory.getLogger("McaActivities/TtcHooks");
    private static final String PROP_DECISION = "mcaactivities.ttc.hooks.decision";
    private static final String PROP_VERSION = "mcaactivities.ttc.hooks.version";
    private static final String PROP_APPLIED = "mcaactivities.ttc.hooks.applied";
    private static final String PROP_FAILED = "mcaactivities.ttc.hooks.failed";

    private record MethodSpec(String methodName, String requiredDescriptorPrefix, int argCount) {}

    private static final Map<String, MethodSpec> REQUIRED_SPECS = new LinkedHashMap<>();
    static {
        REQUIRED_SPECS.put("TtcChessInteractionMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;B)V", 3));
        REQUIRED_SPECS.put("TtcChessPromotionMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;B)V", 3));
        REQUIRED_SPECS.put("TtcNewChessGameMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;", 3));
        REQUIRED_SPECS.put("TtcLoadFenMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Ljava/lang/String;", 4));
        REQUIRED_SPECS.put("TtcConnectFourInteractionMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;B)V", 3));
        REQUIRED_SPECS.put("TtcAdjustTimerMixin",
                new MethodSpec("lambda$handle$2", "(Lnet/minecraft/world/entity/player/Player;", 4));
        REQUIRED_SPECS.put("TtcPauseTimerMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)V", 2));
        REQUIRED_SPECS.put("TtcResetTimerMixin",
                new MethodSpec("lambda$handle$0", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)V", 2));
        REQUIRED_SPECS.put("TtcChessTimerTickMixin",
                new MethodSpec("tick", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;", 4));
    }

    private ModFileInfo ttcModFile;
    private boolean initialized;
    private final Set<String> applied = new LinkedHashSet<>();
    private final Set<String> failed = new LinkedHashSet<>();

    @Override
    public void onLoad(String mixinPackage) {
        ensureInit();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    private synchronized void ensureInit() {
        if (initialized) return;
        initialized = true;
        try {
            LoadingModList mods = LoadingModList.get();
            ttcModFile = mods == null ? null : mods.getModFileById("table_top_craft");
            if (ttcModFile == null) {
                System.setProperty(PROP_DECISION, "skip:absent");
                return;
            }
            String version = ttcModFile.getMods().isEmpty()
                    ? "unknown"
                    : ttcModFile.getMods().get(0).getVersion().toString();
            System.setProperty(PROP_VERSION, version);
            System.setProperty(PROP_DECISION, "probing:" + version);
        } catch (Throwable t) {
            ttcModFile = null;
            System.setProperty(PROP_DECISION, "skip:init_error:" + t.getClass().getSimpleName());
            LOG.warn("Failed to probe Table Top Craft mod file during mixin discovery", t);
        }
    }

    @Override
    public synchronized boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        ensureInit();
        if (ttcModFile == null) {
            return false;
        }
        String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        MethodSpec spec = REQUIRED_SPECS.get(simpleName);
        if (spec == null) {
            return false;
        }
        String verifyError = verifyTargetMethod(targetClassName, spec);
        if (verifyError != null) {
            failed.add(simpleName + ":" + verifyError);
            publishStatus();
            LOG.warn("Skipping optional TTC guard {} on {} ({})", simpleName, targetClassName, verifyError);
            return false;
        }
        return true;
    }

    private String verifyTargetMethod(String targetClassName, MethodSpec spec) {
        try {
            String resourcePath = targetClassName.replace('.', '/') + ".class";
            Path path = ttcModFile.getFile().findResource(resourcePath);
            if (path == null || !Files.isRegularFile(path)) {
                return "missing_class";
            }
            ClassNode node = new ClassNode();
            try (InputStream in = Files.newInputStream(path)) {
                new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            int matches = 0;
            for (MethodNode m : node.methods) {
                if (!spec.methodName.equals(m.name)) continue;
                if (!m.desc.startsWith(spec.requiredDescriptorPrefix)) continue;
                if (countDescriptorArgs(m.desc) != spec.argCount) continue;
                matches++;
            }
            if (matches == 0) {
                return "missing_method_" + spec.methodName;
            }
            if (matches > 1) {
                return "ambiguous_method_" + spec.methodName;
            }
            return null;
        } catch (Throwable t) {
            return "verify_error_" + t.getClass().getSimpleName();
        }
    }

    private static int countDescriptorArgs(String desc) {
        int count = 0;
        int i = 1; // skip '('
        while (i < desc.length() && desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == '[') {
                i++;
                continue;
            }
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi < 0) return -1;
                i = semi + 1;
            } else {
                i++;
            }
            count++;
        }
        return count;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public synchronized void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        applied.add(simpleName);
        publishStatus();
    }

    private void publishStatus() {
        System.setProperty(PROP_APPLIED, String.join(",", applied));
        System.setProperty(PROP_FAILED, String.join(",", failed));
        String version = System.getProperty(PROP_VERSION, "unknown");
        if (failed.isEmpty() && !applied.isEmpty()) {
            System.setProperty(PROP_DECISION, "apply:" + version);
        } else if (!applied.isEmpty()) {
            System.setProperty(PROP_DECISION, "partial:" + version);
        } else if (ttcModFile != null) {
            System.setProperty(PROP_DECISION, "incompatible:" + version);
        }
    }
}

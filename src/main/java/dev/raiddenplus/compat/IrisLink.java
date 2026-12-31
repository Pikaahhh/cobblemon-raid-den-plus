package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.fantastic.ParticleRenderingPhase;
import net.irisshaders.iris.fantastic.PhasedParticleEngine;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.option.OptionSet;
import net.irisshaders.iris.shaderpack.option.values.OptionValues;
import net.minecraft.client.particle.ParticleEngine;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

// Don't load this unless Iris is installed
final class IrisLink {
    private static final String[][] RENDER_SCALE_OPTIONS = {{"TAA", "TAAU", "TAAU_RENDER_SCALE"}, {"TAA", "TAA_UPSCALING", "SCALE_FACTOR"}};
    private static @Nullable ShaderPack lastPack;
    private static float lastScale = 1;
    private static boolean particlesFailed;

    static boolean isPackOn() { return IrisApi.getInstance().isShaderPackInUse(); }
    static boolean isShadowPass() { return IrisApi.getInstance().isRenderingShadowPass(); }

    static boolean canHoldParticles(ParticleEngine particles) {
        return !particlesFailed && particles instanceof PhasedParticleEngine;
    }

    static boolean showAllParticles(ParticleEngine particles) {
        try {
            ((PhasedParticleEngine) particles).setParticleRenderingPhase(ParticleRenderingPhase.EVERYTHING);
            return true;
        } catch (RuntimeException | LinkageError e) {
            particlesFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't take over particle drawing from Iris: {}", e.toString());
            return false;
        }
    }

    // Packs with TAAU render smaller than the screen and only their own settings say by how much
    static float getRenderScale() {
        try {
            ShaderPack pack = Iris.getCurrentPack().orElse(null);
            if (pack == lastPack) return lastScale;
            lastPack = pack;
            lastScale = 1;
            if (pack == null) return 1;
            OptionSet options = pack.getShaderPackOptions().getOptionSet();
            OptionValues values = pack.getShaderPackOptions().getOptionValues();
            for (String[] names : RENDER_SCALE_OPTIONS) {
                if (!isOptionOn(options, values, names[0]) || !isOptionOn(options, values, names[1])
                        || !options.getStringOptions().containsKey(names[2])) {
                    continue;
                }
                float value = Float.parseFloat(values.getStringValueOrDefault(names[2]));
                if (value > 0.05f && value < 1) lastScale = value;
            }
        } catch (RuntimeException | LinkageError e) {
            lastScale = 1;
        }
        return lastScale;
    }

    private static boolean isOptionOn(OptionSet options, OptionValues values, String name) {
        return options.getBooleanOptions().containsKey(name) && values.getBooleanValueOrDefault(name);
    }

    static String usePack(@Nullable String wanted) throws IOException {
        if (wanted == null) {
            IrisApi.getInstance().getConfig().setShadersEnabledAndApply(false);
            return "off";
        }
        try (Stream<Path> files = Files.list(Iris.getShaderpacksDirectory())) {
            Path found = files.sorted().filter(path -> simplifyName(path.getFileName().toString()).contains(simplifyName(wanted))
                    && Iris.isValidToShowPack(path)).findFirst().orElseThrow(() -> new IOException("no shader pack named like " + wanted));
            Iris.getIrisConfig().setShaderPackName(found.getFileName().toString());
        }
        IrisApi.getInstance().getConfig().setShadersEnabledAndApply(true);
        return Iris.getCurrentPackName() + (isPackOn() ? "" : " (not in use: it failed to load)");
    }

    private static String simplifyName(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}

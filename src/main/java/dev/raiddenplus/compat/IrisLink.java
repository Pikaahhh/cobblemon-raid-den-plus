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
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The only class that touches Iris, never loaded without it. */
final class IrisLink {
    private static final List<String[]> SCALES = List.of(new String[]{"TAA", "TAAU", "TAAU_RENDER_SCALE"},
            new String[]{"TAA", "TAA_UPSCALING", "SCALE_FACTOR"});
    private static @Nullable ShaderPack scaled;
    private static float scale = 1;
    private static boolean particlesFailed;

    private IrisLink() {
    }

    static boolean packOn() {
        return IrisApi.getInstance().isShaderPackInUse();
    }

    static boolean shadowPass() {
        return IrisApi.getInstance().isRenderingShadowPass();
    }

    static boolean canHoldParticles(ParticleEngine particles) {
        return !particlesFailed && particles instanceof PhasedParticleEngine;
    }

    static boolean allParticles(ParticleEngine particles) {
        try {
            ((PhasedParticleEngine) particles).setParticleRenderingPhase(ParticleRenderingPhase.EVERYTHING);
            return true;
        } catch (RuntimeException | LinkageError e) {
            particlesFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't take over particle drawing from Iris: {}", e.toString());
            return false;
        }
    }

    static float renderScale() {
        try {
            ShaderPack pack = Iris.getCurrentPack().orElse(null);
            if (pack == scaled) return scale;
            scaled = pack;
            scale = 1;
            if (pack == null) return 1;
            OptionSet options = pack.getShaderPackOptions().getOptionSet();
            OptionValues values = pack.getShaderPackOptions().getOptionValues();
            for (String[] s : SCALES) {
                if (!on(options, values, s[0]) || !on(options, values, s[1]) || !options.getStringOptions().containsKey(s[2])) continue;
                float f = Float.parseFloat(values.getStringValueOrDefault(s[2]));
                if (f > 0.05f && f < 1) scale = f;
            }
        } catch (RuntimeException | LinkageError e) {
            scale = 1;
        }
        return scale;
    }

    private static boolean on(OptionSet options, OptionValues values, String name) {
        return options.getBooleanOptions().containsKey(name) && values.getBooleanValueOrDefault(name);
    }

    static String use(@Nullable String wanted) throws IOException {
        if (wanted == null) {
            IrisApi.getInstance().getConfig().setShadersEnabledAndApply(false);
            return "off";
        }
        String key = plain(wanted);
        String found = null;
        try (Stream<Path> files = Files.list(Iris.getShaderpacksDirectory())) {
            for (Path p : (Iterable<Path>) files.sorted()::iterator) {
                String name = p.getFileName().toString();
                if (plain(name).contains(key) && Iris.isValidToShowPack(p)) {
                    found = name;
                    break;
                }
            }
        }
        if (found == null) throw new IOException("no shader pack named like " + wanted);
        Iris.getIrisConfig().setShaderPackName(found);
        IrisApi.getInstance().getConfig().setShadersEnabledAndApply(true);
        return Iris.getCurrentPackName() + (packOn() ? "" : " (not in use: it failed to load)");
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}

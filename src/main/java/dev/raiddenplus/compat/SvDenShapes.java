package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.io.*;
import java.nio.charset.StandardCharsets;

public final class SvDenShapes {
    public static void register() {
        int count = 0;
        try (InputStream stream = SvDenShapes.class.getResourceAsStream("/data/raid_den_plus/sv_den_shapes.txt")) {
            if (stream == null) {
                RaidDenPlus.LOGGER.warn("sv_den_shapes.txt is missing, so no raid den slabs or stairs were registered");
                return;
            }
            for (String line : new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).lines().toList()) {
                String[] blockAndShape = line.trim().split("\\s+");
                if (blockAndShape.length < 2) continue;
                BlockBehaviour.Properties properties = BlockBehaviour.Properties.ofFullCopy(Blocks.STONE);
                Registry.register(BuiltInRegistries.BLOCK, RaidDenPlus.id(blockAndShape[1]), blockAndShape[0].equals("slab")
                        ? new SlabBlock(properties) : new StairBlock(Blocks.STONE.defaultBlockState(), properties));
                count++;
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read sv_den_shapes.txt", e);
        }
        RaidDenPlus.LOGGER.info("Registered {} raid den slabs and stairs", count);
        if (DevBuild.isDevBuild()) SvDenDev.register();
    }
}

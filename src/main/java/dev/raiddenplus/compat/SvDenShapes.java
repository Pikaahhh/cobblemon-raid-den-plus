package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Registers extra slabs and stairs for the Scarlet/Violet raid dens, for blocks the den is built from that have none of their own
 * (such as Cobblemon's type gem blocks). The list is data/raid_den_plus/sv_den_shapes.txt, one
 * "slab|stairs path base texture" per line. The blocks are only placed by structures: no items or loot, and stone's strength and
 * sound since the raid dimension isn't mined. The base block is only used for its texture, so other mods' blocks don't need to be
 * registered first.
 */
public final class SvDenShapes {

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> event.register(Registries.BLOCK, SvDenShapes::blocks));
        if (DevBuild.on()) SvDenDev.register();
    }

    private static void blocks(RegisterEvent.RegisterHelper<Block> blocks) {
        int n = 0;
        try (InputStream in = SvDenShapes.class.getResourceAsStream("/data/raid_den_plus/sv_den_shapes.txt")) {
            if (in == null) {
                RaidDenPlus.LOGGER.warn("sv_den_shapes.txt is missing, so no raid den slabs or stairs were registered");
                return;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] w = line.trim().split("\\s+");
                if (w.length < 2) continue;
                ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, RaidDenPlus.id(w[1]));
                BlockBehaviour.Properties props = BlockBehaviour.Properties.ofFullCopy(Blocks.STONE);
                Block block = w[0].equals("slab") ? new SlabBlock(props) : new StairBlock(Blocks.STONE.defaultBlockState(), props);
                blocks.register(key, block);
                n++;
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read sv_den_shapes.txt", e);
        }
        RaidDenPlus.LOGGER.info("Registered {} raid den slabs and stairs", n);
    }
}

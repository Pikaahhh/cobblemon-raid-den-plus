package dev.raiddenplus.block;

import com.mojang.serialization.MapCodec;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.ArenaFloor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.ArrayList;
import java.util.List;

public final class MegaArenaBlocks {
    private static final List<Block> FLOORS = new ArrayList<>();
    private static int tilesOfNextFloor;

    private MegaArenaBlocks() {}

    public static void register() {
        RaidDenPlus.modBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.BLOCK, blocks -> registerFloors());
            event.register(Registries.ITEM, items -> FLOORS.forEach(floor -> items.register(BuiltInRegistries.BLOCK.getKey(floor),
                    new BlockItem(floor, new Item.Properties()))));
        });
        RaidDenPlus.modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) FLOORS.forEach(event::accept);
        });
    }

    private static void registerFloors() {
        registerFloor("roof", ArenaFloor.ROOF_TILES, MapColor.TERRACOTTA_PINK, SoundType.METAL);
        registerFloor("street", ArenaFloor.STREET_TILES, MapColor.TERRACOTTA_PURPLE, SoundType.STONE);
        registerFloor("lawn", ArenaFloor.LAWN_TILES, MapColor.TERRACOTTA_GREEN, SoundType.GRASS);
        registerFloor("sand", ArenaFloor.SAND_TILES, MapColor.TERRACOTTA_WHITE, SoundType.GRAVEL);
        registerFloor("sewer", ArenaFloor.SEWER_TILES, MapColor.WARPED_STEM, SoundType.STONE);
        registerFloor("sea", ArenaFloor.ROCK_TILES, MapColor.COLOR_BLACK, SoundType.DEEPSLATE);
        registerFloor("lava", ArenaFloor.ROCK_TILES, MapColor.TERRACOTTA_RED, SoundType.BASALT);
        registerFloor("ruins", ArenaFloor.RUINS_TILES, MapColor.TERRACOTTA_LIGHT_GRAY, SoundType.STONE);
        registerFloor("hollow", ArenaFloor.ROCK_TILES, MapColor.COLOR_BLUE, SoundType.DEEPSLATE);
        registerFloor("core", ArenaFloor.STREET_TILES, MapColor.TERRACOTTA_GREEN, SoundType.STONE);
    }

    private static void registerFloor(String name, int tileCount, MapColor colour, SoundType sound) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().mapColor(colour).sound(sound).lightLevel(state -> 13);
        boolean soft = sound == SoundType.GRASS || sound == SoundType.GRAVEL;
        Block block = Floor.create(name, tileCount, soft ? properties.strength(0.6F)
                : properties.requiresCorrectToolForDrops().strength(5.0F, 6.0F));
        Registry.register(BuiltInRegistries.BLOCK, RaidDenPlus.id("mega_arena_" + name), block);
        FLOORS.add(block);
    }

    public static final class Floor extends Block {
        private final IntegerProperty tile;
        private final String name;

        private Floor(String name, BlockBehaviour.Properties properties) {
            super(properties);
            this.name = name;
            tile = (IntegerProperty) stateDefinition.getProperty("tile");
            registerDefaultState(stateDefinition.any().setValue(tile, 0));
        }

        static synchronized Floor create(String name, int tileCount, BlockBehaviour.Properties properties) {
            // The Block constructor asks for these before we get a chance to set any fields
            tilesOfNextFloor = tileCount;
            return new Floor(name, properties);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(properties -> create(name, tile.getPossibleValues().size(), properties));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(IntegerProperty.create("tile", 0, tilesOfNextFloor - 1));
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockPos pos = context.getClickedPos();
            return defaultBlockState().setValue(tile, ArenaFloor.getTile(name, pos.getX(), pos.getZ()));
        }
    }
}

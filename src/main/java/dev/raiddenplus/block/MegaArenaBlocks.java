package dev.raiddenplus.block;

import com.mojang.serialization.MapCodec;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.ArenaFloor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/** The floor blocks of the Rogue Mega arenas. */
public final class MegaArenaBlocks {
    private static final Map<String, Block> FLOORS = new LinkedHashMap<>();
    private static int making;

    private MegaArenaBlocks() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.BLOCK, blocks -> {
                floors();
                FLOORS.forEach((name, block) -> blocks.register(id(name), block));
            });
            event.register(Registries.ITEM,
                    items -> FLOORS.forEach((name, block) -> items.register(id(name), new BlockItem(block, new Item.Properties()))));
        });
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) FLOORS.values().forEach(event::accept);
        });
    }

    private static ResourceLocation id(String floor) {
        return RaidDenPlus.id("mega_arena_" + floor);
    }

    private static void floors() {
        floor("roof", ArenaFloor.ROOF_TILES, MapColor.TERRACOTTA_PINK, SoundType.METAL);
        floor("street", ArenaFloor.STREET_TILES, MapColor.TERRACOTTA_PURPLE, SoundType.STONE);
        floor("lawn", ArenaFloor.LAWN_TILES, MapColor.TERRACOTTA_GREEN, SoundType.GRASS);
        floor("sand", ArenaFloor.SAND_TILES, MapColor.TERRACOTTA_WHITE, SoundType.GRAVEL);
        floor("sewer", ArenaFloor.SEWER_TILES, MapColor.WARPED_STEM, SoundType.STONE);
        floor("sea", ArenaFloor.ROCK_TILES, MapColor.COLOR_BLACK, SoundType.DEEPSLATE);
        floor("lava", ArenaFloor.ROCK_TILES, MapColor.TERRACOTTA_RED, SoundType.BASALT);
        floor("ruins", ArenaFloor.RUINS_TILES, MapColor.TERRACOTTA_LIGHT_GRAY, SoundType.STONE);
        floor("hollow", ArenaFloor.ROCK_TILES, MapColor.COLOR_BLUE, SoundType.DEEPSLATE);
        floor("core", ArenaFloor.STREET_TILES, MapColor.TERRACOTTA_GREEN, SoundType.STONE);
    }

    private static final int LIGHT = 13;

    private static void floor(String name, int tiles, MapColor colour, SoundType sound) {
        BlockBehaviour.Properties props = BlockBehaviour.Properties.of().mapColor(colour).sound(sound).lightLevel(state -> LIGHT);
        boolean soft = sound == SoundType.GRASS || sound == SoundType.GRAVEL;
        Block block = Floor.make(name, tiles, soft ? props.strength(0.6F) : props.requiresCorrectToolForDrops().strength(5.0F, 6.0F));
        FLOORS.put(name, block);
    }

    public static BlockState floor(String name, int x, int z) {
        return FLOORS.get(name).defaultBlockState().setValue(((Floor) FLOORS.get(name)).tile, ArenaFloor.tile(name, x, z));
    }

    public static final class Floor extends Block {
        public final IntegerProperty tile;
        private final String name;

        private Floor(String name, BlockBehaviour.Properties props) {
            super(props);
            this.name = name;
            tile = (IntegerProperty) stateDefinition.getProperty("tile");
            registerDefaultState(stateDefinition.any().setValue(tile, 0));
        }

        static synchronized Floor make(String name, int tiles, BlockBehaviour.Properties props) {
            making = tiles;
            return new Floor(name, props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return simpleCodec(p -> make(name, tile.getPossibleValues().size(), p));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(IntegerProperty.create("tile", 0, making - 1));
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            BlockPos p = ctx.getClickedPos();
            return defaultBlockState().setValue(tile, ArenaFloor.tile(name, p.getX(), p.getZ()));
        }
    }
}

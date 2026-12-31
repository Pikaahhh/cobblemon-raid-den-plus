package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.github.yajatkaul.mega_showdown.utils.GlowHandler;
import com.google.gson.JsonParser;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MaxRaids {
    public static final String STELLAR = "stellar";
    public static final String GMAX_LOOK = "gmax";
    static final float HEALTH_MULTIPLIER = 0.55f;
    private static final int NEVER_MAX_ONE_IN = 12;
    private static final int TRAINER_SPOTS = 4;

    private static final float GIANT_HEIGHT = (float) (13.3 * MaxRaidOpening.HEIGHT_SCALE);
    private static final float MAX_WIDTH = 20;
    private static final float MIN_SIZE_VARIATION = 0.7f;
    private static final float MAX_SIZE_VARIATION = 1.3f;
    private static final float MAX_SPREAD = 1.6f;
    private static final float MIN_SPREAD_SCALE = 0.5f;
    private static final double NORMAL_REACH = 8.6;
    private static final double SPACING_STEP = 0.5;
    private static final double DEN_RADIUS = 47;

    private static final Map<String, Float> SPREADS = readTable("spread");
    private static final Map<String, Float> REACHES = readTable("reach");
    private static final Map<RaidInstance, Boolean> MAX_RAIDS = new WeakHashMap<>();
    private static final Set<PokemonEntity> GIANT_BOSSES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<PokemonEntity, Float> DEN_SIZED = new WeakHashMap<>();
    private static final Map<PokemonEntity, Double> SPACINGS = new WeakHashMap<>();

    public static void register() {
        DenCommand.register();
        MaxStorm.register();
        MaxChance.register();
        RaidTurns.register();
        RaidMaxCheer.register();
        MaxPace.register();
        RaidCam.register();
    }

    public static boolean isMax(BlockState state) {
        return getPropertyValue(state, "raid_type").equals(STELLAR);
    }

    // 1 in NEVER_MAX_ONE_IN dens can never be Max. Don't change the maths or it'd be different dens in worlds that already exist
    public static boolean canHoldMaxDen(DenRecords records, BlockPos den) {
        BlockPos pos = records.getFirstSpot(den);
        long hash = pos.getX() * 0x9E3779B97F4A7C15L ^ pos.getZ() * 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 32;
        return (hash & 1) == 0 || Math.floorMod(hash >> 1, NEVER_MAX_ONE_IN / 2) != 0;
    }

    public static boolean isNextBossMax(ServerLevel level, BlockPos pos, BlockState state) {
        return Boolean.TRUE.equals(checkNextBossMax(level, pos, state));
    }

    static @Nullable Boolean checkNextBossMax(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        DenKind keptKind = records.getKeptKind(pos);
        if (keptKind != null) return keptKind == DenKind.MAX;
        if (canHoldMaxDen(records, pos)) return checkRoom(level, records, pos, state);
        return Boolean.FALSE;
    }

    public static boolean isNextBossMaxUnloaded(DenRecords records, BlockPos pos) {
        DenKind keptKind = records.getKeptKind(pos);
        if (keptKind != null) return keptKind == DenKind.MAX;
        return canHoldMaxDen(records, pos) && Boolean.TRUE.equals(records.hasRoomForMax(pos));
    }

    static boolean canStayMax(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        return records.getKeptKind(pos) == DenKind.MAX || !canHoldMaxDen(records, pos)
                || Boolean.TRUE.equals(checkRoom(level, records, pos, state));
    }

    static boolean isCrampedMaxDen(ServerLevel level, DenRecords records, BlockPos pos, BlockState state) {
        return isMax(state) && getPropertyValue(state, "is_active").equals("true") && canHoldMaxDen(records, pos)
                && records.getPlacedKind(pos) != DenKind.MAX && Boolean.FALSE.equals(checkRoom(level, records, pos, state));
    }

    // Only gets checked once so building next to the den later won't change it
    static @Nullable Boolean checkRoom(ServerLevel level, DenRecords records, BlockPos pos, BlockState state) {
        Boolean knownRoom = records.hasRoomForMax(pos);
        if (knownRoom != null) return knownRoom;
        if (!areChunksLoaded(level, pos)) return null;
        boolean fits = getBlocksAround(pos).stream().allMatch(blockPos -> isClearable(level, blockPos, level.getBlockState(blockPos))
                && isSolidGround(level, blockPos.below()));
        records.setRoomForMax(pos, fits);
        if (fits && (!getPropertyValue(state, "is_active").equals("true") || isMax(state))) clearPlantsAround(level, pos);
        return fits;
    }

    private static List<BlockPos> getBlocksAround(BlockPos pos) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) blocks.add(pos.offset(dx, 0, dz));
        }
        return blocks;
    }

    static boolean isClearable(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(BlockTags.LEAVES)) return !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
        if (state.is(Blocks.SNOW) || state.is(Blocks.MOSS_CARPET)) return true;
        if (!state.getCollisionShape(level, pos).isEmpty()) return false;
        return state.canBeReplaced() || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.BROWN_MUSHROOM)
                || state.is(Blocks.RED_MUSHROOM) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS)
                || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.SWEET_BERRY_BUSH);
    }

    private static boolean isSolidGround(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isFaceSturdy(level, pos, Direction.UP)) return true;
        VoxelShape shape = state.getCollisionShape(level, pos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.75;
    }

    // Clears the plants around a Max den because it sticks into the blocks around the crystal
    static void clearPlantsAround(ServerLevel level, BlockPos pos) {
        if (!areChunksLoaded(level, pos)) return;
        for (BlockPos blockPos : getBlocksAround(pos)) {
            BlockState plant = level.getBlockState(blockPos);
            if (plant.isAir() || !isClearable(level, blockPos, plant)) continue;
            BlockPos top = blockPos;
            if (plant.is(Blocks.SUGAR_CANE) || plant.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                while (top.getY() < blockPos.getY() + 16 && level.getBlockState(top.above()).is(plant.getBlock())) top = top.above();
            }
            for (BlockPos plantPos = top; plantPos.getY() >= blockPos.getY(); plantPos = plantPos.below()) {
                DenBlocks.setBlock(level, plantPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    private static boolean areChunksLoaded(ServerLevel level, BlockPos pos) {
        return getBlocksAround(pos).stream().allMatch(blockPos -> level.getChunkSource()
                .getChunkNow(blockPos.getX() >> 4, blockPos.getZ() >> 4) != null);
    }

    public static boolean isMaxDen(Level level, Vec3 pos) {
        if (StandardDens.isInStandardDen(level, pos)) return false;
        String otherType = OtherDens.getKindAt(level, pos);
        if (otherType != null) return otherType.equals(STELLAR);
        return SvRaidDens.getMarker(level, SvRaidDens.getDenCentre(pos)).is(Blocks.AMETHYST_BLOCK);
    }

    public static boolean isMax(@Nullable RaidInstance raid) {
        if (raid == null) return false;
        if (MAX_RAIDS.containsKey(raid)) return MAX_RAIDS.get(raid);
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return false;
        MAX_RAIDS.put(raid, SvRaidAccess.isInOurDen(raid) && isMaxDen(boss.level(), boss.position()));
        return MAX_RAIDS.get(raid);
    }

    public static @Nullable RaidInstance getMaxRaid(PokemonBattle battle) {
        RaidInstance raid = RaidTurns.getRaid(battle);
        if (isMax(raid)) return raid;
        return null;
    }

    public static boolean isInMaxRaid(ServerPlayer player) { return isMax(SvRaidAccess.getRaidOf(player)); }

    public static void onBattleAdded(RaidInstance raid, PokemonBattle battle) {
        try {
            MaxStorm.onBattleAdded(raid);
            BattlePokemon boss = SvRaidTera.findBoss(raid, battle);
            if (boss != null) {
                ShowdownScripts.runInBattle(battle, "max_boss", boss.getUuid().toString(), boss.getEffectedPokemon().getGmaxFactor());
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't Dynamax the Max raid boss in a battle", e);
        }
    }

    static void makeGiant(PokemonEntity boss) {
        if (!isMaxDen(boss.level(), boss.position()) || !GIANT_BOSSES.add(boss)) return;
        float scale = getGiantScale(boss.getPokemon());
        if (scale > 0) boss.getPokemon().setScaleModifier(scale);
    }

    public static float getGiantScale(Pokemon pokemon) {
        FormData form = getShownForm(pokemon);
        float ownHeight = form.getHitbox().height() * form.getBaseScale();
        float ownWidth = form.getHitbox().width() * form.getBaseScale();
        if (ownHeight <= 0) return 0;
        float metres = (isGigantamax(form) ? pokemon.getSpecies().getStandardForm() : form).getHeight() / 10f;
        float variation;
        if (metres <= 0) variation = 1;
        else variation = (float) Math.max(MIN_SIZE_VARIATION, Math.min(MAX_SIZE_VARIATION, Math.sqrt(metres / 1.5)));
        float scale = GIANT_HEIGHT * variation / ownHeight;
        if (ownWidth * scale > MAX_WIDTH) scale = MAX_WIDTH / ownWidth;
        Float spread = SPREADS.get(getTableKey(pokemon, form));
        if (spread != null && spread > MAX_SPREAD) return scale * Math.max(MIN_SPREAD_SCALE, MAX_SPREAD / spread);
        return scale;
    }

    private static FormData getShownForm(Pokemon pokemon) {
        if (!pokemon.getGmaxFactor()) return pokemon.getForm();
        return pokemon.getSpecies().getForms().stream().filter(MaxRaids::isGigantamax).findFirst().orElseGet(pokemon::getForm);
    }

    private static boolean isGigantamax(FormData form) { return form.getAspects().contains(GMAX_LOOK); }

    private static String getTableKey(Pokemon pokemon, FormData form) {
        return (isGigantamax(form) ? GMAX_LOOK + "_" : "") + pokemon.getSpecies().getName().toLowerCase(Locale.ROOT);
    }

    public static void keepDenSize(PokemonEntity pokemon, float size) { DEN_SIZED.put(pokemon, size); }

    // Mega Showdown sets its own size and this puts ours back
    static void restoreDenSizes() {
        DEN_SIZED.entrySet().removeIf(entry -> {
            Pokemon pokemon = entry.getKey().getPokemon();
            if (entry.getKey().isRemoved() || !pokemon.getAspects().contains("msd:dmax")) return true;
            if (Math.abs(pokemon.getScaleModifier() - entry.getValue()) > 0.01f) pokemon.setScaleModifier(entry.getValue());
            return false;
        });
    }

    private static Map<String, Float> readTable(String name) {
        Map<String, Float> values = new HashMap<>();
        try (InputStream stream = MaxRaids.class.getResourceAsStream("/data/raid_den_plus/max_raid/" + name + ".json")) {
            JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().asMap()
                    .forEach((key, value) -> values.put(key, value.getAsFloat()));
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Max raid {} table: {}", name, e.toString());
        }
        return values;
    }

    public static Vec3 getSpacedSpot(PokemonEntity boss, Vec3 spot) {
        return spot.subtract(getForward(boss, spot).scale(getSpacing(boss, spot)));
    }

    private static Vec3 getForward(PokemonEntity boss, Vec3 spot) {
        Vec3 forward = new Vec3(boss.getX() - spot.x, 0, boss.getZ() - spot.z);
        return forward.lengthSqr() < 1e-6 ? Vec3.ZERO : forward.normalize();
    }

    private static double getSpacing(PokemonEntity boss, Vec3 spot) {
        if (SPACINGS.containsKey(boss)) return SPACINGS.get(boss);
        if (!isMaxDen(boss.level(), boss.position())) return 0;
        makeGiant(boss);
        Vec3 forward = getForward(boss, spot);
        if (forward.equals(Vec3.ZERO)) return 0;
        double wantedSpacing = getReach(boss) - NORMAL_REACH;
        double spacing = 0;
        while (spacing < wantedSpacing) {
            double nextSpacing = Math.min(spacing + SPACING_STEP, wantedSpacing);
            if (!hasRoomAt(boss.level(), spot.subtract(forward.scale(nextSpacing)), forward, boss.position())) break;
            spacing = nextSpacing;
        }
        SPACINGS.put(boss, spacing);
        return spacing;
    }

    private static double getReach(PokemonEntity boss) {
        Pokemon pokemon = boss.getPokemon();
        FormData form = getShownForm(pokemon);
        double size = form.getBaseScale() * pokemon.getScaleModifier();
        double halfWidth = form.getHitbox().width() * size * 0.5;
        Float modelReach = REACHES.get(getTableKey(pokemon, form));
        if (modelReach == null) return halfWidth;
        return Math.max(modelReach * size, halfWidth);
    }

    private static boolean hasRoomAt(Level level, Vec3 line, Vec3 forward, Vec3 boss) {
        for (int order = 0; order < TRAINER_SPOTS; order++) {
            if (!canStandAt(level, SvRaidIntro.getTrainerSpot(line, forward, boss, order), forward, boss)
                    || !canStandAt(level, SvRaidIntro.getBattleTrainerSpot(line, forward, boss, order), forward, boss)) {
                return false;
            }
        }
        return true;
    }

    private static boolean canStandAt(Level level, Vec3 pos, Vec3 forward, Vec3 boss) {
        Vec3 behind = pos.subtract(forward);
        return Math.hypot(behind.x - boss.x, behind.z - boss.z) <= DEN_RADIUS && canStandAt(level, pos) && canStandAt(level, behind);
    }

    private static boolean canStandAt(Level level, Vec3 pos) {
        BlockPos under = BlockPos.containing(pos.x, pos.y - 0.5, pos.z);
        if (!level.isLoaded(under) || !level.isLoaded(under.above(2))) return true;
        return SvRaidIntro.isClear(level, pos) && !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
    }

    static void applyDynamaxLook(PokemonEntity boss) {
        try {
            Pokemon pokemon = boss.getPokemon();
            boolean isGmax = pokemon.getGmaxFactor() && isGigantamax(getShownForm(pokemon));
            AspectPropertyType.INSTANCE.fromString(isGmax ? GMAX_LOOK : "msd:dmax").apply(pokemon);
            GlowHandler.applyDynamaxGlow(boss);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't give the Max raid boss the Dynamax look: {}", e.toString());
        }
    }

    static String getPropertyValue(BlockState state, String property) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(property);
        if (p == null) return "";
        return getValueName(state, p);
    }

    private static <T extends Comparable<T>> String getValueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}

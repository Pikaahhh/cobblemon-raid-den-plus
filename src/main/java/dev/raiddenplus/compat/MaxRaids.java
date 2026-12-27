package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.github.yajatkaul.mega_showdown.utils.GlowHandler;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Max Raid dens. */
public final class MaxRaids {
    public static final String STELLAR = "stellar";
    public static final String GMAX_LOOK = "gmax";
    private static final int LEFT_ONE_IN = 12;
    static final float HP = 0.55f;
    private static final Map<RaidInstance, Boolean> RAIDS = new WeakHashMap<>();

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
        return value(state, "raid_type").equals(STELLAR);
    }

    public static boolean spot(BlockPos pos) {
        long h = pos.getX() * 0x9E3779B97F4A7C15L ^ pos.getZ() * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 1) == 0 || Math.floorMod(h >> 1, LEFT_ONE_IN / 2) != 0;
    }

    public static boolean planned(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        if (records.alwaysMax(pos)) return true;
        return spot(pos) && Boolean.TRUE.equals(room(level, records, pos, state));
    }

    static @Nullable Boolean nextBoss(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        if (records.alwaysMax(pos)) return true;
        if (!spot(pos)) return false;
        boolean decided = records.room(pos) != null;
        Boolean room = room(level, records, pos, state);
        if (decided && Boolean.FALSE.equals(room)) {
            RaidDenPlus.LOGGER.debug("Den at {} is cramped: stays Tera", at(pos));
        }
        return room;
    }

    public static boolean nextBossUnloaded(DenRecords records, BlockPos pos, String was) {
        if (records.alwaysMax(pos) || was.equals(STELLAR) && !spot(pos)) return true;
        return spot(pos) && Boolean.TRUE.equals(records.room(pos));
    }

    static boolean mayStayMax(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        if (records.alwaysMax(pos) || !spot(pos)) return true;
        Boolean room = room(level, records, pos, state);
        if (Boolean.TRUE.equals(room)) return true;
        RaidDenPlus.LOGGER.debug("Den at {} stays Tera: {}", at(pos), room == null ? "room not known yet" : "cramped");
        return false;
    }

    static boolean crampedMax(ServerLevel level, DenRecords records, BlockPos pos, BlockState state) {
        if (!isMax(state) || !value(state, "is_active").equals("true") || records.alwaysMax(pos) || !spot(pos)) return false;
        return Boolean.FALSE.equals(room(level, records, pos, state));
    }

    static void turnedMax(ServerLevel level, BlockPos pos) {
        int cleared = clear(level, pos);
        RaidDenPlus.LOGGER.debug("Den at {} turned Max (cleared {} plants)", at(pos), cleared);
    }

    static @Nullable Boolean room(ServerLevel level, DenRecords records, BlockPos pos, BlockState state) {
        Boolean known = records.room(pos);
        if (known != null) return known;
        if (!loaded(level, pos)) return null;
        String why = cramped(level, pos);
        records.room(pos, why == null);
        if (why != null) {
            RaidDenPlus.LOGGER.debug("Den at {} is cramped ({}): stays Tera", at(pos), why);
        } else if (!value(state, "is_active").equals("true") || isMax(state)) {
            int cleared = clear(level, pos);
            RaidDenPlus.LOGGER.debug("Den at {} has the 3x3 free (cleared {} plants)", at(pos), cleared);
        } else {
            RaidDenPlus.LOGGER.debug("Den at {} has the 3x3 free (a Max den from its next boss)", at(pos));
        }
        return why == null;
    }

    private static @Nullable String cramped(ServerLevel level, BlockPos pos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos at = pos.offset(dx, 0, dz);
                BlockState there = level.getBlockState(at);
                if (!soft(level, at, there)) return id(there) + " at " + at(at);
                BlockPos under = at.below();
                if (!ground(level, under, level.getBlockState(under))) return "no ground under " + at(at);
            }
        }
        return null;
    }

    static boolean soft(BlockGetter level, BlockPos at, BlockState state) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(BlockTags.LEAVES)) return !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
        if (state.is(Blocks.SNOW) || state.is(Blocks.MOSS_CARPET)) return true;
        if (!state.getCollisionShape(level, at).isEmpty()) return false;
        return state.canBeReplaced() || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.BROWN_MUSHROOM)
                || state.is(Blocks.RED_MUSHROOM) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS)
                || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.SWEET_BERRY_BUSH);
    }

    private static boolean ground(BlockGetter level, BlockPos at, BlockState state) {
        if (state.isFaceSturdy(level, at, Direction.UP)) return true;
        VoxelShape shape = state.getCollisionShape(level, at);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.75;
    }

    static int clear(ServerLevel level, BlockPos pos) {
        if (!loaded(level, pos)) return 0;
        int cleared = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos at = pos.offset(dx, 0, dz);
                BlockState there = level.getBlockState(at);
                if (there.isAir() || !soft(level, at, there)) continue;
                BlockPos top = at;
                if (there.is(Blocks.SUGAR_CANE) || there.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    while (top.getY() < at.getY() + 16 && level.getBlockState(top.above()).is(there.getBlock())) {
                        top = top.above();
                    }
                }
                for (BlockPos p = top; p.getY() >= at.getY(); p = p.below()) {
                    DenBlocks.set(level, p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
                cleared++;
            }
        }
        return cleared;
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                if (level.getChunkSource().getChunkNow((pos.getX() + dx) >> 4, (pos.getZ() + dz) >> 4) == null) return false;
            }
        }
        return true;
    }

    private static String at(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }

    public static boolean isMaxDen(Level level, Vec3 at) {
        if (StandardDens.at(level, at)) return false;
        String other = OtherDens.at(level, at);
        if (other != null) return other.equals(STELLAR);
        BlockPos c = new BlockPos((int) Math.round(at.x / 2000) * 2000, 0, (int) Math.round(at.z / 2000) * 2000);
        return level.getBlockState(c.offset(0, -3, -15)).is(Blocks.AMETHYST_BLOCK);
    }

    public static boolean isMax(@Nullable RaidInstance raid) {
        if (raid == null) return false;
        Boolean known = RAIDS.get(raid);
        if (known != null) return known;
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return false;
        boolean is = SvRaidAccess.ours(raid) && isMaxDen(boss.level(), boss.position());
        RAIDS.put(raid, is);
        return is;
    }

    public static @Nullable RaidInstance raidOf(PokemonBattle battle) {
        RaidInstance raid = RaidTurns.raidOf(battle);
        return isMax(raid) ? raid : null;
    }

    public static boolean in(ServerPlayer player) {
        return isMax(SvRaidAccess.raidOf(player));
    }

    public static boolean noCheer(ServerPlayer player, String what) {
        if (!in(player)) return false;
        RaidDenPlus.LOGGER.debug("Refused {}'s cheer ({}) in a Max raid", player.getName().getString(), what);
        return true;
    }

    private static final String SCRIPT = ">eval (() => { const p = battle.sides.flatMap(s => s.pokemon).find(q => q.uuid === '%s'); if (!p) return; "
            + "if (!p.volatiles['dynamax']) p.volatiles['dynamax'] = { id: 'dynamax', name: 'Dynamax', target: p, turns: -1000000 }; "
            + "p.side.dynamaxUsed = true; p.canMegaEvo = null; for (const a of p.side.pokemon) a.canTerastallize = null; "
            + "globalThis.raidDenPlusGmaxSaid = 'not Gigantamax'; if (%s) { p.gigantamax = true; "
            + "const gf = p.species.forme === 'Gmax', b = battle.dex.species.get(gf ? (p.species.changesFrom || p.species.baseSpecies) : p.species.name); if (gf && b.exists) p.setSpecies(b); "
            + "p.raidDenPlusGmax = b.canGigantamax || battle.dex.species.get(p.species.baseSpecies).canGigantamax || null; "
            + "globalThis.raidDenPlusGmaxSaid = p.species.name + ' (packed as ' + b.name + '), its G-Max Move ' + (p.raidDenPlusGmax || 'by species, gmaxMap'); } "
            + "p.raidDenPlusBoss = true; const s = p.side; if (!s.raidDenPlusStatusKept) { s.raidDenPlusStatusKept = true; const choose = s.chooseMove; "
            + "s.chooseMove = function () { this.battle.raidDenPlusChoosing = true; try { return choose.apply(this, arguments); } finally { this.battle.raidDenPlusChoosing = false; } }; } "
            + "const acts = battle.actions; if (!acts.raidDenPlusStatusKept) { acts.raidDenPlusStatusKept = true; const max = acts.getMaxMove; "
            + "acts.getMaxMove = function (move, pokemon) { if (this.battle.raidDenPlusChoosing && pokemon && pokemon.raidDenPlusBoss) { "
            + "const m = typeof move === 'string' ? this.dex.moves.get(move) : move; if (m && m.category === 'Status') return undefined; } "
            + "if (pokemon && pokemon.raidDenPlusGmax) { const m = typeof move === 'string' ? this.dex.moves.get(move) : move; "
            + "const g = this.dex.moves.get(pokemon.raidDenPlusGmax); if (m && m.category !== 'Status' && g.exists && g.type === m.type) return g; } "
            + "return max.apply(this, arguments); }; } })()";

    public static void battleAdded(RaidInstance raid, PokemonBattle battle) {
        try {
            MaxStorm.battleAdded(raid);
            BattlePokemon boss = SvRaidTera.boss(raid, battle);
            if (boss == null) return;
            boolean gmax = boss.getEffectedPokemon().getGmaxFactor();
            battle.writeShowdownAction(String.format(Locale.ROOT, SCRIPT, boss.getUuid(), gmax));
            RaidDenPlus.LOGGER.debug("{} {} in {}'s battle", boss.getEffectedPokemon().getSpecies().getName(),
                    gmax ? "Gigantamaxed (Showdown: " + SvRaidTera.read("raidDenPlusGmaxSaid") + ")" : "Dynamaxed",
                    battle.getPlayers().isEmpty() ? "nobody" : battle.getPlayers().getFirst().getName().getString());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't Dynamax the Max raid boss in a battle", e);
        }
    }

    private static final Set<PokemonEntity> GIANT = Collections.newSetFromMap(new WeakHashMap<>());

    static void giant(PokemonEntity boss) {
        if (!isMaxDen(boss.level(), boss.position()) || !GIANT.add(boss)) return;
        var mon = boss.getPokemon();
        float scale = giantScale(mon);
        if (scale <= 0) return;
        FormData shown = shown(mon);
        float own = shown.getHitbox().height() * shown.getBaseScale();
        mon.setScaleModifier(scale);
        RaidDenPlus.LOGGER.debug("Max raid boss {} scaled to {} blocks tall ({}x)", mon.getSpecies().getName(),
                Math.round(own * scale * 10) / 10f, Math.round(scale * 100) / 100f);
    }

    public static float giantScale(Pokemon mon) {
        FormData form = shown(mon);
        var box = form.getHitbox();
        float own = box.height() * form.getBaseScale();
        float wide = box.width() * form.getBaseScale();
        if (own <= 0) return 0;
        float metres = (gmax(form) ? mon.getSpecies().getStandardForm() : form).getHeight() / 10f;
        float vary = metres <= 0 ? 1 : (float) Math.max(VARY_LEAST, Math.min(VARY_MOST, Math.sqrt(metres / 1.5)));
        float scale = TALL * vary / own;
        if (wide * scale > WIDEST) scale = WIDEST / wide;
        Float spread = spread().get(key(mon, form));
        if (spread != null && spread > SPREAD_MOST) scale *= Math.max(SPREAD_LEAST, SPREAD_MOST / spread);
        return scale;
    }

    static FormData shown(Pokemon mon) {
        if (mon.getGmaxFactor()) {
            for (FormData form : mon.getSpecies().getForms()) {
                if (gmax(form)) return form;
            }
        }
        return mon.getForm();
    }

    private static boolean gmax(FormData form) {
        return form.getAspects().contains(GMAX_LOOK);
    }

    private static String key(Pokemon mon, FormData form) {
        String name = mon.getSpecies().getName().toLowerCase(Locale.ROOT);
        return gmax(form) ? GMAX_LOOK + "_" + name : name;
    }

    private static final Map<PokemonEntity, Float> DEN_SIZED = new WeakHashMap<>();

    public static void holdDenSize(PokemonEntity mon, float size) {
        DEN_SIZED.put(mon, size);
    }

    public static void tickDenSizes() {
        if (DEN_SIZED.isEmpty()) return;
        DEN_SIZED.entrySet().removeIf(e -> {
            PokemonEntity mon = e.getKey();
            if (mon == null || mon.isRemoved() || !mon.getPokemon().getAspects().contains("msd:dmax")) return true;
            if (Math.abs(mon.getPokemon().getScaleModifier() - e.getValue()) > 0.01f) {
                RaidDenPlus.LOGGER.debug("Holding {}'s Dynamax at the den size {} (was {})", mon.getPokemon().getSpecies().getName(),
                        e.getValue(), mon.getPokemon().getScaleModifier());
                mon.getPokemon().setScaleModifier(e.getValue());
            }
            return false;
        });
    }

    private static final float VARY_LEAST = 0.7f;
    private static final float VARY_MOST = 1.3f;
    private static final float SPREAD_MOST = 1.6f;
    private static final float SPREAD_LEAST = 0.5f;
    private static Map<String, Float> spread;

    private static Map<String, Float> spread() {
        if (spread == null) spread = table("spread");
        return spread;
    }

    private static Map<String, Float> table(String name) {
        Map<String, Float> m = new HashMap<>();
        try (InputStream in = MaxRaids.class.getResourceAsStream("/data/raid_den_plus/max_raid/" + name + ".json")) {
            if (in != null) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .getAsJsonObject()
                        .entrySet()) {
                    m.put(e.getKey(), e.getValue().getAsFloat());
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Max raid {} table: {}", name, e.toString());
        }
        RaidDenPlus.LOGGER.debug("Loaded {} Max raid {} entries", m.size(), name);
        return m;
    }

    private static final float TALL = (float) (13.3 * MaxRaidOpening.RISE);
    private static final float WIDEST = 20;

    static final double NORMAL_REACH = 8.6;
    private static final double SPACING_STEP = 0.5;
    private static final double DEN_ROOM = 47;
    private static final int SPACING_ORDERS = 4;
    private static final Map<PokemonEntity, Double> SPACED = new WeakHashMap<>();
    private static Map<String, Float> reachTable;

    public static Vec3 spacedSpot(PokemonEntity boss, Vec3 spot) {
        double m = spacing(boss, spot);
        if (m <= 0) return spot;
        Vec3 f = new Vec3(boss.getX() - spot.x, 0, boss.getZ() - spot.z);
        if (f.lengthSqr() < 1e-6) return spot;
        f = f.normalize();
        return new Vec3(spot.x - f.x * m, spot.y, spot.z - f.z * m);
    }

    static double spacing(PokemonEntity boss, Vec3 spot) {
        Double known = SPACED.get(boss);
        if (known != null) return known;
        if (!isMaxDen(boss.level(), boss.position())) return 0;
        giant(boss);
        Vec3 at = boss.position();
        Vec3 f = new Vec3(at.x - spot.x, 0, at.z - spot.z);
        if (f.lengthSqr() < 1e-6) return 0;
        f = f.normalize();
        double reach = reach(boss);
        double want = Math.max(0, reach - NORMAL_REACH);
        double m = 0;
        for (double t = Math.min(SPACING_STEP, want); want > 0; t = Math.min(t + SPACING_STEP, want)) {
            if (!roomAt(boss.level(), new Vec3(spot.x - f.x * t, spot.y, spot.z - f.z * t), f, at)) break;
            m = t;
            if (t >= want) break;
        }
        SPACED.put(boss, m);
        RaidDenPlus.LOGGER.debug("Max raid spacing for {}: reach {}, line moved back {} (wanted {}{})",
                boss.getPokemon().getSpecies().getName(), round1(reach), round1(m), round1(want), m < want ? ", no more room" : "");
        return m;
    }

    static double reach(PokemonEntity boss) {
        var mon = boss.getPokemon();
        FormData form = shown(mon);
        double size = form.getBaseScale() * mon.getScaleModifier();
        double half = form.getHitbox().width() * size * 0.5;
        Float model = reachTable().get(key(mon, form));
        return model == null ? half : Math.max(model * size, half);
    }

    private static boolean roomAt(Level level, Vec3 line, Vec3 f, Vec3 boss) {
        for (int order = 0; order < SPACING_ORDERS; order++) {
            if (!standable(level, SvRaidIntro.trainerSpot(line, f, boss, order), f, boss)
                    || !standable(level, SvRaidIntro.battleTrainerSpot(line, f, boss, order), f, boss))
                return false;
        }
        return true;
    }

    private static boolean standable(Level level, Vec3 at, Vec3 f, Vec3 boss) {
        Vec3 behind = at.subtract(f);
        if (Math.hypot(behind.x - boss.x, behind.z - boss.z) > DEN_ROOM) return false;
        return standable(level, at) && standable(level, behind);
    }

    private static boolean standable(Level level, Vec3 at) {
        BlockPos under = BlockPos.containing(at.x, at.y - 0.5, at.z);
        if (!level.isLoaded(under) || !level.isLoaded(under.above(2))) return true;
        return SvRaidIntro.clear(level, at) && !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
    }

    private static Map<String, Float> reachTable() {
        if (reachTable == null) reachTable = table("reach");
        return reachTable;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static void look(PokemonEntity boss) {
        try {
            Pokemon mon = boss.getPokemon();
            boolean gmax = mon.getGmaxFactor() && gmax(shown(mon));
            AspectPropertyType.INSTANCE.fromString(gmax ? GMAX_LOOK : "msd:dmax").apply(mon);
            GlowHandler.applyDynamaxGlow(boss);
            RaidDenPlus.LOGGER.debug("{} given the {} look (form {})", mon.getSpecies().getName(), gmax ? "Gigantamax" : "Dynamax",
                    mon.getForm().getName());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't give the Max raid boss the Dynamax look: {}", e.toString());
        }
    }

    static String value(BlockState state, String property) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(property);
        return p == null ? "" : name(state, p);
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }
}

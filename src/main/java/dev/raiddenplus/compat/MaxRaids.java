package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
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

/**
 * Max Raid dens. A Max den is a Cobblemon Raid Dens crystal whose raid_type is Stellar, which no Tera den ever uses, so the lobby,
 * helpers, battle, capture question and rewards all reuse the Tera raid code, and {@link #isMax} tells the two apart where they
 * differ.
 * <ul>
 * <li>Where: one natural den in {@link #ONE_IN} is a Max den, decided by its position (spot()) so it works in existing worlds; such a
 *     den turns Max when it gets its next boss. It only does so where the 3 x 3 round the crystal is free (room()); a cramped den
 *     stays a Tera den. A Mega Showdown Power Spot clicked in the world also becomes a Max den wherever it is (marked with cycle_mode
 *     "all" and remembered by DenRecords.power).</li>
 * <li>Looks: the crystal is drawn as a Power Spot with this mod's textures (MaxDenSpot on the client) under a red beam, purple at 5
 *     stars and up. Inside is the raid_den/sv_stellar.nbt structure under MaxDenRenderer's storm.</li>
 * <li>The boss: Dynamaxed in Showdown for the whole raid, without the HP doubling since Raid Dens sets the raid's HP, and shown in
 *     Mega Showdown's Dynamax look (msd:dmax) instead of Terastallized. As in Sword, every damaging move it uses becomes its Max Move
 *     while status moves stay as they are (Showdown would turn them into Max Guard).</li>
 * <li>A 6 star den's boss is Gigantamax (SvRaidStars): the Gigantamax Factor from its boss file, Cobblemon's Gmax form (the gmax aspect,
 *     GMAX_LOOK, as Mega Showdown's own Gigantamax gives it) in place of msd:dmax, and Gigantamaxed in Showdown, so its move of its G-Max
 *     Move's type becomes that G-Max Move (Mega Showdown's gmaxMap by species).</li>
 * <li>The battle: MaxStorm's storm and barrier replace the Tera raid's timer and shield.</li>
 * </ul>
 */
public final class MaxRaids {
    public static final String STELLAR = "stellar";
    /** A Gigantamax boss's look: the aspect of Cobblemon's Gmax form (Mega Showdown's Gigantamax model). */
    public static final String GMAX_LOOK = "gmax";
    /** One natural den in this many is a Max den. */
    private static final int ONE_IN = 2;
    /** The raid's HP relative to a Tera raid of the same stars, since a Max raid lasts ten turns instead of five minutes. */
    static final float HP = 0.55f;
    private static final ResourceLocation CRYSTAL = ResourceLocation.fromNamespaceAndPath("cobblemonraiddens", "raid_crystal_block");
    private static final ResourceLocation POWER_SPOT = ResourceLocation.fromNamespaceAndPath("mega_showdown", "power_spot");
    private static final Map<RaidInstance, Boolean> RAIDS = new WeakHashMap<>();

    public static void register() {
        MaxStorm.register();
        MaxChance.register();
        RaidTurns.register();
        MaxPace.register();
        RaidCam.register();
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
            Level level = event.getLevel();
            BlockPos pos = event.getPos();
            if (event.getHand() != InteractionHand.MAIN_HAND || event.getEntity().isShiftKeyDown()
                    || !BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).equals(POWER_SPOT)) return;
            if (level instanceof ServerLevel server) turn(server, pos);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        });
    }

    /** Turns a Power Spot into a Max den where it stands; its boss appears shortly after. */
    private static void turn(ServerLevel level, BlockPos pos) {
        Block crystal = BuiltInRegistries.BLOCK.get(CRYSTAL);
        if (crystal == null || crystal == Blocks.AIR) return;
        BlockState state = with(with(with(crystal.defaultBlockState(), "raid_type", STELLAR), "cycle_mode", "all"), "is_active", "true");
        if (state == null) return;
        level.setBlock(pos, state, 3);
        DenRecords.get(level).power(pos, true);
        // the player chose this spot, so no free room is required, but plants round it are still cleared
        int cleared = clear(level, pos);
        RaidDenPlus.LOGGER.debug("Power Spot at {} turned into a Max den (cleared {} plants)", at(pos), cleared);
    }

    /** Whether a crystal's state is a Max den's. */
    public static boolean isMax(BlockState state) {
        return value(state, "raid_type").equals(STELLAR);
    }

    /** Whether a natural den at this position is a Max den; always the same for a given position. */
    public static boolean spot(BlockPos pos) {
        long h = pos.getX() * 0x9E3779B97F4A7C15L ^ pos.getZ() * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return Math.floorMod(h, ONE_IN) == 0;
    }

    /** For SvRaidTypes when a crystal gets its boss: whether its previous state marks a Power Spot den (cycle_mode "all", set by
     *  turn()). */
    static boolean powerMarked(BlockState state) {
        return isMax(state) && value(state, "cycle_mode").equals("all");
    }

    /** Whether the den here will be a Max den at its next boss (MapDens shows an inactive den as what it will become): a Power Spot
     *  den, or a natural Max position (spot()) with room round it (room()). False while the room isn't known yet. MapDens asks every
     *  second for each loaded den, so the room is decided as soon as the area is loaded. */
    public static boolean planned(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        if (powerMarked(state)) records.power(pos, true);
        if (records.power(pos)) return true;
        return spot(pos) && Boolean.TRUE.equals(room(level, records, pos, state));
    }

    /** For SvRaidTypes when a loaded crystal gets its boss: whether it is now a Max den. powerMarked is true when its previous state
     *  was a Power Spot den. Returns null while the room round a natural Max position isn't known yet. */
    static @Nullable Boolean nextBoss(ServerLevel level, BlockPos pos, BlockState state, boolean powerMarked) {
        DenRecords records = DenRecords.get(level);
        if (powerMarked) records.power(pos, true);
        if (records.power(pos)) return true;
        if (!spot(pos)) return false;
        boolean decided = records.room(pos) != null;   // room() logs the result itself when it decides it now
        Boolean room = room(level, records, pos, state);
        if (decided && Boolean.FALSE.equals(room)) {
            RaidDenPlus.LOGGER.debug("Den at {} is cramped: stays Tera", at(pos));
        }
        return room;
    }

    /** For SvRaidCycle when a boss is picked for an unloaded den (was is its last seen raid type): whether it is a Max raid, judged
     *  without the chunk. True for a recorded Power Spot den, a Stellar crystal at a non-Max position (an older Power Spot den), or a
     *  Max position whose room is known to be free. Anything not yet known is treated as a Tera den. */
    public static boolean nextBossUnloaded(DenRecords records, BlockPos pos, String was) {
        if (records.power(pos) || was.equals(STELLAR) && !spot(pos)) return true;
        return spot(pos) && Boolean.TRUE.equals(records.room(pos));
    }

    /** For SvRaidCycle when a Max boss picked while the den was unloaded is given to it: whether it may stay Max. Only a natural Max
     *  position without known free room may not. */
    static boolean mayStayMax(ServerLevel level, BlockPos pos, BlockState state) {
        DenRecords records = DenRecords.get(level);
        if (records.power(pos) || !spot(pos)) return true;
        Boolean room = room(level, records, pos, state);
        if (Boolean.TRUE.equals(room)) return true;
        RaidDenPlus.LOGGER.debug("Den at {} stays Tera: {}", at(pos), room == null ? "room not known yet" : "cramped");
        return false;
    }

    /** For SvRaidCycle.loaded: an active Max crystal at a natural Max position whose room is known to be cramped (one made Max before
     *  its room was checked). It is given a new boss, which comes out Tera. Never a Power Spot den. */
    static boolean crampedMax(ServerLevel level, DenRecords records, BlockPos pos, BlockState state) {
        if (!isMax(state) || !value(state, "is_active").equals("true") || powerMarked(state) || records.power(pos) || !spot(pos)) return false;
        return Boolean.FALSE.equals(room(level, records, pos, state));
    }

    /** Called by SvRaidTypes and SvRaidCycle when the crystal has just turned Max for its new boss. Clears the plants and snow round
     *  it, since they can grow back between bosses. */
    static void turnedMax(ServerLevel level, BlockPos pos) {
        boolean power = DenRecords.get(level).power(pos);
        int cleared = clear(level, pos);
        RaidDenPlus.LOGGER.debug("Den at {} turned Max: {} (cleared {} plants)", at(pos), power ? "Power Spot" : "3x3 free", cleared);
    }

    /**
     * Whether a natural Max position's crystal has room for the den model: true when it fits, false when it would clip into blocks
     * (the den then stays a Tera den), null while the 3 x 3 isn't all loaded. The model reaches from -0.65 to 1.70 blocks across the
     * crystal's block each way and 0.51 up, so it fits in the 3 x 3 round the crystal at the crystal's level. Each of the 8 blocks
     * round the crystal must be:
     * <ul>
     * <li>air or soft natural cover (soft()), which is cleared without drops whenever the den turns Max (clear());</li>
     * <li>above ground (ground()), because the model's columns stand on the block below and would hang in the air over a drop or
     *     water. Raid Dens asks the same of the block under its crystal.</li>
     * </ul>
     * Decided once, as soon as the area is loaded, and stored with the den (DenRecords.room) so the answer never changes whatever is
     * built later. The client is sent the result (MapDens.Den.max) instead of working it out from chunks it may not have. If the den
     * is already drawn as Max when room is found, its cover is cleared at once.
     */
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

    /** Why the den model wouldn't fit round this crystal, or null when it would. */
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

    /**
     * Air, or soft natural cover the den may replace: anything canBeReplaced allows (grass, ferns, dead bushes, snow layers, vines,
     * glow lichen), the replaceable_by_trees tag, small mushrooms, flowers and saplings by tag, and a few the tags miss (snow of any
     * depth, moss carpets, sugar cane, sweet berry bushes). Never anything holding a fluid, player-placed (persistent) leaves, or a
     * block with collision other than leaves, snow and moss carpets.
     */
    static boolean soft(BlockGetter level, BlockPos at, BlockState state) {
        if (state.isAir()) return true;
        if (!state.getFluidState().isEmpty()) return false;
        if (state.is(BlockTags.LEAVES)) return !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
        if (state.is(Blocks.SNOW) || state.is(Blocks.MOSS_CARPET)) return true;
        if (!state.getCollisionShape(level, at).isEmpty()) return false;
        return state.canBeReplaced() || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM)
                || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS) || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.SWEET_BERRY_BUSH);
    }

    /** Ground a den column may stand on: a sturdy top, or collision reaching at least 3/4 up (dirt paths, farmland). */
    private static boolean ground(BlockGetter level, BlockPos at, BlockState state) {
        if (state.isFaceSturdy(level, at, Direction.UP)) return true;
        VoxelShape shape = state.getCollisionShape(level, at);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) >= 0.75;
    }

    /** Removes the soft cover in the 3 x 3 round a den's crystal without drops, including the top half of tall plants and the rest of
     *  a sugar cane stalk. Does nothing unless the area is loaded. Returns how many of the 8 blocks were cleared. */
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
                    while (top.getY() < at.getY() + 16 && level.getBlockState(top.above()).is(there.getBlock())) top = top.above();
                }
                for (BlockPos p = top; p.getY() >= at.getY(); p = p.below()) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
                cleared++;
            }
        }
        return cleared;
    }

    /** Whether every chunk the 3 x 3 round the crystal touches is loaded, without loading any. */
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

    /** Whether this spot in the raid dimension is inside a Max den. Dens sit on a 2000-block grid, and a Max den's structure has an
     *  amethyst block marker at a fixed offset from its centre. */
    public static boolean isMaxDen(Level level, Vec3 at) {
        BlockPos c = new BlockPos((int) Math.round(at.x / 2000) * 2000, 0, (int) Math.round(at.z / 2000) * 2000);
        return level.getBlockState(c.offset(0, -3, -15)).is(Blocks.AMETHYST_BLOCK);
    }

    /** Whether a raid (Raid Dens' RaidInstance) is a Max raid. */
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

    /** The Max raid this battle belongs to, or null when it isn't a Max raid battle. */
    public static @Nullable RaidInstance raidOf(PokemonBattle battle) {
        RaidInstance raid = RaidTurns.raidOf(battle);
        return isMax(raid) ? raid : null;
    }

    public static boolean in(ServerPlayer player) {
        return isMax(SvRaidAccess.raidOf(player));
    }

    /** Max raids have no cheers: returns true when this player's raid is a Max raid. what names where the cheer came from, for the
     *  log. */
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

    /** Called by mixin.RaidInstanceMixin when a battle joins a Max raid. The boss is Dynamaxed in it by adding the dynamax volatile
     *  directly: no battle line, no HP change, and it never wears off. While that volatile is on, Side.chooseMove turns every chosen
     *  move into its Max Move through actions.getMaxMove, whoever picks it (Raid Dens' AI or RaidTurns). A status move would become Max
     *  Guard, so while the boss's side is choosing, getMaxMove returns nothing for status moves and they are used as normal, as in
     *  Sword. The request's maxMoves list (getDynamaxRequest, outside chooseMove) is left untouched. A boss with the Gigantamax Factor
     *  is Gigantamaxed too: the Gmax species Cobblemon sends is set back to its base species, and getMaxMove gives its G-Max Move for a
     *  damaging move of that Move's type. */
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

    /** Called by SvRaidIntro.arrived before anything is placed: scales the boss up to giant size (giantScale()). Raid Dens' own sizing
     *  leaves small Pokémon small. */
    static void giant(PokemonEntity boss) {
        if (!isMaxDen(boss.level(), boss.position()) || !GIANT.add(boss)) return;
        var mon = boss.getPokemon();
        float scale = giantScale(mon);
        if (scale <= 0) return;
        float own = mon.getForm().getHitbox().height() * mon.getForm().getBaseScale();
        mon.setScaleModifier(scale);
        RaidDenPlus.LOGGER.debug("Max raid boss {} scaled to {} blocks tall ({}x)", mon.getSpecies().getName(), Math.round(own * scale * 10) / 10f, Math.round(scale * 100) / 100f);
    }

    /** Dynamax size in a den, as in Sword, where every Dynamax Pokémon is roughly the same height whatever its own size: TALL blocks,
     *  from the 13.3 m boss in the last shot of Sword's raid opening (ee326, frame 530) at MaxRaidOpening.RISE blocks per metre. Wide
     *  Pokémon are kept to WIDEST across. Used for the boss (giant()) and for players' own Dynamax (arena.ArenaTransform.dynamax).
     *  Returns 0 when the size isn't known. */
    public static float giantScale(Pokemon mon) {
        var box = mon.getForm().getHitbox();
        float own = box.height() * mon.getForm().getBaseScale(), wide = box.width() * mon.getForm().getBaseScale();
        if (own <= 0) return 0;
        // vary with the Pokédex height (1.5 m, Gengar's, gives exactly TALL), within VARY_LEAST to VARY_MOST of TALL; a model that
        // spreads far wider than it is tall (Aerodactyl's wings, Onix's length; spread.json) is shrunk towards SPREAD_MOST of its height
        float metres = mon.getForm().getHeight() / 10f;
        float vary = metres <= 0 ? 1 : (float) Math.max(VARY_LEAST, Math.min(VARY_MOST, Math.sqrt(metres / 1.5)));
        float scale = TALL * vary / own;
        if (wide * scale > WIDEST) scale = WIDEST / wide;
        Float spread = spread().get(mon.getSpecies().getName().toLowerCase(Locale.ROOT));
        // never below SPREAD_LEAST, or very long models end up tiny
        if (spread != null && spread > SPREAD_MOST) scale *= Math.max(SPREAD_LEAST, SPREAD_MOST / spread);
        return scale;
    }

    private static final Map<PokemonEntity, Float> DEN_SIZED = new WeakHashMap<>();

    /** Called by arena.ArenaTransform: a player's Dynamaxed Pokémon in a Max den keeps the den's size instead of Mega Showdown's.
     *  Mega Showdown's own growth may still be running and would reset it, so the size is held every tick while it has msd:dmax. */
    public static void holdDenSize(PokemonEntity mon, float size) {
        DEN_SIZED.put(mon, size);
    }

    /** Called each server tick. */
    public static void tickDenSizes() {
        if (DEN_SIZED.isEmpty()) return;
        DEN_SIZED.entrySet().removeIf(e -> {
            PokemonEntity mon = e.getKey();
            if (mon == null || mon.isRemoved() || !mon.getPokemon().getAspects().contains("msd:dmax")) return true;
            if (Math.abs(mon.getPokemon().getScaleModifier() - e.getValue()) > 0.01f) {
                RaidDenPlus.LOGGER.debug("Holding {}'s Dynamax at the den size {} (was {})", mon.getPokemon().getSpecies().getName(), e.getValue(), mon.getPokemon().getScaleModifier());
                mon.getPokemon().setScaleModifier(e.getValue());
            }
            return false;
        });
    }

    /** The scale for a player's own Dynamax in a Max den: the boss's rule, times PLAYER_GIANT. */
    public static float playerGiantScale(Pokemon mon) {
        return giantScale(mon) * PLAYER_GIANT;
    }

    private static final float VARY_LEAST = 0.7f, VARY_MOST = 1.3f, SPREAD_MOST = 1.6f, SPREAD_LEAST = 0.5f, PLAYER_GIANT = 1.2f;
    private static Map<String, Float> spread;

    private static Map<String, Float> spread() {
        if (spread == null) spread = table("spread");
        return spread;
    }

    /** A species-to-number table from data/raid_den_plus/max_raid/&lt;name&gt;.json in the jar; empty if it can't be read. */
    private static Map<String, Float> table(String name) {
        Map<String, Float> m = new HashMap<>();
        try (InputStream in = MaxRaids.class.getResourceAsStream("/data/raid_den_plus/max_raid/" + name + ".json")) {
            if (in != null) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                    m.put(e.getKey(), e.getValue().getAsFloat());
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Max raid {} table: {}", name, e.toString());
        }
        RaidDenPlus.LOGGER.debug("Loaded {} Max raid {} entries", m.size(), name);
        return m;
    }

    private static final float TALL = (float) (13.3 * MaxRaidOpening.RISE), WIDEST = 20;

    /**
     * Keeps the gap between the raiders and a long boss's near end about the same as for any other boss. The den's player spot is
     * moved back from the boss by however much further it reaches towards the raiders than a NORMAL_REACH boss. Everything is placed
     * from that spot (SvRaidIntro.arrived: the line, the Pokémon, the battle positions and the intro camera; SvRaidHelpers: the
     * helpers). The boss stays at the den's centre, where the storm, catch, win scenes and SvRaidDensClient.bossSpot expect it; the
     * cameras frame the boss and Pokémon where they stand, so they follow.
     * <ul>
     * <li>Reach: how far the boss's model extends along the ground from its feet towards the raiders, up to 38 degrees either side
     *     of straight ahead, in its rest pose (max_raid/reach.json), at its base scale and giant size. Models missing from the table use
     *     their drawn half width. Across Cobblemon's species at giant size the median is 8.6 blocks (Pangoro 11.3, Snorlax 9.8,
     *     Gyarados 14.4; Veluza 27.8, Eternatus 30.2).</li>
     * <li>Room: the line moves back a step at a time only while every raider's line and battle positions, and a block behind each,
     *     have free feet, head and ground, and stay within DEN_ROOM of the boss so nobody ends up past the den's barrier ring or in its
     *     rocks. A very long boss keeps whatever nearness is left.</li>
     * </ul>
     * Decided once per boss, by whichever of the intro or the helpers asks first, so everyone in the raid gets the same spot.
     */
    static final double NORMAL_REACH = 8.6;
    private static final double SPACING_STEP = 0.5;
    /** The furthest any raider may stand from the boss: the den's barrier ring is 49 blocks out, less 2. This lets the room be judged
     *  before the chunks out there are loaded. */
    private static final double DEN_ROOM = 47;
    private static final int SPACING_ORDERS = 4;
    private static final Map<PokemonEntity, Double> SPACED = new WeakHashMap<>();
    private static Map<String, Float> reachTable;

    /** The player spot everyone in this raid is placed from: Raid Dens' RaidRegion player spot, moved back from a Max den's boss by
     *  spacing(), or unchanged in other dens. */
    public static Vec3 spacedSpot(PokemonEntity boss, Vec3 spot) {
        double m = spacing(boss, spot);
        if (m <= 0) return spot;
        Vec3 f = new Vec3(boss.getX() - spot.x, 0, boss.getZ() - spot.z);
        if (f.lengthSqr() < 1e-6) return spot;
        f = f.normalize();
        return new Vec3(spot.x - f.x * m, spot.y, spot.z - f.z * m);
    }

    /** How many blocks further back than usual the raiders' line stands from this boss; 0 in a Tera den. */
    static double spacing(PokemonEntity boss, Vec3 spot) {
        Double known = SPACED.get(boss);
        if (known != null) return known;
        if (!isMaxDen(boss.level(), boss.position())) return 0;
        giant(boss);   // size it first: the helpers may ask before the intro has scaled it
        Vec3 at = boss.position();
        Vec3 f = new Vec3(at.x - spot.x, 0, at.z - spot.z);
        if (f.lengthSqr() < 1e-6) return 0;
        f = f.normalize();
        double reach = reach(boss), want = Math.max(0, reach - NORMAL_REACH), m = 0;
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

    /** The boss's reach towards the raiders in blocks: its model's (reach.json) at its base scale and size, or its drawn half width. */
    static double reach(PokemonEntity boss) {
        var mon = boss.getPokemon();
        Float model = reachTable().get(mon.getSpecies().getName().toLowerCase(Locale.ROOT));
        if (model == null) return SvRaidIntro.drawnHalf(boss);
        return Math.max(model * mon.getForm().getBaseScale() * mon.getScaleModifier(), SvRaidIntro.drawnHalf(boss));
    }

    /** Whether every raider's line and battle positions from this line spot, and a block behind each, are free to stand in. Checking
     *  behind stops the line slipping between the barrier ring's blocks one step at a time. */
    private static boolean roomAt(Level level, Vec3 line, Vec3 f, Vec3 boss) {
        for (int order = 0; order < SPACING_ORDERS; order++) {
            if (!standable(level, SvRaidIntro.trainerSpot(line, f, boss, order), f, boss)
                    || !standable(level, SvRaidIntro.battleTrainerSpot(line, f, boss, order), f, boss)) return false;
        }
        return true;
    }

    private static boolean standable(Level level, Vec3 at, Vec3 f, Vec3 boss) {
        Vec3 behind = at.subtract(f);
        if (Math.hypot(behind.x - boss.x, behind.z - boss.z) > DEN_ROOM) return false;
        return standable(level, at) && standable(level, behind);
    }

    /** Free feet and head with ground below. Unloaded spots count as free; DEN_ROOM already keeps them inside the den. */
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

    /** Called as the raid's intro begins (SvRaidIntro.tera): gives the boss Mega Showdown's Dynamax clouds and red glow. A Gigantamax
     *  boss (its Factor, and a Gmax form to show) gets its Gigantamax form instead (GMAX_LOOK; Cobblemon's battle-only Gmax form, which
     *  Mega Showdown's G-Max models draw, clouds and all). */
    static void look(PokemonEntity boss) {
        try {
            Pokemon mon = boss.getPokemon();
            boolean gmax = mon.getGmaxFactor() && mon.getSpecies().getForms().stream().anyMatch(f -> f.getAspects().contains(GMAX_LOOK));
            AspectPropertyType.INSTANCE.fromString(gmax ? GMAX_LOOK : "msd:dmax").apply(mon);
            GlowHandler.applyDynamaxGlow(boss);
            RaidDenPlus.LOGGER.debug("{} given the {} look (form {})", mon.getSpecies().getName(), gmax ? "Gigantamax" : "Dynamax",
                    mon.getForm().getName());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't give the Max raid boss the Dynamax look: {}", e.toString());
        }
    }

    static @Nullable BlockState with(@Nullable BlockState state, String property, String value) {
        Property<?> p = state == null ? null : state.getBlock().getStateDefinition().getProperty(property);
        return p == null ? state : set(state, p, value);
    }

    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> p, String value) {
        return p.getValue(value).map(v -> state.setValue(p, v)).orElse(state);
    }

    static String value(BlockState state, String property) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(property);
        return p == null ? "" : name(state, p);
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }
}

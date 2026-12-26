package dev.raiddenplus.megaden;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.ModBlocks;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.megafight.MegaArena;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mega Raid Dens: Raid Dens' crystals whose boss's file has raid_feature MEGA. */
public final class MegaDens {
    public static final String CARD = "mega";
    static final int ONE_IN = 2;
    private static final String FEATURE = "mega";
    public static final String STONE = "raid_den_plus_mega_stone";
    public static final VoxelShape SHAPE = Shapes.box(0, 0, 0, 1, 1, 1);
    private static final Pattern FORM = Pattern.compile("mega_evolution=(\\w+)");
    private static final long POOL_CHECK = 5000;
    private static final double PLACE_REACH = 6;

    private enum Pick {
        MEGA, ALL
    }

    private static final ThreadLocal<Pick> PICK = new ThreadLocal<>();
    private static final Map<ResourceLocation, String> SPECIES = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> MISSING = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, String> FORMS = new ConcurrentHashMap<>();
    private static volatile Set<ResourceLocation> bosses = Set.of();
    private static volatile BitSet indices = new BitSet();
    private static volatile BitSet pool = new BitSet();
    private static volatile long poolAt;

    private MegaDens() {
    }

    public static void register() {
        MegaRaids.register();
        OldMegaDens.register();
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            bosses = Set.of();
            indices = new BitSet();
            pool = new BitSet();
        });
        DevCommands.register(dev -> dev.then(Commands.literal("megaden")
                .then(Commands.literal("nearest").executes(MegaDens::nearest))
                .then(Commands.argument("species", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider
                                .suggest(MegaRaids.megaSpecies().stream().map(s -> s.getResourceIdentifier().getPath()).toList(), b))
                        .executes(c -> place(c, StringArgumentType.getString(c, "species"), 0))
                        .then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                                .executes(c -> place(c, StringArgumentType.getString(c, "species"),
                                        IntegerArgumentType.getInteger(c, "stars")))))));
    }

    public static boolean is(@Nullable ResourceLocation boss) {
        return boss != null && bosses.contains(boss);
    }

    public static boolean is(@Nullable RaidBoss boss) {
        return boss != null && is(boss.getId());
    }

    public static boolean is(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity den && is(den.getRaidBossLocation());
    }

    public interface Marked {
        @Nullable
        String raid_den_plus$stone();
    }

    public static @Nullable String stoneOf(@Nullable ResourceLocation boss) {
        if (!is(boss)) return null;
        Species species = species(SPECIES.get(boss));
        ResourceLocation stone = species == null ? null : MegaRaids.stone(species, FORMS.get(boss));
        return stone == null ? "" : stone.toString();
    }

    public static @Nullable String stone(@Nullable BlockEntity crystal) {
        return crystal instanceof Marked marked ? marked.raid_den_plus$stone() : null;
    }

    public static boolean shown(Marked crystal) {
        return crystal.raid_den_plus$stone() != null || is((BlockEntity) crystal);
    }

    public static boolean share(DenRecords records, BlockPos pos) {
        if (MaxRaids.spot(pos) && !Boolean.FALSE.equals(records.room(pos))) return false;
        long h = pos.getX() * 0xD6E8FEB86659FD93L ^ pos.getZ() * 0xA0761D6478BD642FL ^ pos.getY() * 0xE7037ED1A0B428DBL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return Math.floorMod(h, ONE_IN) == 0;
    }

    public static boolean next(DenRecords records, BlockPos pos, boolean natural) {
        return !bosses.isEmpty() && share(records, pos) && !records.alwaysMax(pos) && !StandardDens.next(records, pos, natural);
    }

    public static RaidType type(@Nullable RaidType own) {
        return own == null || own == RaidType.NONE || own == RaidType.STELLAR ? RaidType.NORMAL : own;
    }

    public static @Nullable ResourceLocation den(RaidBoss boss) {
        List<ResourceLocation> own = own(boss);
        if (!own.isEmpty()) return own.getFirst();
        Species species = species(SPECIES.get(boss.getId()));
        return species == null ? null : MegaArena.forBoss(species).den();
    }

    public static List<ResourceLocation> own(RaidBoss boss) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String each : boss.getDens()) {
            if (each.equals("#cobblemonraiddens:default")) continue;
            ResourceLocation id = ResourceLocation.tryParse(each.startsWith("#") ? each.substring(1) : each);
            if (id == null) continue;
            if (each.startsWith("#")) {
                out.addAll(CustomRaidRegistries.RAID_DEN_REGISTRY.getStructures(id));
            } else {
                out.add(id);
            }
        }
        out.removeIf(den -> {
            boolean gone = CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(den);
            if (gone && MISSING.add(den)) {
                RaidDenPlus.LOGGER.warn("{}: there's no den {}, or its structure doesn't say where people stand (raid_pois)", boss.getId(),
                        den);
            }
            return gone;
        });
        return out;
    }

    private static @Nullable Species species(@Nullable String name) {
        if (name == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.toLowerCase(Locale.ROOT));
        return id == null ? null : name.contains(":") ? PokemonSpecies.getByIdentifier(id) : PokemonSpecies.getByName(id.getPath());
    }

    public static void indexed(RaidBoss boss) {
        if (FEATURE.equalsIgnoreCase(boss.getFeature()) && boss.getReward() != null && boss.getReward().getSpecies() != null) {
            SPECIES.put(boss.getId(), boss.getReward().getSpecies());
            Matcher form = FORM.matcher(boss.getBoss() == null ? "" : boss.getBoss().asString(" "));
            if (form.find()) {
                FORMS.put(boss.getId(), form.group());
            } else {
                FORMS.remove(boss.getId());
            }
        }
    }

    public static void registered() {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        List<ResourceLocation> all = registry.getAll();
        BitSet with = registry.getBitSet(FEATURE);
        BitSet found = new BitSet();
        Set<ResourceLocation> ids = new HashSet<>();
        for (int i = with == null ? -1 : with.nextSetBit(0); i >= 0 && i < all.size(); i = with.nextSetBit(i + 1)) {
            if (StandardDens.is(all.get(i))) continue;
            ids.add(all.get(i));
            found.set(i);
        }
        SPECIES.keySet().retainAll(ids);
        MISSING.clear();
        bosses = ids;
        indices = found;
        poolAt = 0;
        RaidDenPlus.LOGGER.debug("{} of {} raid bosses are Mega dens'", ids.size(), all.size());
    }

    private static BitSet pool() {
        long now = System.currentTimeMillis();
        if (now - poolAt < POOL_CHECK) return pool;
        List<ResourceLocation> all = CustomRaidRegistries.RAID_REGISTRY.getAll();
        BitSet can = new BitSet();
        BitSet mega = indices;
        for (int i = mega.nextSetBit(0); i >= 0 && i < all.size(); i = mega.nextSetBit(i + 1)) {
            Species species = species(SPECIES.get(all.get(i)));
            if (species != null && species.getImplemented()) can.set(i);
        }
        pool = can;
        poolAt = now;
        return can;
    }

    public static void generating(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        PICK.remove();
        if (!(level instanceof ServerLevel at) || StandardDens.picking()) return;
        RaidCycleMode mode = state.getValue(RaidCrystalBlock.CYCLE_MODE);
        if (mode == RaidCycleMode.CONFIG) mode = CobblemonRaidDens.CONFIG.cycle_mode;
        if (mode == RaidCycleMode.BUCKET) {
            PICK.set(Pick.ALL);
        } else if (next(DenRecords.get(at), pos, StandardDens.natural(state))) {
            PICK.set(Pick.MEGA);
        }
    }

    public static boolean instead(DenRecords records, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        RaidCycleMode mode = state.getValue(RaidCrystalBlock.CYCLE_MODE);
        if (mode == RaidCycleMode.CONFIG) mode = CobblemonRaidDens.CONFIG.cycle_mode;
        return mode != RaidCycleMode.BUCKET && crystal.canGenerateBoss(state) && next(records, pos, StandardDens.natural(state));
    }

    public static void wishing(@Nullable BlockEntity crystal) {
        if (is(crystal)) {
            PICK.set(Pick.MEGA);
        } else {
            PICK.remove();
        }
    }

    public static void ahead(DenRecords records, BlockPos pos) {
        if (next(records, pos, !records.placed(pos))) {
            PICK.set(Pick.MEGA);
        } else {
            PICK.remove();
        }
    }

    public static void picked() {
        PICK.remove();
    }

    public static boolean picking() {
        return PICK.get() != null;
    }

    public static BitSet filter(BitSet matches) {
        if (indices.isEmpty() || StandardDens.picking()) return matches;
        BitSet mega = (BitSet) matches.clone();
        BitSet rest = (BitSet) matches.clone();
        mega.and(pool());
        rest.andNot(indices);
        if (PICK.get() == Pick.ALL) mega.or(rest);
        return PICK.get() != null && !mega.isEmpty() ? mega : rest;
    }

    public static String key(@Nullable String key) {
        return key == null || PICK.get() == null || StandardDens.picking() ? key : key + "|" + PICK.get();
    }

    private static int place(CommandContext<CommandSourceStack> c, String name, int stars) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Set<Integer> has = new TreeSet<>();
        for (int i = 1; i <= 7; i++) {
            if (is(boss(name, i))) has.add(i);
        }
        if (stars == 0 && !has.isEmpty()) stars = new ArrayList<>(has).getLast();
        if (!has.contains(stars)) {
            c.getSource()
                    .sendFailure(Component.literal("[megaden] " + name
                            + (has.isEmpty() ? " has no Mega boss files" : " has Mega boss files for " + has + " stars only")));
            return 0;
        }
        HitResult hit = player.pick(PLACE_REACH, 1f, false);
        BlockPos at = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? block.getBlockPos().relative(block.getDirection())
                : player.blockPosition();
        if (level.getBlockState(at.below()).getBlock() instanceof RaidCrystalBlock) at = at.below();
        ResourceLocation boss = boss(name, stars);
        BlockPos pos = at;
        int tier = stars;
        CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(boss).thenAcceptAsync(found -> {
            if (found.isEmpty()) {
                c.getSource().sendFailure(Component.literal("[megaden] couldn't read " + boss));
                return;
            }
            level.removeBlock(pos, false);
            level.setBlock(pos,
                    ModBlocks.RAID_CRYSTAL_BLOCK.value()
                            .defaultBlockState()
                            .setValue(RaidCrystalBlock.IS_NATURAL, false)
                            .setValue(RaidCrystalBlock.CAN_RESET, false)
                            .setValue(RaidCrystalBlock.CYCLE_MODE, RaidCycleMode.NONE)
                            .setValue(RaidCrystalBlock.ACTIVE, true)
                            .setValue(RaidCrystalBlock.RAID_TIER, RaidTier.values()[tier - 1])
                            .setValue(RaidCrystalBlock.RAID_TYPE, type(found.get().getType())),
                    Block.UPDATE_ALL);
            if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) return;
            crystal.setRaidBoss(boss, level.getGameTime());
            c.getSource()
                    .sendSuccess(
                            () -> Component.literal(
                                    "[megaden] " + tier + " star " + name + " at " + pos.toShortString() + ", arena " + den(found.get())),
                            false);
        }, level.getServer());
        return 1;
    }

    private static ResourceLocation boss(String species, int stars) {
        return RaidDenPlus.id("mega/t" + stars + "/" + species.toLowerCase(Locale.ROOT));
    }

    private static int nearest(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        DenRecords records = DenRecords.get(level);
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        BlockPos now = null;
        BlockPos later = null;
        for (MapDens.Den den : records.dens()) {
            BlockPos pos = den.pos();
            if (records.placed(pos)) continue;
            if (den.type().equals(CARD)) {
                if (now == null || pos.distSqr(from) < now.distSqr(from)) now = pos;
            } else if (next(records, pos, true) && (later == null || pos.distSqr(from) < later.distSqr(from))) {
                later = pos;
            }
        }
        tell(c, "Nearest natural Mega den", now, "");
        long due = later == null ? 0 : records.due(later) - level.getGameTime();
        tell(c, "Nearest that turns Mega at its reset", later, due > 0 ? " in " + due / 20 + " s" : "");
        return now == null ? 0 : 1;
    }

    private static void tell(CommandContext<CommandSourceStack> c, String what, @Nullable BlockPos pos, String when) {
        Component line = Component
                .literal("[megaden] " + what + ": "
                        + (pos == null ? "none known here yet, explore a little" : pos.toShortString() + when + " (click to go)"))
                .withStyle(style -> pos == null ? style
                        : style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                "/tp " + pos.getX() + " " + (pos.getY() + 1) + " " + pos.getZ())));
        c.getSource().sendSuccess(() -> line, false);
    }
}

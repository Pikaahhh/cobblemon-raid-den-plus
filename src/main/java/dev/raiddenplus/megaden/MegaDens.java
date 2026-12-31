package dev.raiddenplus.megaden;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.ModBlocks;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.megafight.MegaArena;
import dev.raiddenplus.megafight.MegaForms;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.*;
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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

// Mega dens are Raid Dens' own crystals but with a boss that has MEGA as its raid_feature
public final class MegaDens {
    public static final String MAP_CARD = "mega";
    public static final String STONE_KEY = "raid_den_plus_mega_stone";
    public static final VoxelShape SHAPE = Shapes.block();
    private static final String FEATURE = "mega";
    private static final Pattern FORM = Pattern.compile("mega_evolution=(\\w+)");
    private static final int MEGA_CHANCE_ONE_IN = 2;
    private static final long POOL_REFRESH_MS = 5000;
    private static final double PLACE_REACH = 6;

    private enum Pick { MEGA, ALL }

    private static final ThreadLocal<Pick> CURRENT_PICK = new ThreadLocal<>();
    private static final Map<ResourceLocation, String> SPECIES_BY_BOSS = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> MISSING_DENS = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceLocation, String> FORM_BY_BOSS = new ConcurrentHashMap<>();
    private static volatile Set<ResourceLocation> bosses = Set.of();
    private static volatile BitSet megaIndices = new BitSet();
    private static volatile BitSet availableMegas = new BitSet();
    private static volatile long poolCheckedAt;
    private static volatile boolean poolHasUnsetMegas;

    public static void register() {
        MegaRaids.register();
        OldMegaDens.register();
        RedDistortions.register();
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            bosses = Set.of();
            megaIndices = new BitSet();
            availableMegas = new BitSet();
        });

        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("megaden")
                .then(Commands.literal("nearest").executes(MegaDens::tellNearestDens))
                .then(Commands.argument("species", StringArgumentType.word())
                        .suggests((context, builder) ->
                                SharedSuggestionProvider.suggest(MegaRaids.getMegaSpecies().stream()
                                        .map(species -> species.getResourceIdentifier().getPath()), builder))
                        .executes(context -> placeDen(context, 0))
                        .then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                                .executes(context -> placeDen(context, IntegerArgumentType.getInteger(context, "stars")))))));
    }

    public static boolean isMega(@Nullable ResourceLocation boss) {
        return boss != null && bosses.contains(boss);
    }

    public static boolean isMega(@Nullable RaidBoss boss) {
        return boss != null && isMega(boss.getId());
    }

    public static boolean isMega(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity den && isMega(den.getRaidBossLocation());
    }

    public interface Marked {
        @Nullable String raid_den_plus$stone();
    }

    // Empty if we don't have one for it and null if it's not a Mega
    public static @Nullable String getStoneOf(@Nullable ResourceLocation boss) {
        if (!isMega(boss)) return null;
        Species species = findSpecies(SPECIES_BY_BOSS.get(boss));
        ResourceLocation stone = null;
        if (species != null) stone = MegaRaids.findMegaStone(species, FORM_BY_BOSS.get(boss));
        return MegaStones.serialize(stone);
    }

    public static @Nullable String getStone(@Nullable BlockEntity crystal) {
        if (crystal instanceof Marked marked) return marked.raid_den_plus$stone();
        return null;
    }

    public static boolean showsStone(Marked crystal) {
        return crystal.raid_den_plus$stone() != null || isMega((BlockEntity) crystal);
    }

    public static boolean canBeMega(DenRecords records, BlockPos den) {
        if (MaxRaids.canHoldMaxDen(records, den) && !Boolean.FALSE.equals(records.hasRoomForMax(den))) return false;
        BlockPos pos = records.getFirstSpot(den);
        long hash = pos.getX() * 0xD6E8FEB86659FD93L ^ pos.getZ() * 0xA0761D6478BD642FL ^ pos.getY() * 0xE7037ED1A0B428DBL;
        hash ^= hash >>> 31;
        hash *= 0x94D049BB133111EBL;
        hash ^= hash >>> 29;
        return Math.floorMod(hash, MEGA_CHANCE_ONE_IN) == 0;
    }

    public static boolean isMegaNext(DenRecords records, BlockPos pos, boolean natural) {
        if (bosses.isEmpty()) return false;
        DenKind keptKind = records.getKeptKind(pos);
        if (keptKind != null) return keptKind == DenKind.MEGA;
        return canBeMega(records, pos) && !StandardDens.isStandardNext(records, pos, natural);
    }

    public static RaidType getCrystalType(@Nullable RaidType own) {
        if (own == null || own == RaidType.NONE || own == RaidType.STELLAR) return RaidType.NORMAL;
        return own;
    }

    public static @Nullable ResourceLocation getArena(RaidBoss boss) {
        List<ResourceLocation> own = getOwnArenas(boss);
        if (!own.isEmpty()) return own.getFirst();
        Species species = findSpecies(SPECIES_BY_BOSS.get(boss.getId()));
        if (species == null) return null;
        return MegaArena.forBoss(species).getDen();
    }

    public static List<ResourceLocation> getOwnArenas(RaidBoss boss) {
        List<ResourceLocation> arenas = new ArrayList<>();
        for (String name : boss.getDens()) {
            boolean isTag = name.startsWith("#");
            ResourceLocation id = null;
            if (!name.equals("#cobblemonraiddens:default")) id = ResourceLocation.tryParse(isTag ? name.substring(1) : name);
            if (id != null) arenas.addAll(isTag ? CustomRaidRegistries.RAID_DEN_REGISTRY.getStructures(id) : List.of(id));
        }

        arenas.removeIf(den -> {
            boolean missing = CustomRaidRegistries.RAID_DEN_REGISTRY.isNotValidStructure(den);
            if (missing && MISSING_DENS.add(den)) {
                RaidDenPlus.LOGGER.warn("{}: there's no den {}, or its structure doesn't say where people stand (raid_pois)",
                        boss.getId(), den);
            }
            return missing;
        });
        return arenas;
    }

    private static @Nullable Species findSpecies(@Nullable String name) {
        if (name == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(name.toLowerCase(Locale.ROOT));
        if (id == null) return null;
        if (name.contains(":")) return PokemonSpecies.getByIdentifier(id);
        return PokemonSpecies.getByName(id.getPath());
    }

    public static void onBossRead(RaidBoss boss) {
        if (!FEATURE.equalsIgnoreCase(boss.getFeature()) || boss.getReward() == null || boss.getReward().getSpecies() == null) return;
        SPECIES_BY_BOSS.put(boss.getId(), boss.getReward().getSpecies());
        Matcher form = FORM.matcher(boss.getBoss() == null ? "" : boss.getBoss().asString(" "));
        if (form.find()) FORM_BY_BOSS.put(boss.getId(), form.group());
        else FORM_BY_BOSS.remove(boss.getId());
    }

    static boolean hasBossFile(RaidRegistry loading, Registry<MegaGimmick> megas, Species species, String aspect, String baseForm) {
        for (Map.Entry<ResourceLocation, String> entry : SPECIES_BY_BOSS.entrySet()) {
            ResourceLocation id = entry.getKey();
            RaidBoss boss = loading.getLoading(id);
            if (boss == null || StandardDens.isLeftAlone(id) || findSpecies(entry.getValue()) != species) continue;
            String form;
            if (FORM_BY_BOSS.containsKey(id)) form = FORM_BY_BOSS.get(id);
            else form = MegaForms.getMegaAspect(species, megas);
            // form is null for Rayquaza because it has no stone
            if (!aspect.equals(form != null ? form : "mega_evolution=mega")) continue;
            // If the file doesn't say which form it is then MegaRaids.createBoss works it out
            if (baseForm.isEmpty() || List.of(boss.getReward().asString(" ").split(" ")).containsAll(List.of(baseForm.trim().split(" ")))
                    || baseForm.equals(MegaForms.getBaseForm(species, aspect, megas))) return true;
        }
        return false;
    }

    public static void onBossesRegistered() {
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        List<ResourceLocation> allBosses = registry.getAll();
        BitSet megas = registry.getBitSet(FEATURE);
        BitSet indices = new BitSet();
        Set<ResourceLocation> megaIds = new HashSet<>();
        for (int i = megas == null ? -1 : megas.nextSetBit(0); i >= 0 && i < allBosses.size(); i = megas.nextSetBit(i + 1)) {
            if (StandardDens.isStandard(allBosses.get(i))) continue;
            megaIds.add(allBosses.get(i));
            indices.set(i);
        }
        SPECIES_BY_BOSS.keySet().retainAll(megaIds);
        MISSING_DENS.clear();
        MegaStones.clear();
        bosses = megaIds;
        megaIndices = indices;
        poolCheckedAt = 0;
    }

    private static BitSet getAvailableMegas() {
        long now = System.currentTimeMillis();
        boolean unset = UnsetMegas.areEnabled();
        if (now - poolCheckedAt < POOL_REFRESH_MS && unset == poolHasUnsetMegas) return availableMegas;
        List<ResourceLocation> allBosses = CustomRaidRegistries.RAID_REGISTRY.getAll();
        BitSet available = new BitSet();
        BitSet indices = megaIndices;
        for (int i = indices.nextSetBit(0); i >= 0 && i < allBosses.size(); i = indices.nextSetBit(i + 1)) {
            Species species = findSpecies(SPECIES_BY_BOSS.get(allBosses.get(i)));
            if (species != null && species.getImplemented() && (unset || !UnsetMegas.isUnsetMega(allBosses.get(i)))) available.set(i);
        }
        availableMegas = available;
        poolHasUnsetMegas = unset;
        poolCheckedAt = now;
        return available;
    }

    private static RaidCycleMode getCycleMode(BlockState state) {
        RaidCycleMode mode = state.getValue(RaidCrystalBlock.CYCLE_MODE);
        return mode == RaidCycleMode.CONFIG ? CobblemonRaidDens.CONFIG.cycle_mode : mode;
    }

    public static void beforeBossPick(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        CURRENT_PICK.remove();
        if (!(level instanceof ServerLevel serverLevel) || StandardDens.isPickingStandard()) return;
        if (getCycleMode(state) == RaidCycleMode.BUCKET) CURRENT_PICK.set(Pick.ALL);
        else if (isMegaNext(DenRecords.get(serverLevel), pos, StandardDens.isNatural(state))) CURRENT_PICK.set(Pick.MEGA);
    }

    public static boolean replacesBoss(DenRecords records, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        return getCycleMode(state) != RaidCycleMode.BUCKET && crystal.canGenerateBoss(state)
                && isMegaNext(records, pos, StandardDens.isNatural(state));
    }

    public static void beforeWishPick(@Nullable BlockEntity crystal) {
        if (isMega(crystal)) CURRENT_PICK.set(Pick.MEGA);
        else CURRENT_PICK.remove();
    }

    public static void beforePreviewPick(DenRecords records, BlockPos pos) {
        if (isMegaNext(records, pos, !records.isPlacedByPlayer(pos))) CURRENT_PICK.set(Pick.MEGA);
        else CURRENT_PICK.remove();
    }

    public static void afterBossPick() { CURRENT_PICK.remove(); }
    public static boolean isPicking() { return CURRENT_PICK.get() != null; }

    public static BitSet filterBosses(BitSet matches) {
        if (megaIndices.isEmpty() || StandardDens.isPickingStandard()) return matches;
        BitSet megas = (BitSet) matches.clone();
        BitSet others = (BitSet) matches.clone();
        megas.and(getAvailableMegas());
        others.andNot(megaIndices);
        if (CURRENT_PICK.get() == Pick.ALL) megas.or(others);
        if (CURRENT_PICK.get() != null && !megas.isEmpty()) return megas;
        return others;
    }

    // Raid Dens saves the odds it worked out under this key and ours need their own
    public static @Nullable String getOddsKey(@Nullable String key) {
        if (key == null || CURRENT_PICK.get() == null || StandardDens.isPickingStandard()) return key;
        return key + "|" + CURRENT_PICK.get() + (UnsetMegas.areEnabled() ? "|unset" : "");
    }

    private static int placeDen(CommandContext<CommandSourceStack> context, int wantedStars) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "species");
        ServerPlayer player = context.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        List<Integer> availableStars = IntStream.rangeClosed(1, 7).filter(stars -> isMega(bossId(name, stars))).boxed().toList();
        int stars;
        if (wantedStars == 0 && !availableStars.isEmpty()) stars = availableStars.getLast();
        else stars = wantedStars;
        if (!availableStars.contains(stars)) {
            String reason = " has no Mega boss files";
            if (!availableStars.isEmpty()) reason = " has Mega boss files for " + availableStars + " stars only";
            context.getSource().sendFailure(Component.literal("[megaden] " + name + reason));
            return 0;
        }

        HitResult hit = player.pick(PLACE_REACH, 1f, false);
        BlockPos target;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            target = block.getBlockPos().relative(block.getDirection());
        } else {
            target = player.blockPosition();
        }

        BlockPos pos;
        if (level.getBlockState(target.below()).getBlock() instanceof RaidCrystalBlock) pos = target.below();
        else pos = target;
        ResourceLocation boss = bossId(name, stars);
        CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(boss).thenAcceptAsync(found -> {
            if (found.isEmpty()) {
                context.getSource().sendFailure(Component.literal("[megaden] couldn't read " + boss));
                return;
            }
            level.removeBlock(pos, false);
            level.setBlock(pos, ModBlocks.RAID_CRYSTAL_BLOCK.value().defaultBlockState().setValue(RaidCrystalBlock.IS_NATURAL, false)
                    .setValue(RaidCrystalBlock.CAN_RESET, false).setValue(RaidCrystalBlock.CYCLE_MODE, RaidCycleMode.NONE)
                    .setValue(RaidCrystalBlock.ACTIVE, true).setValue(RaidCrystalBlock.RAID_TIER, RaidTier.values()[stars - 1])
                    .setValue(RaidCrystalBlock.RAID_TYPE, getCrystalType(found.get().getType())), Block.UPDATE_ALL);
            if (!(level.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal)) return;
            crystal.setRaidBoss(boss, level.getGameTime());
            context.getSource().sendSuccess(() -> Component.literal("[megaden] " + stars + " star " + name + " at " + pos.toShortString()
                    + ", arena " + getArena(found.get())), false);
        }, level.getServer());
        return 1;
    }

    private static ResourceLocation bossId(String species, int stars) {
        return RaidDenPlus.id("mega/t" + stars + "/" + species.toLowerCase(Locale.ROOT));
    }

    private static int tellNearestDens(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        DenRecords records = DenRecords.get(level);
        BlockPos current = findNearestDen(context, records, den -> den.type().equals(MAP_CARD));
        BlockPos upcoming = findNearestDen(context, records, den -> !den.type().equals(MAP_CARD) && isMegaNext(records, den.pos(), true));
        long ticksLeft = upcoming == null ? 0 : records.getChangesAt(upcoming) - level.getGameTime();
        sendDenLine(context, "Nearest natural Mega den", current, "");
        sendDenLine(context, "Nearest that turns Mega at its reset", upcoming, ticksLeft > 0 ? " in " + ticksLeft / 20 + " s" : "");
        if (current == null) return 0;
        return 1;
    }

    private static @Nullable BlockPos findNearestDen(CommandContext<CommandSourceStack> context, DenRecords records,
            Predicate<MapDens.Den> wanted) {
        BlockPos from = BlockPos.containing(context.getSource().getPosition());
        return records.getDens().stream().filter(den -> !records.isPlacedByPlayer(den.pos()) && wanted.test(den)).map(MapDens.Den::pos)
                .min(Comparator.comparingDouble(from::distSqr)).orElse(null);
    }

    private static void sendDenLine(CommandContext<CommandSourceStack> context, String label, @Nullable BlockPos pos, String suffix) {
        MutableComponent line = Component.literal("[megaden] " + label + ": "
                + (pos == null ? "none known here yet, explore a little" : pos.toShortString() + suffix + " (click to go)"));
        if (pos != null) {
            line.withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                "/tp " + pos.getX() + " " + (pos.getY() + 1) + " " + pos.getZ())));
        }
        context.getSource().sendSuccess(() -> line, false);
    }
}

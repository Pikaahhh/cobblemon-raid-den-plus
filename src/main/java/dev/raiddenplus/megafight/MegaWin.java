package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.compat.SvRaidReturn;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.MegaStones;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MegaWin implements SvRaidWin.CustomWinScene {
    static final int CLEAR_TICKS = DefeatScene.toTicks(DefeatScene.BAR_GONE) + 3;

    static final int STEP_ASKED = 1;
    static final int STEP_BLACK = 2;
    static final int STEP_TAKEN = 3;
    static final int STEP_OVER = 4;

    private static final int COPY_EARLY_TICKS = 6;
    private static final int CHANGE_LATE_TICKS = 3;
    private static final int MAX_ASK_WAIT = 60;
    private static final int MAX_BLACK_WAIT = 80;
    private static final int WARM_INTERVAL = 200;
    private static final int MAX_OUTSIDE_WAIT = DefeatScene.toTicks(DefeatScene.STONE_HELD) + 400;
    private static final double WALL_MARGIN = 6.5;
    private static final double DEGREES_APART = 36;

    public record WinScenePacket(int bossId, Vec3 bossPos, Vec3 standPos) implements CustomPacketPayload {
        public static final Type<WinScenePacket> TYPE = new Type<>(RaidDenPlus.id("mega_defeat"));
        private static final StreamCodec<FriendlyByteBuf, Vec3> VEC = StreamCodec.of(FriendlyByteBuf::writeVec3, FriendlyByteBuf::readVec3);
        static final StreamCodec<FriendlyByteBuf, WinScenePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WinScenePacket::bossId,
                VEC, WinScenePacket::bossPos,
                VEC, WinScenePacket::standPos,
                WinScenePacket::new);

        @Override public Type<WinScenePacket> type() { return TYPE; }
    }

    public record Leave() implements CustomPacketPayload {
        public static final Type<Leave> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_leave"));

        @Override public Type<Leave> type() { return TYPE; }
    }

    public record OutsidePacket(@Nullable Vec3 denPos, String stone) implements CustomPacketPayload {
        public static final Type<OutsidePacket> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_outside"));
        static final StreamCodec<FriendlyByteBuf, OutsidePacket> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeNullable(p.denPos, FriendlyByteBuf::writeVec3);
            buf.writeUtf(p.stone);
        }, buf -> new OutsidePacket(buf.readNullable(FriendlyByteBuf::readVec3), buf.readUtf()));

        @Override public Type<OutsidePacket> type() { return TYPE; }
    }

    public record Step(int step) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_step"));

        @Override public Type<Step> type() { return TYPE; }
    }

    static void register() {
        Packets.registerToClient(WinScenePacket.TYPE, WinScenePacket.CODEC);
        Packets.registerToClient(Leave.TYPE, StreamCodec.unit(new Leave()));
        Packets.registerToClient(OutsidePacket.TYPE, OutsidePacket.CODEC);
        Packets.registerToServer(Step.TYPE, ByteBufCodecs.VAR_INT.map(Step::new, Step::step), (step, context) -> {
            if (SvRaidWin.getOutside(context.player().getUUID()) instanceof MegaWin win) win.onStep(context.player().getUUID(), step.step);
        });
    }

    private final MegaFight fight;
    private final Set<UUID> winners = new LinkedHashSet<>();
    private final Map<UUID, Integer> lastSteps = new HashMap<>();
    private final Map<UUID, Integer> leavingSince = new HashMap<>();
    private final Map<UUID, Integer> homeSince = new HashMap<>();
    private final Map<UUID, Vec3> standPositions = new HashMap<>();
    private @Nullable Vec3 bossPos;
    private String stone = "";
    private float yaw;
    private int ticks;

    MegaWin(MegaFight fight) { this.fight = fight; }

    boolean startScene() {
        for (ServerPlayer player : fight.getPlayers()) if (SvRaidWin.hasWin(player.getUUID())) winners.add(player.getUUID());
        if (winners.isEmpty()) return false;

        PokemonEntity boss = fight.boss.entity;
        bossPos = ArenaSpots.findGround(fight.level, fight.wallCentre, boss.getY());
        yaw = boss.getYRot();
        if (givesMegaStone()) {
            StringSpeciesFeature form = boss.getPokemon().getFeature("mega_evolution");
            stone = MegaStones.serialize(MegaRaids.findMegaStone(boss.getPokemon().getSpecies(),
                    form == null || form.getValue().equals("none") ? null : "mega_evolution=" + form.getValue()));
        }
        placeWinners();
        for (UUID winner : winners) {
            ServerPlayer player = getOnlinePlayer(winner);
            if (player == null) continue;
            BattleHold.lock(player);
            SvRaidReturn.preloadHome(player);
            Packets.send(player, new WinScenePacket(boss.getId(), bossPos, standPositions.get(winner)));
            if (!ServerPlayNetworking.canSend(player, WinScenePacket.TYPE)) lastSteps.put(winner, STEP_OVER);
        }
        return true;
    }

    private boolean givesMegaStone() {
        if (fight.bossFile.givesMegaStone() != null) return fight.bossFile.givesMegaStone();
        return RaidRules.raidsGiveMegaStones(fight.level.getServer());
    }

    private void placeWinners() {
        PartnerPlace.Size size = PartnerPlace.getSize(fight.boss.entity);
        double distance = Math.min(DefeatScene.getTrainerDistance(size.side(), size.height(), size.front()),
                Math.max(4, fight.wallRadius - WALL_MARGIN));
        ServerPlayer firstWinner = winners.stream().map(this::getOnlinePlayer).filter(Objects::nonNull).findFirst().orElse(null);
        Vec3 facing;
        if (firstWinner == null) facing = new Vec3(0, 0, 1);
        else facing = DefeatScene.toFacing(firstWinner.getX() - bossPos.x, firstWinner.getZ() - bossPos.z);
        int i = 0;
        for (UUID winner : winners) {
            double angle = Math.toRadians((i++ - (winners.size() - 1) / 2.0) * DEGREES_APART);
            double cos = Math.cos(angle), sin = Math.sin(angle);
            Vec3 pos = bossPos.add((facing.x * cos - facing.z * sin) * distance, 0, (facing.z * cos + facing.x * sin) * distance);
            standPositions.put(winner, ArenaSpots.findGround(fight.level, pos, bossPos.y));
        }
    }

    void tick() {
        if (bossPos == null) return;

        ticks++;
        for (UUID winner : winners) {
            ServerPlayer player = null;
            if (isWaiting(winner) && !homeSince.containsKey(winner)) player = getOnlinePlayer(winner);
            if (player == null || player.level() != fight.level || player.isDeadOrDying()) continue;
            Vec3 pos = standPositions.get(winner);
            if (ticks == DefeatScene.toTicks(DefeatScene.CHANGE) + CHANGE_LATE_TICKS) {
                player.teleportTo(fight.level, pos.x, pos.y, pos.z, Combatant.yawOf(bossPos.subtract(pos)), 0f);
            }
            if (ticks % WARM_INTERVAL == 0) SvRaidReturn.preloadHome(player);
        }

        PokemonEntity boss = fight.boss.entity;
        if (boss.isRemoved()) return;
        boss.moveTo(bossPos.x, bossPos.y, bossPos.z, yaw, 0f);
        boss.setYBodyRot(yaw);
        boss.setYHeadRot(yaw);
        boss.getEntityData().set(PokemonEntity.getMOVING(), false);
        boss.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.STAND);
    }

    private void onStep(UUID player, int step) {
        if (step == STEP_BLACK && !leavingSince.containsKey(player) || step >= STEP_TAKEN && !homeSince.containsKey(player)) return;
        if (step >= STEP_ASKED && step <= STEP_OVER) lastSteps.merge(player, step, Math::max);
    }

    boolean startCatching() {
        for (UUID winner : winners) {
            if (getOnlinePlayer(winner) instanceof ServerPlayer player && SvRaidWin.hasWin(winner)) SvRaidWin.beginWin(player);
        }
        return isWaiting();
    }

    boolean isWaiting(UUID player) {
        return winners.contains(player) && SvRaidWin.hasWin(player) && getOnlinePlayer(player) != null;
    }

    private boolean isWaiting() { return winners.stream().anyMatch(this::isWaiting); }
    void removeBoss() { if (!fight.boss.entity.isRemoved()) fight.boss.entity.discard(); }

    private @Nullable ServerPlayer getOnlinePlayer(UUID player) {
        return fight.level.getServer().getPlayerList().getPlayer(player);
    }

    private int getLastStep(ServerPlayer player) { return lastSteps.getOrDefault(player.getUUID(), 0); }
    @Override public String getTypeCard() { return MegaDens.MAP_CARD; }
    @Override public boolean isCopyDue() {
        return ticks >= DefeatScene.toTicks(DefeatScene.CHANGE) - COPY_EARLY_TICKS;
    }

    @Override public boolean isBossSwapDue() {
        return ticks >= DefeatScene.toTicks(DefeatScene.CHANGE) + CHANGE_LATE_TICKS;
    }

    @Override public int getFadeTicks() { return DefeatScene.toTicks(DefeatScene.BLACK_ENDS); }
    @Override public boolean isStoneDue(ServerPlayer player) { return getLastStep(player) >= STEP_TAKEN; }
    @Override public String getStone() { return stone; }
    @Override public Component getBossName() { return fight.bossName; }
    @Override public void sendHome(ServerPlayer player) {
        if (RaidUtils.isRaidDimension(player.level())) SvRaidWin.sendHome(player);
    }

    @Override
    public boolean isAskDue(ServerPlayer player) {
        return getLastStep(player) >= STEP_ASKED || ticks >= DefeatScene.toTicks(DefeatScene.ASKED) + MAX_ASK_WAIT;
    }

    @Override
    public boolean isHomeDue(ServerPlayer player) {
        return getLastStep(player) >= STEP_BLACK
                || ticks >= leavingSince.getOrDefault(player.getUUID(), ticks) + getFadeTicks() + MAX_BLACK_WAIT;
    }

    @Override
    public boolean areRewardsDue(ServerPlayer player) {
        return getLastStep(player) >= STEP_OVER || ticks >= homeSince.getOrDefault(player.getUUID(), ticks) + MAX_OUTSIDE_WAIT;
    }

    @Override
    public void startLeaving(ServerPlayer player) {
        leavingSince.put(player.getUUID(), ticks);
        SvRaidReturn.preloadHome(player);
        Packets.send(player, new Leave());
    }

    @Override
    public void onArrivedHome(ServerPlayer player) {
        homeSince.put(player.getUUID(), ticks);
        Packets.send(player, new OutsidePacket(SvRaidReturn.getCrystalPos(player), stone));
    }

    @Override public void onPlayerLeft(ServerPlayer player) {
        if (!player.hasDisconnected()) Packets.send(player, new WinScenePacket(-1, Vec3.ZERO, Vec3.ZERO));
    }
}

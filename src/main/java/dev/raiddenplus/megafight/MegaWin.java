package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.compat.SvRaidReturn;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.megaden.MegaDens;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What follows a den's fight once the boss is beaten. */
public final class MegaWin implements SvRaidWin.Outside {
    static final int CLEAR = DefeatScene.ticks(DefeatScene.BAR) + 3;
    private static final int EARLY = 6;
    private static final int LATE = 3;
    private static final int ASK_WAIT = 60;
    private static final int BLACK_WAIT = 80;
    private static final int OUTSIDE_WAIT = DefeatScene.ticks(DefeatScene.HELD) + 400;
    private static final double INSIDE = 6.5;
    private static final double APART = 36;
    private static final int WARM = 200;
    static final int IS_ASKED = 1;
    static final int IS_BLACK = 2;
    static final int IS_TAKEN = 3;
    static final int IS_OVER = 4;

    public record Scene(int boss, Vec3 at, Vec3 stand) implements CustomPacketPayload {
        public static final Type<Scene> TYPE = new Type<>(RaidDenPlus.id("mega_defeat"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Scene> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.boss);
            buf.writeVec3(p.at);
            buf.writeVec3(p.stand);
        }, buf -> new Scene(buf.readVarInt(), buf.readVec3(), buf.readVec3()));

        @Override
        public Type<Scene> type() {
            return TYPE;
        }
    }

    public record Leave() implements CustomPacketPayload {
        public static final Type<Leave> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_leave"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Leave> CODEC = StreamCodec.unit(new Leave());

        @Override
        public Type<Leave> type() {
            return TYPE;
        }
    }

    public record Outside(@Nullable Vec3 den, String stone) implements CustomPacketPayload {
        public static final Type<Outside> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_outside"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Outside> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeBoolean(p.den != null);
            if (p.den != null) buf.writeVec3(p.den);
            buf.writeUtf(p.stone);
        }, buf -> new Outside(buf.readBoolean() ? buf.readVec3() : null, buf.readUtf()));

        @Override
        public Type<Outside> type() {
            return TYPE;
        }
    }

    public record Step(int what) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(RaidDenPlus.id("mega_defeat_step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Step> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Step::what,
                Step::new);

        @Override
        public Type<Step> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Scene.TYPE, Scene.CODEC);
        PayloadTypeRegistry.playS2C().register(Leave.TYPE, Leave.CODEC);
        PayloadTypeRegistry.playS2C().register(Outside.TYPE, Outside.CODEC);
        PayloadTypeRegistry.playC2S().register(Step.TYPE, Step.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> {
            if (SvRaidWin.outside(context.player().getUUID()) instanceof MegaWin win) win.says(context.player().getUUID(), payload.what());
        });
    }

    private final MegaFight fight;
    private final Set<UUID> winners = new LinkedHashSet<>();
    private final Map<UUID, Integer> said = new HashMap<>();
    private final Map<UUID, Integer> leaving = new HashMap<>();
    private final Map<UUID, Integer> home = new HashMap<>();
    private final Map<UUID, Vec3> places = new HashMap<>();
    private @Nullable Vec3 middle;
    private @Nullable String stone;
    private float yaw;
    private int since;

    MegaWin(MegaFight fight) {
        this.fight = fight;
    }

    boolean won() {
        for (Fighter f : fight.fighters.values()) {
            ServerPlayer p = fight.player(f);
            if (p != null && SvRaidWin.going(p.getUUID())) winners.add(p.getUUID());
        }
        if (winners.isEmpty()) return false;
        PokemonEntity boss = fight.boss.entity;
        middle = MegaFight.ground(fight.level, fight.wallCentre, boss.getY());
        yaw = boss.getYRot();
        StringSpeciesFeature form = boss.getPokemon().getFeature("mega_evolution");
        ResourceLocation item = MegaRaids.stone(boss.getPokemon().getSpecies(),
                form == null || form.getValue().equals("none") ? null : "mega_evolution=" + form.getValue());
        stone = item == null ? null : item.toString();
        places();
        for (UUID each : winners) {
            ServerPlayer p = online(each);
            if (p == null) continue;
            BattleHold.lock(p);
            SvRaidReturn.warm(p);
            if (ServerPlayNetworking.canSend(p, Scene.TYPE)) {
                ServerPlayNetworking.send(p, new Scene(boss.getId(), middle, places.get(each)));
            } else {
                said.put(each, IS_OVER);
            }
        }
        return true;
    }

    private void places() {
        PokemonEntity boss = fight.boss.entity;
        PartnerPlace.Size size = PartnerPlace.size(boss);
        double far = Math.min(DefeatScene.stand(size.side(), size.high(), size.front()), Math.max(4, fight.wallRadius - INSIDE));
        ServerPlayer first = null;
        for (UUID each : winners) {
            if (first == null) first = online(each);
        }
        double[] side = first == null ? new double[]{0, 1} : DefeatScene.facing(first.getX() - middle.x, first.getZ() - middle.z);
        int i = 0;
        for (UUID each : winners) {
            double a = Math.toRadians((i++ - (winners.size() - 1) / 2.0) * APART);
            double c = Math.cos(a);
            double s = Math.sin(a);
            places.put(each, MegaFight.ground(fight.level,
                    middle.add((side[0] * c - side[1] * s) * far, 0, (side[1] * c + side[0] * s) * far), middle.y));
        }
    }

    private void stand(ServerPlayer p, Vec3 at) {
        p.teleportTo(fight.level, at.x, at.y, at.z, (float) (Mth.atan2(middle.z - at.z, middle.x - at.x) * Mth.RAD_TO_DEG) - 90f, 0f);
    }

    void tick() {
        if (middle == null) return;
        since++;
        for (UUID each : winners) {
            ServerPlayer p = waiting(each) && !home.containsKey(each) ? online(each) : null;
            if (p == null || p.level() != fight.level || p.isDeadOrDying()) continue;
            if (since == DefeatScene.ticks(DefeatScene.CHANGE) + LATE) stand(p, places.get(each));
            if (since % WARM == 0) SvRaidReturn.warm(p);
        }
        PokemonEntity boss = fight.boss.entity;
        if (boss.isRemoved()) return;
        boss.moveTo(middle.x, middle.y, middle.z, yaw, 0f);
        boss.setYBodyRot(yaw);
        boss.setYHeadRot(yaw);
        boss.getEntityData().set(PokemonEntity.getMOVING(), false);
        boss.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.STAND);
    }

    private void says(UUID player, int what) {
        if (what == IS_BLACK && !leaving.containsKey(player) || what >= IS_TAKEN && !home.containsKey(player)) return;
        if (what >= IS_ASKED && what <= IS_OVER) said.merge(player, what, Math::max);
    }

    boolean takes() {
        for (UUID each : winners) {
            ServerPlayer p = online(each);
            if (p != null && SvRaidWin.going(each)) SvRaidWin.begins(p);
        }
        return waiting();
    }

    boolean won(UUID player) {
        return winners.contains(player);
    }

    boolean waiting(UUID player) {
        return won(player) && SvRaidWin.going(player) && online(player) != null;
    }

    boolean waiting() {
        for (UUID each : winners) {
            if (waiting(each)) return true;
        }
        return false;
    }

    void over() {
        PokemonEntity boss = fight.boss.entity;
        if (!boss.isRemoved()) boss.discard();
    }

    private @Nullable ServerPlayer online(UUID player) {
        return fight.level.getServer().getPlayerList().getPlayer(player);
    }

    @Override
    public String card() {
        return MegaDens.CARD;
    }

    @Override
    public boolean copyDue() {
        return since >= DefeatScene.ticks(DefeatScene.CHANGE) - EARLY;
    }

    @Override
    public boolean changeDue() {
        return since >= DefeatScene.ticks(DefeatScene.CHANGE) + LATE;
    }

    @Override
    public boolean askDue(ServerPlayer player) {
        return said(player) >= IS_ASKED || since >= DefeatScene.ticks(DefeatScene.ASKED) + ASK_WAIT;
    }

    @Override
    public int fades() {
        return DefeatScene.ticks(DefeatScene.BLACK);
    }

    @Override
    public void leaves(ServerPlayer player) {
        leaving.put(player.getUUID(), since);
        SvRaidReturn.warm(player);
        if (said(player) < IS_OVER) ServerPlayNetworking.send(player, new Leave());
    }

    @Override
    public boolean homeDue(ServerPlayer player) {
        return said(player) >= IS_BLACK || since >= leaving.getOrDefault(player.getUUID(), since) + fades() + BLACK_WAIT;
    }

    @Override
    public void outside(ServerPlayer player) {
        home.put(player.getUUID(), since);
        if (said(player) >= IS_OVER) return;
        ServerPlayNetworking.send(player, new Outside(SvRaidReturn.den(player), stone() == null ? "" : stone()));
        RaidDenPlus.LOGGER.debug("{} is out by the den {} ticks after the last hit", player.getName().getString(), since);
    }

    @Override
    public boolean stoneDue(ServerPlayer player) {
        return said(player) >= IS_TAKEN;
    }

    @Override
    public boolean rewardsDue(ServerPlayer player) {
        return said(player) >= IS_OVER || since >= home.getOrDefault(player.getUUID(), since) + OUTSIDE_WAIT;
    }

    private int said(ServerPlayer player) {
        return said.getOrDefault(player.getUUID(), 0);
    }

    @Override
    public @Nullable String stone() {
        return stone;
    }

    @Override
    public Component boss() {
        return fight.bossName;
    }

    @Override
    public void home(ServerPlayer player) {
        if (RaidUtils.isRaidDimension(player.level())) SvRaidWin.home(player);
    }

    @Override
    public void left(ServerPlayer player) {
        if (!player.hasDisconnected() && ServerPlayNetworking.canSend(player, Scene.TYPE))
            ServerPlayNetworking.send(player, new Scene(-1, Vec3.ZERO, Vec3.ZERO));
    }
}

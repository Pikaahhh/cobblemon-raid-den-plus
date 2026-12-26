package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidBattle;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.DuelBattles;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidAllies;
import dev.raiddenplus.compat.SvRaidHud;
import dev.raiddenplus.compat.SvRaidIntro;
import dev.raiddenplus.compat.SvRaidTimer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A Mega raid fought as a regular battle. */
final class MegaDuel {
    private static final double LINE = 14;
    private static final int OUT_AFTER = 30;
    private static final int START_WAIT = 900;
    private static final int ALLIES_EVERY = 5;
    private static final int WATCHES = 70;
    private static final float TURN = 12;
    private static final int SEND_OUT = 95;

    record On(int boss, int people, boolean won) implements CustomPacketPayload {
        static final Type<On> TYPE = new Type<>(RaidDenPlus.id("mega_duel"));
        static final StreamCodec<RegistryFriendlyByteBuf, On> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, On::boss,
                ByteBufCodecs.VAR_INT, On::people, ByteBufCodecs.BOOL, On::won, On::new);

        @Override
        public Type<On> type() {
            return TYPE;
        }
    }

    record Bar(Component name, float hp, String status, Map<String, Integer> stages) implements CustomPacketPayload {
        static final Type<Bar> TYPE = new Type<>(RaidDenPlus.id("mega_duel_bar"));
        static final StreamCodec<RegistryFriendlyByteBuf, Bar> CODEC = StreamCodec.composite(ComponentSerialization.TRUSTED_STREAM_CODEC,
                Bar::name, ByteBufCodecs.FLOAT, Bar::hp, ByteBufCodecs.STRING_UTF8, Bar::status,
                ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Bar::stages, Bar::new);

        @Override
        public Type<Bar> type() {
            return TYPE;
        }
    }

    private final Map<UUID, Bar> bars = new HashMap<>();
    private final MegaFight fight;
    final RaidInstance raid;
    final MegaKnockouts knockouts;
    private final Map<UUID, Integer> idle = new HashMap<>();
    private int ticks, watchTill;
    private final Set<UUID> downed = new HashSet<>();
    private int cameBack = -SEND_OUT;
    private boolean closed;
    private Vec3 home;
    private @Nullable Entity watched;

    MegaDuel(MegaFight fight, RaidInstance raid) {
        this.fight = fight;
        this.raid = raid;
        knockouts = new MegaKnockouts(fight, raid);
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(On.TYPE, On.CODEC);
        PayloadTypeRegistry.playS2C().register(Bar.TYPE, Bar.CODEC);
        MegaKnockouts.register();
    }

    void start(List<ServerPlayer> players) {
        PokemonEntity boss = fight.boss.entity;
        boss.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), false);
        if (players.size() > 1) SvRaidAccess.scaleHealth(raid, (float) MegaFight.groupHp(players.size()));
        home = boss.position();
        Vec3 spot = home.subtract(Vec3.directionFromRotation(0, MegaArena.YAW).scale(LINE));
        int order = 0;
        for (ServerPlayer p : players) {
            BattleHeal.healNow(p);
            send(p, new On(boss.getId(), players.size(), false));
            SvRaidIntro.duel(p, boss, spot, order++, raid.session().getRaid());
        }
        RaidDenPlus.LOGGER.debug("Mega raid as a regular battle: {} player(s), {} HP", players.size(), (int) raid.getMaxHealth());
    }

    void tick() {
        ticks++;
        hold(fight.boss.entity);
        List<Fighter> in = new ArrayList<>(fight.fighters.values());
        for (Fighter f : in) {
            ServerPlayer p = fight.player(f);
            if (p == null || p.isDeadOrDying() || !MegaRaids.at(p)) {
                if (p != null) {
                    stop(p);
                    SvRaidAllies.away(p);
                }
                fight.leave(f, p);
                continue;
            }
            if (f.out) continue;
            PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(p);
            boolean down = battle == null && SvRaidTimer.reviving(p);
            if (down) downed.add(f.id);
            else if (battle != null && downed.remove(f.id)) cameBack = ticks;
            PokemonBattle shown = battle != null ? battle : down ? DuelBattles.live(raid).stream().findFirst().orElse(null) : null;
            if (shown != null) bar(p, shown);
            if (ticks % ALLIES_EVERY == 0) SvRaidAllies.sync(p, raid);
            if (battle != null || down) {
                idle.put(f.id, 0);
            } else if (raid.getCurrentHealth() > 0
                    && (idle.containsKey(f.id) ? idle.merge(f.id, 1, Integer::sum) > OUT_AFTER : ticks > START_WAIT)) {
                f.out = true;
            }
        }
        if (fight.fighters.isEmpty()) {
            fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        } else if (fight.fighters.values().stream().allMatch(f -> f.out)) {
            fight.end(Component.translatable("raid_den_plus.megafight.lost", fight.bossName), false);
        }
        if (fight.over) return;
        DuelBattles.countTurns(raid);
        knockouts.tick();
    }

    boolean sending() {
        return ticks - cameBack < SEND_OUT;
    }

    private void hold(PokemonEntity boss) {
        if (home == null || boss.isRemoved() || raid.getCurrentHealth() <= 0) return;
        boss.getNavigation().stop();
        if (boss.position().distanceToSqr(home) > 0.01) boss.moveTo(home.x, home.y, home.z, boss.getYRot(), 0);
        if (watched != null && (watched.isRemoved() || ticks > watchTill)) watched = null;
        float to = watched == null ? MegaArena.YAW + 180 : SvRaidIntro.faceYaw(home, watched.position());
        float yaw = boss.yBodyRot + Mth.clamp(Mth.wrapDegrees(to - boss.yBodyRot), -TURN, TURN);
        boss.setYRot(yaw);
        boss.setYHeadRot(yaw);
        boss.setYBodyRot(yaw);
    }

    void moved(@Nullable Entity user, @Nullable Entity target) {
        Entity other = user == fight.boss.entity ? target : user;
        if (other == null || other == fight.boss.entity) return;
        watched = other;
        watchTill = ticks + WATCHES;
    }

    void run(ServerPlayer p) {
        Fighter f = fight.fighters.get(p.getUUID());
        if (f == null) return;
        if (fight.fighters.size() == 1) {
            fight.end(Component.translatable("raid_den_plus.megafight.left"), false);
            return;
        }
        send(p, new On(-1, 0, false));
        SvRaidAllies.away(p);
        SvRaidIntro.letGo(p);
        stop(p);
        SvRaidAccess.takeOut(p);
        fight.leave(f, p);
    }

    private void bar(ServerPlayer p, PokemonBattle battle) {
        BattlePokemon foe = SvRaidHud.foe(battle);
        if (foe == null || !ServerPlayNetworking.canSend(p, Bar.TYPE)) return;
        var status = foe.getEffectedPokemon().getStatus();
        Bar now = new Bar(fight.bossTitle, Math.clamp(raid.getCurrentHealth() / Math.max(1f, raid.getMaxHealth()), 0f, 1f),
                status == null ? "" : status.getStatus().getShowdownName(), DuelBattles.stages(raid));
        if (!now.equals(bars.put(p.getUUID(), now))) ServerPlayNetworking.send(p, now);
    }

    void failed(ServerPlayer p) {
        Fighter f = fight.fighters.get(p.getUUID());
        if (f == null) return;
        p.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
        f.out = true;
    }

    void won() {
        if (fight.over) return;
        List<ServerPlayer> players = new ArrayList<>();
        for (Fighter f : fight.fighters.values()) {
            if (fight.player(f) != null) players.add(fight.player(f));
        }
        close(players, true);
        fight.boss.hp = 0;
        fight.boss.entity.getPokemon().heal();
        fight.win();
    }

    void close(List<ServerPlayer> players, boolean won) {
        if (closed) return;
        closed = true;
        for (ServerPlayer p : players) {
            send(p, new On(-1, 0, won));
            SvRaidAllies.away(p);
            SvRaidIntro.letGo(p);
            stop(p);
        }
    }

    private void stop(ServerPlayer p) {
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(p);
        if (battle != null) {
            raid.getBattles().remove(battle);
            ((IRaidBattle) battle).crd_setRaidSession(null);
            if (!battle.getEnded()) battle.stop();
        }
        for (Pokemon each : Cobblemon.INSTANCE.getStorage().getParty(p)) {
            if (each != null && each.getEntity() != null) each.recall();
        }
    }

    private static void send(ServerPlayer p, On word) {
        if (ServerPlayNetworking.canSend(p, On.TYPE)) ServerPlayNetworking.send(p, word);
    }
}

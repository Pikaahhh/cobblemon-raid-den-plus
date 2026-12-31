package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.megaden.UnsetMegas;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MegaEntrance {
    static final int OPEN = 0;
    static final int BEGIN = 1;
    static final int CANCEL = 2;
    private static final int READY_TIMEOUT_TICKS = 200;
    private static final float PLAIN_FORM_SCALE = 0.5f;

    record EntrancePacket(int kind, int bossId, int plainFormId, float yaw, int startTick, Component name) implements CustomPacketPayload {
        static final Type<EntrancePacket> TYPE = new Type<>(RaidDenPlus.id("mega_entrance"));
        static final StreamCodec<RegistryFriendlyByteBuf, EntrancePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE.map(Byte::intValue, Integer::byteValue), EntrancePacket::kind,
                ByteBufCodecs.VAR_INT, EntrancePacket::bossId,
                ByteBufCodecs.VAR_INT, EntrancePacket::plainFormId,
                ByteBufCodecs.FLOAT, EntrancePacket::yaw,
                ByteBufCodecs.VAR_INT, EntrancePacket::startTick,
                ComponentSerialization.TRUSTED_STREAM_CODEC, EntrancePacket::name,
                EntrancePacket::new);

        @Override public Type<EntrancePacket> type() { return TYPE; }
    }

    // Nothing uses the size anymore but other versions of the mod still expect it in the packet
    record Ready(float height, float width) implements CustomPacketPayload {
        static final Type<Ready> TYPE = new Type<>(RaidDenPlus.id("mega_entrance_ready"));
        static final StreamCodec<ByteBuf, Ready> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Ready::height,
                ByteBufCodecs.FLOAT, Ready::width,
                Ready::new);

        @Override public Type<Ready> type() { return TYPE; }
    }

    private static final Map<UUID, Long> HELD_UNTIL = new HashMap<>();
    private static long currentTick;

    private final MegaFight fight;
    private final PokemonEntity plainForm;
    private final Map<UUID, Vec3> startPositions = new HashMap<>();
    private final Set<UUID> readyPlayers = new HashSet<>();
    private final Component bossName;
    private int ticksWaited;
    private int sceneTicks = -1;

    private MegaEntrance(MegaFight fight, PokemonEntity plainForm, Component bossName) {
        this.fight = fight;
        this.plainForm = plainForm;
        this.bossName = bossName;
    }

    static void register() {
        Packets.registerToClient(EntrancePacket.TYPE, EntrancePacket.CODEC);
        Packets.registerToServer(Ready.TYPE, Ready.CODEC, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> {
                MegaFight fight = MegaFights.BY_PLAYER.get(player.getUUID());
                if (fight != null && fight.entrance != null) fight.entrance.onReady(player);
            });
        });
        ServerTickEvents.START_SERVER_TICK.register(MegaEntrance::serverTick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player)
                || !HELD_UNTIL.containsKey(player.getUUID()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HELD_UNTIL.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> HELD_UNTIL.clear());
    }

    private static void serverTick(MinecraftServer server) {
        currentTick++;
        for (Map.Entry<UUID, Long> entry : List.copyOf(HELD_UNTIL.entrySet())) {
            if (currentTick < entry.getValue()) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) release(player);
            HELD_UNTIL.remove(entry.getKey());
        }
    }

    private static void holdInPlace(ServerPlayer player, int ticks) {
        BattleHold.lock(player);
        HELD_UNTIL.put(player.getUUID(), currentTick + ticks);
    }

    static void release(ServerPlayer player) {
        if (HELD_UNTIL.remove(player.getUUID()) != null) BattleHold.unlock(player);
    }

    private static void discard(PokemonEntity entity) {
        if (!entity.isRemoved()) entity.discard();
        MegaFights.LIVE_ENTITIES.remove(entity.getUUID());
    }

    static Component getBossName(Species species, @Nullable String aspect) {
        String formSuffix = "";
        if (aspect != null && aspect.matches(".*_[xyz]")) formSuffix = aspect.substring(aspect.length() - 2);
        return Component.translatable("raid_den_plus.megafight.boss" + formSuffix, species.getTranslatedName());
    }

    private static @Nullable PokemonEntity spawnPlainForm(ServerLevel level, Species species, Pokemon bossPokemon, float scale, Vec3 pos,
            float yaw) {
        Pokemon pokemon;
        try {
            pokemon = PokemonProperties.Companion.parse(species.getResourceIdentifier().getPath() + " level=" + bossPokemon.getLevel()
                    + " uncatchable=yes").create();
            if (UnsetMegas.isMarked(bossPokemon)) {
                PokemonProperties.Companion.parse(UnsetMegas.getBaseForm(bossPokemon).trim()).apply(pokemon);
            }
            pokemon.setShiny(bossPokemon.getShiny());
            pokemon.setGender(bossPokemon.getGender());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega entrance: couldn't make {}'s plain form", species.getName(), e);
            return null;
        }

        pokemon.setScaleModifier(pokemon.getScaleModifier() * scale);
        PokemonEntity entity = new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON);
        entity.refreshDimensions();
        entity.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setNoAi(true);
        entity.setInvulnerable(true);
        entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
        entity.addTag(MegaFight.FIGHT_TAG);
        MegaFights.LIVE_ENTITIES.add(entity.getUUID());
        if (level.addFreshEntity(entity)) return entity;
        MegaFights.LIVE_ENTITIES.remove(entity.getUUID());
        return null;
    }

    static @Nullable MegaEntrance open(MegaFight fight, Species species, @Nullable String aspect, float scale, List<ServerPlayer> players) {
        if (aspect == null) return null;

        PokemonEntity boss = fight.boss.entity;
        PokemonEntity plainForm = spawnPlainForm(fight.level, species, fight.boss.pokemon, Math.max(1, scale * PLAIN_FORM_SCALE),
                boss.position(), boss.getYRot());
        if (plainForm == null) return null;
        MegaEntrance entrance = new MegaEntrance(fight, plainForm, getBossName(species, aspect));
        try {
            for (ServerPlayer player : players) {
                entrance.startPositions.put(player.getUUID(), player.position());
                holdInPlace(player, READY_TIMEOUT_TICKS + EntranceScene.TICKS_UNTIL_FIGHT + 100);
                if (ServerPlayNetworking.canSend(player, EntrancePacket.TYPE)) entrance.sendScene(player, OPEN, 0);
                else entrance.readyPlayers.add(player.getUUID());
            }
        } catch (RuntimeException e) {
            entrance.close(players, true);
            throw e;
        }
        return entrance;
    }

    private void sendScene(ServerPlayer player, int kind, int startTick) {
        PokemonEntity boss = fight.boss.entity;
        Packets.send(player, new EntrancePacket(kind, boss.getId(), plainForm.getId(), boss.getYRot(), startTick, bossName));
    }

    private void onReady(ServerPlayer player) {
        if (readyPlayers.add(player.getUUID()) && sceneTicks >= 0) sendScene(player, BEGIN, sceneTicks);
    }

    boolean tick(List<ServerPlayer> players) {
        if (sceneTicks < 0) {
            boolean allReady = players.stream().allMatch(player -> readyPlayers.contains(player.getUUID()));
            if (!allReady && ++ticksWaited < READY_TIMEOUT_TICKS) return false;
            sceneTicks = 0;
            for (ServerPlayer player : players) if (readyPlayers.contains(player.getUUID())) sendScene(player, BEGIN, 0);
            return false;
        }
        sceneTicks++;
        if (sceneTicks == EntranceScene.ticks(EntranceScene.BREAK) + 10) discard(plainForm);
        if (sceneTicks == EntranceScene.ticks(EntranceScene.ROAR - 2)) fight.showRoar();
        return sceneTicks >= EntranceScene.TICKS_UNTIL_FIGHT;
    }

    void removePlayer(UUID id, @Nullable ServerPlayer player) {
        readyPlayers.remove(id);
        startPositions.remove(id);
        HELD_UNTIL.remove(id);
        if (player == null) return;
        BattleHold.unlock(player);
        sendScene(player, CANCEL, 0);
    }

    void close(List<ServerPlayer> players, boolean failed) {
        discard(plainForm);
        for (ServerPlayer player : players) {
            Vec3 startPos = startPositions.get(player.getUUID());
            if (failed && startPos != null) {
                player.teleportTo(fight.level, startPos.x, startPos.y, startPos.z, Mth.wrapDegrees(fight.boss.entity.getYRot() + 180), 0f);
            }
        }
        for (ServerPlayer player : players) {
            release(player);
            if (failed) sendScene(player, CANCEL, 0);
        }
    }
}

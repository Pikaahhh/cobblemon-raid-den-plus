package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server side of the scene before a Mega den's fight. */
public final class MegaEntrance {
    static final int WAIT = 200;
    private static final float PLAIN = 0.5f;

    static final int OPEN = 0;
    static final int BEGIN = 1;
    static final int OFF = 2;

    public record Scene(int kind, int boss, int plain, float yaw, int ticks, Component name) implements CustomPacketPayload {
        public static final Type<Scene> TYPE = new Type<>(RaidDenPlus.id("mega_entrance"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Scene> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.kind);
            buf.writeVarInt(p.boss);
            buf.writeVarInt(p.plain);
            buf.writeFloat(p.yaw);
            buf.writeVarInt(p.ticks);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.name);
        }, buf -> new Scene(buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf)));

        @Override
        public Type<Scene> type() {
            return TYPE;
        }
    }

    public record Ready(float high, float wide) implements CustomPacketPayload {
        public static final Type<Ready> TYPE = new Type<>(RaidDenPlus.id("mega_entrance_ready"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ready> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeFloat(p.high);
            buf.writeFloat(p.wide);
        }, buf -> new Ready(buf.readFloat(), buf.readFloat()));

        @Override
        public Type<Ready> type() {
            return TYPE;
        }
    }

    private static final Map<UUID, Long> HELD = new HashMap<>();
    private static long now;

    private final MegaFight fight;
    private final PokemonEntity plain;
    private final Vec3 facing;
    private final Map<UUID, Vec3> spots = new HashMap<>();
    private final Set<UUID> ready = new HashSet<>();
    private final Component name;
    private double high, wide;
    private int waited;
    private int ticks = -1;

    private MegaEntrance(MegaFight fight, PokemonEntity plain, Component name) {
        this.fight = fight;
        this.plain = plain;
        this.name = name;
        facing = Vec3.directionFromRotation(0, fight.boss.entity.getYRot());
        high = fight.boss.entity.getBbHeight();
        wide = fight.boss.entity.getBbWidth();
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Scene.TYPE, Scene.CODEC);
        PayloadTypeRegistry.playC2S().register(Ready.TYPE, Ready.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ready.TYPE, (payload, context) -> {
            ServerPlayer from = context.player();
            context.server().execute(() -> {
                MegaFight fight = MegaFights.BY_PLAYER.get(from.getUUID());
                if (fight != null && fight.entrance != null) fight.entrance.ready(from, payload);
            });
        });
        ServerTickEvents.START_SERVER_TICK.register(MegaEntrance::serverTick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p)
                || !HELD.containsKey(p.getUUID()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HELD.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HELD.clear();
        });
    }

    private static void serverTick(MinecraftServer server) {
        now++;
        if (!HELD.isEmpty()) {
            for (Map.Entry<UUID, Long> e : List.copyOf(HELD.entrySet())) {
                if (now >= e.getValue()) {
                    ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                    if (p != null) release(p);
                    HELD.remove(e.getKey());
                }
            }
        }
    }

    private static void hold(ServerPlayer p, int ticks) {
        BattleHold.lock(p);
        HELD.put(p.getUUID(), now + ticks);
    }

    static void release(ServerPlayer p) {
        if (HELD.remove(p.getUUID()) != null) BattleHold.unlock(p);
    }

    private static void discard(PokemonEntity e) {
        if (!e.isRemoved()) e.discard();
        MegaFights.LIVE.remove(e.getUUID());
    }

    private static void send(ServerPlayer p, Scene scene) {
        if (ServerPlayNetworking.canSend(p, Scene.TYPE)) ServerPlayNetworking.send(p, scene);
    }

    static Component name(Species species, @Nullable String aspect) {
        boolean lettered = aspect != null && (aspect.endsWith("_x") || aspect.endsWith("_y") || aspect.endsWith("_z"));
        String end = lettered ? aspect.substring(aspect.length() - 2) : "";
        return Component.translatable("raid_den_plus.megafight.boss" + end, species.getTranslatedName());
    }

    private static @Nullable PokemonEntity stand(ServerLevel level, Species species, Pokemon like, float scale, Vec3 at, float yaw) {
        Pokemon pokemon;
        try {
            pokemon = PokemonProperties.Companion
                    .parse(species.getResourceIdentifier().getPath() + " level=" + like.getLevel() + " uncatchable=yes")
                    .create();
            pokemon.setShiny(like.getShiny());
            pokemon.setGender(like.getGender());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega entrance: couldn't make {}'s plain form", species.getName(), e);
            return null;
        }
        pokemon.setScaleModifier(pokemon.getScaleModifier() * scale);
        PokemonEntity entity = new PokemonEntity(level, pokemon, CobblemonEntities.POKEMON);
        entity.refreshDimensions();
        entity.moveTo(at.x, at.y, at.z, yaw, 0f);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
        entity.setNoAi(true);
        entity.setInvulnerable(true);
        entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
        entity.addTag(MegaFight.TAG);
        MegaFights.LIVE.add(entity.getUUID());
        if (level.addFreshEntity(entity)) return entity;
        MegaFights.LIVE.remove(entity.getUUID());
        return null;
    }

    static @Nullable MegaEntrance open(MegaFight fight, Species species, @Nullable String aspect, float scale, List<ServerPlayer> players) {
        if (aspect == null) return null;
        PokemonEntity boss = fight.boss.entity;
        PokemonEntity plain = stand(fight.level, species, fight.boss.pokemon, Math.max(1, scale * PLAIN), boss.position(), boss.getYRot());
        if (plain == null) return null;
        MegaEntrance entrance = new MegaEntrance(fight, plain, name(species, aspect));
        try {
            for (ServerPlayer p : players) {
                entrance.spots.put(p.getUUID(), p.position());
                hold(p, WAIT + EntranceScene.TICKS + 100);
                if (ServerPlayNetworking.canSend(p, Scene.TYPE)) {
                    entrance.tell(p, OPEN, 0);
                } else {
                    entrance.ready.add(p.getUUID());
                }
            }
        } catch (RuntimeException e) {
            entrance.close(players, true);
            throw e;
        }
        return entrance;
    }

    private void tell(ServerPlayer p, int kind, int in) {
        send(p, new Scene(kind, fight.boss.entity.getId(), plain.getId(), fight.boss.entity.getYRot(), in, name));
    }

    private void ready(ServerPlayer p, Ready size) {
        if (!ready.add(p.getUUID())) return;
        if (Float.isFinite(size.high) && Float.isFinite(size.wide)) {
            double least = fight.boss.entity.getBbHeight();
            high = Math.max(high, Mth.clamp(size.high, least, least * 3));
            wide = Math.max(wide, Mth.clamp(size.wide, 0, least * 4));
        }
        if (ticks >= 0) tell(p, BEGIN, ticks);
    }

    boolean tick(List<ServerPlayer> players) {
        if (ticks < 0) {
            boolean all = true;
            for (ServerPlayer p : players) {
                all &= ready.contains(p.getUUID());
            }
            if (!all && ++waited < WAIT) return false;
            ticks = 0;
            for (ServerPlayer p : players) {
                if (ready.contains(p.getUUID())) tell(p, BEGIN, 0);
            }
            RaidDenPlus.LOGGER.debug("Mega entrance: {} begins after {} ticks of loading{}", name.getString(), waited,
                    all ? "" : ", not everyone has loaded");
            return false;
        }
        ticks++;
        if (ticks == EntranceScene.ticks(EntranceScene.BREAK) + 10) discard(plain);
        if (ticks == EntranceScene.ticks(EntranceScene.ROAR - 2)) fight.roar();
        return ticks >= EntranceScene.TICKS;
    }

    private void back(List<ServerPlayer> players) {
        for (ServerPlayer p : players) {
            Vec3 spot = spots.get(p.getUUID());
            if (spot != null) move(p, spot);
        }
    }

    private void move(ServerPlayer p, Vec3 at) {
        p.teleportTo(fight.level, at.x, at.y, at.z, Mth.wrapDegrees(fight.boss.entity.getYRot() + 180), 0f);
    }

    void leave(UUID id, @Nullable ServerPlayer p) {
        ready.remove(id);
        spots.remove(id);
        HELD.remove(id);
        if (p == null) return;
        BattleHold.unlock(p);
        tell(p, OFF, 0);
    }

    void close(List<ServerPlayer> players, boolean failed) {
        discard(plain);
        if (failed) back(players);
        for (ServerPlayer p : players) {
            release(p);
            if (failed) tell(p, OFF, 0);
        }
    }
}

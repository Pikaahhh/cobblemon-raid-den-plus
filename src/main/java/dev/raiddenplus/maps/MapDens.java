package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.compat.SvRaidBossTypes;
import dev.raiddenplus.compat.SvRaidCycle;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Raid dens on the maps. Cobblemon Raid Dens keeps no list of its dens: a den is its raid crystal block, placed by a worldgen feature
 * in about 1 in 256 chunks. So Fabric's block entity load event, which fires once per block entity as its chunk loads, queues any
 * crystal it meets, and once a second the queue goes into DenRecords (saved per dimension). The same pass re-reads every recorded
 * den whose chunk is in memory from its block state alone (getChunkNow, which never loads one), picks up a new tier, type or active
 * flag and drops a den whose crystal has gone. Dens in unloaded chunks keep what was last read.
 * <p>
 * A den counts as discovered for a player once its chunk is inside their render distance. The maps show what a den will be when a
 * player gets there: its next boss is picked as it falls due, even in an unloaded chunk (compat.SvRaidCycle). Its hover card
 * (DenCard) is filled while it is far off from what the server keeps (DenRecords.fill): the boss picked for it, the boss it had when
 * last read loaded and its next change, and for a den saved without a boss, a boss picked early on its own
 * clock (compat.SvRaidCycle.early). Each player is sent their own discovered dens, only when that list changed, so the rest never
 * leave the server. The client draws them through DenIcons. Display only, no travel. The den's tier, type and active flag are its
 * crystal's block state (Raid Dens' RaidCrystalBlock properties); the boss's types come through compat.SvRaidBossTypes.
 */
public final class MapDens {
    private static final int SYNC_EVERY = 20;
    private static final Queue<Found> FOUND = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, List<Den>> SENT = new HashMap<>();
    private static boolean changed;

    private record Found(ServerLevel level, BlockPos pos, BlockState state, BlockEntity crystal) {}

    /** A den as the maps show it. bossTypes: its boss's own types, Cobblemon's names in order (compat.SvRaidBossTypes), shown for a
     *  Max den (DenIcons.tooltip); empty when not known. max: whether it shows as a Max den, decided by the server so the client never
     *  works it out: an active den by its crystal (stellar), one that's out by what it will be at its next boss
     *  (compat.MaxRaids.planned: a Power Spot's den, or a Max place with the 3 x 3 round it free). The map icon and the den's look in
     *  the world both go by it (DenIcons.isMax, compat.MaxDenSpot).
     *  <p>
     *  For the den's hover card (DenCard): boss and bossAspects, its boss's species id and aspects for the silhouette ("" and none
     *  when not known, compat.SvRaidBossTypes.Shape); changes, the game time its boss next changes, or it comes back if it's out, so
     *  the client counts "New Boss In" / "Back In" down without a resend (0 when not known; compat.SvRaidCycle.changesAt,
     *  DenRecords.due). Every field after active is optional in the save, with those defaults. */
    public record Den(ResourceLocation dimension, BlockPos pos, int stars, String type, boolean active, List<String> bossTypes, boolean max,
                      String boss, List<String> bossAspects, long changes) {
        public static final Codec<Den> CODEC = RecordCodecBuilder.create(den -> den.group(
                ResourceLocation.CODEC.fieldOf("dimension").forGetter(Den::dimension), BlockPos.CODEC.fieldOf("pos").forGetter(Den::pos),
                Codec.INT.fieldOf("stars").forGetter(Den::stars), Codec.STRING.fieldOf("type").forGetter(Den::type),
                Codec.BOOL.fieldOf("active").forGetter(Den::active),
                Codec.STRING.listOf().optionalFieldOf("boss_types", List.of()).forGetter(Den::bossTypes),
                Codec.BOOL.optionalFieldOf("max", false).forGetter(Den::max),
                Codec.STRING.optionalFieldOf("boss", "").forGetter(Den::boss),
                Codec.STRING.listOf().optionalFieldOf("boss_aspects", List.of()).forGetter(Den::bossAspects),
                Codec.LONG.optionalFieldOf("changes", 0L).forGetter(Den::changes)).apply(den, Den::new));
        /** Written out by hand because StreamCodec.composite takes at most six fields; same order as CODEC. */
        public static final StreamCodec<RegistryFriendlyByteBuf, Den> STREAM_CODEC = StreamCodec.of((buf, den) -> {
            ResourceLocation.STREAM_CODEC.encode(buf, den.dimension());
            BlockPos.STREAM_CODEC.encode(buf, den.pos());
            ByteBufCodecs.VAR_INT.encode(buf, den.stars());
            ByteBufCodecs.STRING_UTF8.encode(buf, den.type());
            ByteBufCodecs.BOOL.encode(buf, den.active());
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buf, den.bossTypes());
            ByteBufCodecs.BOOL.encode(buf, den.max());
            ByteBufCodecs.STRING_UTF8.encode(buf, den.boss());
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buf, den.bossAspects());
            ByteBufCodecs.VAR_LONG.encode(buf, den.changes());
        }, buf -> new Den(ResourceLocation.STREAM_CODEC.decode(buf), BlockPos.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buf),
                ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buf),
                ByteBufCodecs.VAR_LONG.decode(buf)));

        public Den {
            bossTypes = List.copyOf(bossTypes);
            boss = boss == null ? "" : boss;
            bossAspects = List.copyOf(bossAspects);
        }

        public boolean in(ResourceKey<Level> shown) {
            return shown != null && dimension.equals(shown.location());
        }
    }

    public record Dens(List<Den> dens) implements CustomPacketPayload {
        public static final Type<Dens> TYPE = new Type<>(RaidDenPlus.id("map_dens"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Dens> CODEC =
                StreamCodec.composite(Den.STREAM_CODEC.apply(ByteBufCodecs.list()), Dens::dens, Dens::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private MapDens() {}

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Dens.TYPE, Dens.CODEC);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(MapDens::loaded);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            FOUND.clear();
            SENT.clear();
            changed = false;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % SYNC_EVERY == 0) sync(server);
        });
    }

    private static void loaded(BlockEntity entity, ServerLevel level) {
        if (crystal(entity.getBlockState())) FOUND.add(new Found(level, entity.getBlockPos().immutable(), entity.getBlockState(), entity));
    }

    private static boolean crystal(BlockState state) {
        return state.getBlock() instanceof RaidCrystalBlock;
    }

    private static void sync(MinecraftServer server) {
        for (Found found = FOUND.poll(); found != null; found = FOUND.poll()) {
            record(DenRecords.get(found.level()), den(found.level(), found.pos(), found.state(), found.crystal()));
        }
        for (ServerLevel level : server.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            for (Den den : List.copyOf(records.dens())) {
                if (refresh(level, records, den)) discover(level, records, den);
            }
        }
        boolean rebuild = changed;
        changed = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (!ServerPlayNetworking.canSend(player, Dens.TYPE) || (!rebuild && SENT.containsKey(id))) continue;
            List<Den> dens = new ArrayList<>();
            for (ServerLevel level : server.getAllLevels()) DenRecords.get(level).collect(id, dens);
            if (dens.equals(SENT.get(id))) continue;
            SENT.put(id, dens);
            ServerPlayNetworking.send(player, new Dens(dens));
        }
    }

    private static void record(DenRecords records, Den den) {
        if (!records.put(den)) return;
        changed = true;
        RaidDenPlus.LOGGER.debug("Recorded raid den {}", den);
    }

    private static boolean refresh(ServerLevel level, DenRecords records, Den den) {
        BlockPos pos = den.pos();
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null) {
            // what it will be once due, a boss for one the maps never had one for, then what is known put on its card; never loads
            // the chunk
            boolean news = SvRaidCycle.unloaded(level, records, pos, den.stars(), den.type());
            news |= SvRaidCycle.early(level, records, pos, den);
            news |= records.fill(pos);
            if (news) changed = true;
            return true;
        }
        if (crystal(chunk.getBlockState(pos))) SvRaidCycle.loaded(level, records, pos, chunk.getBlockEntity(pos), chunk.getBlockState(pos));
        BlockState state = chunk.getBlockState(pos);
        if (crystal(state)) {
            records.boss(pos, SvRaidBossTypes.id(chunk.getBlockEntity(pos)));   // for its card while far off
            record(records, den(level, pos, state, chunk.getBlockEntity(pos)));
            beaten(level, records, chunk.getBlockEntity(pos), pos);
            return true;
        }
        records.drop(pos);
        changed = true;
        RaidDenPlus.LOGGER.debug("Dropped raid den {}, its crystal has gone", den);
        return false;
    }

    /** A den a player has beaten is drawn inactive on their own maps until its boss changes, as its crystal already is for them
     *  (compat.SvRaidHud). */
    private static void beaten(ServerLevel level, DenRecords records, BlockEntity crystal, BlockPos pos) {
        if (crystal == null) return;
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            boolean now = SvRaidAccess.cleared(player, crystal);
            if (!records.beat(player.getUUID(), pos, now)) continue;
            changed = true;
            RaidDenPlus.LOGGER.debug("{} {} the raid den at {}", player.getName().getString(), now ? "has beaten" : "can battle again", pos);
        }
    }

    private static void discover(ServerLevel level, DenRecords records, Den den) {
        for (ServerPlayer player : level.players()) {
            int x = SectionPos.blockToSectionCoord(den.pos().getX()), z = SectionPos.blockToSectionCoord(den.pos().getZ());
            if (!player.getChunkTrackingView().contains(x, z) || !records.see(player.getUUID(), den.pos())) continue;
            changed = true;
            RaidDenPlus.LOGGER.debug("{} discovered raid den {}", player.getName().getString(), den);
        }
    }

    /** The den from its crystal's block state, with its boss's types, species and aspects from the block entity
     *  (compat.SvRaidBossTypes) and when it next changes (compat.SvRaidCycle.changesAt); Max (Den.max) by its crystal while active, by
     *  its next boss while out. */
    private static Den den(ServerLevel level, BlockPos pos, BlockState state, BlockEntity crystal) {
        RaidType raidType = state.getValue(RaidCrystalBlock.RAID_TYPE);
        String type = raidType.getSerializedName();
        boolean active = state.getValue(RaidCrystalBlock.ACTIVE) && raidType != RaidType.NONE;
        boolean planned = MaxRaids.planned(level, pos, state);   // asked of active ones too: a Max place's room decided early
        SvRaidBossTypes.Shape shape = SvRaidBossTypes.shape(crystal);
        return new Den(level.dimension().location(), pos, state.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1, type, active,
                SvRaidBossTypes.of(crystal), active ? type.equals(MaxRaids.STELLAR) : planned,
                shape.species(), shape.aspects(), SvRaidCycle.changesAt(level, crystal, state));
    }
}

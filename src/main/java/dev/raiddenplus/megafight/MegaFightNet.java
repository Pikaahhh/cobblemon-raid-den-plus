package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** The Mega fight's packets. */
public final class MegaFightNet {
    public static final int MOVE = 0;
    public static final int DODGE = 1;
    public static final int SWITCH = 2;
    public static final int MEGA = 3;
    public static final int LOCK = 4;
    public static final int ITEMS = 5;
    public static final int USE_ITEM = 6;
    public static final int OLD_MEGA = 1;
    static final int STATE_TICKS = 2;
    public static final int MARK_RING = 0;
    public static final int MARK_LINE = 1;
    public static final int MARK_DEST = 2;
    public static final int MARK_BIG_RING = 3;
    public static final int MARK_BIG_FIELD = 4;
    public static final int MARK_AREA = 5;
    public static final int MARK_REVIVE = 6;
    public static final int CUE_CHARGE = 0;
    public static final int CUE_WINDUP = 1;
    public static final int CUE_STREAM = 2;
    public static final int CUE_ROLL = 3;
    public static final int CUE_ANIM = 4;
    public static final int CUE_PROTECT = 5;
    public static final int CUE_BLOCKED = 6;
    public static final int CUE_WON = 7;
    public static final int CUE_DENIED = 8;
    public static final int CUE_DOWN = 9;
    public static final int CUE_UP = 10;
    public static final int DENIED_CANT = 0;
    public static final int DENIED_COOLDOWN = 1;
    public static final int DENIED_FAR = 2;
    public static final int DENIED_STOPPED = 3;
    public static final int DENIED_NONE = 4;
    public static final int DENIED_LOST = 5;
    public static final int DENIED_SAFE = 6;
    public static final int FX_CHARGE = 0;
    public static final int FX_RELEASE = 1;
    public static final int FX_SHOT = 2;
    public static final int FX_HIT = 3;
    public static final int FX_DASH = 4;
    public static final int FX_MEGA = 5;
    public static final int FX_STOP = 6;
    public static final int FX_SHOT_END = 7;
    public static final int FX_TURN = 8;
    public static final int FX_GUST = 9;
    public static final int FX_LEG = 10;
    public static final int FX_RUIN = 11;
    public static final int FX_ACT = 12;
    public static final int FX_STAND = 13;
    public static final int FX_PACE = 14;
    public static final int FX_LAST = 15;
    public static final int STAND_OFF = 0;
    public static final int STAND_THROWN = 1;
    public static final int STAND_UP = 2;
    public static final int STAND_WORN = 3;
    public static final int STAND_BROKEN = 4;
    public static final int STAND_BLOWN = 5;
    public static final int STAND_STEPS = 7;
    public static final int STAND_ICICLE = 8;
    public static final int STAND_ROCK = 16;
    public static final int STAND_WALL = 24;
    public static final int STAND_THINGS = 24;
    public static final int STAND_HEATED = 32;
    public static final int STAND_FRONT = 64;
    public static final int FX_FULL = 1;
    public static final int FX_CRIT = 2;
    public static final int FX_SUPER = 4;
    public static final int FX_TRAINER = 8;
    public static final int FX_AREA = 16;
    public static final int FX_BIG = 32;
    public static final int FX_ALONE = 64;
    public static final int FX_SECOND = 128;
    public static final int HIT_SOFT = 1;
    public static final int FX_RAY = FX_CRIT;
    public static final int FX_GOES = FX_CRIT;

    private MegaFightNet() {
    }

    public record Input(int action, int arg, float x, float z) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(RaidDenPlus.id("mega_fight_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.action);
            buf.writeByte(p.arg);
            buf.writeFloat(p.x);
            buf.writeFloat(p.z);
        }, buf -> new Input(buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Slot(String move, int type, boolean usable, float cooldown, float cooldownMax, int pp, int maxPp) {
    }

    public record Hit(int entity, int attacker, float x, float y, float z, int step, boolean critical, int hitStop, float damage,
            float share) implements CustomPacketPayload {
        public static final Type<Hit> TYPE = new Type<>(RaidDenPlus.id("mega_fight_hit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hit> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeVarInt(p.attacker);
            buf.writeFloat(p.x);
            buf.writeFloat(p.y);
            buf.writeFloat(p.z);
            buf.writeByte(p.step);
            buf.writeBoolean(p.critical);
            buf.writeByte(p.hitStop);
            buf.writeFloat(p.damage);
            buf.writeFloat(p.share);
        }, buf -> new Hit(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(),
                buf.readBoolean(), buf.readByte(), buf.readFloat(), buf.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Log(Component text, String species, String aspects, boolean boss, Component move, int entity)
            implements CustomPacketPayload {
        public static final Type<Log> TYPE = new Type<>(RaidDenPlus.id("mega_fight_log"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Log> CODEC = StreamCodec.of((buf, p) -> {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.text);
            buf.writeUtf(p.species);
            buf.writeUtf(p.aspects);
            buf.writeBoolean(p.boss);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.move);
            buf.writeVarInt(p.entity);
        }, buf -> new Log(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readUtf(), buf.readUtf(), buf.readBoolean(),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Raise(int trainer, int pokemon, int wrist, boolean drawn, boolean old) implements CustomPacketPayload {
        public static final Type<Raise> TYPE = new Type<>(RaidDenPlus.id("mega_fight_raise"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Raise> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.trainer);
            buf.writeVarInt(p.pokemon);
            buf.writeByte(p.wrist);
            buf.writeBoolean(p.drawn);
            buf.writeBoolean(p.old);
        }, buf -> new Raise(buf.readVarInt(), buf.readVarInt(), buf.readByte(), buf.readBoolean(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Cue(int kind, int entity, float x, float y, float z, int rgb, int ticks) implements CustomPacketPayload {
        public static final Type<Cue> TYPE = new Type<>(RaidDenPlus.id("mega_fight_cue"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cue> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.kind);
            buf.writeVarInt(p.entity);
            buf.writeFloat(p.x);
            buf.writeFloat(p.y);
            buf.writeFloat(p.z);
            buf.writeInt(p.rgb);
            buf.writeVarInt(p.ticks);
        }, buf -> new Cue(buf.readByte(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt(),
                buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Solids(List<AABB> boxes) implements CustomPacketPayload {
        public static final Type<Solids> TYPE = new Type<>(RaidDenPlus.id("mega_fight_solids"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Solids> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.boxes.size());
            for (var b : p.boxes) {
                for (double v : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) {
                    buf.writeDouble(v);
                }
            }
        }, buf -> {
            List<AABB> out = new ArrayList<>();
            for (int i = buf.readVarInt(); i > 0; i--) {
                out.add(new AABB(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble()));
            }
            return new Solids(out);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Pose(int entity, String name, int instead, int ticks) implements CustomPacketPayload {
        public static final Type<Pose> TYPE = new Type<>(RaidDenPlus.id("mega_fight_pose"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pose> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeUtf(p.name);
            buf.writeInt(p.instead);
            buf.writeShort(p.ticks);
        }, buf -> new Pose(buf.readVarInt(), buf.readUtf(), buf.readInt(), buf.readShort()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Fx(int kind, int num, int moveType, int user, int target, float x, float y, float z, float dx, float dy, float dz,
            float radius, int ticks, int flags, float grow) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(RaidDenPlus.id("mega_fight_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.kind);
            buf.writeVarInt(p.num);
            buf.writeByte(p.moveType);
            buf.writeVarInt(p.user + 1);
            buf.writeVarInt(p.target + 1);
            buf.writeFloat(p.x);
            buf.writeFloat(p.y);
            buf.writeFloat(p.z);
            buf.writeFloat(p.dx);
            buf.writeFloat(p.dy);
            buf.writeFloat(p.dz);
            buf.writeFloat(p.radius);
            buf.writeVarInt(p.ticks);
            buf.writeByte(p.flags);
            buf.writeFloat(p.grow);
        }, buf -> new Fx(buf.readByte(), buf.readVarInt(), buf.readByte(), buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readUnsignedByte(), buf.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Mark(int id, int kind, float x, float y, float z, float radius, float dx, float dz, float length, int age, int duration) {
    }

    public record OrbAt(int id, float x, float y, float z, int age) {
    }

    public record Member(Component name, int hp, int maxHp, boolean fainted, boolean current, boolean above) {
        boolean unfit() {
            return fainted || above;
        }
    }

    public record Bar(int entity, float fraction) {
    }

    public record State(boolean active, boolean out, int boss, Component bossName, float bossHp, float bossMax, int partner,
            Component partnerName, String partnerSpecies, String partnerAspects, int partnerLevel, String partnerGender, int hp, int maxHp,
            int status, float mega, boolean canMega, boolean isMega, boolean busy, int queued, boolean recalled, List<Slot> moves,
            float dodge, float switching, float recallWait, List<Member> party, List<Bar> bars, List<OrbAt> orbs, float trainerHp,
            float trainerMax, float trainerMost, int bossPhase, int bossPhases, boolean bossStunned, List<Mark> marks, float wallX,
            float wallY, float wallZ, float wallRadius, float itemWait, boolean paused, int ails, boolean acting)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("mega_fight_state"));
        public static final State NONE = new State(false, false, -1, Component.empty(), 0, 1, -1, Component.empty(), "", "", 0,
                "GENDERLESS", 0, 0, 0, 0, false, false, false, -1, false, List.of(), 0, 0, 0, List.of(), List.of(), List.of(), 0, 1, 1, 0,
                0, false, List.of(), 0, 0, 0, 0, 0, false, 0, false);
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeBoolean(p.active);
            if (!p.active) return;
            buf.writeBoolean(p.out);
            buf.writeVarInt(p.boss);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.bossName);
            buf.writeFloat(p.bossHp);
            buf.writeFloat(p.bossMax);
            buf.writeVarInt(p.partner);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.partnerName);
            buf.writeUtf(p.partnerSpecies);
            buf.writeUtf(p.partnerAspects);
            buf.writeVarInt(p.partnerLevel);
            buf.writeUtf(p.partnerGender);
            buf.writeVarInt(p.hp);
            buf.writeVarInt(p.maxHp);
            buf.writeByte(p.status);
            buf.writeFloat(p.mega);
            buf.writeBoolean(p.canMega);
            buf.writeBoolean(p.isMega);
            buf.writeBoolean(p.busy);
            buf.writeByte(p.queued);
            buf.writeBoolean(p.recalled);
            buf.writeByte(p.moves.size());
            for (Slot s : p.moves) {
                buf.writeUtf(s.move);
                buf.writeByte(s.type);
                buf.writeBoolean(s.usable);
                buf.writeFloat(s.cooldown);
                buf.writeFloat(s.cooldownMax);
                buf.writeVarInt(s.pp);
                buf.writeVarInt(s.maxPp);
            }
            buf.writeFloat(p.dodge);
            buf.writeFloat(p.switching);
            buf.writeFloat(p.recallWait);
            buf.writeByte(p.party.size());
            for (Member m : p.party) {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.name);
                buf.writeVarInt(m.hp);
                buf.writeVarInt(m.maxHp);
                buf.writeBoolean(m.fainted);
                buf.writeBoolean(m.current);
                buf.writeBoolean(m.above);
            }
            buf.writeByte(p.bars.size());
            for (Bar b : p.bars) {
                buf.writeVarInt(b.entity);
                buf.writeFloat(b.fraction);
            }
            buf.writeVarInt(p.orbs.size());
            for (OrbAt o : p.orbs) {
                buf.writeVarInt(o.id);
                buf.writeFloat(o.x);
                buf.writeFloat(o.y);
                buf.writeFloat(o.z);
                buf.writeVarInt(o.age);
            }
            buf.writeFloat(p.trainerHp);
            buf.writeFloat(p.trainerMax);
            buf.writeFloat(p.trainerMost);
            buf.writeByte(p.bossPhase);
            buf.writeByte(p.bossPhases);
            buf.writeBoolean(p.bossStunned);
            buf.writeVarInt(p.marks.size());
            for (Mark m : p.marks) {
                buf.writeVarInt(m.id);
                buf.writeByte(m.kind);
                buf.writeFloat(m.x);
                buf.writeFloat(m.y);
                buf.writeFloat(m.z);
                buf.writeFloat(m.radius);
                buf.writeFloat(m.dx);
                buf.writeFloat(m.dz);
                buf.writeFloat(m.length);
                buf.writeVarInt(m.age);
                buf.writeVarInt(m.duration);
            }
            buf.writeFloat(p.wallX);
            buf.writeFloat(p.wallY);
            buf.writeFloat(p.wallZ);
            buf.writeFloat(p.wallRadius);
            buf.writeFloat(p.itemWait);
            buf.writeBoolean(p.paused);
            buf.writeVarInt(p.ails);
            buf.writeBoolean(p.acting);
        }, buf -> {
            if (!buf.readBoolean()) return NONE;
            boolean out = buf.readBoolean();
            int boss = buf.readVarInt();
            Component bossName = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
            float bossHp = buf.readFloat();
            float bossMax = buf.readFloat();
            int partner = buf.readVarInt();
            Component name = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
            String species = buf.readUtf();
            String aspects = buf.readUtf();
            int level = buf.readVarInt();
            String gender = buf.readUtf();
            int hp = buf.readVarInt();
            int maxHp = buf.readVarInt();
            int status = buf.readByte();
            float mega = buf.readFloat();
            boolean canMega = buf.readBoolean();
            boolean isMega = buf.readBoolean();
            boolean busy = buf.readBoolean();
            int queued = buf.readByte();
            boolean recalled = buf.readBoolean();
            List<Slot> moves = new ArrayList<>();
            for (int i = 0, n = Math.min(4, buf.readByte()); i < n; i++) {
                moves.add(new Slot(buf.readUtf(), buf.readByte(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                        buf.readVarInt()));
            }
            float dodge = buf.readFloat();
            float switching = buf.readFloat();
            float recallWait = buf.readFloat();
            List<Member> party = new ArrayList<>();
            for (int i = 0, n = Math.min(6, buf.readByte()); i < n; i++) {
                party.add(new Member(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
            }
            List<Bar> bars = new ArrayList<>();
            for (int i = 0, n = Math.min(8, buf.readByte()); i < n; i++) {
                bars.add(new Bar(buf.readVarInt(), buf.readFloat()));
            }
            List<OrbAt> orbs = new ArrayList<>();
            for (int i = 0, n = Math.min(64, buf.readVarInt()); i < n; i++) {
                orbs.add(new OrbAt(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt()));
            }
            float trainerHp = buf.readFloat();
            float trainerMax = buf.readFloat();
            float trainerMost = buf.readFloat();
            int bossPhase = buf.readByte();
            int bossPhases = buf.readByte();
            boolean bossStunned = buf.readBoolean();
            List<Mark> marks = new ArrayList<>();
            for (int i = 0, n = Math.min(32, buf.readVarInt()); i < n; i++) {
                marks.add(new Mark(buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt()));
            }
            return new State(true, out, boss, bossName, bossHp, bossMax, partner, name, species, aspects, level, gender, hp, maxHp, status,
                    mega, canMega, isMega, busy, queued, recalled, moves, dodge, switching, recallWait, party, bars, orbs, trainerHp,
                    trainerMax, trainerMost, bossPhase, bossPhases, bossStunned, marks, buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Input.TYPE, Input.CODEC);
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playS2C().register(Hit.TYPE, Hit.CODEC);
        PayloadTypeRegistry.playS2C().register(Log.TYPE, Log.CODEC);
        PayloadTypeRegistry.playS2C().register(Cue.TYPE, Cue.CODEC);
        PayloadTypeRegistry.playS2C().register(Pose.TYPE, Pose.CODEC);
        PayloadTypeRegistry.playS2C().register(Solids.TYPE, Solids.CODEC);
        PayloadTypeRegistry.playS2C().register(Fx.TYPE, Fx.CODEC);
        BattleMoves.register();
        PayloadTypeRegistry.playS2C().register(Raise.TYPE, Raise.CODEC);
        if (DevBuild.on()) MegaFightTell.register();
    }
}

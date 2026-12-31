package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;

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

    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;
    private static final StreamCodec<ByteBuf, Integer> BYTE = ByteBufCodecs.BYTE.map(Byte::intValue, Integer::byteValue);
    private static final StreamCodec<ByteBuf, Integer> SHORT = ByteBufCodecs.SHORT.map(Short::intValue, Integer::shortValue);

    private MegaFightNet() {}

    public record Input(int action, int arg, float x, float z) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(RaidDenPlus.id("mega_fight_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.composite(
                BYTE, Input::action,
                BYTE, Input::arg,
                ByteBufCodecs.FLOAT, Input::x,
                ByteBufCodecs.FLOAT, Input::z,
                Input::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Slot(String move, int type, boolean usable, float cooldown, float cooldownMax, int pp, int maxPp) {}

    public record Hit(int entity, int attacker, float x, float y, float z, int step, boolean critical, int hitStop, float damage,
            float share) implements CustomPacketPayload {
        public static final Type<Hit> TYPE = new Type<>(RaidDenPlus.id("mega_fight_hit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hit> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity).writeVarInt(p.attacker);
            buf.writeFloat(p.x).writeFloat(p.y).writeFloat(p.z);
            buf.writeByte(p.step).writeBoolean(p.critical).writeByte(p.hitStop);
            buf.writeFloat(p.damage).writeFloat(p.share);
        }, buf -> new Hit(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(),
                buf.readBoolean(), buf.readByte(), buf.readFloat(), buf.readFloat()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Log(Component text, String species, String aspects, boolean boss, Component move, int entity)
            implements CustomPacketPayload {
        public static final Type<Log> TYPE = new Type<>(RaidDenPlus.id("mega_fight_log"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Log> CODEC = StreamCodec.composite(
                TEXT, Log::text,
                ByteBufCodecs.STRING_UTF8, Log::species,
                ByteBufCodecs.STRING_UTF8, Log::aspects,
                ByteBufCodecs.BOOL, Log::boss,
                TEXT, Log::move,
                ByteBufCodecs.VAR_INT, Log::entity,
                Log::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Raise(int trainer, int pokemon, int wrist, boolean drawn, boolean old) implements CustomPacketPayload {
        public static final Type<Raise> TYPE = new Type<>(RaidDenPlus.id("mega_fight_raise"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Raise> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Raise::trainer,
                ByteBufCodecs.VAR_INT, Raise::pokemon,
                BYTE, Raise::wrist,
                ByteBufCodecs.BOOL, Raise::drawn,
                ByteBufCodecs.BOOL, Raise::old,
                Raise::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Cue(int kind, int entity, float x, float y, float z, int rgb, int ticks) implements CustomPacketPayload {
        public static final Type<Cue> TYPE = new Type<>(RaidDenPlus.id("mega_fight_cue"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cue> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.kind).writeVarInt(p.entity);
            buf.writeFloat(p.x).writeFloat(p.y).writeFloat(p.z);
            buf.writeInt(p.rgb).writeVarInt(p.ticks);
        }, buf -> new Cue(buf.readByte(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt(),
                buf.readVarInt()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Solids(List<AABB> boxes) implements CustomPacketPayload {
        public static final Type<Solids> TYPE = new Type<>(RaidDenPlus.id("mega_fight_solids"));
        private static final StreamCodec<ByteBuf, AABB> BOX = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, box -> box.minX,
                ByteBufCodecs.DOUBLE, box -> box.minY,
                ByteBufCodecs.DOUBLE, box -> box.minZ,
                ByteBufCodecs.DOUBLE, box -> box.maxX,
                ByteBufCodecs.DOUBLE, box -> box.maxY,
                ByteBufCodecs.DOUBLE, box -> box.maxZ,
                AABB::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, Solids> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.boxes.size());
            p.boxes.forEach(box -> BOX.encode(buf, box));
        }, buf -> {
            List<AABB> boxes = new ArrayList<>();
            for (int left = buf.readVarInt(); left > 0; left--) boxes.add(BOX.decode(buf));
            return new Solids(boxes);
        });

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Pose(int entity, String name, int instead, int ticks) implements CustomPacketPayload {
        public static final Type<Pose> TYPE = new Type<>(RaidDenPlus.id("mega_fight_pose"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pose> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pose::entity,
                ByteBufCodecs.STRING_UTF8, Pose::name,
                ByteBufCodecs.INT, Pose::instead,
                SHORT, Pose::ticks,
                Pose::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Fx(int kind, int num, int moveType, int user, int target, float x, float y, float z, float dx, float dy, float dz,
            float radius, int ticks, int flags, float grow) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(RaidDenPlus.id("mega_fight_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeByte(p.kind).writeVarInt(p.num).writeByte(p.moveType);
            // -1 means nobody and would take 5 bytes so these get sent one higher
            buf.writeVarInt(p.user + 1).writeVarInt(p.target + 1);
            buf.writeFloat(p.x).writeFloat(p.y).writeFloat(p.z);
            buf.writeFloat(p.dx).writeFloat(p.dy).writeFloat(p.dz);
            buf.writeFloat(p.radius).writeVarInt(p.ticks).writeByte(p.flags).writeFloat(p.grow);
        }, buf -> new Fx(buf.readByte(), buf.readVarInt(), buf.readByte(), buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readUnsignedByte(), buf.readFloat()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Mark(int id, int kind, float x, float y, float z, float radius, float dx, float dz, float length, int age,
            int duration) {}

    public record OrbAt(int id, float x, float y, float z, int age) {}

    public record Member(Component name, int hp, int maxHp, boolean fainted, boolean current, boolean above) {
        boolean unfit() { return fainted || above; }
    }

    public record Bar(int entity, float fraction) {}

    public record Boss(int entity, Component name, float hp, float maxHp, int phase, int phases, boolean stunned) {}

    public record Partner(int entity, Component name, String species, String aspects, int level, String gender, int hp, int maxHp,
            int status, float mega, boolean canMega, boolean isMega, boolean busy, int queued, boolean recalled) {}

    // The max can go down during a fight, the full one's always the same
    public record Trainer(float hp, float fullHp, float maxHp) {}

    public record Waits(float dodge, float switching, float recall, float item) {}

    public record Wall(float x, float y, float z, float radius) {}

    public record State(boolean active, boolean out, Boss boss, Partner partner, Trainer trainer, List<Slot> moves, Waits waits,
            List<Member> party, List<Bar> bars, List<OrbAt> orbs, List<Mark> marks, Wall wall, boolean paused, int ails, boolean acting)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("mega_fight_state"));
        public static final State NONE = new State(false, false, new Boss(-1, Component.empty(), 0, 1, 0, 0, false),
                new Partner(-1, Component.empty(), "", "", 0, "GENDERLESS", 0, 0, 0, 0, false, false, false, -1, false),
                new Trainer(0, 1, 1), List.of(), new Waits(0, 0, 0, 0), List.of(), List.of(), List.of(), List.of(), new Wall(0, 0, 0, 0),
                false, 0, false);
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(State::write, State::read);

        private static void write(RegistryFriendlyByteBuf buf, State state) {
            buf.writeBoolean(state.active);
            if (!state.active) return;

            Boss boss = state.boss;
            buf.writeBoolean(state.out).writeVarInt(boss.entity);
            TEXT.encode(buf, boss.name);
            buf.writeFloat(boss.hp).writeFloat(boss.maxHp);

            Partner partner = state.partner;
            buf.writeVarInt(partner.entity);
            TEXT.encode(buf, partner.name);
            buf.writeUtf(partner.species).writeUtf(partner.aspects).writeVarInt(partner.level).writeUtf(partner.gender);
            buf.writeVarInt(partner.hp).writeVarInt(partner.maxHp).writeByte(partner.status);
            buf.writeFloat(partner.mega).writeBoolean(partner.canMega).writeBoolean(partner.isMega).writeBoolean(partner.busy);
            buf.writeByte(partner.queued).writeBoolean(partner.recalled);

            buf.writeByte(state.moves.size());
            for (Slot slot : state.moves) {
                buf.writeUtf(slot.move).writeByte(slot.type).writeBoolean(slot.usable);
                buf.writeFloat(slot.cooldown).writeFloat(slot.cooldownMax).writeVarInt(slot.pp).writeVarInt(slot.maxPp);
            }
            Waits waits = state.waits;
            buf.writeFloat(waits.dodge).writeFloat(waits.switching).writeFloat(waits.recall);
            buf.writeByte(state.party.size());
            for (Member member : state.party) {
                TEXT.encode(buf, member.name);
                buf.writeVarInt(member.hp).writeVarInt(member.maxHp).writeBoolean(member.fainted).writeBoolean(member.current)
                        .writeBoolean(member.above);
            }

            buf.writeByte(state.bars.size());
            for (Bar bar : state.bars) buf.writeVarInt(bar.entity).writeFloat(bar.fraction);
            buf.writeVarInt(state.orbs.size());
            for (OrbAt orb : state.orbs) buf.writeVarInt(orb.id).writeFloat(orb.x).writeFloat(orb.y).writeFloat(orb.z).writeVarInt(orb.age);

            buf.writeFloat(state.trainer.hp).writeFloat(state.trainer.fullHp).writeFloat(state.trainer.maxHp);
            buf.writeByte(boss.phase).writeByte(boss.phases).writeBoolean(boss.stunned);
            buf.writeVarInt(state.marks.size());
            for (Mark mark : state.marks) {
                buf.writeVarInt(mark.id).writeByte(mark.kind).writeFloat(mark.x).writeFloat(mark.y).writeFloat(mark.z)
                        .writeFloat(mark.radius);
                buf.writeFloat(mark.dx).writeFloat(mark.dz).writeFloat(mark.length).writeVarInt(mark.age).writeVarInt(mark.duration);
            }

            Wall wall = state.wall;
            buf.writeFloat(wall.x).writeFloat(wall.y).writeFloat(wall.z).writeFloat(wall.radius);
            buf.writeFloat(waits.item).writeBoolean(state.paused).writeVarInt(state.ails).writeBoolean(state.acting);
        }

        private static State read(RegistryFriendlyByteBuf buf) {
            if (!buf.readBoolean()) return NONE;

            boolean out = buf.readBoolean();
            int bossEntity = buf.readVarInt();
            Component bossName = TEXT.decode(buf);
            float bossHp = buf.readFloat();
            float bossMaxHp = buf.readFloat();
            Partner partner = new Partner(buf.readVarInt(), TEXT.decode(buf), buf.readUtf(), buf.readUtf(), buf.readVarInt(),
                    buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readByte(), buf.readBoolean());

            List<Slot> moves = list(buf.readByte(), 4, () -> new Slot(buf.readUtf(), buf.readByte(), buf.readBoolean(), buf.readFloat(),
                    buf.readFloat(), buf.readVarInt(), buf.readVarInt()));
            float dodgeWait = buf.readFloat();
            float switchWait = buf.readFloat();
            float recallWait = buf.readFloat();
            List<Member> party = list(buf.readByte(), 6, () -> new Member(TEXT.decode(buf), buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
            List<Bar> bars = list(buf.readByte(), 8, () -> new Bar(buf.readVarInt(), buf.readFloat()));
            List<OrbAt> orbs = list(buf.readVarInt(), 64, () -> new OrbAt(buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readVarInt()));

            Trainer trainer = new Trainer(buf.readFloat(), buf.readFloat(), buf.readFloat());
            Boss boss = new Boss(bossEntity, bossName, bossHp, bossMaxHp, buf.readByte(), buf.readByte(), buf.readBoolean());
            List<Mark> marks = list(buf.readVarInt(), 32, () -> new Mark(buf.readVarInt(), buf.readByte(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readVarInt(), buf.readVarInt()));
            Wall wall = new Wall(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            Waits waits = new Waits(dodgeWait, switchWait, recallWait, buf.readFloat());
            return new State(true, out, boss, partner, trainer, moves, waits, party, bars, orbs, marks, wall, buf.readBoolean(),
                    buf.readVarInt(), buf.readBoolean());
        }

        private static <T> List<T> list(int size, int most, Supplier<T> next) {
            return IntStream.range(0, Math.min(most, size)).mapToObj(i -> next.get()).toList();
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Input.TYPE, Input.CODEC);
        PayloadTypeRegistry<RegistryFriendlyByteBuf> toClient = PayloadTypeRegistry.playS2C();
        toClient.register(State.TYPE, State.CODEC);
        toClient.register(Hit.TYPE, Hit.CODEC);
        toClient.register(Log.TYPE, Log.CODEC);
        toClient.register(Cue.TYPE, Cue.CODEC);
        toClient.register(Pose.TYPE, Pose.CODEC);
        toClient.register(Solids.TYPE, Solids.CODEC);
        toClient.register(Fx.TYPE, Fx.CODEC);
        BattleMoves.register();
        toClient.register(Raise.TYPE, Raise.CODEC);
        if (DevBuild.isDevBuild()) TestStepPacket.register();
    }
}

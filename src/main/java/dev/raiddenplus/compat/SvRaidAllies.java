package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperRoster;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Server side of the raid ally list. */
public final class SvRaidAllies {
    static final int MOST = 3;

    public record Ally(UUID id, String name, String look, String species, List<String> aspects, String nickname, int level, String gender,
            float hp, String status) {
        private static final StreamCodec<ByteBuf, List<String>> STRINGS = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
        static final StreamCodec<RegistryFriendlyByteBuf, Ally> CODEC = StreamCodec.of((buf, a) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, a.id());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.name());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.look());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.species());
            STRINGS.encode(buf, a.aspects());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.nickname());
            ByteBufCodecs.VAR_INT.encode(buf, a.level());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.gender());
            ByteBufCodecs.FLOAT.encode(buf, a.hp());
            ByteBufCodecs.STRING_UTF8.encode(buf, a.status());
        }, buf -> new Ally(UUIDUtil.STREAM_CODEC.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf), STRINGS.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.FLOAT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf)));

        static Ally waiting(UUID id, String name, String look) {
            return new Ally(id, name, look, "", List.of(), "", 1, "GENDERLESS", 1f, "");
        }

        Ally at(float left) {
            return new Ally(id, name, look, species, aspects, nickname, level, gender, left, left <= 0 ? "" : status);
        }
    }

    public record Show(List<Ally> allies, boolean sample) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(RaidDenPlus.id("sv_raid_allies"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = StreamCodec.composite(Ally.CODEC.apply(ByteBufCodecs.list()),
                Show::allies, ByteBufCodecs.BOOL, Show::sample, Show::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final Map<UUID, List<Ally>> SENT = new HashMap<>();
    private static final Map<UUID, Ally> LAST = new HashMap<>();

    private SvRaidAllies() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Show.TYPE, Show.CODEC);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            SENT.clear();
            LAST.clear();
        });
        DevCommands.register(dev -> dev
                .then(Commands.literal("svallies").then(Commands.argument("count", IntegerArgumentType.integer(0, MOST)).executes(c -> {
                    sample(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "count"));
                    return 1;
                }))));
    }

    public static void sync(ServerPlayer player, RaidInstance raid) {
        List<Ally> now = new ArrayList<>();
        List<PokemonBattle> battles = SvRaidAccess.battles(raid);
        for (ServerPlayer other : SvRaidAccess.players(raid)) {
            if (now.size() < MOST && !other.getUUID().equals(player.getUUID()) && !other.hasDisconnected()
                    && other.level() == player.level())
                now.add(of(other, battles));
        }
        for (Ally helper : SvRaidHelpers.allies(raid)) {
            if (now.size() < MOST) now.add(helper);
        }
        if (now.equals(SENT.get(player.getUUID()))) return;
        if (!ServerPlayNetworking.canSend(player, Show.TYPE)) return;
        SENT.put(player.getUUID(), now);
        ServerPlayNetworking.send(player, new Show(now, false));
    }

    public static void away(ServerPlayer player) {
        LAST.remove(player.getUUID());
        if (SENT.remove(player.getUUID()) != null && ServerPlayNetworking.canSend(player, Show.TYPE))
            ServerPlayNetworking.send(player, new Show(List.of(), false));
    }

    static void gone(UUID player) {
        SENT.remove(player);
        LAST.remove(player);
    }

    private static Ally of(ServerPlayer player, List<PokemonBattle> battles) {
        UUID id = player.getUUID();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        BattleActor actor = battle == null || !battles.contains(battle) ? null : battle.getActor(player);
        BattlePokemon mon = actor == null || actor.getActivePokemon().isEmpty() ? null
                : actor.getActivePokemon().getFirst().getBattlePokemon();
        Ally last = LAST.get(id);
        Ally now;
        if (mon != null) {
            now = ally(id, player.getName().getString(), "", mon.getEffectedPokemon(),
                    mon.getHealth() / (float) Math.max(1, mon.getMaxHealth()));
        } else if (last == null) {
            now = Ally.waiting(id, player.getName().getString(), "");
        } else {
            now = SvRaidTimer.reviving(player) ? last.at(0f) : last;
        }
        LAST.put(id, now);
        return now;
    }

    static Ally ally(UUID id, String name, String look, Pokemon pokemon, float hp) {
        TreeSet<String> aspects = new TreeSet<>(pokemon.getAspects());
        aspects.removeIf(SvRaidIntro::teraLook);
        String status = hp <= 0 || pokemon.getStatus() == null ? "" : pokemon.getStatus().getStatus().getShowdownName();
        return new Ally(id, name, look, pokemon.getSpecies().getResourceIdentifier().toString(), List.copyOf(aspects),
                pokemon.getNickname() == null ? "" : pokemon.getNickname().getString(), pokemon.getLevel(), pokemon.getGender().name(),
                hp <= 0 ? 0f : Math.max(1, Math.round(Math.min(1f, hp) * 200)) / 200f, status);
    }

    private static void sample(ServerPlayer player, int count) {
        String[][] rows = {{"cobblemon:azumarill", "female"}, {"cobblemon:umbreon", "male,shiny"}, {"cobblemon:arcanine", "male"}};
        float[] hp = {0.8f, 0.35f, 1f};
        Set<String> names = new HashSet<>();
        List<Ally> allies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] person = HelperRoster.stranger(1000L + i, names);
            allies.add(new Ally(UUID.nameUUIDFromBytes(("svallies" + i).getBytes(StandardCharsets.UTF_8)),
                    i == 1 ? "SixteenLettersAB" : person != null ? person[0] : "Trainer", person != null ? person[1] : "", rows[i][0],
                    List.of(rows[i][1].split(",")), "", 75, rows[i][1].startsWith("female") ? "FEMALE" : "MALE",
                    i == count - 1 ? 0f : hp[i], i == 0 ? "par" : ""));
        }
        ServerPlayNetworking.send(player, new Show(allies, true));
    }
}

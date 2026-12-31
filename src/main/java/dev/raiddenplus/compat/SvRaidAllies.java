package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperRoster;
import net.minecraft.commands.Commands;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class SvRaidAllies {
    private static final int MAX_ALLIES = 3;

    public record Ally(UUID id, String name, String look, String species, List<String> aspects, String nickname, int level, String gender,
            float healthShare, String status) {
        static final StreamCodec<RegistryFriendlyByteBuf, Ally> CODEC = StreamCodec.of((buf, a) -> {
            buf.writeUUID(a.id).writeUtf(a.name).writeUtf(a.look).writeUtf(a.species).writeCollection(a.aspects, FriendlyByteBuf::writeUtf);
            buf.writeUtf(a.nickname).writeVarInt(a.level).writeUtf(a.gender).writeFloat(a.healthShare).writeUtf(a.status);
        }, buf -> new Ally(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readList(FriendlyByteBuf::readUtf),
                buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readFloat(), buf.readUtf()));

        static Ally withoutPokemon(UUID id, String name, String look) {
            return new Ally(id, name, look, "", List.of(), "", 1, "GENDERLESS", 1f, "");
        }
    }

    public record AlliesPacket(List<Ally> allies, boolean isSample) implements CustomPacketPayload {
        public static final Type<AlliesPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_allies"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AlliesPacket> CODEC = StreamCodec.composite(
                Ally.CODEC.apply(ByteBufCodecs.list()), AlliesPacket::allies,
                ByteBufCodecs.BOOL, AlliesPacket::isSample,
                AlliesPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final Map<UUID, List<Ally>> SENT_ALLIES = new HashMap<>();
    private static final Map<UUID, Ally> LAST_SHOWN = new HashMap<>();

    static void register() {
        Packets.registerToClient(AlliesPacket.TYPE, AlliesPacket.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            SENT_ALLIES.clear();
            LAST_SHOWN.clear();
        });
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("svallies")
                .then(Commands.argument("count", IntegerArgumentType.integer(0, MAX_ALLIES)).executes(context -> {
                    sendSample(context.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(context, "count"));
                    return 1;
                }))));
    }

    public static void sync(ServerPlayer player, RaidInstance raid) {
        List<Ally> allies = new ArrayList<>();
        List<PokemonBattle> battles = SvRaidAccess.getBattles(raid);
        for (ServerPlayer other : SvRaidAccess.getPlayers(raid)) {
            if (allies.size() < MAX_ALLIES && !other.getUUID().equals(player.getUUID()) && !other.hasDisconnected()
                    && other.level() == player.level()) {
                allies.add(createAlly(other, battles));
            }
        }
        for (Ally helper : SvRaidHelpers.getAllies(raid)) if (allies.size() < MAX_ALLIES) allies.add(helper);
        if (allies.equals(SENT_ALLIES.get(player.getUUID())) || !Packets.canSend(player, AlliesPacket.TYPE)) return;
        SENT_ALLIES.put(player.getUUID(), allies);
        PacketDistributor.sendToPlayer(player, new AlliesPacket(allies, false));
    }

    public static void hideFrom(ServerPlayer player) {
        LAST_SHOWN.remove(player.getUUID());
        if (SENT_ALLIES.remove(player.getUUID()) != null) Packets.send(player, new AlliesPacket(List.of(), false));
    }

    static void forget(UUID player) {
        SENT_ALLIES.remove(player);
        LAST_SHOWN.remove(player);
    }

    private static Ally createAlly(ServerPlayer player, List<PokemonBattle> battles) {
        UUID id = player.getUUID();
        String name = player.getName().getString();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        BattleActor actor;
        if (battle == null || !battles.contains(battle)) actor = null;
        else actor = battle.getActor(player);
        BattlePokemon battlePokemon;
        if (actor == null || actor.getActivePokemon().isEmpty()) battlePokemon = null;
        else battlePokemon = actor.getActivePokemon().getFirst().getBattlePokemon();
        Ally lastShown = LAST_SHOWN.get(id);
        Ally ally = lastShown;
        if (battlePokemon != null) {
            ally = createAlly(id, name, "", battlePokemon.getEffectedPokemon(),
                    battlePokemon.getHealth() / (float) Math.max(1, battlePokemon.getMaxHealth()));
        } else if (lastShown == null) ally = Ally.withoutPokemon(id, name, "");
        else if (SvRaidTimer.isReviving(player)) {
            ally = new Ally(id, lastShown.name, lastShown.look, lastShown.species, lastShown.aspects, lastShown.nickname, lastShown.level,
                    lastShown.gender, 0f, "");
        }
        LAST_SHOWN.put(id, ally);
        return ally;
    }

    static Ally createAlly(UUID id, String name, String look, Pokemon pokemon, float healthShare) {
        List<String> aspects = pokemon.getAspects().stream().filter(a -> !SvRaidIntro.isTeraLook(a)).sorted().toList();
        String status;
        if (healthShare <= 0 || pokemon.getStatus() == null) status = "";
        else status = pokemon.getStatus().getStatus().getShowdownName();
        String nickname = pokemon.getNickname() == null ? "" : pokemon.getNickname().getString();
        float shownHealth;
        if (healthShare <= 0) shownHealth = 0f;
        else shownHealth = Math.max(1, Math.round(Math.min(1f, healthShare) * 200)) / 200f;
        return new Ally(id, name, look, pokemon.getSpecies().getResourceIdentifier().toString(), aspects, nickname, pokemon.getLevel(),
                pokemon.getGender().name(), shownHealth, status);
    }

    private static void sendSample(ServerPlayer player, int count) {
        String[][] pokemon = {{"cobblemon:azumarill", "female"}, {"cobblemon:umbreon", "male,shiny"}, {"cobblemon:arcanine", "male"}};
        float[] healthShares = {0.8f, 0.35f, 1f};
        Set<String> usedNames = new HashSet<>();
        List<Ally> allies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] nameAndLook = HelperRoster.createTrainer(1000L + i, usedNames);
            if (nameAndLook == null) nameAndLook = new String[]{"Trainer", ""};
            String name = i == 1 ? "SixteenLettersAB" : nameAndLook[0];
            String gender = pokemon[i][1].startsWith("female") ? "FEMALE" : "MALE";
            float healthShare = 0f;
            if (i != count - 1) healthShare = healthShares[i];
            String status = i == 0 ? "par" : "";
            allies.add(new Ally(UUID.nameUUIDFromBytes(("svallies" + i).getBytes(StandardCharsets.UTF_8)), name, nameAndLook[1],
                    pokemon[i][0], List.of(pokemon[i][1].split(",")), "", 75, gender, healthShare, status));
        }
        Packets.send(player, new AlliesPacket(allies, true));
    }
}

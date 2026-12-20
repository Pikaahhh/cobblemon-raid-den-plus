package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * The raid's ally list (SvRaidAllies), drawn by SvRaidHudClient with its bars. Each ally gets Cobblemon's compact battle
 * tile at SCALE, stacked above the player's own with the first ally nearest and the trainer's name over it.
 */
public final class SvRaidAlliesClient {
    /** Tile size and the gap between tiles; the trainer name's scale, line height and indent. The tiles sit at Cobblemon's own inset
     *  from the screen edge. */
    private static final float SCALE = 0.75f, TILE_H = BattleOverlay.COMPACT_TILE_HEIGHT * SCALE, GAP = 2, NAME_SCALE = 0.7f, NAME_H = 7, NAME_X = 7;
    private static final float HP_EASE = 4f, HP_MIN = 0.15f;

    private static final class Row {
        SvRaidAllies.Ally ally;
        FloatingState state = new FloatingState();
        float hp;

        Row(SvRaidAllies.Ally ally) {
            this.ally = ally;
            hp = ally.hp();
        }
    }

    private static List<Row> rows = List.of();
    private static boolean sample, failed;
    private static long lastDraw;

    private SvRaidAlliesClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidAllies.Show.TYPE, (payload, context) -> show(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            rows = List.of();
            sample = false;
        });
    }

    private static void show(SvRaidAllies.Show payload) {
        List<Row> now = new ArrayList<>();
        for (SvRaidAllies.Ally ally : payload.allies()) {
            Row row = null;
            for (Row old : rows) if (old.ally.id().equals(ally.id())) row = old;
            if (row == null) row = new Row(ally);
            else if (!row.ally.species().equals(ally.species())) {   // a different Pokémon: no easing from the old bar
                row.hp = ally.hp();
                row.state = new FloatingState();
            }
            row.ally = ally;
            row.state.setCurrentAspects(new HashSet<>(ally.aspects()));
            now.add(row);
        }
        if (now.size() != rows.size()) RaidDenPlus.LOGGER.debug("Raid allies shown: {}: {}", now.size(), now.stream().map(r -> r.ally.name() + " (" + r.ally.species() + ")").toList());
        rows = now;
        sample = payload.sample();
    }

    /** Called from SvRaidHudClient.render with its bars' alpha. */
    static void draw(GuiGraphics g, float alpha) {
        long frame = System.nanoTime();
        float dt = lastDraw == 0 ? 0f : (float) Math.min(0.1, (frame - lastDraw) / 1e9);
        lastDraw = frame;
        if (sample) alpha = 1f;
        if (rows.isEmpty() || alpha < 0.05f) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false), y = SvRaidBattleLayout.ownTop();
        for (Row row : rows) {
            SvRaidAllies.Ally ally = row.ally;
            float target = Mth.clamp(ally.hp(), 0f, 1f), gap = target - row.hp, step = Math.max(HP_MIN, Math.abs(gap) * HP_EASE) * dt;
            row.hp = Math.abs(gap) <= step ? target : row.hp + Math.signum(gap) * step;
            ResourceLocation id = ResourceLocation.tryParse(ally.species());
            Species species = id == null || ally.species().isEmpty() ? null : PokemonSpecies.INSTANCE.getByIdentifier(id);
            if (species == null) continue;
            y -= GAP + TILE_H;
            tile(g, row, species, y, partial, alpha);
            y -= NAME_H;
            name(g, mc.font, ally.name(), y, alpha);
        }
    }

    private static void tile(GuiGraphics g, Row row, Species species, float y, float partial, float alpha) {
        SvRaidAllies.Ally ally = row.ally;
        MutableComponent mon = ally.nickname().isEmpty() ? species.getTranslatedName() : Component.literal(ally.nickname());
        g.pose().pushPose();
        g.pose().translate(BattleOverlay.HORIZONTAL_INSET, y, 0);
        g.pose().scale(SCALE, SCALE, 1);
        try {
            CobblemonClient.INSTANCE.getBattleOverlay().drawBattleTile(g, 0f, 0f, partial, false, species, ally.level(), mon, gender(ally.gender()), status(ally.status()), row.state, null, alpha,
                    null, 1, row.hp, false, false, true, null, false, PokedexEntryProgress.UNREGISTERED);
        } catch (RuntimeException failure) {
            if (!failed) RaidDenPlus.LOGGER.warn("Couldn't draw a raid ally's battle tile", failure);
            failed = true;
        } finally {
            g.pose().popPose();
        }
    }

    private static void name(GuiGraphics g, Font font, String name, float y, float alpha) {
        g.pose().pushPose();
        g.pose().translate(BattleOverlay.HORIZONTAL_INSET + NAME_X, y + 0.5f, 0);
        g.pose().scale(NAME_SCALE, NAME_SCALE, 1);
        g.drawString(font, name, 0, 0, Mth.clamp(Math.round(alpha * 255f), 5, 255) << 24 | 0xFFFFFF, true);
        g.pose().popPose();
    }

    private static @Nullable PersistentStatus status(String id) {
        return !id.isEmpty() && Statuses.getStatus(id) instanceof PersistentStatus status ? status : null;
    }

    private static Gender gender(String name) {
        try {
            return Gender.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return Gender.GENDERLESS;
        }
    }
}

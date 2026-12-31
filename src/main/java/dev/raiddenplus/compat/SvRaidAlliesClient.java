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
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.*;

public final class SvRaidAlliesClient {
    private static final float SCALE = 0.75f;
    private static final float TILE_HEIGHT = BattleOverlay.COMPACT_TILE_HEIGHT * SCALE;
    private static final float TILE_GAP = 2;
    private static final float NAME_SCALE = 0.7f;
    private static final float NAME_HEIGHT = 7;
    private static final float NAME_X = 7;
    private static final float HEALTH_EASE_SPEED = 4f;
    private static final float MIN_HEALTH_SPEED = 0.15f;

    private static final class Row {
        SvRaidAllies.Ally ally;
        final FloatingState state = new FloatingState();
        float shownHealth;
    }

    private static List<Row> rows = List.of();
    private static boolean isSample;
    private static boolean tileFailed;
    private static long lastDrawnAt;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidAllies.AlliesPacket.TYPE, (payload, context) -> showAllies(payload));
        LeftWorld.onLeave(() -> {
            rows = List.of();
            isSample = false;
        });
    }

    static List<SvRaidAllies.Ally> getAllies() { return rows.stream().map(row -> row.ally).toList(); }

    private static void showAllies(SvRaidAllies.AlliesPacket payload) {
        List<Row> newRows = new ArrayList<>();
        for (SvRaidAllies.Ally ally : payload.allies()) {
            Row row = new Row();
            row.shownHealth = ally.healthShare();
            for (Row oldRow : rows) if (oldRow.ally.id().equals(ally.id()) && oldRow.ally.species().equals(ally.species())) row = oldRow;
            row.ally = ally;
            row.state.setCurrentAspects(new HashSet<>(ally.aspects()));
            newRows.add(row);
        }
        rows = newRows;
        isSample = payload.isSample();
    }

    static void draw(GuiGraphics graphics, float alpha) {
        long now = System.nanoTime();
        float seconds = 0f;
        if (lastDrawnAt != 0) seconds = (float) Math.min(0.1, (now - lastDrawnAt) / 1e9);
        lastDrawnAt = now;
        if (isSample) alpha = 1f;
        if (alpha < 0.05f) return;
        float y = SvRaidBattleLayout.getOwnTileTop();
        for (Row row : rows) {
            SvRaidAllies.Ally ally = row.ally;
            row.shownHealth = SvRaidHudClient.moveTowards(row.shownHealth, Mth.clamp(ally.healthShare(), 0f, 1f), MIN_HEALTH_SPEED,
                    HEALTH_EASE_SPEED, seconds);
            ResourceLocation id = ResourceLocation.tryParse(ally.species());
            Species species;
            if (id == null || ally.species().isEmpty()) species = null;
            else species = PokemonSpecies.INSTANCE.getByIdentifier(id);
            if (species == null) continue;
            y -= TILE_GAP + TILE_HEIGHT;
            drawTile(graphics, row, species, y, alpha);
            y -= NAME_HEIGHT;
            graphics.pose().pushPose();
            graphics.pose().translate(BattleOverlay.HORIZONTAL_INSET + NAME_X, y + 0.5f, 0);
            graphics.pose().scale(NAME_SCALE, NAME_SCALE, 1);
            graphics.drawString(Minecraft.getInstance().font, ally.name(), 0, 0,
                    Mth.clamp(Math.round(alpha * 255f), 5, 255) << 24 | 0xFFFFFF, true);
            graphics.pose().popPose();
        }
    }

    public static float getTop() {
        return SvRaidBattleLayout.getOwnTileTop() - rows.size() * (TILE_GAP + TILE_HEIGHT + NAME_HEIGHT);
    }

    private static void drawTile(GuiGraphics graphics, Row row, Species species, float y, float alpha) {
        SvRaidAllies.Ally ally = row.ally;
        MutableComponent name;
        if (ally.nickname().isEmpty()) name = species.getTranslatedName();
        else name = Component.literal(ally.nickname());
        Gender gender = Arrays.stream(Gender.values()).filter(each -> each.name().equals(ally.gender())).findFirst()
                .orElse(Gender.GENDERLESS);
        PersistentStatus status = null;
        if (!ally.status().isEmpty() && Statuses.getStatus(ally.status()) instanceof PersistentStatus persistent) {
            status = persistent;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(BattleOverlay.HORIZONTAL_INSET, y, 0);
        graphics.pose().scale(SCALE, SCALE, 1);
        try {
            CobblemonClient.INSTANCE.getBattleOverlay()
                    .drawBattleTile(graphics, 0f, 0f, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false), false, species,
                    ally.level(), name, gender, status, row.state, null, alpha, null, 1, row.shownHealth, false, false, true, null, false,
                    PokedexEntryProgress.UNREGISTERED);
        } catch (RuntimeException e) {
            if (!tileFailed) RaidDenPlus.LOGGER.warn("Couldn't draw a raid ally's battle tile", e);
            tileFailed = true;
        } finally {
            graphics.pose().popPose();
        }
    }
}

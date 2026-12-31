package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.pokemon.*;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Triple;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.*;

import static com.cobblemon.mod.common.api.gui.GuiUtilsKt.drawPosablePortrait;

final class PartyHud {
    private static boolean hasWarned;

    private static @Nullable Method moneyPosition;
    private static @Nullable Object moneyConfig;
    private static boolean moneyUnavailable;
    private static final int SLOT_SIZE = 20;
    private static final int SLOT_SPACING = SLOT_SIZE + 3;
    private static @Nullable FloatingState tileState;
    private static @Nullable String tileKey;
    private static float arrowSlot = -1;
    private static long arrowDrawnAt;
    private static long switchDeniedAt;

    private PartyHud() {}

    // CobbleDollars can show your money in the same corner as the moves
    static boolean isMoneyBottomRight() {
        if (moneyUnavailable) return false;
        try {
            if (moneyPosition == null) {
                Class<?> client = Class.forName("fr.harmex.cobbledollars.common.client.CobbleDollarsClient");
                moneyConfig = client.getMethod("getConfig").invoke(client.getField("INSTANCE").get(null));
                moneyPosition = moneyConfig.getClass().getMethod("getOverlayPosition");
            }
            return String.valueOf(moneyPosition.invoke(moneyConfig)).equalsIgnoreCase("BOTTOM_RIGHT");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            moneyUnavailable = true;
            return false;
        }
    }

    static void drawPartnerPanel(GuiGraphics graphics, MegaFightNet.State state, float partial) {
        if (state.partner().recalled() || state.partner().entity() < 0) return;

        Species species = null;
        if (ResourceLocation.tryParse(state.partner().species()) instanceof ResourceLocation id) {
            species = PokemonSpecies.getByIdentifier(id);
        }
        if (species == null) return;
        String newTileKey = state.partner().species() + "|" + state.partner().aspects();
        try {
            if (!newTileKey.equals(tileKey)) tileState = createPortraitState(state.partner().aspects());
            tileKey = newTileKey;
            CobblemonClient.INSTANCE.getBattleOverlay().drawBattleTile(graphics, MegaFightHud.LEFT_MARGIN,
                    graphics.guiHeight() - MegaFightHud.PARTY_ROW_HEIGHT - BattleOverlay.TILE_HEIGHT, partial, false, species,
                    state.partner().level(), state.partner().name().copy(), getGender(state.partner().gender()),
                    getStatus(state.partner().status()), tileState, new Triple<>(0x29 / 255f, 0x93 / 255f, 0xF9 / 255f), 1f, null,
                    Math.max(1, state.partner().maxHp()), (float) state.partner().hp(), false, false, false, null, true,
                    PokedexEntryProgress.OWNED);
        } catch (RuntimeException | LinkageError e) {
            if (!hasWarned) RaidDenPlus.LOGGER.warn("Mega fight: Cobblemon's battle tile couldn't be drawn", e);
            hasWarned = true;
        }
    }

    static FloatingState createPortraitState(String aspectList) {
        FloatingState state = new FloatingState();
        state.setCurrentAspects(aspectList.isEmpty() ? Set.of() : new HashSet<>(Arrays.asList(aspectList.split(","))));
        return state;
    }

    private static Gender getGender(String name) {
        try {
            return Gender.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Gender.GENDERLESS;
        }
    }

    private static @Nullable PersistentStatus getStatus(int id) {
        return switch (id) {
            case ZaDamage.PARALYSIS -> Statuses.PARALYSIS;
            case ZaDamage.SLEEP -> Statuses.SLEEP;
            case ZaDamage.FREEZE -> Statuses.FROZEN;
            case ZaDamage.BURN -> Statuses.BURN;
            case ZaDamage.POISON -> Statuses.POISON;
            default -> null;
        };
    }

    static float getSwitchWait(MegaFightNet.State state) {
        if (state.partner().recalled() || wouldRecall(state)) return state.waits().recall();
        return state.waits().switching();
    }

    static void onSwitchDenied() { switchDeniedAt = Util.getMillis(); }

    private static boolean wouldRecall(MegaFightNet.State state) {
        if (state.partner().entity() < 0) return false;
        List<MegaFightNet.Member> party = state.party();
        int pickedSlot = MegaFightClient.pickedSlot;
        return party.stream().filter(member -> member.maxHp() > 0 && !member.unfit()).count() <= 1 || pickedSlot < 0
                || pickedSlot >= party.size() || party.get(pickedSlot).current() || party.get(pickedSlot).unfit();
    }

    static void drawPartyRow(GuiGraphics graphics, Font font, MegaFightNet.State fightState, float partial) {
        List<MegaFightNet.Member> party = fightState.party();
        if (party.isEmpty()) return;

        long now = Util.getMillis();
        long sinceDenied = now - switchDeniedAt;
        int y = graphics.guiHeight() - MegaFightHud.PARTY_ROW_HEIGHT + 4;
        int startX = MegaFightHud.LEFT_MARGIN + Math.round(MoveDiamonds.getShakeOffset(sinceDenied));
        int pickedSlot = MegaFightClient.pickedSlot;
        ClientParty clientParty = getClientParty();
        RenderSystem.enableBlend();
        float levelScale = Math.min(0.75f, SLOT_SIZE / (float) font.width(Component.translatable("raid_den_plus.megafight.level", 100)));
        for (int i = 0; i < 6; i++) {
            int x = startX + i * SLOT_SPACING;
            if (i >= party.size() || party.get(i).maxHp() <= 0) {
                drawSlotFrame(graphics, x, y, 0x50, 0x9C9C9C, 0x6A6A6A);
                continue;
            }
            MegaFightNet.Member member = party.get(i);
            boolean cantSwitch = member.unfit() || member.current() && (fightState.ails() & TrainerStatuses.TRAPPED) != 0;
            if (cantSwitch) drawSlotFrame(graphics, x, y, 0xFF, 0xD25050, 0x9E3030);
            else if (member.current()) drawSlotFrame(graphics, x, y, 0xFF, 0xF2F2F2, 0xB4B4B4);
            else drawSlotFrame(graphics, x, y, 0xFF, 0x9C9C9C, 0x6A6A6A);
            Pokemon pokemon = clientParty == null ? null : clientParty.get(i);
            if (pokemon != null) {
                FloatingState portraitState = MegaFightHud.SLOT_STATES.computeIfAbsent(pokemon.getUuid(), id -> new FloatingState());
                portraitState.setCurrentAspects(pokemon.getAspects());
                drawPortrait(graphics, pokemon.getSpecies(), pokemon.getForm(), portraitState, x + 2, y + 2, SLOT_SIZE - 4, partial,
                        cantSwitch ? 0.35f : 1f);
                Component level = Component.translatable("raid_den_plus.megafight.level", pokemon.getLevel());
                HudDrawing.drawText(graphics, font, level, x + SLOT_SIZE / 2f - (float) font.width(level) * levelScale / 2f,
                        y + SLOT_SIZE + 2, levelScale, 0, member.unfit() ? 0xA0A0A0 : 0xFFFFFF, true);
            }
            if (i != pickedSlot) continue;
            float wait = getSwitchWait(fightState);
            if (wait > 0) {
                int fullWait = MegaFight.SWITCH_COOLDOWN;
                if (fightState.partner().recalled()) fullWait = MegaFight.RECALL_RETURN_TICKS;
                else if (wouldRecall(fightState)) fullWait = MegaFight.RECALL_COOLDOWN;
                MoveDiamonds.drawCooldown(graphics, x + SLOT_SIZE / 2, y + SLOT_SIZE / 2, SLOT_SIZE / 2 - 2,
                        Mth.clamp(wait / (fullWait / 20f), 0, 1), Float.MAX_VALUE);
                Component secondsLeft = HudDrawing.formatSeconds(wait);
                HudDrawing.drawText(graphics, font, secondsLeft, x + SLOT_SIZE / 2f,
                        y + SLOT_SIZE / 2f - font.lineHeight * 0.75f / 2f + 0.5f, 0.75f, -font.width(secondsLeft) / 2, 0xFFFFFF, true);
            }
            if (sinceDenied < MegaFightHud.SHAKE_MS) {
                graphics.fill(x + 2, y + 2, x + SLOT_SIZE - 2, y + SLOT_SIZE - 2,
                        Math.round(0x90 * (1 - sinceDenied / (float) MegaFightHud.SHAKE_MS)) << 24 | 0xE0383E);
            }
        }

        if (pickedSlot < 0 || pickedSlot >= 6) return;
        if (arrowSlot < 0) arrowSlot = pickedSlot;
        else arrowSlot = arrowSlot + (pickedSlot - arrowSlot) * Math.min(1f, (now - arrowDrawnAt) / 1000f * 18);
        arrowDrawnAt = now;
        HudDrawing.drawTexture(graphics, HudDrawing.getCobblemonTexture("arrow_pointer_up"),
                startX + arrowSlot * SLOT_SPACING + SLOT_SIZE / 2f - 4.25f, y + SLOT_SIZE + 10, 8.5f, 5, 0, 17, 10, 17);
    }

    private static void drawSlotFrame(GuiGraphics graphics, int x, int y, int alpha, int light, int dark) {
        int alphaBits = alpha << 24;
        int edge = alphaBits | 0x2F2F2F;
        int right = x + SLOT_SIZE;
        int bottom = y + SLOT_SIZE;
        graphics.fill(x + 1, y, right - 1, y + 1, edge);
        graphics.fill(x + 1, bottom - 1, right - 1, bottom, edge);
        graphics.fill(x, y + 1, x + 1, bottom - 1, edge);
        graphics.fill(right - 1, y + 1, right, bottom - 1, edge);
        graphics.fill(x + 1, y + 1, right - 1, y + 2, alphaBits | light);
        graphics.fill(x + 1, y + 2, x + 2, bottom - 1, alphaBits | light);
        graphics.fill(x + 2, bottom - 2, right - 1, bottom - 1, alphaBits | dark);
        graphics.fill(right - 2, y + 2, right - 1, bottom - 2, alphaBits | dark);
        graphics.fill(x + 2, y + 2, right - 2, bottom - 2, alphaBits | 0x3B3B3F);
    }

    static void drawPortrait(GuiGraphics graphics, Species species, FormData form, FloatingState state, int x, int y, int size,
            float partial, float brightness) {
        float scale = size / 21f;
        PoseStack pose = graphics.pose();
        graphics.enableScissor(x, y, x + size, y + size);
        pose.pushPose();
        pose.translate(x + size / 2f - 0.5f, y - 12 * scale, 0);
        pose.scale(scale, scale, 1f);
        try {
            drawPosablePortrait(species.getResourceIdentifier(), pose, 13f, form.getBaseScale(), false, state, partial, 0f, 0f, 0f, 0f, 0f,
                    false, brightness, brightness, brightness, 1f);
        } catch (RuntimeException | LinkageError e) {
            if (!hasWarned) RaidDenPlus.LOGGER.warn("Mega fight: a portrait couldn't be drawn", e);
            hasWarned = true;
        }
        pose.popPose();
        graphics.disableScissor();
    }

    static @Nullable ClientParty getClientParty() {
        try {
            return CobblemonClient.INSTANCE.getStorage().getParty();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}

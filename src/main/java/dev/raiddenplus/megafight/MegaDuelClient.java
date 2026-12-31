package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.config.RaidsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MegaDuelClient {
    private static final int SETTING_CHECK_TICKS = 40;

    private static final Map<Integer, Size> SIZES = new HashMap<>();
    private static int bossId = -1;
    private static int playerCount;
    private static int ticksSinceCheck;
    private static @Nullable Boolean sentSetting;

    private MegaDuelClient() {}

    static void register() {
        KnockoutFx.register();
        ClientPlayNetworking.registerGlobalReceiver(MegaDuel.DuelStatePacket.TYPE, (payload, context) -> {
            bossId = payload.bossId();
            playerCount = payload.playerCount();
            bossBar = null;
            if (playerCount > 0) return;
            SvRaidIntroClient.leave();
            if (!payload.won()) MegaFightMusic.stopSoon();
        });

        ClientPlayNetworking.registerGlobalReceiver(MegaDuel.BossBarPacket.TYPE, (payload, context) -> bossBar = payload);
        LeftWorld.onLeave(() -> {
            bossId = -1;
            playerCount = 0;
            sentSetting = null;
        });
        ClientTickEvents.END_CLIENT_TICK.register(MegaDuelClient::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.getConnection() == null || mc.player == null || sentSetting != null && ++ticksSinceCheck < SETTING_CHECK_TICKS) return;
        ticksSinceCheck = 0;
        RaidsConfig.reloadIfChanged();
        boolean wantsZaBattle = RaidsConfig.zaBattleInMegaRaid().isOn();
        if (sentSetting != null && sentSetting == wantsZaBattle || !ClientPlayNetworking.canSend(MegaChoice.Wants.TYPE)) return;
        sentSetting = wantsZaBattle;
        ClientPlayNetworking.send(new MegaChoice.Wants(wantsZaBattle));
    }

    private static MegaDuel.@Nullable BossBarPacket bossBar;

    public static boolean isBarShown() {
        return isActive() && bossBar != null && CobblemonClient.INSTANCE.getBattle() != null;
    }

    static void renderBar(GuiGraphics graphics, Minecraft mc) {
        MegaDuel.BossBarPacket bar = bossBar;
        RenderSystem.enableBlend();
        int bottom = MegaBossBar.drawBossBar(graphics, mc, bar.name(), bar.hp(), 0, 0);
        graphics.setColor(1f, 1f, 1f, 1f);
        SvRaidHudClient.drawStatBoxes(graphics, bar.statStages(), bar.status(), bottom + 2);
        RenderSystem.disableBlend();
    }

    public static boolean isActive() { return playerCount > 0; }
    public static int getPlayerCount() { return playerCount; }
    static boolean isBoss(Entity entity) { return isActive() && entity.getId() == bossId; }

    public static @Nullable Vec3 getBossPos() {
        Entity entity = null;
        if (isActive() && Minecraft.getInstance().level != null) entity = Minecraft.getInstance().level.getEntity(bossId);
        if (entity == null) return null;
        return entity.position();
    }

    public static double[] getDrawnSize(PokemonEntity entity) {
        List<Object> appearance = List.of(entity.getPokemon().getSpecies().getName(), entity.getPokemon().getAspects(),
                entity.getPokemon().getScaleModifier());
        Size size = SIZES.get(entity.getId());
        if (size == null || !size.appearance.equals(appearance)) {
            if (SIZES.size() > 64) SIZES.clear();
            SIZES.put(entity.getId(), size = new Size(appearance,
                    new double[]{Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity)), Math.max(0.6, entity.getBbWidth())}));
        }

        if (entity.tickCount >= size.nextMeasureTick) {
            size.nextMeasureTick = entity.tickCount + 10;
            double[] extents = MegaEntranceClient.measureExtents(entity, entity.yBodyRot);
            if (extents != null) {
                size.heightAndWidth[0] = Math.max(size.heightAndWidth[0], Math.ceil(extents[3] * 2) / 2);
                size.heightAndWidth[1] = Math.max(size.heightAndWidth[1],
                        Math.ceil(Math.max(extents[2], 0.7 * Math.max(extents[0], extents[1])) * 4) / 2);
            }
        }
        return size.heightAndWidth;
    }

    private static final class Size {
        final List<Object> appearance;
        final double[] heightAndWidth;
        int nextMeasureTick;

        Size(List<Object> appearance, double[] heightAndWidth) {
            this.appearance = appearance;
            this.heightAndWidth = heightAndWidth;
        }
    }

    public static boolean shouldKeepTheme() {
        return MegaArena.isInArena(Minecraft.getInstance().level)
                && (RaidMusic.isFightPlaying(MegaFightMusic.THEME) || RaidMusic.isFightPlaying(MegaFightMusic.WIN_THEME));
    }
}

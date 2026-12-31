package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class KnockoutFx {
    private static final double MAX_SECONDS = 6;
    private static final double LEAK_GROW_SECONDS = 0.8;
    private static final KnockoutScene SCENE = new KnockoutScene();
    private static int bossId;
    private static int stage;
    private static double stageStart;
    private static boolean failed;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaKnockouts.KnockoutPacket.TYPE,
                (payload, context) -> context.client().execute(() -> {
            bossId = payload.boss();
            stage = payload.stage();
            stageStart = StormShow.getSeconds();
            failed = false;
        }));
        LeftWorld.onLeave(() -> stage = 0);
        WorldRenderEvents.LAST.register(KnockoutFx::draw);
    }

    private static double getLeakStrength(double time) {
        double grown = Mth.clamp((time - KnockoutScene.FIRST_BURST_TIME) / LEAK_GROW_SECONDS, 0, 1);
        return switch (stage) {
            case MegaKnockouts.SECOND -> grown;
            case MegaKnockouts.THIRD -> 1 + grown;
            case MegaKnockouts.LAST -> 2;
            default -> 0;
        };
    }

    private static void draw(WorldRenderContext ctx) {
        if (stage == 0 || failed) return;

        Minecraft mc = Minecraft.getInstance();
        if (!MegaDuelClient.isActive() || mc.level == null) {
            stage = 0;
            return;
        }
        if (!(mc.level.getEntity(bossId) instanceof PokemonEntity mon) || mon.isRemoved() || mon.isInvisible()) return;
        try {
            double now = StormShow.getSeconds();
            double time = now - stageStart;
            double leak = getLeakStrength(time);
            if (time > MAX_SECONDS && leak <= 0) return;
            Vec3 pos = UserMoves.getDrawnPos(mon, ctx.tickCounter().getGameTimeDeltaPartialTick(false));
            double[] drawnSize = MegaDuelClient.getDrawnSize(mon);
            SCENE.draw(time > MAX_SECONDS ? 0 : stage, time, leak, now % 100_000,
                    new KnockoutScene.Boss(pos.x, pos.y, pos.z, drawnSize[0], drawnSize[1] / 2, bossId & 255),
                    ScenePen.toArray(ctx.camera().getPosition()));
            SCENE.pixels.draw("mega_evolve_light", ScenePen.TEXTURE, RaidRender.Blend.TRANSLUCENT, 1);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a Mega raid's knock-out stage, so they show no energy", e);
        }
    }
}

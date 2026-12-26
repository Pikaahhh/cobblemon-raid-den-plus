package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Draws the knock-out stages' Mega Energy in the world. */
final class KnockoutFx {
    private static final ResourceLocation TEXTURE = ResourceLocation.parse(MegaEvolveScene.TEXTURE);
    private static final double LONGEST = 6;
    private static final double COMES = 0.8;
    private static final KnockoutScene SCENE = new KnockoutScene();
    private static int boss = -1;
    private static int stage;
    private static double began;
    private static boolean failed;

    private KnockoutFx() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaKnockouts.Stage.TYPE, (payload, context) -> context.client().execute(() -> {
            boss = payload.boss();
            stage = payload.stage();
            began = now();
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(KnockoutFx::clear));
        WorldRenderEvents.LAST.register(KnockoutFx::draw);
    }

    private static void clear() {
        boss = -1;
        stage = 0;
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    private static double leak(double t) {
        double comes = Mth.clamp((t - KnockoutScene.BURST) / COMES, 0, 1);
        return stage == MegaKnockouts.SECOND ? comes : stage == MegaKnockouts.THIRD ? 1 + comes : stage == MegaKnockouts.LAST ? 2 : 0;
    }

    private static void draw(WorldRenderContext ctx) {
        if (stage == 0 || failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (!MegaDuelClient.on() || mc.level == null) {
            clear();
            return;
        }
        if (!(mc.level.getEntity(boss) instanceof PokemonEntity mon) || mon.isRemoved() || mon.isInvisible()) return;
        try {
            double t = now() - began;
            double leak = leak(t);
            if (t > LONGEST && leak <= 0) return;
            Vec3 cam = ctx.camera().getPosition();
            Vec3 at = UserMoves.at(mon, ctx.tickCounter().getGameTimeDeltaPartialTick(false));
            double[] drawn = MegaDuelClient.drawn(mon);
            SCENE.draw(t > LONGEST ? 0 : stage, t, leak, now() % 100_000,
                    new KnockoutScene.Boss(at.x, at.y, at.z, drawn[0], drawn[1] / 2, boss & 255), new double[]{cam.x, cam.y, cam.z});
            if (SCENE.batch.n > 0) {
                RaidRender.over(RaidRender.texColor("mega_evolve_light", TEXTURE, RaidRender.Blend.TRANSLUCENT, false),
                        to -> corners(SCENE.batch, to));
            }
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a Mega raid's knock-out stage, so they show no energy", e);
        }
    }

    private static void corners(EntranceFx.Batch b, VertexConsumer to) {
        for (int k = 0; k < b.n; k++) {
            to.addVertex(b.at[k * 5], b.at[k * 5 + 1], b.at[k * 5 + 2]).setUv(b.at[k * 5 + 3], b.at[k * 5 + 4]).setColor(b.colour[k]);
        }
    }
}

package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

/** Client side of the acts that are leaps, dashes and slams. */
final class ActsLeapClient {
    private static final double LOST = 3;
    private static final double SMALL = 1.1;
    private static final double LARGE = 2.4;
    private static final double FAR = BodySlamAct.HIGH;
    private static final double PIXEL = 1 / 8.0;
    private static final int ORDER = 33;
    private static final double LOOKS = 2;

    private static final Watch WATCH = new Watch();

    private ActsLeapClient() {
    }

    static void add() {
        watch("dig", "bravebird", "bodyslam", "leafblade", "firstimpression", "closecombat");
        RaidRender.collect(false, WATCH::submit);
    }

    static void watch(String... moves) {
        for (String move : moves) {
            BossActsClient.add(move, WATCH);
        }
    }

    private static final class Watch implements BossActsClient.View {
        private int flags;
        private int user = -1;
        private double floor, until;

        @Override
        public void handle(MegaFightNet.Fx fx) {
            flags = fx.target() == LeapAct.OFF ? 0 : fx.flags();
            user = fx.user();
            floor = fx.y();
            until = HandFxClient.now() + fx.ticks() / 20.0 + LOST;
        }

        @Override
        public void clear() {
            flags = 0;
        }

        private boolean on(int flag) {
            return (flags & flag) != 0 && HandFxClient.now() < until;
        }

        @Override
        public boolean still() {
            return on(LeapAct.STILL);
        }

        @Override
        public @Nullable Vec3 focus() {
            Entity e = on(LeapAct.GROUND) && Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getEntity(user) : null;
            if (e == null) return null;
            Vec3 at = e.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
            return new Vec3(at.x, floor + LOOKS, at.z);
        }

        private void submit(RenderLevelStageEvent ctx) {
            Vec3 at = focus();
            if (at == null || !MegaFightClient.active()) return;
            Entity e = Minecraft.getInstance().level.getEntity(user);
            double near = 1 - Mth.clamp((e.getPosition(ctx.getPartialTick().getGameTimeDeltaPartialTick(false)).y - floor) / FAR, 0, 1);
            Vec3 cam = ctx.getCamera().getPosition();
            int alpha = near > 0.75 ? 190 : near > 0.4 ? 160 : 130;
            RaidRender.submit(ORDER,
                    RaidRender.texColor("ruin_core_blend", RaidDenPlus.id("textures/mega_fx/ruin_core.png"), RaidRender.Blend.TRANSLUCENT,
                            false),
                    out -> disc(out, at.x - cam.x, floor + 0.03 - cam.y, at.z - cam.z, Mth.lerp(near, SMALL, LARGE),
                            alpha << 24 | 0x0C0A10));
        }

        private static void disc(VertexConsumer out, double x, double y, double z, double radius, int argb) {
            int n = (int) Math.round(radius / PIXEL);
            for (int row = -n; row < n; row++) {
                double off = (row + 0.5) / n;
                double wide = Math.round(Math.sqrt(1 - off * off) * n) * PIXEL;
                double z0 = z + row * PIXEL;
                double z1 = z0 + PIXEL;
                if (wide <= 0) continue;
                corner(out, x - wide, y, z0, argb);
                corner(out, x - wide, y, z1, argb);
                corner(out, x + wide, y, z1, argb);
                corner(out, x + wide, y, z0, argb);
            }
        }

        private static void corner(VertexConsumer out, double x, double y, double z, int argb) {
            out.addVertex((float) x, (float) y, (float) z).setUv(0.5f / 64, 0.5f / 64).setColor(argb);
        }
    }
}

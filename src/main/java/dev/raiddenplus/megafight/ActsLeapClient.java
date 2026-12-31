package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;

final class ActsLeapClient implements BossActsClient.View {
    private static final double EXTRA_SECONDS = 3;
    private static final double MIN_SHADOW_RADIUS = 1.1;
    private static final double MAX_SHADOW_RADIUS = 2.4;
    private static final double FOCUS_HEIGHT = 2;
    private int flags;
    private int userId = -1;
    private double floorY;
    private double activeUntil;

    private ActsLeapClient() {}

    static void register() {
        ActsLeapClient view = new ActsLeapClient();
        for (String move : new String[]{"dig", "bravebird", "bodyslam", "leafblade", "firstimpression", "closecombat", "aquajet", "takedown",
                "drillrun", "flareblitz", "fakeout", "meteormash", "psychocut", "bulletpunch", "crabhammer"}) {
            BossActsClient.addView(move, view);
        }
        RaidRender.addCollector(false, view::submitShadow);
    }

    @Override
    public void handle(MegaFightNet.Fx fx) {
        flags = fx.target() == LeapAct.OFF ? 0 : fx.flags();
        userId = fx.user();
        floorY = fx.y();
        activeUntil = HandFxClient.now() + fx.ticks() / 20.0 + EXTRA_SECONDS;
    }

    @Override public void clear() { flags = 0; }
    @Override public boolean keepsCameraStill() { return hasFlag(LeapAct.FLAG_STILL); }
    private boolean hasFlag(int flag) { return (flags & flag) != 0 && HandFxClient.now() < activeUntil; }

    @Override
    public @Nullable Vec3 getFocus() {
        if (!hasFlag(LeapAct.FLAG_GROUND) || !(ActView.getEntity(userId) instanceof Entity boss)) return null;
        Vec3 pos = boss.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
        return new Vec3(pos.x, floorY + FOCUS_HEIGHT, pos.z);
    }

    private void submitShadow(WorldRenderContext context) {
        Vec3 focusPos = getFocus();
        Vec3 cameraPos = context.camera().getPosition();
        if (focusPos == null || !MegaFightClient.isActive() || !(ActView.getEntity(userId) instanceof Entity boss)) return;
        double height = boss.getPosition(context.tickCounter().getGameTimeDeltaPartialTick(false)).y - floorY;
        double nearness = 1 - clamp01(height / BodySlamAct.HANG_HEIGHT);
        double radius = Mth.lerp(nearness, MIN_SHADOW_RADIUS, MAX_SHADOW_RADIUS);
        int alpha;
        if (nearness > 0.75) alpha = 190;
        else if (nearness > 0.4) alpha = 160;
        else alpha = 130;
        Vec3 pos = new Vec3(focusPos.x, floorY + 0.03, focusPos.z);
        RaidRender.submit(ActsPainter.ORDER_GROUND, ActsPainter.getWhiteType(),
                consumer -> new PlainPen(consumer, cameraPos).drawRound(pos, radius, 1 / 8.0, new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                0x0C0A10, alpha));
    }
}

package dev.raiddenplus.maxmove;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the Max Moves that are playing (MaxMovesClient.RUNS) each frame, through RaidRender after the entities. MaxMoveFx's quads
 * come from textures/max_move/atlas.png, with animated cells stepped on each move's own clock (Move.play): the blended ones sorted
 * back to front, then the additive ones (source alpha times colour, like vanilla lightning). Full bright, depth tested against the
 * world, no depth written. A move whose drawing throws is dropped and the rest carry on.
 */
final class MaxMoveRenderer {
    private MaxMoveRenderer() {
    }

    /** Position, texture and colour on the atlas, both sides, depth tested with no depth write; blended normally or added as light. */
    private static RenderType type(boolean add) {
        return RaidRender.texColor(add ? "max_move_add" : "max_move_blend", RaidDenPlus.id("textures/max_move/atlas.png"),
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
    }

    /** One quad, camera-relative. */
    private record Quad(float[] p, float[] uv, int argb, float dist) {
    }

    static void submit(RenderLevelStageEvent ctx) {
        if (MaxMovesClient.RUNS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = ctx.getCamera();
        Vec3 cam = camera.getPosition();
        Vector3f fwd = new Vector3f(camera.getLookVector()), up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(fwd).cross(up).normalize();
        float partial = ctx.getPartialTick().getGameTimeDeltaPartialTick(false);
        List<Quad> blend = new ArrayList<>(), add = new ArrayList<>();
        MaxMoveFx.Sink sink = (p, uv, argb, glow) -> {
            float[] q = new float[12];
            float mx = 0, my = 0, mz = 0;
            for (int k = 0; k < 4; k++) {
                q[k * 3] = (float) (p[k * 3] - cam.x);
                q[k * 3 + 1] = (float) (p[k * 3 + 1] - cam.y);
                q[k * 3 + 2] = (float) (p[k * 3 + 2] - cam.z);
                mx += q[k * 3];
                my += q[k * 3 + 1];
                mz += q[k * 3 + 2];
            }
            (glow ? add : blend).add(new Quad(q, uv, argb, mx * mx + my * my + mz * mz));
        };
        MaxMoveFx.Painter painter = new MaxMoveFx.Painter(sink, new double[]{cam.x, cam.y, cam.z}, new double[]{right.x(), right.y(), right.z()},
                new double[]{up.x(), up.y(), up.z()});
        for (MaxMovesClient.Run r : new ArrayList<>(MaxMovesClient.RUNS)) {
            try {
                r.move.play(MaxMovesClient.scene(r, partial), r.t(), painter);
            } catch (RuntimeException e) {
                MaxMovesClient.RUNS.remove(r);
                RaidDenPlus.LOGGER.error("Max Move effect {} failed and was stopped", r.move.name, e);
            }
        }
        blend.sort((a, b) -> Float.compare(b.dist, a.dist));
        draw(ctx, blend, false, 30);
        draw(ctx, add, true, 31);
    }

    private static void draw(RenderLevelStageEvent ctx, List<Quad> quads, boolean add, int order) {
        if (quads.isEmpty()) return;
        RaidRender.submit(order, type(add), out -> {
            for (Quad q : quads)
                for (int k = 0; k < 4; k++)
                    out.addVertex(q.p[k * 3], q.p[k * 3 + 1], q.p[k * 3 + 2]).setUv(q.uv[k * 2], q.uv[k * 2 + 1]).setColor(q.argb);
        });
    }
}

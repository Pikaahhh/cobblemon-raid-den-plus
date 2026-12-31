package dev.raiddenplus.maxmove;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

final class MaxMoveRenderer {
    private record Quad(float[] corners, float[] uv, int argb, float distance) {}

    private MaxMoveRenderer() {}

    static void submit(WorldRenderContext context) {
        submitMoves(context, false);
        submitMoves(context, true);
    }

    private static void submitMoves(WorldRenderContext context, boolean isOld) {
        List<MaxMovesClient.RunningMove> runs = MaxMovesClient.RUNS.stream().filter(run -> run.isOld == isOld).toList();
        if (runs.isEmpty() || Minecraft.getInstance().level == null) return;

        Vec3 cameraPos = context.camera().getPosition();
        Vector3f up = context.camera().getUpVector();
        Vector3f right = new Vector3f(context.camera().getLookVector()).cross(up).normalize();
        double[] eye = {cameraPos.x, cameraPos.y, cameraPos.z};
        List<Quad> solidQuads = new ArrayList<>();
        List<Quad> glowingQuads = new ArrayList<>();
        MaxMoveFx.Sink sink = (corners, uv, argb, isGlowing) -> {
            float[] cameraCorners = new float[12];
            float[] middle = new float[3];
            for (int index = 0; index < 12; index++) {
                cameraCorners[index] = (float) (corners[index] - eye[index % 3]);
                middle[index % 3] += cameraCorners[index];
            }
            (isGlowing ? glowingQuads : solidQuads).add(new Quad(cameraCorners, uv, argb,
                    middle[0] * middle[0] + middle[1] * middle[1] + middle[2] * middle[2]));
        };
        MaxMoveFx.Painter painter = new MaxMoveFx.Painter(isOld ? OldMaxMoves.createOldAtlasSink(sink) : sink, eye,
                new double[]{right.x, right.y, right.z}, new double[]{up.x, up.y, up.z});
        for (MaxMovesClient.RunningMove run : runs) {
            try {
                run.move.draw(MaxMovesClient.createScene(run, context.tickCounter().getGameTimeDeltaPartialTick(false), false),
                        run.getTime(), painter);
            } catch (RuntimeException e) {
                MaxMovesClient.RUNS.remove(run);
                RaidDenPlus.LOGGER.error("Max Move effect {} failed and was stopped", run.move.name, e);
            }
        }

        // Furthest first so the close ones end up on top, light can go in any order
        solidQuads.sort((a, b) -> Float.compare(b.distance, a.distance));
        draw(solidQuads, false, isOld);
        draw(glowingQuads, true, isOld);
    }

    private static void draw(List<Quad> quads, boolean isGlowing, boolean isOld) {
        if (quads.isEmpty()) return;

        int order = isGlowing ? 31 : 30;
        String typeName = isOld ? "max_move_old" : "max_move";
        String blendName = isGlowing ? "_add" : "_blend";
        String path = isOld ? OldMaxMoves.ATLAS : "textures/max_move/atlas.png";
        RaidRender.Blend blend = isGlowing ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT;
        RaidRender.submit(order, RaidRender.getTexColorType(typeName + blendName,
                RaidDenPlus.id(path),
                blend, false), out -> {
            for (Quad quad : quads) {
                for (int corner = 0; corner < 4; corner++) {
                    out.addVertex(quad.corners[corner * 3], quad.corners[corner * 3 + 1], quad.corners[corner * 3 + 2])
                            .setUv(quad.uv[corner * 2], quad.uv[corner * 2 + 1]).setColor(quad.argb);
                }
            }
        });
    }
}

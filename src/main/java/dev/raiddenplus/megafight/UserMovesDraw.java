package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/** What UserMovesMixin draws a moved Pokémon with. */
public final class UserMovesDraw {
    private static final double SHADOW_GONE = 8;
    public static double shadowX, shadowZ;

    private UserMovesDraw() {
    }

    public static @Nullable Boolean seen(Entity e) {
        UserPath.Pose p = UserMoves.pose(e);
        return p == null ? null : !p.hidden();
    }

    public static boolean moved(Entity e) {
        return UserMoves.pose(e) != null;
    }

    static void move(UserPath.Pose p, double[] faces, float high, PoseStack pose) {
        pose.translate(p.x(), p.y(), p.z());
        if (p.pitch() != 0 || p.turn() != 0) {
            pose.translate(0, high / 2, 0);
            if (p.pitch() != 0) {
                pose.mulPose(new Quaternionf().rotationAxis((float) p.pitch(), (float) faces[1], 0, (float) -faces[0]));
            }
            if (p.turn() != 0) pose.mulPose(new Quaternionf().rotationY((float) p.turn()));
            pose.translate(0, -high / 2, 0);
        }
        if (p.wide() == 1 && p.tall() == 1 && p.deep() == 1) return;
        float way = p.deep() == p.wide() ? 0 : (float) Math.atan2(faces[0], faces[1]);
        if (way != 0) pose.mulPose(new Quaternionf().rotationY(way));
        pose.scale((float) p.wide(), (float) p.tall(), (float) p.deep());
        if (way != 0) pose.mulPose(new Quaternionf().rotationY(-way));
    }

    public static void move(Entity e, PoseStack pose) {
        UserPath.Pose p = UserMoves.pose(e);
        if (p != null) move(p, UserMoves.faces(e), e.getBbHeight(), pose);
    }

    public static float shadow(Entity e) {
        UserPath.Pose p = UserMoves.pose(e);
        if (p == null) return 1;
        double deep = p.y() < 0 ? 1 + p.y() / Math.max(0.3, e.getBbHeight() * 0.5) : 1 - p.y() / SHADOW_GONE;
        return p.hidden() ? 0 : (float) (Math.max(0, Math.min(1, deep)) * Math.min(1, p.wide()));
    }

    public static void under(Entity e, PoseStack pose) {
        UserPath.Pose p = UserMoves.pose(e);
        if (p == null) return;
        shadowX = p.x();
        shadowZ = p.z();
        pose.translate(p.x(), 0, p.z());
    }

    public static void done() {
        shadowX = shadowZ = 0;
    }
}

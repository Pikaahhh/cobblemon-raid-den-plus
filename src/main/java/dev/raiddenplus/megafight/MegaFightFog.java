package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** What stands behind a Rogue Mega fight, drawn before the entities. */
public final class MegaFightFog {
    private static final float OPEN_START = 28;
    private static final float OPEN_END = 80;
    private static final float DARK_START = 14;
    private static final float DARK_END = 48;
    static final int ORDER_SKY = -60;
    static final int ORDER_FADE = -58;
    static final int ORDER_LIGHT = -57;
    static final int ORDER_SHADOW = -56;
    static final int ORDER_HAZE = -55;
    private static final float HAZE_FOR = 4.5f;
    private static final double HAZE = 0.85;

    private MegaFightFog() {
    }

    static void register() {
        RaidRender.init();
        RaidRender.collect(true, MegaFightFog::collect);
        ArenaShadows.register();
    }

    public static boolean active() {
        return Minecraft.getInstance().level != null && active(Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    public static boolean active(Camera camera) {
        return Minecraft.getInstance().level != null && (MegaFightClient.active() || MegaArena.in(Minecraft.getInstance().level));
    }

    public static float[] fogColour(Camera camera) {
        MegaFlameWall.Place p = MegaFlameWall.place(camera.getPosition());
        float[] c = (p == null ? MegaArena.ALL.get(0) : p.look()).fog.clone();
        for (int i = 0; i < 3; i++) {
            c[i] *= lit();
        }
        return c;
    }

    static float lit() {
        return (float) ArenaMesh.lit(MegaDefeatClient.dark());
    }

    public static float fogStart() {
        MegaArena arena = MegaArena.here(Minecraft.getInstance().level);
        return Mth.lerp(MegaDefeatClient.dark(), arena != null ? arena.fogStart : OPEN_START, DARK_START);
    }

    public static float fogEnd() {
        MegaArena arena = MegaArena.here(Minecraft.getInstance().level);
        return Mth.lerp(MegaDefeatClient.dark(), arena != null ? arena.fogEnd : OPEN_END, DARK_END);
    }

    static float size(Entity boss) {
        return Mth.clamp(boss.getBbHeight() / HAZE_FOR, 0.5f, 1.5f);
    }

    private static void collect(RenderLevelStageEvent ctx) {
        Vec3 cam = ctx.getCamera().getPosition();
        MegaFlameWall.Place p = MegaFlameWall.place(cam);
        if (p == null) return;
        float ox = (float) (p.x() - cam.x);
        float oy = (float) (p.y() - cam.y);
        float oz = (float) (p.z() - cam.z);
        RenderType sky = RaidRender.megaArea("mega_sky", MegaFlameWall.TEXTURE, RaidRender.Blend.NONE, false);
        RaidRender.submit(ORDER_SKY, sky, out -> ArenaMesh.sky(MegaFlameWall.sink(out), ox, oy, oz, p.radius()));
        if (p.arena()) {
            boolean open = p.look().open;
            if (!open) {
                RaidRender.submit(ORDER_FADE, MegaFlameWall.type(false),
                        out -> ArenaMesh.fade(MegaFlameWall.sink(out), ox, oy, oz, p.radius()));
            }
            float lit = lit();
            if (lit < 1) {
                RaidRender.submit(ORDER_FADE, MegaFlameWall.type(false),
                        out -> ArenaMesh.dim(MegaFlameWall.sink(out), ox, oy, oz, p.radius(), lit));
            }
            if (!open) {
                RaidRender.submit(ORDER_LIGHT, MegaFlameWall.type(true),
                        out -> ArenaMesh.light(MegaFlameWall.sink(out), ox, oy, oz, p.radius()));
            }
            double wet = p.look().wet;
            if (wet > 0) {
                RaidRender.submit(ORDER_LIGHT, MegaFlameWall.type(true),
                        out -> ArenaMesh.sheen(MegaFlameWall.sink(out), ox, oy, oz, p.radius(), wet));
            }
            ArenaShadows.collect(ctx, p);
        }
        Entity beaten = MegaDefeatClient.hazed();
        boolean fight = beaten == null && MegaFightClient.active();
        Entity boss = beaten != null ? beaten
                : fight ? Minecraft.getInstance().level.getEntity(MegaFightClient.state.boss()) : MegaEntranceClient.boss();
        if (boss == null) return;
        Vec3 at = boss.getPosition(ctx.getPartialTick().getGameTimeDeltaPartialTick(false)).subtract(cam);
        float size = size(boss);
        for (double left = beaten != null ? MegaDefeatClient.haze() : fight ? HAZE : MegaEntranceClient.haze(); left > 0; left--) {
            double strength = Math.min(1, left);
            RaidRender.submit(ORDER_HAZE, MegaFlameWall.type(true),
                    out -> ArenaMesh.haze(MegaFlameWall.sink(out), (float) at.x, oy, (float) at.z, size, strength));
        }
    }
}

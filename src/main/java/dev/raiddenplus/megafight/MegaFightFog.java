package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class MegaFightFog {
    private static final float FOG_START = 28;
    private static final float FOG_END = 80;
    private static final float DARK_FOG_START = 14;
    private static final float DARK_FOG_END = 48;

    static final int ORDER_SKY = -60;
    static final int ORDER_FADE = -58;
    static final int ORDER_LIGHT = -57;
    static final int ORDER_SHADOW = -56;
    static final int ORDER_HAZE = -55;

    private static final float HAZE_BOSS_HEIGHT = 4.5f;
    private static final double FIGHT_HAZE = 0.85;
    private static final StaticArenaMesh SKY_MESH = new StaticArenaMesh();
    private static final StaticArenaMesh FADE_MESH = new StaticArenaMesh();
    private static final StaticArenaMesh LIGHT_MESH = new StaticArenaMesh();
    private static final StaticArenaMesh SHEEN_MESH = new StaticArenaMesh();

    private MegaFightFog() {}

    static void register() {
        RaidRender.init();
        RaidRender.addCollector(true, MegaFightFog::drawArena);
        ArenaShadows.register();
    }

    public static boolean isActive() {
        return Minecraft.getInstance().level != null && isActive(Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    public static boolean isActive(Camera camera) {
        return Minecraft.getInstance().level != null && (MegaFightClient.isActive() || MegaArena.isInArena(Minecraft.getInstance().level));
    }

    public static float[] getFogColour(Camera camera) {
        ArenaCurtain.Place place = ArenaCurtain.findPlace(camera.getPosition());
        float[] colour = (place == null ? MegaArena.ALL.get(0) : place.look()).fog.clone();
        for (int i = 0; i < 3; i++) colour[i] *= getBrightness();
        return colour;
    }

    static float getBrightness() { return (float) ArenaMesh.getBrightness(MegaDefeatClient.getDarkness()); }

    public static float getFogStart() {
        MegaArena arena = MegaArena.getCurrent(Minecraft.getInstance().level);
        return Mth.lerp(MegaDefeatClient.getDarkness(), arena != null ? arena.fogStart : FOG_START, DARK_FOG_START);
    }

    public static float getFogEnd() {
        MegaArena arena = MegaArena.getCurrent(Minecraft.getInstance().level);
        return Mth.lerp(MegaDefeatClient.getDarkness(), arena != null ? arena.fogEnd : FOG_END, DARK_FOG_END);
    }

    static float getHazeSize(Entity boss) {
        return Mth.clamp(boss.getBbHeight() / HAZE_BOSS_HEIGHT, 0.5f, 1.5f);
    }

    private static void drawArena(WorldRenderContext context) {
        Vec3 camera = context.camera().getPosition();
        ArenaCurtain.Place place = ArenaCurtain.findPlace(camera);
        if (place == null) return;

        float centreX = (float) (place.x() - camera.x);
        float floorY = (float) (place.y() - camera.y);
        float centreZ = (float) (place.z() - camera.z);
        RenderType skyType = RaidRender.getMegaAreaType("mega_sky", ArenaCurtain.TEXTURE, RaidRender.Blend.NONE, false);
        SKY_MESH.submit(ORDER_SKY, skyType, place, vertices -> ArenaMesh.drawSky(vertices, place.radius()));
        if (place.inRaidArena()) {
            boolean isOpen = place.look().hasOpenSky;
            if (!isOpen) {
                FADE_MESH.submit(ORDER_FADE, ArenaCurtain.getRenderType(false), place,
                        vertices -> ArenaMesh.drawFloorFade(vertices, place.radius()));
            }
            float brightness = getBrightness();
            if (brightness < 1) {
                RaidRender.submit(ORDER_FADE, ArenaCurtain.getRenderType(false),
                        vertices -> ArenaMesh.drawFloorDim(ArenaCurtain.createSink(vertices), centreX, floorY, centreZ, place.radius(),
                        brightness));
            }
            if (!isOpen) {
                LIGHT_MESH.submit(ORDER_LIGHT, ArenaCurtain.getRenderType(true), place,
                        vertices -> ArenaMesh.drawFloorLight(vertices, place.radius()));
            }
            double wetness = place.look().wetness;
            if (wetness > 0) {
                SHEEN_MESH.submit(ORDER_LIGHT, ArenaCurtain.getRenderType(true), place,
                        vertices -> ArenaMesh.drawSheen(vertices, place.radius(), wetness));
            }
            ArenaShadows.collect(context, place);
        }

        Entity beatenBoss = MegaDefeatClient.getHazedEntity();
        boolean inFight = beatenBoss == null && MegaFightClient.isActive();
        Entity boss;
        if (beatenBoss != null) boss = beatenBoss;
        else if (inFight) boss = Minecraft.getInstance().level.getEntity(MegaFightClient.state.boss().entity());
        else boss = MegaEntranceClient.getBoss();
        if (boss == null) return;
        Vec3 pos = boss.getPosition(context.tickCounter().getGameTimeDeltaPartialTick(false)).subtract(camera);
        float size = getHazeSize(boss);
        for (double hazeLeft = beatenBoss != null ? MegaDefeatClient.getHaze() : inFight
                ? FIGHT_HAZE : MegaEntranceClient.getHaze(); hazeLeft > 0; hazeLeft--) {
            double strength = Math.min(1, hazeLeft);
            RaidRender.submit(ORDER_HAZE, ArenaCurtain.getRenderType(true),
                    vertices -> ArenaMesh.drawHaze(ArenaCurtain.createSink(vertices), (float) pos.x, floorY, (float) pos.z, size,
                    strength));
        }
    }
}

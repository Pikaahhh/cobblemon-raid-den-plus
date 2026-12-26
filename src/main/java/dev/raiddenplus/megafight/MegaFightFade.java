package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Fades a Pokémon that's still in the way in a Mega fight once the camera has done what it can. */
public final class MegaFightFade {
    private static final int[] STEPS = {0, 2, 4, 5, 6, 8, 10, 12, 14};
    private static final int BOSS = 10;
    private static final int BOSS_ACTS = 5;
    private static final int BOSS_ACTS_CLOSE = 8;
    private static final int PARTNER = 8;
    private static final int INSIDE = 12;
    private static final int ALL = 16;
    private static final long PASSES = 200;
    private static final long LAST = 200;
    private static final float BOSS_BACK_MS = 250;
    private static final double CLOSE = 3;
    private static final double GONE_FROM = 0.28;
    private static final double GONE_STAY = 0.16;
    private static final double THIN_FROM = 0.14;
    private static final double RUSHES = 0.35;
    private static final double AHEAD = 0.5;
    private static final int[] ORDER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    private static final double HOLE = 1 / 200.0;
    private static final double LENS = 1.4;
    private static final int LARGEST = 1024;
    private static final double PLAYER_FROM = 0.5;
    private static final double PLAYER_STAY = 0.3;
    private static final double LEANS = 0.2;
    private static final double BOSS_FROM = 0.4;
    private static final double BOSS_STAY = 0.25;
    private static final long PLAYER_WAIT = 150;
    private static final long BOSS_WAIT = 900;
    private static final float FADE_MS = 400;
    private static final float BACK_MS = 700;
    private static final float HIDDEN_MS = 120;
    private static final long LOOK_MS = 80;
    private static final double[] PLAYER_UP = {0.2, 0.6, 1.0, 1.4, 1.75};
    private static final double[] PLAYER_ACROSS = {-0.25, 0, 0.25};
    private static final double[] BOSS_UP = {0.1, 0.3, 0.5, 0.7, 0.9};
    private static final double[] BOSS_ACROSS = {-0.8, -0.4, 0, 0.4, 0.8};

    private static final class Fade {
        float out;
        int most;
        boolean player, boss, whole;
        boolean gone, close;
        long playerSince = -1;
        long bossSince = -1;
        double hides, fills;
        long goneSince = -1;
        long last;
        int cells;
    }

    private static final Map<Integer, Fade> FADES = new HashMap<>();
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();
    private static long last, looked;

    private MegaFightFade() {
    }

    private static final Set<Integer> NEAR = new HashSet<>();
    private static final Map<String, RenderType> TYPES = new HashMap<>();
    private static double away = 5;
    private static final double THINS = 4.5;
    private static final double ENDS = 1.8;
    private static final double THINS_SHARE = 0.92;
    private static final double ENDS_SHARE = 0.42;

    private static boolean fine() {
        return RaidRender.megaFade() != null && !ShaderPacks.on();
    }

    public static @Nullable RenderType drawn(int entity, ResourceLocation texture, RenderType own, boolean glows) {
        if (NEAR.isEmpty() || !NEAR.contains(entity) || !fine()) return null;
        boolean cull = !own.toString().contains("no_cull");
        return TYPES.computeIfAbsent(entity + "/" + cull + glows + texture, key -> RaidRender.megaFade(texture, cull, () -> {
            ShaderInstance shader = RaidRender.megaFade();
            if (shader == null) return;
            Fade fade = FADES.get(entity);
            double from = Math.min(THINS, away * THINS_SHARE);
            shader.safeGetUniform("Fade")
                    .set(fade == null ? 0 : fade.out, (float) away, (float) from, (float) Math.min(ENDS, away * ENDS_SHARE));
            shader.safeGetUniform("Dot")
                    .set((float) Math.max(1, Math.round(Minecraft.getInstance().getMainRenderTarget().height / 1300.0)));
            shader.safeGetUniform("Glows").set(glows ? 1 : 0);
        }));
    }

    static float[] edge(int entity) {
        if (!NEAR.contains(entity)) return new float[]{0.3f, 1, 1};
        Fade fade = FADES.get(entity);
        float from = (float) Math.min(THINS, away * THINS_SHARE);
        return new float[]{from, from + EDGE, fade == null ? 1 : fade.gone ? 0 : Mth.clamp(1 - fade.out / STEPS[2], 0, 1)};
    }

    private static final float EDGE = 3;

    static void register() {
        RenderStages.start(ctx -> frame(Minecraft.getInstance(), ctx.getCamera(), ctx.getPartialTick().getGameTimeDeltaPartialTick(true)));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            FADES.clear();
            NEAR.clear();
            TYPES.clear();
            for (ResourceLocation made : TEXTURES.values()) {
                Minecraft.getInstance().getTextureManager().release(made);
            }
            TEXTURES.clear();
        }));
    }

    private static void frame(Minecraft mc, Camera view, float partial) {
        Vec3 camera = view.getPosition();
        long now = Util.getMillis();
        float elapsed = Math.min(100, now - last);
        last = now;
        PokemonEntity boss = MegaFightCamera.on() ? MegaFightClient.boss() : null;
        NEAR.clear();
        if (boss == null || mc.player == null || mc.level == null) {
            FADES.clear();
            TYPES.clear();
            return;
        }
        away = Math.max(1, mc.player.getPosition(partial).add(0, 1, 0).distanceTo(camera));
        boolean looks = now - looked >= LOOK_MS;
        if (looks) looked = now;
        for (PokemonEntity e : PartnerSizesClient.near(mc)) {
            if (e != boss && !PartnerPlace.size(e).large()) continue;
            NEAR.add(e.getId());
            close(e, view, partial, e == boss ? mc.player.getPosition(partial) : null, now);
            if (looks) look(mc, e, boss, camera, partial, now);
        }
        for (Iterator<Map.Entry<Integer, Fade>> it = FADES.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, Fade> each = it.next();
            Fade fade = each.getValue();
            if (each.getKey() == boss.getId()) {
                thin(boss, fade, elapsed, now);
                if (!fade.player && !fade.gone && fade.fills <= 0 && fade.out <= 0) it.remove();
                continue;
            }
            boolean on = fade.close || fade.player && (fade.whole || now - fade.playerSince >= PLAYER_WAIT)
                    || fade.boss && now - fade.bossSince >= BOSS_WAIT;
            int most = fade.close ? INSIDE : fade.most;
            if (fade.gone) {
                fade.out = ALL;
            } else {
                fade.out = on && fade.out <= most
                        ? Math.min(most, fade.out + elapsed * 16 / (fade.whole || fade.close ? HIDDEN_MS : FADE_MS))
                        : Math.max(on ? most : 0, fade.out - elapsed * 16 / BACK_MS);
            }
            if (mc.level.getEntity(each.getKey()) == null || !fade.player && !fade.boss && !fade.gone && !fade.close && fade.out <= 0)
                it.remove();
        }
    }

    private static void thin(PokemonEntity boss, Fade fade, float elapsed, long now) {
        if (fade.gone) return;
        boolean acts = HandFxClient.acts(boss.getId()) || boss.getDelegate() instanceof PosableState state && Posing.on(state) != null;
        double hides = fade.player && now - fade.playerSince >= PLAYER_WAIT ? Mth.clamp((fade.hides - 0.2) / 0.6, 0, 1) : 0;
        double before = fine() ? 0 : Mth.clamp((fade.fills - THIN_FROM) / 0.4, 0, 1);
        double wants = Math.max(hides > 0 ? Math.max(4, hides * (acts ? BOSS_ACTS : BOSS)) : 0,
                before > 0 ? Math.max(4, before * (acts ? BOSS_ACTS_CLOSE : BOSS)) : 0);
        if (wants > 0 && wants >= fade.out - 1) fade.last = now;
        if (wants > fade.out) {
            fade.out = (float) Math.min(wants, fade.out + elapsed * 16 / (before > 0 ? HIDDEN_MS : FADE_MS));
        } else if (now - fade.last > LAST) {
            fade.out = (float) Math.max(wants, fade.out - elapsed * 16 / BOSS_BACK_MS);
        }
    }

    private static void close(PokemonEntity e, Camera view, float partial, @Nullable Vec3 player, long now) {
        Vec3 from = view.getPosition().subtract(UserMoves.at(e, partial));
        PartnerPlace.Size size = PartnerPlace.size(e);
        double far = Math.max(size.side(), Math.max(size.front(), size.back())) * 1.3 + CLOSE;
        Fade fade = FADES.get(e.getId());
        double fills = 0;
        Vec3 way = new Vec3(e.getX() - e.xo, e.getY() - e.yo, e.getZ() - e.zo);
        boolean rushes = way.lengthSqr() > RUSHES * RUSHES;
        if (rushes) far += way.length() * AHEAD;
        if (Math.hypot(from.x, from.z) < far && from.y > -CLOSE - 1 && from.y < size.high() * 1.3 + CLOSE && !e.isInvisible()) {
            BodyShape shape = BodyShape.of(e, partial);
            if (shape != null) {
                Vector3f look = view.getLookVector();
                Vector3f up = view.getUpVector();
                Vector3f left = view.getLeftVector();
                Vec3 ahead = new Vec3(look);
                Vec3 right = new Vec3(left).scale(-1);
                Vec3 over = new Vec3(up);
                fills = shape.fills(from, ahead, right, over, CLOSE);
                if (rushes) {
                    fills = Math.max(fills, shape.fills(from.subtract(way.scale(AHEAD)), ahead, right, over, CLOSE));
                }
                if (fade == null && fills >= THIN_FROM) FADES.put(e.getId(), fade = new Fade());
                if (fade != null && fade.cells == 0) fade.cells = cells(shape, from, e.getBbWidth() / 2);
            }
        }
        if (fade == null) return;
        if (fine()) {
            fade.fills = fills;
            fade.gone = fade.close = false;
            return;
        }
        if (player != null) {
            fade.fills = fills;
            Vec3 camera = view.getPosition();
            Vec3 at = UserMoves.at(e, partial);
            boolean past = at.subtract(camera).horizontalDistance() < player.subtract(camera).horizontalDistance();
            if (!rushes || !past || fills < GONE_FROM) {
                if (!rushes) fade.goneSince = -1;
                if (fade.gone) fade.out = BOSS;
                fade.gone = false;
                return;
            }
            if (fade.goneSince < 0) fade.goneSince = now;
            fade.gone = now - fade.goneSince < PASSES;
            if (!fade.gone) fade.out = Math.max(fade.out, BOSS_ACTS_CLOSE);
            return;
        }
        fade.gone = fills >= (rushes ? THIN_FROM : fade.gone ? GONE_STAY : GONE_FROM);
        fade.close = !fade.gone && fills >= THIN_FROM;
    }

    private static int cells(BodyShape shape, Vec3 from, double half) {
        double off = Math.max(1.5, Math.hypot(from.x, from.z) - half);
        return Mth.smallestEncompassingPowerOfTwo((int) Math.ceil(Mth.clamp(shape.across() / (HOLE * LENS * off) * 0.75, 16, LARGEST)));
    }

    public static boolean gone(int entity) {
        Fade fade = FADES.isEmpty() ? null : FADES.get(entity);
        return fade != null && fade.gone;
    }

    private static void look(Minecraft mc, PokemonEntity e, PokemonEntity boss, Vec3 camera, float partial, long now) {
        Vec3 at = UserMoves.at(e, partial);
        Vec3 from = camera.subtract(at);
        Vec3 feet = mc.player.getPosition(partial).subtract(at);
        double half = e.getBbWidth() / 2;
        boolean inside = Math.hypot(from.x, from.z) < half * 0.9 && from.y > 0 && from.y < e.getBbHeight();
        Fade fade = FADES.get(e.getId());
        BodyShape shape = null;
        boolean player = false;
        boolean hides = false;
        boolean whole = false;
        double share = 0;
        double tx = feet.x - from.x;
        double tz = feet.z - from.z;
        double far = Math.hypot(tx, tz);
        double more = Math.hypot(from.x, from.z) < far ? 0 : LEANS;
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        PartnerPlace.Size size = PartnerPlace.size(e);
        PartnerPlace.Size core = e == boss ? size.core() : null;
        if (far > 0.1 && -(from.x * tx + from.z * tz) / far < far + size.back() + size.front() && Math.abs(from.x * tz - from.z * tx)
                / Math.max(0.1, far) < Math.max(size.side(), Math.max(size.front(), size.back())) + 0.3) {
            shape = BodyShape.of(e, partial);
            if (shape != null) {
                int hidden = 0;
                for (double up : PLAYER_UP) {
                    for (double across : PLAYER_ACROSS) {
                        if (shape.between(from, feet.add(-tz / far * across, up, tx / far * across), yaw, core)) hidden++;
                    }
                }
                share = hidden / (double) (PLAYER_UP.length * PLAYER_ACROSS.length);
                player = hidden >= (more + (fade != null && fade.player ? PLAYER_STAY : PLAYER_FROM)) * PLAYER_UP.length
                        * PLAYER_ACROSS.length;
                whole = e != boss && player && hidden == PLAYER_UP.length * PLAYER_ACROSS.length;
            }
        }
        if (e != boss) {
            Vec3 foe = boss.getPosition(partial).subtract(at);
            double bx = foe.x - from.x;
            double bz = foe.z - from.z;
            double long2 = Math.max(0.1, Math.hypot(bx, bz));
            double wide = boss.getBbWidth() / 2;
            if (PartnerPlace.hides(camera, boss.getPosition(partial), PartnerPlace.size(boss), at, yaw, size) > 0.15) {
                if (shape == null) shape = BodyShape.of(e, partial);
                if (shape != null) {
                    int hidden = 0;
                    for (double up : BOSS_UP) {
                        for (double across : BOSS_ACROSS) {
                            if (shape.between(from,
                                    foe.add(-bz / long2 * across * wide, up * boss.getBbHeight(), bx / long2 * across * wide), yaw, null))
                                hidden++;
                        }
                    }
                    hides = hidden >= (fade != null && fade.boss ? BOSS_STAY : BOSS_FROM) * BOSS_UP.length * BOSS_ACROSS.length;
                }
            }
        }
        if (fade == null) {
            if (!player && !hides) return;
            FADES.put(e.getId(), fade = new Fade());
        }
        if (player && !fade.player) fade.playerSince = now;
        if (hides && !fade.boss) fade.bossSince = now;
        fade.player = player;
        fade.whole = whole;
        fade.hides = share;
        fade.boss = hides;
        fade.most = inside ? INSIDE : e == boss ? BOSS : PARTNER;
        if (fade.out <= 0 && shape != null && shape.across() > 0) fade.cells = cells(shape, from, half);
    }

    public static @Nullable ResourceLocation texture(int entity, ResourceLocation own, boolean white) {
        Fade fade = FADES.isEmpty() ? null : FADES.get(entity);
        if (fade == null || fade.cells == 0 || fine()) return null;
        int step = 0;
        for (int each : STEPS) {
            if (each <= fade.out + 0.01f) step = each;
        }
        if (step == 0) return null;
        int holes = step;
        return TEXTURES.computeIfAbsent(own + "/" + step + "/" + fade.cells + white, key -> copy(own, holes, fade.cells, white));
    }

    private static ResourceLocation copy(ResourceLocation own, int holes, int cells, boolean white) {
        Minecraft mc = Minecraft.getInstance();
        try (InputStream in = mc.getResourceManager().open(own); NativeImage image = NativeImage.read(in)) {
            int w = image.getWidth();
            int h = image.getHeight();
            int n = 1;
            while (w * n < cells && Math.max(w, h) * n * 2 <= LARGEST) {
                n *= 2;
            }
            int hole = Math.max(1, w * n / cells);
            NativeImage made = new NativeImage(w * n, h * n, false);
            for (int y = 0; y < h * n; y++) {
                for (int x = 0; x < w * n; x++) {
                    int c = image.getPixelRGBA(x / n, y / n);
                    made.setPixelRGBA(x, y, ORDER[(y / hole & 3) * 4 + (x / hole & 3)] < holes ? 0 : white ? c | 0xFFFFFF : c);
                }
            }
            ResourceLocation id = RaidDenPlus
                    .id("mega_fade/" + holes + "_" + cells + (white ? "w/" : "/") + own.getNamespace() + "/" + own.getPath());
            mc.getTextureManager().register(id, new DynamicTexture(made));
            return id;
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a faded copy of {}: {}", own, e.toString());
            return own;
        }
    }
}

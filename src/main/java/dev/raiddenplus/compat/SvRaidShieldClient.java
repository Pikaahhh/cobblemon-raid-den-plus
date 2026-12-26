package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** Client side of the Tera raid shield, boss actions and Tera Orb. */
public final class SvRaidShieldClient {
    private static final ResourceLocation OPAL = RaidDenPlus.id("textures/sv_shield/opal.png");
    private static final int OPAL_W = 64;
    private static final int OPAL_H = 16;
    private static final String[] CAP = {"...##", "..##.", "..##.", ".##..", ".##..", "##...", "###..", "##...", ".##..", ".##..", "..##.",
            "..##.", "...##"};
    private static final int CAP_TOP = 0x2FE0D8;
    private static final int CAP_MIDDLE = 0xF0FFFF;
    private static final int CAP_FOOT = 0xE0E8B8;
    private static final float EASE = 6f;
    private static final float FLASH = 0.5f;

    record Live(int kind, int boss, long at) {
        double seconds() {
            return (System.nanoTime() - at) / 1e9;
        }
    }

    private static @Nullable SvRaidShield.State state;
    private static @Nullable Live live;
    private static long hitAt, lastDraw, raisedAt;
    private static float shown, vis;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidShield.State.TYPE, (payload, context) -> {
            SvRaidShield.State last = state;
            if (last != null && payload.shield() > 0 && payload.shield() < last.shield() - 1e-5f) hitAt = System.nanoTime();
            state = payload.full() > 0 ? payload : null;
        });
        ClientPlayNetworking.registerGlobalReceiver(SvRaidShield.Fx.TYPE, (payload, context) -> fx(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            state = null;
            live = null;
            vis = 0;
        });
        RaidRender.collect(false, SvRaidShieldRenderer::submit);
    }

    private static void fx(SvRaidShield.Fx payload) {
        String sound = switch (payload.kind()) {
            case SvRaidShield.FX_RAISE -> "raid_shield_up";
            case SvRaidShield.FX_HIT -> "raid_shield_hit_ui";
            case SvRaidShield.FX_HIT_LAST -> "raid_shield_hit_last_ui";
            case SvRaidShield.FX_BREAK -> "raid_shield_break";
            case SvRaidShield.FX_BOSS -> "raid_boss_action_1";
            case SvRaidShield.FX_PLAYERS -> "raid_boss_action_2";
            case SvRaidShield.FX_ORB -> "raid_boss_action_3";
            case SvRaidShield.FX_ORB_FULL -> "tera_orb_full";
            default -> null;
        };
        if (sound != null) SvRaidIntroClient.sfx(sound);
        switch (payload.kind()) {
            case SvRaidShield.FX_HIT, SvRaidShield.FX_HIT_LAST -> hitAt = System.nanoTime();
            case SvRaidShield.FX_ORB_FULL -> {
            }
            case SvRaidShield.FX_STOP -> live = null;
            default -> {
                live = new Live(payload.kind(), payload.boss(), System.nanoTime());
                if (payload.kind() == SvRaidShield.FX_RAISE) {
                    raisedAt = live.at();
                    SvRaidShieldSize.raised(entity(payload.boss()));
                }
            }
        }
        RaidDenPlus.LOGGER.debug("Raid shield effect {} on entity {}", payload.kind(), payload.boss());
    }

    static @Nullable Live live() {
        return live;
    }

    static @Nullable Entity shielded() {
        SvRaidShield.State s = state;
        return s == null || s.shield() <= 0 ? null : entity(s.boss());
    }

    static boolean about(int id) {
        SvRaidShield.State s = state;
        Live l = live;
        return s != null && s.boss() == id || l != null && l.boss() == id;
    }

    static @Nullable Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null || id < 0 ? null : mc.level.getEntity(id);
        return e == null || e.isRemoved() ? null : e;
    }

    static long hitTime() {
        return hitAt;
    }

    static double hit() {
        return hitAt == 0 ? 0 : Math.max(0, 1 - (System.nanoTime() - hitAt) / 1e9 / 0.35);
    }

    static void draw(GuiGraphics g, int x, int y, int w, int h, float hp, int[] inset, float a) {
        long frame = System.nanoTime();
        float dt = lastDraw == 0 ? 0 : (float) Math.min(0.1, (frame - lastDraw) / 1e9);
        lastDraw = frame;
        SvRaidShield.State s = state;
        if (SvRaidDensClient.max()) {
            barrier(g, x, y + h + 1, w, s, a);
            return;
        }
        float left = s == null ? 0 : s.shield();
        vis = Mth.clamp(vis + (left > 0 ? dt : -dt) * 4, 0f, 1f);
        if (vis <= 0.01f) {
            shown = left;
        } else {
            shown += (left - shown) * Math.min(1, dt * EASE);
        }
        if (vis > 0.01f) shield(g, x, y, w, h, hp, inset, a * vis);
    }

    static int swordBarrier(GuiGraphics g, int cx, int cy, double k, float a) {
        SvRaidShield.State s = state;
        int left = s == null ? 0 : Math.round(s.shield());
        if (left <= 0) return cy;
        int pw = Math.max(5, (int) Math.round(52 * k));
        int ph = Math.max(3, (int) Math.round(16 * k));
        int pitch = Math.max(pw + 2, (int) Math.round(60 * k));
        int slant = Math.max(1, (int) Math.round(6 * k));
        int x0 = cx - ((left - 1) * pitch + pw) / 2;
        int y = cy - ph / 2;
        int colour = argb(a, mix(0xFF007B, 0xFFFFFF, (float) hit()));
        for (int i = 0; i < left; i++) {
            SvRaidHudClient.slanted(g, x0 + i * pitch, y, pw, ph, slant, 1f, colour);
        }
        return y + ph;
    }

    private static void barrier(GuiGraphics g, int x, int y, int w, SvRaidShield.State s, float a) {
        int most = s == null ? 0 : s.orb();
        int left = s == null ? 0 : Math.round(s.shield());
        if (left <= 0 || most <= 0) return;
        int each = Math.min(16, (w - 8) / most);
        int x0 = x + (w - each * most + 1) / 2;
        float hit = (float) hit();
        g.drawManaged(() -> {
            for (int i = 0; i < most; i++) {
                int at = x0 + i * each;
                g.fill(at, y, at + each - 1, y + 4, argb(a, 0x2A0E2C));
                if (i >= left) continue;
                g.fill(at + 1, y + 1, at + each - 2, y + 3, argb(a, mix(0xFF3C96, 0xFFFFFF, hit)));
                g.fill(at + 1, y + 1, at + each - 2, y + 2, argb(a, mix(0xFF9CD2, 0xFFFFFF, hit)));
            }
        });
    }

    private static void shield(GuiGraphics g, int x, int y, int w, int h, float hp, int[] inset, float a) {
        int end = Math.round(Mth.clamp(hp, 0f, 1f) * w);
        int from = Math.max(0, Math.round((hp - shown) * w));
        if (end > from) {
            BufferBuilder quads = RaidGui.begin();
            for (int r = 0; r < h; r++) {
                int c0 = Math.max(from, inset[r]);
                int c1 = Math.min(end, w - inset[r]);
                for (int c = c0; c < c1; c += OPAL_W) {
                    RaidGui.add(g, quads, x + c, y + r, 0, (r + 3) % OPAL_H, Math.min(OPAL_W, c1 - c), 1, OPAL_W, OPAL_H);
                }
            }
            RaidGui.draw(quads, OPAL, argb(a * 0.6f, 0xFFFFFF));
        }
        g.drawManaged(() -> shieldFills(g, x, y, w, h, end, from, inset, a));
    }

    private static void shieldFills(GuiGraphics g, int x, int y, int w, int h, int end, int from, int[] inset, float a) {
        if (end > from) {
            for (int r = 0; r < Math.min(2, h); r++) {
                int c0 = Math.max(from, inset[r]);
                int c1 = Math.min(end, w - inset[r]);
                if (c1 > c0) g.fill(x + c0, y + r, x + c1, y + r + 1, argb(a * (r == 0 ? 0.7f : 0.4f), 0xFFFFFF));
            }
            g.fill(x + from, y - 2, x + from + 1, y + h + 2, argb(a, 0xFFFFFF));
            float flash = (float) Math.max(0, 1 - (System.nanoTime() - raisedAt) / 1e9 / FLASH);
            flash = Math.max(flash, (float) hit() * 0.6f);
            if (flash > 0) {
                for (int r = 0; r < h; r++) {
                    g.fill(x + Math.max(from, inset[r]), y + r, x + Math.min(end, w - inset[r]), y + r + 1, argb(a * flash, 0xFFFFFF));
                }
            }
        }
        int top = y + h / 2 - CAP.length / 2;
        int capW = CAP[0].length();
        for (int r = 0; r < CAP.length; r++) {
            float t = r / (float) (CAP.length - 1);
            int rgb = t < 0.5f ? mix(CAP_TOP, CAP_MIDDLE, t * 2) : mix(CAP_MIDDLE, CAP_FOOT, t * 2 - 1);
            for (int c = 0; c < capW; c++) {
                if (CAP[r].charAt(c) != '#') continue;
                int lx = x - 1 - capW + c;
                int rx = x + w + capW - c;
                g.fill(lx, top + r, lx + 1, top + r + 1, argb(a, rgb));
                g.fill(rx, top + r, rx + 1, top + r + 1, argb(a, rgb));
            }
        }
    }

    private static int argb(float a, int rgb) {
        return Mth.clamp(Math.round(a * 255f), 0, 255) << 24 | rgb;
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}

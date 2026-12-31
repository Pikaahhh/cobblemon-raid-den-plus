package dev.raiddenplus.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.function.Consumer;

public final class SvRaidFxRenderer {
    private static final int[] RAINBOW = {0xFFFFFF, 0xFFA8D8, 0xFFE088, 0x88F0FF, 0xC8A8FF, 0xA8FFC8};
    private static final int[][] CORNERS = {{-1, -1}, {-1, 1}, {1, 1}, {1, -1}};
    private static final Vec3 UP = new Vec3(0, 1, 0);

    record CameraAxes(Vec3 pos, Vec3 right, Vec3 up) {
        static CameraAxes getCurrent() {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            Vector3f right = new Vector3f(camera.getLookVector()).cross(camera.getUpVector()).normalize();
            return new CameraAxes(camera.getPosition(), new Vec3(right), new Vec3(camera.getUpVector()));
        }
    }

    private static CameraAxes camera;
    private static int drawOrder;

    public static RenderType getGlowType(ResourceLocation texture) {
        return RaidRender.getTexColorType("sv_raid_fx_glow", texture, Blend.ADDITIVE, false);
    }

    private static void submitEffect(String texture, Consumer<VertexConsumer> drawer) {
        RaidRender.submit(10 + drawOrder++, RaidRender.getTexColorType("sv_raid_fx_" + texture,
                RaidDenPlus.id("textures/sv_fx/" + texture + ".png"), Blend.ADDITIVE, false), drawer);
    }

    static void submitScene(WorldRenderContext context) {
        SvRaidFxClient.Scene scene = SvRaidFxClient.getScene();
        if (scene == null || Minecraft.getInstance().level == null) return;

        camera = CameraAxes.getCurrent();
        drawOrder = 0;
        float time = (Util.getMillis() % 600_000L) / 1000f;
        double frame = scene.getFrame();
        Entity boss = SvRaidFxClient.findBoss(scene);
        Vec3 feet = boss != null ? boss.position() : scene.bossFeet;
        double bossScale = Math.clamp(scene.height / RaidCamera.NORMAL_HEIGHT, 0.8, 5);
        int teraColour = SvDenRenderer.getTeraColour(scene.teraType);
        boolean beaten = scene.kind.equals(SvRaidFx.BEATEN);
        boolean lose = scene.kind.equals(SvRaidFx.LOSE);
        if (SvRaidDensClient.isMax() && (beaten || lose || scene.kind.equals(SvRaidFx.GAME_OVER))) {
            DynamaxPalette previousPalette = DynamaxPalette.use(DynamaxPalette.fromEntity(boss));
            try {
                if (beaten) MaxFxRenderer.drawDefeat(scene, frame, feet, boss);
                else MaxFxRenderer.drawStorm(scene, frame, feet, lose);
            } finally {
                DynamaxPalette.use(previousPalette);
            }
            return;
        }

        switch (scene.kind) {
            case SvRaidFx.BEATEN -> submitBeaten(scene, frame, feet, bossScale, teraColour, time);
            case SvRaidFx.NO_CATCH -> submitNoCatch(scene, frame, feet, bossScale);
            case SvRaidFx.TERA -> submitTera(scene, frame, teraColour, time);
            case SvRaidFx.GAME_OVER -> submitGameOver(scene, frame, feet, bossScale, time);
            case SvRaidFx.LOSE -> submitLose(scene, frame, feet, bossScale, teraColour, time);
            default -> {}
        }
    }

    private static void submitBeaten(SvRaidFxClient.Scene scene, double frame, Vec3 feet, double bossScale, int teraColour, float time) {
        BeatenBoss boss = new BeatenBoss(scene, frame, time, feet.add(0, scene.height * 0.5 + 0.2 * bossScale, 0),
                feet.add(0, scene.height * 0.85, 0), feet.add(0, scene.height * 1.05, 0), bossScale, teraColour);
        float whiteness = BossGlow.getBossLight(scene);
        if (whiteness > 0.02f) boss.submitGlow(feet.add(0, scene.height * 0.5, 0), whiteness);
        if (frame < 63) boss.submitShards();
        if (frame >= 34 && frame < 83) boss.submitCrownBreak();
        if (frame >= 45 && frame < 70) boss.submitShockwave();
        if (frame >= 88 && frame < 151) boss.submitRays();
        if (frame >= 83 && frame < 182) boss.submitExplosion();
        if (frame >= 153 && frame < 233) {
            double progress = (frame - 153) / 80;
            submitRing(feet.add(0, 0.05, 0), UP, (0.6 + 2.4 * ease(progress)) * bossScale, 0xBFE8FF, 1 - progress);
        }

        if (frame >= 243 && frame < 290) {
            double progress = (frame - 243) / 47;
            submitSprite("star6", boss.head, 0.7 * bossScale * Math.sin(Math.PI * progress), time, 0xFFFFFF, 1 - progress);
        }
    }

    private record BeatenBoss(SvRaidFxClient.Scene scene, double frame, float time, Vec3 centre, Vec3 head, Vec3 crown, double bossScale,
            int teraColour) {
        void submitGlow(Vec3 middle, float whiteness) {
            submitEffect("glow", buffer -> {
                drawBillboard(buffer, middle, scene.height * 0.62, 0, 0xFFFFFF, 0.3f * whiteness);
                drawBillboard(buffer, middle, scene.height * 0.95, 0, mixColours(teraColour, 0xFFFFFF, 0.6f), 0.1f * whiteness);
            });
        }

        void submitShards() {
            submitEffect("shards", buffer -> {
                double seconds = frame / 60;
                for (int i = 0; i < 18; i++) {
                    Vec3 direction = getSpreadDirection(i, 18).add(0, 0.25, 0).normalize();
                    double distance = (2.4 + 1.6 * pseudoRandom(i, 1)) * bossScale * 0.32 * (1 - Math.exp(-seconds / 0.32));
                    Vec3 pos = centre.add(direction.scale(distance + 0.25 * scene.height)).add(0, -1.6 * seconds * seconds, 0);
                    drawShard(buffer, pos, i, seconds * (5 + 4 * pseudoRandom(i, 3)), (0.07 + 0.07 * pseudoRandom(i, 2)) * bossScale,
                            mixColours(teraColour, 0xFFFFFF, 0.45f), Math.min(1, (63 - frame) / 18));
                }
            });
        }

        void submitCrownBreak() {
            double seconds = (frame - 34) / 60;
            double remaining = 1 - (frame - 34) / 49;
            submitEffect("shards", buffer -> {
                for (int i = 0; i < 10; i++) {
                    Vec3 direction = new Vec3(Math.cos(i * 2.39996) * 0.6, 1, Math.sin(i * 2.39996) * 0.6).normalize();
                    drawShard(buffer, crown.add(direction.scale(1.8 * bossScale * seconds)).add(0, -2.2 * seconds * seconds, 0), i + 40,
                            seconds * 9, 0.06 * bossScale, teraColour, remaining);
                }
            });
            submitSprite("star6", crown, 0.9 * bossScale * remaining, time * 0.5, 0xFFFFFF, remaining);
            float rayBrightness = (float) Math.min(1, Math.min((frame - 34) / 10, (83 - frame) / 15));
            submitEffect("rays", buffer -> {
                drawBillboard(buffer, crown, 1.8 * bossScale, 0.2 + time * 0.05, 0xFFFFFF, 0.3f * rayBrightness);
                drawBillboard(buffer, crown, 2.0 * bossScale, -0.3 - time * 0.04, 0xFF9ADF, 0.16f * rayBrightness);
                drawBillboard(buffer, crown, 1.7 * bossScale, 0.9, 0x8AE8FF, 0.16f * rayBrightness);
            });
        }

        void submitShockwave() {
            double progress = (frame - 45) / 25;
            submitSprite("glow", centre, (0.2 + 0.7 * progress) * bossScale, 0, 0xFFFFFF, 0.6 * (1 - progress));
            submitRing(centre, scene.toPlayer, (0.5 + 2.2 * progress) * bossScale, 0xFFFFFF, 0.7 * (1 - progress));
        }

        void submitRays() {
            float brightness = (float) Math.min(1, Math.min((frame - 88) / 7, (151 - frame) / 20));
            double radius = (2.4 + 0.2 * (frame - 88) / 63) * bossScale;
            submitEffect("rays", buffer -> {
                drawBillboard(buffer, centre, radius, time * 0.15, 0xFFFFFF, 0.32f * brightness);
                drawBillboard(buffer, centre, radius * 1.08, -time * 0.1 + 0.3, 0xFF9ADF, 0.16f * brightness);
                drawBillboard(buffer, centre, radius * 0.94, time * 0.12 + 0.7, 0x8AE8FF, 0.16f * brightness);
            });
        }

        void submitExplosion() {
            double seconds = (frame - 83) / 60;
            submitEffect("trail", buffer -> {
                for (int i = 0; i < 180; i++) {
                    Vec3 direction = getSpreadDirection(i, 180);
                    double maxDistance = (3 + 7 * pseudoRandom(i, 5)) * bossScale * 0.5;
                    double tailDistance = maxDistance * (1 - Math.exp(-Math.max(0, seconds - 0.05) / 0.5));
                    double tipDistance = maxDistance * (1 - Math.exp(-seconds / 0.5));
                    drawBeam(buffer, centre.add(direction.scale(0.3 * scene.height + tailDistance)),
                            centre.add(direction.scale(0.3 * scene.height + tipDistance + 0.05 * bossScale)), 0.07 * bossScale,
                            RAINBOW[i % RAINBOW.length], Math.max(0, 1 - seconds / 1.65));
                }
            });

            submitEffect("star4", buffer -> {
                for (int i = 0; i < 24; i++) {
                    Vec3 pos = head.add(0, -0.4 * bossScale, 0)
                            .add(getSpreadDirection(i, 24).multiply(1.6, 1.1, 1.6)
                            .scale(1.4 * bossScale * (0.6 + 0.4 * pseudoRandom(i, 7))));
                    double twinkle = Math.max(0, Math.sin((frame - 83) * 0.18 + i * 1.7));
                    drawBillboard(buffer, pos, 0.22 * bossScale * twinkle, 0, i % 3 == 0 ? teraColour : 0xFFFFFF,
                            twinkle * Math.min(1, (182 - frame) / 30));
                }
            });
        }
    }

    private static void submitNoCatch(SvRaidFxClient.Scene scene, double frame, Vec3 feet, double bossScale) {
        Vec3 centre = feet.add(0, scene.height * 0.5, 0);
        if (frame >= 19 && frame < 100) {
            submitEffect("star4", buffer -> {
                for (int i = 0; i < 30; i++) {
                    double progress = (frame - (19 + (i * 7) % 50)) / 40;
                    if (progress < 0 || progress > 1) continue;
                    double angle = i * 2.39996;
                    double radius = scene.width * (0.35 + 0.3 * pseudoRandom(i, 3));
                    Vec3 pos = feet.add(Math.cos(angle) * radius,
                            scene.height * (0.1 + 0.8 * pseudoRandom(i, 4)) + 1.2 * bossScale * progress, Math.sin(angle) * radius);
                    drawBillboard(buffer, pos, 0.16 * bossScale, 0, 0xA8D4FF, Math.sin(Math.PI * progress));
                }
            });
        }

        if (frame >= 98 && frame < 155) {
            double progress = (frame - 98) / 57;
            submitSprite("orb", centre, scene.height * (0.6 + 0.5 * progress), 0, 0xCFE6FF, Math.max(0, 1 - progress * 2.2));
            submitEffect("star4", buffer -> {
                for (int i = 0; i < 36; i++) {
                    Vec3 pos = centre.add(getSpreadDirection(i, 36)
                            .scale(scene.height * (0.2 + 1.1 * ease(progress)) * (0.7 + 0.3 * pseudoRandom(i, 8))));
                    drawBillboard(buffer, pos, 0.18 * bossScale, 0, i % 2 == 0 ? 0xFFFFFF : 0x9FD0FF, 1 - progress);
                }
            });
        }
    }

    private static void submitTera(SvRaidFxClient.Scene scene, double frame, int teraColour, float time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        Vec3 front = scene.toPlayer.scale(-1);
        Entity teraPokemon = mc.level.getEntity(scene.entityId);
        Vec3 feet;
        if (teraPokemon != null) feet = teraPokemon.position();
        else feet = mc.player.position().add(front.scale(3.5));
        double height = scene.height;
        TeraPokemon pokemon = new TeraPokemon(frame, time, feet, feet.add(0, height * 0.5, 0), feet.add(0, height * 1.02, 0), height,
                scene.width, Math.clamp(height / 1.2, 0.6, 4), teraColour, mixColours(teraColour, 0xFFFFFF, 0.55f));
        if (frame >= 17 && frame < 300) {
            pokemon.submitOrb(mc.player.position().add(0, 1.05, 0).add(scene.sideways.scale(0.38)).add(front.scale(0.3)), front);
        }
        if (frame >= 306 && frame < 330) pokemon.submitOrbLanding();
        if (frame >= 323 && frame < 450) {
            double growth = 0.4 + 1.1 * ease((frame - 323) / 30);
            submitRing(feet.add(0, 0.04, 0), UP, growth * Math.max(scene.width, 0.8) * 1.2, teraColour, 0.9f);
        }

        if (frame >= 358 && frame < 444) pokemon.submitCrystals();
        if (frame >= 376 && frame < 400) {
            double progress = (frame - 376) / 24;
            submitSprite("orb", pokemon.centre, height * (0.7 + 0.5 * progress), 0, 0xFFFFFF, 0.8 * (1 - progress));
        }
        if (frame >= 444 && frame < 520) pokemon.submitCrystalBreak();
        if (frame >= 784 && frame < 840) pokemon.submitLastGlow();
    }

    private record TeraPokemon(double frame, float time, Vec3 feet, Vec3 centre, Vec3 top, double height, double width, double pokemonScale,
            int teraColour, int lightColour) {
        void submitOrb(Vec3 hand, Vec3 front) {
            double charge = ease((frame - 17) / 122);
            Vec3 orb;
            if (frame < 251) orb = hand;
            else orb = hand.add(0, 6 * Math.pow((frame - 251) / 49, 2), 0).add(front.scale(1.5 * (frame - 251) / 49));
            float brightness = (float) Math.min(1, (300 - frame) / 15);
            submitEffect("orb", buffer -> {
                drawBillboard(buffer, orb, 0.07 + 0.08 * charge, 0, 0xFFFFFF, brightness);
                drawBillboard(buffer, orb, 0.16 + 0.22 * charge, 0, teraColour, 0.7f * brightness);
            });

            submitSprite("rays", orb, 0.3 + 0.5 * charge, time * 0.8, lightColour, (float) (0.4 + 0.4 * charge) * brightness);
            if (frame < 139) {
                submitEffect("star4", buffer -> {
                    for (int i = 0; i < 26; i++) {
                        double progress = ((frame - 17) / 26.0 + pseudoRandom(i, 1)) % 1;
                        Vec3 pos = orb.add(getSpreadDirection(i, 26).scale(0.9 * (1 - ease(progress)) + 0.08));
                        drawBillboard(buffer, pos, 0.04, 0, i % 2 == 0 ? lightColour : 0xFFFFFF, Math.sin(Math.PI * progress));
                    }
                });
            }

            if (frame >= 139 && frame < 165) {
                double progress = (frame - 139) / 26;
                submitSprite("orb", orb, 0.2 + 0.7 * progress, 0, 0xFFFFFF, 1 - progress);
                submitEffect("star4", buffer -> {
                    for (int i = 0; i < 20; i++) {
                        drawBillboard(buffer, orb.add(getSpreadDirection(i, 20).scale(0.1 + 0.8 * progress)), 0.05, 0, lightColour,
                                1 - progress);
                    }
                });
            }
        }

        void submitOrbLanding() {
            double progress = (frame - 306) / 24;
            Vec3 above = top.add(0, 0.3 * pokemonScale, 0);
            submitSprite("orb", above, (0.4 + 1.4 * progress) * pokemonScale, 0, 0xFFFFFF, 1 - progress);
            submitSprite("star6", above, 1.4 * pokemonScale * (1 - progress), time, lightColour, 1 - progress);
        }

        void submitCrystals() {
            double growth = ease((frame - 358) / 60);
            submitEffect("crystal", buffer -> {
                for (int i = 0; i < 20; i++) {
                    double angle = i * 2 * Math.PI / 20 + 0.15 * pseudoRandom(i, 1);
                    Vec3 outwards = new Vec3(Math.cos(angle), 0, Math.sin(angle));
                    double distance = Math.max(width, 0.6) * (0.55 + 0.1 * pseudoRandom(i, 2));
                    double crystalHeight = height * (0.7 + 0.5 * pseudoRandom(i, 3)) * growth;
                    Vec3 sideways = new Vec3(-Math.sin(angle), 0, Math.cos(angle)).scale(distance * 0.38);
                    Vec3 up = new Vec3(0, crystalHeight / 2, 0).add(outwards.scale(-0.12 * crystalHeight));
                    drawTexturePart(buffer, feet.add(outwards.scale(distance)).add(up), sideways, up, i, lightColour, 0.8f);
                }
            });
        }

        void submitCrystalBreak() {
            double seconds = (frame - 444) / 60;
            float remaining = (float) (1 - (frame - 444) / 76);
            submitEffect("crystal", buffer -> {
                for (int i = 0; i < 18; i++) {
                    Vec3 direction = getSpreadDirection(i, 18).multiply(1, 0.6, 1).add(0, 0.3, 0).normalize();
                    Vec3 pos = centre.add(direction.scale(height * 0.4 + 3.0 * pokemonScale * (1 - Math.exp(-seconds / 0.3))))
                            .add(0, -1.5 * seconds * seconds, 0);
                    drawShard(buffer, pos, i + 120, seconds * 7, 0.25 * pokemonScale, lightColour, remaining);
                }
            });

            submitEffect("star4", buffer -> {
                for (int i = 0; i < 40; i++) {
                    Vec3 pos = centre.add(getSpreadDirection(i, 40)
                            .scale(height * (0.5 + 1.8 * ease(seconds)) * (0.6 + 0.4 * pseudoRandom(i, 4))));
                    drawBillboard(buffer, pos, 0.1 * pokemonScale, 0, i % 3 == 0 ? teraColour : 0xFFFFFF,
                            remaining * (float) (0.5 + 0.5 * Math.sin(frame * 0.3 + i)));
                }
            });
            if (frame < 470) submitSprite("orb", centre, height * (0.8 + 1.2 * (frame - 444) / 26), 0, 0xFFFFFF, 1 - (frame - 444) / 26);
        }

        void submitLastGlow() {
            double progress = (frame - 784) / 56;
            submitSprite("ring_soft", centre, height * (0.5 + 2.2 * ease(progress)), 0, lightColour, 1 - progress);
            submitSprite("star6", top, 1.1 * pokemonScale * Math.sin(Math.PI * Math.min(1, progress * 1.5)), time, 0xFFFFFF, 1 - progress);
            submitSprite("rays", centre, height * 1.6, time * 0.3, teraColour, 0.6 * (1 - progress));
        }
    }

    private static void submitGameOver(SvRaidFxClient.Scene scene, double frame, Vec3 feet, double bossScale, float time) {
        Vec3 centre = feet.add(0, scene.height * 0.5, 0);
        int lightColour = 0xDCE8FF;
        if (frame >= 12 && frame < 160) {
            submitEffect("trail", buffer -> {
                for (int i = 0; i < 44; i++) {
                    double progress = ((frame - 12) / 34.0 + pseudoRandom(i, 1)) % 1;
                    Vec3 direction = getSpreadDirection(i, 44);
                    double distance = 3.2 * bossScale * (1 - ease(progress)) + 0.2 * scene.height;
                    drawBeam(buffer, centre.add(direction.scale(distance + 0.5 * bossScale)), centre.add(direction.scale(distance)),
                            0.06 * bossScale, i % 3 == 0 ? 0xFFC8F0 : lightColour,
                            Math.sin(Math.PI * progress) * Math.min(1, (160 - frame) / 30));
                }
            });
            double progress = ((frame - 12) % 40) / 40;
            submitRing(feet.add(0, 0.05, 0), UP, (3.2 - 2.4 * progress) * bossScale, lightColour, Math.sin(Math.PI * progress));
        }

        double growth;
        if (frame < 12) growth = 0;
        else if (frame < 104) growth = ease((frame - 12) / 92);
        else growth = 1;
        double pulse = 1 + 0.08 * Math.sin(time * 9);
        if (growth > 0) {
            submitEffect("glow", buffer -> {
                drawBillboard(buffer, centre, scene.height * (0.1 + 0.25 * growth) * pulse, 0, 0xFFFFFF, 0.35 + 0.35 * growth);
                drawBillboard(buffer, centre, scene.height * (0.3 + 0.5 * growth) * pulse, 0, lightColour, 0.2 + 0.25 * growth);
                drawBillboard(buffer, centre, scene.height * (0.6 + 0.8 * growth), 0, 0xC8A8FF, 0.12 * growth);
            });
        }

        if (frame >= 104 && frame < 130) {
            double progress = (frame - 104) / 26;
            submitSprite("glow", centre, scene.height * (0.6 + 1.4 * progress), 0, 0xFFFFFF, 0.8 * (1 - progress));
            submitRing(centre, scene.toPlayer, scene.height * (0.3 + 1.4 * ease(progress)), 0xFFFFFF, 1 - progress);
        }
        if (frame >= 129) {
            float brightness = (float) Math.min(1, (frame - 129) / 20);
            submitEffect("rays", buffer -> {
                drawBillboard(buffer, centre, 2.0 * bossScale * pulse, time * 0.35, lightColour, 0.4f * brightness);
                drawBillboard(buffer, centre, 1.7 * bossScale * pulse, -time * 0.25, 0xFFB8EC, 0.22f * brightness);
            });
        }
    }

    private static void submitLose(SvRaidFxClient.Scene scene, double frame, Vec3 feet, double bossScale, int teraColour, float time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        Vec3 mouth = feet.add(0, scene.height * 0.85, 0).add(scene.toPlayer.scale(scene.width * 0.35));
        Vec3 target = mc.player.position().add(0, 1.0, 0);
        int lightColour = 0xE4F0FF;
        if (frame >= 10 && frame < 140) {
            double growth = ease((frame - 10) / 70) * (frame >= 68 ? 1.15 : 1);
            submitEffect("glow", buffer -> {
                drawBillboard(buffer, mouth, (0.08 + 0.22 * growth) * bossScale * (1 + 0.1 * Math.sin(time * 20)), 0, 0xFFFFFF, 0.9f);
                drawBillboard(buffer, mouth, (0.15 + 0.45 * growth) * bossScale, 0, lightColour, 0.45f);
                drawBillboard(buffer, mouth, (0.3 + 0.8 * growth) * bossScale, 0, teraColour, 0.3f);
            });
            if (frame < 80) {
                submitEffect("trail", buffer -> {
                    for (int i = 0; i < 24; i++) {
                        double progress = ((frame - 10) / 20.0 + pseudoRandom(i, 2)) % 1;
                        Vec3 direction = getSpreadDirection(i, 24);
                        double distance = 1.6 * bossScale * (1 - ease(progress)) + 0.1;
                        drawBeam(buffer, mouth.add(direction.scale(distance + 0.3 * bossScale)), mouth.add(direction.scale(distance)),
                                0.05 * bossScale, lightColour, Math.sin(Math.PI * progress));
                    }
                });
            }
        }

        if (frame >= 80 && frame < 100) {
            double progress = (frame - 80) / 20;
            submitSprite("glow", mouth, (0.4 + progress) * bossScale, 0, 0xFFFFFF, 0.9 * (1 - progress));
            submitRing(mouth, scene.toPlayer, (0.3 + 1.6 * progress) * bossScale, lightColour, 1 - progress);
            submitSprite("star6", mouth, 1.2 * bossScale * (1 - progress), time, 0xFFFFFF, 1 - progress);
        }

        if (frame >= 140 && frame < 260) {
            double beamWidth = 0.55 * bossScale * (1 + 0.12 * Math.sin(time * 30));
            float brightness = (float) Math.min(1, (260 - frame) / 20);
            submitEffect("beam", buffer -> {
                drawBeam(buffer, mouth, target, beamWidth * 2.4, teraColour, 0.45f * brightness);
                drawBeam(buffer, mouth, target, beamWidth * 1.2, lightColour, 0.7f * brightness);
                drawBeam(buffer, mouth, target, beamWidth * 0.45, 0xFFFFFF, brightness);
            });
        }

        if (frame >= 140 && frame < 330) {
            double scale;
            if (frame < 180) scale = 1.0 + 0.4 * ease((frame - 141) / 39);
            else if (frame < 260) scale = 1.4 - 0.4 * ease((frame - 180) / 80);
            else scale = 1.0 + 1.3 * ease((frame - 260) / 70);
            submitEffect("glow", buffer -> {
                drawBillboard(buffer, target, 0.35 * scale, 0, 0xFFFFFF, 0.9f);
                drawBillboard(buffer, target, 0.8 * scale, 0, lightColour, 0.5f);
                drawBillboard(buffer, target, 1.5 * scale, 0, teraColour, 0.25f);
            });
            submitSprite("rays", target, 1.4 * scale, time * 0.6, lightColour, 0.35f);
            submitEffect("smoke", buffer -> {
                for (int i = 0; i < 10; i++) {
                    double angle = i * 2.39996 + time * 0.4;
                    Vec3 pos = target.add(Math.cos(angle) * 0.9 * scale, (pseudoRandom(i, 4) - 0.3) * scale, Math.sin(angle) * 0.9 * scale);
                    drawBillboard(buffer, pos, 0.7 * scale, angle, 0x8890A8, 0.3f);
                }
            });
        }
    }

    private static void submitSprite(String texture, Vec3 centre, double size, double rotation, int colour, double brightness) {
        submitEffect(texture, buffer -> drawBillboard(buffer, centre, size, rotation, colour, brightness));
    }

    private static void submitRing(Vec3 centre, Vec3 normal, double radius, int colour, double brightness) {
        submitEffect("ring_soft", buffer -> {
            if (radius > 0) {
                drawQuad(buffer, centre, getPerpendicular(normal).scale(radius),
                        normal.cross(getPerpendicular(normal)).normalize().scale(radius), colour, (float) brightness, 0, 0, 1);
            }
        });
    }

    private static void drawBillboard(VertexConsumer buffer, Vec3 centre, double size, double rotation, int colour, double brightness) {
        if (size <= 0) return;
        double cos = Math.cos(rotation) * size, sin = Math.sin(rotation) * size;
        drawQuad(buffer, centre, camera.right.scale(cos).add(camera.up.scale(sin)), camera.up.scale(cos).subtract(camera.right.scale(sin)),
                colour, (float) brightness, 0, 0, 1);
    }

    private static void drawBeam(VertexConsumer buffer, Vec3 from, Vec3 to, double width, int colour, double brightness) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() < 1e-8) return;
        Vec3 middle = from.add(axis.scale(0.5));
        Vec3 sideways = axis.cross(middle.subtract(camera.pos));
        if (sideways.lengthSqr() < 1e-8) return;
        drawQuad(buffer, middle, sideways.normalize().scale(width / 2), axis.scale(0.5), colour, (float) brightness, 0, 0, 1);
    }

    private static void drawShard(VertexConsumer buffer, Vec3 centre, int i, double angle, double size, int colour, double brightness) {
        Vec3[] axes = getTumbleAxes(i, angle);
        drawTexturePart(buffer, centre, axes[0].scale(size), axes[1].scale(size), i, colour, brightness);
    }

    private static void drawTexturePart(VertexConsumer buffer, Vec3 centre, Vec3 right, Vec3 up, int i, int colour, double brightness) {
        drawQuad(buffer, centre, right, up, colour, (float) brightness, (i & 1) * 0.5f, (i >> 1 & 1) * 0.5f, 0.5f);
    }

    private static void drawQuad(VertexConsumer buffer, Vec3 centre, Vec3 right, Vec3 up, int colour, float brightness, float u, float v,
            float size) {
        if (brightness <= 0.01f) return;
        int tinted = 0xFF000000 | scaleChannel(colour >> 16 & 255, brightness) << 16 | scaleChannel(colour >> 8 & 255,
                brightness) << 8 | scaleChannel(colour & 255, brightness);
        if (SvRaidDensClient.isMax()) tinted = MaxDenRenderer.tintPink(tinted);
        Vector3f origin = centre.subtract(camera.pos).toVector3f();
        Vector3f rightOffset = right.toVector3f();
        Vector3f upOffset = up.toVector3f();
        for (int[] corner : CORNERS) {
            float cornerU = corner[0] > 0 ? u + size : u;
            float cornerV = corner[1] > 0 ? v + size : v;
            buffer.addVertex(origin.x + corner[0] * rightOffset.x + corner[1] * upOffset.x,
                    origin.y + corner[0] * rightOffset.y + corner[1] * upOffset.y,
                    origin.z + corner[0] * rightOffset.z + corner[1] * upOffset.z).setUv(cornerU, cornerV).setColor(tinted);
        }
    }

    private static int scaleChannel(int channel, float brightness) {
        return Math.clamp(Math.round(channel * brightness), 0, 255);
    }

    private static Vec3 getPerpendicular(Vec3 direction) {
        return (Math.abs(direction.y) > 0.9 ? new Vec3(1, 0, 0) : UP).cross(direction).normalize();
    }

    static Vec3 getSpreadDirection(int i, int count) {
        double y = 1 - 2 * (i + 0.5) / count;
        double radius = Math.sqrt(Math.max(0, 1 - y * y));
        double angle = i * 2.399963;
        return new Vec3(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    static Vec3[] getTumbleAxes(int i, double angle) {
        Vec3 axis = getSpreadDirection((i * 7) % 18, 18);
        Vec3 u = getPerpendicular(axis), v = axis.cross(u).normalize();
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return new Vec3[]{u.scale(cos).add(axis.scale(sin * 0.7)).normalize(), v.scale(cos).add(u.scale(-sin)).normalize()};
    }

    static double pseudoRandom(int i, int salt) {
        double x = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return x - Math.floor(x);
    }

    static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static int mixColours(int a, int b, float t) {
        int mixed = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            mixed = mixed << 8 | Math.round((a >> shift & 255) + ((b >> shift & 255) - (a >> shift & 255)) * t);
        }
        return mixed;
    }
}

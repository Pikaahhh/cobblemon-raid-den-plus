package dev.raiddenplus.arena;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.*;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.function.Consumer;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class ArenaFx {
    private static final ResourceLocation ATLAS = RaidDenPlus.id("arena/transform_fx");
    private static final ResourceLocation FLUSH_PHASE = RaidDenPlus.id("flush");
    private static final ResourceLocation GIANT_BALL_PHASE = RaidDenPlus.id("giant_ball");
    private static final int[] BOTH_SIDES_ORDER = {0, 1, 2, 3, 3, 2, 1, 0};
    private static final List<LooseStreaks> LOOSE_STREAKS = new ArrayList<>();
    private static long nextLooseToken = 1;
    private static final Set<String> WARNED_EFFECTS = new HashSet<>();
    static boolean hasFailed;
    private static boolean atlasPainted;
    private static boolean maxCatchFailed;
    private static boolean needsFlush;

    static void registerFlush() {
        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(Event.DEFAULT_PHASE, FLUSH_PHASE);
        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(FLUSH_PHASE, GIANT_BALL_PHASE);
        WorldRenderEvents.AFTER_ENTITIES.register(FLUSH_PHASE, context -> {
            if (!needsFlush) return;
            needsFlush = false;
            getBuffers().endBatch();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(GIANT_BALL_PHASE, context -> {
            GiantBall.drawQueued();
            RaidRender.drawRequestedCovers();
        });
    }

    public static void markDrawn() { needsFlush = true; }

    private static MultiBufferSource.BufferSource getBuffers() {
        return Minecraft.getInstance().renderBuffers().bufferSource();
    }

    record Stage(Vec3 trainerPos, Vec3 pokemonPos, double pokemonHeight, double pokemonSize, Vec3 forward, Vec3 right, Vec3 facing,
            Vec3 facingRight) {
        Vec3 getPokemonMiddle() { return pokemonPos.add(0, pokemonHeight * 0.55, 0); }
    }

    private static @Nullable Stage getStage(int trainer, int pokemon) {
        Entity trainerEntity = TransformTiming.getEntity(trainer);
        Entity pokemonEntity = TransformTiming.getEntity(pokemon);
        if (trainerEntity == null || pokemonEntity == null) return null;
        Vec3 forward = ArenaCamera.getHorizontalDirection(trainerEntity.position(), pokemonEntity.position(), 0.25,
                ArenaCamera.getFacing(trainerEntity));
        Vec3 facing = forward;
        if (Vec3.directionFromRotation(0, pokemonEntity.getYRot()).dot(forward) > 0.5) {
            facing = ArenaCamera.getFacing(pokemonEntity);
        }
        double height = Math.max(0.4, pokemonEntity.getBbHeight());
        return new Stage(trainerEntity.position(), pokemonEntity.position(), height, Math.max(height, pokemonEntity.getBbWidth()), forward,
                ArenaCamera.getSideways(forward), facing, ArenaCamera.getSideways(facing));
    }

    public static @Nullable Vec3 getWristPos(int trainer, int pokemon, int wrist) {
        Stage stage = getStage(trainer, pokemon);
        if (stage == null) return null;
        return getHandPos(trainer, wrist, stage);
    }

    private static Vec3 getHandPos(int trainer, int wrist, Stage stage) {
        Vec3 itemPos = BattleAnims.getItemPosition(trainer, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        if (itemPos != null && itemPos.distanceToSqr(stage.trainerPos) < 9) return itemPos;
        Vec3 handPos = BattleAnims.getRecentHandPosition(trainer, 0.25);
        if (handPos != null && handPos.distanceToSqr(stage.trainerPos) < 9) return handPos;
        return ArenaCamera.getRelativePos(stage.trainerPos, stage.forward, 0.05, wrist == TransformPackets.LEFT_WRIST ? -0.38 : 0.38, 2.45);
    }

    private record LooseStreaks(int trainer, int pokemon, int wrist, long token, double releaseTime) {}

    public static void addMegaStreaks(int trainer, int pokemon, int wrist, double inSeconds) {
        LOOSE_STREAKS.removeIf(loose -> loose.trainer == trainer);
        LOOSE_STREAKS.add(new LooseStreaks(trainer, pokemon, wrist, nextLooseToken++, TransformTiming.now() + inSeconds));
        hasFailed = false;
    }

    static void submit(WorldRenderContext context) {
        // Has to run even if the drawing failed or the Pokemon stays the wrong size
        if (!runSafely("Dynamax sizes", DynamaxShow::updateSize)) runSafely("Dynamax sizes", DynamaxShow::clear);
        runSafely("Dynamax shrinking", DynamaxShrinkClient::updateSizes);
        if (!hasFailed && (DynamaxShow.isActive() || DynamaxShrinkClient.isActive())) drawDynamax(context);
        double time = TransformTiming.now();
        if (!hasFailed && !LOOSE_STREAKS.isEmpty()) {
            hasFailed = !draw(context, "Mega Evolution streaks", draw -> LOOSE_STREAKS.removeIf(loose -> {
                double sinceRelease = time - loose.releaseTime;
                Stage stage = getStage(loose.trainer, loose.pokemon);
                if (stage == null || sinceRelease > TransformStreaks.getSeconds(TransformPackets.MEGA)) return true;
                if (sinceRelease < 0) return false;
                Vec3 itemPos = getHandPos(loose.trainer, loose.wrist, stage);
                TransformStreaks.draw(new TransformStreaks.Scene(TransformPackets.MEGA, loose.token, 0, itemPos, stage, draw.pen),
                        sinceRelease);
                return false;
            }));
        }

        TransformTiming.Show show = TransformTiming.getCurrent();
        if (hasFailed || show == null || show.isDynamax() || show.info.isQuick()) return;
        Stage stage = getStage(show.info.trainer(), show.info.pokemon());
        if (stage == null) return;
        hasFailed = !draw(context, "transformation streaks", draw -> {
            double now = TransformTiming.now();
            Vec3 itemPos = getHandPos(show.info.trainer(), show.info.wrist(), stage);
            int typeColour = getTypeColour(show.info.teraType(), now);
            if (show.info.kind() != TransformPackets.MEGA) {
                drawItemGlow(draw, show, itemPos, now, show.info.kind() == TransformPackets.TERA
                        ? TransformStreaks.mixRgb(0xBFF4FF, typeColour, 0.3) : 0xFFF0C0);
            }
            TransformStreaks.draw(new TransformStreaks.Scene(show.info.kind(), show.info.token(), typeColour, itemPos, stage, draw.pen),
                    now - show.getReleaseTime());
        });
    }

    private static void drawDynamax(WorldRenderContext context) {
        hasFailed = !draw(context, "Dynamax effects", draw -> {
            float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
            DynamaxShow.draw(draw.pen, (pos, roll, yaw, size) -> BattleBall.drawInWorld(getBuffers(), draw.cameraPos,
                    PokeBalls.INSTANCE.getPREMIER_BALL(), new double[]{pos.x, pos.y, pos.z, roll, yaw}, size, partialTick, true));
            DynamaxShrinkClient.draw(draw.pen);
        });
    }

    public static void submitMaxCatch(WorldRenderContext context) {
        if (!MaxCatchClient.isDrawing()) maxCatchFailed = false;
        else if (!maxCatchFailed) {
            maxCatchFailed = !draw(context, "Max raid capture effects", draw -> {
                float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
                MaxCatchClient.draw(draw.pen.sink(), draw.cameraPos, draw.pen.right(), draw.pen.up(),
                        (ball, giant, pos, yaw, pitch, roll, scale, open) -> BattleBall.drawInWorld(getBuffers(), draw.cameraPos, ball,
                                pos.x, pos.y, pos.z, yaw, pitch, roll, scale, partialTick, open, giant));
            });
        }
    }

    private static boolean draw(WorldRenderContext context, String effectName, Consumer<QuadCollector> effect) {
        return runSafely(effectName, () -> {
            paintAtlas();
            QuadCollector draw = new QuadCollector(context.camera().getPosition(), context.camera().rotation());
            effect.accept(draw);
            draw.submit();
        });
    }

    // An error here could happen every frame, only log it once
    private static boolean runSafely(String effectName, Runnable effect) {
        try {
            effect.run();
            return true;
        } catch (RuntimeException e) {
            if (WARNED_EFFECTS.add(effectName)) {
                RaidDenPlus.LOGGER.warn("The {} went wrong, so they're off until the next one", effectName, e);
            }
            return false;
        }
    }

    private static void drawItemGlow(QuadCollector draw, TransformTiming.Show show, Vec3 pos, double now, int colour) {
        double sinceRaised = now - show.getRaisedTime();
        double sinceReleased = now - show.getReleaseTime();
        double opacity = smooth((sinceRaised + 0.2) / 0.4) * (1 - smooth((sinceReleased - 0.15) / 0.3));
        if (opacity <= 0.01) return;
        draw.addSprite(TransformStreaks.GLOW, pos, (0.28 + 0.1 * smooth(sinceRaised / 1.2)) * (0.85 + 0.15 * Math.sin(now * 8)),
                TransformStreaks.argb(colour, 0.75 * opacity));
        draw.addSprite(TransformStreaks.CORE, pos, 0.09, TransformStreaks.argb(0xFFFFFF, 0.95 * opacity));
        double popProgress = sinceReleased / 0.25;
        if (popProgress > 0 && popProgress < 1) {
            draw.addSprite(TransformStreaks.GLOW, pos, 0.3 + 0.5 * popProgress, TransformStreaks.argb(0xFFFFFF, 0.8 * (1 - popProgress)));
        }
    }

    private record Quad(float[] vertices, int colour, float distanceSquared) {}

    private static final class QuadCollector {
        final Vec3 cameraPos;
        final Quaternionf cameraRotation;
        final FxPen pen;
        final List<Quad> quads = new ArrayList<>();

        QuadCollector(Vec3 cameraPos, Quaternionf cameraRotation) {
            this.cameraPos = cameraPos;
            this.cameraRotation = cameraRotation;
            pen = new FxPen(this::addQuad, cameraPos, toWorldDirection(1, 0), toWorldDirection(0, 1));
        }

        Vec3 toWorldDirection(double x, double y) {
            return new Vec3(cameraRotation.transform(new Vector3f((float) x, (float) y, 0)));
        }

        void addSprite(int cell, Vec3 pos, double halfSize, int argb) {
            new FxPen(pen.sink(), cameraPos, toWorldDirection(halfSize, 0), toWorldDirection(0, halfSize)).drawSprite(cell, pos, 1, argb);
        }

        void addQuad(double[] corners, float[] uv, int argb) {
            if (argb >>> 24 < 4) return;
            float[] vertices = new float[20];
            float x = 0, y = 0, z = 0;
            for (int k = 0; k < 4; k++) {
                x += vertices[k * 5] = (float) (corners[k * 3] - cameraPos.x);
                y += vertices[k * 5 + 1] = (float) (corners[k * 3 + 1] - cameraPos.y);
                z += vertices[k * 5 + 2] = (float) (corners[k * 3 + 2] - cameraPos.z);
                vertices[k * 5 + 3] = uv[k * 2];
                vertices[k * 5 + 4] = uv[k * 2 + 1];
            }
            quads.add(new Quad(vertices, DynamaxPalette.tint(argb), x * x + y * y + z * z));
        }

        void submit() {
            markDrawn();
            if (quads.isEmpty()) return;

            quads.sort((a, b) -> Float.compare(b.distanceSquared, a.distanceSquared));
            VertexConsumer consumer = getBuffers().getBuffer(AfterPack.wrapOverlay(RenderType.entityTranslucentEmissive(ATLAS), true));
            for (Quad quad : quads) {
                for (int k : BOTH_SIDES_ORDER) {
                    consumer.addVertex(quad.vertices[k * 5], quad.vertices[k * 5 + 1], quad.vertices[k * 5 + 2], quad.colour,
                            quad.vertices[k * 5 + 3], quad.vertices[k * 5 + 4], OverlayTexture.NO_OVERLAY, 0xF000F0, 0f, 1f, 0f);
                }
            }

            RaidRender.requestCover(ATLAS, RaidRender.Blend.TRANSLUCENT, out -> {
                for (Quad quad : quads) {
                    for (int k = 0; k < 20; k += 5) {
                        out.addVertex(quad.vertices[k], quad.vertices[k + 1], quad.vertices[k + 2])
                                .setUv(quad.vertices[k + 3], quad.vertices[k + 4]).setColor(quad.colour);
                    }
                }
            });
        }
    }

    private static void paintAtlas() {
        if (atlasPainted) return;
        int cellSize = TransformStreaks.CELL_SIZE;
        NativeImage image = new NativeImage(cellSize * TransformStreaks.CELL_COUNT, cellSize, true);
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < cellSize; y++) {
                image.setPixelRGBA(x, y, FastColor.ABGR32.fromArgb32(TransformStreaks.getPixel(x / cellSize, x % cellSize, y)));
            }
        }
        Minecraft.getInstance().getTextureManager().register(ATLAS, new DynamicTexture(image));
        atlasPainted = true;
    }

    private static int getTypeColour(String type, double time) {
        return switch (type) {
            case "normal" -> 0xC6C6A7;
            case "fire" -> 0xFF8A3C;
            case "water" -> 0x6390F0;
            case "electric" -> 0xF7D02C;
            case "grass" -> 0x7AC74C;
            case "ice" -> 0x96D9D6;
            case "fighting" -> 0xD8433C;
            case "poison" -> 0xB34EB1;
            case "ground" -> 0xE2BF65;
            case "flying" -> 0xA98FF3;
            case "psychic" -> 0xF95587;
            case "bug" -> 0xA6B91A;
            case "rock" -> 0xC6B15A;
            case "ghost" -> 0x8A6BB8;
            case "dragon" -> 0x7F4BFF;
            case "dark" -> 0x8A6E5C;
            case "steel" -> 0xB7B7CE;
            case "fairy" -> 0xF09AD0;
            case "stellar" -> getRainbowColour(time * 0.35);
            default -> 0x9FE8FF;
        };
    }

    private static int getRainbowColour(double turns) {
        double hue = (turns - Math.floor(turns)) * 6;
        double middle = 0.45 * (1 - Math.abs(hue % 2 - 1));
        double[] rgb = switch ((int) hue) {
            case 0 -> new double[]{0.45, middle, 0};
            case 1 -> new double[]{middle, 0.45, 0};
            case 2 -> new double[]{0, 0.45, middle};
            case 3 -> new double[]{0, middle, 0.45};
            case 4 -> new double[]{middle, 0, 0.45};
            default -> new double[]{0.45, 0, middle};
        };
        int colour = 0;
        for (double channel : rgb) colour = colour << 8 | (int) Math.round((channel + 0.55) * 255);
        return colour;
    }
}

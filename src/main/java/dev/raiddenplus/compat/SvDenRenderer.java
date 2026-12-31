package dev.raiddenplus.compat;

import com.google.common.primitives.Floats;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.mega.TeraCrystal;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.io.*;
import java.util.*;
import java.util.function.IntUnaryOperator;

// Draws the Tera den. Walls in gamelook.bin are four corners with a position, a spot on the texture and sometimes a shade
public final class SvDenRenderer {
    private record Spark(float x, float y, float z, float size, float phase) {}

    private record Caustic(float x, float z, float lengthX, float lengthZ, float widthX, float widthZ, float brightness, float period,
            float phase) {}

    public static final float FOG_START = 24;
    public static final float FOG_END = 170;
    public static final float MAX_FOG_START = 22;
    public static final float MAX_FOG_END = 112;
    private static final int MAX_FOG_COLOUR = 0x8A6B8F;

    private static final int FLOATS_PER_WALL = 24;
    private static final int FLOATS_PER_FLAT_QUAD = 20;
    private static final int FLOATS_PER_FLAKE = 11;
    private static final float LIGHT_X = 4.06f;
    private static final float LIGHT_Y = 30.16f;
    private static final float LIGHT_Z = -30.16f;
    public static boolean fogOff;

    private static final Map<String, RenderType> TYPES = new HashMap<>();
    private static final Map<String, int[]> COLOURS = new HashMap<>();
    private static final BakedMesh WALLS = new BakedMesh(false);
    private static final BakedMesh RIM = new BakedMesh(false);
    private static final Spark[] GLINTS = new Spark[90];
    private static final Spark[] MOTES = new Spark[140];
    private static final Caustic[] CAUSTICS = new Caustic[110];

    private static float[] wallData;
    private static float[] reflectionData;
    private static float[] crystalTopData;
    private static float[] rimData;
    private static float[] flakeData;
    private static int backWallCount;
    private static int[] wallOrder;
    private static int[] bakedOrder;
    private static int[] wallColours;
    private static int[] rimColours;
    private static float sortX = Float.NaN;
    private static float sortY, sortZ;
    private static boolean loaded;
    private static boolean failed;

    static void registerDev() {
        if (DevBuild.isDevBuild()) DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("denfog")
                .then(ClientCommandManager.literal("on").executes(command -> setFog(true)))
                .then(ClientCommandManager.literal("off").executes(command -> setFog(false)))));
        TeraCrystal.registerDevCommand();
    }

    private static int setFog(boolean enabled) {
        fogOff = !enabled;
        return 1;
    }

    private static RenderType getType(String name, Blend blend, String texture) {
        return TYPES.computeIfAbsent(name, key -> RaidRender.getTexColorType(key, RaidDenPlus.id("textures/sv_den/" + texture + ".png"),
                blend, false));
    }

    static void submit(WorldRenderContext context, double x, double y, double z, String teraType) {
        if (!load()) return;
        String tera = COLOURS.containsKey(teraType) ? teraType : "normal";
        int[] colours = COLOURS.get(tera);
        Vec3 camera = RaidRender.getCameraPos(context);
        float offsetX = (float) (x - camera.x);
        float offsetY = (float) (y - camera.y);
        float offsetZ = (float) (z - camera.z);
        float time = (Util.getMillis() % 3_600_000L) / 1000f;
        submitWalls(tera, offsetX, offsetY, offsetZ);
        if (TeraCatchClient.hidesLights(AfterPack.isRecording())) return;
        if (-offsetY > 0.05f) submitReflections(tera, colours[1], offsetX, offsetY, offsetZ);
        submitLights(colours, time, offsetX, offsetY, offsetZ);
        submitSparkles(colours, time, offsetX, offsetY, offsetZ);
    }

    private static void submitWalls(String tera, float offsetX, float offsetY, float offsetZ) {
        sortWalls(-offsetX, -offsetY, -offsetZ);
        boolean changed = recolour(wallColours, wall -> {
            float haze = getHaze(getMiddle(wallData, wall, 0) + offsetX, getMiddle(wallData, wall, 1) + offsetY,
                    getMiddle(wallData, wall, 2) + offsetZ);
            int alpha = Math.round(wallData[wall * FLOATS_PER_WALL + 5] * 255);
            return alpha << 24 | grey(roundToSteps(haze)) & 0xFFFFFF;
        });
        if (changed || WALLS.isEmpty() || wallOrder != bakedOrder) {
            bakedOrder = wallOrder;
            WALLS.rebuild(buffer -> {
                for (int wall : wallOrder) drawQuad(buffer, wallData, wall, wallColours[wall]);
            });
        }

        RaidRender.submit(-2, getType("sv_den_walls_" + tera, Blend.TRANSLUCENT, "dome_" + tera), WALLS, offsetX, offsetY, offsetZ);
        RaidRender.submit(-1, getType("sv_den_glaze", Blend.TRANSLUCENT, "white"), buffer -> {
            int darkness = Math.round(0.85f * 255) << 24;
            addVertex(buffer, -56 + offsetX, 0.008f + offsetY, -56 + offsetZ, 0.5f, 0.5f, darkness);
            addVertex(buffer, -56 + offsetX, 0.008f + offsetY, 56 + offsetZ, 0.5f, 0.5f, darkness);
            addVertex(buffer, 56 + offsetX, 0.008f + offsetY, 56 + offsetZ, 0.5f, 0.5f, darkness);
            addVertex(buffer, 56 + offsetX, 0.008f + offsetY, -56 + offsetZ, 0.5f, 0.5f, darkness);
        });
    }

    private static void submitReflections(String tera, int topColour, float offsetX, float offsetY, float offsetZ) {
        RaidRender.submit(2, getType("sv_den_reflect_" + tera, Blend.ADDITIVE, "dome_" + tera), buffer -> {
            for (int start = 0; start < reflectionData.length; start += FLOATS_PER_FLAT_QUAD) {
                float x = (reflectionData[start] + reflectionData[start + 10]) / 2 + offsetX;
                float y = (reflectionData[start + 1] + reflectionData[start + 11]) / 2;
                float z = (reflectionData[start + 2] + reflectionData[start + 12]) / 2 + offsetZ;
                drawMirrored(buffer, reflectionData, start, offsetX, offsetY, offsetZ,
                        grey(roundToSteps(getReflectiveness(x, y, z, -offsetY) * getHaze(x, y + offsetY, z))));
            }
        });

        RaidRender.submit(2, getType("sv_den_reflect_tops", Blend.ADDITIVE, "crystal_top"), buffer -> {
            for (int start = 0; start < crystalTopData.length; start += FLOATS_PER_FLAT_QUAD) {
                drawMirrored(buffer, crystalTopData, start, offsetX, offsetY, offsetZ,
                        scaleColour(topColour, roundToSteps(1.6f * getReflectiveness(crystalTopData[start] + 0.5f + offsetX,
                        crystalTopData[start + 1], crystalTopData[start + 2] + 0.5f + offsetZ, -offsetY))));
            }
        });
    }

    private static void drawMirrored(VertexConsumer buffer, float[] quads, int start, float offsetX, float offsetY, float offsetZ,
            int colour) {
        // Most of the walls are black and wouldn't show anyway
        if (colour == 0xFF000000) return;
        for (int corner = start; corner < start + FLOATS_PER_FLAT_QUAD; corner += 5) {
            float mirrorScale = -offsetY / (-offsetY + quads[corner + 1]);
            addVertex(buffer, (quads[corner] + offsetX) * mirrorScale, 0.015f + offsetY, (quads[corner + 2] + offsetZ) * mirrorScale,
                    quads[corner + 3], quads[corner + 4], colour);
        }
    }

    // Real floors reflect more when you look at them from a low angle
    private static float getReflectiveness(float x, float y, float z, float eyeHeight) {
        float down = -y - eyeHeight;
        double slant = 1 - Math.abs(down) / Math.max(getLength(x, down, z), 1e-3f);
        double slantSquared = slant * slant;
        return 0.01f + 0.12f * (float) (slantSquared * slantSquared);
    }

    private static void submitLights(int[] colours, float time, float offsetX, float offsetY, float offsetZ) {
        RaidRender.submit(2, getType("sv_den_caustics", Blend.ADDITIVE, "caustics"), buffer -> {
            for (Caustic caustic : CAUSTICS) {
                float x = caustic.x + offsetX, z = caustic.z + offsetZ;
                float life = (float) Math.sin(Math.PI * ((time / caustic.period + caustic.phase) % 1f));
                float brightness = 0.55f * caustic.brightness * life * getHaze(x, offsetY, z)
                        * smoothStep(3f, 10f, (float) Math.sqrt(x * x + offsetY * offsetY + z * z));
                if (brightness < 0.01f) continue;
                int colour = grey(roundToSteps(brightness));
                addVertex(buffer, x - caustic.lengthX - caustic.widthX, 0.02f + offsetY, z - caustic.lengthZ - caustic.widthZ, 0,
                        0, colour);
                addVertex(buffer, x - caustic.lengthX + caustic.widthX, 0.02f + offsetY, z - caustic.lengthZ + caustic.widthZ, 0,
                        1, colour);
                addVertex(buffer, x + caustic.lengthX + caustic.widthX, 0.02f + offsetY, z + caustic.lengthZ + caustic.widthZ, 1,
                        1, colour);
                addVertex(buffer, x + caustic.lengthX - caustic.widthX, 0.02f + offsetY, z + caustic.lengthZ - caustic.widthZ, 1,
                        0, colour);
            }
        });

        float r = getChannel(colours[0], 16);
        float g = getChannel(colours[0], 8);
        float b = getChannel(colours[0], 0);
        RaidRender.submit(2, getType("sv_den_flakes", Blend.ADDITIVE, "white"), buffer -> {
            for (int start = 0; start < flakeData.length; start += FLOATS_PER_FLAKE) {
                double wave = getWave(time * 0.23f + flakeData[start + 10]);
                double waveSquared = wave * wave;
                double waveFourth = waveSquared * waveSquared;
                float glint = (float) (waveFourth * waveFourth * waveFourth * waveSquared) * 2.5f;
                float baseBrightness = 0.9f * flakeData[start + 9];
                float haze = getHaze(flakeData[start] + offsetX, flakeData[start + 1] + offsetY, flakeData[start + 2] + offsetZ);
                int colour = rgb((r * baseBrightness + glint * (0.5f + 0.5f * r)) * haze,
                        (g * baseBrightness + glint * (0.5f + 0.5f * g)) * haze, (b * baseBrightness + glint * (0.5f + 0.5f * b)) * haze);
                for (int corner = 0; corner < 4; corner++) {
                    int point = start + Math.min(corner, 2) * 3;
                    addVertex(buffer, flakeData[point] + offsetX, flakeData[point + 1] + offsetY, flakeData[point + 2] + offsetZ, 0.5f,
                            0.5f, colour);
                }
            }
        });

        int edgeColour = scaleColour(colours[1], 0.35f);
        boolean changed = recolour(rimColours, quad -> {
            float distance = getLength(getMiddle(rimData, quad, 0) + offsetX, getMiddle(rimData, quad, 1) + offsetY,
                    getMiddle(rimData, quad, 2) + offsetZ);
            return scaleColour(edgeColour, roundToSteps(rimData[quad * FLOATS_PER_WALL + 5]
                    * (1 - smoothStep(FOG_START, FOG_END, distance))));
        });
        if (changed || RIM.isEmpty()) {
            RIM.rebuild(buffer -> {
                for (int quad = 0; quad < rimColours.length; quad++) drawQuad(buffer, rimData, quad, rimColours[quad]);
            });
        }
        RaidRender.submit(2, getType("sv_den_skin_rim", Blend.ADDITIVE, "crystal_top"), RIM, offsetX, offsetY, offsetZ);
    }

    private static void submitSparkles(int[] colours, float time, float offsetX, float offsetY, float offsetZ) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(camera.getLookVector()).cross(up).normalize();
        float phase = (time / 9f) % 1f;
        float lightStrength = smoothStep(0.30f, 0.52f, phase) * (1 - smoothStep(0.78f, 0.98f, phase));
        if (lightStrength > 0.01f) {
            RaidRender.submit(2, getType("sv_den_shaft", Blend.ADDITIVE, "shaft"), buffer -> {
                for (int ray = 0; ray < 7; ray++) {
                    double angle = -0.55 + ray * 0.18;
                    drawShaft(buffer, LIGHT_X + offsetX, LIGHT_Y + offsetY, LIGHT_Z + offsetZ, (float) (Math.sin(angle) * 9 + 1.5) + offsetX,
                            offsetY, (float) (-2.0 + Math.cos(angle * 2) * 3.0) + offsetZ, 1.2f + 0.3f * (ray % 3),
                            scaleColour(colours[3], lightStrength * (0.13f + 0.07f * ((ray * 37) % 5) / 5f)));
                }
            });
            RaidRender.submit(2, getType("sv_den_god_glow", Blend.ADDITIVE, "god_glow"),
                    buffer -> drawBillboard(buffer, LIGHT_X + offsetX, LIGHT_Y + offsetY, LIGHT_Z + offsetZ, right, up, 7,
                    scaleColour(colours[3], lightStrength * 0.9f)));
            RaidRender.submit(2, getType("sv_den_flare", Blend.ADDITIVE, "flare"),
                    buffer -> drawBillboard(buffer, LIGHT_X + offsetX, LIGHT_Y + offsetY, LIGHT_Z + offsetZ, right, up, 14,
                    grey(lightStrength)));
        }

        float r = getChannel(colours[0], 16);
        float g = getChannel(colours[0], 8);
        float b = getChannel(colours[0], 0);
        RaidRender.submit(2, getType("sv_den_glints", Blend.ADDITIVE, "glint"), buffer -> {
            for (Spark glint : GLINTS) {
                double wave = getWave(time * 0.35f + glint.phase);
                double waveSquared = wave * wave;
                double waveFourth = waveSquared * waveSquared;
                float glow = (float) (waveFourth * waveFourth * waveSquared);
                if (glow < 0.02f) continue;
                float x = glint.x + offsetX, y = glint.y + offsetY, z = glint.z + offsetZ;
                float brightness = glow * getHaze(x, y, z);
                drawBillboard(buffer, x, y, z, right, up, glint.size * (0.6f + 0.4f * glow),
                        rgb(brightness * (0.6f + 0.4f * r), brightness * (0.6f + 0.4f * g), brightness * (0.6f + 0.4f * b)));
            }
        });

        RaidRender.submit(2, getType("sv_den_motes", Blend.ADDITIVE, "white"), buffer -> {
            for (Spark mote : MOTES) {
                float rise = (time * 0.12f + mote.phase * 12f) % 12f;
                float x = mote.x + (float) Math.sin(time * 0.2f + mote.phase * 6.3f) * 0.6f + offsetX;
                float y = mote.y + rise + offsetY, z = mote.z + offsetZ;
                float brightness = 0.22f * (smoothStep(0f, 1.5f, rise) * (1 - smoothStep(10f, 12f, rise)) * getHaze(x, y, z));
                drawBillboard(buffer, x, y, z, right, up, mote.size,
                        rgb(brightness * (0.5f + 0.5f * r), brightness * (0.5f + 0.5f * g), brightness * (0.5f + 0.5f * b)));
            }
        });
    }

    // See-through walls need to go furthest first and the big ones at the back go before everything else
    private static void sortWalls(float x, float y, float z) {
        if (!Float.isNaN(sortX) && Math.abs(x - sortX) + Math.abs(y - sortY) + Math.abs(z - sortZ) < 0.5f) return;

        sortX = x;
        sortY = y;
        sortZ = z;
        int wallCount = wallData.length / FLOATS_PER_WALL;
        // The distance and the wall go in one number because that's faster to sort
        long[] keys = new long[wallCount];
        for (int wall = 0; wall < wallCount; wall++) {
            float distance = getLength(getMiddle(wallData, wall, 0) - x, getMiddle(wallData, wall, 1) - y, getMiddle(wallData, wall, 2) - z)
                    + (wall < backWallCount ? 1000f : 0f);
            keys[wall] = (long) Float.floatToIntBits(distance) << 32 | wall;
        }

        Arrays.sort(keys);
        int[] order = new int[wallCount];
        for (int k = 0; k < wallCount; k++) order[k] = (int) keys[wallCount - 1 - k];
        if (!Arrays.equals(order, wallOrder)) wallOrder = order;
    }

    private static boolean recolour(int[] colours, IntUnaryOperator getColour) {
        boolean changed = false;
        for (int i = 0; i < colours.length; i++) {
            int newColour = getColour.applyAsInt(i);
            changed |= newColour != colours[i];
            colours[i] = newColour;
        }
        return changed;
    }

    private static float getMiddle(float[] quads, int quad, int axis) {
        return (quads[quad * FLOATS_PER_WALL + axis] + quads[quad * FLOATS_PER_WALL + 12 + axis]) / 2;
    }

    private static void drawQuad(VertexConsumer buffer, float[] quads, int quad, int colour) {
        for (int corner = quad * FLOATS_PER_WALL; corner < (quad + 1) * FLOATS_PER_WALL; corner += 6) {
            addVertex(buffer, quads[corner], quads[corner + 1], quads[corner + 2], quads[corner + 3], quads[corner + 4], colour);
        }
    }

    private static void drawShaft(VertexConsumer buffer, float sx, float sy, float sz, float ex, float ey, float ez, float width,
            int colour) {
        float ax = ex - sx, ay = ey - sy, az = ez - sz;
        float vx = (sx + ex) / 2, vy = (sy + ey) / 2, vz = (sz + ez) / 2;
        float px = ay * vz - az * vy, py = az * vx - ax * vz, pz = ax * vy - ay * vx;
        float length = getLength(px, py, pz);
        if (length < 1e-4f) return;
        px /= length;
        py /= length;
        pz /= length;
        addVertex(buffer, sx - px * 0.35f, sy - py * 0.35f, sz - pz * 0.35f, 0, 0, colour);
        addVertex(buffer, sx + px * 0.35f, sy + py * 0.35f, sz + pz * 0.35f, 1, 0, colour);
        addVertex(buffer, ex + px * width, ey + py * width, ez + pz * width, 1, 1, colour);
        addVertex(buffer, ex - px * width, ey - py * width, ez - pz * width, 0, 1, colour);
    }

    static void drawBillboard(VertexConsumer buffer, float x, float y, float z, Vector3f right, Vector3f up, float radius, int colour) {
        float rx = right.x() * radius, ry = right.y() * radius, rz = right.z() * radius;
        float ux = up.x() * radius, uy = up.y() * radius, uz = up.z() * radius;
        addVertex(buffer, x - rx - ux, y - ry - uy, z - rz - uz, 0, 1, colour);
        addVertex(buffer, x + rx - ux, y + ry - uy, z + rz - uz, 1, 1, colour);
        addVertex(buffer, x + rx + ux, y + ry + uy, z + rz + uz, 1, 0, colour);
        addVertex(buffer, x - rx + ux, y - ry + uy, z - rz + uz, 0, 0, colour);
    }

    static void addVertex(VertexConsumer buffer, float x, float y, float z, float u, float v, int colour) {
        buffer.addVertex(x, y, z).setUv(u, v).setColor(colour);
    }

    private static double getWave(float turns) { return Math.max(0, Math.sin(2 * Math.PI * turns)); }

    private static float getLength(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static float getHaze(float x, float y, float z) {
        return 1 - 0.35f * smoothStep(20, 90, getLength(x, y, z));
    }

    private static float smoothStep(float start, float end, float x) {
        float t = Math.max(0, Math.min(1, (x - start) / (end - start)));
        return t * t * (3 - 2 * t);
    }

    // Rounded to 16 steps or every tiny change would send the walls again
    private static float roundToSteps(float value) { return Math.round(value * 16f) / 16f; }
    private static float getChannel(int rgb, int shift) { return (rgb >> shift & 255) / 255f; }

    private static int scaleChannel(int channel, float amount) {
        return Math.max(0, Math.min(255, Math.round(channel * amount)));
    }

    private static int rgb(float r, float g, float b) {
        return 0xFF000000 | scaleChannel(255, r) << 16 | scaleChannel(255, g) << 8 | scaleChannel(255, b);
    }

    private static int grey(float brightness) { return rgb(brightness, brightness, brightness); }

    private static int scaleColour(int rgb, float amount) {
        return 0xFF000000 | scaleChannel(rgb >> 16 & 255, amount) << 16
                | scaleChannel(rgb >> 8 & 255, amount) << 8 | scaleChannel(rgb & 255, amount);
    }

    static int getTeraColour(String type) {
        if (load()) return COLOURS.getOrDefault(type, COLOURS.get("normal"))[2];
        return 0xFFFFFF;
    }

    public static int getFogColour(String teraType) {
        if (MaxRaids.STELLAR.equals(teraType)) return MAX_FOG_COLOUR;
        if (load()) return scaleColour(COLOURS.getOrDefault(teraType, COLOURS.get("normal"))[0], 0.09f) & 0xFFFFFF;
        return -1;
    }

    private static boolean load() {
        if (loaded || failed) return loaded;

        try (InputStream raw = Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("sv_den/gamelook.bin"));
                DataInputStream input = new DataInputStream(new BufferedInputStream(raw))) {
            if (!new String(input.readNBytes(4)).equals("SVD9")) throw new IllegalStateException("not an SVD9 file");
            input.readInt();
            float[] front = readFloats(input, FLOATS_PER_WALL);
            float[] sides = readFloats(input, FLOATS_PER_WALL);
            float[] back = readFloats(input, FLOATS_PER_WALL);
            wallData = Floats.concat(back, front, sides);
            backWallCount = back.length / FLOATS_PER_WALL;
            wallColours = new int[wallData.length / FLOATS_PER_WALL];
            FloatArrayList above = new FloatArrayList();
            for (int i = back.length; i < wallData.length; i += FLOATS_PER_WALL) {
                if (Math.min(Math.min(wallData[i + 1], wallData[i + 7]), Math.min(wallData[i + 13], wallData[i + 19])) <= 0.3f) continue;
                for (int corner = i; corner < i + FLOATS_PER_WALL; corner += 6) above.addElements(above.size(), wallData, corner, 5);
            }
            reflectionData = above.toFloatArray();
            crystalTopData = readFloats(input, FLOATS_PER_FLAT_QUAD);
            FloatArrayList edges = new FloatArrayList();
            for (int remaining = input.readInt(); remaining > 0; remaining--) {
                float[] quad = readFloats(input, 1, FLOATS_PER_WALL);
                if (input.readByte() == 2) edges.addElements(edges.size(), quad);
            }
            rimData = edges.toFloatArray();
            rimColours = new int[rimData.length / FLOATS_PER_WALL];
            flakeData = readFloats(input, FLOATS_PER_FLAKE);
            float[] anchors = readFloats(input, 4);
            for (int remaining = input.readInt(); remaining > 0; remaining--) {
                String name = input.readUTF();
                int[] colours = new int[5];
                for (int part = 0; part < 5; part++) colours[part] = input.readUnsignedByte() << 16 | input.readUnsignedShort();
                COLOURS.put(name, colours);
            }
            scatterLights(anchors);
            loaded = true;
        } catch (IOException | RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't read sv_den/gamelook.bin, the Tera den won't be drawn", e);
        }
        return loaded;
    }

    private static float[] readFloats(DataInputStream input, int floatsPerItem) throws IOException {
        return readFloats(input, input.readInt(), floatsPerItem);
    }

    private static float[] readFloats(DataInputStream input, int count, int floatsPerItem) throws IOException {
        float[] values = new float[count * floatsPerItem];
        for (int i = 0; i < values.length; i++) values[i] = input.readFloat();
        return values;
    }

    // The seed has to stay the same or every den looks different
    private static void scatterLights(float[] anchors) {
        Random random = new Random(20261210L);
        for (int i = 0; i < GLINTS.length; i++) {
            boolean onCrystal = i % 5 < 3 && anchors.length > 0;
            int anchor = onCrystal ? random.nextInt(anchors.length / 4) * 4 : 0;
            double angle = random.nextDouble() * Math.PI * 2;
            double distance;
            if (onCrystal) distance = Math.sqrt(random.nextDouble()) * anchors[anchor + 3];
            else distance = 4 + random.nextDouble() * 24;
            float y;
            if (onCrystal) y = anchors[anchor + 1] + 0.1f + random.nextFloat() * 1.4f;
            else y = 0.1f + random.nextFloat() * 2.5f;
            float anchorX = 0;
            float anchorZ = 0;
            if (onCrystal) {
                anchorX = anchors[anchor];
                anchorZ = anchors[anchor + 2];
            }
            GLINTS[i] = new Spark(anchorX + (float) (Math.cos(angle) * distance), y, anchorZ + (float) (Math.sin(angle) * distance),
                    0.25f + random.nextFloat() * 0.35f, random.nextFloat());
        }

        for (int i = 0; i < CAUSTICS.length; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = 3.5f + Math.pow(random.nextDouble(), 2.5) * (22f - 3.5f);
            float tilt = (random.nextFloat() - 0.5f) * 1.2f;
            float cos = (float) Math.cos(tilt), sin = (float) Math.sin(tilt);
            CAUSTICS[i] = new Caustic((float) (Math.cos(angle) * distance), (float) (Math.sin(angle) * distance), cos * 2, sin * 2,
                    -sin * 0.125f, cos * 0.125f, 0.4f + random.nextFloat() * 0.6f, 6f + random.nextFloat() * 6f,
                    random.nextFloat() * 0.85f);
        }

        for (int i = 0; i < MOTES.length; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = Math.sqrt(random.nextDouble()) * 30;
            MOTES[i] = new Spark((float) (Math.cos(angle) * distance), 0.2f + random.nextFloat() * 1.5f,
                    (float) (Math.sin(angle) * distance), 0.05f + random.nextFloat() * 0.07f, random.nextFloat());
        }
    }
}

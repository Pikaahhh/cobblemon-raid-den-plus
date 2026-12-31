package dev.raiddenplus.megafight;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static dev.raiddenplus.maxmove.MaxMoveFx.add;
import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.cross;
import static dev.raiddenplus.maxmove.MaxMoveFx.lengthOf;
import static dev.raiddenplus.maxmove.MaxMoveFx.mul;
import static dev.raiddenplus.maxmove.MaxMoveFx.normalise;
import static dev.raiddenplus.maxmove.MaxMoveFx.sub;

// Big pictures get drawn as lots of small chunks to look like Minecraft up close
final class ZaFxSim {
    static final double FPS = 30;
    static final double NEAR_FADE_START = 1.5;
    static final float MIN_ALPHA = 0.02f;
    private static final double TEXEL = 1.0 / 16;
    private static final double MAX_WHOLE_SIZE = 1.4;
    private static final double MIN_SIZE = 2 * TEXEL;
    private static final double CHUNK_SPACING = 0.42;
    private static final double MIN_COVERAGE = 0.3;

    private static final double MAX_GLOW_SIZE = 0.75;
    private static final int MAX_BURSTS = 120;
    private static final int MAX_PARTICLES = 200;
    private static final int MAX_MESHES = 6;

    private static final int OWN_TURN = 3;
    private static final int OWN_TURN_LYING = 4;
    private static final int ALONG_FLIGHT = 5;
    private static final int MESH_ALONG_FLIGHT = 6;
    private static final int PLAY_ONCE = 1;

    private static final int MAX_PICTURE_CHUNKS = 40;
    private static final int MAX_MESH_CHUNKS = 120;
    private static final int MAX_PARTICLE_CHUNKS = 160;
    private static final float MIN_GLOW_BRIGHTNESS = 0.8f;
    private static final Map<String, Optional<Texels>> TEXTURES = new ConcurrentHashMap<>();

    record Anchor(double[] origin, double[] left, double[] forward, double scale) {
        double[] toWorld(double[] local) {
            return new double[]{scale * (left[0] * local[0] + forward[0] * local[2]), scale * local[1],
                    scale * (left[2] * local[0] + forward[2] * local[2])};
        }
    }

    interface QuadSink {
        void addQuad(String texture, boolean isGlowing, double[] corners, float[] uv, int argb);
    }

    record View(double[] eye, double[] right, double[] up, QuadSink out) {}

    private ZaFxSim() {}

    static double getLengthSeconds(List<ZaFxData.Emitter> emitters, double stopSeconds) {
        double latest = 0;
        double stopFrame = stopSeconds < 0 ? 10 * FPS : stopSeconds * FPS;
        for (ZaFxData.Emitter emitter : emitters) {
            double lastSpawn = emitter.emission()[1] + emitter.emission()[2];
            double end;
            if (emitter.emission()[0] == 0) end = stopFrame;
            else if (stopSeconds < 0) end = lastSpawn;
            else end = Math.min(lastSpawn, stopFrame);
            latest = Math.max(latest, end + emitter.life() + emitter.maxExtraLife());
        }
        return latest / FPS;
    }

    static void draw(List<ZaFxData.Emitter> emitters, Anchor anchor, double seconds, double stopSeconds, long seed, View view) {
        long salt = seed * 31;
        for (ZaFxData.Emitter emitter : emitters) {
            drawEmitter(emitter, anchor, seconds * FPS, stopSeconds >= 0 ? stopSeconds * FPS : Double.MAX_VALUE, salt, view);
            salt += 0x9E3779B9L;
        }
    }

    private static void drawEmitter(ZaFxData.Emitter emitter, Anchor anchor, double frame, double stopFrame, long salt, View view) {
        float[] emission = emitter.emission();
        double start = emission[1];
        double end = stopFrame;
        if (emission[0] != 0) end = Math.min(start + Math.max(1, emission[2]), stopFrame);
        double rate = emission[3];
        int burstInterval = Math.max(1, Math.round(emission[4]));
        int drawn = 0;
        int maxDrawn = MAX_PARTICLES;
        if (emitter.mesh() != null) maxDrawn = MAX_MESHES;
        int firstBurst = (int) Math.max(0, Math.floor((frame - (emitter.life() + emitter.maxExtraLife()) - start) / burstInterval) - 1);
        for (int burst = firstBurst; burst < MAX_BURSTS + firstBurst && drawn < maxDrawn; burst++) {
            double bornAt = start + (double) burst * burstInterval + Math.floor(hash(salt, burst, 7) * emission[5]);
            double age = frame - bornAt;
            if (bornAt >= end || age < 0) break;
            int count = (int) Math.floor(rate) + (hash(salt, burst, 3) < rate - Math.floor(rate) ? 1 : 0);
            for (int index = 0; index < count && drawn < maxDrawn; index++) {
                long seed = salt * 1_000_003L + burst * 977L + index;
                int life = emitter.life() + (int) Math.floor(hash(seed, 1) * (emitter.maxExtraLife() + 1));
                if (age < life && new Particle(emitter, seed, anchor, view).draw(index, count, age, age / life)) drawn++;
            }
        }
    }

    private static final class Particle {
        private final ZaFxData.Emitter emitter;
        private final long seed;
        private final Anchor anchor;
        private final View view;
        private double[] centre;
        private float[] rgb;
        private float alpha;
        private float nearFade;
        private int chunksDrawn;

        Particle(ZaFxData.Emitter emitter, long seed, Anchor anchor, View view) {
            this.emitter = emitter;
            this.seed = seed;
            this.anchor = anchor;
            this.view = view;
        }

        boolean draw(int index, int count, double age, double lifeProgress) {
            alpha = getAlpha(emitter.alphaKeys(), lifeProgress);
            if (alpha < MIN_ALPHA) return false;

            float[] launch = emitter.launch();
            float[] baseSize = emitter.baseSize();
            float[] growth;
            if (emitter.sizeKeys().length > 0) growth = interpolateKeys(emitter.sizeKeys(), lifeProgress);
            else growth = new float[]{1, 1, 1};
            float[] rotation = emitter.rotation();
            double[] startPos = getSpawnOffset(index, count);
            double[] pos = new double[3];
            double[] velocity = new double[3];
            double[] angles = new double[3];
            for (int i = 0; i < 3; i++) startPos[i] += emitter.offset()[i];
            double[] outwards = lengthOf(startPos) < 1e-6 ? getRandomDirection(30) : normalise(startPos);
            double[] direction = normalise(new double[]{launch[2], launch[3], launch[4]});
            if (launch[5] > 0) direction = spreadDirection(direction, Math.toRadians(launch[5]));
            double speedScale = 1 - clamp01(launch[6]) * hash(seed, 33);
            double air = emitter.speedKept();
            double dragLeft = Math.pow(air, age);
            double travelTime = air >= 0.999 ? age : (1 - dragLeft) / (1 - air);
            for (int i = 0; i < 3; i++) {
                double speed = (outwards[i] * launch[0] + direction[i] * launch[1]) * speedScale;
                pos[i] = startPos[i] + speed * travelTime + 0.5 * emitter.gravity()[i] * age * age;
                velocity[i] = speed * dragLeft + emitter.gravity()[i] * age;
                angles[i] = rotation[i] + rotation[3 + i] * (2 * hash(seed, 50 + i) - 1)
                        + (rotation[6 + i] + rotation[9 + i] * (2 * hash(seed, 60 + i) - 1)) * age;
            }

            centre = add(anchor.origin, anchor.toWorld(tilt(pos)));
            velocity = anchor.toWorld(tilt(velocity));
            double shrink = 1 - emitter.sizeRandomness()[0] * hash(seed, 40);
            double sizeX = baseSize[0] * shrink * growth[0];
            double sizeY = baseSize[1] * shrink * growth[1];
            double sizeZ = baseSize[2] * shrink * growth[2];
            if (Math.abs(sizeX) + Math.abs(sizeY) + Math.abs(sizeZ) < 1e-4) return false;
            double cameraDistance = lengthOf(sub(centre, view.eye));
            double radius = anchor.scale * Math.max(Math.abs(sizeX), Math.max(Math.abs(sizeY), Math.abs(sizeZ))) * 0.6;
            double visibility = clamp01((cameraDistance - radius - NEAR_FADE_START) / (emitter.isGlowing() ? 3 : 1));
            if (alpha * visibility < MIN_ALPHA) return false;
            nearFade = (float) visibility;
            rgb = getColour(emitter.colourKeys(), lifeProgress);
            float[] uv = getUv(age, lifeProgress);
            if (emitter.mesh() != null) {
                drawMesh(ZaFxData.getMesh(emitter.mesh()), getAxes(velocity, angles), new double[]{sizeX, sizeY, sizeZ}, uv);
            } else if (emitter.facing() == ALONG_FLIGHT) {
                double[] along = normalise(lengthOf(velocity) < 1e-6 ? anchor.toWorld(new double[]{0, 1, 0}) : velocity);
                double[] across = cross(along, sub(view.eye, centre));
                double acrossLength = lengthOf(across);
                drawPiece(mul(acrossLength < 1e-6 ? view.right : mul(across, 1 / acrossLength), anchor.scale * sizeX / 2),
                        mul(along, anchor.scale * sizeY / 2), uv, false);
            } else {
                double cos = Math.cos(angles[2]), sin = Math.sin(angles[2]);
                double maxHalfSize = 0.25 * cameraDistance;
                double halfWidth = Math.min(anchor.scale * Math.abs(sizeX) / 2, maxHalfSize);
                double halfHeight = Math.min(anchor.scale * Math.abs(sizeY) / 2, maxHalfSize);
                drawPiece(add(mul(view.right, cos * halfWidth), mul(view.up, sin * halfWidth)),
                        add(mul(view.right, -sin * halfHeight), mul(view.up, cos * halfHeight)), uv, true);
            }
            return true;
        }

        private double[] tilt(double[] local) {
            return rotate(local, emitter.tilt()[0], emitter.tilt()[1], emitter.tilt()[2]);
        }

        private float[] getUv(double age, double lifeProgress) {
            int columns = emitter.sheetGrid()[0];
            int rows = emitter.sheetGrid()[1];
            int pictureCount = emitter.getPictureCount();
            if (pictureCount == 1) {
                float[] scroll = emitter.uvWindow();
                float x = (float) (scroll[2] + scroll[0] * age), y = (float) (scroll[3] + scroll[1] * age);
                return new float[]{x, y, x + scroll[4], y + scroll[5]};
            }

            int[] pictures = emitter.frames().pictures();
            int picture;
            if (pictures == null) picture = (int) Math.floor(hash(seed, 70) * pictureCount);
            else if (emitter.frames().playMode() == PLAY_ONCE) {
                picture = pictures[Math.min(pictures.length - 1, (int) Math.floor(lifeProgress * pictures.length))];
            } else {
                picture = pictures[(int) (Math.floor(age / emitter.frames().framesEach()) % pictures.length)];
            }
            float column = picture % pictureCount % columns, row = picture % pictureCount / columns;
            return new float[]{column / columns, row / rows, (column + 1) / columns, (row + 1) / rows};
        }

        private double[][] getAxes(double[] velocity, double[] angles) {
            double scale = anchor.scale;
            if (emitter.facing() == OWN_TURN || emitter.facing() == OWN_TURN_LYING) {
                double[][] ownAxes = new double[3][];
                for (int i = 0; i < 3; i++) {
                    double[] axis = new double[3];
                    axis[i] = 1;
                    ownAxes[i] = anchor.toWorld(tilt(rotate(axis, angles[0], angles[1], angles[2])));
                }
                if (emitter.facing() == OWN_TURN) return ownAxes;
                return new double[][]{ownAxes[0], mul(ownAxes[2], -1), ownAxes[1]};
            }

            if (emitter.facing() == MESH_ALONG_FLIGHT) {
                double[] y = lengthOf(velocity) < 1e-9 ? new double[]{0, 1, 0} : normalise(velocity);
                double[] x = normalise(cross(y, anchor.forward));
                return new double[][]{mul(x, scale), mul(y, scale), mul(cross(x, y), scale)};
            }

            double[] z = normalise(sub(view.eye, centre));
            double[] x = normalise(cross(new double[]{0, 1, 0}, z));
            double[] y = cross(z, x);
            double cos = Math.cos(angles[2]), sin = Math.sin(angles[2]);
            return new double[][]{mul(add(mul(x, cos), mul(y, sin)), scale), mul(add(mul(x, -sin), mul(y, cos)), scale), mul(z, scale)};
        }

        private void drawPiece(double[] halfWidth, double[] halfHeight, float[] uv, boolean canGlow) {
            double width = 2 * lengthOf(halfWidth), height = 2 * lengthOf(halfHeight);
            double size = Math.max(width, height);
            double scale = 1;
            if (size < 1e-5) return;
            if (size < MIN_SIZE) scale = MIN_SIZE / size;
            else if (size > MAX_WHOLE_SIZE && canGlow && emitter.isGlowing() && emitter.getPictureCount() == 1) {
                scale = Math.min(0.75, size * 0.4) / size;
            }

            halfWidth = mul(halfWidth, scale);
            halfHeight = mul(halfHeight, scale);
            width *= scale;
            height *= scale;
            size *= scale;
            Texels texture = getTexture(emitter.texture());
            if (size > MAX_WHOLE_SIZE && texture != null && size < 3 * Math.max(1e-6, Math.min(width, height))) {
                drawAsChunks(texture, halfWidth, halfHeight, width, height, uv);
                return;
            }
            boolean isGlowing = emitter.isGlowing() && size <= MAX_GLOW_SIZE;
            int argb = getColourInSteps(isGlowing, alpha);
            double[] corners = getCorners(centre, mul(halfWidth, snapToPixels(width) / Math.max(1e-6, width)),
                    mul(halfHeight, snapToPixels(height) / Math.max(1e-6, height)));
            if (argb != 0) {
                view.out.addQuad(emitter.texture(), isGlowing, corners,
                        new float[]{uv[0], uv[3], uv[2], uv[3], uv[2], uv[1], uv[0], uv[1]}, argb);
            }
        }

        private int getColourInSteps(boolean isGlowing, float wantedAlpha) {
            float steppedAlpha = 0;
            if (wantedAlpha >= 0.5f) steppedAlpha = 1;
            else if (wantedAlpha >= 0.18f) steppedAlpha = 0.5f;
            float shownAlpha = (isGlowing ? (float) Math.ceil(clamp01(wantedAlpha * Math.min(1.5f, emitter.glowStrength())) * 4 - 1e-6) / 4f
                    : steppedAlpha) * nearFade;
            if (shownAlpha < MIN_ALPHA) return 0;
            return ZaFxSim.packColour(emitter.isGlowing() && !isGlowing ? brighten(rgb) : rgb, shownAlpha);
        }

        private void drawAsChunks(Texels texture, double[] halfWidth, double[] halfHeight, double width, double height, float[] uv) {
            double chunkScale = getChunkScale(alpha);
            if (chunkScale <= 0 || nearFade < MIN_ALPHA) return;

            int columns = Math.max(1, (int) Math.round(width / CHUNK_SPACING));
            int rows = Math.max(1, (int) Math.round(height / CHUNK_SPACING));
            if (columns * rows > MAX_PICTURE_CHUNKS) {
                double shrink = Math.sqrt(MAX_PICTURE_CHUNKS / (double) (columns * rows));
                columns = Math.max(1, (int) Math.floor(columns * shrink));
                rows = Math.max(1, (int) Math.floor(rows * shrink));
            }

            double cell = Math.min(width / columns, height / rows);
            double jitter = cell * 0.18;
            double[] widthDirection = normalise(halfWidth);
            double[] heightDirection = normalise(halfHeight);
            for (int column = 0; column < columns; column++) {
                for (int row = 0; row < rows; row++) {
                    double left = column / (double) columns;
                    double right = (column + 1) / (double) columns;
                    double low = row / (double) rows;
                    double high = (row + 1) / (double) rows;
                    float[] sampled = texture.sample(uv[0] + (uv[2] - uv[0]) * left, uv[3] + (uv[1] - uv[3]) * low,
                            uv[0] + (uv[2] - uv[0]) * right, uv[3] + (uv[1] - uv[3]) * high);
                    if (sampled[0] < MIN_COVERAGE) continue;
                    long salt = seed * 131 + column * 977L + row;
                    double[] pos = add(centre, add(mul(halfWidth, (left + right) - 1), mul(halfHeight, (low + high) - 1)));
                    pos = add(pos, add(mul(widthDirection, jitter * (2 * hash(salt, 1) - 1)),
                            mul(heightDirection, jitter * (2 * hash(salt, 2) - 1))));
                    double halfSize = snapToPixels(cell * 0.9 * chunkScale * (sampled[0] >= 0.7 ? 1 : 0.75)) / 2;
                    drawChunk(pos, mul(widthDirection, halfSize), mul(heightDirection, halfSize), sampled, salt);
                }
            }
        }

        private void drawChunk(double[] pos, double[] halfWidth, double[] halfHeight, float[] sampled, long salt) {
            if (chunksDrawn++ >= MAX_PARTICLE_CHUNKS) return;
            float[] base = rgb;
            if (emitter.isGlowing()) base = brighten(rgb);
            float[] colour = new float[3];
            float brightest = Math.max(1e-3f, Math.max(sampled[1], Math.max(sampled[2], sampled[3])));
            float brightness = 0.7f + (1 - 0.7f) * brightest;
            for (int i = 0; i < 3; i++) colour[i] = base[i] * sampled[i + 1] / brightest * brightness;
            for (int turns = (int) (hash(salt, 4) * 4); turns > 0; turns--) {
                double[] previous = halfWidth;
                halfWidth = halfHeight;
                halfHeight = mul(previous, -1);
            }
            float x = (int) (hash(salt, 3) * 4) / 4f;
            view.out.addQuad("rdp_chunk", false, getCorners(pos, halfWidth, halfHeight), new float[]{x, 1, x + 0.25f, 1, x + 0.25f, 0, x, 0},
                    ZaFxSim.packColour(colour, nearFade));
        }

        private void drawMesh(ZaFxData.Prim mesh, double[][] axes, double[] size, float[] uvRect) {
            float[] positions = mesh.positions();
            float[] uvs = mesh.uvs();
            float[] alphas = mesh.alphas();
            int[] triangles = mesh.triangles();
            double[][] corners = new double[positions.length / 3][];
            float[][] cornerUvs = new float[corners.length][];
            double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, max = mul(min, -1);
            for (int i = 0; i < corners.length; i++) {
                double x = positions[i * 3] * size[0], y = positions[i * 3 + 1] * size[1], z = positions[i * 3 + 2] * size[2];
                corners[i] = new double[3];
                for (int axis = 0; axis < 3; axis++) {
                    corners[i][axis] = centre[axis] + axes[0][axis] * x + axes[1][axis] * y + axes[2][axis] * z;
                    min[axis] = Math.min(min[axis], corners[i][axis]);
                    max[axis] = Math.max(max[axis], corners[i][axis]);
                }
                cornerUvs[i] = new float[]{uvRect[0] + uvs[i * 2] * (uvRect[2] - uvRect[0]),
                        uvRect[1] + (1 - uvs[i * 2 + 1]) * (uvRect[3] - uvRect[1])};
            }

            double extent = lengthOf(sub(max, min));
            double chunkedArea = 0;
            boolean isGlowing = emitter.isGlowing() && extent <= MAX_GLOW_SIZE;
            Texels texture = getTexture(emitter.texture());
            double[] chunkedAreas = new double[triangles.length / 3]; // How big each triangle is if it'd be blurry up close, 0 if it's fine
            for (int triangle = 0; triangle < chunkedAreas.length && texture != null
                    && extent > (emitter.isGlowing() ? 2.5 : 4); triangle++) {
                int a = triangles[triangle * 3];
                int b = triangles[triangle * 3 + 1];
                int c = triangles[triangle * 3 + 2];
                double triangleArea = 0.5 * lengthOf(cross(sub(corners[b], corners[a]), sub(corners[c], corners[a])));
                double texelCount = 0.5 * Math.abs((cornerUvs[b][0] - cornerUvs[a][0]) * (cornerUvs[c][1] - cornerUvs[a][1])
                        - (cornerUvs[c][0] - cornerUvs[a][0]) * (cornerUvs[b][1] - cornerUvs[a][1])) * texture.width * texture.height;
                if (triangleArea <= 1e-6 || texelCount / triangleArea >= 100) continue;
                chunkedAreas[triangle] = triangleArea;
                chunkedArea += triangleArea;
            }

            double spacing = Math.max(CHUNK_SPACING, Math.sqrt(chunkedArea / MAX_MESH_CHUNKS));
            for (int triangle = 0; triangle < chunkedAreas.length; triangle++) {
                int a = triangles[triangle * 3];
                int b = triangles[triangle * 3 + 1];
                int c = triangles[triangle * 3 + 2];
                float shownAlpha = alpha * (alphas == null ? 1 : (float) clamp01((alphas[a] + alphas[b] + alphas[c]) / 3f));
                if (chunkedAreas[triangle] > 0) {
                    drawTriangleChunks(texture, new double[][]{corners[a], corners[b], corners[c]},
                            new float[][]{cornerUvs[a], cornerUvs[b], cornerUvs[c]}, triangle, chunkedAreas[triangle] / (spacing * spacing),
                            getChunkScale(shownAlpha));
                    continue;
                }
                int argb = getColourInSteps(isGlowing, shownAlpha);
                if (argb == 0) continue;
                double[] quad = {corners[a][0], corners[a][1], corners[a][2], corners[b][0], corners[b][1], corners[b][2], corners[c][0],
                        corners[c][1], corners[c][2], corners[c][0], corners[c][1], corners[c][2]};
                view.out.addQuad(emitter.texture(), isGlowing, quad,
                        new float[]{cornerUvs[a][0], cornerUvs[a][1], cornerUvs[b][0], cornerUvs[b][1], cornerUvs[c][0], cornerUvs[c][1],
                        cornerUvs[c][0], cornerUvs[c][1]}, argb);
            }
        }

        private void drawTriangleChunks(Texels texture, double[][] corners, float[][] cornerUvs, int triangle, double wantedCount,
                double chunkScale) {
            if (chunkScale <= 0) return;

            int count = (int) Math.floor(wantedCount) + (hash(seed, 900 + triangle, 1) < wantedCount - Math.floor(wantedCount) ? 1 : 0);
            for (int i = 0; i < count; i++) {
                long salt = seed * 7919 + triangle * 131L + i;
                double weight1 = hash(salt, 5);
                double weight2 = hash(salt, 6);
                if (weight1 + weight2 > 1) {
                    weight1 = 1 - weight1;
                    weight2 = 1 - weight2;
                }
                double weight0 = 1 - weight1 - weight2;
                double u = cornerUvs[0][0] * weight0 + cornerUvs[1][0] * weight1 + cornerUvs[2][0] * weight2;
                double v = cornerUvs[0][1] * weight0 + cornerUvs[1][1] * weight1 + cornerUvs[2][1] * weight2;
                float[] sampled = texture.sample(u - 0.5 / texture.width, v - 0.5 / texture.height, u + 0.5 / texture.width,
                        v + 0.5 / texture.height);
                if (sampled[0] < MIN_COVERAGE) continue;
                double halfSize = snapToPixels(0.25 * chunkScale) / 2;
                drawChunk(add(add(mul(corners[0], weight0), mul(corners[1], weight1)), mul(corners[2], weight2)), mul(view.right, halfSize),
                        mul(view.up, halfSize), sampled, salt);
            }
        }

        private double[] getSpawnOffset(int index, int count) {
            float[] shape = emitter.spawnShape();
            int type = (int) shape[0];
            double share;
            if (type == 2 || type == 13) share = (index + 0.5) / Math.max(1, count);
            else share = hash(seed, 80);
            double angle = shape[5] + share * shape[6];
            double distanceShare = 1;
            if (type == 3 || type == 9) distanceShare = Math.sqrt(hash(seed, 81));
            return switch (type) {
                case 1, 2, 3 -> new double[]{shape[1] * distanceShare * Math.cos(angle), 0, shape[3] * distanceShare * Math.sin(angle)};
                case 7 -> {
                    double[] direction = getRandomDirection(82);
                    double depthProgress = Math.cbrt(hash(seed, 83));
                    yield new double[]{direction[0] * shape[1] * depthProgress, direction[1] * shape[2] * depthProgress,
                            direction[2] * shape[3] * depthProgress};
                }
                case 8, 9 -> new double[]{shape[1] * distanceShare * Math.cos(angle), shape[2] * (2 * hash(seed, 84) - 1),
                        shape[3] * distanceShare * Math.sin(angle)};
                case 12, 13 -> new double[]{0, 0, shape[8] * (share - 0.5)};
                default -> new double[3];
            };
        }

        private double[] getRandomDirection(int salt) {
            double y = 2 * hash(seed, salt, 1) - 1;
            double angle = 2 * Math.PI * hash(seed, salt, 2);
            double radius = Math.sqrt(Math.max(0, 1 - y * y));
            return new double[]{radius * Math.cos(angle), y, radius * Math.sin(angle)};
        }

        private double[] spreadDirection(double[] direction, double maxAngle) {
            double[] side = normalise(cross(direction, Math.abs(direction[1]) < 0.9 ? new double[]{0, 1, 0} : new double[]{1, 0, 0}));
            double[] up = cross(side, direction);
            double angle = maxAngle * Math.sqrt(hash(seed, 90));
            double around = 2 * Math.PI * hash(seed, 91);
            double sin = Math.sin(angle);
            return normalise(add(mul(direction, Math.cos(angle)), add(mul(side, sin * Math.cos(around)), mul(up, sin * Math.sin(around)))));
        }

        private float[] getColour(float[][] keys, double lifeProgress) {
            float[] last = keys[keys.length - 1];
            if (keys.length == 1 || last[0] != keys[0][0]) return interpolateKeys(keys, lifeProgress);
            float[] randomKey = keys[(int) Math.floor(hash(seed, 95) * keys.length)];
            return new float[]{randomKey[1], randomKey[2], randomKey[3]};
        }
    }

    record Texels(int width, int height, int[] pixels) {
        float[] sample(double u0, double v0, double u1, double v1) {
            int x0 = (int) Math.floor(Math.min(u0, u1) * width);
            int x1 = (int) Math.ceil(Math.max(u0, u1) * width) - 1;
            int y0 = (int) Math.floor(Math.min(v0, v1) * height);
            int y1 = (int) Math.ceil(Math.max(v0, v1) * height) - 1;
            if (x1 < x0) x0 = x1 = (int) Math.floor((u0 + u1) / 2 * width);
            if (y1 < y0) y0 = y1 = (int) Math.floor((v0 + v1) / 2 * height);
            double a = 0;
            double r = 0, g = 0, b = 0;
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    int pixel = pixels[Math.floorMod(y, height) * width + Math.floorMod(x, width)];
                    double alpha = (pixel >>> 24) / 255.0;
                    a += alpha;
                    r += alpha * (pixel >> 16 & 255);
                    g += alpha * (pixel >> 8 & 255);
                    b += alpha * (pixel & 255);
                }
            }

            if (a <= 0) return new float[]{0, 1, 1, 1};
            int pixelCount = (x1 - x0 + 1) * (y1 - y0 + 1);
            return new float[]{(float) (a / pixelCount), (float) (r / a / 255), (float) (g / a / 255), (float) (b / a / 255)};
        }
    }

    private static Texels getTexture(String name) {
        return TEXTURES.computeIfAbsent(name, key -> Optional.ofNullable(ZaFxClient.readTexels(key))).orElse(null);
    }

    static void clearTexels() { TEXTURES.clear(); }

    private static double getChunkScale(float alpha) {
        if (alpha < 0.18f) return 0;
        if (alpha >= 0.7f) return 1;
        return alpha >= 0.4f ? 0.75 : 0.5;
    }

    private static float[] brighten(float[] colour) {
        float brightest = Math.max(colour[0], Math.max(colour[1], colour[2]));
        if (brightest >= MIN_GLOW_BRIGHTNESS) return colour;
        if (brightest < 1e-3f) return new float[]{MIN_GLOW_BRIGHTNESS, MIN_GLOW_BRIGHTNESS, MIN_GLOW_BRIGHTNESS};
        float scale = MIN_GLOW_BRIGHTNESS / brightest;
        return new float[]{colour[0] * scale, colour[1] * scale, colour[2] * scale};
    }

    private static double snapToPixels(double size) {
        double step = size < 1 ? TEXEL : 2 * TEXEL;
        return Math.max(TEXEL, Math.round(size / step) * step);
    }

    static double[] getCorners(double[] centre, double[] halfWidth, double[] halfHeight) {
        double[] corners = new double[12];
        for (int i = 0; i < 3; i++) {
            corners[i] = centre[i] - halfWidth[i] - halfHeight[i];
            corners[3 + i] = centre[i] + halfWidth[i] - halfHeight[i];
            corners[6 + i] = centre[i] + halfWidth[i] + halfHeight[i];
            corners[9 + i] = centre[i] - halfWidth[i] + halfHeight[i];
        }
        return corners;
    }

    private static double[] rotate(double[] vector, double angleX, double angleY, double angleZ) {
        double cos = Math.cos(angleX), sin = Math.sin(angleX);
        double x = vector[0], y = vector[1] * cos - vector[2] * sin, z = vector[1] * sin + vector[2] * cos;
        cos = Math.cos(angleY);
        sin = Math.sin(angleY);
        double rotatedX = x * cos + z * sin, rotatedZ = -x * sin + z * cos;
        cos = Math.cos(angleZ);
        sin = Math.sin(angleZ);
        return new double[]{rotatedX * cos - y * sin, rotatedX * sin + y * cos, rotatedZ};
    }

    private static float getAlpha(float[][] keys, double lifeProgress) {
        if (lifeProgress <= keys[0][0]) return keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            float[] before = keys[i - 1];
            float[] after = keys[i];
            if (lifeProgress <= after[0]) {
                return (float) (before[1] + (after[1] - before[1]) * ((lifeProgress - before[0]) / Math.max(1e-6, after[0] - before[0])));
            }
        }
        return keys[keys.length - 1][1];
    }

    // Gets the size or colour at this point in a particle's life. Each key is the time and then three values
    private static float[] interpolateKeys(float[][] keys, double lifeProgress) {
        int i = 0;
        while (i < keys.length - 1 && lifeProgress > keys[i][0]) i++;
        float[] after = keys[i];
        float[] before;
        if (i == 0 || lifeProgress > after[0]) before = after;
        else before = keys[i - 1];
        float progress = (float) ((lifeProgress - before[0]) / Math.max(1e-6, after[0] - before[0]));
        return new float[]{before[1] + (after[1] - before[1]) * progress, before[2] + (after[2] - before[2]) * progress,
                before[3] + (after[3] - before[3]) * progress};
    }

    private static int packColour(float[] rgb, float alpha) {
        return toByte(alpha) << 24 | toByte(rgb[0]) << 16 | toByte(rgb[1]) << 8 | toByte(rgb[2]);
    }

    private static int toByte(float x) { return Math.max(0, Math.min(255, Math.round(x * 255))); }
    static double hash(long a, long b) { return hash(a, b, 0); }

    static double hash(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }
}

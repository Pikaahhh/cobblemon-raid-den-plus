package dev.raiddenplus.mega;

import com.google.gson.*;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.CubePolygonsAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.apache.commons.lang3.ArrayUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

// Finds where the crown goes on a Pokemon's head. Everything here is in pixels with y going down
public final class TeraCrownSpot {
    private static final float REFERENCE_HEAD_WIDTH = 12f;
    private static final float MIN_SIZE = 0.7f;
    private static final float MAX_SIZE = 1.6f;
    private static final float TOP_BAND_SHARE = 0.5f;
    private static final float MAX_OFF_CENTRE_SHARE = 0.25f;
    private static final float NEAR_DISTANCE = 2f;
    private static final float MIN_HEAD_WIDTH = 8f;
    private static final float MIN_THICKNESS = 0.5f;
    private static final float CAP_WIDTH_SHARE = 0.6f;
    private static final float CAP_VOLUME_SHARE = 0.5f;
    private static final float UPPER_CUBE_SHARE = 0.4f;
    private static final float BIG_PART_SHARE = 0.15f;
    private static final float CROWN_RADIUS = 7f;
    private static final float COVER_SHARE = 0.5f;
    private static final float EDGE_COVER_SHARE = 0.25f;
    private static final float MAIN_PART_SHARE = 0.4f;
    private static final float HOLDER_SHARE = 0.7f;
    private static final float BROAD_HEAD_SHARE = 0.6f;
    private static final float SINK_DEPTH = 1f;
    private static final float FLUSH_GAP = 0.1f;
    private static final float FLOATING_GAP = 3f;
    private static final float MAX_EDGE_GAP = 1f;

    private static final int GRID_STEPS = 6;
    private static final String LOCATOR_PREFIX = "internal_locator__";
    private static final String HEAD_LOCATOR_BONE = LOCATOR_PREFIX + "head";
    private static final Pattern HEAD_BONE_NAME = Pattern.compile("head[_ ]?\\d*|.*_head");
    private static final String HAND_PLACED_FILE = "/assets/raid_den_plus/tera_crowns.json";
    private static final Map<String, HandPlacedSpot> HAND_PLACED = readHandPlaced();

    public interface Parts {
        List<ModelPart.Cube> getCubes(ModelPart part);

        Map<String, ModelPart> getChildren(ModelPart part);

        default boolean isVisible(float u, float v) { return true; }
    }

    public record Spot(ModelPart[] path, float x, float y, float z, Quaternionf rotation, float size, float headRadius) {}

    // Where the crown should go. useSpot is false when the head locator in the model is better
    public record Decision(@Nullable Spot spot, boolean useSpot, boolean hasHeadLocator) {}

    private record HandPlacedSpot(String bone, float x, float y, float z, float size, Quaternionf rotation) {}

    private record Node(String name, ModelPart[] path) {
        ModelPart getPart() { return path[path.length - 1]; }

        boolean isUnder(@Nullable Node head) {
            return head == null || path.length >= head.path.length && path[head.path.length - 1] == head.getPart();
        }
    }

    private record Box(float x0, float y0, float z0, float x1, float y1, float z1) {
        static Box fromPoints(Vector3f... points) {
            float x0 = Float.POSITIVE_INFINITY, y0 = x0, z0 = x0;
            float x1 = -x0, y1 = x1, z1 = x1;
            for (Vector3f point : points) {
                x0 = Math.min(x0, point.x);
                y0 = Math.min(y0, point.y);
                z0 = Math.min(z0, point.z);
                x1 = Math.max(x1, point.x);
                y1 = Math.max(y1, point.y);
                z1 = Math.max(z1, point.z);
            }
            return new Box(x0, y0, z0, x1, y1, z1);
        }

        float getVolume() { return (x1 - x0) * (y1 - y0) * (z1 - z0); }
        float getHalfWidth() { return Math.min(x1 - x0, z1 - z0) / 2f; }
        float getCentreX() { return (x0 + x1) / 2f; }
        float getCentreZ() { return (z0 + z1) / 2f; }
        boolean isFlat() { return x1 - x0 < MIN_THICKNESS || z1 - z0 < MIN_THICKNESS; }

        boolean isSolid() {
            return x1 - x0 >= MIN_THICKNESS && y1 - y0 >= MIN_THICKNESS && z1 - z0 >= MIN_THICKNESS;
        }

        boolean covers(float x, float z) { return x0 <= x && x1 >= x && z0 <= z && z1 >= z; }

        boolean isNear(Vector3f point) {
            float dx = Math.max(0, Math.max(x0 - point.x, point.x - x1));
            float dy = Math.max(0, Math.max(y0 - point.y, point.y - y1));
            float dz = Math.max(0, Math.max(z0 - point.z, point.z - z1));
            return (float) Math.sqrt(dx * dx + dy * dy + dz * dz) <= NEAR_DISTANCE;
        }
    }

    private record Cube(Node node, Box box, Box unrotatedBox) {
        float getVolume() { return unrotatedBox.getVolume(); }
        boolean isSolid() { return unrotatedBox.isSolid(); }

        Cube withTop(float top) {
            return new Cube(node, new Box(box.x0, top, box.z0, box.x1, box.y1, box.z1), unrotatedBox);
        }
    }

    private final Parts parts;
    private final List<Node> nodes = new ArrayList<>();
    private @Nullable Node headLocator;

    private TeraCrownSpot(ModelPart root, Parts parts) {
        this.parts = parts;
        nodes.add(new Node("", new ModelPart[]{root}));
        for (int i = 0; i < nodes.size(); i++) {
            ModelPart[] path = nodes.get(i).path;
            parts.getChildren(nodes.get(i).getPart()).forEach((name, childPart) -> {
                Node child = new Node(name, ArrayUtils.add(path, childPart));
                if (!name.startsWith(LOCATOR_PREFIX)) nodes.add(child);
                else if (headLocator == null && name.equals(HEAD_LOCATOR_BONE)) headLocator = child;
            });
        }
    }

    public static Decision decide(ModelPart root, Parts parts) {
        TeraCrownSpot model = new TeraCrownSpot(root, parts);
        Decision chosen = model.chooseSpot();
        HandPlacedSpot handPlaced = HAND_PLACED.get(model.createFingerprint());
        if (handPlaced == null) return chosen;
        Node bone = model.findNode(node -> node.name.equals(handPlaced.bone));
        float rotationLength = handPlaced.rotation.lengthSquared();
        if (bone == null || !Float.isFinite(rotationLength) || rotationLength < 0.5f) return chosen;
        Matrix4f frame = new Matrix4f().translate(handPlaced.x / 16f, handPlaced.y / 16f, handPlaced.z / 16f).rotate(handPlaced.rotation);
        return new Decision(createHeldSpot(frame, bone.path, handPlaced.size, CROWN_RADIUS), true, chosen.hasHeadLocator);
    }

    public static List<Spot> findAlternatives(ModelPart root, Parts parts) {
        TeraCrownSpot model = new TeraCrownSpot(root, parts);
        if (model.findHead() == null) return model.findTopSpots();
        return List.of();
    }

    // Hand placed crowns for the models it gets wrong
    private static Map<String, HandPlacedSpot> readHandPlaced() {
        Map<String, HandPlacedSpot> places = new HashMap<>();
        try (InputStream input = TeraCrownSpot.class.getResourceAsStream(HAND_PLACED_FILE)) {
            if (input == null) return places;
            JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject().asMap()
                    .forEach((fingerprint, json) -> {
                JsonObject place = json.getAsJsonObject();
                String bone = place.get("bone").getAsString();
                JsonArray position = place.getAsJsonArray("at");
                JsonArray rotation = place.getAsJsonArray("turn");
                String boneName = bone.equals("(root)") ? "" : bone;
                Quaternionf turned;
                if (rotation == null) {
                    turned = new Quaternionf();
                } else {
                    turned = new Quaternionf(rotation.get(0).getAsFloat(), rotation.get(1).getAsFloat(), rotation.get(2).getAsFloat(),
                            rotation.get(3).getAsFloat()).normalize();
                }
                places.put(fingerprint, new HandPlacedSpot(boneName, position.get(0).getAsFloat(), position.get(1).getAsFloat(),
                        position.get(2).getAsFloat(), place.get("size").getAsFloat(), turned));
            });
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}, the Tera crown's spot is worked out for every species: {}", HAND_PLACED_FILE,
                    e.toString());
        }
        return places;
    }

    // Changes with the model since a different model of the same species shouldn't use this spot
    private String createFingerprint() {
        long hash = 0;
        for (Node node : nodes) {
            long nodeHash = node.name.hashCode() * 31L + node.path.length;
            for (ModelPart.Cube cube : parts.getCubes(node.getPart())) {
                Box box = getBox(cube);
                for (float edge : new float[]{box.x0, box.y0, box.z0, box.x1, box.y1, box.z1}) {
                    nodeHash = nodeHash * 1099511628211L + Math.round(edge * 8);
                }
            }
            hash += nodeHash * 0x9E3779B97F4A7C15L ^ nodeHash >>> 29;
        }
        return Long.toHexString(hash);
    }

    private @Nullable Node findNode(Predicate<Node> wanted) {
        return nodes.stream().filter(wanted).findFirst().orElse(null);
    }

    private @Nullable Node findHead() {
        Node head = findNode(node -> node.name.equalsIgnoreCase("head"));
        if (head != null) return head;
        return findNode(node -> HEAD_BONE_NAME.matcher(node.name.toLowerCase(Locale.ROOT)).matches());
    }

    private Decision chooseSpot() {
        Node head = findHead();
        List<Cube> cubes;
        if (head == null) cubes = List.of();
        else cubes = nodes.stream().filter(node -> node.isUnder(head)).flatMap(node -> getCubes(node).stream()).toList();
        if (cubes.isEmpty()) {
            List<Spot> tops = findTopSpots();
            Spot spot = tops.isEmpty() ? null : tops.getFirst();
            float headRadius = CROWN_RADIUS;
            if (spot != null) headRadius = spot.headRadius;
            return checkHeadLocator(spot == null ? null : seatOnModel(spot, null, headRadius), null, headRadius, true);
        }

        Vector3f pivot = getOrigin(getRestPose(head.path));
        List<Cube> headCubes = cubes.stream().filter(cube -> cube.node == head).toList();
        if (headCubes.isEmpty()) headCubes = cubes;
        Spot spot = createSpot(findHeadTop(headCubes, cubes, pivot));
        Cube nearPivot = findBiggest(headCubes, cube -> cube.box.isNear(pivot), cube -> cube.box.getVolume());
        Box skullBox = (nearPivot != null ? nearPivot : findBiggest(headCubes, cube -> true, cube -> cube.box.getVolume())).box;
        Cube broadest = findBiggest(cubes, Cube::isSolid, Cube::getVolume);
        float headRadius = Math.max(Math.max(spot.headRadius, skullBox.getHalfWidth()),
                broadest == null ? 0 : broadest.unrotatedBox.getHalfWidth());
        boolean isBroad = spot.headRadius >= BROAD_HEAD_SHARE * headRadius;
        spot = seatOnModel(spot, head, headRadius);
        if (headLocator != null) {
            Vector3f locatorPos = getOrigin(getRestPose(headLocator.path));
            if (!ArrayUtils.contains(headLocator.path, head.getPart()) || locatorPos.y > skullBox.y1
                    || Math.abs(locatorPos.x - skullBox.getCentreX()) > MAX_OFF_CENTRE_SHARE * Math.max(skullBox.x1 - skullBox.x0,
                    MIN_HEAD_WIDTH)) {
                return new Decision(spot, true, true);
            }
        }
        return checkHeadLocator(spot, head, headRadius, isBroad);
    }

    // The model's own locator is fine unless it floats or doesn't move with the head
    private Decision checkHeadLocator(@Nullable Spot spot, @Nullable Node head, float headRadius, boolean isBroad) {
        if (headLocator == null) return new Decision(spot, spot != null, false);

        Matrix4f frame = getRestPose(headLocator.path);
        Gap gap = findGap(frame, Math.min(CROWN_RADIUS, headRadius), head);
        if (gap == null) return new Decision(spot, false, true);
        ModelPart[] holder = gap.seat == null ? headLocator.path : gap.seat.path;
        if (gap.pixels <= FLUSH_GAP) {
            if (gap.pixels <= -SINK_DEPTH || gap.seat == null || movesWith(headLocator.path, gap.seat)) {
                return new Decision(spot, false, true);
            }
            return new Decision(createHeldSpot(frame, holder, 1f, headRadius), true, true);
        }

        if (spot == null || gap.pixels <= FLOATING_GAP || head != null && (gap.edgePixels > MAX_EDGE_GAP || !isBroad)) {
            spot = createHeldSpot(frame.translate(0, (gap.pixels + SINK_DEPTH) / 16f, 0), holder, 1f, headRadius);
        }
        return new Decision(spot, true, true);
    }

    private Spot seatOnModel(Spot spot, @Nullable Node head, float headRadius) {
        Matrix4f frame = getRestPose(spot.path).translate(spot.x / 16f, spot.y / 16f, spot.z / 16f).rotate(spot.rotation);
        Gap gap = findGap(frame, Math.min(CROWN_RADIUS * spot.size, headRadius), head);
        Node seat = gap == null ? null : gap.seat;
        if (seat != null && getBiggestVolume(seat.getPart()) < HOLDER_SHARE * getBiggestVolume(spot.path[spot.path.length - 1])) {
            seat = null;
        }
        if (gap == null || gap.pixels <= FLUSH_GAP && (gap.pixels <= -SINK_DEPTH || seat == null || movesWith(spot.path, seat))) {
            return new Spot(spot.path, spot.x, spot.y, spot.z, spot.rotation, spot.size, headRadius);
        }
        if (gap.pixels > FLUSH_GAP) frame.translate(0, (gap.pixels + SINK_DEPTH) / 16f, 0);
        return createHeldSpot(frame, seat == null ? spot.path : seat.path, spot.size, headRadius);
    }

    private static boolean movesWith(ModelPart[] holder, Node node) {
        return ArrayUtils.contains(holder, node.getPart())
                || node.path.length > 1 && node.name.startsWith("%") && ArrayUtils.contains(holder, node.path[node.path.length - 2]);
    }

    private static Spot createHeldSpot(Matrix4f frame, ModelPart[] path, float size, float headRadius) {
        return createLocalSpot(getRestPose(path).invert().mul(frame), path, size, headRadius);
    }

    private static Spot createLocalSpot(Matrix4f transform, ModelPart[] path, float size, float headRadius) {
        Vector3f origin = getOrigin(transform);
        return new Spot(path, origin.x, origin.y, origin.z, getRotation(transform), size, headRadius);
    }

    public static Spot attachToAncestor(Spot spot, int pathLength) {
        if (pathLength < 1 || pathLength >= spot.path.length) return spot;
        ModelPart[] path = Arrays.copyOf(spot.path, pathLength);
        Matrix4f transform = getRestPose(path).invert().mul(getRestPose(spot.path)).translate(spot.x / 16f, spot.y / 16f, spot.z / 16f)
                .rotate(spot.rotation);
        return createLocalSpot(transform, path, spot.size, spot.headRadius);
    }

    // The gap between the crown and the model under it. It's negative if the crown's inside the model
    private record Gap(float pixels, float edgePixels, @Nullable Node seat) {}

    private @Nullable Gap findGap(Matrix4f frame, float radius, @Nullable Node head) {
        Gap gap = measureGap(frame, radius, head);
        if (gap == null && head != null) return measureGap(frame, radius, null);
        return gap;
    }

    private @Nullable Gap measureGap(Matrix4f frame, float radius, @Nullable Node head) {
        record Top(float y, Node node) {}
        List<Face> faces = findFaces(new Matrix4f(frame).invert(), radius + 1, head);
        List<Top> tops = new ArrayList<>();
        for (int i = -GRID_STEPS; i <= GRID_STEPS; i++) {
            for (int j = -GRID_STEPS; j <= GRID_STEPS; j++) {
                float x = radius * i / GRID_STEPS + 0.013f; // Slightly off or it could land right between two cubes
                float z = radius * j / GRID_STEPS + 0.017f;
                if (x * x + z * z > radius * radius * 1.02f) continue;
                float topY = Float.MAX_VALUE;
                Node topNode = null;
                for (Face face : faces) {
                    float y = face.getYAt(x, z, parts);
                    if (y < topY) {
                        topY = y;
                        topNode = face.node;
                    }
                }
                if (topNode != null) tops.add(new Top(topY, topNode));
            }
        }

        if (tops.size() < 4) return null;
        tops.sort((a, b) -> Float.compare(a.y, b.y));
        float coveredY = tops.get((int) (COVER_SHARE * tops.size())).y;
        float edgeY = tops.get((int) (EDGE_COVER_SHARE * tops.size())).y;
        Map<Node, Integer> pointCounts = new HashMap<>();
        Node seat = null;
        for (Top top : tops) {
            if (top.y > coveredY + 1f || top.y < coveredY - 1f) continue;
            int points = pointCounts.merge(top.node, 1, Integer::sum);
            if (seat == null || points > pointCounts.get(seat)) seat = top.node;
        }

        float biggestVolume = 0;
        for (Node node : nodes) if (node.isUnder(head)) biggestVolume = Math.max(biggestVolume, getBiggestVolume(node.getPart()));
        return new Gap(coveredY, edgeY, seat != null && getBiggestVolume(seat.getPart()) >= MAIN_PART_SHARE * biggestVolume ? seat : null);
    }

    private record Face(Node node, Vector3f a, Vector3f b, Vector3f c, ModelPart.Vertex uvA, ModelPart.Vertex uvB, ModelPart.Vertex uvC) {
        // How high this face is at that spot. MAX_VALUE if it isn't there or the texture's see-through
        float getYAt(float x, float z, Parts parts) {
            float divisor = (b.z - c.z) * (a.x - c.x) + (c.x - b.x) * (a.z - c.z);
            if (Math.abs(divisor) < 1e-4f) return Float.MAX_VALUE;
            float weightA = ((b.z - c.z) * (x - c.x) + (c.x - b.x) * (z - c.z)) / divisor;
            float weightB = ((c.z - a.z) * (x - c.x) + (a.x - c.x) * (z - c.z)) / divisor;
            float weightC = 1 - weightA - weightB;
            if (weightA < -1e-4f || weightB < -1e-4f || weightC < -1e-4f) return Float.MAX_VALUE;
            if (!parts.isVisible(weightA * uvA.u + weightB * uvB.u + weightC * uvC.u,
                    weightA * uvA.v + weightB * uvB.v + weightC * uvC.v)) {
                return Float.MAX_VALUE;
            }
            return weightA * a.y + weightB * b.y + weightC * c.y;
        }
    }

    private List<Face> findFaces(Matrix4f toFrame, float reach, @Nullable Node head) {
        List<Face> faces = new ArrayList<>();
        for (Node node : nodes) {
            if (!node.isUnder(head)) continue;
            Matrix4f matrix = new Matrix4f(toFrame).mul(getRestPose(node.path));
            for (ModelPart.Cube cube : parts.getCubes(node.getPart())) {
                if (getBox(cube).isFlat()) continue;
                for (ModelPart.Polygon polygon : ((CubePolygonsAccessor) (Object) cube).raid_den_plus$polygons()) {
                    ModelPart.Vertex[] vertices = polygon.vertices;
                    Vector3f[] corners = new Vector3f[4];
                    for (int i = 0; i < 4; i++) {
                        corners[i] = transformPoint(matrix, vertices[i].pos.x(), vertices[i].pos.y(), vertices[i].pos.z());
                    }
                    Box box = Box.fromPoints(corners);
                    if (box.x0 > reach || box.x1 < -reach || box.z0 > reach || box.z1 < -reach) continue;
                    for (int i = 1; i < 3; i++) {
                        faces.add(new Face(node, corners[0], corners[i], corners[i + 1], vertices[0], vertices[i], vertices[i + 1]));
                    }
                }
            }
        }
        return faces;
    }

    private static Cube findHeadTop(List<Cube> headCubes, List<Cube> allCubes, Vector3f pivot) {
        Cube nearPivot = findBiggest(headCubes, cube -> cube.isSolid() && cube.box.isNear(pivot), Cube::getVolume);
        Cube skull = nearPivot;
        if (nearPivot == null) skull = findBiggest(headCubes, Cube::isSolid, Cube::getVolume);
        if (skull == null) skull = findBiggest(headCubes, cube -> true, Cube::getVolume);
        if (nearPivot != null) {
            for (Cube cube : headCubes) {
                if (cube.isSolid() && cube.getVolume() >= UPPER_CUBE_SHARE * nearPivot.getVolume() && cube.box.isNear(pivot)
                        && cube.box.y0 < skull.box.y0) {
                    skull = cube;
                }
            }
        }

        Box box = skull.box;
        float top = box.y0;
        for (Cube cube : allCubes) {
            Box otherBox = cube.box;
            if (cube.isSolid() && otherBox.y0 < top && otherBox.x1 - otherBox.x0 >= CAP_WIDTH_SHARE * (box.x1 - box.x0)
                    && cube.getVolume() >= CAP_VOLUME_SHARE * skull.getVolume() && otherBox.covers(box.getCentreX(), box.getCentreZ())
                    && otherBox.y1 >= box.y0 - 1f && otherBox.y1 <= box.y0 + NEAR_DISTANCE) {
                top = otherBox.y0;
            }
        }
        return skull.withTop(top);
    }

    private List<Spot> findTopSpots() {
        List<Cube> picks = new ArrayList<>();
        Cube topmost = null;
        float bottom = Float.NEGATIVE_INFINITY;
        for (Node node : nodes) {
            List<Cube> cubes = getCubes(node);
            for (Cube cube : cubes) {
                if (topmost == null || cube.box.y0 < topmost.box.y0) topmost = cube;
                bottom = Math.max(bottom, cube.box.y1);
            }
            Cube biggestCube = findBiggest(cubes, Cube::isSolid, Cube::getVolume);
            if (biggestCube == null) continue;
            Cube highest = findBiggest(cubes, cube -> cube.isSolid() && cube.getVolume() >= UPPER_CUBE_SHARE * biggestCube.getVolume(),
                    cube -> -cube.box.y0);
            float top = highest.box.y0;
            for (Cube cube : cubes) {
                if (cube.isSolid() && cube.box.covers(highest.box.getCentreX(), highest.box.getCentreZ())) top = Math.min(top, cube.box.y0);
            }
            picks.add(highest.withTop(top));
        }

        if (picks.isEmpty()) {
            if (topmost == null) return List.of();
            return List.of(createSpot(topmost));
        }
        float lowestTop = topmost.box.y0 + TOP_BAND_SHARE * (bottom - topmost.box.y0);
        float minVolume = BIG_PART_SHARE * findBiggest(picks, cube -> true, Cube::getVolume).getVolume();
        List<Cube> highPicks = picks.stream().filter(cube -> cube.getVolume() >= minVolume && cube.box.y0 <= lowestTop).toList();
        return (highPicks.isEmpty() ? picks : highPicks).stream().sorted(Comparator.comparingDouble(Cube::getVolume).reversed()
                .thenComparingDouble(cube -> cube.box.y0)).map(TeraCrownSpot::createSpot).toList();
    }

    private static Spot createSpot(Cube cube) {
        Box box = cube.box;
        ModelPart[] path = cube.node.path;
        Vector3f pos = transformPoint(getRestPose(path).invert(), box.getCentreX(), box.y0, box.getCentreZ());
        float size = Math.clamp(Math.max(box.x1 - box.x0, box.z1 - box.z0) / REFERENCE_HEAD_WIDTH, MIN_SIZE, MAX_SIZE);
        return new Spot(path, pos.x, pos.y, pos.z, getRotation(getRestPose(path)).invert(), size, Math.max(1f, box.getHalfWidth()));
    }

    private static @Nullable Cube findBiggest(List<Cube> cubes, Predicate<Cube> wanted, ToDoubleFunction<Cube> size) {
        Cube biggest = null;
        for (Cube cube : cubes) {
            if (wanted.test(cube) && (biggest == null || size.applyAsDouble(cube) > size.applyAsDouble(biggest))) biggest = cube;
        }
        return biggest;
    }

    private float getBiggestVolume(ModelPart part) {
        float biggestVolume = 0;
        for (ModelPart.Cube cube : parts.getCubes(part)) biggestVolume = Math.max(biggestVolume, getBox(cube).getVolume());
        return biggestVolume;
    }

    private List<Cube> getCubes(Node node) {
        Matrix4f matrix = getRestPose(node.path);
        return parts.getCubes(node.getPart()).stream().map(cube -> {
            Vector3f[] corners = new Vector3f[8];
            for (int i = 0; i < 8; i++) {
                float cornerX = (i & 1) == 0 ? cube.minX : cube.maxX;
                float cornerY = (i & 2) == 0 ? cube.minY : cube.maxY;
                float cornerZ = (i & 4) == 0 ? cube.minZ : cube.maxZ;
                corners[i] = transformPoint(matrix, cornerX, cornerY, cornerZ);
            }
            return new Cube(node, Box.fromPoints(corners), getBox(cube));
        }).toList();
    }

    private static Box getBox(ModelPart.Cube cube) {
        return Box.fromPoints(new Vector3f(cube.minX, cube.minY, cube.minZ), new Vector3f(cube.maxX, cube.maxY, cube.maxZ));
    }

    private static Matrix4f getRestPose(ModelPart[] path) {
        Matrix4f matrix = new Matrix4f();
        for (ModelPart part : path) {
            PartPose pose = part.getInitialPose();
            matrix.translate(pose.x / 16f, pose.y / 16f, pose.z / 16f);
            if (pose.xRot != 0f || pose.yRot != 0f || pose.zRot != 0f) {
                matrix.rotate(new Quaternionf().rotationZYX(pose.zRot, pose.yRot, pose.xRot));
            }
        }
        return matrix;
    }

    private static Vector3f transformPoint(Matrix4f matrix, float x, float y, float z) {
        return matrix.transformPosition(x / 16f, y / 16f, z / 16f, new Vector3f()).mul(16f);
    }

    private static Vector3f getOrigin(Matrix4f matrix) { return transformPoint(matrix, 0, 0, 0); }

    private static Quaternionf getRotation(Matrix4f matrix) {
        return matrix.normalize3x3().getNormalizedRotation(new Quaternionf());
    }
}

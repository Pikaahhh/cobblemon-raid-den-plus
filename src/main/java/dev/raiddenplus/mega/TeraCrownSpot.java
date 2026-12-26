package dev.raiddenplus.mega;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.CubePolygonsAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Works out where TeraCrown puts the Tera crown, from the baked model at rest. */
public final class TeraCrownSpot {
    static final float REF_WIDTH = 12f;
    static final float MIN_SIZE = 0.7f;
    static final float MAX_SIZE = 1.6f;
    static final float TOP_BAND = 0.5f;
    static final float OFF_CENTRE = 0.25f;
    static final float NEAR_PIVOT = 2f;
    static final float MIN_HEAD = 8f;
    static final float SOLID = 0.5f;
    static final float STACKED = 0.6f;
    static final float CAP = 0.5f;
    static final float UPPER = 0.4f;
    static final float BODY = 0.15f;
    static final float CROWN = 7f;
    static final float COVER = 0.5f;
    static final float MAIN = 0.4f;
    static final float HOLDS = 0.7f;
    static final float BROAD = 0.6f;
    static final float SINK = 1f;
    static final float FLUSH = 0.1f;
    static final float FAR = 3f;
    static final float EDGE = 1f;
    static final float EDGE_COVER = 0.25f;
    private static final int GRID = 6;
    public static final String LOWERED = "own locator, lowered,";
    private static final String LOCATOR_BONE = "internal_locator__";
    private static final String MARKER_BONE = LOCATOR_BONE + "head";
    private static final Pattern HEAD_LIKE = Pattern.compile("head[_ ]?\\d*|.*_head");

    public interface Parts {
        List<ModelPart.Cube> cubes(ModelPart part);

        Map<String, ModelPart> children(ModelPart part);

        default boolean seen(float u, float v) {
            return true;
        }
    }

    public record Spot(ModelPart[] path, String bone, String how, float x, float y, float z, Quaternionf upright, float size,
            Vector3f atRest, float half) {
    }

    public record Decision(@Nullable Spot spot, @Nullable Vector3f marker, boolean use, @Nullable String why, float across, float up,
            float width, float markerTilt, float air) {
    }

    public static float tilt(Quaternionf turn) {
        Vector3f up = turn.transform(new Vector3f(0, 1, 0));
        return (float) Math.toDegrees(Math.acos(Math.clamp(up.y, -1f, 1f)));
    }

    private record Node(String name, ModelPart[] path) {
        ModelPart part() {
            return path[path.length - 1];
        }
    }

    private record Box(Node node, float[] box) {
    }

    private TeraCrownSpot() {
    }

    public static Decision decide(ModelPart root, Parts parts) {
        List<Node> nodes = new ArrayList<>();
        Node marker = walk(root, parts, nodes);
        return decide(nodes, marker, parts);
    }

    private static @Nullable Node walk(ModelPart root, Parts parts, List<Node> nodes) {
        Node marker = null;
        ArrayDeque<Node> todo = new ArrayDeque<>();
        todo.add(new Node("", new ModelPart[]{root}));
        while (!todo.isEmpty()) {
            Node n = todo.poll();
            nodes.add(n);
            for (Map.Entry<String, ModelPart> child : parts.children(n.part()).entrySet()) {
                ModelPart[] path = Arrays.copyOf(n.path(), n.path().length + 1);
                path[n.path().length] = child.getValue();
                if (child.getKey().equals(MARKER_BONE) && marker == null) marker = new Node(child.getKey(), path);
                if (child.getKey().startsWith(LOCATOR_BONE)) continue;
                todo.add(new Node(child.getKey(), path));
            }
        }
        return marker;
    }

    public static List<Spot> alternatives(ModelPart root, Parts parts) {
        List<Node> nodes = new ArrayList<>();
        walk(root, parts, nodes);
        for (Node n : nodes) {
            String name = n.name().toLowerCase(Locale.ROOT);
            if (name.equals("head") || HEAD_LIKE.matcher(name).matches()) return List.of();
        }
        return tops(nodes, parts);
    }

    private record Place(String bone, float x, float y, float z, float size, Quaternionf turn) {
    }

    private static final String PLACES_FILE = "/assets/raid_den_plus/tera_crowns.json";
    private static volatile @Nullable Map<String, Place> places;

    private static Map<String, Place> places() {
        Map<String, Place> known = places;
        if (known != null) return known;
        Map<String, Place> out = new HashMap<>();
        try (InputStream in = TeraCrownSpot.class.getResourceAsStream(PLACES_FILE)) {
            if (in != null) {
                JsonObject all = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : all.entrySet()) {
                    JsonObject o = e.getValue().getAsJsonObject();
                    JsonArray at = o.getAsJsonArray("at");
                    JsonArray turn = o.getAsJsonArray("turn");
                    out.put(e.getKey(),
                            new Place(o.get("bone").getAsString(), at.get(0).getAsFloat(), at.get(1).getAsFloat(), at.get(2).getAsFloat(),
                                    o.get("size").getAsFloat(),
                                    turn == null ? new Quaternionf()
                                            : new Quaternionf(turn.get(0).getAsFloat(), turn.get(1).getAsFloat(), turn.get(2).getAsFloat(),
                                                    turn.get(3).getAsFloat()).normalize()));
                }
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}, the Tera crown's spot is worked out for every species: {}", PLACES_FILE,
                    e.toString());
        }
        return places = out;
    }

    public static String fingerprint(ModelPart root, Parts parts) {
        List<Node> nodes = new ArrayList<>();
        walk(root, parts, nodes);
        return fingerprint(nodes, parts);
    }

    private static String fingerprint(List<Node> nodes, Parts parts) {
        long sum = 0;
        for (Node n : nodes) {
            long h = n.name().hashCode() * 31L + n.path().length;
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                for (float f : local(c)) {
                    h = h * 1099511628211L + Math.round(f * 8);
                }
            }
            sum += h * 0x9E3779B97F4A7C15L ^ h >>> 29;
        }
        return Long.toHexString(sum);
    }

    private static Decision decide(List<Node> nodes, @Nullable Node marker, Parts parts) {
        Decision d = ruled(nodes, marker, parts);
        Place p = places().get(fingerprint(nodes, parts));
        if (p == null) return d;
        Node on = null;
        for (Node n : nodes) {
            if (on == null && n.name().equals(p.bone().equals("(root)") ? "" : p.bone())) on = n;
        }
        if (on == null || !Float.isFinite(p.turn().lengthSquared()) || p.turn().lengthSquared() < 0.5f) return d;
        Matrix4f frame = new Matrix4f().translate(p.x() / 16f, p.y() / 16f, p.z() / 16f).rotate(p.turn());
        return new Decision(held(frame, on, null, "placed on", p.size(), CROWN), d.marker(), true, "placed by hand", d.across(), d.up(),
                d.width(), d.markerTilt(), 0);
    }

    private static Decision ruled(List<Node> nodes, @Nullable Node marker, Parts parts) {
        Vector3f markerAt = marker == null ? null : chain(marker.path()).transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        Node head = null;
        for (Node n : nodes) {
            if (n.name().equalsIgnoreCase("head")) {
                head = n;
                break;
            }
        }
        if (head == null) {
            for (Node n : nodes) {
                if (HEAD_LIKE.matcher(n.name().toLowerCase(Locale.ROOT)).matches()) {
                    head = n;
                    break;
                }
            }
        }
        Box skull = head == null ? null : skull(head, nodes, parts);
        Spot spot = skull != null ? spot(skull, head.name(), "head bone") : top(nodes, parts);
        Node seatTree = skull == null ? null : head;
        float[] air = {Float.NaN};
        Box judge = head == null ? null : roughSkull(head, nodes, parts);
        float half = skull == null || judge == null ? (spot == null ? CROWN : spot.half())
                : Math.max(Math.max(spot.half(), half(judge.box())), broadest(head, nodes, parts));
        boolean broad = spot != null && spot.half() >= BROAD * half;
        if (spot != null) spot = seated(spot, seatTree, half, nodes, parts, air);
        if (markerAt == null) return new Decision(spot, null, spot != null, null, 0, 0, 0, 0, air[0]);
        float markerTilt = tilt(chain(marker.path()).normalize3x3().getNormalizedRotation(new Quaternionf()));
        if (skull == null || judge == null) return lowered(new Decision(spot, markerAt, false, null, 0, 0, 0, markerTilt, air[0]), marker,
                seatTree, half, broad, nodes, parts);
        float[] b = judge.box();
        float width = b[3] - b[0];
        float across = Math.abs(markerAt.x - (b[0] + b[3]) / 2f);
        float up = b[1] - markerAt.y;
        String why = null;
        if (!Arrays.asList(marker.path()).contains(head.part())) {
            why = "its \"head\" locator is on a bone outside " + head.name() + "'s tree, so it doesn't follow the head";
        } else if (across > OFF_CENTRE * Math.max(width, MIN_HEAD)) {
            why = String.format(Locale.ROOT, "its \"head\" locator is %.1f px to the side of the head's middle (head %.1f px wide)", across,
                    width);
        } else if (markerAt.y > b[4]) {
            why = String.format(Locale.ROOT, "its \"head\" locator is %.1f px under the head's top, below the whole head", -up);
        }
        Decision d = new Decision(spot, markerAt, why != null, why, across, up, width, markerTilt, air[0]);
        return why != null ? d : lowered(d, marker, seatTree, half, broad, nodes, parts);
    }

    private static Decision lowered(Decision d, Node marker, @Nullable Node head, float half, boolean broad, List<Node> nodes,
            Parts parts) {
        Matrix4f frame = chain(marker.path());
        Air air = air(frame, Math.min(CROWN, half), head, nodes, parts);
        if (air != null && air.px() <= FLUSH && air.px() > -SINK && air.node() != null && !rides(marker.path(), air.node())) {
            return new Decision(held(frame, marker, air.node(), LOWERED, 1f, half), d.marker(), true,
                    "its \"head\" locator doesn't follow " + air.node().name() + ", which the crown sits on", d.across(), d.up(), d.width(),
                    d.markerTilt(), air.px());
        }
        if (air == null || air.px() <= FLUSH) return new Decision(d.spot(), d.marker(), false, null, d.across(), d.up(), d.width(),
                d.markerTilt(), air == null ? Float.NaN : air.px());
        String why = String.format(Locale.ROOT, "its \"head\" locator floats %.1f px above the head", air.px());
        Spot spot = d.spot();
        if (spot == null || air.px() <= FAR || (head != null && (air.edge() > EDGE || !broad))) {
            spot = held(frame.translate(0, (air.px() + SINK) / 16f, 0), marker, air.node(), LOWERED, 1f, half);
        }
        return new Decision(spot, d.marker(), true, why, d.across(), d.up(), d.width(), d.markerTilt(), air.px());
    }

    private static float broadest(Node head, List<Node> nodes, Parts parts) {
        int depth = head.path().length;
        float best = 0;
        float half = 0;
        for (Node n : nodes) {
            if (n.path().length < depth || n.path()[depth - 1] != head.part()) continue;
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                float[] l = local(c);
                if (l[3] - l[0] < SOLID || l[4] - l[1] < SOLID || l[5] - l[2] < SOLID || volume(l) <= best) continue;
                best = volume(l);
                half = half(l);
            }
        }
        return half;
    }

    private static float biggest(Node n, Parts parts) {
        float most = 0;
        for (ModelPart.Cube c : parts.cubes(n.part())) {
            most = Math.max(most, volume(local(c)));
        }
        return most;
    }

    private static float half(float[] b) {
        return Math.min(b[3] - b[0], b[5] - b[2]) / 2f;
    }

    private static Spot seated(Spot s, @Nullable Node head, float half, List<Node> nodes, Parts parts, float[] out) {
        Matrix4f frame = chain(s.path()).translate(s.x() / 16f, s.y() / 16f, s.z() / 16f).rotate(s.upright());
        Air air = air(frame, Math.min(CROWN * s.size(), half), head, nodes, parts);
        if (air != null) out[0] = air.px();
        Node own = new Node(s.bone(), s.path());
        if (air != null && air.node() != null && biggest(air.node(), parts) < HOLDS * biggest(own, parts))
            air = new Air(air.px(), air.edge(), null);
        if (air != null && air.px() <= FLUSH && air.px() > -SINK && air.node() != null && !rides(s.path(), air.node())) {
            return held(frame, own, air.node(), s.how(), s.size(), half);
        }
        if (air == null || air.px() <= FLUSH)
            return new Spot(s.path(), s.bone(), s.how(), s.x(), s.y(), s.z(), s.upright(), s.size(), s.atRest(), half);
        return held(frame.translate(0, (air.px() + SINK) / 16f, 0), own, air.node(), s.how(), s.size(), half);
    }

    private static boolean rides(ModelPart[] holder, Node on) {
        List<ModelPart> way = Arrays.asList(holder);
        return way.contains(on.part())
                || on.path().length > 1 && on.name().startsWith("%") && way.contains(on.path()[on.path().length - 2]);
    }

    private static Spot held(Matrix4f frame, Node own, @Nullable Node on, String how, float size, float half) {
        Node seat = on == null ? own : on;
        Matrix4f local = chain(seat.path()).invert().mul(frame);
        Vector3f at = local.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        Vector3f rest = frame.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        return new Spot(seat.path(), seat.name().isEmpty() ? "(root)" : how.equals(LOWERED) ? "on " + seat.name() : own.name(), how, at.x,
                at.y, at.z, local.normalize3x3().getNormalizedRotation(new Quaternionf()), size, rest, half);
    }

    public static Spot heldBy(Spot s, int length) {
        if (length < 1 || length >= s.path().length) return s;
        ModelPart[] path = Arrays.copyOf(s.path(), length);
        Matrix4f local = chain(path).invert().mul(chain(s.path())).translate(s.x() / 16f, s.y() / 16f, s.z() / 16f).rotate(s.upright());
        Vector3f at = local.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        return new Spot(path, s.bone(), s.how(), at.x, at.y, at.z, local.normalize3x3().getNormalizedRotation(new Quaternionf()), s.size(),
                s.atRest(), s.half());
    }

    private record Air(float px, float edge, @Nullable Node node) {
    }

    private static @Nullable Air air(Matrix4f frame, float radius, @Nullable Node head, List<Node> nodes, Parts parts) {
        Air at = over(frame, radius, head, nodes, parts);
        return at == null && head != null ? over(frame, radius, null, nodes, parts) : at;
    }

    private static @Nullable Air over(Matrix4f frame, float radius, @Nullable Node head, List<Node> nodes, Parts parts) {
        record Face(Node node, Vector3f a, Vector3f b, Vector3f c, float[] uv) {
        }
        record Top(float y, Node node) {
        }
        List<Face> faces = new ArrayList<>();
        int depth = head == null ? 0 : head.path().length;
        Matrix4f toFrame = new Matrix4f(frame).invert();
        for (Node n : nodes) {
            if (head != null && (n.path().length < depth || n.path()[depth - 1] != head.part())) continue;
            List<ModelPart.Cube> cubes = parts.cubes(n.part());
            if (cubes.isEmpty()) continue;
            Matrix4f m = new Matrix4f(toFrame).mul(chain(n.path()));
            for (ModelPart.Cube c : cubes) {
                float[] l = local(c);
                if (l[3] - l[0] < SOLID || l[5] - l[2] < SOLID) continue;
                for (ModelPart.Polygon p : ((CubePolygonsAccessor) (Object) c).raid_den_plus$polygons()) {
                    ModelPart.Vertex[] v = p.vertices;
                    Vector3f[] at = new Vector3f[4];
                    for (int i = 0; i < 4; i++) {
                        at[i] = m.transformPosition(v[i].pos.x() / 16f, v[i].pos.y() / 16f, v[i].pos.z() / 16f, new Vector3f()).mul(16f);
                    }
                    float x0 = Float.MAX_VALUE;
                    float x1 = -Float.MAX_VALUE;
                    float z0 = Float.MAX_VALUE;
                    float z1 = -Float.MAX_VALUE;
                    for (Vector3f q : at) {
                        x0 = Math.min(x0, q.x);
                        x1 = Math.max(x1, q.x);
                        z0 = Math.min(z0, q.z);
                        z1 = Math.max(z1, q.z);
                    }
                    if (x0 > radius + 1 || x1 < -radius - 1 || z0 > radius + 1 || z1 < -radius - 1) continue;
                    for (int i = 1; i < 3; i++) {
                        faces.add(
                                new Face(n, at[0], at[i], at[i + 1], new float[]{v[0].u, v[0].v, v[i].u, v[i].v, v[i + 1].u, v[i + 1].v}));
                    }
                }
            }
        }
        List<Top> tops = new ArrayList<>();
        for (int i = -GRID; i <= GRID; i++) {
            for (int j = -GRID; j <= GRID; j++) {
                float x = radius * i / GRID + 0.013f;
                float z = radius * j / GRID + 0.017f;
                if (x * x + z * z > radius * radius * 1.02f) continue;
                float best = Float.MAX_VALUE;
                Node on = null;
                for (Face f : faces) {
                    float y = under(f.a(), f.b(), f.c(), f.uv(), x, z, parts);
                    if (y < best) {
                        best = y;
                        on = f.node();
                    }
                }
                if (on != null) tops.add(new Top(best, on));
            }
        }
        if (tops.size() < 4) return null;
        tops.sort((a, c) -> Float.compare(a.y(), c.y()));
        float level = tops.get((int) (COVER * tops.size())).y();
        float edge = tops.get((int) (EDGE_COVER * tops.size())).y();
        Map<Node, Integer> count = new LinkedHashMap<>();
        Node seat = null;
        for (Top t : tops) {
            if (t.y() > level + 1f || t.y() < level - 1f) continue;
            if (count.merge(t.node(), 1, Integer::sum) > (seat == null ? 0 : count.get(seat)) || seat == null) seat = t.node();
        }
        float main = 0;
        float most = 0;
        for (Node n : nodes) {
            if (head != null && (n.path().length < depth || n.path()[depth - 1] != head.part())) continue;
            float v = biggest(n, parts);
            most = Math.max(most, v);
            if (seat != null && n.part() == seat.part()) main = v;
        }
        return new Air(level, edge, main >= MAIN * most ? seat : null);
    }

    private static float under(Vector3f a, Vector3f b, Vector3f c, float[] uv, float x, float z, Parts parts) {
        float d = (b.z - c.z) * (a.x - c.x) + (c.x - b.x) * (a.z - c.z);
        if (Math.abs(d) < 1e-4f) return Float.MAX_VALUE;
        float p = ((b.z - c.z) * (x - c.x) + (c.x - b.x) * (z - c.z)) / d;
        float q = ((c.z - a.z) * (x - c.x) + (a.x - c.x) * (z - c.z)) / d;
        float r = 1 - p - q;
        if (p < -1e-4f || q < -1e-4f || r < -1e-4f) return Float.MAX_VALUE;
        if (!parts.seen(p * uv[0] + q * uv[2] + r * uv[4], p * uv[1] + q * uv[3] + r * uv[5])) return Float.MAX_VALUE;
        return p * a.y + q * b.y + r * c.y;
    }

    private static @Nullable Box roughSkull(Node head, List<Node> nodes, Parts parts) {
        Vector3f pivot = chain(head.path()).transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        List<Box> own = new ArrayList<>();
        List<Box> tree = new ArrayList<>();
        int depth = head.path().length;
        for (Node n : nodes) {
            if (n.path().length < depth || n.path()[depth - 1] != head.part()) continue;
            Matrix4f m = chain(n.path());
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                (n == head ? own : tree).add(new Box(n, corners(c, m)));
            }
        }
        Box best = null;
        Box bestNear = null;
        for (Box b : own.isEmpty() ? tree : own) {
            if (best == null || volume(b.box()) > volume(best.box())) best = b;
            if (outside(pivot, b.box()) <= NEAR_PIVOT && (bestNear == null || volume(b.box()) > volume(bestNear.box()))) bestNear = b;
        }
        return bestNear != null ? bestNear : best;
    }

    private static @Nullable Box skull(Node head, List<Node> nodes, Parts parts) {
        Vector3f pivot = chain(head.path()).transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        List<Box> own = new ArrayList<>();
        List<Box> tree = new ArrayList<>();
        List<Float> ownSize = new ArrayList<>();
        List<Float> treeSize = new ArrayList<>();
        List<Boolean> ownSolid = new ArrayList<>();
        List<Boolean> treeSolid = new ArrayList<>();
        int depth = head.path().length;
        for (Node n : nodes) {
            if (n.path().length < depth || n.path()[depth - 1] != head.part()) continue;
            Matrix4f m = chain(n.path());
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                float[] l = local(c);
                boolean solid = l[3] - l[0] >= SOLID && l[4] - l[1] >= SOLID && l[5] - l[2] >= SOLID;
                (n == head ? own : tree).add(new Box(n, corners(c, m)));
                (n == head ? ownSize : treeSize).add(volume(l));
                (n == head ? ownSolid : treeSolid).add(solid);
            }
        }
        boolean useOwn = !own.isEmpty();
        List<Box> from = useOwn ? own : tree;
        List<Float> size = useOwn ? ownSize : treeSize;
        List<Boolean> solid = useOwn ? ownSolid : treeSolid;
        int near = -1;
        int anySolid = -1;
        int any = -1;
        for (int i = 0; i < from.size(); i++) {
            if (any < 0 || size.get(i) > size.get(any)) any = i;
            if (!solid.get(i)) continue;
            if (anySolid < 0 || size.get(i) > size.get(anySolid)) anySolid = i;
            if (outside(pivot, from.get(i).box()) <= NEAR_PIVOT && (near < 0 || size.get(i) > size.get(near))) near = i;
        }
        int pick = near >= 0 ? near : anySolid >= 0 ? anySolid : any;
        if (pick < 0) return null;
        if (near >= 0) {
            float biggest = size.get(near);
            for (int i = 0; i < from.size(); i++) {
                if (!solid.get(i) || size.get(i) < UPPER * biggest || outside(pivot, from.get(i).box()) > NEAR_PIVOT) continue;
                if (from.get(i).box()[1] < from.get(pick).box()[1]) pick = i;
            }
        }
        Box skull = from.get(pick);
        float[] b = skull.box().clone();
        float cx = (b[0] + b[3]) / 2f;
        float cz = (b[2] + b[5]) / 2f;
        float width = b[3] - b[0];
        List<Box> all = new ArrayList<>(own);
        all.addAll(tree);
        List<Boolean> allSolid = new ArrayList<>(ownSolid);
        allSolid.addAll(treeSolid);
        List<Float> allSize = new ArrayList<>(ownSize);
        allSize.addAll(treeSize);
        float skullSize = size.get(pick);
        for (int i = 0; i < all.size(); i++) {
            float[] o = all.get(i).box();
            if (!allSolid.get(i) || o[1] >= b[1] || o[3] - o[0] < STACKED * width || allSize.get(i) < CAP * skullSize || o[0] > cx
                    || o[3] < cx || o[2] > cz || o[5] < cz || o[4] < skull.box()[1] - 1f || o[4] > skull.box()[1] + NEAR_PIVOT)
                continue;
            b[1] = o[1];
        }
        return new Box(skull.node(), b);
    }

    private static float outside(Vector3f p, float[] b) {
        float dx = Math.max(0, Math.max(b[0] - p.x, p.x - b[3]));
        float dy = Math.max(0, Math.max(b[1] - p.y, p.y - b[4]));
        float dz = Math.max(0, Math.max(b[2] - p.z, p.z - b[5]));
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static @Nullable Spot top(List<Node> nodes, Parts parts) {
        List<Spot> all = tops(nodes, parts);
        return all.isEmpty() ? null : all.get(0);
    }

    private static List<Spot> tops(List<Node> nodes, Parts parts) {
        record Pick(Node node, float[] box, float volume) {
        }
        List<Pick> picks = new ArrayList<>();
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        float biggest = 0;
        Box topmost = null;
        for (Node n : nodes) {
            Matrix4f m = chain(n.path());
            List<float[]> boxes = new ArrayList<>();
            List<Float> sizes = new ArrayList<>();
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                float[] box = corners(c, m);
                float[] l = local(c);
                top = Math.min(top, box[1]);
                bottom = Math.max(bottom, box[4]);
                if (topmost == null || box[1] < topmost.box()[1]) topmost = new Box(n, box);
                if (l[3] - l[0] < SOLID || l[4] - l[1] < SOLID || l[5] - l[2] < SOLID) continue;
                boxes.add(box);
                sizes.add(volume(l));
            }
            if (boxes.isEmpty()) continue;
            float most = 0;
            for (float v : sizes) {
                most = Math.max(most, v);
            }
            int pick = -1;
            for (int i = 0; i < boxes.size(); i++) {
                if (sizes.get(i) < UPPER * most) continue;
                if (pick < 0 || boxes.get(i).clone()[1] < boxes.get(pick)[1]) pick = i;
            }
            float[] b = boxes.get(pick).clone();
            float cx = (b[0] + b[3]) / 2f;
            float cz = (b[2] + b[5]) / 2f;
            for (float[] o : boxes) {
                if (o[0] <= cx && o[3] >= cx && o[2] <= cz && o[5] >= cz && o[1] < b[1]) b[1] = o[1];
            }
            picks.add(new Pick(n, b, sizes.get(pick)));
            biggest = Math.max(biggest, sizes.get(pick));
        }
        List<Spot> out = new ArrayList<>();
        if (picks.isEmpty()) {
            if (topmost != null) out.add(spot(topmost, topmost.node().name(), "topmost cube (none solid)"));
            return out;
        }
        float band = top + TOP_BAND * (bottom - top);
        float floor = BODY * biggest;
        List<Pick> kept = new ArrayList<>(picks);
        kept.removeIf(p -> p.volume() < floor || p.box()[1] > band);
        if (kept.isEmpty()) kept = picks;
        picks = kept;
        picks.sort((a, c) -> a.volume() != c.volume() ? Float.compare(c.volume(), a.volume()) : Float.compare(a.box()[1], c.box()[1]));
        for (Pick p : picks) {
            out.add(spot(new Box(p.node(), p.box()), p.node().name(), "top of the solid cubes on"));
        }
        return out;
    }

    private static Spot spot(Box cube, String bone, String how) {
        float[] b = cube.box();
        Vector3f atRest = new Vector3f((b[0] + b[3]) / 2f, b[1], (b[2] + b[5]) / 2f);
        Vector3f local = chain(cube.node().path()).invert()
                .transformPosition(atRest.x / 16f, atRest.y / 16f, atRest.z / 16f, new Vector3f())
                .mul(16f);
        float width = Math.max(b[3] - b[0], b[5] - b[2]);
        return new Spot(cube.node().path(), bone.isEmpty() ? "(root)" : bone, how, local.x, local.y, local.z, upright(cube.node().path()),
                Math.clamp(width / REF_WIDTH, MIN_SIZE, MAX_SIZE), atRest, Math.max(1f, Math.min(b[3] - b[0], b[5] - b[2]) / 2f));
    }

    private static Quaternionf upright(ModelPart[] path) {
        return chain(path).normalize3x3().getNormalizedRotation(new Quaternionf()).invert();
    }

    private static Matrix4f chain(ModelPart[] path) {
        Matrix4f m = new Matrix4f();
        for (ModelPart part : path) {
            rest(m, part);
        }
        return m;
    }

    private static float[] local(ModelPart.Cube c) {
        return new float[]{Math.min(c.minX, c.maxX), Math.min(c.minY, c.maxY), Math.min(c.minZ, c.maxZ), Math.max(c.minX, c.maxX),
                Math.max(c.minY, c.maxY), Math.max(c.minZ, c.maxZ)};
    }

    private static float[] corners(ModelPart.Cube c, Matrix4f m) {
        float[] box = null;
        Vector3f v = new Vector3f();
        for (int i = 0; i < 8; i++) {
            m.transformPosition((i & 1) == 0 ? c.minX / 16f : c.maxX / 16f, (i & 2) == 0 ? c.minY / 16f : c.maxY / 16f,
                    (i & 4) == 0 ? c.minZ / 16f : c.maxZ / 16f, v);
            box = grow(box, v.x * 16f, v.y * 16f, v.z * 16f);
        }
        return box;
    }

    static Matrix4f rest(Matrix4f m, ModelPart part) {
        PartPose p = part.getInitialPose();
        m.translate(p.x / 16f, p.y / 16f, p.z / 16f);
        if (p.xRot != 0f || p.yRot != 0f || p.zRot != 0f) m.rotate(new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot));
        return m;
    }

    private static float volume(float @Nullable [] b) {
        return b == null ? -1 : (b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]);
    }

    private static float[] grow(float @Nullable [] box, float x, float y, float z) {
        if (box == null) return new float[]{x, y, z, x, y, z};
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
        return box;
    }
}

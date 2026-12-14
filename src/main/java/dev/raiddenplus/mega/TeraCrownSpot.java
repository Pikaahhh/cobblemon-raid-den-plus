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

/**
 * Works out where mega.TeraCrown puts the Tera crown, from the baked model at rest. It reads no game state, so it can also be run
 * offline over every model.
 * <ul>
 * <li>With a head bone (found breadth first under the root: "head" in any case, else head2, head_2 or x_head): the crown goes on the
 *     middle of the skull's top face as the model stands, held by the part the skull cube belongs to, so it follows the head through
 *     every animation. The skull is picked by skull(), which skips ears and horns; a head bone with no cubes of its own uses its
 *     children's.</li>
 * <li>With no head bone, where the body is the head (Voltorb, Loudred): of the parts whose cubes reach within TOP_BAND of the model's
 *     height from its top, the one with the biggest cube, on the middle of that cube's top.</li>
 * <li>A model with its own "head" locator keeps it unless it is clearly off the head: more than OFF_CENTRE of the head's width to one
 *     side (Cobblemon's locators often sit at the front of the head, which still looks centred), below the whole head, or on a bone
 *     outside the head's tree so it wouldn't follow the head. Then the centred spot is used instead and Decision.why says why. The
 *     locator's own rotation is not judged (Charizard's is turned 90 degrees on x and its crown still stands upright), so
 *     Decision.markerTilt is informational only.</li>
 * </ul>
 * Wherever the crown goes, if its base floats over the head it is lowered until it sits SINK px in, measured to the level that half
 * the drawn surface under its base reaches, so an ear or horn doesn't hold it up (air()). A locator that floats too far is replaced
 * by the centred spot.
 * <p>
 * Size, only where the spot is drawn: the cube's width over REF_WIDTH (the median head width of models with a "head" locator, which
 * Mega Showdown draws at size 1), clamped to MIN_SIZE..MAX_SIZE. TeraCrown has per-species sizes on top.
 */
public final class TeraCrownSpot {
    static final float REF_WIDTH = 12f, MIN_SIZE = 0.7f, MAX_SIZE = 1.6f, TOP_BAND = 0.5f, OFF_CENTRE = 0.25f, NEAR_PIVOT = 2f, MIN_HEAD = 8f, SOLID = 0.5f, STACKED = 0.6f, CAP = 0.5f, UPPER = 0.4f, BODY = 0.15f,
            CROWN = 7f, COVER = 0.5f, MAIN = 0.4f, HOLDS = 0.7f, BROAD = 0.6f, SINK = 1f, FLUSH = 0.1f, FAR = 3f, EDGE = 1f, EDGE_COVER = 0.25f;
    private static final int GRID = 6;
    /** Spot.how of a model's own "head" locator, lowered onto the head. */
    public static final String LOWERED = "own locator, lowered,";
    private static final String LOCATOR_BONE = "internal_locator__";
    private static final String MARKER_BONE = LOCATOR_BONE + "head";
    private static final Pattern HEAD_LIKE = Pattern.compile("head[_ ]?\\d*|.*_head");

    /** A model's parts as the caller can read them: in game through Cobblemon's Bone and a cube accessor, offline by reflection. */
    public interface Parts {
        List<ModelPart.Cube> cubes(ModelPart part);

        Map<String, ModelPart> children(ModelPart part);

        /** Whether the model's textures draw anything at (u, v), 0 to 1 (a see-through face holds no crown up). */
        default boolean seen(float u, float v) {
            return true;
        }
    }

    /** The crown's place: the parts from the root to the part holding it; the spot in that part's frame (model px, y down); upright,
     *  the rotation in that part's frame that stands the crown up as the model stands (the rest rotations of the parts above undone,
     *  so a head modelled on its side under a turned neck doesn't tip it over); its size; the bone name and how it was found, for
     *  logging; the spot at rest in the root's frame; and half the width of the surface it sits on. */
    public record Spot(ModelPart[] path, String bone, String how, float x, float y, float z, Quaternionf upright, float size, Vector3f atRest,
                       float half) {
    }

    /** What to draw for a model. spot: the centred spot, or null with nothing to put it on. marker: the model's own "head" locator at
     *  rest in the root's frame, or null. use: whether the spot is drawn (no marker, or the marker overridden). why: the reason for an
     *  override. across and up: the marker's offset from the middle of the head's top, sideways and upwards in px (up is negative
     *  below the top). width: the head's width, 0 with no head cube to judge by. markerTilt and air are informational. */
    public record Decision(@Nullable Spot spot, @Nullable Vector3f marker, boolean use, @Nullable String why, float across, float up, float width,
                           float markerTilt, float air) {
    }

    /** How far a rotation leans the crown off upright, in degrees (its up axis against the model's up). */
    public static float tilt(Quaternionf turn) {
        Vector3f up = turn.transform(new Vector3f(0, 1, 0));
        return (float) Math.toDegrees(Math.acos(Math.clamp(up.y, -1f, 1f)));
    }

    private record Node(String name, ModelPart[] path) {
        ModelPart part() {
            return path[path.length - 1];
        }
    }

    /** A cube's box at rest in the root's frame and the node of the part it belongs to. */
    private record Box(Node node, float[] box) {
    }

    private TeraCrownSpot() {
    }

    /** The decision for the model under root (the poser's root part). */
    public static Decision decide(ModelPart root, Parts parts) {
        List<Node> nodes = new ArrayList<>();
        Node marker = walk(root, parts, nodes);
        return decide(nodes, marker, parts);
    }

    /** Collects every part under root into nodes, breadth first, leaving out locator bones. Returns the "head" locator's node, or
     *  null. */
    private static @Nullable Node walk(ModelPart root, Parts parts, List<Node> nodes) {
        Node marker = null;
        ArrayDeque<Node> todo = new ArrayDeque<>();
        todo.add(new Node("", new ModelPart[] {root}));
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

    /** For a model with no head bone: the tops of the solid cubes, one spot per part, best first (tops()), to fall back on when a pose
     *  hides the part the crown is on. Empty when the model has a head bone, since the crown follows the head. */
    public static List<Spot> alternatives(ModelPart root, Parts parts) {
        List<Node> nodes = new ArrayList<>();
        walk(root, parts, nodes);
        for (Node n : nodes) {
            String name = n.name().toLowerCase(Locale.ROOT);
            if (name.equals("head") || HEAD_LIKE.matcher(name).matches()) return List.of();
        }
        return tops(nodes, parts);
    }

    /** A crown placed by hand in tera_crowns.json, keyed by the model's fingerprint: the part that holds it, the crown's base at rest
     *  in the root's frame (px, y down), its size and its rotation at rest. */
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
                    JsonArray at = o.getAsJsonArray("at"), turn = o.getAsJsonArray("turn");
                    out.put(e.getKey(), new Place(o.get("bone").getAsString(), at.get(0).getAsFloat(), at.get(1).getAsFloat(), at.get(2).getAsFloat(),
                            o.get("size").getAsFloat(), turn == null ? new Quaternionf()
                            : new Quaternionf(turn.get(0).getAsFloat(), turn.get(1).getAsFloat(), turn.get(2).getAsFloat(), turn.get(3).getAsFloat()).normalize()));
                }
            }
        } catch (IOException | RuntimeException e) {
            // a broken file places nothing and the rules decide
            RaidDenPlus.LOGGER.warn("Couldn't read {}, the Tera crown's spot is worked out for every species: {}", PLACES_FILE, e.toString());
        }
        return places = out;
    }

    /** A hash of the model's part names and cubes, independent of their order. */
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
                for (float f : local(c)) h = h * 1099511628211L + Math.round(f * 8);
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
        for (Node n : nodes) if (on == null && n.name().equals(p.bone().equals("(root)") ? "" : p.bone())) on = n;
        if (on == null || !Float.isFinite(p.turn().lengthSquared()) || p.turn().lengthSquared() < 0.5f) return d;
        Matrix4f frame = new Matrix4f().translate(p.x() / 16f, p.y() / 16f, p.z() / 16f).rotate(p.turn());
        return new Decision(held(frame, on, null, "placed on", p.size(), CROWN), d.marker(), true, "placed by hand", d.across(), d.up(), d.width(), d.markerTilt(), 0);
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
        if (skull == null || judge == null) return lowered(new Decision(spot, markerAt, false, null, 0, 0, 0, markerTilt, air[0]), marker, seatTree, half, broad, nodes, parts);
        float[] b = judge.box();
        float width = b[3] - b[0];
        float across = Math.abs(markerAt.x - (b[0] + b[3]) / 2f);
        float up = b[1] - markerAt.y;
        String why = null;
        if (!Arrays.asList(marker.path()).contains(head.part())) {
            why = "its \"head\" locator is on a bone outside " + head.name() + "'s tree, so it doesn't follow the head";
        } else if (across > OFF_CENTRE * Math.max(width, MIN_HEAD)) {
            why = String.format(Locale.ROOT, "its \"head\" locator is %.1f px to the side of the head's middle (head %.1f px wide)", across, width);
        } else if (markerAt.y > b[4]) {
            why = String.format(Locale.ROOT, "its \"head\" locator is %.1f px under the head's top, below the whole head", -up);
        }
        Decision d = new Decision(spot, markerAt, why != null, why, across, up, width, markerTilt, air[0]);
        return why != null ? d : lowered(d, marker, seatTree, half, broad, nodes, parts);
    }

    /** A kept "head" locator whose crown would float (air()) is lowered along its own up axis until the crown sits SINK px into the
     *  head, held by the part it then sits on. One far above that only has the edge of the head under it, or far above a body with no
     *  head bone, gets the centred spot instead. One that already sits on the head is left alone. */
    private static Decision lowered(Decision d, Node marker, @Nullable Node head, float half, boolean broad, List<Node> nodes, Parts parts) {
        Matrix4f frame = chain(marker.path());
        Air air = air(frame, Math.min(CROWN, half), head, nodes, parts);
        if (air != null && air.px() <= FLUSH && air.px() > -SINK && air.node() != null && !rides(marker.path(), air.node())) {
            // it sits on a part its own bone doesn't move with (Calyrex's hat, held by the steed's head bone)
            return new Decision(held(frame, marker, air.node(), LOWERED, 1f, half), d.marker(), true,
                    "its \"head\" locator doesn't follow " + air.node().name() + ", which the crown sits on", d.across(), d.up(), d.width(), d.markerTilt(), air.px());
        }
        if (air == null || air.px() <= FLUSH) return new Decision(d.spot(), d.marker(), false, null, d.across(), d.up(), d.width(), d.markerTilt(),
                air == null ? Float.NaN : air.px());
        String why = String.format(Locale.ROOT, "its \"head\" locator floats %.1f px above the head", air.px());
        Spot spot = d.spot();
        if (spot == null || air.px() <= FAR || (head != null && (air.edge() > EDGE || !broad))) {
            spot = held(frame.translate(0, (air.px() + SINK) / 16f, 0), marker, air.node(), LOWERED, 1f, half);
        }
        return new Decision(spot, d.marker(), true, why, d.across(), d.up(), d.width(), d.markerTilt(), air.px());
    }

    /** Half the width of the head's biggest solid cube. The crown's base is judged over that, not over a small nub on top that the
     *  spot may be on. */
    private static float broadest(Node head, List<Node> nodes, Parts parts) {
        int depth = head.path().length;
        float best = 0, half = 0;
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

    /** The size of a part's biggest cube. */
    private static float biggest(Node n, Parts parts) {
        float most = 0;
        for (ModelPart.Cube c : parts.cubes(n.part())) most = Math.max(most, volume(local(c)));
        return most;
    }

    private static float half(float[] b) {
        return Math.min(b[3] - b[0], b[5] - b[2]) / 2f;
    }

    /** Lowers a spot whose crown would float, the same way as lowered(). This covers a turned cube, whose box middle may not be over
     *  the cube itself, and a cap or bump narrower than the crown's base, which is judged against the skull round it. */
    private static Spot seated(Spot s, @Nullable Node head, float half, List<Node> nodes, Parts parts, float[] out) {
        Matrix4f frame = chain(s.path()).translate(s.x() / 16f, s.y() / 16f, s.z() / 16f).rotate(s.upright());
        Air air = air(frame, Math.min(CROWN * s.size(), half), head, nodes, parts);
        if (air != null) out[0] = air.px();
        Node own = new Node(s.bone(), s.path());
        // the skull holds it unless it sits on something about as big (a dome, not a tuft of leaves)
        if (air != null && air.node() != null && biggest(air.node(), parts) < HOLDS * biggest(own, parts)) air = new Air(air.px(), air.edge(), null);
        if (air != null && air.px() <= FLUSH && air.px() > -SINK && air.node() != null && !rides(s.path(), air.node())) {
            return held(frame, own, air.node(), s.how(), s.size(), half);
        }
        if (air == null || air.px() <= FLUSH) return new Spot(s.path(), s.bone(), s.how(), s.x(), s.y(), s.z(), s.upright(), s.size(), s.atRest(), half);
        return held(frame.translate(0, (air.px() + SINK) / 16f, 0), own, air.node(), s.how(), s.size(), half);
    }

    /** Whether a crown held by one part moves with another: the other part is on the holder's path. Cobblemon bakes a bone's rotated
     *  cube as a part of its own (%bone%n), so for those the bone it hangs from counts. */
    private static boolean rides(ModelPart[] holder, Node on) {
        List<ModelPart> way = Arrays.asList(holder);
        return way.contains(on.part()) || on.path().length > 1 && on.name().startsWith("%") && way.contains(on.path()[on.path().length - 2]);
    }

    /** A crown at frame (at rest, under the root), held by the part it sits on if that is a main part, so an animation that tips the
     *  part tips the crown too; otherwise by its own part. */
    private static Spot held(Matrix4f frame, Node own, @Nullable Node on, String how, float size, float half) {
        Node seat = on == null ? own : on;
        Matrix4f local = chain(seat.path()).invert().mul(frame);
        Vector3f at = local.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        Vector3f rest = frame.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        return new Spot(seat.path(), seat.name().isEmpty() ? "(root)" : how.equals(LOWERED) ? "on " + seat.name() : own.name(), how, at.x, at.y, at.z,
                local.normalize3x3().getNormalizedRotation(new Quaternionf()), size, rest, half);
    }

    /** The same spot, held by the part at the given depth on its path, for when a pose hides a part further down. */
    public static Spot heldBy(Spot s, int length) {
        if (length < 1 || length >= s.path().length) return s;
        ModelPart[] path = Arrays.copyOf(s.path(), length);
        Matrix4f local = chain(path).invert().mul(chain(s.path())).translate(s.x() / 16f, s.y() / 16f, s.z() / 16f).rotate(s.upright());
        Vector3f at = local.transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        return new Spot(path, s.bone(), s.how(), at.x, at.y, at.z, local.normalize3x3().getNormalizedRotation(new Quaternionf()), s.size(), s.atRest(), s.half());
    }

    /** How far a crown floats in px (negative: sunk that far in), how far it is above the highest EDGE_COVER of the surface, and the
     *  part it would sit on (null when no part can hold it). */
    private record Air(float px, float edge, @Nullable Node node) {
    }

    /** How far a crown drawn at frame (at rest, under the root, up is -y) floats over the head: from the crown's base (its origin,
     *  which the tera_hat models stand on) down to the level that COVER of the surface within radius px of the base's middle reaches,
     *  so a thin ear, horn or tuft doesn't hold it up. Null with no head under it. The head is the head bone's tree, or the whole
     *  model when there is no head bone or none of it is under the crown, as drawn: faces only where their texture isn't see-through,
     *  and no flat cubes. */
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
                    for (int i = 0; i < 4; i++) at[i] = m.transformPosition(v[i].pos.x() / 16f, v[i].pos.y() / 16f, v[i].pos.z() / 16f, new Vector3f()).mul(16f);
                    float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, z0 = Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
                    for (Vector3f q : at) {
                        x0 = Math.min(x0, q.x);
                        x1 = Math.max(x1, q.x);
                        z0 = Math.min(z0, q.z);
                        z1 = Math.max(z1, q.z);
                    }
                    if (x0 > radius + 1 || x1 < -radius - 1 || z0 > radius + 1 || z1 < -radius - 1) continue;
                    for (int i = 1; i < 3; i++) {
                        faces.add(new Face(n, at[0], at[i], at[i + 1], new float[] {v[0].u, v[0].v, v[i].u, v[i].v, v[i + 1].u, v[i + 1].v}));
                    }
                }
            }
        }
        List<Top> tops = new ArrayList<>();
        for (int i = -GRID; i <= GRID; i++) {
            for (int j = -GRID; j <= GRID; j++) {
                // just off the grid's lines, so no point falls on the seam between two cubes
                float x = radius * i / GRID + 0.013f, z = radius * j / GRID + 0.017f;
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
        float level = tops.get((int) (COVER * tops.size())).y(), edge = tops.get((int) (EDGE_COVER * tops.size())).y();
        Map<Node, Integer> count = new LinkedHashMap<>();
        Node seat = null;
        for (Top t : tops) {
            if (t.y() > level + 1f || t.y() < level - 1f) continue;
            if (count.merge(t.node(), 1, Integer::sum) > (seat == null ? 0 : count.get(seat)) || seat == null) seat = t.node();
        }
        // only a main part of the head can hold the crown, not an ear, eyelid or tuft that twitches or hides
        float main = 0, most = 0;
        for (Node n : nodes) {
            if (head != null && (n.path().length < depth || n.path()[depth - 1] != head.part())) continue;
            float v = biggest(n, parts);
            most = Math.max(most, v);
            if (seat != null && n.part() == seat.part()) main = v;
        }
        return new Air(level, edge, main >= MAIN * most ? seat : null);
    }

    /** The y of a triangle under (x, z) where its texture is drawn, else MAX_VALUE. */
    private static float under(Vector3f a, Vector3f b, Vector3f c, float[] uv, float x, float z, Parts parts) {
        float d = (b.z - c.z) * (a.x - c.x) + (c.x - b.x) * (a.z - c.z);
        if (Math.abs(d) < 1e-4f) return Float.MAX_VALUE;
        float p = ((b.z - c.z) * (x - c.x) + (c.x - b.x) * (z - c.z)) / d, q = ((c.z - a.z) * (x - c.x) + (a.x - c.x) * (z - c.z)) / d, r = 1 - p - q;
        if (p < -1e-4f || q < -1e-4f || r < -1e-4f) return Float.MAX_VALUE;
        if (!parts.seen(p * uv[0] + q * uv[2] + r * uv[4], p * uv[1] + q * uv[3] + r * uv[5])) return Float.MAX_VALUE;
        return p * a.y + q * b.y + r * c.y;
    }

    /** The rougher skull that a "head" locator is judged against: the biggest cube touching the head bone's pivot by its box at rest,
     *  else the biggest cube, from the head's own cubes or else its tree's. skull()'s finer pick only decides where the stand-in goes,
     *  so it can't start overriding locators that look right (Groudon's, because of a turned jaw). */
    private static @Nullable Box roughSkull(Node head, List<Node> nodes, Parts parts) {
        Vector3f pivot = chain(head.path()).transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        List<Box> own = new ArrayList<>(), tree = new ArrayList<>();
        int depth = head.path().length;
        for (Node n : nodes) {
            if (n.path().length < depth || n.path()[depth - 1] != head.part()) continue;
            Matrix4f m = chain(n.path());
            for (ModelPart.Cube c : parts.cubes(n.part())) (n == head ? own : tree).add(new Box(n, corners(c, m)));
        }
        Box best = null, bestNear = null;
        for (Box b : own.isEmpty() ? tree : own) {
            if (best == null || volume(b.box()) > volume(best.box())) best = b;
            if (outside(pivot, b.box()) <= NEAR_PIVOT && (bestNear == null || volume(b.box()) > volume(bestNear.box()))) bestNear = b;
        }
        return bestNear != null ? bestNear : best;
    }

    /** The head's skull and the top the crown sits on. From the head part's own cubes (or its tree's if it has none), takes the solid
     *  ones (no side under SOLID px, so flat blades, whiskers and fins are skipped) touching the head bone's pivot (within NEAR_PIVOT
     *  px), and of those at least UPPER of the biggest's size, the one reaching highest: the skull above a jaw or snout. Sizes come
     *  from the cube itself, not its rotated box, since a thin rotated blade can have a big box (Kingambit's moustache). With none
     *  touching the pivot, the biggest solid cube; with none solid, the biggest. The top is then raised onto a cap sitting on the
     *  skull: a solid cube of the tree at least STACKED of the skull's width and CAP of its size, over its middle, with its bottom
     *  between 1 px above and NEAR_PIVOT px into the skull's top (Kingambit's helmet; not a horn, crest, ear, hat or flower, and only
     *  one level). Returns the skull's box with that top, at rest in the root's frame. */
    private static @Nullable Box skull(Node head, List<Node> nodes, Parts parts) {
        Vector3f pivot = chain(head.path()).transformPosition(0, 0, 0, new Vector3f()).mul(16f);
        List<Box> own = new ArrayList<>(), tree = new ArrayList<>();
        List<Float> ownSize = new ArrayList<>(), treeSize = new ArrayList<>();
        List<Boolean> ownSolid = new ArrayList<>(), treeSolid = new ArrayList<>();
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
        int near = -1, anySolid = -1, any = -1;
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
        float cx = (b[0] + b[3]) / 2f, cz = (b[2] + b[5]) / 2f, width = b[3] - b[0];
        List<Box> all = new ArrayList<>(own);
        all.addAll(tree);
        List<Boolean> allSolid = new ArrayList<>(ownSolid);
        allSolid.addAll(treeSolid);
        List<Float> allSize = new ArrayList<>(ownSize);
        allSize.addAll(treeSize);
        float skullSize = size.get(pick);
        for (int i = 0; i < all.size(); i++) {
            float[] o = all.get(i).box();
            if (!allSolid.get(i) || o[1] >= b[1] || o[3] - o[0] < STACKED * width || allSize.get(i) < CAP * skullSize
                    || o[0] > cx || o[3] < cx || o[2] > cz || o[5] < cz || o[4] < skull.box()[1] - 1f
                    || o[4] > skull.box()[1] + NEAR_PIVOT) continue;
            b[1] = o[1];
        }
        return new Box(skull.node(), b);
    }

    private static float outside(Vector3f p, float[] b) {
        float dx = Math.max(0, Math.max(b[0] - p.x, p.x - b[3])), dy = Math.max(0, Math.max(b[1] - p.y, p.y - b[4])),
                dz = Math.max(0, Math.max(b[2] - p.z, p.z - b[5]));
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** For a model with no head bone: the first of tops(). */
    private static @Nullable Spot top(List<Node> nodes, Parts parts) {
        List<Spot> all = tops(nodes, parts);
        return all.isEmpty() ? null : all.get(0);
    }

    /** Spots for a model with no head bone, from the cubes themselves rather than bone origins, which can sit inside the body. For each
     *  part with solid cubes (no side under SOLID px), picks as skull() does: of its solid cubes at least UPPER of its biggest, the one
     *  reaching highest, with its top raised to the highest solid top over its middle so the crown never sits under another cube. The
     *  crown goes on the middle of that top, held by that part. Parts whose pick is under BODY of the model's biggest solid cube
     *  (antennae, tails, eyes) are left out, and so are ones whose top is lower than TOP_BAND of the model's height from its top. Best
     *  first: the biggest, then the highest. With no solid cubes, the topmost cube's top. */
    private static List<Spot> tops(List<Node> nodes, Parts parts) {
        record Pick(Node node, float[] box, float volume) {
        }
        List<Pick> picks = new ArrayList<>();
        float top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE, biggest = 0;
        Box topmost = null;
        for (Node n : nodes) {
            Matrix4f m = chain(n.path());
            List<float[]> boxes = new ArrayList<>();
            List<Float> sizes = new ArrayList<>();
            for (ModelPart.Cube c : parts.cubes(n.part())) {
                float[] box = corners(c, m), l = local(c);
                top = Math.min(top, box[1]);
                bottom = Math.max(bottom, box[4]);
                if (topmost == null || box[1] < topmost.box()[1]) topmost = new Box(n, box);
                if (l[3] - l[0] < SOLID || l[4] - l[1] < SOLID || l[5] - l[2] < SOLID) continue;
                boxes.add(box);
                sizes.add(volume(l));
            }
            if (boxes.isEmpty()) continue;
            float most = 0;
            for (float v : sizes) most = Math.max(most, v);
            int pick = -1;
            for (int i = 0; i < boxes.size(); i++) {
                if (sizes.get(i) < UPPER * most) continue;
                if (pick < 0 || boxes.get(i).clone()[1] < boxes.get(pick)[1]) pick = i;
            }
            float[] b = boxes.get(pick).clone();
            float cx = (b[0] + b[3]) / 2f, cz = (b[2] + b[5]) / 2f;
            for (float[] o : boxes) if (o[0] <= cx && o[3] >= cx && o[2] <= cz && o[5] >= cz && o[1] < b[1]) b[1] = o[1];
            picks.add(new Pick(n, b, sizes.get(pick)));
            biggest = Math.max(biggest, sizes.get(pick));
        }
        List<Spot> out = new ArrayList<>();
        if (picks.isEmpty()) {
            if (topmost != null) out.add(spot(topmost, topmost.node().name(), "topmost cube (none solid)"));
            return out;
        }
        float band = top + TOP_BAND * (bottom - top), floor = BODY * biggest;
        List<Pick> kept = new ArrayList<>(picks);
        kept.removeIf(p -> p.volume() < floor || p.box()[1] > band);
        if (kept.isEmpty()) kept = picks;
        picks = kept;
        // the biggest first (Loudred's head-body rather than an ear), then the higher
        picks.sort((a, c) -> a.volume() != c.volume() ? Float.compare(c.volume(), a.volume()) : Float.compare(a.box()[1], c.box()[1]));
        for (Pick p : picks) out.add(spot(new Box(p.node(), p.box()), p.node().name(), "top of the solid cubes on"));
        return out;
    }

    /** The middle of a cube's top face as the model stands, held by the cube's own part. */
    private static Spot spot(Box cube, String bone, String how) {
        float[] b = cube.box();
        Vector3f atRest = new Vector3f((b[0] + b[3]) / 2f, b[1], (b[2] + b[5]) / 2f);
        Vector3f local = chain(cube.node().path()).invert().transformPosition(atRest.x / 16f, atRest.y / 16f, atRest.z / 16f, new Vector3f()).mul(16f);
        float width = Math.max(b[3] - b[0], b[5] - b[2]);
        return new Spot(cube.node().path(), bone.isEmpty() ? "(root)" : bone, how, local.x, local.y, local.z, upright(cube.node().path()),
                Math.clamp(width / REF_WIDTH, MIN_SIZE, MAX_SIZE), atRest, Math.max(1f, Math.min(b[3] - b[0], b[5] - b[2]) / 2f));
    }

    /** The inverse of the rest rotations from the root down to the path's last part, in that part's frame. */
    private static Quaternionf upright(ModelPart[] path) {
        return chain(path).normalize3x3().getNormalizedRotation(new Quaternionf()).invert();
    }

    /** The rest transforms from the root down to the path's last part (the root's own included). */
    private static Matrix4f chain(ModelPart[] path) {
        Matrix4f m = new Matrix4f();
        for (ModelPart part : path) rest(m, part);
        return m;
    }

    /** A cube's box in its part's frame, min first (a Bedrock cube may have a negative size). */
    private static float[] local(ModelPart.Cube c) {
        return new float[] {Math.min(c.minX, c.maxX), Math.min(c.minY, c.maxY), Math.min(c.minZ, c.maxZ),
                Math.max(c.minX, c.maxX), Math.max(c.minY, c.maxY), Math.max(c.minZ, c.maxZ)};
    }

    /** A cube's box through m: minX, minY, minZ, maxX, maxY, maxZ, model px, y down. */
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

    /** ModelPart.translateAndRotate applied to m with the part's rest pose (its PartPose as baked). PartPose has no scale. */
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
        if (box == null) return new float[] {x, y, z, x, y, z};
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
        return box;
    }
}

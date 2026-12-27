package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** One model's body clips, and whether a model is the one they were made for. */
final class BodyFile {
    private static final float[] UNIT = {5, 50, 50};
    static final int TURN = 0;
    static final int PLACE = 1;
    static final int SIZE = 2;
    private static final float RATE = 30;

    private record Bone(String name, int on, float far, float turned, boolean spare) {
    }

    record Channel(int bone, int what, int[] at, float[] to) {
        void value(float frame, float[] out) {
            int last = at.length - 1;
            int i = 0;
            if (last == 0) {
                System.arraycopy(to, 0, out, 0, 3);
                return;
            }
            while (i < last - 1 && at[i + 1] <= frame) {
                i++;
            }
            float h = at[i + 1] - at[i];
            float s = Mth.clamp((frame - at[i]) / h, 0, 1);
            float s2 = s * s;
            float s3 = s2 * s;
            float a = 2 * s3 - 3 * s2 + 1;
            float b = 1 - a;
            float c = (s3 - 2 * s2 + s) * h;
            float d = (s3 - s2) * h;
            for (int k = 0; k < 3; k++) {
                out[k] = a * to[3 * i + k] + b * to[3 * i + 3 + k] + c * slope(i, k) + d * slope(i + 1, k);
            }
        }

        private float slope(int i, int k) {
            return i == 0 || i == at.length - 1 ? 0 : (to[3 * i + 3 + k] - to[3 * i - 3 + k]) / (at[i + 1] - at[i - 1]);
        }
    }

    record Wings(int from, int to, int[] spread, int[] folded) {
    }

    record Clip(String name, float frames, float pace, float strike, boolean travels, boolean keeps, @Nullable Wings wings,
            Channel[] channels, Channel[] bodySizes) {
        float size(float frame) {
            float out = 1;
            float[] v = new float[3];
            for (Channel c : bodySizes) {
                c.value(frame, v);
                out *= Math.max(0, 1 + (v[0] + v[2]) / 2);
            }
            return out;
        }

        float seconds() {
            return frames / RATE / pace;
        }

        float frame(float seconds) {
            return Mth.clamp(seconds * RATE * pace, 0, frames);
        }
    }

    final String name;
    private final Bone[] bones;
    final Map<String, Clip> clips = new LinkedHashMap<>();

    BodyFile(String name, InputStream stream) throws IOException {
        this.name = name;
        DataInputStream in = new DataInputStream(stream);
        if (in.readInt() != 0x52444131) throw new IOException("not a body clip file");
        bones = new Bone[number(in)];
        for (int i = 0; i < bones.length; i++) {
            bones[i] = new Bone(in.readUTF(), number(in), number(in) / 100f, number(in) / 100f, number(in) == 1);
        }
        for (int n = number(in); n > 0; n--) {
            String act = in.readUTF();
            number(in);
            int frames = number(in);
            int strike = number(in);
            float pace = number(in) / 100f;
            int flags = number(in);
            Wings wings = (flags & 2) == 0 ? null : new Wings(number(in), number(in), numbers(in), numbers(in));
            Channel[] all = new Channel[number(in)];
            for (int i = 0; i < all.length; i++) {
                int bone = number(in);
                int what = number(in);
                int[] at = new int[number(in)];
                for (int k = 0, last = 0; k < at.length; k++) {
                    at[k] = last += number(in);
                }
                float[] to = new float[3 * at.length];
                for (int c = 0; c < 3; c++) {
                    for (int k = 0, last = 0; k < at.length; k++) {
                        to[3 * k + c] = (last += number(in)) / UNIT[what];
                    }
                }
                all[i] = new Channel(bone, what, at, to);
            }
            Channel[] bodySizes = Arrays.stream(all).filter(c -> c.what == SIZE && carriesBody(c.bone)).toArray(Channel[]::new);
            float strikes = strike < 0 ? -1 : strike / RATE / pace;
            clips.put(act, new Clip(act, frames - 1, pace, strikes, (flags & 1) != 0, (flags & 4) != 0, wings, all, bodySizes));
        }
    }

    private boolean carriesBody(int bone) {
        int on = 0;
        int over = 0;
        for (int i = 0; i < bones.length; i++) {
            for (int k = i; k >= 0; k = bones[k].on) {
                if (k == bone) on++;
            }
        }
        for (int k = bones[bone].on; k >= 0; k = bones[k].on) {
            over++;
        }
        return on >= 0.8 * (bones.length - over);
    }

    private static int[] numbers(DataInputStream in) throws IOException {
        int[] out = new int[number(in)];
        for (int i = 0; i < out.length; i++) {
            out[i] = number(in);
        }
        return out;
    }

    private static int number(DataInputStream in) throws IOException {
        int n = 0;
        int b;
        int shift = 0;
        do {
            b = in.readUnsignedByte();
            n |= (b & 127) << shift;
            shift += 7;
        } while (b > 127);
        return n >>> 1 ^ -(n & 1);
    }

    ModelPart @Nullable [] fit(PosableModel model) {
        ModelPart[] out = new ModelPart[bones.length];
        for (int i = 0; i < bones.length; i++) {
            Bone b = bones[i];
            ModelPart part = part(model, b);
            boolean fits = part != null;
            if (fits && b.on >= 0) {
                PartPose at = part.getInitialPose();
                float far = Mth.sqrt(at.x * at.x + at.y * at.y + at.z * at.z);
                float turned = (Math.abs(at.xRot) + Math.abs(at.yRot) + Math.abs(at.zRot)) * Mth.RAD_TO_DEG;
                fits = Math.abs(far - b.far) < 0.3f + 0.03f * b.far && Math.abs(turned - b.turned) < 2 && out[b.on] != null
                        && out[b.on].hasChild(b.name);
            }
            if (fits) {
                out[i] = part;
            } else if (!b.spare) {
                return null;
            }
        }
        return out;
    }

    private static @Nullable ModelPart part(PosableModel model, Bone b) {
        ModelPart part = model.getRelevantPartsByName().get(b.name);
        if (part != null || b.on >= 0 || !((Object) model.getRootPart() instanceof ModelPart root)) return part;
        return root.hasChild(b.name) ? root.getChild(b.name) : root;
    }

    ModelPart @Nullable [] way(PosableModel model, ModelPart[] parts, String bone) {
        int at = -1;
        for (int i = 0; i < bones.length; i++) {
            if (bones[i].name.equals(bone)) at = i;
        }
        if (at < 0) return null;
        ArrayDeque<ModelPart> way = new ArrayDeque<>();
        for (int i = at; i >= 0; i = bones[i].on) {
            if (parts[i] == null) return null;
            way.addFirst(parts[i]);
        }
        if ((Object) model.getRootPart() instanceof ModelPart root && root != way.peekFirst()) way.addFirst(root);
        return way.toArray(ModelPart[]::new);
    }

    String misfit(PosableModel model) {
        for (Bone b : bones) {
            ModelPart part = part(model, b);
            if (part == null && !b.spare) return "no bone " + b.name;
            if (part == null || b.on < 0) continue;
            PartPose at = part.getInitialPose();
            float far = Mth.sqrt(at.x * at.x + at.y * at.y + at.z * at.z);
            if (Math.abs(far - b.far) >= 0.3f + 0.03f * b.far) return b.name + " is " + far + " off its parent, not " + b.far;
            float turned = (Math.abs(at.xRot) + Math.abs(at.yRot) + Math.abs(at.zRot)) * Mth.RAD_TO_DEG;
            if (Math.abs(turned - b.turned) >= 2) return b.name + " is turned " + turned + ", not " + b.turned;
        }
        return "a bone hangs on another";
    }
}

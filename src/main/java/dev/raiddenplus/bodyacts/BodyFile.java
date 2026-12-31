package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.google.gson.annotations.SerializedName;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class BodyFile {
    static final String GROUP_PREFIX = "raid_den_plus_body_";

    record Bone(@SerializedName("on") @Nullable String parent, @SerializedName("far") float distance,
            @SerializedName("turned") float degreesTurned, @SerializedName("spare") boolean isOptional) {}

    record Wings(@SerializedName("from") int startFrame, @SerializedName("to") int endFrame, List<String> spread, List<String> folded) {}

    record Clip(String name, @SerializedName("strike") float strikeSeconds, boolean travels, boolean stopsIdle, @Nullable Wings wings) {}

    // If a resource pack animates this then use theirs
    @SerializedName("file") String name;
    Set<String> aspects = Set.of();
    @SerializedName("unless") @Nullable String packAnimation;
    @SerializedName("pose") @Nullable String requiredPose;
    @SerializedName("stands") @Nullable String standingAnimation;

    @SerializedName("theirs") float packStrikeSeconds;
    private final Map<String, Bone> bones = Map.of();
    private final List<Clip> clips = List.of();

    @Nullable Clip getClip(String act) {
        for (Clip clip : clips) {
            if (act.equals(clip.name)) {
                if (getAnimation(clip) == null) return null;
                return clip;
            }
        }
        return null;
    }

    @Nullable BedrockAnimation getAnimation(Clip clip) {
        return BedrockAnimationRepository.INSTANCE.tryGetAnimation(GROUP_PREFIX + name,
                "animation." + GROUP_PREFIX + name + "." + clip.name);
    }

    @Nullable Map<String, ModelPart> matchParts(PosableModel model) {
        Map<String, ModelPart> parts = new HashMap<>();
        for (String name : bones.keySet()) {
            Bone bone = bones.get(name);
            ModelPart part = findPart(model, name, bone);
            ModelPart parent = parts.get(bone.parent);
            if (part != null && (bone.parent == null || matches(part.getInitialPose(), bone) && parent != null && parent.hasChild(name))) {
                parts.put(name, part);
            } else if (!bone.isOptional) return null;
        }
        return parts;
    }

    private static boolean matches(PartPose pose, Bone bone) {
        float distance = Mth.sqrt(pose.x * pose.x + pose.y * pose.y + pose.z * pose.z);
        float turned = (Math.abs(pose.xRot) + Math.abs(pose.yRot) + Math.abs(pose.zRot)) * Mth.RAD_TO_DEG;
        return Math.abs(distance - bone.distance) < 0.3f + 0.03f * bone.distance && Math.abs(turned - bone.degreesTurned) < 2;
    }

    private static @Nullable ModelPart findPart(PosableModel model, String name, Bone bone) {
        ModelPart part = model.getRelevantPartsByName().get(name);
        if (part != null || bone.parent != null || !((Object) model.getRootPart() instanceof ModelPart root)) return part;
        if (root.hasChild(name)) return root.getChild(name);
        return root;
    }

    @Nullable List<ModelPart> getBonePath(PosableModel model, Map<String, ModelPart> parts, String bone) {
        LinkedList<ModelPart> path = new LinkedList<>();
        for (String name = bone; name != null; name = bones.get(name).parent) {
            if (!parts.containsKey(name)) return null;
            path.addFirst(parts.get(name));
        }
        if ((Object) model.getRootPart() instanceof ModelPart root && root != path.getFirst()) path.addFirst(root);
        return path;
    }
}

package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

public final class BossGlow {
    private BossGlow() {}

    public static @Nullable ResourceLocation replaceTexture(Entity entity, ResourceLocation texture) {
        if (MaxCatchClient.isBeingCaught(entity) || TeraCatchClient.isTarget(entity) || SvRaidFxClient.scene == null) return null;
        SvRaidFxClient.ENTITY_TEXTURES.put(entity.getId(), texture);
        if (getWhiteness(SvRaidFxClient.scene, entity) > 0.4f) return IntroTextures.getWhiteTexture(texture);
        return null;
    }

    static float getBossLight(SvRaidFxClient.Scene scene) {
        Entity entity = SvRaidFxClient.findBoss(scene);
        if (entity == null) return 0;
        float whiteness = getWhiteness(scene, entity);
        if (scene.isAnyOf(SvRaidFx.BEATEN)) return Math.max(whiteness, getBeatenRim(scene.getFrame()));
        return whiteness;
    }

    private static float getBeatenRim(double frame) {
        if (frame >= 34 && frame < 83) return 1f;
        if (frame >= 83 && frame < 228) return (float) (1 - 0.75 * (frame - 83) / 145);
        if (frame >= 228 && frame < 288) return (float) (0.25 * (1 - (frame - 228) / 60));
        return 0;
    }

    private static float getWhiteness(SvRaidFxClient.Scene scene, Entity entity) {
        if (!SvRaidFxClient.isBoss(scene, entity)) return 0;

        double frame = scene.getFrame();
        switch (scene.kind) {
            case SvRaidFx.BEATEN -> {
                if (frame >= 8 && frame < 23) return (float) (0.5 * (frame < 10 ? (frame - 8) / 2 : 1 - (frame - 10) / 13));
                if (frame >= 28 && frame < 130) return (float) ease((frame - 28) / 45);
                if (frame >= 130 && frame < 200) return (float) (1 - ease((frame - 130) / 70));
                return 0;
            }
            case SvRaidFx.NO_CATCH -> {
                if (frame < 101) return (float) Math.pow(frame / 101, 1.6);
                return 0;
            }
            case SvRaidFx.TERA -> {
                if (frame >= 323 && frame < 450) return (float) ease((frame - 323) / 33);
                return 0;
            }
            default -> { return 0; }
        }
    }

    public static float getCrownWhiteness(Entity entity) {
        float whiteness = IntroTextures.getWhiteness(entity);
        if (SvRaidFxClient.scene == null || !(entity instanceof PokemonEntity pokemon) || pokemon.getOwnerUUID() != null
                || pokemon.position().distanceToSqr(SvRaidFxClient.scene.bossFeet) > 9) {
            return whiteness;
        }
        Entity boss = SvRaidFxClient.findBoss(SvRaidFxClient.scene);
        if (boss == null) return whiteness;
        return Math.max(whiteness, getWhiteness(SvRaidFxClient.scene, boss));
    }

    public static @Nullable SvRaidFxClient.Glow getGlow(Entity entity) {
        if (MaxCatchClient.isBeingCaught(entity) || TeraCatchClient.isTarget(entity)) return null;

        ResourceLocation texture = SvRaidFxClient.ENTITY_TEXTURES.get(entity.getId());
        if (SvRaidFxClient.scene == null || !(entity instanceof PokemonEntity) || texture == null
                || !SvRaidFxClient.isBoss(SvRaidFxClient.scene, entity)) {
            return null;
        }
        double frame = SvRaidFxClient.scene.getFrame();
        float whiteness = getWhiteness(SvRaidFxClient.scene, entity);
        float rim = 0;
        int colour = 0xFFFFFF;
        switch (SvRaidFxClient.scene.kind) {
            case SvRaidFx.BEATEN -> {
                rim = getBeatenRim(frame);
                if (SvRaidDensClient.isMax()) colour = DynamaxPalette.fromEntity(entity).shiftHue(0xFF8CC8);
            }
            case SvRaidFx.NO_CATCH -> {
                rim = whiteness;
                colour = 0x8CC4FF;
            }
            case SvRaidFx.TERA -> {
                if (frame >= 358 && frame < 520) rim = (float) Math.min(1, 1 - (frame - 450) / 70);
                colour = SvDenRenderer.getTeraColour(SvRaidFxClient.scene.teraType);
            }
            default -> {}
        }

        float strength = Math.max(whiteness, rim);
        if (strength <= 0.02f) return null;
        float layerGap = (float) (Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity)) * 0.03);
        return new SvRaidFxClient.Glow(IntroTextures.getLightTexture(texture), colour,
                new float[]{0, layerGap, 2.2f * layerGap, 3.8f * layerGap},
                new float[]{whiteness, 0.4f * strength, 0.2f * strength, 0.08f * strength});
    }
}

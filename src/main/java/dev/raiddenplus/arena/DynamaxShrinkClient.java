package dev.raiddenplus.arena;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.mega.DynamaxPalette;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

final class DynamaxShrinkClient {
    private static final class ActiveShrink {
        final DynamaxShrink.ShrinkPacket packet;
        final DynamaxPalette palette;
        final double startTime = TransformTiming.now();
        final double giantHeight;
        final double ownHeight;
        Vec3 groundPos;
        boolean hasFinished;

        ActiveShrink(DynamaxShrink.ShrinkPacket packet, PokemonEntity entity) {
            this.packet = packet;
            palette = DynamaxPalette.fromEntity(entity);
            giantHeight = Math.max(0.4, entity.getBbHeight());
            ownHeight = Math.max(0.4, giantHeight * packet.endScale() / Math.max(1e-3, packet.startScale()));
            groundPos = entity.position();
        }
    }

    private static final ResourceLocation SOUND = RaidDenPlus.id("max_raid.dyn_shrink");
    private static final List<ActiveShrink> ACTIVE_SHRINKS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(DynamaxShrink.ShrinkPacket.TYPE,
                (payload, context) -> context.client().execute(() -> start(payload)));
        LeftWorld.onLeave(ACTIVE_SHRINKS::clear);
    }

    private static void start(DynamaxShrink.ShrinkPacket packet) {
        if (!(TransformTiming.getEntity(packet.entityId()) instanceof PokemonEntity entity)) return;
        ACTIVE_SHRINKS.removeIf(shrink -> shrink.packet.entityId() == packet.entityId());
        ActiveShrink shrink = new ActiveShrink(packet, entity);
        ACTIVE_SHRINKS.add(shrink);
        ArenaFx.hasFailed = false;
        boolean isEverywhere = CobblemonClient.INSTANCE.getBattle() != null || SvRaidDensClient.getDenType() != null;
        Minecraft.getInstance().getSoundManager().play(isEverywhere
                ? new SimpleSoundInstance(SOUND, SoundSource.PLAYERS, 1f, 1f, RANDOM, false, 0,
                        SoundInstance.Attenuation.NONE, 0, 0, 0, true)
                : new SimpleSoundInstance(SOUND, SoundSource.PLAYERS, 2f, 1f, RANDOM, false, 0,
                        SoundInstance.Attenuation.LINEAR, entity.getX(), entity.getY() + shrink.giantHeight * 0.5, entity.getZ(), false));
    }

    static void updateSizes() {
        if (Minecraft.getInstance().level == null) ACTIVE_SHRINKS.clear();
        double now = TransformTiming.now();
        ACTIVE_SHRINKS.removeIf(shrink -> {
            double sinceStart = now - shrink.startTime;
            if (TransformTiming.getEntity(shrink.packet.entityId()) instanceof PokemonEntity entity && !entity.isRemoved()) {
                if (sinceStart < DynamaxShrink.SHRINK_SECONDS) shrink.groundPos = entity.position();
                if (!shrink.hasFinished && entity.getDelegate() instanceof PokemonClientDelegate delegate) {
                    shrink.hasFinished = sinceStart >= DynamaxShrink.SHRINK_SECONDS + 0.25;
                    double wantedScale = Mth.lerp(smooth(sinceStart / DynamaxShrink.SHRINK_SECONDS), shrink.packet.startScale(),
                            shrink.packet.endScale());
                    double currentScale = entity.getPokemon().getScaleModifier();
                    delegate.setActiveSendoutScale(!shrink.hasFinished && currentScale > 1e-4
                            ? (float) Math.min(1, wantedScale / currentScale) : 1f);
                }
            }
            return sinceStart > DynamaxFx.SHRINK_LIFE;
        });
    }

    static boolean isActive() { return !ACTIVE_SHRINKS.isEmpty(); }

    static void draw(FxPen pen) {
        double now = TransformTiming.now();
        for (ActiveShrink shrink : ACTIVE_SHRINKS) {
            DynamaxPalette previousPalette = DynamaxPalette.use(shrink.palette);
            try {
                DynamaxFx.drawShrink(pen, shrink.groundPos, shrink.giantHeight, shrink.ownHeight, now - shrink.startTime,
                        DynamaxShrink.SHRINK_SECONDS, 0x5EEDL * shrink.packet.entityId() + (long) (shrink.startTime * 1000));
            } finally {
                DynamaxPalette.use(previousPalette);
            }
        }
    }
}

package dev.raiddenplus.helper;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Random;

public class HelperNpc extends PathfinderMob {
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> LOOK = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, RaidDenPlus.NAMESPACE);
    public static final DeferredHolder<EntityType<?>, EntityType<HelperNpc>> TYPE = TYPES.register("raid_helper",
            () -> EntityType.Builder.<HelperNpc>of(HelperNpc::new, MobCategory.MISC).sized(0.6f, 1.8f).clientTrackingRange(10)
                    .build(RaidDenPlus.id("raid_helper").toString()));
    public static final ResourceLocation COBBLEMON_TRAINER = ResourceLocation.fromNamespaceAndPath("cobblemon",
            "textures/npcs/standard/trainer.png");
    private static final List<String> SKINS = List.of("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri");

    public record Look(ResourceLocation texture, boolean isSlim) {
        public static final Look DEFAULT = new Look(COBBLEMON_TRAINER, false);

        public boolean isTall() { return COBBLEMON_TRAINER.equals(texture); }
    }

    private boolean unsaved;
    private @Nullable Look look;

    public HelperNpc(EntityType<? extends HelperNpc> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setInvulnerable(true);
    }

    public static void register() {
        TYPES.register(RaidDenPlus.modBus);
        RaidDenPlus.modBus.addListener(EntityAttributeCreationEvent.class, event -> event.put(TYPE.get(), Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.5).add(Attributes.FOLLOW_RANGE, 64.0).build()));
    }

    public static @Nullable HelperNpc create(ServerLevel level, String kind, Look look, String name, Vec3 pos, float yaw) {
        HelperNpc npc = TYPE.get().create(level);
        if (npc == null) return null;
        npc.entityData.set(KIND, kind);
        npc.entityData.set(LOOK, lookToText(look));
        npc.entityData.set(NAME, name);
        npc.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        return npc;
    }

    public static String lookToText(Look look) {
        return look.texture() + "|" + (look.isSlim() ? "slim" : "wide");
    }

    public static Look lookFromText(String text) {
        int separator = text == null ? -1 : text.lastIndexOf('|');
        ResourceLocation texture = null;
        if (separator > 0) texture = ResourceLocation.tryParse(text.substring(0, separator));
        if (texture == null) return Look.DEFAULT;
        return new Look(texture, text.substring(separator + 1).equals("slim"));
    }

    public static Look pickTrainerLook(long seed, boolean isGirl) {
        int skinIndex = new Random(seed).nextInt(SKINS.size() + (isGirl ? 0 : 1));
        if (skinIndex == SKINS.size()) return Look.DEFAULT;
        String folder = isGirl ? "slim" : "wide";
        return new Look(ResourceLocation.withDefaultNamespace("textures/entity/player/" + folder + "/" + SKINS.get(skinIndex) + ".png"),
                isGirl);
    }

    public Look getLook() {
        if (look == null) look = lookFromText(entityData.get(LOOK));
        return look;
    }

    public String getKind() { return entityData.get(KIND); }

    public Component getShownName() {
        String name = entityData.get(NAME);
        if (name.isEmpty()) return Component.translatable("entity.raid_den_plus." + getKind());
        return Component.literal(name);
    }

    public void dontSave() { unsaved = true; }
    @Override public boolean shouldBeSaved() { return !unsaved && super.shouldBeSaved(); }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean canBeHitByProjectile() {
        return SoloEntities.getOwner(this) == null && super.canBeHitByProjectile();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(KIND, "folk");
        builder.define(LOOK, "");
        builder.define(NAME, "");
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (LOOK.equals(accessor)) look = null;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Kind", getKind());
        tag.putString("Look", entityData.get(LOOK));
        tag.putString("Name", entityData.get(NAME));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Kind")) entityData.set(KIND, tag.getString("Kind"));
        if (tag.contains("Look")) entityData.set(LOOK, tag.getString("Look"));
        if (tag.contains("Name")) entityData.set(NAME, tag.getString("Name"));
    }
}

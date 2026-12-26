package dev.raiddenplus.helper;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Random;

/** A person standing in the world for the raids: the solo raids' helper trainers. */
public class HelperNpc extends PathfinderMob {
    private static final String DEFAULT_KIND = "folk";
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> LOOK = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(HelperNpc.class, EntityDataSerializers.STRING);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE,
            RaidDenPlus.NAMESPACE);
    public static final DeferredHolder<EntityType<?>, EntityType<HelperNpc>> TYPE = ENTITY_TYPES.register("raid_helper",
            () -> EntityType.Builder.<HelperNpc>of(HelperNpc::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(10)
                    .build(RaidDenPlus.id("raid_helper").toString()));

    public static final ResourceLocation COBBLEMON_TRAINER = ResourceLocation.fromNamespaceAndPath("cobblemon",
            "textures/npcs/standard/trainer.png");
    private static final List<String> SKINS = List.of("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri");

    public record Look(ResourceLocation texture, boolean slim) {
        public static final Look NONE = new Look(COBBLEMON_TRAINER, false);

        public boolean tall() {
            return COBBLEMON_TRAINER.equals(texture);
        }
    }

    private boolean unsaved;
    private @Nullable Look look;

    public HelperNpc(EntityType<? extends HelperNpc> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setInvulnerable(true);
    }

    public static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
        modBus.addListener(EntityAttributeCreationEvent.class, event -> event.put(TYPE.get(), attributes().build()));
    }

    private static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.5)
                .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(KIND, DEFAULT_KIND);
        builder.define(LOOK, "");
        builder.define(NAME, "");
    }

    public static @Nullable HelperNpc posted(ServerLevel level, String kind, Look worn, String name, Vec3 at, float yaw) {
        HelperNpc person = TYPE.get().create(level);
        if (person == null) return null;
        person.entityData.set(KIND, kind);
        person.entityData.set(LOOK, lookText(worn));
        person.entityData.set(NAME, name);
        person.moveTo(at.x, at.y, at.z, yaw, 0f);
        person.setYHeadRot(yaw);
        person.setYBodyRot(yaw);
        return person;
    }

    public static String lookText(Look look) {
        return look.texture() + "|" + (look.slim() ? "slim" : "wide");
    }

    public static Look lookFrom(String text) {
        if (text == null) return Look.NONE;
        int bar = text.lastIndexOf('|');
        if (bar <= 0) return Look.NONE;
        ResourceLocation texture = ResourceLocation.tryParse(text.substring(0, bar));
        return texture == null ? Look.NONE : new Look(texture, text.substring(bar + 1).equals("slim"));
    }

    public static Look trainerLook(long seed, boolean girl) {
        Random random = new Random(seed);
        int pick = random.nextInt(SKINS.size() + (girl ? 0 : 1));
        if (pick == SKINS.size()) return new Look(COBBLEMON_TRAINER, false);
        String folder = girl ? "slim" : "wide";
        return new Look(ResourceLocation.withDefaultNamespace("textures/entity/player/" + folder + "/" + SKINS.get(pick) + ".png"), girl);
    }

    public Look look() {
        if (look == null) look = lookFrom(entityData.get(LOOK));
        return look;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (LOOK.equals(accessor)) look = null;
    }

    public String kind() {
        return entityData.get(KIND);
    }

    public Component shownName() {
        String name = entityData.get(NAME);
        return name.isEmpty() ? Component.translatable("entity.raid_den_plus." + kind()) : Component.literal(name);
    }

    public void unsaved() {
        unsaved = true;
    }

    @Override
    public boolean shouldBeSaved() {
        return !unsaved && super.shouldBeSaved();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return SoloEntities.owner(this) == null && super.canBeHitByProjectile();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Kind", kind());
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

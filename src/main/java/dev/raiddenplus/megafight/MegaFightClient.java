package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.keybind.keybinds.HidePartyBinding;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public final class MegaFightClient {
    static final float LOCK_HEIGHT = 0.4f;
    private static final long PRESS_HOLD_MS = 250;
    private static final long FREE_LOOK_MS = 5000;
    private static final int READY_TICKS = 10;
    private static final int MEGA_STILL_TICKS = 20;

    public static final KeyMapping[] MOVE_KEYS = new KeyMapping[4];

    public static KeyMapping lockOnKey;
    public static KeyMapping dodgeKey;
    public static KeyMapping switchKey;
    public static KeyMapping megaKey;
    public static KeyMapping itemsKey;
    public static KeyMapping nextKey;
    public static KeyMapping previousKey;
    static MegaFightNet.State state = MegaFightNet.State.NONE;
    static boolean lockOn;
    static boolean locked;
    static boolean devDodge;
    static int pickedSlot = -1;
    static int devMove = -1;

    private static final boolean[] WAS_DOWN = new boolean[MegaFightKeys.PREVIOUS_POKEMON + 1];

    private static double scrollAmount;
    private static long lastMoveAt;
    private static long lastSwitchAt;
    private static int lastMoveSlot = -1;
    private static CameraType savedCamera;
    private static boolean savedHideParty;
    private static Vec3 rollDirection = Vec3.ZERO;
    private static int rollTicksLeft;
    private static int dodgeCooldown;
    private static int gustTicksLeft;
    private static MegaFightNet.Fx gust;
    private static boolean serverKnowsLockOn;
    private static boolean isLookingAround;
    private static boolean isTurningBack;
    private static long lastNearBossAt;
    private static long lastLookAt;
    private static long lastFrameAt;
    private static float recentLook;

    private MegaFightClient() {}

    public static void register() {
        MegaFightFade.register();
        RaidDenPlus.modBus.addListener(RegisterKeyMappingsEvent.class, MegaFightClient::registerKeys);
        registerReceiver(MegaFightNet.State.TYPE, MegaFightClient::updateState);
        registerReceiver(MegaFightNet.Hit.TYPE, MegaFightClient::onHit);
        registerReceiver(MegaFightNet.Log.TYPE, MegaFightHud::addLogLine);
        registerReceiver(MegaFightNet.Solids.TYPE, solids -> ArenaSolids.setClientSolids(solids.boxes()));
        registerReceiver(MegaFightNet.Pose.TYPE, MegaPoses::play);
        registerReceiver(MegaFightNet.Cue.TYPE, MegaFightClient::handleCue);
        registerReceiver(MegaFightNet.Fx.TYPE, ZaFxClient::handle);
        registerReceiver(MegaFightNet.Raise.TYPE, MegaFightClient::playMegaRaise);
        if (DevBuild.isDevBuild()) TestStepClient.register();
        ZaFxClient.register();
        BattleMovesClient.register();
        MegaEntranceClient.register();
        MegaDefeatClient.register();
        MegaDuelClient.register();
        ArenaCurtain.register();
        MegaFightFog.register();
        LeftWorld.onLeave(() -> {
            MegaFightMusic.onLeave();
            reset();
        });

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> tick(Minecraft.getInstance()));
        RenderStages.onHudRender(MegaFightHud::render);
        RenderStages.onRenderEnd(MegaFightHud::keepCamera);
        RenderStages.onAfterEntities(MegaFightFx::render);
        MegaEvolveFx.register();
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        for (int i = 0; i < 4; i++) MOVE_KEYS[i] = registerKey("move_" + (i + 1), InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_1 + i);
        lockOnKey = registerKey("lock_on", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        dodgeKey = registerKey("dodge", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL);
        switchKey = registerKey("switch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R);
        megaKey = registerKey("mega_evolve", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
        itemsKey = registerKey("items", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F);
        nextKey = registerKey("next_pokemon", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue());
        previousKey = registerKey("previous_pokemon", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue());
        MegaFightKeys.keys = new KeyMapping[]{MOVE_KEYS[0], MOVE_KEYS[1], MOVE_KEYS[2], MOVE_KEYS[3], lockOnKey, dodgeKey, switchKey,
                megaKey, itemsKey, nextKey, previousKey};
        for (KeyMapping key : MegaFightKeys.keys) event.register(key);
        KeyMapping.resetMapping();
    }

    private static KeyMapping registerKey(String name, InputConstants.Type type, int code) {
        return new KeyMapping("key.raid_den_plus.megafight." + name, type, code, "key.categories.raid_den_plus.megafight");
    }

    private static <T extends CustomPacketPayload> void registerReceiver(CustomPacketPayload.Type<T> type, Consumer<T> handler) {
        Packets.setClientHandler(type, payload -> Minecraft.getInstance().execute(() -> handler.accept(payload)));
    }

    static void send(int action, int arg, float x, float z) {
        if (PacketsClient.canSend(MegaFightNet.Input.TYPE)) PacketDistributor.sendToServer(new MegaFightNet.Input(action, arg, x, z));
    }

    static void playUiSound(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.6f));
    }

    static MegaFightNet.State getState() { return state; }
    public static boolean isActive() { return state.active(); }
    static boolean isBossBeaten() { return state.active() && state.boss().hp() <= 0; }

    static @Nullable PokemonEntity getBoss() {
        Minecraft mc = Minecraft.getInstance();
        if (isActive() && mc.level != null && mc.level.getEntity(state.boss().entity()) instanceof PokemonEntity entity) {
            return entity;
        }
        return null;
    }

    private static void updateState(MegaFightNet.State payload) {
        boolean wasActive = state.active();
        if (wasActive && payload.active() && payload.partner().entity() == state.partner().entity()
                && hasNewReadyMove(state.moves(), payload.moves())) {
            playUiSound(MegaFightSounds.MOVE_READY, 1f);
        }
        state = payload;
        MegaFightClock.setPaused(payload.active() && payload.paused());
        if (payload.active() && !wasActive) startFight();
        if (!payload.active() && wasActive) reset();
        if (!payload.active()) return;
        MegaFightFx.updateOrbs(payload.orbs());
        MegaFightFx.updateMarks(payload.marks());
        ZaFxClient.onState(payload);
    }

    private static boolean hasNewReadyMove(List<MegaFightNet.Slot> oldSlots, List<MegaFightNet.Slot> newSlots) {
        return IntStream.range(0, Math.min(oldSlots.size(), newSlots.size()))
                .anyMatch(i -> oldSlots.get(i).cooldown() > 0 && newSlots.get(i).cooldown() <= 0 && !newSlots.get(i).move().isEmpty());
    }

    private static void playMegaRaise(MegaFightNet.Raise raise) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.getId() == raise.trainer()) {
            MegaFightCamera.megaLockTicks = MEGA_STILL_TICKS;
            player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
        }
        if (raise.old()) {
            if (BattleAnims.startOldMegaRaise(raise.trainer(), raise.pokemon(), raise.wrist(), raise.drawn())) {
                ArenaFx.addMegaStreaks(raise.trainer(), raise.pokemon(), raise.wrist(), Gestures.fromKind(Gestures.MEGA).releaseAt());
            }
        } else if (BattleAnims.startMegaRing(raise.trainer(), raise.pokemon(), raise.wrist(), raise.drawn())) {
            MegaEvolveFx.addRing(raise.trainer(), raise.pokemon(), raise.wrist(), 0);
        }
    }

    private static void handleCue(MegaFightNet.Cue cue) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = null;
        if (mc.level != null) entity = mc.level.getEntity(cue.entity());
        switch (cue.kind()) {
            case MegaFightNet.CUE_WON -> MegaFightMusic.startWinTheme();
            case MegaFightNet.CUE_ROLL -> {
                if (entity != null && entity != mc.player) startRoll(entity, cue.x(), cue.z(), cue.ticks());
            }
            case MegaFightNet.CUE_DOWN -> {
                if (entity == null) return;
                if (entity == mc.player) rollTicksLeft = 0;
                MegaFightRoll.fallOver(entity);
            }
            case MegaFightNet.CUE_UP -> {
                if (entity != null) MegaFightRoll.getUp(entity);
            }
            case MegaFightNet.CUE_DENIED -> showDenied(cue.entity(), cue.rgb());
            case MegaFightNet.CUE_ANIM -> MegaFightAnims.handleCue(cue);
            default -> MegaFightFx.addCue(cue);
        }
    }

    private static void startRoll(Entity entity, float x, float z, int ticks) {
        MegaFightRoll.start(entity, x, z, ticks);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), MegaFightSounds.DODGE, SoundSource.PLAYERS, 0.8f,
                    1f, false);
        }
    }

    private static void onHit(MegaFightNet.Hit hit) {
        Minecraft mc = Minecraft.getInstance();
        boolean onMe = mc.player != null && hit.entity() == mc.player.getId();
        if (hit.hitStop() > 0) {
            // Only your own hits freeze the boss for a moment. With more players it'd be frozen half the time
            boolean isMine = hit.attacker() == state.partner().entity() || hit.entity() == state.partner().entity() || onMe;
            if (isMine || hit.entity() != state.boss().entity()) HitStop.freeze(hit.entity(), hit.hitStop());
            if (isMine || hit.attacker() != state.boss().entity()) HitStop.freeze(hit.attacker(), hit.hitStop());
        }

        boolean isBigHit = hit.step() > 0 || hit.critical() || hit.share() >= 0.04f;
        if (hit.entity() == state.boss().entity()) {
            MegaFightFlash.flash(hit.entity(), isBigHit);
            if (isBigHit && hit.attacker() == state.partner().entity()) MegaFightCamera.startShake(hit.critical() ? 0.8f : 0.45f);
        } else if (onMe) {
            MegaFightHud.onTrainerHurt();
            if (hit.share() > 0.08f) MegaFightCamera.startShake(0.9f);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_HURT, 1f, 0.9f));
        } else if (hit.entity() == state.partner().entity() && isBigHit) MegaFightCamera.startShake(0.35f);
    }

    private static void startFight() {
        Minecraft mc = Minecraft.getInstance();
        MegaEntranceClient.onFightStarted();
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        MegaFightCamera.active = true;
        savedHideParty = setPartyHidden(true);
        pickedSlot = -1;
        clearLockOn();
        MegaFightCamera.reset();
        MegaFightMusic.start();
    }

    private static void reset() {
        boolean wasActive = MegaFightCamera.active;
        state = MegaFightNet.State.NONE;
        MegaFightClock.setPaused(false);
        clearLockOn();
        pickedSlot = -1;
        rollTicksLeft = gustTicksLeft = dodgeCooldown = 0;
        serverKnowsLockOn = false;
        MegaFightCamera.active = false;
        MegaFightCamera.reset();
        HitStop.clear();
        MegaFightRoll.clear();
        MegaFightAnims.clear();
        MegaFightFlash.clear();
        MegaFightHud.clear();
        MegaFightFx.clear();
        ZaFxClient.clear();
        MegaEvolveFx.clear();
        FormChangeFx.clear();
        OldMegaEvolveFx.clear();
        AreaFx.clear();
        MegaFightLoops.clear();
        MegaFightMusic.stopSoon();
        if (!wasActive) return;
        if (savedCamera != null) Minecraft.getInstance().options.setCameraType(savedCamera);
        savedCamera = null;
        MegaDefeatClient.useThirdPerson();
        setPartyHidden(savedHideParty);
    }

    private static boolean setPartyHidden(boolean shouldHide) {
        try {
            boolean wasHidden = HidePartyBinding.INSTANCE.getShouldHide();
            HidePartyBinding.INSTANCE.setShouldHide(shouldHide);
            return wasHidden;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static void clearLockOn() {
        lockOn = locked = isLookingAround = isTurningBack = false;
        lastLookAt = 0;
        recentLook = 0;
    }

    private static void tick(Minecraft mc) {
        HitStop.tick();
        MegaFightRoll.tick();
        if (isActive()) PartnerSizesClient.tick(mc);
        else PartnerSizesClient.clear();
        if (!MegaFightClock.isPaused()) {
            MegaFightAnims.tick();
            MegaEvolveFx.tick();
            FormChangeFx.tick();
            OldMegaEvolveFx.tick();
            AreaFx.tick();
        }

        MegaFightLoops.tick(mc);
        MegaFightMusic.tick(mc);
        boolean[] pressed = new boolean[WAS_DOWN.length];
        for (int i = 0; i < MegaFightKeys.keys.length; i++) pressed[i] = wasPressed(mc, i);
        MegaItemUse.tick(mc);
        if (!isActive()) return;
        while (mc.options.keyTogglePerspective.consumeClick()) ;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        LocalPlayer player = mc.player;
        if (player == null) return;
        tickRoll(player);
        tickGust(player);
        if (dodgeCooldown > 0) dodgeCooldown--;
        if (MegaFightCamera.rollLockTicks > 0) MegaFightCamera.rollLockTicks--;
        if (MegaFightCamera.megaLockTicks > 0) {
            MegaFightCamera.megaLockTicks--;
            player.setSprinting(false);
        }

        updateLockOn(mc, player, pressed[MegaFightKeys.LOCK]);
        if (mc.screen != null) return;
        MegaFightCamera.running = clearSharedKeys(mc) || mc.options.keySprint.isDown();
        if (MegaFightCamera.running && player.input.hasForwardImpulse() && !player.isShiftKeyDown() && !player.isUsingItem()) {
            player.setSprinting(true);
        }
        checkPickedSlot();
        if (pressed[MegaFightKeys.NEXT_POKEMON]) movePickedSlot(1);
        if (pressed[MegaFightKeys.PREVIOUS_POKEMON]) movePickedSlot(-1);
        for (int i = 0; i < 4; i++) if ((pressed[i] || devMove == i) && !state.out()) useMove(mc, i);
        devMove = -1;
        if (pressed[MegaFightKeys.SWITCH] && pickedSlot >= 0 && !state.out()) trySwitch();
        if (pressed[MegaFightKeys.ITEMS] && !state.out()) {
            MegaItemUse.openInventory(mc);
            return;
        }
        if (pressed[MegaFightKeys.MEGA] && state.partner().canMega()) {
            playUiSound(MegaFightSounds.MEGA_BUTTON, 1f);
            RaidsConfig.reloadIfChanged();
            send(MegaFightNet.MEGA, RaidsConfig.useOldMegaAnimations() ? MegaFightNet.OLD_MEGA : 0, 0, 0);
        }

        boolean wantsDodge = pressed[MegaFightKeys.DODGE] || devDodge;
        devDodge = false;
        if (wantsDodge && !state.out() && state.waits().dodge() <= 0 && dodgeCooldown <= 0 && MegaFightCamera.megaLockTicks <= 0
                && !TrainerStatuses.isHeld(player)) {
            dodge(player);
        }
    }

    // The game or another mod can take the click before we see it so this checks the key too
    private static boolean wasPressed(Minecraft mc, int index) {
        KeyMapping key = MegaFightKeys.keys[index];
        boolean wasClicked = false;
        while (key.consumeClick()) wasClicked = true;
        boolean wasDown = WAS_DOWN[index];
        WAS_DOWN[index] = isDown(mc, key);
        return wasClicked && !hasSharedKey(mc, key) || WAS_DOWN[index] && !wasDown && mc.screen == null;
    }

    // NeoForge clicks every control on a key and keeps doing it while you hold it
    private static boolean hasSharedKey(Minecraft mc, KeyMapping keyMapping) {
        return Arrays.stream(mc.options.keyMappings)
                .anyMatch(other -> !MegaFightKeys.isMegaFightKey(other) && other.getKey().equals(keyMapping.getKey()));
    }

    private static boolean isDown(Minecraft mc, KeyMapping keyMapping) {
        InputConstants.Key key = keyMapping.getKey();
        long window = mc.getWindow().getWindow();
        return switch (key.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> keyMapping.isDown();
            case KEYSYM -> key.getValue() >= 0 && InputConstants.isKeyDown(window, key.getValue());
        };
    }

    // Keeps the key that closed the bag from opening it again
    static void onItemsClosed() { WAS_DOWN[MegaFightKeys.ITEMS] = true; }

    // Stops your fight keys from also changing the hotbar slot and so on. Returns true if sprint is one of them
    private static boolean clearSharedKeys(Minecraft mc) {
        for (KeyMapping slot : mc.options.keyHotbarSlots) {
            while (slot.consumeClick()) ;
        }
        boolean sharesSprint = false;
        for (KeyMapping other : mc.options.keyMappings) {
            if (MegaFightKeys.isMegaFightKey(other)) continue;
            for (KeyMapping fightKey : MegaFightKeys.keys) {
                if (fightKey.isUnbound() || !other.getKey().equals(fightKey.getKey())) continue;
                while (other.consumeClick()) ;
                other.setDown(false);
                if (other == mc.options.keySprint) sharesSprint = true;
            }
        }
        return sharesSprint;
    }

    private static void trySwitch() {
        long now = Util.getMillis();
        boolean isAboveCap = pickedSlot < state.party().size() && state.party().get(pickedSlot).above()
                && !state.party().get(pickedSlot).fainted();
        boolean serverExplains = isAboveCap || (state.ails() & TrainerStatuses.TRAPPED) != 0;
        if (serverExplains) send(MegaFightNet.SWITCH, pickedSlot, 0, 0);
        if (serverExplains || PartyHud.getSwitchWait(state) > 0 || (state.ails() & TrainerStatuses.NO_ORDERS) != 0
                || now - lastSwitchAt < PRESS_HOLD_MS) {
            PartyHud.onSwitchDenied();
            playUiSound(MegaFightSounds.MOVE_DENIED, 1f);
            return;
        }
        lastSwitchAt = now;
        playUiSound(MegaFightSounds.SWITCH, 1f);
        send(MegaFightNet.SWITCH, pickedSlot, 0, 0);
    }

    private static void useMove(Minecraft mc, int index) {
        long now = Util.getMillis();
        boolean isNewPress = now - lastMoveAt >= PRESS_HOLD_MS;
        if (!isNewPress && lastMoveSlot == index) return;

        List<MegaFightNet.Slot> slots = state.moves();
        MegaFightNet.Slot slot = index < slots.size() ? slots.get(index) : null;
        if (slots.isEmpty() || state.partner().recalled()) {
            showDenied(index, MegaFightNet.DENIED_NONE);
        } else if (slot == null || slot.move().isEmpty()) {
            showDenied(index, MegaFightNet.DENIED_CANT);
        } else if (slot.cooldown() > MegaFight.EARLY_PRESS_TICKS / 20f + 0.1f) {
            showDenied(index, MegaFightNet.DENIED_COOLDOWN);
        } else {
            lastMoveAt = now;
            lastMoveSlot = index;
            MoveDiamonds.onMovePressed(index);
            playUiSound(MegaFightSounds.MOVE_SELECT, 1f);
            if (mc.level != null && isNewPress && !state.partner().busy() && slot.usable() && !(slot.cooldown() > 0)) {
                showMoveEarly(mc, slot);
            }
            send(MegaFightNet.MOVE, index, 0, 0);
        }
    }

    // The fight feels slow if we wait for the server to answer
    private static void showMoveEarly(Minecraft mc, MegaFightNet.Slot slot) {
        Entity partner = mc.level.getEntity(state.partner().entity());
        if (partner == null) return;
        boolean hasOwnAnimation = KeptAnims.getOwnStrikeSeconds(slot.move(), partner) > 0;
        MegaFightHud.showMoveName(partner.getId(), MoveDiamonds.getMoveName(slot.move()), false);
        if (hasOwnAnimation) return;
        Vec3 pos = partner.position();
        ZaFxClient.handle(new MegaFightNet.Fx(MegaFightNet.FX_CHARGE, 0, Mth.clamp(slot.type(), 0, 17), partner.getId(), -1, (float) pos.x,
                (float) pos.y, (float) pos.z, 0, 0, 0, 0, READY_TICKS, 0, 0));
    }

    private static void showDenied(int slot, int reason) {
        MoveDiamonds.onMoveDenied(slot, reason);
        playUiSound(MegaFightSounds.MOVE_DENIED, 1f);
    }

    static boolean scroll(double amount) {
        scrollAmount += amount;
        int steps = (int) scrollAmount;
        scrollAmount -= steps;
        for (int i = 0; i < Math.abs(steps); i++) movePickedSlot(steps > 0 ? -1 : 1);
        return true;
    }

    private static void movePickedSlot(int direction) {
        List<MegaFightNet.Member> party = state.party();
        if (party.isEmpty()) return;
        checkPickedSlot();
        int start = Math.max(0, pickedSlot);
        for (int i = 1; i <= party.size(); i++) {
            int next = Math.floorMod(start + direction * i, party.size());
            if (party.get(next).maxHp() > 0) {
                pickedSlot = next;
                return;
            }
        }
    }

    private static void checkPickedSlot() {
        List<MegaFightNet.Member> party = state.party();
        if (pickedSlot >= 0 && pickedSlot < party.size() && party.get(pickedSlot).maxHp() > 0) return;
        pickedSlot = -1;
        for (int i = 0; i < party.size(); i++) if (party.get(i).current()) pickedSlot = i;
        for (int i = 0; i < party.size() && pickedSlot < 0; i++) if (party.get(i).maxHp() > 0) pickedSlot = i;
    }

    private static void dodge(LocalPlayer player) {
        Vec3 direction = moveDirection(player);
        if (direction.lengthSqr() < 1.0E-4) direction = Vec3.directionFromRotation(0, player.getYRot()).scale(-1);
        rollDirection = direction.normalize();
        rollTicksLeft = MegaFight.ROLL_TICKS;
        dodgeCooldown = MegaFight.DODGE_COOLDOWN;
        MegaFightCamera.rollLockTicks = MegaFight.ROLL_TICKS;
        startRoll(player, (float) rollDirection.x, (float) rollDirection.z, MegaFight.ROLL_TICKS);
        send(MegaFightNet.DODGE, 0, (float) rollDirection.x, (float) rollDirection.z);
    }

    private static Vec3 moveDirection(LocalPlayer player) {
        float forward = player.input.forwardImpulse;
        float sideways = player.input.leftImpulse;
        if (Math.abs(forward) < 1.0E-3 && Math.abs(sideways) < 1.0E-3) return Vec3.ZERO;
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        return new Vec3(sideways * cos - forward * sin, 0, forward * cos + sideways * sin).normalize();
    }

    private static void tickRoll(LocalPlayer player) {
        if (rollTicksLeft <= 0) return;
        AttributeInstance walkSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeModifier chilled = walkSpeed == null ? null : walkSpeed.getModifier(FightTrainers.CHILL_MODIFIER);
        double speed = (chilled == null ? 1 : 1 + chilled.amount()) * (MegaFight.ROLL_BLOCKS / MegaFight.ROLL_TICKS)
                * RollPose.getSpeedMultiplier(1 - (rollTicksLeft - 0.5) / MegaFight.ROLL_TICKS);
        rollTicksLeft--;
        player.setDeltaMovement(rollDirection.x * speed, Math.min(player.getDeltaMovement().y, 0.05), rollDirection.z * speed);
    }

    static void startGust(MegaFightNet.Fx effect) {
        gust = effect;
        gustTicksLeft = effect.ticks();
    }

    private static void tickGust(LocalPlayer player) {
        if (gustTicksLeft <= 0) return;

        gustTicksLeft--;
        double dx = player.getX() - gust.x(), dz = player.getZ() - gust.z();
        double distance = Math.hypot(dx, dz);
        if (distance >= gust.radius() || player.isSpectator() || state.out()) return;
        Vec3 velocity = player.getDeltaMovement();
        Vec3 away;
        if (distance < 0.1) away = player.getLookAngle().multiply(-1, 0, -1).normalize();
        else away = new Vec3(dx / distance, 0, dz / distance);
        double power = gust.dx();
        // If it's below 0 it pulls you in instead
        if (power < 0) {
            if (distance > 1) player.setDeltaMovement(velocity.add(away.scale(power)));
        } else {
            player.setDeltaMovement(away.scale(Math.min(power, (gust.radius() - distance) * 0.5 + 0.1)).add(0, velocity.y, 0));
        }
    }

    private static void updateLockOn(Minecraft mc, LocalPlayer player, boolean lockPressed) {
        if (mc.screen instanceof ReceivingLevelScreen) return;

        long now = Util.getMillis();
        if (isLookingAround && (lockPressed || now - lastLookAt >= FREE_LOOK_MS)) {
            isLookingAround = false;
            isTurningBack = true;
        }
        PokemonEntity boss = getBoss();
        if (boss == null || state.acting() || FightTrainers.isNearBoss(player, boss)) lastNearBossAt = now;
        boolean wantsLockOn = !isLookingAround && (!serverKnowsLockOn || now - lastNearBossAt <= MegaFight.TARGET_LOSE_TICKS * 50L);
        if (wantsLockOn != lockOn) {
            lockOn = wantsLockOn;
            if (wantsLockOn && serverKnowsLockOn) isTurningBack = true;
            serverKnowsLockOn = true;
            if (wantsLockOn) playUiSound(MegaFightSounds.LOCK_ON, 1.2f);
            send(MegaFightNet.LOCK, wantsLockOn ? 1 : 0, 0, 0);
        }

        locked = lockOn && mc.level != null && mc.level.getEntity(state.boss().entity()) != null;
        if (lockOn) player.yBodyRot += Mth.wrapDegrees(player.getYRot() - player.yBodyRot) * 0.35f;
        if (boss != null && (locked || !isBossBeaten())) {
            boss.yBodyRot = boss.yBodyRotO + Mth.wrapDegrees(boss.getYRot() - boss.yBodyRotO) * 0.6f;
        }
    }

    static void turnCamera(float mouseYaw, float mousePitch) {
        long now = Util.getMillis();
        float elapsed = lastFrameAt == 0 ? 16 : Math.min(now - lastFrameAt, 100);
        lastFrameAt = now;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!isActive() || player == null || mc.level == null || mc.screen != null) {
            recentLook = 0;
            return;
        }
        float mouseTurn = Math.abs(mouseYaw) + Math.abs(mousePitch);
        recentLook = recentLook * 0.8f + mouseTurn;
        if (isLookingAround) {
            if (mouseTurn > 0) lastLookAt = now;
            return;
        }
        if (serverKnowsLockOn && !lockOn) {
            recentLook = 0;
            return;
        }
        if (recentLook > 0.75f) {
            isLookingAround = true;
            isTurningBack = false;
            lastLookAt = now;
            recentLook = 0;
            return;
        }

        if (BossActsClient.isCameraStill()) return;
        Entity boss = mc.level.getEntity(state.boss().entity());
        if (boss == null) return;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Vec3 focus = RuinBeamClient.getFocus();
        if (focus == null) focus = BossActsClient.findFocus();
        Vec3 toBoss = (focus != null ? focus : boss.getPosition(partial).add(0, boss.getBbHeight() * LOCK_HEIGHT, 0))
                .subtract(player.getEyePosition(partial));
        double distance = Math.sqrt(toBoss.x * toBoss.x + toBoss.z * toBoss.z);
        if (distance < (focus != null || toBoss.y > 5 ? 4 : 0.5)) return;
        float wantYaw = (float) (Mth.atan2(toBoss.z, toBoss.x) * Mth.RAD_TO_DEG) - 90f;
        float wantPitch = Mth.clamp((float) (-Mth.atan2(toBoss.y, distance) * Mth.RAD_TO_DEG) + 6, -30, 28);
        float baseYaw = player.getYRot() - mouseYaw, basePitch = player.getXRot() - mousePitch;
        float yawLeft = Mth.wrapDegrees(wantYaw - baseYaw), pitchLeft = wantPitch - basePitch;
        if (isTurningBack && Math.abs(yawLeft) < 2 && Math.abs(pitchLeft) < 2) isTurningBack = false;
        float smoothing = (float) (1 - Math.exp(-elapsed / (isTurningBack ? 380f : 140f)));
        float maxTurn = (isTurningBack ? 220f : 360f) * elapsed / 1000f;
        float yawChange = baseYaw + Mth.clamp(yawLeft * smoothing, -maxTurn, maxTurn) - player.getYRot();
        float pitch = Mth.clamp(basePitch + Mth.clamp(pitchLeft * smoothing, -maxTurn, maxTurn), -90, 90);
        float pitchChange = pitch - player.getXRot();
        player.setYRot(player.getYRot() + yawChange);
        player.yRotO += yawChange;
        player.setXRot(pitch);
        player.xRotO += pitchChange;
    }
}

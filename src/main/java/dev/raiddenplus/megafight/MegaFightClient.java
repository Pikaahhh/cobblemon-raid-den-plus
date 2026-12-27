package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.client.keybind.keybinds.HidePartyBinding;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** The client half of the Mega fight: the controls, the state the server sends, the forced camera and the lock-on. */
public final class MegaFightClient {
    private static final double OVERHEAD = 5;
    private static final double OVERHEAD_NEAR = 4;
    static final float LOCK_EASE = 140;
    static final float LOCK_MAX_TURN = 360;
    static final float LOCK_HEIGHT = 0.4f;
    static final float LOCK_PITCH_DOWN = 6;
    static final float LOCK_PITCH_MIN = -30;
    static final float LOCK_PITCH_MAX = 28;
    static final float BODY_TURN = 0.35f;
    static final float LOOK_START = 0.75f;
    static final float LOOK_FADE = 0.8f;
    static final float RETURN_EASE = 380;
    static final float RETURN_MAX_TURN = 220;
    static final float RETURNED_WITHIN = 2;
    static final long FREE_LOOK_MS = 5000;
    static final int ROLL_TICKS = MegaFight.ROLL_TICKS;
    static final int ROLL_COOLDOWN = MegaFight.DODGE_COOLDOWN;
    static final double ROLL_SPEED = MegaFight.ROLL_BLOCKS / ROLL_TICKS;
    public static final KeyMapping[] MOVE_KEYS = new KeyMapping[4];
    public static KeyMapping lock, dodge, switching, mega, items, next, previous;
    static MegaFightNet.State state = MegaFightNet.State.NONE;
    static boolean lockOn, locked;
    private static long lastNear;
    private static boolean told;
    private static boolean free, returning;
    private static long lastLook;
    private static float lookSum;
    static int pick = -1;
    private static double scrolled;
    private static boolean[] down = new boolean[0];
    private static long lastFrame;
    private static CameraType savedCamera;
    private static boolean savedHideParty;
    private static Vec3 rollDir = Vec3.ZERO;
    private static int rollLeft;
    private static int rollWait;
    private static long lastSent, lastSwitch;
    private static int lastSlot = -1;
    static boolean devDodge;
    static int devMove = -1;
    static final int READY_TICKS = 10;
    static final float BIG_HIT_SHARE = 0.04f;
    static final float SHAKE_BIG = 0.45f;
    static final float SHAKE_CRIT = 0.8f;
    static final float SHAKE_TRAINER = 0.9f;
    static final float SHAKE_PARTNER = 0.35f;
    static final float TRAINER_HURT_VOLUME = 0.9f;
    static final long PRESS_HOLD_MS = 250;
    private static final float SMALL_HURT_SHARE = 0.08f;

    private MegaFightClient() {
    }

    public static void register(IEventBus modBus) {
        MegaFightFade.register();
        modBus.addListener(MegaFightClient::keys);

        Packets.onClient(MegaFightNet.State.TYPE, payload -> Minecraft.getInstance().execute(() -> receive(payload)));
        Packets.onClient(MegaFightNet.Hit.TYPE, payload -> Minecraft.getInstance().execute(() -> hit(payload)));
        Packets.onClient(MegaFightNet.Log.TYPE, payload -> Minecraft.getInstance().execute(() -> MegaFightHud.log(payload)));
        Packets.onClient(MegaFightNet.Solids.TYPE, payload -> Minecraft.getInstance().execute(() -> ArenaSolids.seen(payload.boxes())));
        Packets.onClient(MegaFightNet.Pose.TYPE, payload -> Minecraft.getInstance().execute(() -> MegaPoses.play(payload)));
        Packets.onClient(MegaFightNet.Cue.TYPE, payload -> Minecraft.getInstance().execute(() -> cue(payload)));
        Packets.onClient(MegaFightNet.Fx.TYPE, payload -> Minecraft.getInstance().execute(() -> ZaFxClient.handle(payload)));
        Packets.onClient(MegaFightNet.Raise.TYPE, payload -> Minecraft.getInstance().execute(() -> raise(payload)));
        if (DevBuild.on()) MegaFightTellClient.register();
        ZaFxClient.register();
        BattleMovesClient.register();
        MegaEntranceClient.register();
        MegaDefeatClient.register();
        MegaDuelClient.register();
        MegaFlameWall.register();
        MegaFightFog.register();
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            MegaFightMusic.left();
            reset();
        }));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> MegaFightClient.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, event -> {
            RenderSystem.disableDepthTest();
            MegaFightHud.render(event.getGuiGraphics(), event.getPartialTick());
            RenderSystem.enableDepthTest();
        });
        RenderStages.end(MegaFightHud::keepCamera);
        RenderStages.afterEntities(MegaFightFx::render);
        MegaEvolveFx.register();
    }

    private static void keys(RegisterKeyMappingsEvent event) {
        String category = "key.categories.raid_den_plus.megafight";
        for (int i = 0; i < 4; i++) {
            MOVE_KEYS[i] = new KeyMapping("key.raid_den_plus.megafight.move_" + (i + 1), InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_1 + i,
                    category);
        }
        lock = new KeyMapping("key.raid_den_plus.megafight.lock_on", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_RIGHT, category);
        dodge = new KeyMapping("key.raid_den_plus.megafight.dodge", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, category);
        switching = new KeyMapping("key.raid_den_plus.megafight.switch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, category);
        mega = new KeyMapping("key.raid_den_plus.megafight.mega_evolve", InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
                category);
        items = new KeyMapping("key.raid_den_plus.megafight.items", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, category);
        next = new KeyMapping("key.raid_den_plus.megafight.next_pokemon", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(),
                category);
        previous = new KeyMapping("key.raid_den_plus.megafight.previous_pokemon", InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(), category);
        MegaFightKeys.keys = new KeyMapping[]{MOVE_KEYS[0], MOVE_KEYS[1], MOVE_KEYS[2], MOVE_KEYS[3], lock, dodge, switching, mega, items,
                next, previous};
        down = new boolean[MegaFightKeys.keys.length];
        for (KeyMapping key : MegaFightKeys.keys) {
            event.register(key);
        }
        KeyMapping.resetMapping();
    }

    static MegaFightNet.State state() {
        return state;
    }

    public static boolean active() {
        return state.active();
    }

    private static void receive(MegaFightNet.State payload) {
        boolean was = state.active();
        if (was && payload.active() && payload.partner() == state.partner()) {
            for (int i = 0; i < Math.min(state.moves().size(), payload.moves().size()); i++) {
                if (state.moves().get(i).cooldown() > 0 && payload.moves().get(i).cooldown() <= 0
                        && !payload.moves().get(i).move().isEmpty()) {
                    ui(MegaFightSounds.MOVE_READY, 1f);
                    break;
                }
            }
        }
        state = payload;
        MegaFightClock.pause(payload.active() && payload.paused());
        if (payload.active() && !was) enter();
        if (!payload.active() && was) reset();
        if (!payload.active()) return;
        MegaFightFx.orbs(payload.orbs());
        MegaFightFx.marks(payload.marks());
        ZaFxClient.state(payload);
    }

    private static final int MEGA_STILL_TICKS = 20;

    private static void raise(MegaFightNet.Raise raise) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && me.getId() == raise.trainer()) {
            MegaFightCamera.megaStill = MEGA_STILL_TICKS;
            me.setDeltaMovement(0, me.getDeltaMovement().y, 0);
        }
        if (raise.old()) {
            if (BattleAnims.oldMegaRaise(raise.trainer(), raise.pokemon(), raise.wrist(), raise.drawn())) {
                ArenaFx.megaStreaks(raise.trainer(), raise.pokemon(), raise.wrist(), Gestures.of(Gestures.MEGA).release());
            }
            return;
        }
        if (!BattleAnims.megaRing(raise.trainer(), raise.pokemon(), raise.wrist(), raise.drawn())) return;
        MegaEvolveFx.ring(raise.trainer(), raise.pokemon(), raise.wrist(), 0);
    }

    private static void cue(MegaFightNet.Cue cue) {
        if (cue.kind() == MegaFightNet.CUE_WON) {
            MegaFightMusic.won();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (cue.kind() == MegaFightNet.CUE_ROLL) {
            Entity e = mc.level == null ? null : mc.level.getEntity(cue.entity());
            if (e == null || e == mc.player) return;
            MegaFightRoll.start(e, cue.x(), cue.z(), cue.ticks());
            mc.level.playLocalSound(e.getX(), e.getY(), e.getZ(), MegaFightSounds.DODGE, SoundSource.PLAYERS, 0.8f, 1f, false);
            return;
        }
        if (cue.kind() == MegaFightNet.CUE_DOWN) {
            Entity e = mc.level == null ? null : mc.level.getEntity(cue.entity());
            if (e == null) return;
            if (e == mc.player) rollLeft = 0;
            MegaFightRoll.down(e);
            return;
        }
        if (cue.kind() == MegaFightNet.CUE_UP) {
            Entity e = mc.level == null ? null : mc.level.getEntity(cue.entity());
            if (e != null) MegaFightRoll.up(e);
            return;
        }
        if (cue.kind() == MegaFightNet.CUE_DENIED) {
            deny(cue.entity(), cue.rgb());
            return;
        }
        if (cue.kind() == MegaFightNet.CUE_ANIM) {
            MegaFightAnims.cue(cue);
            return;
        }
        MegaFightFx.cue(cue);
    }

    private static void hit(MegaFightNet.Hit hit) {
        Minecraft mc = Minecraft.getInstance();
        if (hit.hitStop() > 0) {
            boolean mine = hit.attacker() == state.partner() || hit.entity() == state.partner()
                    || mc.player != null && hit.entity() == mc.player.getId();
            if (mine || hit.entity() != state.boss()) MegaFightFreeze.freeze(hit.entity(), hit.hitStop());
            if (mine || hit.attacker() != state.boss()) MegaFightFreeze.freeze(hit.attacker(), hit.hitStop());
        }
        boolean big = hit.step() > 0 || hit.critical() || hit.share() >= BIG_HIT_SHARE;
        if (hit.entity() == state.boss()) {
            MegaFightFlash.flash(hit.entity(), big);
            if (big && hit.attacker() == state.partner()) MegaFightCamera.kick(hit.critical() ? SHAKE_CRIT : SHAKE_BIG);
        } else if (mc.player != null && hit.entity() == mc.player.getId()) {
            MegaFightHud.trainerHurt();
            if (hit.share() > SMALL_HURT_SHARE) MegaFightCamera.kick(SHAKE_TRAINER);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_HURT, 1f, TRAINER_HURT_VOLUME));
        } else if (hit.entity() == state.partner() && big) {
            MegaFightCamera.kick(SHAKE_PARTNER);
        }
    }

    private static void enter() {
        Minecraft mc = Minecraft.getInstance();
        MegaEntranceClient.fightOn();
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        MegaFightCamera.on = true;
        try {
            savedHideParty = HidePartyBinding.INSTANCE.getShouldHide();
            HidePartyBinding.INSTANCE.setShouldHide(true);
        } catch (RuntimeException | LinkageError ignored) {
        }
        pick = -1;
        clearAim();
        MegaFightCamera.reset();
        MegaFightMusic.start();
    }

    private static void clearAim() {
        lockOn = false;
        locked = false;
        free = false;
        returning = false;
        lastLook = 0;
        lookSum = 0;
    }

    private static void reset() {
        boolean was = MegaFightCamera.on;
        state = MegaFightNet.State.NONE;
        MegaFightClock.pause(false);
        clearAim();
        pick = -1;
        rollLeft = 0;
        gustLeft = 0;
        rollWait = 0;
        told = false;
        MegaFightCamera.on = false;
        MegaFightCamera.reset();
        MegaFightFreeze.clear();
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
        MegaFightMusic.stop();
        if (!was) return;
        Minecraft mc = Minecraft.getInstance();
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
        MegaDefeatClient.keepView();
        try {
            HidePartyBinding.INSTANCE.setShouldHide(savedHideParty);
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    private static void tick(Minecraft mc) {
        MegaFightFreeze.tick();
        MegaFightRoll.tick();
        if (active()) {
            PartnerSizesClient.tick(mc);
        } else {
            PartnerSizesClient.clear();
        }
        if (!MegaFightClock.paused()) {
            MegaFightAnims.tick();
            MegaEvolveFx.tick();
            FormChangeFx.tick();
            OldMegaEvolveFx.tick();
            AreaFx.tick();
        }
        MegaFightLoops.tick(mc);
        MegaFightMusic.tick(mc);
        boolean[] fired = new boolean[MegaFightKeys.keys.length];
        for (int i = 0; i < fired.length; i++) {
            fired[i] = pressed(mc, i);
        }
        MegaItemUse.tick(mc);
        if (!active()) return;
        while (mc.options.keyTogglePerspective.consumeClick()) {
            ;
        }
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        LocalPlayer player = mc.player;
        if (player == null) return;
        roll(player);
        blow(player);
        if (rollWait > 0) rollWait--;
        if (MegaFightCamera.rollLock > 0) MegaFightCamera.rollLock--;
        if (MegaFightCamera.megaStill > 0) {
            MegaFightCamera.megaStill--;
            player.setSprinting(false);
        }
        aim(mc, player, fired[MegaFightKeys.LOCK]);
        if (mc.screen != null) return;
        boolean sprintTaken = quiet(mc);
        MegaFightCamera.running = sprintTaken || mc.options.keySprint.isDown();
        if (MegaFightCamera.running && player.input.hasForwardImpulse() && !player.isShiftKeyDown() && !player.isUsingItem())
            player.setSprinting(true);
        keepPick();
        if (fired[MegaFightKeys.NEXT]) movePick(1);
        if (fired[MegaFightKeys.PREVIOUS]) movePick(-1);
        for (int i = 0; i < 4; i++) {
            if ((fired[i] || devMove == i) && !state.out()) useMove(mc, i);
        }
        devMove = -1;
        if (fired[MegaFightKeys.SWITCH] && pick >= 0 && !state.out()) switchKey();
        if (fired[MegaFightKeys.ITEMS] && !state.out()) {
            MegaItemUse.inventory(mc);
            return;
        }
        if (fired[MegaFightKeys.MEGA] && state.canMega()) {
            ui(MegaFightSounds.MEGA_BUTTON, 1f);
            RaidsConfig.reread();
            send(MegaFightNet.MEGA, RaidsConfig.useOldMegaAnimations() ? MegaFightNet.OLD_MEGA : 0, 0, 0);
        }
        boolean dodging = fired[MegaFightKeys.DODGE] || devDodge;
        devDodge = false;
        if (dodging && !state.out() && state.dodge() <= 0 && rollWait <= 0 && MegaFightCamera.megaStill <= 0 && !TrainerAils.held(player)) {
            Vec3 dir = moveDirection(player);
            if (dir.lengthSqr() < 1.0E-4) dir = Vec3.directionFromRotation(0, player.getYRot()).scale(-1);
            rollDir = dir.normalize();
            rollLeft = ROLL_TICKS;
            rollWait = ROLL_COOLDOWN;
            MegaFightCamera.rollLock = ROLL_TICKS;
            MegaFightRoll.start(player, (float) rollDir.x, (float) rollDir.z, ROLL_TICKS);
            if (mc.level != null) {
                mc.level.playLocalSound(player.getX(), player.getY(), player.getZ(), MegaFightSounds.DODGE, SoundSource.PLAYERS, 0.8f, 1f,
                        false);
            }
            send(MegaFightNet.DODGE, 0, (float) rollDir.x, (float) rollDir.z);
        }
    }

    private static void switchKey() {
        long now = Util.getMillis();
        boolean above = pick < state.party().size() && state.party().get(pick).above() && !state.party().get(pick).fainted();
        if (above) send(MegaFightNet.SWITCH, pick, 0, 0);
        if (above || MegaFightHud.switchWait(state) > 0 || (state.ails() & TrainerAils.NO_ORDERS) != 0
                || now - lastSwitch < PRESS_HOLD_MS) {
            MegaFightHud.switchDenied();
            ui(MegaFightSounds.MOVE_DENIED, 1f);
            return;
        }
        lastSwitch = now;
        ui(MegaFightSounds.SWITCH, 1f);
        send(MegaFightNet.SWITCH, pick, 0, 0);
    }

    private static void useMove(Minecraft mc, int i) {
        long now = Util.getMillis();
        boolean fresh = now - lastSent >= PRESS_HOLD_MS;
        if (!fresh && lastSlot == i) return;
        List<MegaFightNet.Slot> slots = state.moves();
        MegaFightNet.Slot slot = i < slots.size() ? slots.get(i) : null;
        int why = slots.isEmpty() || state.recalled() ? MegaFightNet.DENIED_NONE
                : slot == null || slot.move().isEmpty() ? MegaFightNet.DENIED_CANT
                        : slot.cooldown() > MegaFight.EARLY_PRESS / 20f + 0.1f ? MegaFightNet.DENIED_COOLDOWN : -1;
        if (why >= 0) {
            deny(i, why);
            return;
        }
        lastSent = now;
        lastSlot = i;
        MegaFightHud.pressed(i);
        ui(MegaFightSounds.MOVE_SELECT, 1f);
        Entity partner = mc.level == null || !fresh || state.busy() || !slot.usable() || slot.cooldown() > 0 ? null
                : mc.level.getEntity(state.partner());
        if (partner != null) {
            boolean alone = KeptAnims.alone(slot.move(), partner) > 0;
            MoveTemplate move = Moves.getByName(slot.move());
            MegaFightHud.tag(partner.getId(),
                    move != null ? move.getDisplayName() : Component.translatable("cobblemon.move." + slot.move()), false);
            Vec3 at = partner.position();
            if (!alone) {
                ZaFxClient.handle(new MegaFightNet.Fx(MegaFightNet.FX_CHARGE, 0, Mth.clamp(slot.type(), 0, 17), partner.getId(), -1,
                        (float) at.x, (float) at.y, (float) at.z, 0, 0, 0, 0, READY_TICKS, 0, 0));
            }
        }
        send(MegaFightNet.MOVE, i, 0, 0);
    }

    private static void deny(int slot, int why) {
        MegaFightHud.denied(slot, why);
        ui(MegaFightSounds.MOVE_DENIED, 1f);
    }

    static boolean bossBeaten() {
        return state.active() && state.bossHp() <= 0;
    }

    static @Nullable PokemonEntity boss() {
        Minecraft mc = Minecraft.getInstance();
        return active() && mc.level != null && mc.level.getEntity(state.boss()) instanceof PokemonEntity e ? e : null;
    }

    private static void aim(Minecraft mc, LocalPlayer player, boolean snap) {
        if (mc.screen instanceof ReceivingLevelScreen) return;
        long now = Util.getMillis();
        if (free && (snap || now - lastLook >= FREE_LOOK_MS)) {
            free = false;
            returning = true;
        }
        PokemonEntity boss = boss();
        if (boss == null || state.acting() || MegaFight.near(player, boss)) lastNear = now;
        boolean want = !free && (!told || now - lastNear <= MegaFight.TARGET_LOSE_TICKS * 50L);
        if (want != lockOn) {
            lockOn = want;
            if (want && told) returning = true;
            told = true;
            if (want) ui(MegaFightSounds.LOCK_ON, 1.2f);
            send(MegaFightNet.LOCK, want ? 1 : 0, 0, 0);
        }
        locked = lockOn && mc.level != null && mc.level.getEntity(state.boss()) != null;
        if (lockOn) player.yBodyRot += Mth.wrapDegrees(player.getYRot() - player.yBodyRot) * BODY_TURN;
        if ((locked || !bossBeaten()) && boss() instanceof PokemonEntity b)
            b.yBodyRot = b.yBodyRotO + Mth.wrapDegrees(b.getYRot() - b.yBodyRotO) * BOSS_TURN;
    }

    private static final float BOSS_TURN = 0.6f;

    static void ui(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.6f));
    }

    private static double gustX, gustZ, gustWide, gustPower;
    private static int gustLeft;

    static void gust(MegaFightNet.Fx fx) {
        gustX = fx.x();
        gustZ = fx.z();
        gustWide = fx.radius();
        gustPower = fx.dx();
        gustLeft = fx.ticks();
    }

    private static void blow(LocalPlayer player) {
        if (gustLeft <= 0) return;
        gustLeft--;
        double dx = player.getX() - gustX;
        double dz = player.getZ() - gustZ;
        double far = Math.hypot(dx, dz);
        if (far >= gustWide || player.isSpectator() || state.out()) return;
        Vec3 v = player.getDeltaMovement();
        Vec3 out = far < 0.1 ? player.getLookAngle().multiply(-1, 0, -1).normalize() : new Vec3(dx / far, 0, dz / far);
        if (gustPower < 0) {
            if (far > 1) player.setDeltaMovement(v.add(out.scale(gustPower)));
        } else {
            player.setDeltaMovement(out.scale(Math.min(gustPower, (gustWide - far) * 0.5 + 0.1)).add(0, v.y, 0));
        }
    }

    static double pace(LocalPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeModifier chill = speed == null ? null : speed.getModifier(MegaFight.CHILLED);
        return chill == null ? 1 : 1 + chill.amount();
    }

    private static void roll(LocalPlayer player) {
        if (rollLeft <= 0) return;
        double speed = pace(player) * ROLL_SPEED * RollPose.pace(1 - (rollLeft - 0.5) / ROLL_TICKS);
        rollLeft--;
        Vec3 v = player.getDeltaMovement();
        player.setDeltaMovement(rollDir.x * speed, Math.min(v.y, 0.05), rollDir.z * speed);
    }

    static boolean scroll(double amount) {
        scrolled += amount;
        int steps = (int) scrolled;
        scrolled -= steps;
        for (int i = 0; i < Math.abs(steps); i++) {
            movePick(steps > 0 ? -1 : 1);
        }
        return true;
    }

    private static void movePick(int dir) {
        List<MegaFightNet.Member> party = state.party();
        if (party.isEmpty()) return;
        keepPick();
        int at = Math.max(0, pick);
        for (int i = 1; i <= party.size(); i++) {
            int next = Math.floorMod(at + dir * i, party.size());
            if (party.get(next).maxHp() > 0) {
                pick = next;
                return;
            }
        }
    }

    private static void keepPick() {
        List<MegaFightNet.Member> party = state.party();
        if (pick >= 0 && pick < party.size() && party.get(pick).maxHp() > 0) return;
        pick = -1;
        for (int i = 0; i < party.size(); i++) {
            if (party.get(i).current()) pick = i;
        }
        for (int i = 0; i < party.size() && pick < 0; i++) {
            if (party.get(i).maxHp() > 0) pick = i;
        }
    }

    private static Vec3 moveDirection(LocalPlayer player) {
        float forward = player.input.forwardImpulse;
        float left = player.input.leftImpulse;
        if (Math.abs(forward) < 1.0E-3 && Math.abs(left) < 1.0E-3) return Vec3.ZERO;
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        return new Vec3(left * cos - forward * sin, 0, forward * cos + left * sin).normalize();
    }

    private static boolean quiet(Minecraft mc) {
        for (KeyMapping slot : mc.options.keyHotbarSlots) {
            while (slot.consumeClick()) {
                ;
            }
        }
        boolean sprint = false;
        for (KeyMapping other : mc.options.keyMappings) {
            if (MegaFightKeys.is(other)) continue;
            for (KeyMapping mine : MegaFightKeys.keys) {
                if (mine.isUnbound() || !other.getKey().equals(mine.getKey())) continue;
                while (other.consumeClick()) {
                    ;
                }
                other.setDown(false);
                if (other == mc.options.keySprint) sprint = true;
            }
        }
        return sprint;
    }

    private static boolean pressed(Minecraft mc, int i) {
        KeyMapping key = MegaFightKeys.keys[i];
        boolean clicked = false;
        while (key.consumeClick()) {
            clicked = true;
        }
        if (clicked && shared(mc, key)) clicked = false;
        boolean now = down(mc, key);
        boolean edge = now && !down[i] && mc.screen == null;
        down[i] = now;
        return clicked || edge;
    }

    private static boolean shared(Minecraft mc, KeyMapping mine) {
        for (KeyMapping other : mc.options.keyMappings) {
            if (!MegaFightKeys.is(other) && other.getKey().equals(mine.getKey())) return true;
        }
        return false;
    }

    static void itemsClosed() {
        down[MegaFightKeys.ITEMS] = true;
    }

    private static boolean down(Minecraft mc, KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        if (key.getType() == InputConstants.Type.SCANCODE) return mapping.isDown();
        return key.getValue() >= 0 && InputConstants.isKeyDown(window, key.getValue());
    }

    static void send(int action, int arg, float x, float z) {
        if (PacketsClient.canSend(MegaFightNet.Input.TYPE)) PacketDistributor.sendToServer(new MegaFightNet.Input(action, arg, x, z));
    }

    static void turnCamera(float lookYaw, float lookPitch) {
        long now = Util.getMillis();
        float elapsed = lastFrame == 0 ? 16 : Math.min(now - lastFrame, 100);
        lastFrame = now;
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || mc.level == null || mc.screen != null) {
            lookSum = 0;
            return;
        }
        float look = Math.abs(lookYaw) + Math.abs(lookPitch);
        lookSum = lookSum * LOOK_FADE + look;
        if (free) {
            if (look > 0) lastLook = now;
            return;
        }
        if (told && !lockOn) {
            lookSum = 0;
            return;
        }
        if (lookSum > LOOK_START) {
            free = true;
            returning = false;
            lastLook = now;
            lookSum = 0;
            return;
        }
        if (BossActsClient.still()) return;
        Entity boss = mc.level.getEntity(state.boss());
        if (boss == null) return;
        LocalPlayer player = mc.player;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        Vec3 eye = player.getEyePosition(partial);
        Vec3 at = boss.getPosition(partial);
        Vec3 aim = at.add(0, boss.getBbHeight() * LOCK_HEIGHT, 0);
        Vec3 beam = RuinBeamClient.focus();
        if (beam == null) beam = BossActsClient.focus();
        if (beam != null) aim = beam;
        double dx = aim.x - eye.x;
        double dz = aim.z - eye.z;
        double dy = aim.y - eye.y;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < (beam != null || dy > OVERHEAD ? OVERHEAD_NEAR : 0.5)) return;
        float wantYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float wantPitch = Mth.clamp((float) (-Mth.atan2(dy, flat) * Mth.RAD_TO_DEG) + LOCK_PITCH_DOWN, LOCK_PITCH_MIN, LOCK_PITCH_MAX);
        float baseYaw = player.getYRot() - lookYaw;
        float basePitch = player.getXRot() - lookPitch;
        float yawLeft = Mth.wrapDegrees(wantYaw - baseYaw);
        float pitchLeft = wantPitch - basePitch;
        if (returning && Math.abs(yawLeft) < RETURNED_WITHIN && Math.abs(pitchLeft) < RETURNED_WITHIN) returning = false;
        float k = (float) (1 - Math.exp(-elapsed / (returning ? RETURN_EASE : LOCK_EASE)));
        float cap = (returning ? RETURN_MAX_TURN : LOCK_MAX_TURN) * elapsed / 1000f;
        float yaw = baseYaw + Mth.clamp(yawLeft * k, -cap, cap);
        float pitch = Mth.clamp(basePitch + Mth.clamp(pitchLeft * k, -cap, cap), -90, 90);
        float turn = yaw - player.getYRot();
        float tilt = pitch - player.getXRot();
        player.setYRot(player.getYRot() + turn);
        player.yRotO += turn;
        player.setXRot(pitch);
        player.xRotO += tilt;
    }
}

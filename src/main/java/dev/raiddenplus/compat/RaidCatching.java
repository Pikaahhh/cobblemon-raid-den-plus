package dev.raiddenplus.compat;

import com.cobblemon.mod.common.*;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.storage.pc.ConstantsKt;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.necro.raid.dens.common.network.RaidDenNetworkMessages;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.svwin.RaidCatchInvoker;
import dev.raiddenplus.solo.SoloEntities;
import kotlin.Unit;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

// Catching the boss after you've won
public final class RaidCatching {
    private static final int ASK_AGAIN_TICKS = 40;

    private static final int CATCH_IDLE_TICKS = 600;
    private static final int MAX_THROW_WAIT_TICKS = 2400;

    private static final int MIN_FLIGHT_TICKS = 3;
    private static final int MAX_FLIGHT_TICKS = 40;
    private static final double BALL_DRAG = 0.99;

    private RaidCatching() {}

    static void endCatch(ServerPlayer player, SvRaidWin.Win win) {
        if (win.outside == null) WinRewards.showRewards(player, win);
        else {
            removeCopy(win);
            win.stage = SvRaidWin.Stage.LEAVING;
            win.outside.startLeaving(player);
        }
    }

    static void removeCopy(SvRaidWin.Win win) {
        SoloEntities.remove(win.player, SvRaidWin.COPY_KEY);
        win.copy = null;
        restoreLook(win);
    }

    static void sayNoBalls(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_balls").withStyle(ChatFormatting.RED), true);
    }

    static void askToCatch(ServerPlayer player, SvRaidWin.Win win) {
        win.stage = SvRaidWin.Stage.ASK;
        if (!CarriedBalls.any(player)) sayNoBalls(player);
        String species;
        if (win.name.getContents() instanceof TranslatableContents translatable) species = translatable.getKey();
        else species = win.name.getString();
        RaidDenNetworkMessages.REWARD_PACKET.accept(player, 1F, species);
    }

    static void spawnCopy(ServerPlayer player, SvRaidWin.Win win) {
        win.copy = null;
        if (win.reward == null) return;

        try {
            dressAsBoss(win);
            PokemonEntity copy = new PokemonEntity(win.level, win.reward, CobblemonEntities.POKEMON);
            copy.moveTo(win.boss.getX(), win.boss.getY(), win.boss.getZ(), win.boss.getYRot(), win.boss.getXRot());
            copy.setYHeadRot(win.boss.getYHeadRot());
            copy.setYBodyRot(win.boss.yBodyRot);
            copy.setNoAi(true);
            copy.setNoGravity(true);
            copy.setPersistenceRequired();
            copy.setInvulnerable(true);
            copy.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
            copy.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
            win.copy = SoloEntities.spawnFor(win.player, win.level, SvRaidWin.COPY_KEY, copy);
        } catch (RuntimeException e) {
            restoreLook(win);
            RaidDenPlus.LOGGER.warn("Couldn't create {}'s copy of the raid boss", player.getName().getString(), e);
        }
    }

    static boolean isRaidLook(String aspect) {
        return SvRaidIntro.isTeraLook(aspect) || aspect.equals("msd:dmax") || aspect.equals(MaxRaids.GMAX_LOOK);
    }

    // It's the actual Pokemon they're getting so restoreLook has to undo all of this first
    private static void dressAsBoss(SvRaidWin.Win win) {
        if (win.looksLikeBoss) return;
        Pokemon reward = win.reward;
        Pokemon boss = win.boss.getPokemon();
        win.ownScale = reward.getScaleModifier();
        win.ownAspects = new HashSet<>(reward.getForcedAspects());
        reward.setScaleModifier(boss.getScaleModifier());
        Set<String> aspects = new HashSet<>(win.ownAspects);
        if (win.outside == null) {
            for (String aspect : boss.getForcedAspects()) if (win.keepsTeraLook || !isRaidLook(aspect)) aspects.add(aspect);
        }
        aspects.add("raid-boss");
        reward.setForcedAspects(aspects);
        win.heldItemVisible = reward.getHeldItemVisible();
        if (win.outside != null) reward.setHeldItemVisible(false);
        win.looksLikeBoss = true;
    }

    static void restoreLook(SvRaidWin.Win win) {
        if (!win.looksLikeBoss) return;
        win.reward.setScaleModifier(win.ownScale);
        win.reward.setForcedAspects(new HashSet<>(win.ownAspects));
        win.reward.setHeldItemVisible(win.heldItemVisible);
        win.looksLikeBoss = false;
    }

    public static boolean onBallHit(EmptyPokeBallEntity ball, HitResult hitResult) {
        if (ball.getCaptureState() != CaptureState.NOT || !(ball.getOwner() instanceof ServerPlayer player)) return false;
        SvRaidWin.Win win = SvRaidWin.WINS.get(player.getUUID());
        if (win == null || !win.isCatching()) return false;
        if (win.stage != SvRaidWin.Stage.CATCH || !win.hasCopy()) return true;
        if (win.outside == null) startCatchScene(player, win, ball);
        else if ((win.ball == null || win.ball == ball) && hitResult instanceof EntityHitResult entityHit
                && (SvRaidWin.findWinByCopy(entityHit.getEntity()) != null || SvRaidWin.HIDDEN_FROM.containsKey(entityHit.getEntity()))) {
            hitCopy(player, win, ball, hitResult.getLocation());
        }
        return true;
    }

    static void tickFlight(ServerPlayer player, SvRaidWin.Win win, PokemonEntity copy) {
        EmptyPokeBallEntity ball = win.ball;
        if (ball == null) {
            List<EmptyPokeBallEntity> flyingBalls = findFlyingBalls(player);
            if (flyingBalls.isEmpty()) return;
            win.ball = flyingBalls.getFirst();
            win.isCaught = true;
            win.flightTicksLeft = aimAtCopy(win.ball, copy);
            return;
        }
        returnSpareBalls(player, win);
        if (ball.isRemoved()) finishCatch(player, win);
        else if (--win.flightTicksLeft <= 0) hitCopy(player, win, ball, copy.position().add(0, copy.getBbHeight() * 0.5, 0));
    }

    private static int aimAtCopy(EmptyPokeBallEntity ball, PokemonEntity copy) {
        Vec3 pos = ball.position();
        Vec3 velocity = ball.getDeltaMovement();
        double gravity = ball.getGravity();
        for (int i = 1; i <= MAX_FLIGHT_TICKS; i++) {
            Vec3 next = pos.add(velocity);
            if (copy.getBoundingBox().contains(pos) || copy.getBoundingBox().clip(pos, next).isPresent()) return i + 3;
            ClipContext path = new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ball);
            if (ball.level().clip(path).getType() != HitResult.Type.MISS) break;
            pos = next;
            velocity = velocity.scale(BALL_DRAG).add(0, -gravity, 0);
        }

        Vec3 toCopy = copy.position().add(0, copy.getBbHeight() * 0.5, 0).subtract(ball.position());
        int ticks = Math.clamp((int) Math.ceil(toCopy.length() / Math.max(0.5, ball.getDeltaMovement().length())), MIN_FLIGHT_TICKS,
                MAX_FLIGHT_TICKS);
        double moved = 0;
        double fallen = 0;
        double speed = 1;
        double fallSpeed = 0;
        for (int i = 0; i < ticks; i++) {
            moved += speed;
            fallen += fallSpeed;
            speed *= BALL_DRAG;
            fallSpeed = fallSpeed * BALL_DRAG + 1;
        }

        ball.setDeltaMovement(toCopy.add(0, gravity * fallen, 0).scale(1 / moved));
        ball.hasImpulse = true;
        return ticks + 2;
    }

    private static void hitCopy(ServerPlayer player, SvRaidWin.Win win, EmptyPokeBallEntity ball, Vec3 pos) {
        win.stage = SvRaidWin.Stage.BALL;
        win.ball = ball;
        win.isCaught = true;
        win.stageTime = SvRaidWin.tick;
        PacketDistributor.sendToPlayer(player, new SvRaidWin.CatchPacket(false));
        try {
            ball.setCapturingPokemon(win.copy);
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_VELOCITY(), ball.getDeltaMovement().normalize());
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getHIT_TARGET_POSITION(), pos);
            ((RaidCatchInvoker) (Object) ball).raid_den_plus$attemptCatch(win.copy);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s catch of {}; giving it to them", player.getName().getString(),
                    win.name.getString(), e);
            finishCatch(player, win);
        }
    }

    static void startThrownScene(ServerPlayer player, SvRaidWin.Win win) {
        findFlyingBalls(player).stream().findFirst().ifPresent(ball -> startCatchScene(player, win, ball));
    }

    private static void startCatchScene(ServerPlayer player, SvRaidWin.Win win, EmptyPokeBallEntity ball) {
        PokemonEntity copy = win.copy; // Disconnecting clears this from another thread
        win.stage = SvRaidWin.Stage.BALL;
        win.ball = ball;
        PacketDistributor.sendToPlayer(player, new SvRaidWin.CatchPacket(false));
        Vec3 ballPos = ball.position();
        String ballId = MaxCatch.getBallId(ball);
        CaptureContext result;
        try {
            result = MaxCatch.calculateCapture(player, ball, copy);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Raid catch logic failed for {}; treating it as caught", player.getName().getString(), e);
            result = new CaptureContext(3, true, false);
        }

        win.isCaught = result.isSuccessfulCapture();
        ball.discard();
        if (win.isMax) MaxCatch.send(player, copy, ballId, ballPos, result, false);
        win.sceneEndsAt = SvRaidWin.tick + (win.isMax ? MaxCatch.getSceneTicks(MaxCatch.getShakes(result), win.isCaught)
                : TeraCatch.send(player, copy, ballId, win.tera, result, false));
    }

    static void finishCatchScene(ServerPlayer player, SvRaidWin.Win win) {
        win.sceneEndsAt = Long.MAX_VALUE;
        if (win.isCaught) finishCatch(player, win);
        else {
            removeCopy(win);
            SvRaidWin.recallQuietly(player, win);
            WinRewards.showRewards(player, win);
        }
    }

    private static List<EmptyPokeBallEntity> findBalls(ServerPlayer player) {
        return player.level().getEntitiesOfClass(EmptyPokeBallEntity.class, player.getBoundingBox().inflate(48),
                ball -> !ball.isRemoved() && ball.getOwner() == player);
    }

    private static List<EmptyPokeBallEntity> findFlyingBalls(ServerPlayer player) {
        return findBalls(player).stream().filter(ball -> ball.getCaptureState() == CaptureState.NOT).toList();
    }

    static void returnSpareBalls(ServerPlayer player, SvRaidWin.Win win) {
        if (win.ball == null) return;
        for (EmptyPokeBallEntity ball : findFlyingBalls(player)) {
            if (ball == win.ball) continue;
            ball.discard();
            if (player.hasInfiniteMaterials()) continue;
            KeptItems.give(player, new ItemStack(ball.getPokeBall().item()));
        }
    }

    static void finishCatch(ServerPlayer player, SvRaidWin.Win win) {
        if (win.reward == null) {
            removeCopy(win);
            endCatch(player, win);
        } else {
            givePokemon(player, win);
            win.stage = SvRaidWin.Stage.CAUGHT;
        }
    }

    static void givePokemon(ServerPlayer player, SvRaidWin.Win win) {
        Pokemon pokemon = win.reward;
        EmptyPokeBallEntity ball = win.ball;
        if (ball != null && !ball.isRemoved()) ball.discard();
        removeCopy(win);
        SvRaidWin.recallQuietly(player, win);
        if (ball != null && ball.getCaptureFuture().getNow(false)) win.pokemonGiven = true;
        if (pokemon == null || win.pokemonGiven) return;
        win.pokemonGiven = true;
        try {
            if (ball != null) {
                pokemon.setCaughtBall(ball.getPokeBall());
                for (var effect : ball.getPokeBall().getEffects()) effect.apply(player, pokemon);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("The ball's effects on {}'s caught {} failed", player.getName().getString(),
                    pokemon.getSpecies().getName(), e);
        }

        try {
            makePcRoom(player);
            PlayerExtensionsKt.party(player).add(pokemon);
            if (ball != null) CobblemonEvents.POKEMON_CAPTURED.post(new PokemonCapturedEvent(pokemon, player, ball));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Giving {} their caught {} failed", player.getName().getString(), pokemon.getSpecies().getName(), e);
        }
    }

    // If every PC box is full this adds more or they'd lose the Pokemon
    private static void makePcRoom(ServerPlayer player) {
        if (PlayerExtensionsKt.party(player).getFirstAvailablePosition() != null) return;
        PCStore pc = PlayerExtensionsKt.pc(player);
        if (pc.getFirstAvailablePosition() != null) return;
        int backupPokemon = pc.getBackupStore().getPokemon().size();
        pc.resize(pc.getBoxes().size() + 1 + backupPokemon / ConstantsKt.POKEMON_PER_BOX, true, pokemon -> Unit.INSTANCE);
        pc.sendTo(player);
        RaidDenPlus.LOGGER.info("{}'s party and PC were full: their PC has {} boxes now, for the Pokémon they caught",
                player.getName().getString(), pc.getBoxes().size());
    }

    static void tickThrowWait(ServerPlayer player, SvRaidWin.Win win) {
        long waited = SvRaidWin.tick - win.catchStartedAt;
        if (waited <= 0 || waited % 20 != 0) return;
        if (CarriedBalls.any(player) && (isHoldingBall(player) || waited < CATCH_IDLE_TICKS) && waited < MAX_THROW_WAIT_TICKS) return;
        win.stage = SvRaidWin.Stage.ASK;
        win.askAgainAt = SvRaidWin.tick + ASK_AGAIN_TICKS;
        PacketDistributor.sendToPlayer(player, new SvRaidWin.CatchPacket(false));
    }

    static void throwBallForPlayer(ServerPlayer player, SvRaidWin.Win win) {
        if (win.copy == null || !findBalls(player).isEmpty()) return;

        player.lookAt(EntityAnchorArgument.Anchor.EYES, win.copy.position().add(0, win.copy.getBbHeight() * 0.5, 0));
        boolean hasInfiniteBalls = player.hasInfiniteMaterials();
        ItemStack ball = CarriedBalls.take(player, hasInfiniteBalls);
        if (!ball.isEmpty()) {
            // They hold the ball during the throw and get their own item back after
            Inventory inventory = player.getInventory();
            int slot = inventory.selected;
            ItemStack heldItem = inventory.items.get(slot);
            inventory.items.set(slot, ball);
            try {
                player.gameMode.useItem(player, player.serverLevel(), ball, InteractionHand.MAIN_HAND);
                player.swing(InteractionHand.MAIN_HAND, true);
            } finally {
                ItemStack leftover = inventory.items.get(slot);
                inventory.items.set(slot, heldItem);
                if (!hasInfiniteBalls) KeptItems.give(player, leftover);
                player.inventoryMenu.sendAllDataToRemote();
            }
        }

        if (findBalls(player).isEmpty()) {
            player.displayClientMessage(Component.translatable("cobblemon.battle.throw_pokeball_prompt"), true);
        }
    }

    private static boolean isHoldingBall(ServerPlayer player) {
        return CarriedBalls.isBall(player.getMainHandItem()) || CarriedBalls.isBall(player.getOffhandItem());
    }
}

package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class BossActsClient {
    interface View {
        void handle(MegaFightNet.Fx fx);

        void clear();

        default @Nullable Vec3 getFocus() { return null; }
        default boolean keepsCameraStill() { return false; }
        default boolean hidesBoss() { return false; }
    }

    private static final Map<Integer, View> VIEWS_BY_MOVE_NUMBER = new HashMap<>();

    private BossActsClient() {}

    static void register() {
        ActsGuardClient.register();
        ActsLeapClient.register();
        ActsShotClient.register();
        ActsAreaClient.register();
        ActsMindClient.register();
        ActsBeamClient.register();
    }

    static void addView(String move, View view) {
        ZaMoves.Move bossMove = ZaMoves.getForBoss(move);
        ZaMoves.Move specialMove = ZaMoves.getOwnMove(move);
        if (bossMove != null) VIEWS_BY_MOVE_NUMBER.put(bossMove.number, view);
        if (specialMove != null) VIEWS_BY_MOVE_NUMBER.put(specialMove.number, view);
    }

    static void addView(String move, Consumer<MegaFightNet.Fx> handle, Runnable clear) {
        addView(move, new View() {
            @Override public void handle(MegaFightNet.Fx fx) { handle.accept(fx); }
            @Override public void clear() { clear.run(); }
        });
    }

    static void handle(MegaFightNet.Fx fx) {
        View view = VIEWS_BY_MOVE_NUMBER.get(fx.num());
        if (view != null) view.handle(fx);
    }

    static @Nullable Vec3 findFocus() {
        for (View view : VIEWS_BY_MOVE_NUMBER.values()) if (view.getFocus() instanceof Vec3 pos) return pos;
        return null;
    }

    static boolean isCameraStill() { return anyView(View::keepsCameraStill); }
    static boolean isBossHidden() { return anyView(View::hidesBoss); }

    private static boolean anyView(Predicate<View> condition) {
        for (View view : VIEWS_BY_MOVE_NUMBER.values()) if (condition.test(view)) return true;
        return false;
    }

    static void clear() { VIEWS_BY_MOVE_NUMBER.values().forEach(View::clear); }
}

package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Sends the bosses' own acts to the class that draws them. */
final class BossActsClient {
    interface View {
        void handle(MegaFightNet.Fx fx);

        void clear();

        default @Nullable Vec3 focus() {
            return null;
        }

        default boolean still() {
            return false;
        }

        default boolean hides() {
            return false;
        }
    }

    private static final Map<Integer, View> VIEWS = new HashMap<>();

    private BossActsClient() {
    }

    static void register() {
        ActsGuardClient.add();
        ActsLeapClient.add();
        ActsDashClient.add();
        ActsShotClient.add();
        ActsAreaClient.add();
        ActsMindClient.add();
        ActsBeamClient.add();
    }

    static void add(String move, View view) {
        ZaMoves.Move own = ZaMoves.forBoss(move);
        ZaMoves.Move plain = ZaMoves.own(move);
        if (own != null) VIEWS.put(own.num(), view);
        if (plain != null) VIEWS.put(plain.num(), view);
    }

    static void handle(MegaFightNet.Fx fx) {
        View view = VIEWS.get(fx.num());
        if (view != null) view.handle(fx);
    }

    static @Nullable Vec3 focus() {
        for (View v : VIEWS.values()) {
            if (v.focus() instanceof Vec3 at) return at;
        }
        return null;
    }

    static boolean still() {
        for (View v : VIEWS.values()) {
            if (v.still()) return true;
        }
        return false;
    }

    static boolean hidden() {
        for (View v : VIEWS.values()) {
            if (v.hides()) return true;
        }
        return false;
    }

    static void clear() {
        VIEWS.values().forEach(View::clear);
    }
}

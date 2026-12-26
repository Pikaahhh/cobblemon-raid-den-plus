package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.compat.SvRaidHudClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.config.RaidsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Client side of a Mega raid fought as a regular battle. */
public final class MegaDuelClient {
    private static final int LOOK = 40;
    private static int boss = -1;
    private static int people;
    private static int look;
    private static @Nullable Boolean told;

    private MegaDuelClient() {
    }

    static void register() {
        KnockoutFx.register();
        Packets.onClient(MegaDuel.On.TYPE, payload -> {
            boss = payload.boss();
            people = payload.people();
            bar = null;
            if (people > 0) return;
            SvRaidIntroClient.leave();
            if (!payload.won()) MegaFightMusic.stop();
        });
        Packets.onClient(MegaDuel.Bar.TYPE, payload -> bar = payload);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            boss = -1;
            people = 0;
            told = null;
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> MegaDuelClient.tick(Minecraft.getInstance()));
    }

    private static void tick(Minecraft mc) {
        if (mc.getConnection() == null || mc.player == null || told != null && ++look < LOOK) return;
        look = 0;
        RaidsConfig.reread();
        boolean za = RaidsConfig.zaBattleInMegaRaid().on();
        if (told != null && told == za || !PacketsClient.canSend(MegaChoice.Wants.TYPE)) return;
        told = za;
        PacketDistributor.sendToServer(new MegaChoice.Wants(za));
    }

    private static MegaDuel.@Nullable Bar bar;

    public static boolean barShown() {
        return on() && bar != null && CobblemonClient.INSTANCE.getBattle() != null;
    }

    static void bar(GuiGraphics graphics, Minecraft mc) {
        MegaDuel.Bar now = bar;
        RenderSystem.enableBlend();
        int bottom = MegaFightHud.bossBar(graphics, mc, now.name(), now.hp(), 0, 0);
        graphics.setColor(1f, 1f, 1f, 1f);
        SvRaidHudClient.stages(graphics, now.stages(), now.status(), bottom + 2);
        RenderSystem.disableBlend();
    }

    public static boolean on() {
        return people > 0;
    }

    public static int people() {
        return people;
    }

    static boolean isBoss(Entity e) {
        return on() && e.getId() == boss;
    }

    public static @Nullable Vec3 spot() {
        Entity e = on() && Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getEntity(boss) : null;
        return e == null ? null : e.position();
    }

    public static double[] drawn(PokemonEntity e) {
        String look = e.getPokemon().getSpecies().getName() + e.getPokemon().getAspects() + e.getPokemon().getScaleModifier();
        Size s = SIZES.get(e.getId());
        if (s == null || !s.look.equals(look)) {
            if (SIZES.size() > 64) SIZES.clear();
            SIZES.put(e.getId(),
                    s = new Size(look, new double[]{Math.max(0.5, SvRaidIntroClient.drawnHeight(e)), Math.max(0.6, e.getBbWidth())}));
        }
        if (e.tickCount >= s.next) {
            s.next = e.tickCount + 10;
            double[] most = MegaEntranceClient.extents(e, e.yBodyRot);
            if (most != null) {
                s.size[0] = Math.max(s.size[0], Math.ceil(most[3] * 2) / 2);
                s.size[1] = Math.max(s.size[1], Math.ceil(Math.max(most[2], 0.7 * Math.max(most[0], most[1])) * 4) / 2);
            }
        }
        return s.size;
    }

    private static final class Size {
        final String look;
        final double[] size;
        int next;

        Size(String look, double[] size) {
            this.look = look;
            this.size = size;
        }
    }

    private static final Map<Integer, Size> SIZES = new HashMap<>();

    public static boolean keepsTheme() {
        return MegaArena.in(Minecraft.getInstance().level)
                && (RaidMusic.fightPlays(MegaFightMusic.THEME) || RaidMusic.fightPlays(MegaFightMusic.WIN));
    }
}

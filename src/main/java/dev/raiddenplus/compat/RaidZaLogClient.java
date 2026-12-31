package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.megafight.SideLog;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.List;

public final class RaidZaLogClient {
    private static final int NEUTRAL_COLOUR = 0x8A8A9A;
    private static final SideLog LOG = new SideLog(4, 5000, 20, 177, 4, 0.75f, 0.18f);

    private RaidZaLogClient() {}

    public static boolean isActive() {
        return SvRaidDensClient.getDenType() != null && CobblemonClient.INSTANCE.getBattle() != null
                && RaidsConfig.zaBattleLogInMaxAndTeraRaids();
    }

    public static void addMessages(List<? extends Component> messages) {
        if (!isActive()) {
            LOG.clear();
            return;
        }
        for (Component text : messages) {
            boolean isTurnMessage = text.getContents() instanceof TranslatableContents contents
                    && contents.getKey().equals("cobblemon.battle.turn");
            if (!isTurnMessage && !text.getString().isBlank()) addLine(CobblemonClient.INSTANCE.getBattle(), text);
        }
    }

    private static void addLine(ClientBattle battle, Component text) {
        String line = text.getString();
        String species = "";
        String aspects = "";
        int colour = NEUTRAL_COLOUR;
        int firstStart = Integer.MAX_VALUE;
        int longestName = 0;
        for (ClientBattleSide side : battle.getSides()) {
            for (ActiveClientBattlePokemon slot : side.getActiveClientBattlePokemon()) {
                ClientBattlePokemon pokemon = slot.getBattlePokemon();
                String name = pokemon == null ? "" : pokemon.getDisplayName().getString();
                int nameStart = name.isEmpty() ? -1 : line.indexOf(name);
                if (nameStart < 0 || nameStart > firstStart || nameStart == firstStart && name.length() <= longestName) continue;
                firstStart = nameStart;
                longestName = name.length();
                species = pokemon.getSpecies().getResourceIdentifier().toString();
                aspects = String.join(",", pokemon.getState().getCurrentAspects());
                colour = side == battle.getSide2() ? SideLog.BOSS_COLOUR : SideLog.OUR_COLOUR;
            }
        }

        for (SvRaidAllies.Ally ally : SvRaidAlliesClient.getAllies()) {
            int nameStart = ally.species().isEmpty() ? -1 : line.indexOf(ally.name());
            if (nameStart < 0 || nameStart >= firstStart) continue;
            firstStart = nameStart;
            species = ally.species();
            aspects = String.join(",", ally.aspects());
            colour = SideLog.OUR_COLOUR;
        }
        LOG.add(text, species, aspects, colour);
    }

    static void draw(GuiGraphics graphics, float partial) {
        if (isActive()) LOG.draw(graphics, partial, SvRaidBattleLayout.getTileY(0, 4) - 6);
    }
}

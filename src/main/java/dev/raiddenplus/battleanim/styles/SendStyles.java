package dev.raiddenplus.battleanim.styles;

import java.util.Map;

/** The send-out styles by id. Only Overhand is registered, so get returns it for every id. */
public final class SendStyles {
    public static final String OVERHAND = Overhand.ID;
    /** The longest wind-up allowed (seconds to the release): the Pokémon stays hidden that long. */
    public static final double MOST_RELEASE = 1.5;
    private static final Map<String, SendStyle> ALL = Map.of(OVERHAND, new Overhand());

    private SendStyles() {
    }

    /** The style with this id, or Overhand when there is none. */
    public static SendStyle get(String id) {
        SendStyle style = id == null ? null : ALL.get(id);
        return style == null ? ALL.get(OVERHAND) : style;
    }
}

package dev.raiddenplus.battleanim.styles;

import java.util.Map;

/** The send-out styles by id. */
public final class SendStyles {
    public static final String OVERHAND = Overhand.ID;
    public static final double MOST_RELEASE = 1.5;
    private static final Map<String, SendStyle> ALL = Map.of(OVERHAND, new Overhand());

    private SendStyles() {
    }

    public static SendStyle get(String id) {
        SendStyle style = id == null ? null : ALL.get(id);
        return style == null ? ALL.get(OVERHAND) : style;
    }
}

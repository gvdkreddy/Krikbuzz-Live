package com.krikbuzz.scoring;

public enum ExtraType {
    NONE("none"),
    WIDE("wide"),
    NO_BALL("no_ball"),
    BYE("bye"),
    LEG_BYE("leg_bye");

    private final String wire;

    ExtraType(String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static ExtraType fromWire(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        return switch (value.toLowerCase()) {
            case "wide" -> WIDE;
            case "no_ball" -> NO_BALL;
            case "bye" -> BYE;
            case "leg_bye" -> LEG_BYE;
            default -> NONE;
        };
    }

    public boolean isLegalDelivery() {
        return this != WIDE && this != NO_BALL;
    }

    public boolean isBowlerChargedExtra() {
        return this == WIDE || this == NO_BALL;
    }
}

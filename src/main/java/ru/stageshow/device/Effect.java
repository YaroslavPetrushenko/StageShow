package ru.stageshow.device;

public enum Effect {
    STATIC("Static"), PULSE("Pulse"), STROBE("Strobe"), RAINBOW("Rainbow"), SWEEP("Sweep");

    public final String title;

    Effect(String title) { this.title = title; }

    public Effect next() { return values()[(ordinal() + 1) % values().length]; }

    public static Effect byName(String s) {
        for (Effect e : values()) if (e.name().equalsIgnoreCase(s)) return e;
        return null;
    }
}

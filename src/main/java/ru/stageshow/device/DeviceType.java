package ru.stageshow.device;

public enum DeviceType {
    PROJECTOR(1001, "Projector", 0xFFFFFF),
    SPOTLIGHT(1002, "Spotlight", 0xFFFFFF),
    LAMP(1003, "Stage Lamp", 0xFFE2B8),
    SPEAKER(1004, "Speaker", 0xFFFFFF);

    public final int cmd;
    public final String title;
    public final int defaultColor;

    DeviceType(int cmd, String title, int defaultColor) {
        this.cmd = cmd;
        this.title = title;
        this.defaultColor = defaultColor;
    }

    public static DeviceType byName(String s) {
        for (DeviceType t : values()) if (t.name().equalsIgnoreCase(s)) return t;
        return null;
    }
}

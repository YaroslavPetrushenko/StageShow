package ru.stageshow.device;

import java.util.UUID;

public final class Device {
    public final String id;
    public final DeviceType type;
    public String world;
    public int x, y, z;
    public float yaw, pitch;

    public boolean on;
    public int rgb;
    public int brightness = 12;
    public Effect effect = Effect.STATIC;
    public int beam = 18;
    public float volume = 1f; // дальность: радиус = 16 * volume
    public int gain = 100;    // громкость, %
    public String media = "";
    public String mode = "all";
    public String screen = "";
    public boolean loop = true;
    public boolean sound = true;
    public String group = "";
    public java.util.UUID owner;
    public String ownerName = "";

    // рантайм
    public UUID displayId, interactId;
    public int shownRgb = -1;
    public float shownYawOff = Float.NaN;
    public boolean shownOn;
    public String shownLight = "";
    public UUID padId;
    public int padRgb = -1;
    public long trackEndMs, trackStartMs, pausedElapsedMs;
    public boolean paused;
    public ru.stageshow.media.AudioManager.Chain chain;
    public String playingKey;
    public int plIdx;
    public int startToken;

    public Device(String id, DeviceType type) {
        this.id = id;
        this.type = type;
        this.rgb = type.defaultColor;
    }
}

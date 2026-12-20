package ru.stageshow.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import ru.stageshow.StageShow;
import ru.stageshow.device.Device;
import ru.stageshow.device.DeviceType;
import ru.stageshow.device.Palette;
import ru.stageshow.media.MediaLibrary;
import ru.stageshow.screen.Screen;

import java.util.ArrayList;
import java.util.List;

/** Панель управления одним устройством. */
public final class DeviceGui extends Gui {
    private final StageShow pl;
    private final Device d;
    private final Player p;

    public DeviceGui(StageShow pl, Device d, Player p) {
        super(36, pl.tr("gui.device.title", pl.deviceName(d.type), d.id));
        this.pl = pl;
        this.d = d;
        this.p = p;
    }

    private static int step(InventoryClickEvent e, int small, int big) {
        int v = e.isShiftClick() ? big : small;
        return e.isRightClick() ? -v : v;
    }

    private void again() {
        pl.devices().save();
        render();
    }

    @Override
    protected void render() {
        reset(true);
        set(4, pl.items().make(d.type, d.rgb), null);
        boolean proj = d.type == DeviceType.PROJECTOR, spk = d.type == DeviceType.SPEAKER, light = !proj && !spk;

        String onName = proj ? pl.tr(d.on ? "gui.device.stop-show" : "gui.device.start-show")
                : pl.tr(d.on ? "gui.device.turn-off" : "gui.device.turn-on");
        set(10, icon(d.on ? Material.LIME_DYE : Material.GRAY_DYE, onName,
                pl.tr(d.on ? "gui.device.state-on" : "gui.device.state-off")), e -> {
            String err = pl.devices().setOn(d, !d.on);
            if (err != null) pl.msg(p, "&c" + err);
            again();
        });

        if (light) {
            Palette.Pal pal = Palette.ALL.get(Palette.nearest(d.rgb));
            set(11, icon(pal.dye(), pl.tr("gui.device.color", pl.tr("palette." + pal.name())), pl.tr("gui.device.color-hint")), e -> {
                int i = Palette.nearest(d.rgb), n = Palette.ALL.size();
                d.rgb = Palette.ALL.get(((i + (e.isRightClick() ? -1 : 1)) % n + n) % n).rgb();
                again();
            });
            set(12, icon(Material.GLOWSTONE, pl.tr("gui.device.brightness", d.brightness), pl.tr("gui.device.brightness-hint")), e -> {
                d.brightness = Math.max(1, Math.min(15, d.brightness + step(e, 1, 3)));
                again();
            });
            set(13, icon(Material.REDSTONE_TORCH, pl.tr("gui.device.effect", pl.effectName(d.effect)), pl.tr("gui.device.effect-hint")), e -> {
                d.effect = d.effect.next();
                again();
            });
            if (d.type == DeviceType.SPOTLIGHT)
                set(14, icon(Material.SPYGLASS, pl.tr("gui.device.beam", d.beam), pl.tr("gui.device.beam-hint")), e -> {
                    d.beam = Math.max(4, Math.min(48, d.beam + step(e, 2, 8)));
                    again();
                });
        }

        if (spk) {
            set(11, gainIcon(), e -> gainClick(e));
            set(16, rangeIcon(), e -> rangeClick(e));
            set(12, icon(Material.MUSIC_DISC_CAT, pl.tr("gui.device.track", d.media.isEmpty() ? pl.tr("gui.device.all-tracks") : d.media),
                    pl.tr("gui.device.track-hint")), e -> chooseTrack());
            String mode = pl.tr(switch (d.mode) { case "single" -> "gui.device.mode-single"; case "shuffle" -> "gui.device.mode-shuffle"; default -> "gui.device.mode-all"; });
            set(13, icon(Material.REPEATER, pl.tr("gui.device.mode", mode), pl.tr("gui.device.mode-hint")), e -> {
                d.mode = switch (d.mode) { case "all" -> "shuffle"; case "shuffle" -> "single"; default -> "all"; };
                pl.devices().restartMedia(d);
                again();
            });
            if (!d.group.isEmpty())
                set(14, icon(Material.LEAD, pl.tr("gui.device.sync", d.group), pl.tr("gui.device.sync-lore1"), pl.tr("gui.device.sync-lore2")), e -> {
                    pl.devices().leave(d);
                    again();
                });
            if (d.on)
                set(15, icon(Material.CLOCK, pl.tr(d.paused ? "gui.device.resume" : "gui.device.pause"), pl.tr("gui.device.pause-lore")), e -> {
                    pl.devices().togglePause(d);
                    again();
                });
        }

        if (proj) {
            set(11, icon(Material.PAPER, pl.tr("gui.device.video", d.media.isEmpty() ? pl.tr("gui.device.video-first") : d.media),
                    pl.tr("gui.device.video-hint")), e -> chooseVideo());
            set(12, icon(Material.ITEM_FRAME, pl.tr("gui.device.screen", d.screen.isEmpty() ? pl.tr("gui.device.screen-nearest") : d.screen),
                    pl.tr("gui.device.screen-hint")), e -> chooseScreen());
            set(13, icon(Material.COMPARATOR, pl.tr("gui.device.loop", pl.tr(d.loop ? "gui.device.value-yes" : "gui.device.value-no")),
                    pl.tr("gui.device.change-hint")), e -> {
                d.loop = !d.loop;
                again();
            });
            set(14, gainIcon(), e -> gainClick(e));
            set(17, rangeIcon(), e -> rangeClick(e));
            set(15, icon(d.sound ? Material.BELL : Material.BARRIER,
                    pl.tr("gui.device.sound", pl.tr(d.sound ? "gui.device.sound-on" : "gui.device.sound-off")),
                    pl.tr(d.sound ? "gui.device.sound-lore-on" : "gui.device.sound-lore-off")), e -> {
                d.sound = !d.sound;
                pl.devices().applySound(d);
                again();
            });
            Screen cur = pl.screens().get(d.screen);
            if (d.on && cur != null)
                set(16, icon(Material.CLOCK, pl.tr(cur.isPaused() ? "gui.device.resume" : "gui.device.pause"),
                        pl.tr("gui.device.freeze-lore")), e -> {
                    pl.devices().togglePause(d);
                    again();
                });
        }

        if (!light || d.type == DeviceType.SPOTLIGHT) {
            set(19, icon(Material.ARROW, pl.tr("gui.device.rotate-left"), pl.tr("gui.device.rotate-hint")), e -> turn(e.isShiftClick() ? -45 : -15, 0));
            set(20, icon(Material.ARROW, pl.tr("gui.device.rotate-right"), pl.tr("gui.device.rotate-hint")), e -> turn(e.isShiftClick() ? 45 : 15, 0));
            if (!spk) {
                set(21, icon(Material.SPECTRAL_ARROW, pl.tr("gui.device.tilt-up")), e -> turn(0, -10));
                set(22, icon(Material.SPECTRAL_ARROW, pl.tr("gui.device.tilt-down")), e -> turn(0, 10));
            }
        }

        if (pl.ownerOrAdmin(p, d.owner))
            set(31, icon(Material.BARRIER, pl.tr("gui.device.take"), pl.tr("gui.device.take-lore")), e -> {
                pl.devices().remove(d);
                p.getInventory().addItem(pl.items().make(d.type, d.rgb)).values().forEach(i -> p.getWorld().dropItem(p.getLocation(), i));
                p.closeInventory();
            });
        set(35, icon(Material.OAK_DOOR, pl.tr("gui.device.close")), e -> p.closeInventory());
    }

    private org.bukkit.inventory.ItemStack gainIcon() {
        return icon(Material.NOTE_BLOCK, pl.tr("gui.device.gain", d.gain),
                pl.tr("gui.device.gain-lore1"), pl.tr("gui.device.gain-lore2"));
    }

    private void gainClick(InventoryClickEvent e) {
        int[] g = ru.stageshow.media.AudioManager.GAINS;
        int i = 0;
        for (int k = 0; k < g.length; k++) if (g[k] == d.gain) i = k;
        i = Math.max(0, Math.min(g.length - 1, i + (e.isRightClick() ? -1 : 1)));
        d.gain = g[i];
        pl.devices().applyGain(d);
        again();
    }

    private org.bukkit.inventory.ItemStack rangeIcon() {
        return icon(Material.SPYGLASS, pl.tr("gui.device.range", Math.round(16 * d.volume)),
                pl.tr("gui.device.range-lore1"), pl.tr("gui.device.range-lore2"));
    }

    private void rangeClick(InventoryClickEvent e) {
        d.volume = Math.max(1f, Math.min(6f, d.volume + step(e, 1, 2) * 0.5f));
        again();
    }

    private void turn(int yaw, int pitch) {
        d.yaw = (d.yaw + yaw + 360) % 360;
        d.pitch = Math.max(-89, Math.min(89, d.pitch + pitch));
        pl.devices().refreshAim(d);
        again();
    }

    private void back() {
        new DeviceGui(pl, d, p).open(p);
    }

    private void chooseTrack() {
        List<ListGui.Entry> l = new ArrayList<>();
        l.add(new ListGui.Entry(pl.tr("gui.device.all-tracks-entry"), Material.JUKEBOX, pl.tr("gui.device.all-tracks-lore"), () -> {
            d.media = "";
            pl.devices().restartMedia(d);
            back();
        }));
        for (MediaLibrary.Track t : pl.media().tracksFor(p.getName(), p.hasPermission("stageshow.admin")))
            l.add(new ListGui.Entry(t.name(), Material.MUSIC_DISC_13, (int) t.seconds() / 60 + ":" + String.format("%02d", (int) t.seconds() % 60), () -> {
                d.media = t.name();
                pl.devices().restartMedia(d);
                back();
            }));
        new ListGui(pl, p, pl.tr("gui.device.tracks-title"), l, this::back).open(p);
    }

    private void chooseVideo() {
        List<ListGui.Entry> l = new ArrayList<>();
        for (MediaLibrary.Video v : pl.media().videosFor(p.getName(), p.hasPermission("stageshow.admin")))
            l.add(new ListGui.Entry(v.name(), Material.FILLED_MAP, pl.tr("gui.device.video-entry", v.frames() / v.fps(),
                    pl.tr(v.audio() ? "gui.device.video-with-audio" : "gui.device.video-without-audio")), () -> {
                d.media = v.name();
                pl.devices().restartMedia(d);
                back();
            }));
        new ListGui(pl, p, pl.tr("gui.device.videos-title"), l, this::back).open(p);
    }

    private void chooseScreen() {
        List<ListGui.Entry> l = new ArrayList<>();
        for (Screen s : pl.screens().all())
            if (pl.canControl(p, s.owner)) l.add(new ListGui.Entry(s.id, Material.ITEM_FRAME, pl.tr("gui.device.screen-entry", s.w + "x" + s.h), () -> {
                d.screen = s.id;
                pl.devices().restartMedia(d);
                back();
            }));
        new ListGui(pl, p, pl.tr("gui.device.screens-title"), l, this::back).open(p);
    }
}

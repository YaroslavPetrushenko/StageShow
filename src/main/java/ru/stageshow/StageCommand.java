package ru.stageshow;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import ru.stageshow.device.Device;
import ru.stageshow.device.DeviceType;
import ru.stageshow.device.Effect;
import ru.stageshow.device.Palette;
import ru.stageshow.gui.MainGui;
import ru.stageshow.media.AudioManager;
import ru.stageshow.media.MediaLibrary;
import ru.stageshow.screen.Screen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

public final class StageCommand implements TabExecutor {
    private final StageShow pl;

    public StageCommand(StageShow pl) {
        this.pl = pl;
    }

    private boolean admin(CommandSender s) { return s.hasPermission("stageshow.admin"); }

    private boolean mine(CommandSender s, java.util.UUID owner) {
        return !(s instanceof Player p) || pl.ownerOrAdmin(p, owner) || (owner == null && admin(s));
    }

    private boolean canUse(CommandSender s, java.util.UUID owner) {
        return !(s instanceof Player p) || pl.canControl(p, owner);
    }

    private void help(CommandSender s) {
        String text = "\n" + pl.tr("cmd.help");
        if (admin(s)) text += "\n" + pl.tr("cmd.help-admin");
        pl.msg(s, text);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) {
            if (s instanceof Player p) new MainGui(pl, p).open(p);
            else help(s);
            return true;
        }
        switch (a[0].toLowerCase()) {
            case "help" -> help(s);
            case "give" -> { if (need(s, true)) give(s, a); }
            case "ffmpeg" -> {
                if (!need(s, true)) return true;
                if (a.length > 1 && a[1].equalsIgnoreCase("install")) pl.media().installFfmpeg(t -> { pl.getLogger().info(t); pl.msg(s, t); });
                else pl.msgs(s, "cmd.ffmpeg-usage", pl.media().ffmpeg());
            }
            case "reload" -> {
                if (!need(s, true)) return true;
                pl.reloadConfig();
                pl.reloadLang();
                pl.scan();
                pl.packs().rebuildAsync(false);
                pl.packs().syncMediaAsync();
                pl.msgs(s, "cmd.reload");
            }
            case "pack" -> {
                if (a.length > 1 && a[1].equalsIgnoreCase("all")) {
                    if (!need(s, true)) return true;
                    Bukkit.getOnlinePlayers().forEach(pl.packs()::send);
                } else if (s instanceof Player p) pl.packs().send(p);
                pl.msgs(s, "cmd.pack-sent", pl.packs().url());
            }
            case "upload" -> {
                if (!(s instanceof Player p)) { pl.msgs(s, "cmd.player-only"); return true; }
                if (!p.hasPermission("stageshow.upload")) { pl.msgs(p, "cmd.upload-no-permission"); return true; }
                if (a.length > 1) pl.uploads().download(p, a[1]);
                else pl.uploads().sendLink(p);
            }
            case "media" -> media(s);
            case "delete" -> delete(s, a);
            case "screen" -> screen(s, a);
            case "play" -> {
                if (a.length < 3) { pl.msgs(s, "cmd.play-usage"); return true; }
                Screen sc = pl.screens().get(a[1]);
                String viewer = s.getName();
                MediaLibrary.Video v = pl.media().videosFor(viewer, admin(s)).stream().filter(x -> x.name().equals(a[2])).findFirst().orElse(null);
                if (sc == null || v == null) { pl.msgs(s, "cmd.screen-video-not-found"); return true; }
                if (!canUse(s, sc.owner)) { pl.msgs(s, "cmd.foreign-screen"); return true; }
                sc.play(v, a.length > 3 && a[3].equalsIgnoreCase("loop"), 2f, 100, true, null);
                pl.msgs(s, "cmd.play-started", v.name(), sc.id);
            }
            case "stop" -> {
                Screen sc = a.length > 1 ? pl.screens().get(a[1]) : null;
                if (sc == null) { pl.msgs(s, "cmd.stop-usage"); return true; }
                if (!canUse(s, sc.owner)) { pl.msgs(s, "cmd.foreign-screen"); return true; }
                sc.stop();
                pl.devices().all().stream().filter(d -> d.screen.equals(sc.id)).forEach(d -> d.on = false);
                pl.msgs(s, "cmd.stopped");
            }
            case "pause" -> {
                String id = a.length > 1 ? a[1] : "";
                Screen sc = pl.screens().get(id);
                Device dv = pl.devices().get(id);
                if (sc != null) {
                    if (!canUse(s, sc.owner)) { pl.msgs(s, "cmd.foreign-screen"); return true; }
                    if (!sc.isPlaying()) pl.msgs(s, "cmd.screen-not-playing");
                    else if (sc.isPaused()) { sc.resume(); pl.msgs(s, "cmd.resumed"); }
                    else { sc.pause(); pl.msgs(s, "cmd.paused"); }
                } else if (dv != null) {
                    if (!canUse(s, dv.owner)) { pl.msgs(s, "cmd.foreign-device"); return true; }
                    pl.devices().togglePause(dv);
                    pl.msgs(s, "cmd.pause-toggled", dv.id);
                } else pl.msgs(s, "cmd.pause-usage");
            }
            case "volume" -> {
                Device dv = a.length > 1 ? pl.devices().get(a[1]) : null;
                int pct;
                try { pct = Integer.parseInt(a[2]); } catch (Exception e) { pct = -1; }
                if (dv == null || pct < 0) { pl.msgs(s, "cmd.volume-usage"); return true; }
                if (!canUse(s, dv.owner)) { pl.msgs(s, "cmd.foreign-device"); return true; }
                dv.gain = AudioManager.snapGain(pct);
                pl.devices().applyGain(dv);
                pl.msgs(s, "cmd.volume-set", dv.id, dv.gain);
            }
            case "list" -> {
                int n = 0;
                for (Device d : pl.devices().all()) {
                    if (!admin(s) && !mine(s, d.owner)) continue;
                    n++;
                    String owner = d.ownerName.isEmpty() ? "" : pl.tr("cmd.list-owner", d.ownerName);
                    pl.msgs(s, "cmd.list-device", d.id, pl.tr(d.on ? "cmd.state-on" : "cmd.state-off"),
                            d.world, d.x, d.y, d.z, owner);
                }
                if (n == 0) pl.msgs(s, "cmd.devices-none");
            }
            case "remove", "on", "off", "color", "effect" -> device(s, a);
            default -> help(s);
        }
        return true;
    }

    private boolean need(CommandSender s, boolean adminOnly) {
        if (adminOnly && !admin(s)) { pl.msgs(s, "cmd.admin-only"); return false; }
        return true;
    }

    private void media(CommandSender s) {
        boolean adm = admin(s);
        List<MediaLibrary.Track> t = pl.media().tracksFor(s.getName(), adm);
        List<MediaLibrary.Video> v = pl.media().videosFor(s.getName(), adm);
        pl.msgs(s, "cmd.media-music", t.isEmpty() ? "-" : String.join(", ", t.stream().map(x -> label(false, x.name())).toList()));
        pl.msgs(s, "cmd.media-video", v.isEmpty() ? "-" : String.join(", ", v.stream().map(x -> label(true, x.name())).toList()));
        pl.msgs(s, "cmd.media-upload-hint");
    }

    private String label(boolean video, String name) {
        String o = pl.media().ownerOf(video, name);
        return o.isEmpty() ? name : name + " &7(" + o + ")&f";
    }

    private void delete(CommandSender s, String[] a) {
        if (a.length < 2) { pl.msgs(s, "cmd.delete-usage"); return; }
        boolean video = pl.media().video(a[1]) != null;
        if (!video && pl.media().track(a[1]) == null) { pl.msgs(s, "cmd.file-not-found"); return; }
        String owner = pl.media().ownerOf(video, a[1]);
        boolean ownFile = !owner.isEmpty() && owner.equalsIgnoreCase(ru.stageshow.media.UploadManager.safeFolder(s.getName()));
        if (!admin(s) && !ownFile) { pl.msgs(s, "cmd.delete-own-only"); return; }
        String err = pl.media().delete(video, a[1]);
        if (err != null) { pl.msg(s, "&c" + err); return; }
        pl.msgs(s, "cmd.file-deleted");
        pl.scan();
    }

    private void give(CommandSender s, String[] a) {
        boolean wand = a.length > 1 && a[1].equalsIgnoreCase("wand");
        DeviceType t = a.length > 1 ? DeviceType.byName(a[1]) : null;
        if (t == null && !wand) { pl.msgs(s, "cmd.give-types"); return; }
        Player target = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : s instanceof Player p ? p : null;
        if (target == null) { pl.msgs(s, "cmd.player-not-found"); return; }
        int n = 1;
        try { if (a.length > 3) n = Math.max(1, Math.min(64, Integer.parseInt(a[3]))); } catch (NumberFormatException ignored) {}
        for (int i = 0; i < n; i++) target.getInventory().addItem(wand ? pl.items().makeWand() : pl.items().make(t, t.defaultColor)).values()
                .forEach(it -> target.getWorld().dropItem(target.getLocation(), it));
        pl.msgs(s, "cmd.give-done", n, wand ? pl.tr("device.wand") : pl.deviceName(t), target.getName());
    }

    private void screen(CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase() : "";
        switch (sub) {
            case "create" -> {
                if (!(s instanceof Player p) || a.length < 5) { pl.msgs(s, "cmd.screen-create-usage"); return; }
                if (!p.hasPermission("stageshow.screen")) { pl.msgs(p, "cmd.screen-no-permission"); return; }
                try {
                    String err = pl.screens().create(p, a[2], Integer.parseInt(a[3]), Integer.parseInt(a[4]));
                    pl.msg(s, err == null ? pl.tr("cmd.screen-created", a[2]) : "&c" + err);
                } catch (NumberFormatException e) {
                    pl.msgs(s, "cmd.screen-size-numbers");
                }
            }
            case "remove" -> {
                Screen sc = a.length > 2 ? pl.screens().get(a[2]) : null;
                if (sc == null) { pl.msgs(s, "cmd.screen-not-found"); return; }
                if (!mine(s, sc.owner)) { pl.msgs(s, "cmd.foreign-screen"); return; }
                pl.screens().remove(sc.id);
                pl.msgs(s, "cmd.screen-removed");
            }
            case "list" -> {
                int n = 0;
                for (Screen sc : pl.screens().all()) {
                    if (!admin(s) && !mine(s, sc.owner)) continue;
                    n++;
                    pl.msg(s, sc.id + " " + sc.w + "x" + sc.h + " " + sc.world + " " + sc.ax + " " + sc.ay + " " + sc.az
                            + (sc.isPlaying() ? " &a" + sc.videoName() : "") + (sc.ownerName.isEmpty() ? "" : " &7(" + sc.ownerName + ")"));
                }
                if (n == 0) pl.msgs(s, "cmd.screens-none");
            }
            default -> pl.msgs(s, "cmd.screen-usage");
        }
    }

    private void device(CommandSender s, String[] a) {
        Device d = a.length > 1 ? pl.devices().get(a[1]) : null;
        if (d == null) { pl.msgs(s, "cmd.device-need-id"); return; }
        String cmd = a[0].toLowerCase();
        if (cmd.equals("remove") ? !mine(s, d.owner) : !canUse(s, d.owner)) { pl.msgs(s, "cmd.foreign-device"); return; }
        switch (cmd) {
            case "remove" -> { pl.devices().remove(d); pl.msgs(s, "cmd.deleted"); }
            case "on", "off" -> {
                String err = pl.devices().setOn(d, cmd.equals("on"));
                pl.msg(s, err == null ? pl.tr("cmd.done") : "&c" + err);
            }
            case "color" -> {
                Integer rgb = a.length > 2 ? Palette.parse(a[2]) : null;
                if (rgb == null) { pl.msgs(s, "cmd.color-usage"); return; }
                d.rgb = rgb;
                pl.msgs(s, "cmd.color-set");
            }
            case "effect" -> {
                Effect e = a.length > 2 ? Effect.byName(a[2]) : null;
                if (e == null) { pl.msgs(s, "cmd.effect-usage"); return; }
                d.effect = e;
                pl.msgs(s, "cmd.effect-set", pl.effectName(e));
            }
            default -> { }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        boolean adm = admin(s);
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("upload", "media", "delete", "screen", "play", "stop", "pause", "volume", "pack", "list", "remove", "on", "off", "color", "effect", "help"));
            if (adm) out.addAll(List.of("give", "reload", "ffmpeg"));
        } else {
            String k = a[0].toLowerCase();
            if (a.length == 2) {
                switch (k) {
                    case "give" -> { if (adm) { Arrays.stream(DeviceType.values()).forEach(t -> out.add(t.name().toLowerCase())); out.add("wand"); } }
                    case "screen" -> out.addAll(List.of("create", "remove", "list"));
                    case "ffmpeg" -> out.add("install");
                    case "delete" -> { pl.media().tracksFor(s.getName(), adm).forEach(t -> out.add(t.name())); pl.media().videosFor(s.getName(), adm).forEach(v -> out.add(v.name())); }
                    case "play", "stop" -> pl.screens().all().forEach(x -> { if (adm || mine(s, x.owner)) out.add(x.id); });
                    case "volume", "remove", "on", "off", "color", "effect" -> pl.devices().all().forEach(d -> { if (adm || mine(s, d.owner)) out.add(d.id); });
                    case "pause" -> {
                        pl.screens().all().forEach(x -> { if (adm || mine(s, x.owner)) out.add(x.id); });
                        pl.devices().all().forEach(d -> { if (adm || mine(s, d.owner)) out.add(d.id); });
                    }
                    default -> { }
                }
            } else if (a.length == 3) {
                switch (k) {
                    case "play" -> pl.media().videosFor(s.getName(), adm).forEach(v -> out.add(v.name()));
                    case "screen" -> { if (a[1].equalsIgnoreCase("remove")) pl.screens().all().forEach(x -> { if (adm || mine(s, x.owner)) out.add(x.id); }); }
                    case "color" -> Palette.ALL.forEach(p -> out.add(p.name()));
                    case "effect" -> Arrays.stream(Effect.values()).forEach(e -> out.add(e.name().toLowerCase()));
                    case "give" -> { if (adm) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName())); }
                    default -> { }
                }
            } else if (a.length == 4 && k.equals("play")) out.add("loop");
        }
        String last = a[a.length - 1].toLowerCase();
        return Stream.of(out.toArray(new String[0])).filter(x -> x.toLowerCase().startsWith(last)).toList();
    }
}

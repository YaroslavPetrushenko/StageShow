package ru.stageshow.device;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.stageshow.StageShow;
import ru.stageshow.media.MediaLibrary;
import ru.stageshow.screen.Screen;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class DeviceManager {
    private final StageShow pl;
    private final Map<String, Device> map = new LinkedHashMap<>();
    private final File file;
    private final NamespacedKey devKey;
    private final Random rnd = new Random();
    private BukkitTask task;
    private int tick;

    public DeviceManager(StageShow pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "devices.yml");
        devKey = new NamespacedKey(pl, "device");
    }

    public NamespacedKey deviceKey() { return devKey; }

    public Collection<Device> all() { return map.values(); }

    public Device get(String id) { return map.get(id); }

    public Device fromEntity(Entity e) {
        String id = e.getPersistentDataContainer().get(devKey, PersistentDataType.STRING);
        return id == null ? null : map.get(id);
    }

    // ---------- сохранение ----------

    public void load() {
        ConfigurationSection s = YamlConfiguration.loadConfiguration(file).getConfigurationSection("devices");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            DeviceType t = DeviceType.byName(c.getString("type", ""));
            if (t == null) continue;
            Device d = new Device(id, t);
            d.world = c.getString("world");
            d.x = c.getInt("x");
            d.y = c.getInt("y");
            d.z = c.getInt("z");
            d.yaw = (float) c.getDouble("yaw");
            d.pitch = (float) c.getDouble("pitch");
            d.on = c.getBoolean("on") && t != DeviceType.PROJECTOR;
            d.rgb = c.getInt("rgb", t.defaultColor);
            d.brightness = c.getInt("brightness", 12);
            d.effect = Optional.ofNullable(Effect.byName(c.getString("effect", ""))).orElse(Effect.STATIC);
            d.beam = c.getInt("beam", 18);
            d.volume = (float) Math.max(1, c.getDouble("volume", 1));
            d.gain = ru.stageshow.media.AudioManager.snapGain(c.getInt("gain", 100));
            d.media = c.getString("media", "");
            d.mode = c.getString("mode", "all");
            d.screen = c.getString("screen", "");
            d.loop = c.getBoolean("loop", true);
            d.sound = c.getBoolean("sound", true);
            d.group = c.getString("group", "");
            String own = c.getString("owner", "");
            d.owner = own.isEmpty() ? null : UUID.fromString(own);
            d.ownerName = c.getString("ownerName", "");
            map.put(id, d);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Device d : map.values()) {
            String p = "devices." + d.id + ".";
            y.set(p + "type", d.type.name());
            y.set(p + "world", d.world);
            y.set(p + "x", d.x);
            y.set(p + "y", d.y);
            y.set(p + "z", d.z);
            y.set(p + "yaw", d.yaw);
            y.set(p + "pitch", d.pitch);
            y.set(p + "on", d.on);
            y.set(p + "rgb", d.rgb);
            y.set(p + "brightness", d.brightness);
            y.set(p + "effect", d.effect.name());
            y.set(p + "beam", d.beam);
            y.set(p + "volume", d.volume);
            y.set(p + "gain", d.gain);
            y.set(p + "media", d.media);
            y.set(p + "mode", d.mode);
            y.set(p + "screen", d.screen);
            y.set(p + "loop", d.loop);
            y.set(p + "sound", d.sound);
            y.set(p + "group", d.group);
            y.set(p + "owner", d.owner == null ? "" : d.owner.toString());
            y.set(p + "ownerName", d.ownerName);
        }
        try { y.save(file); } catch (IOException e) { pl.getLogger().warning("devices.yml: " + e); }
    }

    // ---------- жизненный цикл ----------

    public void start() {
        for (Device d : map.values()) if (d.on && d.type == DeviceType.SPEAKER && leader(d) == d) speakerNext(d);
        task = Bukkit.getScheduler().runTaskTimer(pl, this::tickAll, 20, 2);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (Device d : map.values()) {
            stopMedia(d);
            removeEntities(d);
        }
        pl.lights().clearAll();
        save();
    }

    public int countOf(UUID owner) {
        int n = 0;
        for (Device d : map.values()) if (owner.equals(d.owner)) n++;
        return n;
    }

    public Device create(DeviceType t, Block target, float yaw, float pitch, org.bukkit.entity.Player owner) {
        int n = 1;
        while (map.containsKey(t.name().toLowerCase() + "-" + n)) n++;
        Device d = new Device(t.name().toLowerCase() + "-" + n, t);
        d.world = target.getWorld().getName();
        d.x = target.getX();
        d.y = target.getY();
        d.z = target.getZ();
        d.yaw = yaw;
        d.pitch = pitch;
        d.on = t == DeviceType.LAMP;
        if (owner != null) { d.owner = owner.getUniqueId(); d.ownerName = owner.getName(); }
        map.put(d.id, d);
        ensure(d);
        save();
        return d;
    }

    public void remove(Device d) {
        if (!d.group.isEmpty()) leave(d);
        stopMedia(d);
        pl.lights().clear(d.id);
        removeEntities(d);
        map.remove(d.id);
        save();
    }

    private void removeEntities(Device d) {
        for (UUID u : new UUID[]{d.displayId, d.interactId}) {
            Entity e = u == null ? null : Bukkit.getEntity(u);
            if (e != null) e.remove();
        }
        d.displayId = d.interactId = null;
        Entity pad = d.padId == null ? null : Bukkit.getEntity(d.padId);
        if (pad != null) pad.remove();
        d.padId = null;
    }

    /** Цветное пятно света на поверхности (hit == null - убрать). */
    private void pad(Device d, World w, Location base, Vector hit, Vector normal, double diameter, int rgb) {
        Entity ex = d.padId == null ? null : Bukkit.getEntity(d.padId);
        ItemDisplay e = ex instanceof ItemDisplay i && i.isValid() ? i : null;
        if (hit == null) {
            if (e != null) e.remove();
            d.padId = null;
            return;
        }
        if (e == null) {
            e = w.spawn(base, ItemDisplay.class, it -> {
                it.setPersistent(false);
                it.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                it.setBrightness(new Display.Brightness(15, 15));
                it.setViewRange(0.8f);
            });
            d.padId = e.getUniqueId();
            d.padRgb = -1;
        }
        if (rgb != d.padRgb) {
            e.setItemStack(pl.items().makeGlow(rgb));
            d.padRgb = rgb;
        }
        Vector n = normal.clone().normalize();
        Vector3f tr = new Vector3f((float) (hit.getX() - base.getX() + n.getX() * 0.03), (float) (hit.getY() - base.getY() + n.getY() * 0.03),
                (float) (hit.getZ() - base.getZ() + n.getZ() * 0.03));
        Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, (float) n.getX(), (float) n.getY(), (float) n.getZ());
        e.setInterpolationDelay(0);
        e.setInterpolationDuration(3);
        e.setTransformation(new Transformation(tr, q, new Vector3f((float) diameter, 1, (float) diameter), new Quaternionf()));
    }

    // ---------- сущности ----------

    private ItemDisplay display(Device d) {
        Entity e = d.displayId == null ? null : Bukkit.getEntity(d.displayId);
        return e instanceof ItemDisplay i && i.isValid() ? i : null;
    }

    private static Transformation transform(float yaw, float pitch) {
        // rotateY(PI) - модель в игре смотрит перёд назад относительно луча, разворачиваем её до наклона и поворота
        Quaternionf q = new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(pitch), 0f).rotateY((float) Math.PI);
        return new Transformation(new Vector3f(), q, new Vector3f(1, 1, 1), new Quaternionf());
    }

    /** Создаёт сущности устройства, если их нет (они не сохраняются в мире). */
    public void ensure(Device d) {
        World w = Bukkit.getWorld(d.world);
        if (w == null || !w.isChunkLoaded(d.x >> 4, d.z >> 4)) return;
        if (display(d) == null) {
            ItemDisplay e = w.spawn(new Location(w, d.x + 0.5, d.y + 0.5, d.z + 0.5), ItemDisplay.class, it -> {
                it.setPersistent(false);
                it.setItemStack(pl.items().make(d.type, d.rgb));
                it.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                it.setTransformation(transform(d.yaw, d.pitch));
                it.getPersistentDataContainer().set(devKey, PersistentDataType.STRING, d.id);
            });
            d.displayId = e.getUniqueId();
            d.shownRgb = d.rgb;
            d.shownYawOff = 0;
            d.shownOn = false;
        }
        Entity i = d.interactId == null ? null : Bukkit.getEntity(d.interactId);
        if (i == null || !i.isValid()) {
            Interaction in = w.spawn(new Location(w, d.x + 0.5, d.y, d.z + 0.5), Interaction.class, it -> {
                it.setPersistent(false);
                it.setInteractionWidth(0.9f);
                it.setInteractionHeight(1.0f);
                it.setResponsive(true);
                it.getPersistentDataContainer().set(devKey, PersistentDataType.STRING, d.id);
            });
            d.interactId = in.getUniqueId();
        }
    }

    /** Применить после смены направления из меню. */
    public void refreshAim(Device d) {
        d.shownYawOff = Float.NaN;
    }

    private void apply(Device d, int rgb, float yawOff, boolean glow) {
        ItemDisplay e = display(d);
        if (e == null) return;
        if (rgb != d.shownRgb) {
            e.setItemStack(pl.items().make(d.type, rgb));
            d.shownRgb = rgb;
        }
        if (Float.isNaN(d.shownYawOff) || Math.abs(yawOff - d.shownYawOff) > 0.01f) {
            e.setInterpolationDelay(0);
            e.setInterpolationDuration(Float.isNaN(d.shownYawOff) ? 0 : 3);
            e.setTransformation(transform(d.yaw + yawOff, d.pitch));
            d.shownYawOff = yawOff;
        }
        if (glow != d.shownOn) {
            e.setBrightness(glow ? new Display.Brightness(15, 15) : null);
            d.shownOn = glow;
        }
    }

    // ---------- управление ----------

    /** Включает или выключает устройство. Возвращает текст ошибки или null. */
    public String setOn(Device d, boolean on) {
        if (d.on == on && d.type != DeviceType.PROJECTOR) return null;
        switch (d.type) {
            case SPEAKER -> {
                List<Device> ms = members(d);
                if (on) {
                    String err = speakerNext(leader(d));
                    if (err != null) return err;
                } else for (Device m : ms) stopMedia(m);
                for (Device m : ms) m.on = on;
                return null;
            }
            case PROJECTOR -> {
                if (on) {
                    String err = startProjector(d);
                    if (err != null) return err;
                } else stopMedia(d);
            }
            default -> { }
        }
        d.on = on;
        return null;
    }

    private String startProjector(Device d) {
        MediaLibrary.Video v = pl.media().video(d.media);
        if (v == null) v = pl.media().videosFor(d.ownerName, d.ownerName.isEmpty()).stream().findFirst().orElse(null);
        if (v == null) return pl.tr("err.no-video");
        World w = Bukkit.getWorld(d.world);
        Screen s = pl.screens().get(d.screen);
        if (s == null && w != null) s = pl.screens().nearest(new Location(w, d.x + 0.5, d.y + 0.5, d.z + 0.5));
        if (s == null) return pl.tr("err.no-screen");
        d.screen = s.id;
        s.play(v, d.loop, d.volume, d.gain, d.sound, () -> d.on = false);
        d.on = true;
        return null;
    }

    /** Остановить воспроизведение (экран/колонку) устройства. */
    public void stopMedia(Device d) {
        if (d.type == DeviceType.PROJECTOR) {
            Screen s = pl.screens().get(d.screen);
            if (s != null && s.isPlaying()) s.stop();
        } else if (d.type == DeviceType.SPEAKER) {
            releaseSound(d);
        }
    }

    /** Если устройство играет - перезапустить с новыми настройками. */
    public void restartMedia(Device d) {
        if (!d.on) return;
        if (d.type == DeviceType.SPEAKER) {
            for (Device m : members(d)) {
                m.media = d.media;
                m.mode = d.mode;
                stopMedia(m);
            }
            Device l = leader(d);
            l.plIdx = -1;
            speakerNext(l);
        } else if (d.type == DeviceType.PROJECTOR) {
            d.on = false;
            stopMedia(d);
            String err = startProjector(d);
            if (err != null) d.on = false;
        }
    }

    private String speakerNext(Device d) {
        List<String> names = pl.media().tracksFor(d.ownerName, d.ownerName.isEmpty()).stream().map(MediaLibrary.Track::name).toList();
        if (names.isEmpty()) return pl.tr("err.no-music");
        String pick;
        switch (d.mode) {
            case "single" -> pick = names.contains(d.media) ? d.media : names.get(0);
            case "shuffle" -> pick = names.get(rnd.nextInt(names.size()));
            default -> {
                int idx = d.playingKey == null && names.contains(d.media) ? names.indexOf(d.media) : (d.plIdx + 1) % names.size();
                d.plIdx = idx;
                pick = names.get(idx);
            }
        }
        World w = Bukkit.getWorld(d.world);
        if (w == null) return pl.tr("err.world-not-found");
        Location at = new Location(w, d.x + 0.5, d.y + 0.5, d.z + 0.5);
        d.trackEndMs = Long.MAX_VALUE; // пока игрокам рядом доставляется звук, смены трека не будет
        int token = ++d.startToken;
        String chosen = pick;
        pl.delivery().whenReady(at, d.volume, "m." + chosen, () -> { if (d.startToken == token) startTrack(d, chosen); });
        return null;
    }

    private void startTrack(Device d, String pick) {
        releaseSound(d);
        d.playingKey = "m." + pick;
        World w = Bukkit.getWorld(d.world);
        if (w == null) return;
        pl.audio().play(new Location(w, d.x + 0.5, d.y + 0.5, d.z + 0.5), d.playingKey, d.volume, d.gain);
        d.trackStartMs = System.currentTimeMillis();
        MediaLibrary.Track tr = pl.media().track(pick);
        d.trackEndMs = d.trackStartMs + (long) ((tr == null ? 180 : tr.seconds()) * 1000) + 400;
        if (!d.group.isEmpty()) // остальные колонки группы стартуют в тот же тик тем же треком
            for (Device m : members(d)) {
                if (m == d) continue;
                releaseSound(m);
                m.playingKey = d.playingKey;
                m.plIdx = d.plIdx;
                m.trackStartMs = d.trackStartMs;
                m.trackEndMs = d.trackEndMs;
                m.media = d.media;
                m.mode = d.mode;
                m.on = true;
                World mw = Bukkit.getWorld(m.world);
                if (mw != null) pl.audio().play(new Location(mw, m.x + 0.5, m.y + 0.5, m.z + 0.5), m.playingKey, m.volume, m.gain);
            }
    }

    /** Остановить звук колонки (в том числе цепочку кусков после паузы). */
    private void releaseSound(Device d) {
        if (d.chain != null) { d.chain.stop(); d.chain = null; }
        else if (d.playingKey != null && !d.paused) pl.audio().stop(d.playingKey);
        d.playingKey = null;
        d.paused = false;
        d.startToken++; // отменяет отложенный старт
    }

    // ---------- пауза ----------

    public void togglePause(Device d) {
        if (d.type == DeviceType.PROJECTOR) {
            Screen s = pl.screens().get(d.screen);
            if (s == null || !s.isPlaying()) return;
            if (s.isPaused()) s.resume(); else s.pause();
            return;
        }
        if (d.type != DeviceType.SPEAKER) return;
        boolean resume = d.paused;
        long now = System.currentTimeMillis();
        for (Device m : members(d)) {
            if (!m.on || m.playingKey == null) continue;
            if (!resume && !m.paused) {
                m.pausedElapsedMs = now - m.trackStartMs;
                if (m.chain != null) { m.chain.stop(); m.chain = null; }
                else pl.audio().stop(m.playingKey);
                m.paused = true;
            } else if (resume && m.paused) {
                resumeSpeaker(m, now);
            }
        }
    }

    private void resumeSpeaker(Device m, long now) {
        m.paused = false;
        World w = Bukkit.getWorld(m.world);
        if (w == null || m.playingKey == null) return;
        String name = m.playingKey.substring(2);
        MediaLibrary.Track tr = pl.media().track(name);
        Location at = new Location(w, m.x + 0.5, m.y + 0.5, m.z + 0.5);
        int chunks = pl.media().chunkCount(false, name);
        if (chunks == 0 || tr == null) { // кусков нет - трек с начала
            pl.audio().play(at, m.playingKey, m.volume, m.gain);
            m.trackStartMs = now;
        } else {
            int k = (int) Math.min(chunks - 1, m.pausedElapsedMs / (MediaLibrary.CHUNK_SECONDS * 1000L));
            m.trackStartMs = now - k * MediaLibrary.CHUNK_SECONDS * 1000L;
            m.chain = pl.audio().chain(at, m.playingKey, k, chunks, m.volume, m.gain);
        }
        if (tr != null) m.trackEndMs = m.trackStartMs + (long) (tr.seconds() * 1000) + 400;
    }

    // ---------- группы синхронизации колонок ----------

    /** Колонки той же группы (или только сама колонка). Первая в списке - ведущая. */
    private List<Device> members(Device d) {
        if (d.group.isEmpty()) return List.of(d);
        List<Device> l = new ArrayList<>();
        for (Device x : map.values()) if (x.type == DeviceType.SPEAKER && x.group.equals(d.group)) l.add(x);
        return l;
    }

    private Device leader(Device d) { return members(d).get(0); }

    /** Объединяет колонки в группу: один трек, старт в один момент, смена треков вместе. Возвращает ошибку или null. */
    public String sync(List<Device> speakers) {
        if (speakers.size() < 2) return pl.tr("err.sync-min");
        int n = 1;
        String g;
        do { g = "sync-" + n++; } while (!groupIsFree(g));
        for (Device m : speakers) {
            if (!m.group.isEmpty()) leave(m);
            stopMedia(m);
            m.group = g;
        }
        Device l = leader(speakers.get(0));
        for (Device m : members(l)) {
            m.media = l.media;
            m.mode = l.mode;
        }
        l.plIdx = -1;
        String err = speakerNext(l);
        if (err != null) {
            for (Device m : members(l)) m.on = false;
            return err;
        }
        for (Device m : members(l)) m.on = true;
        save();
        return null;
    }

    private boolean groupIsFree(String g) {
        for (Device x : map.values()) if (x.group.equals(g)) return false;
        return true;
    }

    public void leave(Device d) {
        List<Device> rest = new ArrayList<>(members(d));
        rest.remove(d);
        stopMedia(d);
        d.on = false;
        d.group = "";
        if (rest.size() == 1) rest.get(0).group = "";
        if (!rest.isEmpty() && rest.get(0).on) restartMedia(rest.get(0));
    }

    /** Применить новую громкость к играющему устройству (с начала текущего 5-секундного куска). */
    public void applyGain(Device d) {
        if (d.type == DeviceType.PROJECTOR) {
            Screen s = pl.screens().get(d.screen);
            if (s != null && s.isPlaying()) s.setGain(d.gain);
        } else if (d.type == DeviceType.SPEAKER && d.on && !d.paused) {
            togglePause(d); // пауза всей группы
            togglePause(d); // продолжение уже с новой громкостью
        }
    }

    /** Применить включение или выключение звука у проектора. */
    public void applySound(Device d) {
        if (d.type != DeviceType.PROJECTOR || !d.on) return;
        if (!d.sound) {
            Screen s = pl.screens().get(d.screen);
            if (s != null) s.muteAudio();
        } else restartMedia(d);
    }

    // ---------- выбор пультом ----------

    private final Map<UUID, LinkedHashSet<String>> selections = new HashMap<>();

    public Set<String> selection(UUID player) {
        return selections.computeIfAbsent(player, k -> new LinkedHashSet<>());
    }

    private void showSelection() {
        for (var it = selections.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (Bukkit.getPlayer(e.getKey()) == null) { it.remove(); continue; }
            for (String id : e.getValue()) {
                Device d = map.get(id);
                World w = d == null ? null : Bukkit.getWorld(d.world);
                if (w != null) w.spawnParticle(Particle.END_ROD, d.x + 0.5, d.y + 1.3, d.z + 0.5, 3, 0.15, 0.1, 0.15, 0.01);
            }
        }
    }

    // ---------- тик ----------

    private static Vector dir(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vector(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    private void tickAll() {
        tick += 2;
        if (tick % 10 == 0) showSelection();
        for (Device d : map.values()) {
            World w = Bukkit.getWorld(d.world);
            if (w == null || !w.isChunkLoaded(d.x >> 4, d.z >> 4)) continue;
            if (tick % 40 == 0 || display(d) == null) ensure(d);
            try {
                update(d, w);
            } catch (Exception e) {
                pl.getLogger().warning("Device " + d.id + ": " + e);
            }
        }
    }

    private void update(Device d, World w) {
        Location c = new Location(w, d.x + 0.5, d.y + 0.5, d.z + 0.5);
        boolean beams = pl.getConfig().getBoolean("devices.beams", true) && tick % 4 == 0;
        switch (d.type) {
            case LAMP, SPOTLIGHT -> {
                int rgb = d.rgb, level = d.brightness;
                float off = 0;
                boolean vis = d.on;
                if (d.on) switch (d.effect) {
                    case PULSE -> level = Math.max(1, (int) Math.round(d.brightness * (0.3 + 0.7 * (0.5 + 0.5 * Math.sin(tick * 0.14)))));
                    case STROBE -> vis = (tick / 4) % 2 == 0;
                    case RAINBOW -> rgb = java.awt.Color.HSBtoRGB((tick * 0.006f) % 1f, 0.9f, 1f) & 0xFFFFFF;
                    case SWEEP -> off = (float) (35 * Math.sin(tick * 0.07));
                    default -> { }
                }
                apply(d, rgb, d.type == DeviceType.SPOTLIGHT ? off : 0, vis);
                Map<LightManager.Pos, Integer> lights = new HashMap<>();
                Vector v = dir(d.yaw + off, d.pitch);
                double dist = 0;
                if (vis && d.type == DeviceType.LAMP) {
                    lights.put(new LightManager.Pos(d.world, d.x, d.y, d.z), level);
                    RayTraceResult fl = w.rayTraceBlocks(c, new Vector(0, -1, 0), 8, FluidCollisionMode.NEVER, true);
                    if (fl != null && fl.getHitBlockFace() != null)
                        pad(d, w, c, fl.getHitPosition(), fl.getHitBlockFace().getDirection(), 2.0 + level * 0.4, rgb);
                    else pad(d, w, c, null, null, 0, rgb);
                } else if (vis) {
                    Location o = c.clone().add(v.clone().multiply(0.7));
                    RayTraceResult r = w.rayTraceBlocks(o, v, d.beam, FluidCollisionMode.NEVER, true);
                    dist = r == null ? d.beam : o.distance(r.getHitPosition().toLocation(w));
                    // слабый свет вдоль луча, чтобы он освещал путь
                    for (double t = 3; t < dist - 0.5; t += 3) {
                        Block b = o.clone().add(v.clone().multiply(t)).getBlock();
                        if (b.getType().isAir()) lights.put(new LightManager.Pos(d.world, b.getX(), b.getY(), b.getZ()), Math.max(3, level / 2));
                    }
                    if (r != null && r.getHitBlock() != null && r.getHitBlockFace() != null) {
                        Block pool = r.getHitBlock().getRelative(r.getHitBlockFace());
                        if (pool.getType().isAir() || pool.getType() == Material.LIGHT)
                            lights.put(new LightManager.Pos(d.world, pool.getX(), pool.getY(), pool.getZ()), level);
                        pad(d, w, c, r.getHitPosition(), r.getHitBlockFace().getDirection(), Math.min(9, 1.2 + dist * 0.32), rgb);
                    } else pad(d, w, c, null, null, 0, rgb);
                } else {
                    pad(d, w, c, null, null, 0, rgb);
                }
                String key = lights.toString();
                if (!key.equals(d.shownLight)) {
                    d.shownLight = key;
                    pl.lights().set(d.id, lights);
                }
                if (beams && vis && d.type == DeviceType.SPOTLIGHT) {
                    Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(rgb), 1.6f);
                    for (double t = 1.2; t < dist; t += 0.9) {
                        Location p = c.clone().add(v.clone().multiply(t));
                        w.spawnParticle(Particle.DUST, p, 1, 0.06, 0.06, 0.06, 0, dust);
                    }
                }
            }
            case PROJECTOR -> {
                apply(d, d.rgb, 0, d.on);
                Screen s = pl.screens().get(d.screen);
                if (beams && d.on && s != null && s.isPlaying() && w.equals(s.world())) {
                    Location t = s.center();
                    Vector v = t.toVector().subtract(c.toVector());
                    double len = v.length();
                    if (len > 1 && len < 40) {
                        v.normalize();
                        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0xDDE8FF), 0.9f);
                        for (double k = 1; k < len - 0.5; k += 0.8)
                            w.spawnParticle(Particle.DUST, c.clone().add(v.clone().multiply(k)), 1, 0.03, 0.03, 0.03, 0, dust);
                    }
                }
            }
            case SPEAKER -> {
                if (d.on && !d.paused) {
                    if (System.currentTimeMillis() >= d.trackEndMs && leader(d) == d) {
                        String err = speakerNext(d);
                        if (err != null) for (Device m : members(d)) m.on = false;
                    }
                    if (tick % 40 == 0 && d.playingKey != null) pl.delivery().push(c, d.volume, d.playingKey);
                    if (tick % 20 == 0) w.spawnParticle(Particle.NOTE, c.clone().add(0, 0.9, 0), 1, 0.3, 0.1, 0.3, 1);
                }
            }
        }
    }

    public static BlockFace[] faces() {
        return new BlockFace[]{BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};
    }
}

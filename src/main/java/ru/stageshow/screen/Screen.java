package ru.stageshow.screen;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import ru.stageshow.StageShow;
import ru.stageshow.media.MediaLibrary;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Экран из w*h карт в светящихся невидимых рамках. */
public final class Screen {
    private static final class Tile extends MapRenderer {
        volatile byte[] data;

        Tile() { super(false); }

        @Override
        @SuppressWarnings("deprecation")
        public void render(MapView map, MapCanvas canvas, Player player) {
            byte[] d = data;
            if (d == null) return;
            for (int y = 0; y < 128; y++)
                for (int x = 0; x < 128; x++) canvas.setPixel(x, y, d[y * 128 + x]);
        }
    }

    public final String id;
    public final String world;
    public final int ax, ay, az, w, h;
    public final BlockFace face;
    public final int[] mapIds;
    public final UUID[] frames;

    private final StageShow pl;
    private final Tile[] tiles;
    private final MapView[] views;
    private byte[][] idle;

    // воспроизведение
    private MediaLibrary.Video video;
    private FrameSource src;
    private boolean playing, loading, loop;
    private long startNanos, loadNanos;
    private int lastIdx;
    private float volume;
    private int gain = 100;
    private boolean sound = true;
    private boolean paused;
    private long pausedElapsed;
    private ru.stageshow.media.AudioManager.Chain chain;
    private String soundKey;
    private Runnable onEnd;
    private boolean ready = true;
    private int playToken;
    public java.util.UUID owner;
    public String ownerName = "";

    public Screen(StageShow pl, String id, String world, int ax, int ay, int az, BlockFace face, int w, int h, int[] mapIds) {
        this.pl = pl;
        this.id = id;
        this.world = world;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
        this.face = face;
        this.w = w;
        this.h = h;
        this.mapIds = mapIds != null ? mapIds : new int[w * h];
        this.frames = new UUID[w * h];
        this.tiles = new Tile[w * h];
        this.views = new MapView[w * h];
    }

    public World world() { return Bukkit.getWorld(world); }

    private int rx() { return face.getModZ(); }

    private int rz() { return -face.getModX(); }

    private Location cell(int c, int rowFromTop) {
        return new Location(world(), ax + rx() * c, ay + (h - 1 - rowFromTop), az + rz() * c);
    }

    public Location center() {
        return new Location(world(), ax + rx() * (w - 1) / 2.0 + 0.5 + face.getModX() * 0.4, ay + (h - 1) / 2.0 + 0.5,
                az + rz() * (w - 1) / 2.0 + 0.5 + face.getModZ() * 0.4);
    }

    public boolean isPlaying() { return playing; }

    public String videoName() { return video == null ? "" : video.name(); }

    /** Создаёт карты (если нет) и привязывает к ним рендереры. */
    @SuppressWarnings("deprecation")
    public void attach() {
        World wd = world();
        if (wd == null) return;
        idle = FrameSource.tiles(Idle.render(w * 128, h * 128), w, h, true);
        for (int i = 0; i < w * h; i++) {
            MapView v = mapIds[i] > 0 ? Bukkit.getMap(mapIds[i]) : null;
            if (v == null) {
                v = Bukkit.createMap(wd);
                mapIds[i] = v.getId();
            }
            for (MapRenderer r : new ArrayList<>(v.getRenderers())) v.removeRenderer(r);
            tiles[i] = new Tile();
            tiles[i].data = idle[i];
            v.addRenderer(tiles[i]);
            v.setTrackingPosition(false);
            views[i] = v;
        }
    }

    /** Респавнит пропавшие рамки (сущности не сохраняются в чанках) в загруженных чанках. */
    public void ensureFrames() {
        World wd = world();
        if (wd == null || views[0] == null) return;
        NamespacedKey key = new NamespacedKey(pl, "screen");
        for (int r = 0; r < h; r++)
            for (int c = 0; c < w; c++) {
                int i = r * w + c;
                Location l = cell(c, r);
                if (!wd.isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
                Entity e = frames[i] == null ? null : Bukkit.getEntity(frames[i]);
                if (e != null && e.isValid()) continue;
                ItemStack map = new ItemStack(Material.FILLED_MAP);
                MapMeta mm = (MapMeta) map.getItemMeta();
                mm.setMapView(views[i]);
                map.setItemMeta(mm);
                try {
                    GlowItemFrame f = wd.spawn(l, GlowItemFrame.class, fr -> {
                        fr.setFacingDirection(face, true);
                        fr.setVisible(false);
                        fr.setFixed(true);
                        fr.setInvulnerable(true);
                        fr.setPersistent(false);
                        fr.setItemDropChance(0f);
                        fr.setItem(map, false);
                        fr.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
                    });
                    frames[i] = f.getUniqueId();
                } catch (Exception ex) {
                    pl.getLogger().warning("Frame of screen " + id + " was not created: " + ex.getMessage());
                }
            }
    }

    public void removeFrames() {
        for (int i = 0; i < frames.length; i++) {
            Entity e = frames[i] == null ? null : Bukkit.getEntity(frames[i]);
            if (e != null) e.remove();
            frames[i] = null;
        }
    }

    private void push(byte[][] t) {
        for (int i = 0; i < tiles.length; i++) tiles[i].data = t[i];
        World wd = world();
        if (wd == null) return;
        double d2 = Math.pow(pl.getConfig().getDouble("screens.view-distance", 48), 2);
        Location c = center();
        for (Player p : wd.getPlayers()) {
            if (p.getLocation().distanceSquared(c) > d2) continue;
            for (MapView v : views) p.sendMap(v);
        }
    }

    public void play(MediaLibrary.Video v, boolean loop, float volume, int gain, boolean sound, Runnable onEnd) {
        stop();
        this.gain = gain;
        this.sound = sound;
        this.video = v;
        this.loop = loop;
        this.volume = volume;
        this.onEnd = onEnd;
        src = new FrameSource(pl.media().framesDir(v.name()), w, h, pl.getConfig().getBoolean("screens.letterbox", true),
                pl.getConfig().getBoolean("screens.dither", true));
        for (int k = 0; k < 12 && k < v.frames(); k++) src.request(k);
        playing = true;
        loading = true;
        loadNanos = System.nanoTime();
        ready = true;
        int tok = ++playToken;
        if (sound && v.audio()) { // ждём, пока игрокам рядом доставится звук видео
            ready = false;
            pl.delivery().whenReady(center(), volume, "v." + v.name(), () -> { if (playToken == tok) ready = true; });
        }
    }

    public float range() { return volume; }

    /** Ключ звука для доставки паков новым зрителям или null. */
    public String deliveryKey() { return playing && sound && video != null && video.audio() ? "v." + video.name() : null; }

    public void stop() {
        playToken++;
        boolean was = playing;
        playing = false;
        paused = false;
        if (chain != null) { chain.stop(); chain = null; }
        loading = false;
        if (soundKey != null) {
            pl.audio().stop(soundKey);
            soundKey = null;
        }
        if (src != null) {
            src.close();
            src = null;
        }
        video = null;
        onEnd = null;
        if (was && idle != null) push(idle);
    }

    private void startAudio() {
        if (!sound || !video.audio()) return;
        soundKey = "v." + video.name();
        pl.audio().play(center(), soundKey, volume, gain);
    }

    public boolean isPaused() { return paused; }

    /** Сменить громкость на лету: пауза и продолжение с начала текущего куска. */
    public void setGain(int g) {
        boolean live = playing && !loading && !paused;
        if (live) pause();
        gain = g;
        if (live) resume();
    }

    /** Стоп-кадр и тишина. Продолжение - с начала текущего 5-секундного куска. */
    public void pause() {
        if (!playing || loading || paused) return;
        paused = true;
        pausedElapsed = System.nanoTime() - startNanos;
        if (soundKey != null) { pl.audio().stop(soundKey); soundKey = null; }
        if (chain != null) { chain.stop(); chain = null; }
    }

    public void resume() {
        if (!paused) return;
        paused = false;
        long now = System.nanoTime();
        long chunkNs = MediaLibrary.CHUNK_SECONDS * 1_000_000_000L;
        int chunks = pl.media().chunkCount(true, video.name());
        long elapsed = pausedElapsed;
        if (sound && video.audio() && chunks > 0) {
            int k = (int) Math.min(chunks - 1, elapsed / chunkNs);
            elapsed = k * chunkNs;
            chain = pl.audio().chain(center(), "v." + video.name(), k, chunks, volume, gain);
        }
        startNanos = now - elapsed;
        lastIdx = -1;
    }

    /** Выключить звук, не останавливая картинку. */
    public void muteAudio() {
        sound = false;
        if (soundKey != null) { pl.audio().stop(soundKey); soundKey = null; }
        if (chain != null) { chain.stop(); chain = null; }
    }

    public void tick() {
        if (!playing || paused) return;
        long now = System.nanoTime();
        if (loading) {
            CompletableFuture<byte[][]> f = src.request(0);
            if (f.isDone() && ready) {
                loading = false;
                startNanos = now;
                lastIdx = -1;
                startAudio();
            } else if (now - loadNanos > 45_000_000_000L) {
                stop();
            }
            return;
        }
        int idx = (int) ((now - startNanos) * video.fps() / 1_000_000_000L);
        if (idx >= video.frames()) {
            if (loop) {
                if (soundKey != null) { pl.audio().stop(soundKey); soundKey = null; }
                if (chain != null) { chain.stop(); chain = null; }
                for (int k = 0; k < 12 && k < video.frames(); k++) src.request(k);
                loading = true;
                loadNanos = now;
            } else {
                Runnable e = onEnd;
                stop();
                if (e != null) e.run();
            }
            return;
        }
        for (int k = 0; k < 12 && idx + k < video.frames(); k++) src.request(idx + k);
        src.evictBefore(idx);
        if (idx == lastIdx) return;
        CompletableFuture<byte[][]> f = src.peek(idx);
        if (f == null || !f.isDone()) return;
        lastIdx = idx;
        byte[][] t = f.getNow(null);
        if (t != null) push(t);
    }

    public void shutdown() {
        stop();
        removeFrames();
    }
}

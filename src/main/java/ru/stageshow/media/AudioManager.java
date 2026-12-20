package ru.stageshow.media;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import ru.stageshow.StageShow;

import java.util.HashMap;
import java.util.Map;

/**
 * Воспроизведение и остановка звуков из ресурспака. key: "m.имя" (музыка) или "v.имя" (звук видео).
 * Громкость - отдельные варианты звука в пакe (q10.m.имя, q25..., q75...), дальность - параметр volume (>1 = радиус 16*volume).
 */
public final class AudioManager {
    public static final int[] GAINS = {10, 25, 50, 75, 100};

    private final StageShow pl;
    private final Map<String, Integer> refs = new HashMap<>();

    public AudioManager(StageShow pl) {
        this.pl = pl;
    }

    public static int snapGain(int pct) {
        int best = GAINS[GAINS.length - 1];
        for (int g : GAINS) if (Math.abs(g - pct) < Math.abs(best - pct)) best = g;
        return best;
    }

    public static String variant(String key, int gain) {
        return gain >= 100 ? key : "q" + gain + "." + key;
    }

    private static String full(String key) { return "stageshow:" + key; }

    public void play(Location at, String key, float range, int gain) {
        refs.merge(key, 1, Integer::sum);
        at.getWorld().playSound(at, full(variant(key, gain)), SoundCategory.RECORDS, Math.max(1f, range), 1f);
    }

    public void stop(String key) {
        if (key == null) return;
        int n = refs.merge(key, -1, Integer::sum);
        if (n > 0) return;
        refs.remove(key);
        for (Player p : Bukkit.getOnlinePlayers())
            for (int g : GAINS) p.stopSound(full(variant(key, g)), SoundCategory.RECORDS);
    }

    /** Звук закончился сам - просто снять учёт, без команды остановки. */
    private void release(String key) {
        if (refs.merge(key, -1, Integer::sum) <= 0) refs.remove(key);
    }

    /** Цепочка 5-секундных кусков (prefix.0, prefix.1, ...) - так можно продолжить звук с середины после паузы. */
    public final class Chain {
        private final Location at;
        private final String prefix;
        private final int total;
        private final float range;
        private final int gain;
        private int idx;
        private String key;
        private BukkitTask task;

        Chain(Location at, String prefix, int from, int total, float range, int gain) {
            this.at = at;
            this.prefix = prefix;
            this.idx = from;
            this.total = total;
            this.range = range;
            this.gain = gain;
            next();
        }

        private void next() {
            if (key != null) release(key);
            key = null;
            task = null;
            if (idx >= total) return;
            key = prefix + "." + idx++;
            play(at, key, range, gain);
            if (idx < total) task = Bukkit.getScheduler().runTaskLater(pl, this::next, MediaLibrary.CHUNK_SECONDS * 20L);
        }

        public void stop() {
            if (task != null) task.cancel();
            task = null;
            if (key != null) AudioManager.this.stop(key);
            key = null;
        }
    }

    public Chain chain(Location at, String prefix, int from, int total, float range, int gain) {
        return new Chain(at, prefix, from, total, range, gain);
    }
}

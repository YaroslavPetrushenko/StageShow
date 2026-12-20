package ru.stageshow.pack;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import ru.stageshow.StageShow;

import java.util.*;

/**
 * Доставка паков отдельных треков и видео только тем игрокам, кто рядом с источником звука, и только один раз.
 * Остальные игроки ничего не перекачивают и ресурсы у них не перезагружаются.
 */
public final class Delivery implements Listener {
    private final StageShow pl;
    private final Map<UUID, Set<UUID>> loaded = new HashMap<>();
    private final Map<UUID, Set<UUID>> pending = new HashMap<>();
    private final Set<UUID> declined = new HashSet<>();

    public Delivery(StageShow pl) {
        this.pl = pl;
    }

    private static boolean isVideo(String key) { return key.startsWith("v."); }

    private static String nameOf(String key) { return key.substring(2); }

    private static UUID idOf(String key) { return PackManager.mediaId(isVideo(key), nameOf(key)); }

    private boolean has(Player p, UUID id) { return loaded.getOrDefault(p.getUniqueId(), Set.of()).contains(id); }

    private boolean isPending(Player p, UUID id) { return pending.getOrDefault(p.getUniqueId(), Set.of()).contains(id); }

    private List<Player> near(Location c, float range) {
        double r = 16 * Math.max(1, range) + 16;
        List<Player> l = new ArrayList<>();
        if (c.getWorld() == null) return l;
        for (Player p : c.getWorld().getPlayers()) if (p.getLocation().distanceSquared(c) <= r * r) l.add(p);
        return l;
    }

    private void request(Player p, String key) {
        UUID id = idOf(key);
        if (has(p, id) || isPending(p, id) || declined.contains(p.getUniqueId())) return;
        if (pl.packs().sendMedia(p, isVideo(key), nameOf(key))) pending.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>()).add(id);
    }

    /** Отправляет пак тем из ближних игроков, у кого его ещё нет (без ожидания). */
    public void push(Location c, float range, String key) {
        if (key == null) return;
        for (Player p : near(c, range)) request(p, key);
    }

    /** Выполняет go, когда у всех ближних игроков пак загружен (или они отказались), максимум через 25 секунд. */
    public void whenReady(Location c, float range, String key, Runnable go) {
        if (key == null || !pl.packs().hasMediaPack(isVideo(key), nameOf(key))) { go.run(); return; }
        UUID id = idOf(key);
        List<Player> wait = new ArrayList<>();
        for (Player p : near(c, range)) {
            if (declined.contains(p.getUniqueId()) || has(p, id)) continue;
            request(p, key);
            wait.add(p);
        }
        if (wait.isEmpty()) { go.run(); return; }
        final int[] left = {25 * 20 / 5};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            boolean done = --left[0] <= 0;
            if (!done) {
                done = true;
                for (Player p : wait) {
                    if (!p.isOnline() || declined.contains(p.getUniqueId()) || has(p, id)) continue;
                    done = false;
                    break;
                }
            }
            if (done) {
                task.cancel();
                go.run();
            }
        }, 5, 5);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        UUID pid = e.getPlayer().getUniqueId(), id = e.getID();
        if (id == null) return;
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                loaded.computeIfAbsent(pid, k -> new HashSet<>()).add(id);
                pending.getOrDefault(pid, new HashSet<>()).remove(id);
            }
            case DECLINED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> {
                pending.getOrDefault(pid, new HashSet<>()).remove(id);
                declined.add(pid);
            }
            default -> { }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        loaded.remove(id);
        pending.remove(id);
        declined.remove(id);
    }
}

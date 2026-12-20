package ru.stageshow.screen;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import ru.stageshow.StageShow;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ScreenManager {
    private final StageShow pl;
    private final Map<String, Screen> screens = new LinkedHashMap<>();
    private final File file;
    private BukkitTask task;
    private int tick;

    public ScreenManager(StageShow pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "screens.yml");
    }

    public Collection<Screen> all() { return screens.values(); }

    public Screen get(String id) { return screens.get(id); }

    public void load() {
        ConfigurationSection s = YamlConfiguration.loadConfiguration(file).getConfigurationSection("screens");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            int[] ids = c.getIntegerList("maps").stream().mapToInt(Integer::intValue).toArray();
            int w = c.getInt("w"), h = c.getInt("h");
            if (ids.length != w * h) ids = null;
            Screen sc = new Screen(pl, id, c.getString("world"), c.getInt("x"), c.getInt("y"), c.getInt("z"),
                    BlockFace.valueOf(c.getString("face", "SOUTH")), w, h, ids);
            String own = c.getString("owner", "");
            if (!own.isEmpty()) sc.owner = java.util.UUID.fromString(own);
            sc.ownerName = c.getString("ownerName", "");
            sc.attach();
            screens.put(id, sc);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Screen s : screens.values()) {
            String p = "screens." + s.id + ".";
            y.set(p + "world", s.world);
            y.set(p + "x", s.ax);
            y.set(p + "y", s.ay);
            y.set(p + "z", s.az);
            y.set(p + "face", s.face.name());
            y.set(p + "w", s.w);
            y.set(p + "h", s.h);
            y.set(p + "owner", s.owner == null ? "" : s.owner.toString());
            y.set(p + "ownerName", s.ownerName);
            y.set(p + "maps", java.util.Arrays.stream(s.mapIds).boxed().toList());
        }
        try { y.save(file); } catch (IOException e) { pl.getLogger().warning("screens.yml: " + e); }
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(pl, () -> {
            tick++;
            for (Screen s : screens.values()) {
                if (tick % 40 == 1) s.ensureFrames();
                s.tick();
                if (tick % 40 == 5) {
                    String k = s.deliveryKey();
                    if (k != null) pl.delivery().push(s.center(), s.range(), k);
                }
            }
        }, 20, 1);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (Screen s : screens.values()) s.shutdown();
        save();
    }

    /** Экран ставится так: курсор на левый нижний блок стены, экран растёт вправо и вверх. Возвращает текст ошибки или null. */
    public String create(Player p, String id, int w, int h) {
        if (screens.containsKey(id)) return pl.tr("err.screen-exists");
        int mw = pl.getConfig().getInt("screens.max-width", 12), mh = pl.getConfig().getInt("screens.max-height", 8);
        if (w < 1 || h < 1 || w > mw || h > mh) return pl.tr("err.screen-size-range", mw, mh);
        if (!p.hasPermission("stageshow.admin")) {
            int pw = pl.getConfig().getInt("limits.screen-max-width", 6), ph = pl.getConfig().getInt("limits.screen-max-height", 4);
            if (w > pw || h > ph) return pl.tr("err.screen-limit-size", pw, ph);
            int own = 0;
            for (Screen x : screens.values()) if (p.getUniqueId().equals(x.owner)) own++;
            if (own >= pl.getConfig().getInt("limits.screens-per-player", 2)) return pl.tr("err.screen-count-limit", pl.getConfig().getInt("limits.screens-per-player", 2));
        }
        RayTraceResult r = p.rayTraceBlocks(8);
        if (r == null || r.getHitBlock() == null) return pl.tr("err.screen-look-wall");
        BlockFace f = r.getHitBlockFace();
        if (f != BlockFace.NORTH && f != BlockFace.SOUTH && f != BlockFace.EAST && f != BlockFace.WEST) return pl.tr("err.screen-vertical-wall");
        Block wall0 = r.getHitBlock();
        int rx = f.getModZ(), rz = -f.getModX();
        for (int c = 0; c < w; c++)
            for (int k = 0; k < h; k++) {
                Block wall = wall0.getRelative(rx * c, k, rz * c);
                if (!wall.getType().isSolid()) return pl.tr("err.screen-solid-wall", c, k);
                if (!wall.getRelative(f).getType().isAir()) return pl.tr("err.screen-blocked", c, k);
            }
        // уважаем защиту территорий (Towny, WorldGuard...): проверяем так, будто игрок ставит блок
        for (int c = 0; c < w; c++)
            for (int k = 0; k < h; k++) {
                Block wall = wall0.getRelative(rx * c, k, rz * c);
                Block spot = wall.getRelative(f);
                org.bukkit.event.block.BlockPlaceEvent ev = new org.bukkit.event.block.BlockPlaceEvent(spot, spot.getState(), wall,
                        p.getInventory().getItemInMainHand(), p, true, org.bukkit.inventory.EquipmentSlot.HAND);
                Bukkit.getPluginManager().callEvent(ev);
                if (ev.isCancelled() || !ev.canBuild()) return pl.tr("err.screen-protected");
            }
        Block a = wall0.getRelative(f);
        Screen s = new Screen(pl, id, a.getWorld().getName(), a.getX(), a.getY(), a.getZ(), f, w, h, null);
        s.owner = p.getUniqueId();
        s.ownerName = p.getName();
        s.attach();
        screens.put(id, s);
        s.ensureFrames();
        save();
        return null;
    }

    public boolean remove(String id) {
        Screen s = screens.remove(id);
        if (s == null) return false;
        s.shutdown();
        save();
        return true;
    }

    public List<String> ids() { return new ArrayList<>(screens.keySet()); }

    public Screen nearest(Location l) {
        Screen best = null;
        double bd = Double.MAX_VALUE;
        for (Screen s : screens.values()) {
            if (s.world() == null || !s.world().equals(l.getWorld())) continue;
            double d = s.center().distanceSquared(l);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }
}

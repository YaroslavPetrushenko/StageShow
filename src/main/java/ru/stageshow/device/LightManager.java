package ru.stageshow.device;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Невидимые блоки света. Позиции запоминаются, чтобы после выключения или падения сервера в мире ничего не осталось. */
public final class LightManager {
    public record Pos(String world, int x, int y, int z) {}

    private final Map<String, Map<Pos, Integer>> byOwner = new HashMap<>();
    private final File file;

    public LightManager(File dataFolder) {
        file = new File(dataFolder, "lights.yml");
    }

    private Block block(Pos p) {
        World w = Bukkit.getWorld(p.world());
        if (w == null || !w.isChunkLoaded(p.x() >> 4, p.z() >> 4)) return null;
        return w.getBlockAt(p.x(), p.y(), p.z());
    }

    private boolean heldByOther(String owner, Pos p) {
        for (var e : byOwner.entrySet()) if (!e.getKey().equals(owner) && e.getValue().containsKey(p)) return true;
        return false;
    }

    public void set(String owner, Map<Pos, Integer> now) {
        Map<Pos, Integer> old = byOwner.getOrDefault(owner, Map.of());
        for (Pos p : old.keySet()) {
            if (now.containsKey(p) || heldByOther(owner, p)) continue;
            Block b = block(p);
            if (b != null && b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
        }
        Map<Pos, Integer> placed = new HashMap<>();
        for (var e : now.entrySet()) {
            Block b = block(e.getKey());
            if (b == null) continue;
            if (b.getType() != Material.AIR && b.getType() != Material.LIGHT) continue;
            Light d = (Light) Material.LIGHT.createBlockData();
            d.setLevel(Math.max(1, Math.min(15, e.getValue())));
            if (!b.getBlockData().equals(d)) b.setBlockData(d, false);
            placed.put(e.getKey(), e.getValue());
        }
        if (placed.isEmpty()) byOwner.remove(owner);
        else byOwner.put(owner, placed);
    }

    public void clear(String owner) {
        set(owner, Map.of());
    }

    public void clearAll() {
        for (String o : new ArrayList<>(byOwner.keySet())) clear(o);
        file.delete();
    }

    public void persist() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> l = new ArrayList<>();
        byOwner.values().forEach(m -> m.keySet().forEach(p -> l.add(p.world() + ";" + p.x() + ";" + p.y() + ";" + p.z())));
        y.set("blocks", l);
        try { y.save(file); } catch (IOException ignored) {}
    }

    public void cleanupStale() {
        if (!file.exists()) return;
        for (String s : YamlConfiguration.loadConfiguration(file).getStringList("blocks")) {
            String[] a = s.split(";");
            World w = Bukkit.getWorld(a[0]);
            if (w == null) continue;
            Block b = w.getBlockAt(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
            if (b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
        }
        file.delete();
    }
}

package ru.stageshow.device;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import ru.stageshow.StageShow;

import java.util.ArrayList;
import java.util.List;

/** Крафты предметов плагина. Отключаются в config.yml: crafting.enabled: false. */
public final class Recipes {
    private final StageShow pl;
    private final List<NamespacedKey> keys = new ArrayList<>();

    public Recipes(StageShow pl) {
        this.pl = pl;
    }

    public List<NamespacedKey> keys() { return keys; }

    public void register() {
        if (!pl.getConfig().getBoolean("crafting.enabled", true)) return;
        Items it = pl.items();
        // I - железо, G - стекло, L - лампа, R - красная пыль, N - нотный блок, E - жемчуг Края, D - алмаз
        add("lamp", it.make(DeviceType.LAMP, DeviceType.LAMP.defaultColor), 2, new String[]{" G ", "GLG", " I "});
        add("spotlight", it.make(DeviceType.SPOTLIGHT, DeviceType.SPOTLIGHT.defaultColor), 1, new String[]{"IGI", "ILI", "RIR"});
        add("projector", it.make(DeviceType.PROJECTOR, DeviceType.PROJECTOR.defaultColor), 1, new String[]{"III", "LGN", "IRI"});
        add("speaker", it.make(DeviceType.SPEAKER, DeviceType.SPEAKER.defaultColor), 1, new String[]{"III", "INI", "IRI"});
        add("wand", it.makeWand(), 1, new String[]{" E ", " D ", " R "});
    }

    private void add(String name, ItemStack result, int amount, String[] shape) {
        NamespacedKey key = new NamespacedKey(pl, name);
        Bukkit.removeRecipe(key);
        result.setAmount(amount);
        ShapedRecipe r = new ShapedRecipe(key, result);
        r.shape(shape);
        for (char c : String.join("", shape).toCharArray()) {
            Material m = switch (c) {
                case 'I' -> Material.IRON_INGOT;
                case 'G' -> Material.GLASS;
                case 'L' -> Material.REDSTONE_LAMP;
                case 'R' -> Material.REDSTONE;
                case 'N' -> Material.NOTE_BLOCK;
                case 'E' -> Material.ENDER_PEARL;
                case 'D' -> Material.DIAMOND;
                default -> null;
            };
            if (m != null) r.setIngredient(c, m);
        }
        try {
            Bukkit.addRecipe(r);
            keys.add(key);
        } catch (Exception e) {
            pl.getLogger().warning("Recipe " + name + " not added: " + e.getMessage());
        }
    }

    public void unregister() {
        for (NamespacedKey k : keys) Bukkit.removeRecipe(k);
        keys.clear();
    }
}

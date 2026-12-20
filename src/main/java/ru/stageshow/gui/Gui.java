package ru.stageshow.gui;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public abstract class Gui implements InventoryHolder {
    protected final Inventory inv;
    private final Map<Integer, Consumer<InventoryClickEvent>> acts = new HashMap<>();

    protected Gui(int size, String title) {
        inv = Bukkit.createInventory(this, size, title);
    }

    @Override
    public Inventory getInventory() { return inv; }

    public void open(Player p) {
        render();
        p.openInventory(inv);
    }

    protected abstract void render();

    protected void reset(boolean border) {
        inv.clear();
        acts.clear();
        if (border) {
            ItemStack pane = icon(Material.GRAY_STAINED_GLASS_PANE, " ");
            for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        }
    }

    protected void set(int slot, ItemStack it, Consumer<InventoryClickEvent> action) {
        inv.setItem(slot, it);
        if (action != null) acts.put(slot, action);
        else acts.remove(slot);
    }

    public void click(InventoryClickEvent e) {
        Consumer<InventoryClickEvent> a = acts.get(e.getSlot());
        if (a != null) a.accept(e);
    }

    public static ItemStack icon(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatColor.RESET.toString() + ChatColor.WHITE + name);
        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(ChatColor.RESET.toString() + ChatColor.GRAY + s);
        if (!l.isEmpty()) meta.setLore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }
}

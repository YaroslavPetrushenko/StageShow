package ru.stageshow.device;

import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import ru.stageshow.StageShow;

import java.util.List;

public final class Items {
    private final NamespacedKey key;
    private final StageShow plugin;

    public Items(StageShow pl) {
        plugin = pl;
        key = new NamespacedKey(pl, "item");
    }

    private static String line(String s, ChatColor c) {
        return ChatColor.RESET.toString() + c + s;
    }

    public ItemStack make(DeviceType t, int rgb) {
        ItemStack it = new ItemStack(Material.LEATHER_HORSE_ARMOR);
        LeatherArmorMeta m = (LeatherArmorMeta) it.getItemMeta();
        m.setColor(Color.fromRGB(rgb));
        m.setCustomModelData(t.cmd);
        m.setDisplayName(line(plugin.deviceName(t), ChatColor.GOLD));
        m.setLore(List.of(line(plugin.tr("item.device.lore1"), ChatColor.GRAY),
                line(plugin.tr("item.device.lore2"), ChatColor.GRAY)));
        m.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        m.getPersistentDataContainer().set(key, PersistentDataType.STRING, t.name());
        it.setItemMeta(m);
        return it;
    }

    /** Мягкое цветное пятно света (плоская модель из пака, красится цветом). */
    public ItemStack makeGlow(int rgb) {
        ItemStack it = new ItemStack(Material.LEATHER_HORSE_ARMOR);
        LeatherArmorMeta m = (LeatherArmorMeta) it.getItemMeta();
        m.setColor(Color.fromRGB(rgb));
        m.setCustomModelData(1005);
        it.setItemMeta(m);
        return it;
    }

    private NamespacedKey wandKey() { return new NamespacedKey(plugin, "wand"); }

    /** Пульт синхронизации колонок. */
    public ItemStack makeWand() {
        ItemStack it = new ItemStack(Material.LEATHER_HORSE_ARMOR);
        LeatherArmorMeta m = (LeatherArmorMeta) it.getItemMeta();
        m.setColor(Color.WHITE);
        m.setCustomModelData(1006);
        m.setDisplayName(line(plugin.tr("device.wand"), ChatColor.AQUA));
        m.setLore(List.of(line(plugin.tr("item.wand.lore1"), ChatColor.GRAY),
                line(plugin.tr("item.wand.lore2"), ChatColor.GRAY),
                line(plugin.tr("item.wand.lore3"), ChatColor.GRAY)));
        m.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        m.getPersistentDataContainer().set(wandKey(), PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    public boolean isWand(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(wandKey(), PersistentDataType.BYTE);
    }

    public DeviceType typeOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String s = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return s == null ? null : DeviceType.byName(s);
    }
}

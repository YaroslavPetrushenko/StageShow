package ru.stageshow;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import ru.stageshow.device.Device;
import ru.stageshow.device.DeviceType;
import ru.stageshow.gui.DeviceGui;
import ru.stageshow.gui.Gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StageListener implements Listener {
    private final StageShow pl;
    private final NamespacedKey screenKey;
    private final Map<UUID, Long> lastHit = new HashMap<>();

    public StageListener(StageShow pl) {
        this.pl = pl;
        screenKey = new NamespacedKey(pl, "screen");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(pl.recipes().keys());
        Bukkit.getScheduler().runTaskLater(pl, () -> pl.packs().send(e.getPlayer()), 30);
    }

    @EventHandler
    public void onPlace(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        ItemStack it = e.getItem();
        DeviceType t = pl.items().typeOf(it);
        if (t == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("stageshow.place")) { pl.msgs(p, "msg.place-no-permission"); return; }
        Block target = e.getClickedBlock().getRelative(e.getBlockFace());
        if (!target.getType().isAir() && target.getType() != Material.LIGHT) { pl.msgs(p, "msg.place-occupied"); return; }
        for (Device d : pl.devices().all())
            if (d.world.equals(target.getWorld().getName()) && d.x == target.getX() && d.y == target.getY() && d.z == target.getZ()) {
                pl.msgs(p, "msg.place-already-device");
                return;
            }
        if (!p.hasPermission("stageshow.admin") && pl.devices().countOf(p.getUniqueId()) >= pl.getConfig().getInt("limits.devices-per-player", 30)) {
            pl.msgs(p, "msg.place-limit", pl.getConfig().getInt("limits.devices-per-player", 30));
            return;
        }
        // уважаем защиту территорий (Towny, WorldGuard...): проверяем так, будто игрок ставит блок
        org.bukkit.event.block.BlockPlaceEvent place = new org.bukkit.event.block.BlockPlaceEvent(target, target.getState(), e.getClickedBlock(), it, p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(place);
        if (place.isCancelled() || !place.canBuild()) { pl.msgs(p, "msg.place-protected"); return; }
        float yaw = Math.round(p.getLocation().getYaw() / 15f) * 15f;
        if (t == DeviceType.SPEAKER) yaw += 180;
        float pitch = t == DeviceType.SPOTLIGHT ? (e.getBlockFace() == BlockFace.DOWN ? 50 : -20) : 0;
        Device d = pl.devices().create(t, target, yaw, pitch, p);
        if (p.getGameMode() != GameMode.CREATIVE) it.setAmount(it.getAmount() - 1);
        pl.msgs(p, "msg.place-placed", pl.deviceName(t), d.id);
    }

    private void trySync(Player p) {
        List<Device> sp = new ArrayList<>();
        for (String id : pl.devices().selection(p.getUniqueId())) {
            Device d = pl.devices().get(id);
            if (d != null && pl.canControl(p, d.owner)) sp.add(d);
        }
        String err = pl.devices().sync(sp);
        if (err != null) { pl.msg(p, "&c" + err); return; }
        pl.devices().selection(p.getUniqueId()).clear();
        pl.msgs(p, "msg.sync-done", sp.size());
    }

    @EventHandler
    public void onWand(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !pl.items().isWand(e.getItem())) return;
        Player p = e.getPlayer();
        Action a = e.getAction();
        if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
            pl.devices().selection(p.getUniqueId()).clear();
            pl.msgs(p, "msg.selection-cleared");
        } else if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            if (!p.hasPermission("stageshow.use")) { pl.msgs(p, "msg.no-permission"); return; }
            if (p.isSneaking()) trySync(p);
            else pl.msgs(p, "msg.wand-hint", pl.devices().selection(p.getUniqueId()).size());
        }
    }

    @EventHandler
    public void onUse(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if (en.getPersistentDataContainer().has(screenKey, PersistentDataType.STRING)) { e.setCancelled(true); return; }
        Device d = pl.devices().fromEntity(en);
        if (d == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!pl.canControl(p, d.owner)) { pl.msgs(p, "msg.device-owner", d.ownerName); return; }
        if (pl.items().isWand(p.getInventory().getItemInMainHand())) {
            if (!p.hasPermission("stageshow.use")) { pl.msgs(p, "msg.no-permission"); return; }
            if (p.isSneaking()) { trySync(p); return; }
            if (d.type != DeviceType.SPEAKER) { pl.msgs(p, "msg.wand-speakers-only"); return; }
            var sel = pl.devices().selection(p.getUniqueId());
            if (!sel.remove(d.id)) sel.add(d.id);
            pl.msgs(p, sel.contains(d.id) ? "msg.wand-selected" : "msg.wand-deselected", d.id, sel.size());
            return;
        }
        if (!p.hasPermission("stageshow.use")) return;
        new DeviceGui(pl, d, p).open(p);
    }

    private void leftClick(Player p, Entity en) {
        Device d = pl.devices().fromEntity(en);
        if (d == null) return;
        long now = System.currentTimeMillis();
        if (now - lastHit.getOrDefault(p.getUniqueId(), 0L) < 250) return;
        lastHit.put(p.getUniqueId(), now);
        if (!p.hasPermission("stageshow.use")) return;
        if (!pl.canControl(p, d.owner)) { pl.msgs(p, "msg.device-owner", d.ownerName); return; }
        if (p.isSneaking() && pl.ownerOrAdmin(p, d.owner)) {
            pl.devices().remove(d);
            p.getInventory().addItem(pl.items().make(d.type, d.rgb));
            pl.msgs(p, "msg.device-picked-up");
            return;
        }
        String err = pl.devices().setOn(d, !d.on);
        if (err != null) pl.msg(p, "&c" + err);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (pl.devices().fromEntity(e.getEntity()) == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) leftClick(p, e.getEntity());
    }

    @EventHandler
    public void onHangingBreak(HangingBreakEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(screenKey, PersistentDataType.STRING)) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui g) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory()) g.click(e);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui) e.setCancelled(true);
    }
}

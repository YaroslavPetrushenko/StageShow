package ru.stageshow;

import org.bukkit.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import ru.stageshow.device.DeviceManager;
import ru.stageshow.device.Items;
import ru.stageshow.device.LightManager;
import ru.stageshow.media.AudioManager;
import ru.stageshow.media.MediaLibrary;
import ru.stageshow.media.UploadManager;
import ru.stageshow.pack.PackManager;
import ru.stageshow.screen.Quantizer;
import ru.stageshow.screen.ScreenManager;

public final class StageShow extends JavaPlugin {
    private Items items;
    private LightManager lights;
    private AudioManager audio;
    private MediaLibrary media;
    private PackManager packs;
    private ScreenManager screens;
    private DeviceManager devices;
    private ru.stageshow.device.Recipes recipes;
    private ru.stageshow.pack.Delivery delivery;
    private ru.stageshow.media.UploadManager uploads;
    private Lang lang;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        lang = new Lang(this);
        System.setProperty("java.awt.headless", "true");

        items = new Items(this);
        lights = new LightManager(getDataFolder());
        lights.cleanupStale();
        audio = new AudioManager(this);
        media = new MediaLibrary(this);
        packs = new PackManager(this);
        delivery = new ru.stageshow.pack.Delivery(this);
        uploads = new ru.stageshow.media.UploadManager(this);
        Quantizer.init();

        screens = new ScreenManager(this);
        screens.load();
        devices = new DeviceManager(this);
        devices.load();

        recipes = new ru.stageshow.device.Recipes(this);
        recipes.register();
        packs.startServer();
        packs.rebuildAsync(false);
        packs.syncMediaAsync();
        getServer().getPluginManager().registerEvents(delivery, this);
        screens.start();
        devices.start();

        getServer().getPluginManager().registerEvents(new StageListener(this), this);
        PluginCommand c = getCommand("stage");
        if (c != null) {
            StageCommand sc = new StageCommand(this);
            c.setExecutor(sc);
            c.setTabCompleter(sc);
        }

        long period = Math.max(2, getConfig().getInt("media.scan-seconds", 10)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, this::scan, 60, period);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            lights.persist();
            devices.save();
        }, 600, 600);
        getLogger().info("StageShow enabled. Media folder: " + getDataFolder().toPath().resolve("media"));
    }

    /** Проверка папки media; при новых файлах пересобирает пак и рассылает игрокам. */
    public void scan() {
        media.scanAsync(() -> {
            packs.syncMediaAsync();
            for (String[] r : media.drainReady()) {
                boolean fail = r[2].equals("fail");
                String text = fail ? tr("msg.media-failed", r[1])
                        : tr("msg.media-ready", r[1], tr("msg.media-type-" + r[2]));
                boolean told = false;
                for (var p : Bukkit.getOnlinePlayers())
                    if (!r[0].isEmpty() && UploadManager.safeFolder(p.getName()).equals(r[0])) { msg(p, text); told = true; }
                if (!told) for (var p : Bukkit.getOnlinePlayers()) if (p.hasPermission("stageshow.admin")) msg(p, text);
            }
        });
    }

    @Override
    public void onDisable() {
        if (recipes != null) recipes.unregister();
        if (devices != null) devices.shutdown();
        if (screens != null) screens.shutdown();
        if (lights != null) lights.clearAll();
        if (packs != null) packs.stopServer();
        Bukkit.getScheduler().cancelTasks(this);
    }

    public void msg(CommandSender to, String text) {
        to.sendMessage(ChatColor.translateAlternateColorCodes('&', "&6[Stage] &f" + text));
    }

    public String tr(String key, Object... args) { return lang.t(key, args); }

    public String deviceName(ru.stageshow.device.DeviceType t) {
        return tr("device." + t.name().toLowerCase(java.util.Locale.ROOT));
    }

    public String effectName(ru.stageshow.device.Effect e) {
        return tr("effect." + e.name().toLowerCase(java.util.Locale.ROOT));
    }

    public void msgs(CommandSender to, String key, Object... args) {
        msg(to, tr(key, args));
    }

    public void reloadLang() { lang.reload(); }

    public ru.stageshow.device.Recipes recipes() { return recipes; }
    public Items items() { return items; }
    public ru.stageshow.pack.Delivery delivery() { return delivery; }
    public ru.stageshow.media.UploadManager uploads() { return uploads; }

    /** Админ или владелец (устройства без владельца и режим public-control доступны всем). */
    public boolean canControl(org.bukkit.entity.Player p, java.util.UUID owner) {
        return p.hasPermission("stageshow.admin") || owner == null || owner.equals(p.getUniqueId()) || getConfig().getBoolean("devices.public-control", false);
    }

    /** Только админ или владелец (для забрать/удалить). */
    public boolean ownerOrAdmin(org.bukkit.entity.Player p, java.util.UUID owner) {
        return p.hasPermission("stageshow.admin") || (owner != null && owner.equals(p.getUniqueId()));
    }
    public LightManager lights() { return lights; }
    public AudioManager audio() { return audio; }
    public MediaLibrary media() { return media; }
    public PackManager packs() { return packs; }
    public ScreenManager screens() { return screens; }
    public DeviceManager devices() { return devices; }
}

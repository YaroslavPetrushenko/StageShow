package ru.stageshow.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.stageshow.StageShow;
import ru.stageshow.device.DeviceType;

/** Главное меню /stage: выдать устройства, состояние библиотеки. */
public final class MainGui extends Gui {
    private final StageShow pl;
    private final Player p;

    public MainGui(StageShow pl, Player p) {
        super(27, "StageShow");
        this.pl = pl;
        this.p = p;
    }

    @Override
    protected void render() {
        reset(true);
        boolean adm = p.hasPermission("stageshow.admin");
        DeviceType[] ts = {DeviceType.SPOTLIGHT, DeviceType.LAMP, DeviceType.PROJECTOR, DeviceType.SPEAKER};
        for (int i = 0; adm && i < ts.length; i++) {
            DeviceType t = ts[i];
            set(10 + i, pl.items().make(t, t.defaultColor), e -> {
                if (!p.hasPermission("stageshow.place")) { pl.msgs(p, "msg.no-permission"); return; }
                p.getInventory().addItem(pl.items().make(t, t.defaultColor));
            });
        }
        if (adm) set(14, pl.items().makeWand(), e -> {
            if (!p.hasPermission("stageshow.place")) { pl.msgs(p, "msg.no-permission"); return; }
            p.getInventory().addItem(pl.items().makeWand());
        });
        set(15, icon(Material.BOOK, pl.tr("gui.main.library"),
                pl.tr("gui.main.music-count", pl.media().tracks().size()),
                pl.tr("gui.main.video-count", pl.media().videos().size()),
                pl.tr("gui.main.screen-count", pl.screens().all().size()),
                pl.tr("gui.main.upload-hint")), null);
        set(20, icon(Material.WRITABLE_BOOK, pl.tr("gui.main.upload"), pl.tr("gui.main.upload-lore")), e -> {
            p.closeInventory();
            pl.uploads().sendLink(p);
        });
        set(16, icon(Material.ENDER_EYE, pl.tr("gui.main.resend-pack")), e -> pl.packs().send(p));
        set(22, icon(Material.OAK_DOOR, pl.tr("gui.main.close")), e -> p.closeInventory());
    }
}

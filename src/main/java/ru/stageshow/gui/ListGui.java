package ru.stageshow.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import ru.stageshow.StageShow;

import java.util.List;

/** Постраничный выбор из списка (треки, видео, экраны). */
public final class ListGui extends Gui {
    public record Entry(String name, Material icon, String lore, Runnable pick) {}

    private final StageShow pl;
    private final Player player;
    private final List<Entry> entries;
    private final Runnable back;
    private int page;

    public ListGui(StageShow pl, Player player, String title, List<Entry> entries, Runnable back) {
        super(54, title);
        this.pl = pl;
        this.player = player;
        this.entries = entries;
        this.back = back;
    }

    @Override
    protected void render() {
        reset(false);
        int from = page * 45;
        for (int i = 0; i < 45 && from + i < entries.size(); i++) {
            Entry e = entries.get(from + i);
            set(i, icon(e.icon(), e.name(), e.lore() == null ? new String[0] : new String[]{e.lore()}), ev -> e.pick().run());
        }
        if (entries.isEmpty()) set(22, icon(Material.BARRIER, pl.tr("gui.list.empty"), pl.tr("gui.list.empty-lore")), null);
        if (page > 0) set(45, icon(Material.ARROW, pl.tr("gui.list.prev")), ev -> { page--; render(); });
        if (from + 45 < entries.size()) set(53, icon(Material.ARROW, pl.tr("gui.list.next")), ev -> { page++; render(); });
        set(49, icon(Material.OAK_DOOR, pl.tr("gui.list.back")), ev -> back.run());
    }
}

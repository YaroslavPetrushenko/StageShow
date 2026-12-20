package ru.stageshow.device;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Palette {
    public record Pal(String name, int rgb, Material dye) {}

    public static final List<Pal> ALL = List.of(
            new Pal("white", 0xFFFFFF, Material.WHITE_DYE),
            new Pal("warm_white", 0xFFE2B8, Material.BONE_MEAL),
            new Pal("cool_white", 0xC8E1FF, Material.LIGHT_GRAY_DYE),
            new Pal("red", 0xF02020, Material.RED_DYE),
            new Pal("orange", 0xFF6A00, Material.ORANGE_DYE),
            new Pal("amber", 0xFFA726, Material.BROWN_DYE),
            new Pal("yellow", 0xFFE600, Material.YELLOW_DYE),
            new Pal("lime", 0x7CFF2A, Material.LIME_DYE),
            new Pal("green", 0x18C83C, Material.GREEN_DYE),
            new Pal("cyan", 0x18E6D2, Material.CYAN_DYE),
            new Pal("light_blue", 0x4FA8FF, Material.LIGHT_BLUE_DYE),
            new Pal("blue", 0x2840FF, Material.BLUE_DYE),
            new Pal("purple", 0xA03CFF, Material.PURPLE_DYE),
            new Pal("magenta", 0xFF3CE6, Material.MAGENTA_DYE),
            new Pal("pink", 0xFF78BE, Material.PINK_DYE),
            new Pal("mint", 0x7DFFC8, Material.GLOW_INK_SAC));

    /** Старые русские названия из команд (поддерживаются в любом языке). */
    private static final Map<String, String> LEGACY = Map.ofEntries(
            Map.entry("белый", "white"),
            Map.entry("тёплый белый", "warm_white"),
            Map.entry("теплый белый", "warm_white"),
            Map.entry("холодный белый", "cool_white"),
            Map.entry("красный", "red"),
            Map.entry("оранжевый", "orange"),
            Map.entry("янтарь", "amber"),
            Map.entry("жёлтый", "yellow"),
            Map.entry("желтый", "yellow"),
            Map.entry("лайм", "lime"),
            Map.entry("зелёный", "green"),
            Map.entry("зеленый", "green"),
            Map.entry("бирюзовый", "cyan"),
            Map.entry("голубой", "light_blue"),
            Map.entry("синий", "blue"),
            Map.entry("фиолетовый", "purple"),
            Map.entry("маджента", "magenta"),
            Map.entry("розовый", "pink"),
            Map.entry("мята", "mint"));

    public static int nearest(int rgb) {
        int best = 0;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < ALL.size(); i++) {
            int c = ALL.get(i).rgb();
            long dr = ((rgb >> 16) & 255) - ((c >> 16) & 255), dg = ((rgb >> 8) & 255) - ((c >> 8) & 255), db = (rgb & 255) - (c & 255);
            long d = dr * dr + dg * dg + db * db;
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    public static Integer parse(String s) {
        String n = s.trim().toLowerCase(Locale.ROOT);
        String legacy = LEGACY.get(n.replace('_', ' '));
        if (legacy != null) n = legacy;
        for (Pal p : ALL) if (p.name().equalsIgnoreCase(n) || p.name().replace('_', ' ').equalsIgnoreCase(n.replace('_', ' '))) return p.rgb();
        try {
            return Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Palette() {}
}

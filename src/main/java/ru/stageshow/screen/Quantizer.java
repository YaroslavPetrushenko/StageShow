package ru.stageshow.screen;

import org.bukkit.map.MapPalette;

import java.awt.*;
import java.awt.image.BufferedImage;

/** RGB -> цвет карты через таблицу 32x32x32 + упорядоченный дизеринг. */
public final class Quantizer {
    private static volatile byte[] lut;
    private static final int[][] BAYER = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};

    @SuppressWarnings("deprecation")
    public static void init() {
        byte[] t = new byte[32768];
        for (int r = 0; r < 32; r++)
            for (int g = 0; g < 32; g++)
                for (int b = 0; b < 32; b++)
                    t[r << 10 | g << 5 | b] = MapPalette.matchColor(new Color(r * 8 + 4, g * 8 + 4, b * 8 + 4));
        lut = t;
    }

    public static byte[] quantize(BufferedImage img, boolean dither) {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);
        byte[] t = lut, out = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = px[y * w + x];
                int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                if (dither) {
                    int o = (int) ((BAYER[y & 3][x & 3] - 7.5) * 1.5);
                    r = Math.max(0, Math.min(255, r + o));
                    g = Math.max(0, Math.min(255, g + o));
                    b = Math.max(0, Math.min(255, b + o));
                }
                out[y * w + x] = t[(r >> 3) << 10 | (g >> 3) << 5 | (b >> 3)];
            }
        return out;
    }

    private Quantizer() {}
}

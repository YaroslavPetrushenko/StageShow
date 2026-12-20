package ru.stageshow.pack;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Процедурные текстуры 32x32: матовый металл, линза, динамик, лампа. Серые "lens"/"bulb" красятся цветом устройства. */
final class Textures {
    private static final int S = 32;

    static Map<String, BufferedImage> all() {
        Map<String, BufferedImage> m = new LinkedHashMap<>();
        m.put("body", body());
        m.put("accent", accent());
        m.put("vent", vent());
        m.put("cabinet", cabinet());
        m.put("grille", grille());
        m.put("lens", lens());
        m.put("cone", cone());
        m.put("bulb", bulb());
        m.put("led", led());
        m.put("glow", glow());
        return m;
    }

    private static int c(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

    private static int rgb(double r, double g, double b) { return 0xFF000000 | c(r) << 16 | c(g) << 8 | c(b); }

    private static BufferedImage img() { return new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB); }

    /** Рамка: светлая сверху-слева, тёмная снизу-справа. */
    private static double bevel(int x, int y) {
        if (x == 0 || y == 0) return 22;
        if (x == S - 1 || y == S - 1) return -20;
        if (x == 1 || y == 1) return 8;
        if (x == S - 2 || y == S - 2) return -9;
        return 0;
    }

    private static BufferedImage body() {
        BufferedImage im = img();
        Random r = new Random(11);
        double[] col = new double[S];
        for (int i = 0; i < S; i++) col[i] = r.nextGaussian() * 2.2;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double v = 46 + col[x] + r.nextGaussian() * 1.6 + (S - y) * 0.12 + bevel(x, y);
                if (y == 16) v -= 16;
                if (y == 17) v += 7;
                im.setRGB(x, y, rgb(v * 0.94, v * 0.98, v * 1.1));
            }
        int[][] rv = {{4, 4}, {26, 4}, {4, 26}, {26, 26}};
        for (int[] p : rv) {
            im.setRGB(p[0] + 1, p[1] + 1, rgb(12, 12, 15));
            im.setRGB(p[0], p[1], rgb(120, 126, 138));
            im.setRGB(p[0] + 1, p[1], rgb(88, 92, 102));
            im.setRGB(p[0], p[1] + 1, rgb(88, 92, 102));
        }
        return im;
    }

    private static BufferedImage accent() {
        BufferedImage im = img();
        Random r = new Random(23);
        double[] row = new double[S];
        for (int i = 0; i < S; i++) row[i] = r.nextGaussian() * 4;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double v = 168 + row[y] + r.nextGaussian() * 2 + 14 * Math.sin(x * 0.2) + bevel(x, y) * 1.4;
                im.setRGB(x, y, rgb(v * 0.97, v, v * 1.05));
            }
        return im;
    }

    private static BufferedImage vent() {
        BufferedImage im = img();
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                boolean inside = x >= 3 && x < S - 3 && y >= 3 && y < S - 3;
                double v = 40 + bevel(x, y);
                if (inside) {
                    int k = y % 4;
                    v = k < 2 ? 7 + k * 5 : 58 + (k - 2) * 10;
                    if (x < 5 || x > S - 6) v += 14;
                }
                im.setRGB(x, y, rgb(v, v, v * 1.08));
            }
        return im;
    }

    private static BufferedImage cabinet() {
        BufferedImage im = img();
        Random r = new Random(5);
        double[][] n = new double[S / 2][S / 2];
        for (double[] a : n) for (int i = 0; i < a.length; i++) a[i] = r.nextGaussian() * 3;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double v = 27 + n[y / 2][x / 2] + r.nextGaussian() * 1.2 + bevel(x, y) * 0.5;
                im.setRGB(x, y, rgb(v, v, v * 1.15));
            }
        return im;
    }

    private static BufferedImage grille() {
        BufferedImage im = img();
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double dx = (x % 4) - 1.5, dy = (y % 4) - 1.5, d = Math.hypot(dx, dy);
                double v;
                if (d < 1.15) v = 6;
                else v = 62 + 18 * Math.cos(Math.atan2(dy, dx) - 0.8) - d * 4;
                im.setRGB(x, y, rgb(v, v * 1.02, v * 1.1));
            }
        return im;
    }

    /** Серая линза с кольцами Френеля, бликом и тёмной оправой. Окрашивается цветом устройства. */
    private static BufferedImage lens() {
        BufferedImage im = img();
        double h = S / 2.0 - 0.5;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double dx = (x - h) / h, dy = (y - h) / h, r = Math.hypot(dx, dy), v;
                if (r > 0.98) v = 18;
                else if (r > 0.86) v = 42 + 22 * (1 - (r - 0.86) / 0.12);
                else if (r > 0.80) v = 24;
                else {
                    v = 255 - 105 * Math.pow(r / 0.8, 1.6);
                    v -= 18 * Math.abs(Math.sin(r * 22)) * r;
                    double hl = Math.hypot(dx + 0.34, dy + 0.38);
                    if (hl < 0.34) v = Math.max(v, 255 - hl * 180);
                    if (r < 0.2) v = 255;
                }
                int g = c(v);
                im.setRGB(x, y, 0xFF000000 | g << 16 | g << 8 | g);
            }
        return im;
    }

    private static BufferedImage cone() {
        BufferedImage im = img();
        double h = S / 2.0 - 0.5;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double dx = (x - h) / h, dy = (y - h) / h, r = Math.hypot(dx, dy), v;
                if (r > 1.0) { im.setRGB(x, y, 0); continue; }
                if (r > 0.86) v = 20 + 26 * Math.max(0, -dx - dy) * 0.9 + 8;
                else if (r > 0.62) v = 50 + 10 * Math.sin(r * 70) + 26 * (0.86 - r) / 0.24;
                else if (r > 0.34) v = 36 + 8 * Math.sin(r * 55) + 18 * (0.62 - r);
                else if (r > 0.28) v = 12;
                else {
                    double hl = Math.hypot(dx + 0.12, dy + 0.14);
                    v = 34 + 70 * Math.max(0, 1 - hl / 0.26) + 14 * (1 - r / 0.28);
                }
                im.setRGB(x, y, rgb(v, v * 1.01, v * 1.08));
            }
        return im;
    }

    /** Серый светящийся шар для окраски. */
    private static BufferedImage bulb() {
        BufferedImage im = img();
        double h = S / 2.0 - 0.5;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double dx = (x - h) / h, dy = (y - h) / h, r = Math.min(1, Math.hypot(dx, dy));
                double v = 255 - 85 * Math.pow(r, 2.2);
                double hl = Math.hypot(dx + 0.4, dy + 0.45);
                if (hl < 0.22) v = 255;
                if (Math.abs(dx) < 0.045 && Math.abs(dy) < 0.55) v = Math.min(255, v + 18);
                int g = c(v);
                im.setRGB(x, y, 0xFF000000 | g << 16 | g << 8 | g);
            }
        return im;
    }

    private static BufferedImage led() {
        BufferedImage im = img();
        double h = S / 2.0 - 0.5;
        for (int y = 0; y < S; y++)
            for (int x = 0; x < S; x++) {
                double r = Math.min(1, Math.hypot((x - h) / h, (y - h) / h));
                double k = 1 - r * r;
                im.setRGB(x, y, rgb(20 + 90 * k, 110 + 145 * k, 40 + 90 * k));
            }
        return im;
    }

    /** Белый круг с мягким краем и прозрачностью - красится цветом устройства. */
    private static BufferedImage glow() {
        int n = 64;
        BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                double r = Math.hypot((x - 31.5) / 32, (y - 31.5) / 32);
                double a = r >= 1 ? 0 : Math.pow(1 - r, 1.7) * 0.85 + (r < 0.25 ? 0.15 : 0);
                im.setRGB(x, y, c(a * 255) << 24 | 0xFFFFFF);
            }
        return im;
    }

    static BufferedImage icon() {
        int n = 64;
        BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(14, 12, 34), 0, n, new Color(44, 20, 70)));
        g.fillRect(0, 0, n, n);
        Color[] cs = {new Color(0, 220, 255, 90), new Color(255, 60, 220, 90), new Color(255, 220, 60, 80)};
        double[] ang = {-0.5, 0.0, 0.5};
        for (int i = 0; i < 3; i++) {
            Path2D p = new Path2D.Double();
            p.moveTo(32, 14);
            p.lineTo(32 + Math.sin(ang[i] - 0.22) * 60, 14 + Math.cos(ang[i] - 0.22) * 60);
            p.lineTo(32 + Math.sin(ang[i] + 0.22) * 60, 14 + Math.cos(ang[i] + 0.22) * 60);
            p.closePath();
            g.setPaint(cs[i]);
            g.fill(p);
        }
        g.setPaint(new RadialGradientPaint(32, 14, 11, new float[]{0, 0.6f, 1}, new Color[]{Color.WHITE, new Color(170, 200, 255), new Color(40, 44, 60)}));
        g.fill(new Ellipse2D.Double(21, 3, 22, 22));
        g.dispose();
        return im;
    }

    private Textures() {}
}

package ru.stageshow.screen;

import java.awt.*;
import java.awt.image.BufferedImage;

/** Картинка выключенного экрана: тёмный градиент с мягкими лучами и надписью. */
final class Idle {
    static BufferedImage render(int w, int h) {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(10, 10, 28), w, h, new Color(40, 16, 62)));
        g.fillRect(0, 0, w, h);
        Color[] cs = {new Color(0, 200, 255, 38), new Color(255, 60, 210, 38), new Color(255, 200, 60, 30)};
        for (int i = 0; i < 3; i++) {
            int[] xs = {(int) (w * (0.25 + 0.25 * i)), (int) (w * (0.05 + 0.3 * i)), (int) (w * (0.45 + 0.3 * i))};
            g.setPaint(cs[i]);
            g.fillPolygon(xs, new int[]{0, h, h}, 3);
        }
        g.setPaint(new Color(255, 255, 255, 50));
        g.setStroke(new BasicStroke(Math.max(2, w / 200f)));
        g.drawRoundRect(w / 40, h / 20, w - w / 20, h - h / 10, h / 12, h / 12);
        try {
            Font f = new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, h / 6));
            g.setFont(f);
            String s = "STAGE SHOW";
            int tw = g.getFontMetrics().stringWidth(s);
            g.setPaint(new Color(255, 255, 255, 190));
            g.drawString(s, (w - tw) / 2, h / 2 + g.getFontMetrics().getAscent() / 3);
        } catch (Throwable ignored) {
            // нет шрифтов на сервере - обойдёмся без надписи
        }
        g.dispose();
        return im;
    }

    private Idle() {}
}

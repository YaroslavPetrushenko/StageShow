package ru.stageshow.screen;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Фоновое чтение кадров: jpg -> масштаб под экран -> палитра карт -> плитки 128x128. */
final class FrameSource {
    private final Path dir;
    private final int cols, rows;
    private final boolean letterbox, dither;
    private final ExecutorService ex = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "StageShow-frames");
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentHashMap<Integer, CompletableFuture<byte[][]>> cache = new ConcurrentHashMap<>();

    FrameSource(Path dir, int cols, int rows, boolean letterbox, boolean dither) {
        this.dir = dir;
        this.cols = cols;
        this.rows = rows;
        this.letterbox = letterbox;
        this.dither = dither;
    }

    CompletableFuture<byte[][]> request(int idx) {
        return cache.computeIfAbsent(idx, i -> CompletableFuture.supplyAsync(() -> decode(i), ex));
    }

    CompletableFuture<byte[][]> peek(int idx) { return cache.get(idx); }

    void evictBefore(int idx) { cache.keySet().removeIf(k -> k < idx - 1); }

    void close() {
        ex.shutdownNow();
        cache.clear();
    }

    private byte[][] decode(int idx) {
        try {
            BufferedImage src = ImageIO.read(dir.resolve(String.format("%06d.jpg", idx + 1)).toFile());
            return tiles(fit(src, cols * 128, rows * 128, letterbox), cols, rows, dither);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static BufferedImage fit(BufferedImage src, int pw, int ph, boolean letterbox) {
        BufferedImage dst = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        int w = pw, h = ph, x = 0, y = 0;
        if (letterbox) {
            double s = Math.min(pw / (double) src.getWidth(), ph / (double) src.getHeight());
            w = (int) Math.round(src.getWidth() * s);
            h = (int) Math.round(src.getHeight() * s);
            x = (pw - w) / 2;
            y = (ph - h) / 2;
        }
        g.drawImage(src, x, y, w, h, null);
        g.dispose();
        return dst;
    }

    static byte[][] tiles(BufferedImage full, int cols, int rows, boolean dither) {
        byte[] all = Quantizer.quantize(full, dither);
        int pw = cols * 128;
        byte[][] t = new byte[cols * rows][128 * 128];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                for (int y = 0; y < 128; y++)
                    System.arraycopy(all, (r * 128 + y) * pw + c * 128, t[r * cols + c], y * 128, 128);
        return t;
    }
}

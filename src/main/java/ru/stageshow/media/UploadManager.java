package ru.stageshow.media;

import com.sun.net.httpserver.HttpExchange;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import ru.stageshow.StageShow;

import java.io.*;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.stream.Stream;

/** Загрузка файлов игроками: веб-страница по персональной ссылке или прямая ссылка на файл. */
public final class UploadManager {
    private record Tok(UUID id, String name, boolean admin, long exp) {}

    private static final Set<String> EXT = Set.of("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus", "wma",
            "mp4", "mkv", "avi", "mov", "webm", "gif", "flv", "wmv", "m4v");

    private final StageShow pl;
    private final Map<String, Tok> tokens = new ConcurrentHashMap<>();
    private final Semaphore slots = new Semaphore(3);
    /** Игроки с идущей загрузкой: параллельные загрузки обходили бы лимит числа файлов. */
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private final SecureRandom rnd = new SecureRandom();

    public UploadManager(StageShow pl) {
        this.pl = pl;
    }

    // ---------- ссылки ----------

    private boolean enabled() { return pl.getConfig().getBoolean("uploads.enabled", true); }

    private long maxBytes() { return pl.getConfig().getLong("uploads.max-file-mb", 200) * 1024 * 1024; }

    private int maxFiles() { return pl.getConfig().getInt("uploads.max-files-per-player", 10); }

    public static String safeFolder(String playerName) {
        return playerName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
    }

    private Path dirFor(Tok t) {
        Path media = pl.getDataFolder().toPath().resolve("media");
        return t.admin() ? media : media.resolve("users").resolve(safeFolder(t.name()));
    }

    private int countFiles(Path dir) {
        if (!Files.isDirectory(dir)) return 0;
        try (Stream<Path> s = Files.list(dir)) {
            return (int) s.filter(Files::isRegularFile).filter(p -> !p.getFileName().toString().endsWith(".part")).count();
        } catch (IOException e) {
            return 0;
        }
    }

    /** Отправляет игроку кликабельную ссылку на страницу загрузки. */
    public void sendLink(Player p) {
        if (!enabled()) { pl.msgs(p, "msg.upload-disabled"); return; }
        long now = System.currentTimeMillis();
        tokens.values().removeIf(t -> t.exp() < now);
        String token = null;
        for (var e : tokens.entrySet()) if (e.getValue().id().equals(p.getUniqueId())) token = e.getKey();
        if (token == null) {
            byte[] b = new byte[16];
            rnd.nextBytes(b);
            token = HexFormat.of().formatHex(b);
            tokens.put(token, new Tok(p.getUniqueId(), p.getName(), p.hasPermission("stageshow.admin"), now + 30 * 60_000L));
        }
        String url = pl.packs().hostBase() + "/upload/" + token;
        TextComponent link = new TextComponent(pl.tr("msg.upload-link"));
        link.setColor(net.md_5.bungee.api.ChatColor.AQUA);
        link.setUnderlined(true);
        link.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        pl.msgs(p, "msg.upload-link-info", pl.getConfig().getLong("uploads.max-file-mb", 200), maxFiles());
        p.spigot().sendMessage(link);
        pl.msgs(p, "msg.upload-direct-hint");
    }

    /** null - слот занят успешно, иначе причина отказа. */
    private String acquire(UUID id) {
        if (!busy.add(id)) return pl.tr("msg.upload-busy-self");
        if (!slots.tryAcquire()) {
            busy.remove(id);
            return pl.tr("msg.upload-busy-server");
        }
        return null;
    }

    private void release(UUID id) {
        busy.remove(id);
        slots.release();
    }

    // ---------- веб-страница и приём файла ----------

    public void handle(HttpExchange ex) throws IOException {
        String[] parts = ex.getRequestURI().getPath().split("/");
        Tok t = parts.length >= 3 ? tokens.get(parts[2]) : null;
        if (!enabled() || t == null || t.exp() < System.currentTimeMillis()) {
            reply(ex, 403, page(pl.tr("web.invalid-title"), pl.tr("web.invalid-body")));
            return;
        }
        if (ex.getRequestMethod().equalsIgnoreCase("GET")) {
            int have = countFiles(dirFor(t));
            reply(ex, 200, page(pl.tr("web.upload-title", esc(t.name())),
                    pl.tr("web.upload-body", maxBytes() >> 20, have, t.admin() ? "∞" : maxFiles(),
                            pl.tr("web.upload-button"), pl.tr("web.upload-conn-error"))));
            return;
        }
        if (!ex.getRequestMethod().equalsIgnoreCase("POST")) { ex.sendResponseHeaders(405, -1); return; }
        receive(ex, t);
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private static String page(String title, String body) {
        return "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>StageShow</title>"
                + "<body style='font-family:system-ui,sans-serif;background:#14121f;color:#eee;max-width:560px;margin:40px auto;padding:0 16px'>"
                + "<h2 style='color:#ffb84d'>" + title + "</h2>" + body;
    }

    private static void reply(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }

    private void receive(HttpExchange ex, Tok t) throws IOException {
        long max = maxBytes();
        String ct = ex.getRequestHeaders().getFirst("Content-Type");
        if (ct == null || !ct.contains("boundary=")) { reply(ex, 400, pl.tr("web.bad-request")); return; }
        String boundary = ct.substring(ct.indexOf("boundary=") + 9).split(";")[0].replace("\"", "").trim();
        String cl = ex.getRequestHeaders().getFirst("Content-Length");
        if (cl != null && Long.parseLong(cl) > max + 8192) { reply(ex, 413, pl.tr("web.too-large", max >> 20)); return; }
        Path dir = dirFor(t);
        Files.createDirectories(dir);
        String refuse = acquire(t.id());
        if (refuse != null) { reply(ex, 429, refuse); return; }
        Path part = null;
        try {
            if (!t.admin() && countFiles(dir) >= maxFiles()) { reply(ex, 403, pl.tr("web.file-limit", maxFiles())); return; }
            InputStream in = new BufferedInputStream(ex.getRequestBody(), 1 << 16);
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            int b;
            while ((b = in.read()) >= 0) {
                hb.write(b);
                byte[] a = hb.toByteArray();
                int n = a.length;
                if (n >= 4 && a[n - 4] == '\r' && a[n - 3] == '\n' && a[n - 2] == '\r' && a[n - 1] == '\n') break;
                if (n > 8192) { reply(ex, 400, pl.tr("web.bad-request")); return; }
            }
            String head = hb.toString(StandardCharsets.UTF_8);
            int fi = head.indexOf("filename=\"");
            if (fi < 0) { reply(ex, 400, pl.tr("web.no-file")); return; }
            String fn = head.substring(fi + 10, head.indexOf('"', fi + 10));
            fn = fn.substring(fn.lastIndexOf('/') + 1);
            fn = fn.substring(fn.lastIndexOf('\\') + 1);
            int dot = fn.lastIndexOf('.');
            String ext = dot < 0 ? "" : fn.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (!EXT.contains(ext)) { reply(ex, 400, pl.tr("web.bad-type")); return; }
            String base = safeName(dot < 0 ? fn : fn.substring(0, dot));
            Path target = dir.resolve(base + "." + ext);
            if (Files.exists(target)) target = dir.resolve(base + "-" + Long.toString(System.currentTimeMillis() % 100000, 36) + "." + ext);
            part = dir.resolve(target.getFileName() + ".part");
            long size;
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(part))) {
                size = copyUntil(in, out, ("\r\n--" + boundary).getBytes(StandardCharsets.ISO_8859_1), max);
            }
            if (size == -2) { Files.deleteIfExists(part); reply(ex, 413, pl.tr("web.too-large", max >> 20)); return; }
            if (size < 0) { Files.deleteIfExists(part); reply(ex, 400, pl.tr("web.aborted")); return; }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            part = null;
            String shown = target.getFileName().toString();
            reply(ex, 200, pl.tr("web.upload-ok", shown, size >> 10));
            Bukkit.getScheduler().runTask(pl, () -> {
                Player p = Bukkit.getPlayer(t.id());
                if (p != null) pl.msgs(p, "msg.upload-received", shown);
                Bukkit.getScheduler().runTaskLater(pl, pl::scan, 100);
            });
        } finally {
            release(t.id());
            if (part != null) Files.deleteIfExists(part);
        }
    }

    /** Копирует поток до разделителя multipart. -1 - обрыв, -2 - превышен размер. */
    private static long copyUntil(InputStream in, OutputStream out, byte[] delim, long max) throws IOException {
        int keep = delim.length - 1, chunk = 1 << 16;
        byte[] w = new byte[keep + chunk];
        int have = 0;
        long total = 0;
        while (true) {
            int n = in.read(w, have, chunk);
            if (n < 0) return -1;
            have += n;
            int idx = indexOf(w, have, delim);
            if (idx >= 0) {
                out.write(w, 0, idx);
                return total + idx > max ? -2 : total + idx;
            }
            int safe = have - keep;
            if (safe > 0) {
                out.write(w, 0, safe);
                total += safe;
                if (total > max) return -2;
                System.arraycopy(w, safe, w, 0, have - safe);
                have -= safe;
            }
        }
    }

    private static int indexOf(byte[] h, int len, byte[] d) {
        outer:
        for (int i = 0; i <= len - d.length; i++) {
            for (int j = 0; j < d.length; j++) if (h[i + j] != d[j]) continue outer;
            return i;
        }
        return -1;
    }

    private static String safeName(String s) {
        String n = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        return n.isEmpty() ? "file" : n;
    }

    // ---------- загрузка по прямой ссылке ----------

    public void download(Player p, String urlStr) {
        if (!enabled()) { pl.msgs(p, "msg.upload-disabled"); return; }
        boolean admin = p.hasPermission("stageshow.admin");
        Tok t = new Tok(p.getUniqueId(), p.getName(), admin, 0);
        Path dir = dirFor(t);
        if (!admin && countFiles(dir) >= maxFiles()) { pl.msgs(p, "msg.upload-limit", maxFiles()); return; }
        String refuse = acquire(t.id());
        if (refuse != null) { pl.msg(p, "&c" + refuse); return; }
        pl.msgs(p, "msg.download-starting");
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            String result;
            try {
                result = fetch(urlStr, dir);
            } catch (Exception e) {
                result = pl.tr("msg.download-failed", e.getMessage());
            } finally {
                release(t.id());
            }
            String res = result;
            Bukkit.getScheduler().runTask(pl, () -> {
                pl.msg(p, res);
                Bukkit.getScheduler().runTaskLater(pl, pl::scan, 100);
            });
        });
    }

    private String fetch(String urlStr, Path dir) throws Exception {
        URI uri = URI.create(urlStr.trim());
        for (int hop = 0; hop < 5; hop++) {
            URL u = URI.create(uri.toASCIIString()).toURL();
            try (SafeHttp.Response r = SafeHttp.get(u)) {
                String location = r.header("Location");
                if (r.status() >= 300 && r.status() < 400 && location != null) {
                    uri = uri.resolve(location.replace(" ", "%20"));
                    continue;
                }
                if (r.status() != 200) throw new IOException(pl.tr("err.download-http", r.status()));
                return save(r, u, dir);
            }
        }
        throw new IOException(pl.tr("err.download-redirects"));
    }

    private String save(SafeHttp.Response r, URL u, Path dir) throws IOException {
        long max = maxBytes();
        long expected = r.contentLength();
        if (expected > max) throw new IOException(pl.tr("err.download-too-large", max >> 20));
        String fn = null;
        String cd = r.header("Content-Disposition");
        if (cd != null && cd.contains("filename=")) fn = cd.substring(cd.indexOf("filename=") + 9).replace("\"", "").split(";")[0].trim();
        if (fn == null || !fn.contains(".")) {
            String path = u.getPath();
            fn = path.substring(path.lastIndexOf('/') + 1);
        }
        int dot = fn.lastIndexOf('.');
        String ext = dot < 0 ? "" : fn.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!EXT.contains(ext)) throw new IOException(pl.tr("err.download-bad-ext"));
        Files.createDirectories(dir);
        String base = safeName(fn.substring(0, dot));
        Path target = dir.resolve(base + "." + ext);
        if (Files.exists(target)) target = dir.resolve(base + "-" + Long.toString(System.currentTimeMillis() % 100000, 36) + "." + ext);
        Path part = dir.resolve(target.getFileName() + ".part");
        long total = 0;
        long deadline = System.nanoTime() + 15 * 60_000_000_000L; // медленный сервер не должен держать слот вечно
        try (InputStream in = r.body(); OutputStream out = new BufferedOutputStream(Files.newOutputStream(part))) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) >= 0) {
                total += n;
                if (total > max) { out.close(); Files.deleteIfExists(part); throw new IOException(pl.tr("err.download-too-large", max >> 20)); }
                if (System.nanoTime() > deadline) throw new IOException(pl.tr("err.download-too-long"));
                out.write(buf, 0, n);
            }
            if (expected >= 0 && total < expected) throw new IOException(pl.tr("err.download-aborted"));
        } catch (IOException e) {
            Files.deleteIfExists(part);
            throw e;
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        return pl.tr("msg.download-done", target.getFileName());
    }
}

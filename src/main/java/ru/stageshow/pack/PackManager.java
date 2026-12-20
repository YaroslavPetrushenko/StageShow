package ru.stageshow.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import ru.stageshow.StageShow;
import ru.stageshow.media.AudioManager;
import ru.stageshow.media.MediaLibrary;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Базовый пак (текстуры и модели, почти не меняется) + отдельный маленький пак на каждый трек/видео.
 * Медиа-паки отправляются игрокам только при необходимости (см. Delivery), поэтому новые файлы
 * не заставляют всех перекачивать ресурсы.
 */
public final class PackManager {
    private static final UUID PACK_ID = UUID.fromString("5e1b7a52-0c5d-4a9e-9b0a-57a6e0c5a6e1");

    private final StageShow pl;
    private final Path zip, mediaDir;
    private volatile byte[] sha1;
    private final Map<Path, Object[]> hashCache = new ConcurrentHashMap<>();
    private HttpServer http;
    private Method addResourcePack;
    private boolean addLookedUp;

    public PackManager(StageShow pl) {
        this.pl = pl;
        zip = pl.getDataFolder().toPath().resolve("pack/StageShow.zip");
        mediaDir = pl.getDataFolder().toPath().resolve("pack/media");
    }

    public String hostBase() {
        String host = pl.getConfig().getString("pack.host", "");
        if (host.isBlank()) host = Bukkit.getIp();
        if (host == null || host.isBlank() || host.equals("0.0.0.0")) host = "127.0.0.1";
        return "http://" + host + ":" + pl.getConfig().getInt("pack.port", 8765);
    }

    /** Текст запроса ресурспака: из config.yml (pack.prompt) или из языка. */
    private String prompt() {
        String p = pl.getConfig().getString("pack.prompt", "");
        return p == null || p.isBlank() ? pl.tr("pack.prompt") : p;
    }

    public String url() {
        String u = pl.getConfig().getString("pack.url", "");
        return !u.isBlank() ? u : hostBase() + "/StageShow.zip";
    }

    public static UUID mediaId(boolean video, String name) {
        return UUID.nameUUIDFromBytes(("stageshow-media-" + (video ? "v:" : "m:") + name).getBytes(StandardCharsets.UTF_8));
    }

    private static String mediaFile(boolean video, String name) { return (video ? "v_" : "m_") + name + ".zip"; }

    // ---------- веб-сервер ----------

    public void startServer() {
        if (!pl.getConfig().getBoolean("pack.enabled", true)) return;
        try {
            http = HttpServer.create(new InetSocketAddress(pl.getConfig().getInt("pack.port", 8765)), 0);
            http.createContext("/", ex -> {
                try (ex) {
                    String path = ex.getRequestURI().getPath();
                    if (path.equals("/StageShow.zip")) serve(ex, zip);
                    else if (path.startsWith("/m/") && path.substring(3).matches("[a-z0-9_.-]+\\.zip")) serve(ex, mediaDir.resolve(path.substring(3)));
                    else if (path.startsWith("/upload/")) pl.uploads().handle(ex);
                    else ex.sendResponseHeaders(404, -1);
                } catch (Exception e) {
                    try { ex.sendResponseHeaders(500, -1); } catch (Exception ignored) { }
                }
            });
            http.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "StageShow-web"); t.setDaemon(true); return t; }));
            http.start();
            if (hostBase().contains("//127.0.0.1")) pl.getLogger().warning("pack.host is not set! Players will not be able to download the pack. Set the server's external IP/domain and an open pack.port in config.yml.");
            pl.getLogger().info("StageShow web server: " + hostBase() + " (pack, file uploads). Port " + pl.getConfig().getInt("pack.port", 8765) + " must be open.");
        } catch (IOException e) {
            pl.getLogger().warning("Could not start web server: " + e.getMessage());
        }
    }

    private static void serve(com.sun.net.httpserver.HttpExchange ex, Path f) throws IOException {
        if (!Files.isRegularFile(f)) { ex.sendResponseHeaders(404, -1); return; }
        ex.getResponseHeaders().add("Content-Type", "application/zip");
        ex.sendResponseHeaders(200, Files.size(f));
        try (OutputStream o = ex.getResponseBody()) { Files.copy(f, o); }
    }

    public void stopServer() {
        if (http != null) http.stop(0);
    }

    // ---------- базовый пак ----------

    /** Сборка базового пака (текстуры и модели) в фоне. */
    public void rebuildAsync(boolean forceSend) {
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            byte[] before = sha1;
            try {
                buildBase();
            } catch (Exception e) {
                pl.getLogger().warning("Resource pack build failed: " + e);
                return;
            }
            boolean changed = before == null || !Arrays.equals(before, sha1);
            Bukkit.getScheduler().runTask(pl, () -> {
                pl.getLogger().info("Base resource pack built: " + zip + (changed ? "" : " (unchanged)"));
                if (forceSend) for (Player p : Bukkit.getOnlinePlayers()) send(p);
            });
        });
    }

    private void buildBase() throws Exception {
        Files.createDirectories(zip.getParent());
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bos)) {
            z.setLevel(6);
            put(z, "pack.mcmeta", mcmeta(pl.tr("pack.description")));
            put(z, "pack.png", png(Textures.icon()));
            put(z, "assets/minecraft/models/item/leather_horse_armor.json", Models.horseArmorOverride().getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, String> e : Models.items().entrySet())
                put(z, "assets/stageshow/models/item/" + e.getKey() + ".json", e.getValue().getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, BufferedImage> e : Textures.all().entrySet())
                put(z, "assets/stageshow/textures/item/" + e.getKey() + ".png", png(e.getValue()));
        }
        byte[] data = bos.toByteArray();
        Files.write(zip, data);
        sha1 = MessageDigest.getInstance("SHA-1").digest(data);
    }

    private static byte[] mcmeta(String description) {
        return ("{\"pack\":{\"pack_format\":34,\"supported_formats\":{\"min_inclusive\":34,\"max_inclusive\":999},\"description\":\"" + description + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
    }

    // ---------- паки отдельных треков и видео ----------

    /** Досборка паков для новых файлов и удаление лишних. Игрокам ничего не отправляется. */
    public void syncMediaAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            try {
                Files.createDirectories(mediaDir);
                MediaLibrary lib = pl.media();
                Set<String> keep = new HashSet<>();
                for (MediaLibrary.Track t : lib.tracks()) {
                    keep.add(mediaFile(false, t.name()));
                    ensureMedia(lib, false, t.name());
                }
                for (MediaLibrary.Video v : lib.videos()) {
                    if (!v.audio()) continue;
                    keep.add(mediaFile(true, v.name()));
                    ensureMedia(lib, true, v.name());
                }
                try (Stream<Path> s = Files.list(mediaDir)) {
                    for (Path p : s.toList()) if (!keep.contains(p.getFileName().toString())) Files.deleteIfExists(p);
                }
            } catch (Exception e) {
                pl.getLogger().warning("Media pack build: " + e);
            }
        });
    }

    private void ensureMedia(MediaLibrary lib, boolean video, String name) throws Exception {
        Path audio = lib.audioFile(video, name);
        if (!Files.exists(audio)) return;
        Path z = mediaDir.resolve(mediaFile(video, name));
        long stamp = Files.getLastModifiedTime(audio).toMillis();
        Path cd = lib.chunkDir(video, name);
        if (Files.isDirectory(cd)) stamp = Math.max(stamp, Files.getLastModifiedTime(cd).toMillis());
        if (Files.exists(z) && Files.getLastModifiedTime(z).toMillis() >= stamp) return;
        buildMedia(lib, video, name, z);
    }

    private void buildMedia(MediaLibrary lib, boolean video, String name, Path out) throws Exception {
        String dir = video ? "video" : "music", key = (video ? "v." : "m.") + name;
        JsonObject sounds = new JsonObject();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bos)) {
            z.setLevel(6);
            put(z, "pack.mcmeta", mcmeta("StageShow: " + name));
            put(z, "assets/stageshow/sounds/" + dir + "/" + name + ".ogg", Files.readAllBytes(lib.audioFile(video, name)));
            variants(sounds, key, "stageshow:" + dir + "/" + name);
            List<Path> ch = lib.chunkFiles(video, name);
            for (int k = 0; k < ch.size(); k++) {
                put(z, "assets/stageshow/sounds/" + dir + "/" + name + "/" + k + ".ogg", Files.readAllBytes(ch.get(k)));
                variants(sounds, key + "." + k, "stageshow:" + dir + "/" + name + "/" + k);
            }
            put(z, "assets/stageshow/sounds.json", sounds.toString().getBytes(StandardCharsets.UTF_8));
        }
        Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
        Files.write(tmp, bos.toByteArray());
        Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Один файл - несколько событий звука с разной громкостью (q10.key ... key). */
    private static void variants(JsonObject sounds, String key, String path) {
        for (int g : AudioManager.GAINS) sounds.add(AudioManager.variant(key, g), sound(path, g / 100.0));
    }

    private static JsonObject sound(String name, double volume) {
        JsonObject o = new JsonObject(), s = new JsonObject();
        s.addProperty("name", name);
        s.addProperty("stream", true);
        if (volume < 0.999) s.addProperty("volume", volume);
        JsonArray a = new JsonArray();
        a.add(s);
        o.add("sounds", a);
        return o;
    }

    private static byte[] png(BufferedImage im) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(im, "png", b);
        return b.toByteArray();
    }

    /** Фиксированное время записей - хеш не меняется без реальных изменений, клиенты не качают пак заново. */
    private static void put(ZipOutputStream z, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(946684800000L);
        z.putNextEntry(e);
        z.write(data);
        z.closeEntry();
    }

    // ---------- отправка игрокам ----------

    private byte[] fileHash(Path f) {
        try {
            long mt = Files.getLastModifiedTime(f).toMillis();
            Object[] c = hashCache.get(f);
            if (c != null && (long) c[0] == mt) return (byte[]) c[1];
            byte[] h = MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(f));
            hashCache.put(f, new Object[]{mt, h});
            return h;
        } catch (Exception e) {
            return null;
        }
    }

    /** Добавляет пак, не удаляя уже установленные (Paper: addResourcePack, иначе обычный setResourcePack). */
    private void addPack(Player p, UUID id, String url, byte[] hash, String prompt, boolean force) {
        if (!addLookedUp) {
            addLookedUp = true;
            try { addResourcePack = Player.class.getMethod("addResourcePack", UUID.class, String.class, byte[].class, String.class, boolean.class); }
            catch (NoSuchMethodException ignored) { }
        }
        try {
            if (addResourcePack != null) { addResourcePack.invoke(p, id, url, hash, prompt, force); return; }
        } catch (Exception ignored) { }
        p.setResourcePack(id, url, hash, prompt, force);
    }

    /** Базовый пак: модели и текстуры предметов. */
    public void send(Player p) {
        byte[] h = sha1;
        if (h == null || !pl.getConfig().getBoolean("pack.enabled", true)) return;
        addPack(p, PACK_ID, url(), h, prompt(), pl.getConfig().getBoolean("pack.force", false));
    }

    /** Пак одного трека или видео. false - пака нет (файл ещё собирается). */
    public boolean sendMedia(Player p, boolean video, String name) {
        Path z = mediaDir.resolve(mediaFile(video, name));
        byte[] h = Files.isRegularFile(z) ? fileHash(z) : null;
        if (h == null) return false;
        addPack(p, mediaId(video, name), hostBase() + "/m/" + z.getFileName(), h, "StageShow: " + name, false);
        return true;
    }

    public boolean hasMediaPack(boolean video, String name) {
        return Files.isRegularFile(mediaDir.resolve(mediaFile(video, name)));
    }
}

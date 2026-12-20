package ru.stageshow.media;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.stageshow.StageShow;

import javax.imageio.ImageIO;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Папка media/ -> ffmpeg -> кэш (ogg-звук и jpg-кадры). */
public final class MediaLibrary {
    public record Track(String name, double seconds) {}

    public record Video(String name, int frames, int fps, double aspect, boolean audio) {
        public double seconds() { return frames / (double) fps; }
    }

    public static final int CHUNK_SECONDS = 5;
    private static final Set<String> AUDIO = Set.of("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus", "wma");
    private static final Set<String> VIDEO = Set.of("mp4", "mkv", "avi", "mov", "webm", "gif", "flv", "wmv", "m4v");
    private static final Pattern DURATION = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+\\.\\d+)");

    private final StageShow pl;
    private final Path media, cache;
    private final File indexFile;
    private final Map<String, Track> tracks = new ConcurrentSkipListMap<>();
    private final Map<String, Video> videos = new ConcurrentSkipListMap<>();
    /** name -> источник (kind;rel;len;mtime) */
    private final Map<String, String> sources = new HashMap<>();
    private final AtomicBoolean busy = new AtomicBoolean();
    private boolean ffmpegWarned;
    private final java.util.concurrent.ConcurrentLinkedQueue<String[]> ready = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final Map<String, String> failedSig = new HashMap<>();

    public MediaLibrary(StageShow pl) {
        this.pl = pl;
        Path root = pl.getDataFolder().toPath();
        media = root.resolve("media");
        cache = root.resolve("cache");
        indexFile = root.resolve("cache/index.yml").toFile();
        try {
            Files.createDirectories(media.resolve("music"));
            Files.createDirectories(media.resolve("video"));
            Files.createDirectories(cache);
        } catch (IOException e) {
            pl.getLogger().warning("Could not create media folders: " + e);
        }
        loadIndex();
    }

    public Collection<Track> tracks() { return tracks.values(); }
    public Collection<Video> videos() { return videos.values(); }
    public Track track(String n) { return tracks.get(n); }

    /** Готовые и неудавшиеся файлы: {владелец, имя, music|video|fail}. */
    public List<String[]> drainReady() {
        List<String[]> l = new ArrayList<>();
        String[] x;
        while ((x = ready.poll()) != null) l.add(x);
        return l;
    }

    static String ownerFromRel(String rel) {
        String[] p = rel.split("/");
        return p.length >= 3 && p[0].equals("users") ? p[1] : "";
    }

    /** Владелец файла (имя папки игрока) или "" для общих файлов. */
    public String ownerOf(boolean video, String name) {
        String src = sources.get((video ? "v." : "m.") + name);
        if (src == null || !src.contains("|")) return "";
        return ownerFromRel(src.substring(0, src.indexOf('|')));
    }

    private boolean visible(boolean video, String name, String viewer, boolean all) {
        if (all || pl.getConfig().getBoolean("media.users-visible-to-all", false)) return true;
        String o = ownerOf(video, name);
        return o.isEmpty() || o.equalsIgnoreCase(UploadManager.safeFolder(viewer));
    }

    /** Треки, доступные игроку viewer: общие и его собственные (all - вообще все). */
    public List<Track> tracksFor(String viewer, boolean all) {
        return tracks.values().stream().filter(t -> visible(false, t.name(), viewer, all)).toList();
    }

    public List<Video> videosFor(String viewer, boolean all) {
        return videos.values().stream().filter(v -> visible(true, v.name(), viewer, all)).toList();
    }

    /** Удаляет исходный файл; библиотека и кэш подчистятся при ближайшей проверке папки. */
    public String delete(boolean video, String name) {
        String src = sources.get((video ? "v." : "m.") + name);
        if (src == null || !src.contains("|")) return pl.tr("err.media-no-file");
        try {
            Files.deleteIfExists(media.resolve(src.substring(0, src.indexOf('|'))));
        } catch (IOException e) {
            return pl.tr("err.media-delete-failed", e.getMessage());
        }
        return null;
    }
    public Video video(String n) { return videos.get(n); }
    public Path audioFile(boolean video, String name) { return cache.resolve("audio/" + (video ? "video" : "music") + "/" + name + ".ogg"); }
    public Path chunkDir(boolean video, String name) { return cache.resolve("audio/" + (video ? "video" : "music") + "/" + name + "_chunks"); }

    public List<Path> chunkFiles(boolean video, String name) {
        Path d = chunkDir(video, name);
        if (!Files.isDirectory(d)) return List.of();
        try (Stream<Path> s = Files.list(d)) {
            return s.sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public int chunkCount(boolean video, String name) { return chunkFiles(video, name).size(); }

    private void makeChunks(Path ogg, Path dir) {
        try {
            deleteDir(dir);
            Files.createDirectories(dir);
            String r = run(List.of(ffmpeg(), "-nostdin", "-y", "-hide_banner", "-loglevel", "error", "-protocol_whitelist", PROTOCOLS, "-format_whitelist", FORMATS, "-i", ogg.toString(), "-f", "segment",
                    "-segment_time", String.valueOf(CHUNK_SECONDS), "-c", "copy", "-reset_timestamps", "1", dir.resolve("%04d.ogg").toString()));
            if (r.startsWith("EXIT")) {
                pl.getLogger().warning("ffmpeg (pause chunks): " + r.trim());
                deleteDir(dir);
            }
        } catch (Exception e) {
            pl.getLogger().warning("Could not create pause chunks: " + e);
        }
    }

    public Path framesDir(String name) { return cache.resolve("video/" + name); }

    private void loadIndex() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(indexFile);
        ConfigurationSection m = y.getConfigurationSection("music");
        if (m != null) for (String n : m.getKeys(false)) {
            if (!Files.exists(audioFile(false, n))) continue;
            tracks.put(n, new Track(n, m.getDouble(n + ".seconds")));
            sources.put("m." + n, m.getString(n + ".src", ""));
        }
        ConfigurationSection v = y.getConfigurationSection("video");
        if (v != null) for (String n : v.getKeys(false)) {
            if (!Files.isDirectory(framesDir(n))) continue;
            videos.put(n, new Video(n, v.getInt(n + ".frames"), v.getInt(n + ".fps"), v.getDouble(n + ".aspect", 1.777), v.getBoolean(n + ".audio")));
            sources.put("v." + n, v.getString(n + ".src", ""));
        }
    }

    private synchronized void saveIndex() {
        YamlConfiguration y = new YamlConfiguration();
        for (Track t : tracks.values()) {
            y.set("music." + t.name() + ".seconds", t.seconds());
            y.set("music." + t.name() + ".src", sources.get("m." + t.name()));
        }
        for (Video v : videos.values()) {
            String p = "video." + v.name();
            y.set(p + ".frames", v.frames());
            y.set(p + ".fps", v.fps());
            y.set(p + ".aspect", v.aspect());
            y.set(p + ".audio", v.audio());
            y.set(p + ".src", sources.get("v." + v.name()));
        }
        try { y.save(indexFile); } catch (IOException e) { pl.getLogger().warning("index: " + e); }
    }

    private static String ext(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String sanitize(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        if (i > 0) n = n.substring(0, i);
        n = n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        return n.isEmpty() ? "media" + Integer.toHexString(p.toString().hashCode()) : n;
    }

    /** Фоновая проверка папки. onChanged вызывается в основном потоке, если что-то изменилось. */
    public void scanAsync(Runnable onChanged) {
        if (!busy.compareAndSet(false, true)) return;
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            boolean changed;
            try {
                changed = scan();
            } catch (Throwable t) {
                pl.getLogger().warning("Media scan error: " + t);
                changed = false;
            } finally {
                busy.set(false);
            }
            if (changed) Bukkit.getScheduler().runTask(pl, onChanged);
        });
    }

    private boolean scan() throws IOException {
        boolean changed = false;
        List<Path> files;
        try (Stream<Path> s = Files.walk(media)) {
            files = s.filter(Files::isRegularFile).toList();
        }
        Set<String> present = new HashSet<>();
        long now = System.currentTimeMillis();
        for (Path f : files) {
            String e = ext(f);
            boolean isVideo = VIDEO.contains(e);
            if (!isVideo && !AUDIO.contains(e)) continue;
            String rel = media.relativize(f).toString().replace('\\', '/');
            long len = Files.size(f), mt = Files.getLastModifiedTime(f).toMillis();
            String sig = rel + "|" + len + "|" + mt;
            String prefix = isVideo ? "v." : "m.";
            String name = null;
            for (var en : sources.entrySet())
                if (en.getKey().startsWith(prefix) && en.getValue().startsWith(rel + "|")) { name = en.getKey().substring(2); break; }
            if (name != null) present.add(prefix + name);
            if (name != null && sources.get(prefix + name).equals(sig)) continue;
            if (now - mt < 4000) continue; // файл ещё копируется
            if (sig.equals(failedSig.get(rel))) continue; // уже пробовали, не получилось
            if (!ffmpegOk()) return changed;
            if (name == null) {
                String own = ownerFromRel(rel);
                String base = (own.isEmpty() ? "" : own + "_") + sanitize(f), n = base;
                int i = 2;
                while (sources.containsKey(prefix + n)) n = base + "_" + i++;
                name = n;
            }
            present.add(prefix + name);
            pl.getLogger().info("Processing " + (isVideo ? "video" : "music") + ": " + rel + " -> " + name);
            boolean ok = isVideo ? ingestVideo(f, name) : ingestAudio(f, name);
            if (ok) {
                sources.put(prefix + name, sig);
                changed = true;
                pl.getLogger().info("Done: " + name);
                failedSig.remove(rel);
                ready.add(new String[]{ownerFromRel(rel), name, isVideo ? "video" : "music"});
            } else {
                sources.remove(prefix + name);
                present.remove(prefix + name);
                failedSig.put(rel, sig);
                ready.add(new String[]{ownerFromRel(rel), rel, "fail"});
            }
        }
        // удалённые из папки файлы убираем из библиотеки
        for (String k : new ArrayList<>(sources.keySet())) {
            if (present.contains(k)) continue;
            String name = k.substring(2);
            if (k.startsWith("m.")) { tracks.remove(name); Files.deleteIfExists(audioFile(false, name)); deleteDir(chunkDir(false, name)); }
            else { videos.remove(name); Files.deleteIfExists(audioFile(true, name)); deleteDir(chunkDir(true, name)); deleteDir(framesDir(name)); }
            sources.remove(k);
            changed = true;
        }
        // куски для паузы у уже обработанных ранее файлов
        if (ffmpegOk()) {
            for (Track t : tracks.values())
                if (chunkCount(false, t.name()) == 0 && Files.exists(audioFile(false, t.name()))) { makeChunks(audioFile(false, t.name()), chunkDir(false, t.name())); changed = true; }
            for (Video v : videos.values())
                if (v.audio() && chunkCount(true, v.name()) == 0 && Files.exists(audioFile(true, v.name()))) { makeChunks(audioFile(true, v.name()), chunkDir(true, v.name())); changed = true; }
        }
        if (changed) saveIndex();
        return changed;
    }

    public String ffmpeg() {
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        File local = new File(pl.getDataFolder(), "bin/ffmpeg" + (win ? ".exe" : ""));
        return local.isFile() ? local.getAbsolutePath() : pl.getConfig().getString("media.ffmpeg", "ffmpeg");
    }

    /** Скачивает статический ffmpeg в plugins/StageShow/bin. report вызывается из фонового потока. */
    public void installFfmpeg(java.util.function.Consumer<String> report) {
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            try {
                String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
                boolean win = os.contains("win");
                String asset;
                if (win) asset = "ffmpeg-win32-x64.gz";
                else if (os.contains("linux") && (arch.equals("amd64") || arch.equals("x86_64"))) asset = "ffmpeg-linux-x64.gz";
                else if (os.contains("linux") && arch.contains("aarch64")) asset = "ffmpeg-linux-arm64.gz";
                else { report.accept(pl.tr("ffmpeg.unsupported", os, arch)); return; }
                String url = "https://github.com/eugeneware/ffmpeg-static/releases/download/b6.0/" + asset;
                report.accept(pl.tr("ffmpeg.downloading", url));
                Path bin = pl.getDataFolder().toPath().resolve("bin");
                Files.createDirectories(bin);
                Path target = bin.resolve(win ? "ffmpeg.exe" : "ffmpeg");
                var http = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.ALWAYS).build();
                var resp = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).build(), java.net.http.HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) { report.accept(pl.tr("ffmpeg.http", resp.statusCode())); return; }
                try (var in = new java.util.zip.GZIPInputStream(resp.body())) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                target.toFile().setExecutable(true);
                String v = run(List.of(target.toString(), "-hide_banner", "-version"));
                if (v.startsWith("EXIT")) { report.accept(pl.tr("ffmpeg.not-runnable", v.trim())); return; }
                ffmpegWarned = false;
                report.accept(pl.tr("ffmpeg.installed", v.lines().findFirst().orElse("")));
                Bukkit.getScheduler().runTask(pl, pl::scan);
            } catch (Exception e) {
                report.accept(pl.tr("ffmpeg.install-failed", e));
            }
        });
    }

    private boolean ffmpegOk() {
        try {
            Process p = new ProcessBuilder(ffmpeg(), "-version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            if (p.waitFor() == 0) return true;
        } catch (Exception ignored) {}
        if (!ffmpegWarned) {
            ffmpegWarned = true;
            pl.getLogger().warning("ffmpeg not found! Run in console: stage ffmpeg install (downloads it to plugins/StageShow/bin) or set the path in config.yml -> media.ffmpeg");
        }
        return false;
    }

    private String run(List<String> cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getOutputStream().close();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!p.waitFor(90, java.util.concurrent.TimeUnit.MINUTES)) p.destroyForcibly();
        return (p.exitValue() == 0 ? "" : "EXIT" + p.exitValue() + " ") + out;
    }

    // Файлы присылают игроки. Без этих ограничений "видео" может оказаться плейлистом (concat, HLS),
    // который заставляет ffmpeg читать другие файлы сервера или ходить по сети.
    private static final String PROTOCOLS = "file";
    private static final String FORMATS = "mp3,wav,ogg,flac,mov,aac,matroska,avi,gif,flv,asf,mpeg,mpegts";

    private boolean encodeAudio(Path src, Path out, boolean noVideoStream) throws IOException, InterruptedException {
        Files.createDirectories(out.getParent());
        List<String> c = new ArrayList<>(List.of(ffmpeg(), "-nostdin", "-y", "-hide_banner", "-loglevel", "error",
                "-protocol_whitelist", PROTOCOLS, "-format_whitelist", FORMATS, "-i", src.toString(), "-vn", "-map_metadata", "-1"));
        if (pl.getConfig().getBoolean("media.mono-audio", true)) { c.add("-ac"); c.add("1"); }
        List<String> tail = List.of("-ar", "44100", "-c:a", "libvorbis", "-q:a", "4", out.toString());
        List<String> c2 = new ArrayList<>(c);
        c.addAll(tail);
        String r = run(c);
        boolean ok = !r.startsWith("EXIT") && Files.exists(out) && Files.size(out) > 0;
        if (!ok) { // сборка ffmpeg без libvorbis - встроенный энкодер vorbis
            c2.addAll(List.of("-ar", "44100", "-c:a", "vorbis", "-strict", "-2", "-b:a", "128k", out.toString()));
            r = run(c2);
            ok = !r.startsWith("EXIT") && Files.exists(out) && Files.size(out) > 0;
        }
        if (!ok) {
            Files.deleteIfExists(out);
            if (!noVideoStream) pl.getLogger().warning("ffmpeg (audio): " + r.trim());
        }
        return ok;
    }

    private boolean ingestAudio(Path src, String name) {
        try {
            Path out = audioFile(false, name);
            if (!encodeAudio(src, out, false)) return false;
            tracks.put(name, new Track(name, probe(out)));
            makeChunks(out, chunkDir(false, name));
            return true;
        } catch (Exception e) {
            pl.getLogger().warning("Could not process " + src + ": " + e);
            return false;
        }
    }

    private boolean ingestVideo(Path src, String name) {
        try {
            int fps = Math.max(1, pl.getConfig().getInt("media.video-fps", 10));
            int mw = Math.max(128, pl.getConfig().getInt("media.video-max-width", 1024));
            Path dir = framesDir(name);
            deleteDir(dir);
            Files.createDirectories(dir);
            String r = run(List.of(ffmpeg(), "-nostdin", "-y", "-hide_banner", "-loglevel", "error",
                    "-protocol_whitelist", PROTOCOLS, "-format_whitelist", FORMATS, "-i", src.toString(), "-an", "-vf", "fps=" + fps + ",scale=min(" + mw + "\\,iw):-2:flags=bicubic",
                    "-q:v", "3", dir.resolve("%06d.jpg").toString()));
            int frames;
            try (Stream<Path> s = Files.list(dir)) { frames = (int) s.count(); }
            if (frames == 0) {
                pl.getLogger().warning("ffmpeg (frames): " + r.trim());
                return false;
            }
            double aspect = 16 / 9.0;
            try {
                var img = ImageIO.read(dir.resolve("000001.jpg").toFile());
                aspect = img.getWidth() / (double) img.getHeight();
            } catch (Exception ignored) {}
            boolean audio = encodeAudio(src, audioFile(true, name), true);
            if (audio) makeChunks(audioFile(true, name), chunkDir(true, name));
            videos.put(name, new Video(name, frames, fps, aspect, audio));
            return true;
        } catch (Exception e) {
            pl.getLogger().warning("Could not process " + src + ": " + e);
            return false;
        }
    }

    private double probe(Path f) {
        try {
            Matcher m = DURATION.matcher(run(List.of(ffmpeg(), "-nostdin", "-hide_banner", "-protocol_whitelist", PROTOCOLS, "-format_whitelist", FORMATS, "-i", f.toString())));
            if (m.find()) return Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Double.parseDouble(m.group(3));
        } catch (Exception ignored) {}
        return 180;
    }

    private static void deleteDir(Path d) throws IOException {
        if (!Files.isDirectory(d)) return;
        try (Stream<Path> s = Files.walk(d)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}

package dev.primordia.phonepack;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Keeps the mods of a phone's Primordia the newest ones (docs/phone-pack.md). Knows nothing of the game, so it is tested by itself.
 *
 * <p>The builds repository says what to have: the first line of {@code latest.txt} is Primordia's jar, and {@code phone/mods.txt}
 * gives checksums and any mod a phone needs besides. The jar itself is on that repository's GitHub Releases, each version under its own tag,
 * {@code v<version>}: what lies at its path in the repository is only {@link DesktopModLocator}'s small jar. A new set is only used once all of it is here and whole. Until then, and
 * whenever there is no internet, the last whole set stays in use.
 */
public final class Updater {
    /** What a phone has or should have: a file, where it is in the builds repository, and its checksum ("" if none is given). */
    record Mod(String path, String sha256) {
        String file() { return path.substring(path.lastIndexOf('/') + 1); }
    }

    private static final Pattern JAR = Pattern.compile("primordia-[A-Za-z0-9._-]+\\.jar");
    private static final Pattern LINE = Pattern.compile("([0-9a-f]{64})  ((?:builds|phone)/[A-Za-z0-9][A-Za-z0-9._+-]*\\.jar)");
    private static final String HAVE = "have.txt";
    private static final long MOST = 512L << 20;

    private final String from;
    private final String releases;
    private final boolean extras;
    private final Path folder;
    private final int timeoutMs;
    private final Consumer<String> log;

    /**
     * @param from the files of the builds repository
     * @param releases where its releases' files are
     * @param extras also the mods only phones need
     */
    public Updater(String from, String releases, boolean extras, Path folder, int timeoutMs, Consumer<String> log) {
        this.from = from.endsWith("/") ? from : from + "/";
        this.releases = releases.endsWith("/") ? releases : releases + "/";
        this.extras = extras;
        this.folder = folder;
        this.timeoutMs = timeoutMs;
        this.log = log;
    }

    /** The jars to play with, after fetching anything newer. Empty if this phone has never had a whole set. */
    public List<Path> update() {
        List<Mod> have = have();
        try {
            Files.createDirectories(folder);
            List<Mod> wanted = wanted();
            List<Mod> got = new ArrayList<>();
            for (Mod mod : wanted) got.add(fetch(mod, have));
            if (!got.equals(have)) {
                write(got);
                have = got;
            }
            tidy(have);
        } catch (IOException | RuntimeException e) {
            log.accept("Could not update, so the last whole version is used: " + e);
        }
        return have.stream().map(mod -> folder.resolve(mod.file())).toList();
    }

    private List<Mod> wanted() throws IOException {
        String jar = text("latest.txt").lines().findFirst().orElse("").strip();
        if (!JAR.matcher(jar).matches()) throw new IOException("latest.txt names no Primordia jar");
        Map<String, Mod> mods = new LinkedHashMap<>();
        mods.put("builds/" + jar, new Mod("builds/" + jar, ""));
        for (Mod mod : parse(text("phone/mods.txt"))) {
            // An older Primordia's line only means the list is behind: latest.txt decides which one is played.
            if (mods.containsKey(mod.path()) || extras && !JAR.matcher(mod.file()).matches()) mods.put(mod.path(), mod);
        }
        return List.copyOf(mods.values());
    }

    /** Checksum, two spaces, path, as sha256sum writes them. Anything else in the list is passed over. */
    private static List<Mod> parse(String list) {
        List<Mod> mods = new ArrayList<>();
        list.lines().forEach(line -> {
            var m = LINE.matcher(line.strip());
            if (m.matches()) mods.add(new Mod(m.group(2), m.group(1)));
        });
        return mods;
    }

    /** The last whole set, or nothing if any of it is missing or damaged. */
    private List<Mod> have() {
        Path list = folder.resolve(HAVE);
        if (!Files.isRegularFile(list)) return List.of();
        try {
            List<Mod> mods = parse(Files.readString(list));
            for (Mod mod : mods) {
                if (!sha256(folder.resolve(mod.file())).equals(mod.sha256())) throw new IOException(mod.file() + " is damaged");
            }
            return mods;
        } catch (IOException e) {
            log.accept("The version on this phone can't be used: " + e);
            return List.of();
        }
    }

    private void write(List<Mod> mods) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Mod mod : mods) text.append(mod.sha256()).append("  ").append(mod.path()).append('\n');
        Path part = folder.resolve(HAVE + ".part");
        Files.writeString(part, text);
        Files.move(part, folder.resolve(HAVE), StandardCopyOption.REPLACE_EXISTING);
    }

    private String address(Mod mod) {
        String file = mod.file();
        if (!JAR.matcher(file).matches()) return from + mod.path();
        return releases + "v" + file.substring("primordia-".length(), file.length() - ".jar".length()) + "/" + file;
    }

    private Mod fetch(Mod mod, List<Mod> have) throws IOException {
        for (Mod old : have) {
            if (old.path().equals(mod.path()) && (mod.sha256().isEmpty() || mod.sha256().equals(old.sha256()))) return old;
        }
        log.accept("Getting " + mod.file());
        Path part = folder.resolve(mod.file() + ".part");
        HttpURLConnection line = open(address(mod));
        long size = line.getContentLengthLong();
        if (size > MOST) throw new IOException(mod.file() + " is too big");
        try (InputStream in = line.getInputStream()) {
            Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            line.disconnect();
        }
        if (size >= 0 && Files.size(part) != size) throw new IOException(mod.file() + " came only in part");
        String sha256 = sha256(part);
        if (!mod.sha256().isEmpty() && !mod.sha256().equals(sha256)) throw new IOException(mod.file() + " is not the file it should be");
        whole(part.toFile());
        Files.move(part, folder.resolve(mod.file()), StandardCopyOption.REPLACE_EXISTING);
        log.accept("Got " + mod.file());
        return new Mod(mod.path(), sha256);
    }

    /** Checks every file in the jar by its own checksum: all there is to go by when the list gives none. */
    private static void whole(File jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar)) {
            byte[] buffer = new byte[1 << 16];
            for (var entries = zip.entries(); entries.hasMoreElements(); ) {
                ZipEntry entry = entries.nextElement();
                CRC32 sum = new CRC32();
                try (InputStream in = zip.getInputStream(entry)) {
                    for (int n; (n = in.read(buffer)) >= 0; ) sum.update(buffer, 0, n);
                }
                if (sum.getValue() != entry.getCrc()) throw new IOException(jar.getName() + " is damaged at " + entry.getName());
            }
        }
    }

    /** Old versions and broken downloads go. Only jars and .part files, and only in this folder, which is the updater's own. */
    private void tidy(List<Mod> keep) throws IOException {
        Set<String> names = new HashSet<>();
        for (Mod mod : keep) names.add(mod.file());
        List<Path> files;
        try (Stream<Path> list = Files.list(folder)) { files = list.toList(); }
        for (Path file : files) {
            String name = file.getFileName().toString();
            if (name.endsWith(".part") || name.endsWith(".jar") && !names.contains(name)) Files.deleteIfExists(file);
        }
    }

    private String text(String path) throws IOException {
        HttpURLConnection line = open(from + path);
        try (InputStream in = line.getInputStream()) {
            return new String(in.readNBytes(1 << 20), StandardCharsets.UTF_8);
        } finally {
            line.disconnect();
        }
    }

    private HttpURLConnection open(String address) throws IOException {
        HttpURLConnection line = (HttpURLConnection) URI.create(address).toURL().openConnection();
        line.setConnectTimeout(timeoutMs);
        line.setReadTimeout(timeoutMs);
        line.setUseCaches(false);
        if (line.getResponseCode() != 200) {
            line.disconnect();
            throw new IOException(address + " answered " + line.getResponseCode());
        }
        return line;
    }

    static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            new DigestInputStream(in, digest).transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

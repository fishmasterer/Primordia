package dev.primordia.core.save;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Zipped copies of a world's save files, taken before an upgrade step rewrites them. An upgrade bug is the one
 * failure a player can't recover from by playing on, so the files as they were on disk go into a zip first.
 *
 * <p>Pure Java so it is tested without the game. The game layer decides when to call it and which files count.
 */
public final class Backups {
    private Backups() {}

    /** The folder, inside the world folder, that holds the zips. */
    public static final String FOLDER = "primordia-backups";
    /** How many zips are kept; older ones are deleted after a new one is written. */
    public static final int KEEP = 10;

    /**
     * The files a Primordia backup holds, relative to the world folder: every world data file
     * ({@code data/primordia_*.dat}) and every player file ({@code playerdata/*.dat}, where player attachments live).
     */
    public static boolean isPrimordiaFile(String path) {
        if (path.startsWith("data/primordia_") && path.endsWith(".dat")) return true;
        return path.startsWith("playerdata/") && path.endsWith(".dat") && path.indexOf('/', "playerdata/".length()) < 0;
    }

    /**
     * Writes {@code <world>/primordia-backups/<name>.zip} with every file under {@code world} that {@code include}
     * accepts (paths relative to the world folder, with forward slashes), then deletes all but the newest
     * {@code keep} zips. Returns the zip written.
     */
    public static Path write(Path world, String name, Predicate<String> include, int keep) throws IOException {
        Path dir = world.resolve(FOLDER);
        Files.createDirectories(dir);
        Path zip = dir.resolve(name + ".zip");
        for (int n = 2; Files.exists(zip); n++) zip = dir.resolve(name + "-" + n + ".zip");
        List<Path> files = new ArrayList<>();
        try (Stream<Path> all = Files.walk(world)) {
            all.filter(Files::isRegularFile)
                    .filter(p -> !p.startsWith(dir))
                    .filter(p -> include.test(relative(world, p)))
                    .sorted()
                    .forEach(files::add);
        }
        Path part = dir.resolve(zip.getFileName() + ".part");
        try (OutputStream out = Files.newOutputStream(part); ZipOutputStream z = new ZipOutputStream(out)) {
            for (Path f : files) {
                z.putNextEntry(new ZipEntry(relative(world, f)));
                Files.copy(f, z);
                z.closeEntry();
            }
        }
        Files.move(part, zip);
        prune(dir, keep);
        return zip;
    }

    /** Deletes all but the newest {@code keep} zips in {@code dir} (by name, which starts with the time taken). */
    static void prune(Path dir, int keep) throws IOException {
        List<Path> zips;
        try (Stream<Path> s = Files.list(dir)) {
            zips = s.filter(p -> p.getFileName().toString().endsWith(".zip")).sorted(Comparator.comparing(Path::toString)).toList();
        }
        for (int i = 0; i < zips.size() - keep; i++) Files.deleteIfExists(zips.get(i));
    }

    private static String relative(Path world, Path p) {
        return world.relativize(p).toString().replace('\\', '/');
    }
}

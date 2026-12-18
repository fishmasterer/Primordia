package dev.primordia.neoforge.client.editor;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.ShareCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The player's kept creature designs: a name and a {@link ShareCode} each, in one text file in the game's config
 * folder, so they are there in every world on this computer. A design is a look only; using one goes through the
 * editor's Save like any other edit. Client-only and small: at most {@link #MAX} designs, newest first.
 */
public final class DesignLibrary {
    private DesignLibrary() {}

    public static final int MAX = 40;

    public record Design(String name, String code) {}

    private static List<Design> designs;

    private static Path file() {
        return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("primordia-designs.txt");
    }

    /** The kept designs, newest first. Read once, then held in memory. */
    public static List<Design> all() {
        if (designs == null) designs = read(file());
        return designs;
    }

    static List<Design> read(Path path) {
        List<Design> out = new ArrayList<>();
        try {
            if (Files.isRegularFile(path) && Files.size(path) < 1_000_000) {
                for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                    int tab = line.indexOf('\t');
                    if (tab <= 0 || out.size() >= MAX) continue;
                    String name = GenomeEdits.cleanName(line.substring(0, tab), ""), code = line.substring(tab + 1).trim();
                    if (!name.isEmpty() && ShareCode.looksLikeCode(code)) out.add(new Design(name, code));
                }
            }
        } catch (IOException | RuntimeException e) {
            // An unreadable file is an empty library; keeping a design writes a fresh one.
        }
        return out;
    }

    /** Keeps {@code g} under its name, replacing a design of the same name, and puts it first. False if it couldn't be written. */
    public static boolean keep(Genome g) {
        String name = GenomeEdits.cleanName(g.name(), "Design").replace('\t', ' ');
        List<Design> next = new ArrayList<>();
        next.add(new Design(name, ShareCode.encode(g)));
        for (Design d : all()) if (!d.name().equalsIgnoreCase(name) && next.size() < MAX) next.add(d);
        return write(next);
    }

    /** Drops the design at {@code index}. */
    public static boolean forget(int index) {
        List<Design> next = new ArrayList<>(all());
        if (index < 0 || index >= next.size()) return false;
        next.remove(index);
        return write(next);
    }

    private static boolean write(List<Design> next) {
        designs = next;
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            for (Design d : next) lines.add(d.name() + "\t" + d.code());
            Files.write(path, lines, StandardCharsets.UTF_8);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}

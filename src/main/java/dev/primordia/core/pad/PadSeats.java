package dev.primordia.core.pad;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/**
 * Which controllers the game windows on one computer hold, for splitscreen: every window is a game of its own and sees
 * every controller, so they agree through locked files in a folder they share. The system lets go of a lock when its game
 * ends, however it ends, so nothing is left over from a crash.
 */
public final class PadSeats implements AutoCloseable {
    private static final String WINDOW = "window-", PAD = "pad-";

    private final Path dir;
    private final String me = WINDOW + UUID.randomUUID();
    private final Held window;
    private Held pad;
    private String mine;

    private record Held(FileChannel channel, FileLock lock) {
        void close() {
            try {
                channel.close(); // and with it the lock
            } catch (IOException ignored) {
                // Nothing to do: the lock goes when the game ends.
            }
        }
    }

    public PadSeats(Path dir) throws IOException {
        this.dir = Files.createDirectories(dir);
        window = lock(dir.resolve(me));
        if (window == null) throw new IOException("can't lock " + dir.resolve(me));
    }

    /** The lock on a file, or null while another window has it. */
    private static Held lock(Path file) throws IOException {
        FileChannel c = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            FileLock l = c.tryLock();
            if (l != null) return new Held(c, l);
        } catch (OverlappingFileLockException ignored) {
            // Another holder in this same game.
        } catch (IOException e) {
            c.close();
            throw e;
        }
        c.close();
        return null;
    }

    /** Whether another window is open. Clears away what closed windows left. */
    public boolean others() {
        boolean any = false;
        try (var files = Files.newDirectoryStream(dir, WINDOW + "*")) {
            for (Path f : files) {
                if (f.getFileName().toString().equals(me)) continue; // opening our own again would drop its lock
                Held h = lock(f);
                if (h == null) {
                    any = true;
                    continue;
                }
                h.close();
                Files.deleteIfExists(f);
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            return any;
        }
        return any;
    }

    /** The controller this window holds, or null. */
    public String mine() {
        return mine;
    }

    /** Takes a controller for this window and lets go of the one it had. False, and nothing changes, if another window has it. */
    public boolean claim(String id) {
        if (id.equals(mine)) return true;
        try {
            Held h = lock(dir.resolve(PAD + UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8))));
            if (h == null) return false;
            release();
            pad = h;
            mine = id;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public void release() {
        if (pad != null) pad.close();
        pad = null;
        mine = null;
    }

    @Override
    public void close() {
        release();
        window.close();
        try {
            Files.deleteIfExists(dir.resolve(me));
        } catch (IOException ignored) {
            // The next window clears it away.
        }
    }
}

package dev.primordia.core;

import dev.primordia.core.voyage.ship.PieceHints;
import dev.primordia.core.voyage.ship.Rooms;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Dependency-free checks for the line a player reads while looking at a piece of a ship's rooms. Run with
 * {@code ./gradlew pieceLookTests}.
 */
public final class PieceLookTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        pieces();
        seats();
        words();
        System.out.println("Piece look tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void pieces() {
        for (Rooms.Piece p : PieceHints.spoken())
            check(p + " is found again by its block", PieceHints.piece(PieceHints.block(p)).equals(Optional.of(p)));
        check("the helm's block is ship_helm", PieceHints.block(Rooms.Piece.HELM).equals("ship_helm"));
        check("the gunner's desk's block is ship_gun_desk", PieceHints.block(Rooms.Piece.GUN_DESK).equals("ship_gun_desk"));
        for (Rooms.Piece p : new Rooms.Piece[]{Rooms.Piece.WALL, Rooms.Piece.WALL_LOW, Rooms.Piece.DECK, Rooms.Piece.DECK_COCKPIT, Rooms.Piece.LIGHT,
                Rooms.Piece.WINDOW, Rooms.Piece.LADDER, Rooms.Piece.CORE, Rooms.Piece.FREE}) {
            check(p + " has no line", !PieceHints.has(p));
            check(p + "'s block is not read as a piece with a line", PieceHints.piece(PieceHints.block(p)).isEmpty());
        }
        check("nothing has no line", !PieceHints.has(null));
        check("a block that isn't a ship's has no line", PieceHints.piece("stone").isEmpty() && PieceHints.piece(null).isEmpty() && PieceHints.piece("ship_").isEmpty());
        check("a block of another name that begins the same has no line", PieceHints.piece("ship_helmet").isEmpty() && PieceHints.piece("ship_locker").isEmpty());
        // Whatever answers to Use in the rooms has a line, so a new piece can't be forgotten: a piece is either spoken or listed here as quiet.
        java.util.Set<Rooms.Piece> quiet = java.util.EnumSet.of(Rooms.Piece.WALL, Rooms.Piece.WALL_LOW, Rooms.Piece.WALL_HIGH, Rooms.Piece.DECK,
                Rooms.Piece.DECK_COCKPIT, Rooms.Piece.DECK_CABIN, Rooms.Piece.DECK_HOLD, Rooms.Piece.DECK_ENGINE, Rooms.Piece.LIGHT, Rooms.Piece.WINDOW,
                Rooms.Piece.LADDER, Rooms.Piece.CORE, Rooms.Piece.FREE);
        for (Rooms.Piece p : Rooms.Piece.values()) check(p + " is either spoken or known to be quiet", PieceHints.has(p) != quiet.contains(p));
    }

    static void seats() {
        check("a seat before the helm reads as the helm", PieceHints.reads(Rooms.Piece.SEAT, Rooms.Piece.HELM) == Rooms.Piece.HELM);
        check("a seat before the dashboard reads as the dashboard", PieceHints.reads(Rooms.Piece.SEAT, Rooms.Piece.DASH) == Rooms.Piece.DASH);
        check("a seat before the engine console reads as the console", PieceHints.reads(Rooms.Piece.SEAT, Rooms.Piece.CONSOLE) == Rooms.Piece.CONSOLE);
        check("a seat before nothing reads as a seat", PieceHints.reads(Rooms.Piece.SEAT, null) == Rooms.Piece.SEAT);
        check("a seat before a wall reads as a seat", PieceHints.reads(Rooms.Piece.SEAT, Rooms.Piece.WALL) == Rooms.Piece.SEAT);
        check("a seat before the larder reads as a seat", PieceHints.reads(Rooms.Piece.SEAT, Rooms.Piece.LARDER) == Rooms.Piece.SEAT);
        check("the helm reads as the helm whatever is beside it", PieceHints.reads(Rooms.Piece.HELM, Rooms.Piece.DASH) == Rooms.Piece.HELM);
    }

    static void words() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (Rooms.Piece p : PieceHints.spoken()) {
            String at = "\"" + PieceHints.use(p) + "\": \"";
            int i = lang.indexOf(at);
            check(p + " has its words", i >= 0);
            if (i < 0) continue;
            String text = lang.substring(i + at.length(), lang.indexOf('\n', i));
            check(p + "'s words name the Use key once", text.indexOf("%s") >= 0 && text.indexOf("%s") == text.lastIndexOf("%s"));
            check(p + "'s words are short enough for a line under the crosshair", text.length() <= 60);
            check(p + "'s block has a name", lang.contains("\"block.primordia." + PieceHints.block(p) + "\": \""));
        }
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }
}

package dev.primordia.core;

import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.PieceHints;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipBoards;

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
        shelf();
        walls();
        System.out.println("Piece look tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** What the Larder's door shows of what is in it. */
    static void shelf() {
        var none = dev.primordia.core.voyage.ship.LarderShelf.of(java.util.Arrays.asList("", null, ""), java.util.List.of(0, 0, 0));
        check("an empty larder has its slots and no rows", none.used() == 0 && none.slots() == 3 && none.rows().isEmpty() && none.full() == 0);
        var some = dev.primordia.core.voyage.ship.LarderShelf.of(java.util.List.of("a:bread", "a:fish", "a:bread", "", "a:pie", "a:roast", "a:berry"), java.util.List.of(3, 9, 4, 0, 1, 2, 9));
        check("slots in use are counted, not kinds", some.used() == 6 && some.slots() == 7);
        check("the same food in two slots is one row", some.rows().stream().filter(r -> r.item().equals("a:bread")).count() == 1 && some.rows().stream().anyMatch(r -> r.item().equals("a:bread") && r.count() == 7));
        check("the most comes first, and ties go by name", some.rows().get(0).item().equals("a:berry") && some.rows().get(1).item().equals("a:fish") && some.rows().get(2).item().equals("a:bread"));
        check("no more rows than the door holds", some.rows().size() == dev.primordia.core.voyage.ship.LarderShelf.ROWS);
        check("a stack of none, or a name too long to send, is no food", dev.primordia.core.voyage.ship.LarderShelf.of(java.util.List.of("a:bread", "x".repeat(200)), java.util.List.of(0, 5)).used() == 0);
        check("fewer counts than slots is read as none there", dev.primordia.core.voyage.ship.LarderShelf.of(java.util.List.of("a:bread", "a:fish"), java.util.List.of(2)).used() == 1);
        check("more used than slots is held to the slots", new dev.primordia.core.voyage.ship.LarderShelf(12, 9, java.util.List.of()).used() == 9 && new dev.primordia.core.voyage.ship.LarderShelf(-1, -4, java.util.List.of()).slots() == 0);
        check("how full it is", Math.abs(some.full() - 6 / 7.0) < 1e-9);
    }

    /** What is fixed to a wall says what Use does, and only where it does something and can be seen. */
    static void walls() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (Inside.Detail d : Inside.Detail.values()) for (Inside i : Inside.values()) {
            Optional<String> use = PieceHints.use(i, d);
            use.ifPresent(k -> check(d + "'s words are there", lang.contains("\"" + k + "\": \"%s: ")));
            check(d + " by " + i + " answers to Use or not", use.isPresent() == (d == Inside.Detail.CARGO || d == Inside.Detail.OUTSIDE || d == Inside.Detail.BURST || d == Inside.Detail.LOCKER && i != Inside.PLAIN));
        }
        for (var h : dev.primordia.core.voyage.Hazard.values()) check(h + " has what keeps it off, for the door's screen", lang.contains("\"primordia.ui.voyage.panel.outside.need." + h.id + "\"") && lang.contains("\"primordia.ui.voyage.hazard." + h.id + "\""));
        for (var p : dev.primordia.core.voyage.ship.PowerSystem.values()) check(p + " has its words for the Engine room", lang.contains("\"primordia.ui.voyage.panel.board.out." + p.id() + "\""));

        var health = java.util.stream.IntStream.range(0, 9).mapToObj(i -> new ShipBoards.Health("n" + i, 90 - i * 10)).toList();
        var stops = java.util.stream.IntStream.range(0, 5).mapToObj(i -> new ShipBoards.Stop("w" + i, i)).toList();
        ShipBoards b = new ShipBoards("Hush", false, java.util.List.of(), dev.primordia.core.voyage.ship.LarderShelf.EMPTY, stops, 3, 1, 5, java.util.List.of("a", "b", "c"), health, java.util.List.of(0, 2, 0, 0, 1), java.util.List.of());
        check("the worst hurt come first, as many as fit", b.crew().size() == ShipBoards.CREW && b.crew().get(0).share() == 10);
        check("the last worlds are kept, the newest last", b.journey().size() == ShipBoards.STOPS && b.journey().getLast().world().equals("w4"));
        check("the first system without power is named", b.out().equals(Optional.of(dev.primordia.core.voyage.ship.PowerSystem.SHIELD)) && ShipBoards.EMPTY.out().isEmpty());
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
                Rooms.Piece.LADDER, Rooms.Piece.CORE, Rooms.Piece.FREE,
                Rooms.Piece.STEP, Rooms.Piece.SCREENS, Rooms.Piece.OVERHEAD, Rooms.Piece.PILLAR, Rooms.Piece.RAIL);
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

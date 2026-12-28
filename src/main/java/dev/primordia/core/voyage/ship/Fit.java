package dev.primordia.core.voyage.ship;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * One thing that stands inside a module, at a place of its own: its file's {@code "fit"} is its whole inside, so that each part
 * can have one like no other's. A module without a {@code fit} is fitted out by the rules in {@link Rooms}.
 *
 * <p>Places are blocks counted from the module's left, bottom and back corner, walls included: a cell is {@link Rooms#ACROSS}
 * across and along and {@link Rooms#UP} up, and the first place in it is 1, 1, 1.
 *
 * @param to the wall it has its back to, or the way whoever sits at it looks; for a step, the way up
 */
public record Fit(Rooms.Piece piece, int x, int y, int z, Side to) {
    /** What can be put in a file: the furniture, and what makes a way between a module's own decks. */
    private static final Set<Rooms.Piece> MAY = EnumSet.of(Rooms.Piece.HELM, Rooms.Piece.DASH, Rooms.Piece.SEAT, Rooms.Piece.LADDER, Rooms.Piece.STEP, Rooms.Piece.FREE,
            Rooms.Piece.SCREENS, Rooms.Piece.OVERHEAD, Rooms.Piece.PILLAR, Rooms.Piece.RAIL, Rooms.Piece.COUNTER, Rooms.Piece.CABINET, Rooms.Piece.TABLE, Rooms.Piece.COUCH,
            Rooms.Piece.NEST, Rooms.Piece.BUNK, Rooms.Piece.LARDER, Rooms.Piece.STOVE, Rooms.Piece.BENCH, Rooms.Piece.GUN_DESK, Rooms.Piece.MEDIC, Rooms.Piece.ENGINE_BOARD,
            Rooms.Piece.STUDY_BENCH, Rooms.Piece.CHART_TABLE, Rooms.Piece.PLANTER, Rooms.Piece.BAY);

    /** Reads a module's {@code "fit"}: rows of a piece, its three numbers and a side. Empty without one. */
    static List<Fit> read(JsonObject o, ModuleKind kind, ModuleVariant.Size size) {
        if (!o.has("fit")) return List.of();
        List<Fit> out = new ArrayList<>();
        Set<Rooms.Spot> taken = new java.util.HashSet<>();
        for (JsonElement e : o.getAsJsonArray("fit")) {
            JsonArray a = e.getAsJsonArray();
            String word = a.get(0).getAsString();
            Rooms.Piece piece = Optional.of(word).flatMap(w -> MAY.stream().filter(p -> p.name().toLowerCase(Locale.ROOT).equals(w)).findFirst())
                    .orElseThrow(() -> new IllegalArgumentException("nothing called \"" + word + "\" can be fitted in a room"));
            Fit f = new Fit(piece, a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt(), Side.byId(a.get(4).getAsString()).orElseThrow(() -> new IllegalArgumentException("unknown side in " + a)));
            if (f.x < 1 || f.y < 1 || f.z < 1 || f.x >= size.wide() * Rooms.ACROSS || f.y >= size.high() * Rooms.UP || f.z >= size.length() * Rooms.ACROSS)
                throw new IllegalArgumentException(a + " is not inside its module");
            if (f.to.y != 0) throw new IllegalArgumentException(a + " must look along the floor");
            if (f.y % Rooms.UP == 0 && piece != Rooms.Piece.FREE && piece != Rooms.Piece.LADDER && piece != Rooms.Piece.STEP) throw new IllegalArgumentException(a + " is in a deck");
            if (!taken.add(new Rooms.Spot(f.x, f.y, f.z))) throw new IllegalArgumentException("two things at one place: " + a);
            out.add(f);
        }
        if (kind == ModuleKind.COCKPIT && out.stream().filter(f -> f.piece == Rooms.Piece.HELM).count() != 1) throw new IllegalArgumentException("a cockpit that is fitted out needs one helm");
        return List.copyOf(out);
    }

    /** Where it is in the ship's rooms, with its module placed so. */
    public Rooms.Spot in(ShipLayout.Placed p) {
        int across = p.flip() ? Rooms.ACROSS - x : x, along = z;
        for (int i = 0; i < p.turn(); i++) {
            int was = across;
            across = along;
            along = Rooms.ACROSS - was;
        }
        return new Rooms.Spot((p.x() - Rooms.CELL_X) * Rooms.ACROSS + across, p.y() * Rooms.UP + y, (p.z() - Rooms.CELL_Z) * Rooms.ACROSS + along);
    }

    Side to(ShipLayout.Placed p) {
        return to.placed(p.turn(), p.flip());
    }
}

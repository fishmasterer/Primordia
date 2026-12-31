package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.AtlasNationPayload;
import dev.primordia.neoforge.network.AtlasNationPayload.Role;

import java.util.Locale;
import java.util.Optional;

/** The nation the Atlas is turned to: what stands out for it, and what is said of it (docs/atlas.md). */
record AtlasNation(AtlasNationPayload of) {
    /** What it has to do with a place. */
    Optional<Role> role(int x, int z) {
        return of.places().stream().filter(p -> p.x() == x && p.z() == z).map(AtlasNationPayload.Place::role).findFirst();
    }

    /** Whether a place is what its move is for. */
    boolean target(int x, int z) { return of.move().filter(m -> m.x() == x && m.z() == z).isPresent(); }

    boolean lit(int x, int z) { return target(x, z) || role(x, z).isPresent(); }

    /** Its colour, light enough for words. */
    int ink() { return Tidepool.mix(0xFF000000 | of.colour(), 0xFFFFFFFF, 0.3); }

    int colour(int x, int z) {
        return target(x, z) ? PlaceScreen.GOLD : role(x, z).map(r -> switch (r) {
            case SEAT -> ink();
            case CITY -> PlaceScreen.WHITE;
            case FRIEND -> PlaceScreen.GOOD;
            case ENEMY -> PlaceScreen.BAD;
        }).orElse(PlaceScreen.WHITE);
    }

    /** What stands under a place's name. */
    String under(int x, int z, boolean narrow) {
        String small = narrow ? ".short" : "";
        if (target(x, z)) return Tidepool.tr((of.move().orElseThrow().first() ? "atlas.nation.target.first" : "atlas.nation.target") + small);
        return role(x, z).map(r -> r == Role.SEAT ? Tidepool.tr("atlas.nation.seat" + small, of.way().displayName) : Tidepool.tr("atlas.nation." + r.name().toLowerCase(Locale.ROOT) + (r == Role.ENEMY ? small : ""))).orElse("");
    }

    int underColour(int x, int z) {
        return target(x, z) ? ink() : role(x, z).filter(r -> r == Role.SEAT).isPresent() ? Tidepool.mix(of.way().colour(), 0xFFFFFFFF, 0.3) : PlaceScreen.SOFT;
    }

    /** The bar over its target: the way it goes, and how far it is. */
    Optional<AtlasRace.Lead> lead(int x, int z) {
        return of.move().filter(m -> target(x, z)).map(m -> new AtlasRace.Lead(of.way(), m.points(), of.name(), of.colour(), false));
    }

    /** What it does, to be read after its name. */
    String does(boolean narrow) {
        String way = of.way().name().toLowerCase(Locale.ROOT);
        return of.move().map(m -> Tidepool.tr("atlas.nation." + (m.first() ? "comes." : "wants.") + way + (narrow ? ".short" : ""), m.target())).orElseGet(() -> Tidepool.tr("atlas.nation.quiet" + (narrow ? ".short" : "")));
    }

    /** Why, and what helps. */
    String why() {
        return of.move().map(m -> Tidepool.tr("atlas.nation.why." + m.why().name().toLowerCase(Locale.ROOT)) + " " + Tidepool.tr("atlas.nation.help"))
                .orElseGet(() -> Tidepool.tr("atlas.nation.leans." + of.way().name().toLowerCase(Locale.ROOT)));
    }

    /** When its move lands, or "" if none is known. */
    String when(boolean narrow) {
        return of.move().map(m -> m.days() == 0 ? Tidepool.tr("atlas.nation.now") : m.days() == 1 ? Tidepool.tr("atlas.nation.tomorrow" + (narrow ? ".short" : "")) : Tidepool.tr("atlas.nation.days" + (narrow ? ".short" : ""), m.days())).orElse("");
    }

    boolean early() { return of.move().filter(AtlasNationPayload.Move::early).isPresent(); }
}

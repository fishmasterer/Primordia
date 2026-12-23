package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;

import java.util.List;
import java.util.Set;

/**
 * The Lab ({@link RoomKind#LAB}): surveys a player makes while it is their ship pay {@link SurveyRules#LAB_MORE} more DNA
 * (paid with the first, so never twice), and its study bench reads the creatures aboard: where each came from and how
 * the survey of that world stands. It informs; it never surveys, so the lens is still used on the world itself.
 */
public final class Labs {
    private Labs() {}

    /** Whether the ship a player came in has a working Lab: the one they ride or stand in, else their own close by. */
    static boolean helps(ServerPlayer p) {
        return Cargo.shipOf(p).map(s -> s.stats().has(RoomKind.LAB)).orElse(false);
    }

    /** The study bench: a line for each creature aboard. */
    static void study(ServerPlayer p, ShipEntity ship) {
        List<Specimens.Specimen> aboard = Specimens.aboard(ship);
        if (aboard.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.lab.none", Math.round(SurveyRules.LAB_MORE * 100));
            return;
        }
        for (Specimens.Specimen s : aboard) {
            var planet = Planets.get(s.from());
            if (planet.isEmpty()) {
                Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.no_world", s.name());
                continue;
            }
            String species = EntityType.create(s.entity(), p.serverLevel()).filter(e -> e instanceof CreatureEntity).map(e -> (CreatureEntity) e)
                    .filter(c -> !c.isTame()).flatMap(CreatureEntity::genome).map(g -> g.id().toString()).orElse(null);
            List<String> ids = PlanetLife.speciesIds(p.serverLevel(), planet.get());
            if (species == null || !ids.contains(species)) {
                Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.tame", s.name());
                continue;
            }
            Set<String> firsts = PlanetLife.firsts(p, s.from());
            int n = SurveyRules.surveyed(firsts, ids);
            if (n >= ids.size()) Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.done", s.name(), planet.get().name());
            else Notify.chat(p, Notify.Tone.NOTE, "voyage.lab.specimen", s.name(), planet.get().name(), n, ids.size());
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsHelps(ServerPlayer p) {
        return helps(p);
    }
}

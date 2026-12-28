package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SyncCrownPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.List;

/** King of creatures, on the server (docs/crowns.md): each player's tally of the twelve lands, and the maps their Nest gives. */
public final class Crowns {
    private Crowns() {}

    /** How near a Nest of yours you ask it for a map. */
    private static final double AT_NEST = 16;
    /** Between two maps, for each takes a long look over the land. */
    private static final int MAP_EVERY = 100;
    private static final String MAP = "crown_map";
    /** What the Nest teaches somebody who has nothing that lets them stay under water. */
    public static final String GILLS = "primordia:gill_slits";

    /** Whether this player may still win it: a Creature with no Totem of their own. A friend's tribe closes nothing. */
    public static boolean open(ServerPlayer p) { return Stage.CREATURE.equals(Stages.current(p)); }

    /** What this player has dealt with, with the land a save from before the lands were kept only tells by its map. */
    public static Hunts hunts(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        var g = d.goals();
        if (!g.apexDealt() || !g.hasLair() || !g.hunts().dealt().isEmpty()) return g.hunts();
        var level = p.server.overworld();
        ApexDesigns.Lair old = ApexDesigns.Lair.of(level.getBiome(new BlockPos(g.lairX(), level.getSeaLevel(), g.lairZ())));
        if (old == null) return g.hunts();
        Hunts known = g.hunts().withDealt(old.name());
        Evolution.set(p, d.withGoals(g.withHunts(known)));
        return known;
    }

    /** After an apex is dealt with: the twelfth makes a king, if they are still a Creature. */
    static void check(ServerPlayer p) {
        Hunts h = hunts(p);
        if (!h.crown().isEmpty() || !open(p) || !Crown.complete(h.dealt())) return;
        var kind = Crown.route(h.befriended().size(), h.defeated().size());
        EvolutionData d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withHunts(h.withCrown(kind.name()))));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        Notify.event(p, "creature", "progress.crown.king");
    }

    // ---- the Journal's page --------------------------------------------------------------------------------------

    /** Empty until the first apex is dealt with. */
    public static Crown.Page page(ServerPlayer p) {
        if (!Evolution.get(p).goals().apexDealt()) return Crown.Page.NONE;
        Hunts h = hunts(p);
        Elements.Body body = PlayerElements.body(p);
        List<Crown.Row> rows = new ArrayList<>();
        for (Crown.Land l : Crown.Land.values())
            rows.add(new Crown.Row(l, Crown.state(l, h.befriended(), h.defeated(), h.dealt()), ApexDesigns.Lair.valueOf(l.name()).open(body), h.on() && h.land().equals(l.name())));
        boolean offered = open(p) && !knowsWater(p) && !h.dealt().contains(Crown.Land.REEF.name());
        return new Crown.Page(rows, open(p), h.crown(), atNest(p), offered ? GILLS : "", Crown.OFFER_DNA);
    }

    /** Whether this body, or a part they know, lets them stay under water. */
    private static boolean knowsWater(ServerPlayer p) {
        return PlayerElements.body(p).canStay(Dwelling.WATER) || Evolution.get(p).unlockedParts().stream().map(PartDataLoader.INSTANCE::get)
                .anyMatch(d -> d.isPresent() && (d.get().abilities().contains(Abilities.GILLS) || d.get().abilities().contains(Abilities.SEALED)));
    }

    private static boolean atNest(ServerPlayer p) {
        return NestLedger.nearest(p).filter(at -> at.dimension().equals(p.level().dimension()) && at.pos().closerToCenterThan(p.position(), AT_NEST)).isPresent();
    }

    public static void send(ServerPlayer p) { Net.send(p, new SyncCrownPayload(page(p))); }

    // ---- what the Nest gives -------------------------------------------------------------------------------------

    /** Asked for on the page: the map to this land's lair. */
    public static void askMap(ServerPlayer p, Crown.Land land) {
        if (!asks(p)) return;
        if (hunts(p).dealt().contains(land.name())) return;
        if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.crown.overworld");
            return;
        }
        if (!WorldClock.tryCooldown(p.server, MAP, p.getUUID(), MAP_EVERY)) return;
        ApexDesigns.Lair lair = ApexDesigns.Lair.valueOf(land.name());
        if (Goals.mapTo(p, List.of(lair), "progress.crown.map")) send(p);
        else Notify.bar(p, Notify.Tone.NOTE, "progress.crown.far", lair.where);
    }

    /** Asked for on the page: the part that lets a body stay under water, for DNA. */
    public static void askPart(ServerPlayer p) {
        if (!asks(p) || knowsWater(p)) return;
        var left = Evolution.get(p).spend(Crown.OFFER_DNA);
        if (left.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.crown.dna", Crown.OFFER_DNA);
            return;
        }
        Evolution.set(p, left.get());
        Progression.unlockPart(p, GILLS);
        send(p);
    }

    private static boolean asks(ServerPlayer p) {
        if (!open(p) || !Evolution.get(p).goals().apexDealt()) return false;
        if (atNest(p)) return true;
        Notify.bar(p, Notify.Tone.NOTE, "progress.crown.at_nest");
        return false;
    }

    /** Cleared between game tests. */
    static void reset() { WorldClock.cooldowns().clearKind(MAP); }
}

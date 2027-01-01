package dev.primordia.neoforge.progress;

import dev.primordia.api.event.PlayerProgressEvent;
import dev.primordia.api.event.RaidEvent;
import dev.primordia.api.event.VehicleEvent;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.journal.Chronicle;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.stage.Transitions;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.voyage.Deeds;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the badges and feats of the stages before Voyage count (docs/badges.md; rules {@link StageBadges}). Nearly all of it is
 * kept by the game already, in the player's journal and body and in their tribe and town, so a world from before the badges has
 * them too. {@link Deeds} asks every few seconds, keeps the most of each and pays the tiers.
 */
public final class StageDeeds {
    private StageDeeds() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((RaidEvent.End e) -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(e.getOwner());
            if (p != null && (e.getOutcome().equals("DEFENDED") || e.getOutcome().equals("CALMED"))) Journals.tally(p, JournalExtras.RAIDS_HELD);
        });
        NeoForge.EVENT_BUS.addListener((VehicleEvent.Built e) -> {
            MinecraftServer server = e.getVehicle().getServer();
            if (server == null || e.getTown() == null) return;
            TownSavedData.get(server).get(e.getTown()).ifPresent(t -> {
                for (UUID m : RivalCities.members(server, t)) {
                    ServerPlayer p = server.getPlayerList().getPlayer(m);
                    if (p != null) Journals.tally(p, JournalExtras.VEHICLES_BUILT);
                }
            });
        });
        NeoForge.EVENT_BUS.addListener(StageDeeds::stageDone);
    }

    /** What each badge counts for this player now. A count may fall again, as when a city is lost. */
    public static Map<String, Integer> counts(ServerPlayer p) {
        Map<String, Integer> out = new LinkedHashMap<>();
        Journal j = Journals.get(p);
        EvolutionData d = Evolution.get(p);
        JournalExtras x = j.extras();
        if (Stages.isSpawnling(p)) {
            var food = TidePool.data(p).food();
            out.put(StageBadges.POOL_FED, food.plant() + food.meat());
        }
        out.put(StageBadges.POOL_HUNTS, x.tally(JournalExtras.POOL_HUNTS));
        out.put(StageBadges.SPECIES_MET, j.species().size());
        out.put(StageBadges.SPECIES_FRIENDS, (int) j.species().values().stream().filter(r -> r.befriended() > 0).count());
        out.put(StageBadges.SPECIES_HUNTED, (int) j.species().values().stream().filter(r -> r.hunted() > 0).count());
        out.put(StageBadges.PARTS_FOUND, (int) d.unlockedParts().stream().filter(id -> !dev.primordia.core.genome.CoatPatterns.isUnlock(id)).map(PartTiers::baseOf).distinct().count());
        out.put(StageBadges.FOSSILS_DUG, x.tally(JournalExtras.FOSSILS));
        out.put(StageBadges.LANDS_SEEN, d.visitedBiomes().size());
        out.put(StageBadges.CROWN_LANDS, d.goals().hunts().dealt().size());
        out.put(StageBadges.NEST_RAIDS, x.tally(JournalExtras.RAIDS_HELD));
        out.put(StageBadges.VEHICLES_BUILT, x.tally(JournalExtras.VEHICLES_BUILT));
        int old = 0, alphas = 0, giants = 0;
        for (Chronicle.Entry e : j.chronicle().entries()) if (e.kind() == Chronicle.Kind.BEAST) switch (e.detail()) {
            case "alpha" -> alphas++;
            case "giant" -> giants++;
            case "apex" -> { }
            default -> old++; // the Old One: its line says how many beat it
        }
        out.put(StageBadges.OLD_ONE, old);
        out.put(StageBadges.ALPHAS, alphas);
        out.put(StageBadges.GIANTS, giants);
        int beaten = won(j, true);
        out.put(StageBadges.RIVALS_BEATEN, beaten);
        out.put(StageBadges.RIVALS_FRIENDS, won(j, false));
        Tribe t = Tribes.teamTribe(p).orElse(null);
        if (t != null) {
            out.put(StageBadges.TRIBE_SIZE, Math.max(t.population(), t.peak()));
            out.put(StageBadges.HUTS_BUILT, t.finishedHuts());
        }
        RivalCities.townOf(p.server, p.getUUID()).ifPresent(town -> {
            out.put(StageBadges.TOWN_LEVEL, town.level());
            List<HeldKind> cities = Deeds.cities(p);
            out.put(StageBadges.CITIES_FORCE, count(cities, HeldKind.OCCUPIED));
            out.put(StageBadges.CITIES_INFLUENCE, count(cities, HeldKind.KINDRED));
            out.put(StageBadges.CITIES_TRADE, count(cities, HeldKind.PARTNER));
        });
        return out;
    }

    private static int count(List<HeldKind> cities, HeldKind how) {
        return (int) cities.stream().filter(how::equals).count();
    }

    /** The rival tribes a chief's chronicle says they won, by force or by friendship. */
    private static int won(Journal j, boolean force) {
        String raid = RivalTribe.Route.RAID.name().toLowerCase(java.util.Locale.ROOT);
        return (int) j.chronicle().entries().stream().filter(e -> e.kind() == Chronicle.Kind.RIVAL && e.detail().equals(raid) == force).count();
    }

    // ---- feats -------------------------------------------------------------------------------------------------

    /** A feat done: once, and never in Creative. */
    public static void feat(ServerPlayer p, StageBadges.Feat f) {
        if (!p.gameMode.isCreative()) Transitions.award(p, f.path());
    }

    static void stageDone(PlayerProgressEvent.StageCompleted e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Journal j = Journals.get(p);
        switch (e.getStage()) {
            case Stage.CREATURE -> StageBadges.creature(j.extras().tally(JournalExtras.DEATHS), Evolution.get(p).predatorActs()).forEach(f -> feat(p, f));
            case Stage.TRIBE -> Tribes.ledBy(p).flatMap(t -> StageBadges.tribe(won(j, false), won(j, true), RivalSavedData.get(p.server).of(t.id()).size())).ifPresent(f -> feat(p, f));
            default -> { }
        }
    }
}

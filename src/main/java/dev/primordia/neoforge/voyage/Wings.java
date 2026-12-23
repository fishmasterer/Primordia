package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Jobs for two ships ({@link EmpireJob.Kind#crew}), each flown by someone of the town. An <b>armada</b>: with two of
 * them at the star its Corsairs come in two waves, more of them for more ships. A <b>sweep</b>: three stars, each flown
 * past with two ships side by side for a few seconds, in any order. Each wave and each star pays a part at once to
 * everyone aboard those ships, so whoever hands the job in, nobody goes without. Only what is done is saved: a wave
 * left half fought comes again whole.
 */
public final class Wings {
    private Wings() {}

    /** An armada's wave under way. */
    private static final class Wave {
        final List<Voids.CorsairEntity> ships = new ArrayList<>();
        int seconds, alone;
    }

    private static final ServerScoped<Map<String, Wave>> waves = ServerScoped.of(HashMap::new); // memory-only: a restart calls it off and it comes again
    /** When a job's next wave may come, in ticks of the world clock. */
    private static final ServerScoped<Map<String, Long>> rest = ServerScoped.of(HashMap::new); // memory-only: a wait of a minute or two
    /** Seconds two ships have flown side by side, by job and star. */
    private static final ServerScoped<Map<String, Integer>> beside = ServerScoped.of(HashMap::new); // memory-only: a few seconds

    static void register() {
        WorldClock.every(20, Wings::second);
    }

    // ---- who can ----------------------------------------------------------------------------------------------

    /** Those of a town online who have a ship and may fly it: one alone is never asked for two ships. */
    static int pilots(MinecraftServer server, UUID town) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return 0;
        return (int) RivalCities.members(server, t).stream().map(u -> server.getPlayerList().getPlayer(u))
                .filter(p -> p != null && Voyage.mayPilot(p) && Voyage.Data.get(server).ship(p.getUUID()).isPresent()).count();
    }

    /** Those of a town flying a whole ship at a star now. */
    private static List<ServerPlayer> flying(MinecraftServer server, UUID town, int star) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (Jumps.piloting(p).filter(s -> !s.crippled()).isPresent() && Voyage.town(p).filter(t -> t.id().equals(town)).isPresent() && Galaxies.at(p).address() == star) out.add(p);
        return out;
    }

    /** The largest company among them: those within this far of one of them, itself included. */
    private static List<ServerPlayer> together(List<ServerPlayer> all, double reach) {
        List<ServerPlayer> best = List.of();
        for (ServerPlayer p : all) {
            List<ServerPlayer> near = all.stream().filter(o -> o.level() == p.level() && o.distanceTo(p) <= reach).toList();
            if (near.size() > best.size()) best = near;
        }
        return best.size() >= CrewRules.SHIPS ? best : List.of();
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    private static void second(MinecraftServer server) {
        Set<String> live = new java.util.HashSet<>();
        for (var e : List.copyOf(EmpireRealms.Data.get(server).boards.entrySet())) {
            int bar = e.getKey().indexOf('|');
            for (EmpireJob j : List.copyOf(e.getValue().open)) {
                if (!j.kind().crew() || j.done() >= j.need()) continue;
                UUID town = UUID.fromString(e.getKey().substring(0, bar));
                String giver = e.getKey().substring(bar + 1), key = e.getKey() + "|" + j.kind().id + "|" + j.target();
                live.add(key);
                if (j.kind() == EmpireJob.Kind.ARMADA) armada(server, town, giver, j, key);
                else sweep(server, town, giver, j, key);
            }
        }
        for (String gone : List.copyOf(waves.get().keySet())) if (!live.contains(gone)) end(gone, 0L); // done or dropped
        rest.get().keySet().retainAll(live);
    }

    private static void armada(MinecraftServer server, UUID town, String giver, EmpireJob j, String key) {
        int star = Integer.parseInt(j.target());
        long now = WorldClock.now(server);
        List<ServerPlayer> there = flying(server, town, star);
        Wave w = waves.get().get(key);
        if (w == null) {
            List<ServerPlayer> crew = together(there, CrewRules.FIGHT_REACH);
            if (now < rest.get().getOrDefault(key, 0L)) return;
            if (crew.isEmpty()) {
                if (!there.isEmpty() && now / 20 % 30 == 0) for (ServerPlayer p : there) {
                    if (there.size() < CrewRules.SHIPS) Notify.bar(p, Notify.Tone.NOTE, "voyage.armada.alone");
                    else Notify.bar(p, Notify.Tone.NOTE, "voyage.sweep.closer", CrewRules.FIGHT_REACH);
                }
                return;
            }
            w = new Wave();
            for (ServerPlayer p : crew) for (Voids.CorsairEntity c : Voids.corsairs(p, CrewRules.wave(j.done(), crew.size()), false, null)) {
                c.raiding = true; // it fights to the end: no wave is won by waiting for it to go
                w.ships.add(c);
            }
            if (w.ships.isEmpty()) return;
            waves.get().put(key, w);
            for (ServerPlayer p : aboard(crew)) Notify.news(p, Notify.Tone.DANGER, "voyage.armada.wave", j.done() + 1, j.need(), w.ships.size());
            return;
        }
        w.alone = there.isEmpty() ? w.alone + 1 : 0;
        boolean away = w.ships.stream().anyMatch(c -> c.isRemoved() && !c.isDeadOrDying()); // went with its chunk: not beaten
        if (away || w.alone >= CrewRules.ALONE_SECONDS || ++w.seconds >= CrewRules.WAVE_LASTS) {
            end(key, now + CrewRules.WAVE_AGAIN * 20L);
            told(server, town, Notify.Tone.NOTE, "voyage.armada.off", name(server, star));
            return;
        }
        if (w.ships.stream().anyMatch(c -> !c.isDeadOrDying())) return;
        if (there.isEmpty()) return; // the last of them fell as the ships did: whoever flies again there first is paid
        end(key, now + CrewRules.WAVE_PAUSE * 20L);
        step(server, town, giver, j, j, there);
    }

    private static void sweep(MinecraftServer server, UUID town, String giver, EmpireJob j, String key) {
        String[] stars = j.target().split("\\|");
        for (int i = 0; i < stars.length; i++) {
            if ((j.base() & 1 << i) != 0) continue;
            String at = key + "#" + i;
            List<ServerPlayer> there = flying(server, town, Integer.parseInt(stars[i])), crew = together(there, CrewRules.BESIDE);
            if (crew.isEmpty()) {
                beside.get().remove(at);
                if (there.size() >= CrewRules.SHIPS) there.forEach(p -> Notify.bar(p, Notify.Tone.NOTE, "voyage.sweep.closer", CrewRules.BESIDE));
                continue;
            }
            int n = beside.get().merge(at, 1, Integer::sum);
            if (n < CrewRules.BESIDE_SECONDS) {
                for (ServerPlayer p : crew) Notify.bar(p, Notify.Tone.NEWS, "voyage.sweep.beside", CrewRules.BESIDE_SECONDS - n);
                continue;
            }
            beside.get().remove(at);
            step(server, town, giver, j, j.withBase(j.base() | 1 << i), crew);
            return;
        }
    }

    /** One more wave beaten or star flown past: it counts, and pays its part to everyone aboard. */
    private static void step(MinecraftServer server, UUID town, String giver, EmpireJob was, EmpireJob now, List<ServerPlayer> pilots) {
        EmpireJob next = now.counted(1);
        Jobs.change(server, town, giver, was::equals, j -> next);
        Set<ServerPlayer> all = aboard(pilots);
        all.removeIf(p -> Voyage.town(p).filter(t -> t.id().equals(town)).isEmpty()); // a guest aboard is not of the town
        Crews.flewTogether(all);
        for (ServerPlayer p : all) {
            Money.earn(p, CrewRules.part(next), MoneyRules.JOB);
            if (next.done() < next.need()) Notify.news(p, Notify.Tone.NEWS, "voyage.job." + next.kind().id + "_part", next.done(), next.need(), Money.text(CrewRules.part(next)));
            else Notify.news(p, Notify.Tone.NEWS, "voyage.job.crew_done", Money.text(CrewRules.part(next)), Empires.get(giver).map(Empire::name).orElse(giver));
        }
    }

    /** Everyone aboard these pilots' ships. */
    private static Set<ServerPlayer> aboard(List<ServerPlayer> pilots) {
        Set<ServerPlayer> out = new LinkedHashSet<>(pilots);
        for (ServerPlayer p : pilots) if (p.getVehicle() instanceof ShipEntity s) out.addAll(Crews.aboard(s));
        return out;
    }

    private static void end(String key, long again) {
        Wave w = waves.get().remove(key);
        if (w != null) w.ships.stream().filter(c -> !c.isRemoved() && c.isAlive()).forEach(Entity::discard); // called off: nothing left to farm
        rest.get().put(key, again);
    }

    private static void told(MinecraftServer server, UUID town, Notify.Tone tone, String key, Object... args) {
        TownSavedData.get(server).get(town).ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), tone, key, args));
    }

    private static String name(MinecraftServer server, int star) {
        return Galaxies.galaxy(server).star(star).map(Star::name).orElse("?");
    }

    // ---- what is offered --------------------------------------------------------------------------------------

    /** Both kinds, among the stars a town knows nearest an empire's home; nothing while fewer than two of the town can fly. */
    static void offer(MinecraftServer server, UUID town, String giver, Star home, Set<Integer> known, List<EmpireJob> out) {
        if (pilots(server, town) < CrewRules.SHIPS) return;
        List<Star> near = known.stream().map(a -> Galaxies.galaxy(server).star(a)).flatMap(Optional::stream)
                .filter(s -> s.address() != home.address() && s.role() != Star.Role.CENTRE && s.role() != Star.Role.HOME && s.kind() != Star.Kind.BLACK_HOLE)
                .sorted(Comparator.comparingDouble(home::distance).thenComparingInt(Star::address)).limit(6).toList();
        if (near.isEmpty()) return;
        int first = Math.floorMod(giver.hashCode(), near.size());
        out.add(new EmpireJob(EmpireJob.Kind.ARMADA, String.valueOf(near.get(first).address()), 2, CrewRules.ARMADA_PAY, 8));
        if (near.size() < 3) return;
        List<String> three = new ArrayList<>();
        for (int i = 0; i < 3; i++) three.add(String.valueOf(near.get((first + i) % near.size()).address()));
        out.add(new EmpireJob(EmpireJob.Kind.SWEEP, String.join("|", three), 3, CrewRules.SWEEP_PAY, 7));
    }

    /** The stars a sweep has yet to fly past, by name; all of them once it is done. */
    static String left(MinecraftServer server, EmpireJob j) {
        String[] stars = j.target().split("\\|");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < stars.length; i++) if (j.done() >= j.need() || (j.base() & 1 << i) == 0) out.add(name(server, Integer.parseInt(stars[i])));
        return String.join(", ", out);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    /** The Corsairs of a town's armadas now. */
    public static List<Entity> forTestsWave(UUID town) {
        List<Entity> out = new ArrayList<>();
        waves.get().forEach((k, w) -> { if (k.startsWith(town.toString())) out.addAll(w.ships); });
        return out;
    }

    /** As if the wait for the next wave were over. */
    public static void forTestsRested(UUID town) {
        rest.get().keySet().removeIf(k -> k.startsWith(town.toString()));
    }

    public static void forTestsForget(UUID town) {
        for (String k : List.copyOf(waves.get().keySet())) if (k.startsWith(town.toString())) end(k, 0L);
        forTestsRested(town);
    }

    public static List<EmpireJob> forTestsOffer(MinecraftServer server, UUID town, String giver, Star home, Set<Integer> known) {
        List<EmpireJob> out = new ArrayList<>();
        offer(server, town, giver, home, known, out);
        return out;
    }
}

package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.JobChain;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * What makes an empire's job fail, and the six kinds that answer what happens in its worlds (brief J2): Defend, Strike,
 * Balance, Cull, Cheer and Round, with the chains of jobs ({@link JobChain}) one empire offers in turn.
 * <p>
 * A deadline's days are counted only at a dawn after someone of the town was online ({@link EmpireJob#dawn}). A job
 * that runs out of days, or is dropped at the hail, fails: the empire hears of it ({@link EmpireDeeds#JOB_FAILED}),
 * and a chain it was a step of ends.
 * <p>
 * Where Spore has turrets at a post to destroy, a Strike job here has a garrison to beat: posts have no turret block.
 */
public final class JobDeeds {
    private JobDeeds() {}

    /** A Defend job's pay: a part, and more for each raider that comes. */
    static final int DEFEND_PAY = 600, DEFEND_PAY_EACH = 300;
    /** A Cull job: how many must be brought down. */
    static final int CULL_NEED = 8;
    /** How many more than a Cull asked may be brought down before the species counts as ended there. */
    static final int CULL_SPARE = 2;
    /** A Cheer job's asks: a lot of a spice dropped there, small flowers planted there, or a record played there. */
    static final String CHEER_SPICE = "spice", CHEER_FLOWERS = "flowers", CHEER_MUSIC = "music";
    static final List<String> CHEER_ASKS = List.of(CHEER_SPICE, CHEER_FLOWERS, CHEER_MUSIC);
    static final int CHEER_FLOWERS_NEED = 8;
    /** A Balance job's three parts, as bits of its base. */
    static final int GRAZER = 1, HUNTER = 2, PLANT = 4;

    /** The towns someone of which was online since the last dawn. */
    private static final ServerScoped<Set<UUID>> seen = ServerScoped.of(HashSet::new); // memory-only: a restart loses at most a day's count
    private static final ServerScoped<long[]> lastDay = ServerScoped.of(() -> new long[]{-1}); // memory-only: the first tick after a start is no dawn
    /** When a job's raiders were last raised, by job: once a day. */
    /** Where flowers were planted for Cheer jobs, by dimension and spot. */
    private static final ServerScoped<Set<String>> planted = ServerScoped.of(HashSet::new); // memory-only: a restart may count a spot again
    private static final ServerScoped<Map<String, Long>> raised = ServerScoped.of(HashMap::new); // memory-only: a restart may raise them again that day

    static final com.mojang.serialization.Codec<JobChain.Step> STEP = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
            com.mojang.serialization.Codec.STRING.comapFlatMap(s -> EmpireJob.Kind.byId(s).map(com.mojang.serialization.DataResult::success)
                            .orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "unknown job " + s)), (EmpireJob.Kind k) -> k.id)
                    .fieldOf("kind").forGetter(JobChain.Step::kind),
            com.mojang.serialization.Codec.STRING.fieldOf("text").forGetter(JobChain.Step::text)
    ).apply(i, JobChain.Step::new));
    static final com.mojang.serialization.Codec<JobChain> CHAIN = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
            com.mojang.serialization.Codec.STRING.fieldOf("title").forGetter(JobChain::title),
            com.mojang.serialization.Codec.STRING.fieldOf("temperament").forGetter(JobChain::temperament),
            STEP.listOf().fieldOf("steps").forGetter(JobChain::steps),
            com.mojang.serialization.Codec.INT.optionalFieldOf("money", 0).forGetter(JobChain::money),
            com.mojang.serialization.Codec.INT.optionalFieldOf("standing", 0).forGetter(JobChain::standing)
    ).apply(i, JobChain::new));

    static void register() {
        JobChain.REGISTRY.validator((id, c, all, problem) -> {
            if (!c.problem().isEmpty()) problem.accept(c.problem());
        });
        dev.primordia.neoforge.content.ContentPipeline.register(dev.primordia.neoforge.content.ContentType.of("job_chains", CHAIN, JobChain.REGISTRY));
        WorldClock.everyPlayer(20, JobDeeds::second);
        WorldClock.every(20, JobDeeds::tick);
        NeoForge.EVENT_BUS.addListener((SpecimenEvent.Released e) -> {
            if (e.getPlayer().isPresent() && !e.isWreck() && e.getPlanet().isPresent()) released(e.getPlayer().get(), e.getCreature(), e.getPlanet().get());
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getSource().getEntity() instanceof ServerPlayer p) killed(p, e.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getPlacedBlock().is(BlockTags.SMALL_FLOWERS) && planted.get().add(Planets.dim(p.serverLevel()) + "|" + e.getPos().asLong()))
                cheered(p, CHEER_FLOWERS); // each spot once: a flower placed and broken again is one flower
        });
        // A job's raiders fight the job's town only, and only its people may fight them.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getEntity().level().isClientSide()) return;
            Entity by = e.getSource().getEntity();
            Optional<UUID> victimSide = Empires.jobTown(e.getEntity()), attackerSide = by == null ? Optional.empty() : Empires.jobTown(by);
            if (victimSide.isPresent() && !(by instanceof ServerPlayer q && member(q, victimSide.get()))) e.setCanceled(true);
            else if (attackerSide.isPresent() && !(e.getEntity() instanceof ServerPlayer q && member(q, attackerSide.get()))) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getLevel().getBlockState(e.getPos()).is(Blocks.JUKEBOX)
                    && e.getItemStack().has(DataComponents.JUKEBOX_PLAYABLE)) cheered(p, CHEER_MUSIC);
        });
    }

    // ---- days, and failing -------------------------------------------------------------------------------------

    private static void second(ServerPlayer p) {
        Voyage.town(p).ifPresent(t -> seen.get().add(t.id()));
        raids(p);
    }

    private static void tick(MinecraftServer server) {
        long day = WorldClock.day(server);
        long[] last = lastDay.get();
        if (last[0] == day) return;
        boolean first = last[0] < 0;
        last[0] = day;
        if (first || dev.primordia.neoforge.util.SharedTestWorld.is(server)) return; // tests run their own dawns
        dawn(server, Set.copyOf(seen.get()));
        seen.get().clear();
    }

    /** A dawn: each deadline of a town seen since the last loses a day, and a job out of days fails. */
    static void dawn(MinecraftServer server, Set<UUID> towns) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (var e : List.copyOf(d.boards.entrySet())) {
            UUID town = townOf(e.getKey());
            String giver = giverOf(e.getKey());
            if (town == null) continue;
            List<EmpireJob> open = e.getValue().open;
            for (EmpireJob j : List.copyOf(open)) {
                int i = open.indexOf(j);
                Optional<EmpireJob> next = j.dawn(towns.contains(town));
                if (next.isEmpty()) fail(server, town, giver, j, null, "voyage.job.failed_late");
                else if (!next.get().equals(j)) open.set(i, next.get());
                d.setDirty();
            }
        }
    }

    /** A player drops a job at the hail ({@code index} is its place in the list): it fails. */
    static boolean drop(ServerPlayer p, UUID town, String giver, int index) {
        List<EmpireJob> open = Jobs.open(p.server, town, giver);
        if (index < 0 || index >= open.size() || giver.equals(Jobs.TOWN)) return false;
        fail(p.server, town, giver, open.get(index), p, spared(p.server, town, open.get(index), p) ? "voyage.job.dropped_crew" : "voyage.job.dropped");
        return true;
    }

    /** Whether nobody minds a job being dropped: it takes two ships, and fewer than two of the town can fly now. */
    private static boolean spared(MinecraftServer server, UUID town, EmpireJob j, @Nullable ServerPlayer by) {
        return by != null && j.kind().crew() && Wings.pilots(server, town) < CrewRules.SHIPS;
    }

    /** A job fails: it goes, the empire minds (a Defend job twice over), and a chain it was a step of ends. */
    static void fail(MinecraftServer server, UUID town, String giver, EmpireJob j, @Nullable ServerPlayer by, String news) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.get(Empires.key(town, giver));
        if (b == null || !b.open.remove(j)) return;
        if (!j.chain().isEmpty()) b.chains.put(JobChain.idOf(j.chain()), b.chains.getOrDefault(JobChain.idOf(j.chain()), JobChain.State.NEW).failed(WorldClock.day(server)));
        d.setDirty();
        Empires.dismissJob(key(giver, j));
        if (!giver.equals(Jobs.TOWN) && !spared(server, town, j, by)) Standing.feel(server, town, giver, EmpireDeeds.JOB_FAILED, j.kind() == EmpireJob.Kind.DEFEND ? 2 : 1, by);
        String name = Empires.get(giver).map(Empire::name).orElse(giver);
        TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.DANGER, news, name,
                net.minecraft.network.chat.Component.translatable("primordia.msg.voyage.job.kind." + j.kind().id)));
    }

    // ---- raids for Defend and Strike ---------------------------------------------------------------------------

    /** The id a job's raiders carry: who gave it, its kind and its target. */
    static String key(String giver, EmpireJob j) {
        return giver + "|" + j.kind().id + "|" + j.target();
    }

    /**
     * Each second, for a player on a planet: a Defend job's raiders come on its last day, and a Strike's garrison
     * stands, once a day, while someone of the town is there.
     */
    private static void raids(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        String here = Planets.entryAt(p.level()).map(Map.Entry::getKey).orElse(null);
        if (town == null || here == null) return;
        MinecraftServer server = p.server;
        long today = WorldClock.day(server);
        for (var e : EmpireRealms.Data.get(server).boards.entrySet()) {
            if (!e.getKey().startsWith(town.id().toString())) continue;
            String giver = giverOf(e.getKey());
            for (EmpireJob j : e.getValue().open) {
                if (j.done() >= j.need() || (j.kind() != EmpireJob.Kind.DEFEND && j.kind() != EmpireJob.Kind.STRIKE)) continue;
                if (!part(j.target(), 0).equals(here) || (j.kind() == EmpireJob.Kind.DEFEND && !j.lastDay())) continue;
                if (foreignColony(server, town.id(), here)) continue; // no fighting over another town's colony
                String k = key(giver, j);
                if (Empires.raising(k) || raised.get().getOrDefault(k, -1L) == today) continue;
                raised.get().put(k, today);
                Empires.raise(p, p.serverLevel(), town, part(j.target(), 1), here, k).ifPresent(x ->
                        Notify.bar(p, Notify.Tone.DANGER, j.kind() == EmpireJob.Kind.DEFEND ? "voyage.job.raid_comes" : "voyage.job.garrison",
                                Empires.get(part(j.target(), 1)).map(Empire::name).orElse("?")));
            }
        }
    }

    /** A job's raiders were beaten: the job is done. A Strike's giver is glad of it, and its victim is not. */
    static void beaten(MinecraftServer server, UUID town, String job) {
        String giver = job.substring(0, job.indexOf('|'));
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.get(Empires.key(town, giver));
        if (b == null) return;
        for (int i = 0; i < b.open.size(); i++) {
            EmpireJob j = b.open.get(i);
            if (!key(giver, j).equals(job)) continue;
            b.open.set(i, j.counted(j.need()));
            d.setDirty();
            if (j.kind() == EmpireJob.Kind.STRIKE) {
                Standing.feel(server, town, giver, EmpireDeeds.SHARED_ENEMY);
                Standing.feel(server, town, part(j.target(), 1), EmpireDeeds.BUILDING_BROKEN);
            }
            TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.job.raid_beaten",
                    Empires.get(giver).map(Empire::name).orElse(giver)));
            return;
        }
    }

    // ---- Balance, Cull and Cheer -------------------------------------------------------------------------------

    /** A creature was set down: a grazer or a hunter for a Balance job on that planet. */
    static void released(ServerPlayer p, Entity creature, String planet) {
        boolean hunts;
        if (creature instanceof CreatureEntity c) hunts = c.diet().eatsMeat();
        else {
            Optional<Boolean> h = FoodWeb.hunts(BuiltInRegistries.ENTITY_TYPE.getKey(creature.getType()).toString());
            if (h.isEmpty()) return;
            hunts = h.get();
        }
        int bit = hunts ? HUNTER : GRAZER;
        balance(p, planet, bit);
    }

    /** A bit of a Balance job on this planet is done: one each of grazer, hunter and plant. */
    private static boolean balance(ServerPlayer p, String planet, int bit) {
        if (Voyage.town(p).map(t -> foreignColony(p.server, t.id(), planet)).orElse(true)) return false; // never a neighbour's food web
        return change(p, j -> j.kind() == EmpireJob.Kind.BALANCE && part(j.target(), 0).equals(planet) && (j.base() & bit) == 0, j -> {
            int base = j.base() | bit;
            return j.withBase(base).counted(Integer.bitCount(base) - j.done());
        }, "voyage.job.balance_part");
    }

    /** A creature died at a player's hand: one more for a Cull job of its species on that planet. */
    static void killed(ServerPlayer p, net.minecraft.world.entity.LivingEntity dead) {
        String planet = Planets.entryAt(dead.level()).map(Map.Entry::getKey).orElse(null);
        if (planet == null) return;
        String species = Specimens.species(dead);
        if (species.isEmpty()) return;
        Town town = Voyage.town(p).orElse(null);
        if (town == null || foreignColony(p.server, town.id(), planet)) return; // never a neighbour's food web
        Predicate<EmpireJob> which = j -> j.kind() == EmpireJob.Kind.CULL && part(j.target(), 0).equals(planet) && part(j.target(), 1).equals(species);
        if (change(p, which, j -> j.counted(1), "voyage.job.cull_part")) return;
        // Past what was asked, before it is handed in: past CULL_SPARE more, the species counts as ended there,
        // and a Warden fails the job for it. A count, not a look round: a herd out of range is not a herd gone.
        for (var e : List.copyOf(EmpireRealms.Data.get(p.server).boards.entrySet())) {
            if (!e.getKey().startsWith(town.id().toString())) continue;
            String giver = giverOf(e.getKey());
            List<EmpireJob> open = e.getValue().open;
            for (EmpireJob j : List.copyOf(open)) {
                if (!which.test(j) || j.done() < j.need()) continue;
                EmpireJob over = j.withBase(j.base() + 1);
                open.set(open.indexOf(j), over);
                EmpireRealms.Data.get(p.server).setDirty();
                if (over.base() <= CULL_SPARE) {
                    Notify.bar(p, Notify.Tone.DANGER, "voyage.job.cull_enough");
                    continue;
                }
                if (over.base() == CULL_SPARE + 1) Standing.feel(p.server, town.id(), giver, EmpireDeeds.SPECIES_ENDED, 1, p);
                if (Empires.get(giver).map(Empire::trait).filter("warden"::equals).isPresent()) fail(p.server, town.id(), giver, over, p, "voyage.job.failed_ended");
            }
        }
    }

    /** A player did what a Cheer job asks, where they stand. */
    static void cheered(ServerPlayer p, String ask) {
        String planet = Planets.entryAt(p.level()).map(Map.Entry::getKey).orElse(null);
        if (planet != null) change(p, j -> j.kind() == EmpireJob.Kind.CHEER && j.target().equals(planet + "|" + ask), j -> j.counted(1), "voyage.job.cheer_part");
    }

    /**
     * A stack was dropped on a planet: a plant for a Balance job there, a spice a Cheer job asks for there, or a
     * Round's spice at its next stop, which pays that stop's part at once. True if any was taken.
     */
    static boolean dropped(ServerPlayer p, ItemStack stack) {
        String here = Planets.entryAt(p.level()).map(Map.Entry::getKey).orElse(null);
        if (here == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof BlockItem bi && FoodWeb.plant(BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString()).isPresent() && balance(p, here, PLANT)) {
            stack.shrink(1);
            return true;
        }
        Spice spice = Empires.spiceOf(stack).orElse(null);
        if (spice == null || stack.getCount() < SpiceRules.LOT) return false;
        if (change(p, j -> j.kind() == EmpireJob.Kind.CHEER && j.target().equals(here + "|" + CHEER_SPICE) && cheerSpice(j, p.server) == spice, j -> j.counted(j.need()), "voyage.job.cheer_part")) {
            stack.shrink(SpiceRules.LOT);
            return true;
        }
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return false;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        for (var e : d.boards.entrySet()) {
            if (!e.getKey().startsWith(town.id().toString())) continue;
            List<EmpireJob> open = e.getValue().open;
            for (int i = 0; i < open.size(); i++) {
                EmpireJob j = open.get(i);
                if (j.kind() != EmpireJob.Kind.ROUND || j.done() >= j.need() || !part(j.target(), 0).equals(spice.id) || !part(j.target(), 1 + j.done()).equals(here)) continue;
                stack.shrink(SpiceRules.LOT);
                open.set(i, j.counted(1));
                d.setDirty();
                if (j.done() + 1 < j.need()) {
                    dev.primordia.neoforge.money.Money.earn(p, roundStop(j), dev.primordia.core.money.MoneyRules.JOB);
                    for (ServerPlayer o : Crews.with(p, town.id())) dev.primordia.neoforge.money.Money.earn(o, roundStop(j), dev.primordia.core.money.MoneyRules.JOB);
                }
                Notify.bar(p, Notify.Tone.NEWS, "voyage.job.round_stop", j.done() + 1, j.need());
                return true;
            }
        }
        return false;
    }

    /** What a Round pays at each stop but the last. */
    static int roundStop(EmpireJob j) {
        return j.pay() / 4;
    }

    /** What a Round pays when handed in: the rest, the bonus for the last stop. */
    static int roundBonus(EmpireJob j) {
        return j.pay() - (j.need() - 1) * roundStop(j);
    }

    /** The spice a Cheer job asks for: what its empire craves, else one drawn for the planet. */
    static Spice cheerSpice(EmpireJob j, MinecraftServer server) {
        String planet = part(j.target(), 0);
        return Empires.postEmpire(server, planet).flatMap(Empires::get).flatMap(Empire::craved).orElseGet(() -> {
            Spice[] all = Spice.values();
            return all[Math.floorMod(planet.hashCode(), all.length - 1)];
        });
    }

    /** Changes the first matching job of the player's town; true if one was. */
    private static boolean change(ServerPlayer p, Predicate<EmpireJob> which, UnaryOperator<EmpireJob> how, String bar) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return false;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        for (var e : d.boards.entrySet()) {
            if (!e.getKey().startsWith(town.id().toString())) continue;
            List<EmpireJob> open = e.getValue().open;
            for (int i = 0; i < open.size(); i++) {
                EmpireJob j = open.get(i);
                if (j.done() >= j.need() || !which.test(j)) continue;
                EmpireJob now = how.apply(j);
                open.set(i, now);
                d.setDirty();
                Notify.bar(p, Notify.Tone.NEWS, bar, now.done(), now.need());
                return true;
            }
        }
        return false;
    }

    // ---- what is offered ---------------------------------------------------------------------------------------

    /** The six kinds, as an empire could ask them of a town now. */
    static void offer(MinecraftServer server, UUID town, String giver, Empire e, List<String> planets, List<EmpireJob> out) {
        Map<String, String> owners = Empires.owners(server);
        List<String> posts = owners.entrySet().stream().filter(x -> x.getValue().equals(giver)).map(Map.Entry::getKey).sorted().toList();
        // Nothing that fights or culls is asked where another town has a colony: its food web and its climate are theirs.
        List<String> free = posts.stream().filter(x -> !foreignColony(server, town, x)).toList();
        List<String> worlds = new ArrayList<>(posts);
        for (String p : planets) if (!worlds.contains(p)) worlds.add(p);
        // Defend: an enemy of theirs, else the Gloam, raids a post of theirs.
        String raider = EmpireRealms.realms(server).keySet().stream().filter(o -> !o.equals(giver) && Empires.get(o).isPresent()
                && Empires.between(server, giver, o) == Stance.WAR).sorted().findFirst()
                .orElseGet(() -> Empires.core().map(Map.Entry::getKey).filter(g -> !g.equals(giver)).orElse(null));
        if (raider != null && !free.isEmpty()) {
            String at = free.get(Math.floorMod((giver + raider).hashCode(), free.size()));
            int size = Empires.get(raider).map(r -> dev.primordia.core.voyage.EmpireRules.partySize(r, Empires.ring(at))).orElse(3);
            out.add(new EmpireJob(EmpireJob.Kind.DEFEND, at + "|" + raider, 1, DEFEND_PAY + DEFEND_PAY_EACH * size, 7));
        }
        // Strike: a post of an empire they are at war with, that the town isn't allied with.
        owners.entrySet().stream().filter(x -> !x.getValue().equals(giver) && !foreignColony(server, town, x.getKey()) && Empires.between(server, giver, x.getValue()) == Stance.WAR
                        && Empires.relation(server, town, x.getValue()).stance() != Stance.ALLIED)
                .min(Map.Entry.comparingByKey())
                .ifPresent(x -> out.add(new EmpireJob(EmpireJob.Kind.STRIKE, x.getKey() + "|" + x.getValue(), 1, 1_500, 7)));
        List<String> living = worlds.stream().filter(w -> !foreignColony(server, town, w)).filter(w -> Planets.get(w).map(p -> !p.life().isNone()).orElse(false)).toList();
        if (!living.isEmpty()) {
            String at = living.get(Math.floorMod(giver.hashCode(), living.size()));
            out.add(new EmpireJob(EmpireJob.Kind.BALANCE, at, 3, 1_500, 6));
            Planet p = Planets.get(at).orElseThrow();
            List<String> species = PlanetLife.speciesIds(server.overworld(), p);
            if (!species.isEmpty())
                out.add(new EmpireJob(EmpireJob.Kind.CULL, at + "|" + species.get(Math.floorMod((giver + at).hashCode(), species.size())), CULL_NEED, 1_300, 6));
        }
        if (!posts.isEmpty()) {
            String at = posts.get(Math.floorMod(giver.hashCode() * 31, posts.size()));
            String ask = CHEER_ASKS.get(Math.floorMod((giver + at + "cheer").hashCode(), CHEER_ASKS.size()));
            out.add(new EmpireJob(EmpireJob.Kind.CHEER, at + "|" + ask, ask.equals(CHEER_FLOWERS) ? CHEER_FLOWERS_NEED : 1, 1_100, 7));
        }
        // Round: three posts, theirs first, then others, with a spice none of them grows.
        List<String> stops = new ArrayList<>(posts);
        owners.keySet().stream().sorted(Comparator.comparingInt(x -> Math.floorMod((giver + x).hashCode(), 101))).filter(x -> !stops.contains(x)).forEach(stops::add);
        if (stops.size() >= 3) {
            List<String> three = stops.subList(0, 3);
            Spice.byId(java.util.Arrays.stream(Spice.values()).filter(s -> s != Spice.DUSTROOT && three.stream().noneMatch(x -> Spice.ofPlanet(x).filter(s::equals).isPresent()))
                            .min(Comparator.comparingInt(s -> Math.floorMod((giver + s.id).hashCode(), 97))).map(s -> s.id).orElse(""))
                    .ifPresent(s -> out.add(new EmpireJob(EmpireJob.Kind.ROUND, s.id + "|" + String.join("|", three), 3, 2_400, 6)));
        }
    }

    // ---- chains ------------------------------------------------------------------------------------------------

    /**
     * The next step of a chain this giver offers the town, if one is due: the chain it is partway through, else the
     * first of its temperament's it hasn't finished. Only one step is open at a time, and only if a job of that kind
     * can be asked now.
     */
    static Optional<EmpireJob> chainStep(MinecraftServer server, UUID town, String giver, EmpireRealms.Board b, List<EmpireJob> choices, long seed) {
        if (giver.equals(Jobs.TOWN) || b.open.stream().anyMatch(j -> !j.chain().isEmpty())) return Optional.empty();
        Empire e = Empires.get(giver).orElse(null);
        if (e == null || e.core()) return Optional.empty();
        long day = WorldClock.day(server);
        boolean inPerson = Commissions.inPerson(server, town, giver);
        String pick = null;
        for (var c : new java.util.TreeMap<>(JobChain.REGISTRY.all()).entrySet()) {
            if (!c.getValue().temperament().equals(e.trait())) continue;
            JobChain.State st = b.chains.getOrDefault(c.getKey(), JobChain.State.NEW);
            if (!st.open(c.getValue(), day)) continue;
            if (st.step() > 0) { pick = c.getKey(); break; }
            if (inPerson) continue; // its leader gives it, at the headquarters
            if (pick == null) pick = c.getKey();
        }
        if (pick == null) return Optional.empty();
        return step(pick, b.chains.getOrDefault(pick, JobChain.State.NEW).step(), b, choices, seed);
    }

    /** A step of a chain as a job, if one of its kind can be asked now. */
    static Optional<EmpireJob> step(String id, int step, EmpireRealms.Board b, List<EmpireJob> choices, long seed) {
        JobChain chain = JobChain.REGISTRY.get(id).orElseThrow();
        JobChain.Step s = chain.steps().get(step);
        List<EmpireJob> of = choices.stream().filter(j -> j.kind() == s.kind() && b.open.stream().noneMatch(j::same)).toList();
        if (of.isEmpty()) return Optional.empty();
        EmpireJob j = of.get(Math.floorMod(new java.util.SplittableRandom(seed ^ id.hashCode() ^ step).nextInt(), of.size()));
        return Optional.of(j.withChain(JobChain.mark(id, step), s.text()));
    }

    /** What a lesson job carries as its chain: the philosophy it teaches comes after. */
    private static final String WAYS = "ways:";

    /** The philosophy a job teaches whoever hands it in, if it is a lesson. */
    static Optional<Philosophy> ways(EmpireJob j) {
        return j.chain().startsWith(WAYS) ? Philosophy.byId(JobChain.idOf(j.chain()).substring(WAYS.length())) : Optional.empty();
    }

    /**
     * Spore's change of archetype: a strong ally offers to teach its ways, through a job that shows them. Offered only
     * while someone of the town isn't of those ways, one draw in four, and not again for {@link JobChain#AGAIN} days
     * after one is done or failed. The one who hands it in becomes that; nobody else in the town changes.
     */
    static Optional<EmpireJob> lesson(MinecraftServer server, UUID town, String giver, EmpireRealms.Board b, List<EmpireJob> choices, long seed) {
        if (giver.equals(Jobs.TOWN) || b.open.stream().anyMatch(j -> !j.chain().isEmpty())) return Optional.empty();
        Empire e = Empires.get(giver).orElse(null);
        Philosophy f = e == null || e.core() ? null : Philosophy.taughtBy(e.trait()).orElse(null);
        if (f == null || EmpireDeals.tier(server, giver, e) < Philosophy.TEACHES_TIER || Empires.relation(server, town, giver).stance() != dev.primordia.core.faction.Stance.ALLIED) return Optional.empty();
        String id = WAYS + f.id();
        if (WorldClock.day(server) - b.chains.getOrDefault(id, JobChain.State.NEW).failed() < JobChain.AGAIN) return Optional.empty();
        if (Math.floorMod(new java.util.SplittableRandom(seed ^ id.hashCode() ^ b.serial).nextInt(), LESSON_ODDS) != 0) return Optional.empty();
        if (TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t).stream()
                .noneMatch(m -> Deeds.philosophy(server, m).filter(x -> x != f).isPresent())).orElse(true)) return Optional.empty();
        for (EmpireJob.Kind k : f.lessons())
            for (EmpireJob j : choices)
                if (j.kind() == k && b.open.stream().noneMatch(j::same)) return Optional.of(j.withChain(JobChain.mark(id, 0), ""));
        return Optional.empty();
    }

    /** One draw in this many is a lesson, when one could be (ours). */
    private static final int LESSON_ODDS = 4;

    /** A chain's step was handed in: on to the next, and the chain's reward after the last. */
    static void chainDone(ServerPlayer p, UUID town, String giver, EmpireJob j) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        EmpireRealms.Board b = d.boards.get(Empires.key(town, giver));
        String id = JobChain.idOf(j.chain());
        ways(j).ifPresent(f -> {
            if (b != null) b.chains.put(id, JobChain.State.NEW.failed(WorldClock.day(p.server))); // the same rest as a failed one
            d.setDirty();
            Deeds.teach(p, f);
        });
        JobChain chain = chain(id).orElse(null);
        if (b == null || chain == null) return;
        JobChain.State st = b.chains.getOrDefault(id, JobChain.State.NEW).done(chain);
        b.chains.put(id, st);
        d.setDirty();
        if (!st.finished()) {
            Commissions.next(p.server, town, giver, b, id);
            return;
        }
        if (Commissions.finished(p, town, giver, id)) return;
        dev.primordia.neoforge.money.Money.earn(p, chain.money(), dev.primordia.core.money.MoneyRules.JOB);
        for (ServerPlayer o : Crews.with(p, town)) dev.primordia.neoforge.money.Money.earn(o, chain.money(), dev.primordia.core.money.MoneyRules.JOB);
        Standing.feel(p.server, town, giver, EmpireDeeds.JOB_DONE, chain.standing(), p);
        Notify.news(p, Notify.Tone.NEWS, "voyage.job.chain_done", chain.title(), Empires.get(giver).map(Empire::name).orElse(giver), dev.primordia.neoforge.money.Money.text(chain.money()));
    }

    static Optional<JobChain> chain(String id) {
        return JobChain.REGISTRY.get(id);
    }

    // ---- small things ------------------------------------------------------------------------------------------

    /** Whether a town other than this one has a colony on a planet. */
    static boolean foreignColony(MinecraftServer server, UUID town, String planet) {
        for (dev.primordia.core.voyage.Outpost o : Voyage.Data.get(server).allOutposts()) if (o.planet().equals(planet) && !o.town().equals(town)) return true;
        return false;
    }

    private static boolean member(ServerPlayer p, UUID town) {
        return Voyage.town(p).map(t -> t.id().equals(town)).orElse(false);
    }

    static String part(String target, int i) {
        String[] parts = target.split("\\|", -1);
        return i < parts.length ? parts[i] : "";
    }

    @Nullable
    private static UUID townOf(String key) {
        try {
            return UUID.fromString(key.substring(0, key.indexOf('|')));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String giverOf(String key) {
        return key.substring(key.indexOf('|') + 1);
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** A dawn now, as if these towns had someone online since the last. */
    public static void forTestsDawn(MinecraftServer server, Set<UUID> towns) {
        dawn(server, towns);
    }

    public static void forTestsBeaten(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        beaten(server, town, key(giver, j));
    }

    public static boolean forTestsDrop(ServerPlayer p, UUID town, String giver, int index) {
        return drop(p, town, giver, index);
    }

    public static void forTestsCheered(ServerPlayer p, String ask) {
        cheered(p, ask);
    }

    public static String forTestsPlanet(EmpireJob j) {
        return j.kind() == EmpireJob.Kind.ROUND ? "" : part(j.target(), 0);
    }

    public static void forTestsRaids(ServerPlayer p) {
        raids(p);
    }

    public static String forTestsKey(String giver, EmpireJob j) {
        return key(giver, j);
    }

    public static void forTestsReleased(ServerPlayer p, Entity creature, String planet) {
        released(p, creature, planet);
    }

    public static Map<String, JobChain.State> forTestsChains(MinecraftServer server, UUID town, String giver) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(town, giver));
        return b == null ? Map.of() : Map.copyOf(b.chains);
    }

    public static Spice forTestsCheerSpice(MinecraftServer server, EmpireJob j) {
        return cheerSpice(j, server);
    }

    public static List<EmpireJob> forTestsOffer(MinecraftServer server, UUID town, String giver) {
        List<EmpireJob> out = new ArrayList<>();
        Empires.get(giver).ifPresent(e -> offer(server, town, giver, e, Jobs.planetsOf(server, town, giver), out));
        return out;
    }
}

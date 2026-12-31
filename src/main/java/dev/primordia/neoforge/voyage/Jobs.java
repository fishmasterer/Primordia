package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Jobs from envoys and from your own town ({@link EmpireJob}). What a job asks for is read from what the game already
 * keeps (charts, surveys, contacts); only Corsairs brought down at a star are counted here.
 */
public final class Jobs {
    /** A Corsair job's base pay before 300 a ring: a lone fighter takes about half a minute since ship fights (design 4.8). */
    static final int CORSAIR_JOB_PAY = 900;

    private Jobs() {}

    /** Who offers your own town's jobs, in place of an empire's id, and the hail screen's place for them. */
    public static final String TOWN = "home";

    static final Codec<EmpireJob> FAVOUR = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.comapFlatMap(s -> EmpireJob.Kind.byId(s).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "unknown job " + s)), (EmpireJob.Kind k) -> k.id)
                    .fieldOf("kind").forGetter(EmpireJob::kind),
            Codec.STRING.optionalFieldOf("target", "").forGetter(EmpireJob::target),
            Codec.intRange(1, 640).optionalFieldOf("need", 1).forGetter(EmpireJob::need),
            Codec.INT.optionalFieldOf("pay", 0).forGetter(EmpireJob::pay),
            Codec.INT.optionalFieldOf("standing", 0).forGetter(EmpireJob::standing),
            Codec.STRING.optionalFieldOf("text", "").forGetter(EmpireJob::text)
    ).apply(i, (kind, target, need, pay, standing, text) -> new EmpireJob(kind, target, need, 0, 0, pay, standing, text)));

    /** What each player had charted and surveyed, and how far their town's worlds were raised, when last looked at. */
    private static final ServerScoped<Map<UUID, int[]>> seen = ServerScoped.perPlayer(HashMap::new); // memory-only: only new deeds count, from when you log in

    static void register() {
        JobDeeds.register();
        Crews.register();
        Wings.register();
        WorldClock.everyPlayer(100, Jobs::notice);
        NeoForge.EVENT_BUS.addListener((DeedEvent e) -> {
            if (e.getDeed().equals(DeedEvent.WORLD_RAISED)) Voyage.town(e.getServerPlayer()).ifPresent(t -> EmpireHails.deed(e.getServerPlayer().server, t.id(), EmpireDeeds.WORLD_RAISED, 1, e.getServerPlayer()));
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof Voids.CorsairEntity c && c.corsair() && e.getSource().getEntity() instanceof ServerPlayer p) corsairDown(p, Galaxies.at(p));
        });
        NeoForge.EVENT_BUS.addListener((SpecimenEvent.Released e) -> {
            if (e.getPlayer().isPresent() && !e.isWreck() && e.getPlanet().isPresent()) fetched(e.getPlayer().get(), e.getCreature(), e.getPlanet().get());
        });
        // A plant or a spice is fetched by dropping it on the planet that asked for it.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.item.ItemTossEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && dropped(p, e.getEntity())) e.setCanceled(true);
        });
    }

    // ---- deeds the empires hear of ----------------------------------------------------------------------------

    /**
     * Looks at what a player has newly charted and surveyed. A world raised is heard from its {@link DeedEvent}, and one
     * lowered by a ship from {@link ClimateTools}. Nothing lifts a whole herd yet: what does should call
     * {@link EmpireHails#deed} with {@code HERD_LIFTED}. A world slipping back on its own is no deed of anyone's.
     */
    static void notice(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        Voyage.Data v = Voyage.Data.get(p.server);
        int surveyed = 0;
        for (String planet : v.planetsOf(p.getUUID())) for (String f : v.firsts(p.getUUID(), planet)) if (f.startsWith(SurveyRules.SPECIES)) surveyed++;
        int[] now = {Galaxies.Data.get(p.server).charted(town.id()).size(), surveyed};
        int[] was = seen.get().put(p.getUUID(), now);
        if (was == null) return;
        if (now[0] > was[0]) EmpireHails.deed(p.server, town.id(), EmpireDeeds.CHART_STAR, 1, p);
        if (now[1] > was[1]) EmpireHails.deed(p.server, town.id(), EmpireDeeds.SURVEY_SPECIES, 1, p);
    }

    /** A player brought a Corsair down at a star: it counts for every job their town has open there. */
    static void corsairDown(ServerPlayer p, Star at) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        d.boards.forEach((k, b) -> {
            if (!k.startsWith(town.id().toString())) return;
            b.open.replaceAll(j -> j.kind() == EmpireJob.Kind.CORSAIRS && star(Galaxies.galaxy(p.server), j.target()).filter(at::equals).isPresent() ? j.counted(1) : j);
            d.setDirty();
        });
    }

    /**
     * A player set a creature down on a planet: it counts for every Fetch job their town has open for that animal and
     * planet, if it came in at least half well. Its health is kept in the bay, so a creature hurt on the way counts for nothing.
     */
    static void fetched(ServerPlayer p, net.minecraft.world.entity.Entity creature, String planet) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        String species = Specimens.species(creature);
        java.util.function.Predicate<EmpireJob> which = j -> j.kind() == EmpireJob.Kind.BRING && fetchKind(j).equals(FETCH_ANIMAL) && fetchWhat(j).equals(species) && fetchTo(j).equals(planet);
        if (!hasOpen(p.server, town.id(), which)) return;
        if (creature instanceof net.minecraft.world.entity.LivingEntity l && l.getHealth() < l.getMaxHealth() * FETCH_HEALTH) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.job.fetch_hurt", l.getDisplayName());
            return;
        }
        count(p.server, town.id(), which);
    }

    /** A player dropped a stack on a planet: a plant or spice a Fetch job of their town asked for there is handed over. True if it was. */
    static boolean dropped(ServerPlayer p, net.minecraft.world.entity.item.ItemEntity it) {
        Town town = Voyage.town(p).orElse(null);
        String here = Planets.entryAt(p.level()).map(Map.Entry::getKey).orElse(null);
        if (town == null || here == null) return false;
        net.minecraft.world.item.ItemStack stack = it.getItem();
        String item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        boolean took = false;
        for (var e : d.boards.entrySet()) {
            if (!e.getKey().startsWith(town.id().toString())) continue;
            for (int i = 0; i < e.getValue().open.size() && !stack.isEmpty(); i++) {
                EmpireJob j = e.getValue().open.get(i);
                if (j.kind() != EmpireJob.Kind.BRING || !fetchTo(j).equals(here) || j.done() >= j.need() || !fetchItem(j).equals(item)) continue;
                int n = Math.min(stack.getCount(), j.need() - j.done());
                stack.shrink(n);
                e.getValue().open.set(i, j.counted(n));
                d.setDirty();
                took = true;
                Notify.bar(p, Notify.Tone.NEWS, "voyage.job.fetch_dropped", j.done() + n, j.need());
            }
        }
        if (!took && JobDeeds.dropped(p, stack)) took = true; // a Balance plant, a Cheer spice, a Round stop
        if (took && !stack.isEmpty()) p.getInventory().placeItemBackInInventory(stack.copy());
        return took;
    }

    /** What a plant or spice Fetch job wants dropped, by item id; nothing for an animal. */
    static String fetchItem(EmpireJob j) {
        return switch (fetchKind(j)) {
            case FETCH_PLANT -> fetchWhat(j);
            case FETCH_SPICE -> Spice.byId(fetchWhat(j)).map(s -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Empires.item(s)).toString()).orElse("");
            default -> "";
        };
    }

    private static boolean hasOpen(MinecraftServer server, UUID town, java.util.function.Predicate<EmpireJob> which) {
        for (var e : EmpireRealms.Data.get(server).boards.entrySet())
            if (e.getKey().startsWith(town.toString()) && e.getValue().open.stream().anyMatch(j -> which.test(j) && j.done() < j.need())) return true;
        return false;
    }

    /** A sickness failed: every Cure job for it fails too, with word of it, instead of going quietly. */
    static void cureFailed(MinecraftServer server, UUID town, String planet) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.boards.forEach((k, b) -> {
            if (!k.startsWith(town.toString())) return;
            if (!b.open.removeIf(j -> j.kind() == EmpireJob.Kind.CURE && j.target().equals(planet))) return;
            d.setDirty();
            String giver = k.substring(k.indexOf('|') + 1);
            dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.DANGER,
                    "voyage.job.cure_failed", Empires.get(giver).map(Empire::name).orElse(giver), planetName(planet)));
        });
    }

    /** Whether a job is at a star, or on a planet of it. */
    static boolean names(MinecraftServer server, EmpireJob j, int star) {
        return EmpireRealms.starOf(server, j.target()).map(s -> s.address() == star).orElse(false);
    }

    /** Whether a job is about this planet. */
    private static boolean about(EmpireJob j, String planet) {
        return j.target().equals(planet) || j.target().endsWith("|" + planet);
    }

    /** Whether another town has a job open on this planet, whoever gave it. */
    static boolean wanted(MinecraftServer server, UUID town, String planet) {
        return EmpireRealms.Data.get(server).boards.entrySet().stream().anyMatch(x -> !x.getKey().startsWith(town.toString()) && x.getValue().open.stream().anyMatch(j -> about(j, planet)));
    }

    /** A planet is gone: every job on it is taken back. */
    static void withdraw(MinecraftServer server, String planet) {
        withdraw(server, (k, giver) -> true, j -> about(j, planet));
    }

    /** A star changed hands: the jobs empires gave other towns there are taken back, with word of it and no hard feelings. */
    static void withdraw(MinecraftServer server, UUID town, int star) {
        withdraw(server, (k, giver) -> !k.startsWith(town.toString()) && !giver.equals(TOWN), j -> names(server, j, star));
    }

    private static void withdraw(MinecraftServer server, java.util.function.BiPredicate<String, String> board, java.util.function.Predicate<EmpireJob> which) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.boards.forEach((k, b) -> {
            String giver = k.substring(k.indexOf('|') + 1);
            if (!board.test(k, giver)) return;
            List<EmpireJob> gone = b.open.stream().filter(which).toList();
            if (gone.isEmpty()) return;
            b.open.removeAll(gone);
            d.setDirty();
            for (EmpireJob j : gone) {
                Empires.dismissJob(JobDeeds.key(giver, j));
                Empires.tell(server, UUID.fromString(k.substring(0, k.indexOf('|'))), Notify.Tone.NEWS, "voyage.job.withdrawn", Empires.get(giver).map(Empire::name).orElse(giver),
                        net.minecraft.network.chat.Component.translatable("primordia.msg.voyage.job.kind." + j.kind().id));
            }
        });
    }

    /** A town cured a planet: it counts for every Cure job it has open there. */
    static void cured(MinecraftServer server, UUID town, String planet) {
        count(server, town, j -> j.kind() == EmpireJob.Kind.CURE && j.target().equals(planet));
    }

    /** An escort reached its star. */
    static void escorted(MinecraftServer server, UUID town, String giver, String star) {
        change(server, town, giver, j -> j.kind() == EmpireJob.Kind.ESCORT && j.target().equals(star), j -> j.counted(1));
    }

    /** An envoy reached its star. */
    static void ferried(MinecraftServer server, UUID town, String giver, String star) {
        change(server, town, giver, j -> j.kind() == EmpireJob.Kind.FERRY && j.target().equals(star), j -> j.counted(1));
    }

    /** An escort was lost: it can start again tomorrow. */
    static void escortLost(MinecraftServer server, UUID town, String giver, String star) {
        long tomorrow = WorldClock.day(server) + 1;
        change(server, town, giver, j -> j.kind() == EmpireJob.Kind.ESCORT && j.target().equals(star), j -> j.withBase((int) Math.min(Integer.MAX_VALUE, tomorrow)));
    }

    private static void count(MinecraftServer server, UUID town, java.util.function.Predicate<EmpireJob> which) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.boards.forEach((k, b) -> {
            if (!k.startsWith(town.toString())) return;
            if (b.open.stream().anyMatch(which)) d.setDirty();
            b.open.replaceAll(j -> which.test(j) ? j.counted(1) : j);
        });
    }

    static void change(MinecraftServer server, UUID town, String giver, java.util.function.Predicate<EmpireJob> which, java.util.function.UnaryOperator<EmpireJob> how) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.get(Empires.key(town, giver));
        if (b == null) return;
        b.open.replaceAll(j -> which.test(j) ? how.apply(j) : j);
        d.setDirty();
    }

    /** The four kinds of thing a Fetch job asks for, as in Spore. A relic has no item yet, so none is offered. */
    static final String FETCH_ANIMAL = "animal", FETCH_PLANT = "plant", FETCH_SPICE = "spice", FETCH_RELIC = "relic";
    /** How well an animal must be when it is set down, of its full health. */
    static final float FETCH_HEALTH = 0.5f;
    /** The plants an empire asks for, to grow on one of its worlds. */
    private static final List<String> FETCH_PLANTS = List.of("minecraft:oak_sapling", "minecraft:birch_sapling", "minecraft:cherry_sapling",
            "minecraft:sweet_berries", "minecraft:sunflower", "minecraft:azalea", "minecraft:bamboo", "minecraft:cactus");

    /** A Fetch job's target is {@code kind|what|to|from}: what is a species, an item or a spice id, and from is where it is found, if anywhere. */
    static String fetchKind(EmpireJob j) {
        return part(j.target(), 0);
    }

    static String fetchWhat(EmpireJob j) {
        return part(j.target(), 1);
    }

    static String fetchTo(EmpireJob j) {
        return part(j.target(), 2);
    }

    static String fetchFrom(EmpireJob j) {
        return part(j.target(), 3);
    }

    private static String part(String target, int i) {
        String[] parts = target.split("\\|", -1);
        return i < parts.length ? parts[i] : "";
    }

    /** The star a job names: by its part in the story, or its address. */
    private static Optional<Star> star(Galaxy g, String target) {
        for (Star.Role r : Star.Role.values()) if (r != Star.Role.NONE && r.id.equals(target)) return Optional.of(g.role(r));
        try {
            return g.star(Integer.parseInt(target.split("#", 2)[0])); // a freighter's is "star#trip"
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    // ---- what is open -----------------------------------------------------------------------------------------

    /** The level a Raise a world job asks for: Living, as Spore's T3. */
    static final int TERRAFORM_TO = dev.primordia.core.voyage.TerraRules.Stage.LIVING.ordinal();

    /** The jobs a giver (an empire, or {@link #TOWN}) has open for a town, with any empty place filled. */
    static List<EmpireJob> open(MinecraftServer server, UUID town, String giver) {
        return open(server, town, giver, null);
    }

    /**
     * As above, from where a player is: a hunt offered now is told from that star ("about 30 from here"). With no
     * player, from the giver's home star.
     */
    static List<EmpireJob> open(MinecraftServer server, UUID town, String giver, @javax.annotation.Nullable Star here) {
        return open(server, town, giver, here, null);
    }

    /**
     * As above, refilling the place of a job just {@code finished}: the same job (same kind and target) is never drawn
     * straight back, or a hunt's key would look open again the moment it was handed in.
     */
    private static List<EmpireJob> open(MinecraftServer server, UUID town, String giver, @javax.annotation.Nullable Star here, @javax.annotation.Nullable EmpireJob finished) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.computeIfAbsent(Empires.key(town, giver), k -> new EmpireRealms.Board());
        // A sickness cured by someone else takes its Cure job with it (a failed one tells: cureFailed).
        if (b.open.removeIf(j -> j.kind() == EmpireJob.Kind.CURE && j.done() < j.need() && Sicknesses.at(server, j.target()).isEmpty())) d.setDirty();
        // One to raise a world of the town's own goes with the last of its colonies there.
        if (b.open.removeIf(j -> j.raisesOwn() && j.done() < j.need() && !SpaceGoals.livesOn(server, town, j.target()))) d.setDirty();
        List<EmpireJob> favours = Empires.get(giver).map(Empire::favours).orElse(List.of());
        if (b.done < favours.size()) { // the written ones first, one at a time
            if (b.open.isEmpty()) {
                b.open.add(started(server, town, giver, favours.get(b.done)));
                b.serial++;
                d.setDirty();
            }
            return b.open;
        }
        Set<String> near = giver.equals(TOWN) ? Climates.homePlanets() : Set.of();
        // The town always has a job a first-drive ship can do. A full board without one is from an older save.
        boolean wantsNear = !near.isEmpty() && b.open.stream().noneMatch(j -> HomeStar.near(j, near));
        if (b.open.size() >= EmpireJob.OPEN && !wantsNear) return b.open;
        List<EmpireJob> choices = choices(server, town, giver, here, b.serial);
        if (finished != null) choices = choices.stream().filter(c -> c.kind() != finished.kind() || !c.target().equals(finished.target())).toList();
        long seed = Empires.seed(server) ^ Empires.key(town, giver).hashCode() * 0x9E3779B97F4A7C15L;
        java.util.function.Predicate<EmpireJob> helps = SpaceGoals.helps(server, town, giver);
        // What is happening now comes first.
        if (!giver.equals(TOWN)) for (Source s : SOURCES) for (EmpireJob j : s.now(server, town, giver)) {
            if (finished == null || !finished.same(j)) put(server, town, giver, b, j, choices, helps);
        }
        if (wantsNear) {
            Optional<EmpireJob> first = EmpireJob.next(seed, b.serial, nearChoices(server, town, choices, near), b.open);
            if (first.isPresent()) {
                if (b.open.size() >= EmpireJob.OPEN) b.open.remove(HomeStar.givesWay(b.open));
                b.serial++;
                b.open.add(started(server, town, giver, first.get()));
                d.setDirty();
            }
        }
        if (b.open.size() >= EmpireJob.OPEN) return b.open;
        boolean kept = kept(b, choices, helps);
        // Stories and lessons are about the giver's worlds, never the town's own.
        List<EmpireJob> told = kept ? List.of() : choices.stream().filter(c -> !c.raisesOwn()).toList();
        // A strong ally's lesson, when one is drawn.
        JobDeeds.lesson(server, town, giver, b, told, seed).ifPresent(j -> {
            b.serial++;
            b.open.add(started(server, town, giver, j).offered().withChain(j.chain(), ""));
            d.setDirty();
        });
        // A chain's next step takes a place first, if one is due.
        JobDeeds.chainStep(server, town, giver, b, told, seed).ifPresent(j -> {
            b.serial++;
            b.open.add(started(server, town, giver, j).offered().withChain(j.chain(), j.text()));
            d.setDirty();
        });
        while (b.open.size() < EmpireJob.OPEN) {
            Optional<EmpireJob> next = EmpireJob.next(seed, b.serial, choices, b.open, helps);
            if (next.isEmpty()) break;
            b.serial++;
            EmpireJob j = started(server, town, giver, next.get());
            b.open.add(giver.equals(TOWN) ? j : j.offered()); // an empire's job may have a deadline; your own town's never
            d.setDirty();
        }
        return b.open;
    }

    /**
     * Jobs that come from what is happening in the galaxy, such as a freighter that wants an escort. Asked whenever an
     * empire has a free place for a town, before any other job is drawn, so nobody keeps a second list of jobs.
     */
    @FunctionalInterface
    public interface Source {
        /** What this empire would ask of this town now, the most pressing first. Why it asks goes in each job's text. */
        List<EmpireJob> now(MinecraftServer server, UUID town, String empire);
    }

    private static final List<Source> SOURCES = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Adds a source of jobs. Call it once, while the mod loads. */
    public static void source(Source s) {
        SOURCES.add(s);
    }

    /**
     * An empire asks a town for a job at once, as a ship does when it is hailed; {@code why} is shown in its own words. False, with
     * nothing changed, if the town is at war with it or still has its written favours to do, the job is open already, or there is no free place.
     * The last place is refused while it is kept for a job that helps the town's goal ({@link SpaceGoals}).
     */
    public static boolean offer(MinecraftServer server, UUID town, String empire, EmpireJob job, String why) {
        Empire e = Empires.get(empire).orElse(null);
        if (e == null || e.core() || Empires.relation(server, town, empire).stance() == dev.primordia.core.faction.Stance.WAR) return false;
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.computeIfAbsent(Empires.key(town, empire), k -> new EmpireRealms.Board());
        if (b.done < e.favours().size()) return false;
        return put(server, town, empire, b, job.withChain("", why), choices(server, town, empire, null, b.serial), SpaceGoals.helps(server, town, empire));
    }

    /** Takes back a job an empire offered, when what it was about is over. Nobody minds. True if it was open. */
    public static boolean over(MinecraftServer server, UUID town, String empire, EmpireJob job) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.get(Empires.key(town, empire));
        if (b == null || !b.open.removeIf(j -> j.same(job) && j.done() < j.need())) return false;
        d.setDirty();
        Empires.dismissJob(JobDeeds.key(empire, job));
        return true;
    }

    /** Whether the last free place is kept: no open job helps the town's goal, and there is one that would. */
    private static boolean kept(EmpireRealms.Board b, List<EmpireJob> choices, java.util.function.Predicate<EmpireJob> helps) {
        return b.open.size() == EmpireJob.OPEN - 1 && b.open.stream().noneMatch(helps)
                && choices.stream().anyMatch(c -> helps.test(c) && b.open.stream().noneMatch(c::same));
    }

    /** Opens a job if there is a place for it. */
    private static boolean put(MinecraftServer server, UUID town, String giver, EmpireRealms.Board b, EmpireJob job, List<EmpireJob> choices,
                               java.util.function.Predicate<EmpireJob> helps) {
        if (b.open.size() >= EmpireJob.OPEN || b.open.stream().anyMatch(job::same) || !helps.test(job) && kept(b, choices, helps)) return false;
        b.serial++;
        b.open.add(started(server, town, giver, job).offered());
        EmpireRealms.Data.get(server).setDirty();
        return true;
    }

    /** The jobs a first-drive ship can do now: spice only from a post that trades with the town, if there is one. */
    private static List<EmpireJob> nearChoices(MinecraftServer server, UUID town, List<EmpireJob> choices, Set<String> planets) {
        List<EmpireJob> near = choices.stream().filter(j -> HomeStar.near(j, planets)).toList();
        List<EmpireJob> open = near.stream().filter(j -> j.kind() != EmpireJob.Kind.DELIVER || planets.stream()
                .anyMatch(id -> Empires.nativeSpice(server, id).filter(s -> s.id.equals(j.target())).isPresent() && Empires.trades(server, town, id))).toList();
        return open.isEmpty() ? near : open;
    }

    static EmpireJob started(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        if (!giver.equals(TOWN)) j = j.paying(EmpireMinds.means(server, giver).quirk().jobPay); // a stingy empire pays less, a generous one more
        if (j.kind() == EmpireJob.Kind.TERRAFORM && !j.raisesOwn()) return j.withBase(TERRAFORM_TO);
        return j.kind() == EmpireJob.Kind.CHART && j.target().isEmpty() ? j.withBase(Galaxies.Data.get(server).charted(town).size()) : j;
    }

    /** Everything this giver could ask of this town now. Nothing already done is among them. */
    static List<EmpireJob> choices(MinecraftServer server, UUID town, String giver, @javax.annotation.Nullable Star here, int serial) {
        List<EmpireJob> out = new ArrayList<>();
        Galaxy g = Galaxies.galaxy(server);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(giver);
        Star from = realm == null ? g.home() : g.star(realm.home()).orElseThrow();
        out.addAll(Hunts.choices(server, town, giver, here == null ? from : here, serial));
        out.addAll(Adventures.choices(server, town, giver, from, serial));
        for (Spice s : Spice.values()) {
            if (s == Spice.DUSTROOT) continue; // only a living Fallow grows it: too much to ask
            out.add(new EmpireJob(EmpireJob.Kind.DELIVER, s.id, 2 * SpiceRules.LOT, 4 * s.base, 5));
        }
        for (var e : Planets.all().entrySet()) {
            Planet p = e.getValue();
            if (p.life().isNone() || !p.reachable()) continue;
            int all = PlanetLife.speciesIds(server.overworld(), p).size(), had = surveyed(server, town, e.getKey(), p);
            if (had < all) out.add(new EmpireJob(EmpireJob.Kind.SURVEY, e.getKey(), Math.min(all, had + 2), 400 + 400 * p.ring(), 6));
        }
        Set<Integer> charted = Galaxies.Data.get(server).charted(town);
        Map<Integer, Charting.State> seen = Charting.known(g, charted, Charting.sight(2));
        seen.entrySet().stream().filter(e -> e.getValue() == Charting.State.SEEN).map(e -> g.star(e.getKey()).orElseThrow())
                .filter(s -> s.role() == Star.Role.NONE).sorted(Comparator.comparingDouble(from::distance)).limit(6)
                .forEach(s -> out.add(new EmpireJob(EmpireJob.Kind.CHART, String.valueOf(s.address()), 1, 800, 5)));
        for (Star.Role r : List.of(Star.Role.NEAR, Star.Role.FAR)) // where planets with Corsairs over them are, until others can be landed on
            out.add(new EmpireJob(EmpireJob.Kind.CORSAIRS, r.id, 3, CORSAIR_JOB_PAY + 300 * r.ring, 6));
        EmpireRealms.realms(server).values().stream().filter(r -> !r.id().equals(giver) && EmpireRealms.Data.get(server).contact(town, r.id()).isEmpty())
                .filter(r -> !r.id().startsWith(EmpireGen.REACH) || seen.containsKey(r.home())) // of the Reach's, those on the town's map
                .sorted(Comparator.comparingDouble(r -> from.distance(g.star(r.home()).orElseThrow()))).limit(3)
                .forEach(r -> out.add(new EmpireJob(EmpireJob.Kind.CONTACT, r.id(), 1, 1_000, 6)));
        if (realm != null) theirs(server, town, giver, realm, charted, out);
        SpaceGoals.raise(server, town, giver).filter(j -> out.stream().noneMatch(j::same)).ifPresent(out::add);
        return out;
    }

    /** What only an empire asks: to raise or cure one of its planets, to bring it a creature, or to see one of its ships safe. */
    private static void theirs(MinecraftServer server, UUID town, String giver, EmpireGen.Realm realm, Set<Integer> charted, List<EmpireJob> out) {
        Galaxy g = Galaxies.galaxy(server);
        Star home = g.star(realm.home()).orElseThrow();
        List<String> planets = planetsOf(server, town, giver);
        for (String id : planets)
            if (Climates.stage(server, id).ordinal() < TERRAFORM_TO) out.add(new EmpireJob(EmpireJob.Kind.TERRAFORM, id, 2, 2_000, 8));
        Set<String> reach = Sicknesses.reach(server, town);
        for (String id : reach)
            if (Sicknesses.at(server, id).isPresent() && Sicknesses.holder(server, id, town).or(() -> nearest(server, town, id)).map(giver::equals).orElse(false))
                out.add(new EmpireJob(EmpireJob.Kind.CURE, id, 1, 1_200, 7));
        // A species the town has surveyed, to one of their planets where it doesn't live.
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
        if (t != null && !planets.isEmpty()) {
            List<UUID> members = RivalCities.members(server, t);
            int offered = 0;
            for (String from : Sicknesses.living(server)) {
                if (offered >= 3) break;
                Planet source = Planets.get(from).orElse(null);
                if (source == null || planets.contains(from)) continue;
                Set<String> seen = new java.util.HashSet<>();
                for (UUID m : members) for (String f : Voyage.Data.get(server).firsts(m, from)) if (f.startsWith(SurveyRules.SPECIES)) seen.add(f.substring(SurveyRules.SPECIES.length()));
                if (seen.isEmpty()) continue;
                for (String species : PlanetLife.speciesIds(server.overworld(), source)) {
                    if (!seen.contains(species)) continue;
                    String to = planets.get(Math.floorMod(species.hashCode(), planets.size()));
                    if (Planets.get(to).map(p -> PlanetLife.speciesIds(server.overworld(), p).contains(species)).orElse(true)) continue;
                    out.add(new EmpireJob(EmpireJob.Kind.BRING, FETCH_ANIMAL + "|" + species + "|" + to + "|" + from, 1, 1_000 + 200 * Math.max(0, source.ring()), 6));
                    offered++;
                    break;
                }
            }
        }
        if (!planets.isEmpty()) {
            // A plant to grow on one of their worlds, and a spice from another; dropped there. A relic has no item yet.
            String to = planets.get(Math.floorMod(giver.hashCode(), planets.size()));
            out.add(new EmpireJob(EmpireJob.Kind.BRING, FETCH_PLANT + "|" + FETCH_PLANTS.get(Math.floorMod((giver + to).hashCode(), FETCH_PLANTS.size())) + "|" + to + "|", 4, 900, 5));
            Spice here = dev.primordia.core.voyage.SpiceRules.of(to, server.overworld().getSeed()).orElse(null);
            java.util.Arrays.stream(Spice.values()).filter(sp -> sp != here && sp != Spice.DUSTROOT)
                    .min(Comparator.comparingInt((Spice sp) -> Math.floorMod((giver + sp.id).hashCode(), 97)))
                    .ifPresent(sp -> out.add(new EmpireJob(EmpireJob.Kind.BRING, FETCH_SPICE + "|" + sp.id + "|" + to + "|" + sp.planet, SpiceRules.LOT, 3 * sp.base + 400, 5)));
        }
        // To one of their other stars the town knows, else the nearest star it has charted.
        Map<Integer, Charting.State> known = Charting.known(g, charted, Charting.sight(2));
        List<Star> to = known.keySet().stream().filter(a -> a != home.address() && EmpireRealms.empireAt(server, a, town).map(giver::equals).orElse(false))
                .map(a -> g.star(a).orElseThrow()).sorted(Comparator.comparingDouble(home::distance)).limit(2).toList();
        if (to.isEmpty()) to = charted.stream().filter(a -> a != home.address()).map(a -> g.star(a).orElseThrow())
                .filter(s -> s.role() != Star.Role.CENTRE).sorted(Comparator.comparingDouble(home::distance)).limit(1).toList();
        for (Star s : to) out.add(new EmpireJob(EmpireJob.Kind.ESCORT, String.valueOf(s.address()), 1, 1_200, 6));
        // An envoy to carry to the nearest of them, in a seat of the ship.
        if (!to.isEmpty()) out.add(new EmpireJob(EmpireJob.Kind.FERRY, String.valueOf(to.get(0).address()), 1, 800, 5));
        Wings.offer(server, town, giver, home, known.keySet(), out);
        Empires.get(giver).ifPresent(e -> JobDeeds.offer(server, town, giver, e, planets, out));
    }

    /** The empire whose home star is nearest a planet's, the same every time: who asks for a cure where nobody holds the star. One of the Reach's only once the town has met it. */
    private static Optional<String> nearest(MinecraftServer server, UUID town, String planet) {
        Galaxy g = Galaxies.galaxy(server);
        Star at = Sicknesses.star(server, planet).orElse(null);
        if (at == null) return Optional.empty();
        var data = EmpireRealms.Data.get(server);
        return EmpireRealms.realms(server).values().stream().filter(r -> !r.id().startsWith(EmpireGen.REACH) || data.contact(town, r.id()).isPresent())
                .min(Comparator.comparingDouble((EmpireGen.Realm r) -> at.distance(g.star(r.home()).orElseThrow())).thenComparing(EmpireGen.Realm::id))
                .map(EmpireGen.Realm::id);
    }

    /** The planets an empire holds, as a town finds them: those whose star is theirs, written or made. */
    static List<String> planetsOf(MinecraftServer server, UUID town, String giver) {
        List<String> out = new ArrayList<>();
        for (String id : allPlanets(server))
            if (Sicknesses.star(server, id).flatMap(s -> EmpireRealms.empireAt(server, s.address(), town)).map(giver::equals).orElse(false)) out.add(id);
        return out;
    }

    private static List<String> allPlanets(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        Planets.all().forEach((id, p) -> { if (p.reachable()) out.add(id); });
        for (var r : dev.primordia.neoforge.worldgen.RuntimePlanets.all(server)) if (!WorldBreaker.broken(server, r.id().dimension()) && !out.contains(r.id().dimension())) out.add(r.id().dimension());
        return out;
    }

    /** The most species of a planet any one of a town's players has surveyed. */
    private static int surveyed(MinecraftServer server, UUID town, String planetId, Planet planet) {
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return 0;
        List<String> ids = PlanetLife.speciesIds(server.overworld(), planet);
        return RivalCities.members(server, t).stream().mapToInt(m -> SurveyRules.surveyed(Voyage.Data.get(server).firsts(m, planetId), ids)).max().orElse(0);
    }

    /** How much of a job is done, up to what it needs. Spice counts what the hold of their ship carries (Spore's cargo). */
    static int progress(ServerPlayer p, UUID town, String giver, EmpireJob j) {
        MinecraftServer server = p.server;
        int n = switch (j.kind()) {
            // Spore's cargo: delivered spice is counted in the hold of the ship the player trades from.
            case DELIVER -> Spice.byId(j.target()).map(s -> Cargo.shipOf(p).map(ship -> Cargo.count(ship, Empires.item(s))).orElse(0)).orElse(0);
            case SURVEY -> Planets.get(j.target()).map(planet -> surveyed(server, town, j.target(), planet)).orElse(0);
            case CHART -> {
                Set<Integer> charted = Galaxies.Data.get(server).charted(town);
                yield j.target().isEmpty() ? charted.size() - j.base() : star(Galaxies.galaxy(server), j.target()).filter(s -> charted.contains(s.address())).isPresent() ? 1 : 0;
            }
            case CONTACT -> EmpireRealms.Data.get(server).contact(town, j.target()).isPresent() ? 1 : 0;
            // Two steps, as in Spore: the climate brought to the level, then the life rows filled so the world stands there.
            case TERRAFORM -> {
                int to = j.base() > 0 ? j.base() : TERRAFORM_TO;
                yield (Climates.climate(server, j.target()).level() >= to ? 1 : 0) + (Climates.stage(server, j.target()).ordinal() >= to ? 1 : 0);
            }
            case FETCH, SEEK -> Hunts.carries(p, Hunts.key(town, giver, j)) ? 1 : 0;
            default -> j.done();
        };
        return Math.max(0, Math.min(j.need(), n));
    }

    /** Hands in a finished job where it was offered: the pay, the standing, and another in its place. */
    static boolean handIn(ServerPlayer p, UUID town, String giver, int index) {
        List<EmpireJob> open = open(p.server, town, giver, Galaxies.at(p));
        if (index < 0 || index >= open.size()) return false;
        EmpireJob j = open.get(index);
        if (progress(p, town, giver, j) < j.need()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.job.not_done");
            return false;
        }
        return pay(p, town, giver, index);
    }

    /** The first job a giver has open is done and paid, whatever is left of it (debug). */
    static boolean finish(ServerPlayer p, UUID town, String giver) {
        return !open(p.server, town, giver).isEmpty() && pay(p, town, giver, 0);
    }

    static boolean pay(ServerPlayer p, UUID town, String giver, int index) {
        List<EmpireJob> open = open(p.server, town, giver);
        EmpireJob j = open.get(index);
        if (j.kind() == EmpireJob.Kind.DELIVER) Cargo.shipOf(p).ifPresent(ship -> Cargo.take(ship, Empires.item(Spice.byId(j.target()).orElseThrow()), j.need()));
        if (j.kind().hunt()) Hunts.takeAll(p, Hunts.key(town, giver, j));
        int money = j.kind() == EmpireJob.Kind.ROUND ? JobDeeds.roundBonus(j) : j.kind().crew() ? CrewRules.last(j) : j.pay(); // these paid a part at each stop
        if (j.kind() == EmpireJob.Kind.DELIVER) SpaceGoals.sold(p.server, town);
        List<ServerPlayer> crew = Crews.with(p, town);
        Money.earn(p, money, MoneyRules.JOB);
        open.remove(index);
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        d.boards.get(Empires.key(town, giver)).done++;
        d.setDirty();
        if (!giver.equals(TOWN)) Standing.feel(p.server, town, giver, EmpireDeeds.JOB_DONE, j.standing(), p);
        if (!giver.equals(TOWN)) EmpireDeals.mission(p.server, town, giver);
        if (!j.chain().isEmpty()) JobDeeds.chainDone(p, town, giver, j);
        if (j.kind() == EmpireJob.Kind.SEEK) Voyage.town(p).ifPresent(t -> Harbour.found(p.server, t, giver, j.target()));
        open(p.server, town, giver, Galaxies.at(p), j);
        Notify.news(p, Notify.Tone.NEWS, giver.equals(TOWN) ? "voyage.job.done_town" : "voyage.job.done", Money.text(j.kind().crew() ? money : j.pay()), Empires.get(giver).map(Empire::name).orElse(""), j.standing());
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.JOB_DONE, j.kind().id));
        // Whoever flew with them did it too: the same money and the same badge each. The standing is the town's, once.
        for (ServerPlayer o : crew) {
            Money.earn(o, money, MoneyRules.JOB);
            Notify.news(o, Notify.Tone.NEWS, "voyage.job.done_crew", p.getGameProfile().getName(), Money.text(money));
            NeoForge.EVENT_BUS.post(new DeedEvent(o, DeedEvent.JOB_DONE, j.kind().id));
        }
        return true;
    }

    /** The jobs as the hail screen lists them, each with what it is about by name. */
    static ListTag rows(ServerPlayer p, UUID town, String giver) {
        return rows(p, town, giver, open(p.server, town, giver, Galaxies.at(p)), true);
    }

    /**
     * A town's jobs as the Chart room's Job slate reads them: the board as it stands, never filled or tidied by being
     * read. A town that is not the reader's keeps its hunts' clues and marks, and its jobs carry no count of what the
     * reader holds.
     */
    static ListTag peek(ServerPlayer p, UUID town, String giver, boolean mine) {
        EmpireRealms.Board b = EmpireRealms.Data.get(p.server).boards.get(Empires.key(town, giver));
        if (b == null) return new ListTag();
        List<EmpireJob> jobs = List.copyOf(b.open);
        ListTag out = rows(p, town, giver, jobs, mine);
        for (int i = 0; i < jobs.size(); i++) ((CompoundTag) out.get(i)).putString("Place", where(p.server, jobs.get(i), giver));
        if (!mine) for (Tag t : out) {
            CompoundTag row = (CompoundTag) t;
            row.remove("Clues");
            row.remove("Marks");
            row.putInt("Have", 0);
        }
        return out;
    }

    private static ListTag rows(ServerPlayer p, UUID town, String giver, List<EmpireJob> jobs, boolean mine) {
        ListTag out = new ListTag();
        java.util.function.Predicate<EmpireJob> helps = SpaceGoals.helps(p.server, town, giver);
        for (EmpireJob j : jobs) {
            String name = switch (j.kind()) {
                case SURVEY, TERRAFORM, CURE -> planetName(j.target());
                case CONTACT -> Empires.get(j.target()).map(Empire::name).orElse(j.target());
                case FETCH, SEEK -> Empires.get(giver).map(Empire::name).orElse(giver); // the place is for the clues to tell
                case BRING -> fetchKind(j).equals(FETCH_ANIMAL)
                        ? Planets.get(fetchFrom(j)).flatMap(planet -> PlanetLife.species(p.serverLevel(), planet).stream().filter(g -> g.id().toString().equals(fetchWhat(j))).findFirst())
                                .map(dev.primordia.core.genome.Genome::name).orElse("?")
                        : fetchWhat(j); // the screen names the plant or spice in the player's language
                case DEFEND, STRIKE, BALANCE, CULL, CHEER -> planetName(JobDeeds.part(j.target(), 0));
                case ROUND -> JobDeeds.part(j.target(), 0); // the screen names the spice
                case ADVENTURE -> Adventures.name(j);
                case SWEEP -> Wings.left(p.server, j);
                default -> star(Galaxies.galaxy(p.server), j.target()).map(Star::name).orElse(j.target());
            };
            CompoundTag row = row(j, name, mine ? progress(p, town, giver, j) : 0);
            if (mine && helps.test(j)) row.putBoolean("Helps", true);
            if (j.kind().hunt() && mine) row.put("Marks", Hunts.marks(p.server, town, j));
            // Where it starts or ends, for the line that tells it.
            if (j.kind() == EmpireJob.Kind.BRING) row.putString("Where", planetName(fetchTo(j)));
            if (!j.chain().isEmpty()) JobDeeds.chain(dev.primordia.core.voyage.JobChain.idOf(j.chain())).ifPresent(c -> {
                row.putString("ChainTitle", c.title());
                row.putInt("ChainStep", dev.primordia.core.voyage.JobChain.stepOf(j.chain()));
                row.putInt("ChainSteps", c.steps().size());
            });
            JobDeeds.ways(j).ifPresent(f -> row.putString("Ways", f.id()));
            switch (j.kind()) {
                case DEFEND, STRIKE -> row.putString("Where", Empires.get(JobDeeds.part(j.target(), 1)).map(Empire::name).orElse(""));
                case CULL -> row.putString("Where", Planets.get(JobDeeds.part(j.target(), 0)).flatMap(planet -> PlanetLife.species(p.serverLevel(), planet).stream()
                        .filter(g -> g.id().toString().equals(JobDeeds.part(j.target(), 1))).findFirst()).map(dev.primordia.core.genome.Genome::name).orElse("?"));
                case CHEER -> row.putString("Spice", JobDeeds.cheerSpice(j, p.server).id);
                case ROUND -> row.putString("Where", String.join(", ", List.of(planetName(JobDeeds.part(j.target(), 1)), planetName(JobDeeds.part(j.target(), 2)),
                        planetName(JobDeeds.part(j.target(), 3)))));
                default -> { }
            }
            if (j.kind() == EmpireJob.Kind.ADVENTURE) row.putString("Where", Adventures.where(p.server, j));
            if (j.kind() == EmpireJob.Kind.BOUNTY) row.putString("Where", BountyHunts.captain(p.server, Integer.parseInt(j.target())));
            if (j.kind() == EmpireJob.Kind.ESCORT || j.kind() == EmpireJob.Kind.FERRY) row.putString("Where", Errands.from(p.server, j).or(() -> Optional.ofNullable(EmpireRealms.realms(p.server).get(giver))
                    .flatMap(r -> Galaxies.galaxy(p.server).star(r.home()))).map(Star::name).orElse(""));
            out.add(row);
        }
        return out;
    }

    /**
     * Where a job is done, as a planet's id or {@link Galaxies#STAR} and a star's address: what the chart table shows it at. What a hunt is
     * after is for its clues to tell, so that and whatever is handed in to its giver is shown at the giver's own star.
     */
    static String where(MinecraftServer server, EmpireJob j, String giver) {
        String at = switch (j.kind()) {
            case SURVEY, TERRAFORM, CURE -> j.target();
            case DEFEND, STRIKE, BALANCE, CULL, CHEER -> JobDeeds.part(j.target(), 0);
            case BRING -> fetchTo(j);
            case ADVENTURE, ROUND -> JobDeeds.part(j.target(), 1);
            case CHART, CORSAIRS, ESCORT, FERRY, ARMADA, DISTRESS, HINDER, BOUNTY -> star(Galaxies.galaxy(server), j.target()).map(s -> Galaxies.STAR + s.address()).orElse("");
            case SWEEP -> star(Galaxies.galaxy(server), JobDeeds.part(j.target(), 0)).map(s -> Galaxies.STAR + s.address()).orElse("");
            case DELIVER, CONTACT, FETCH, SEEK -> "";
        };
        if (!at.isEmpty() && EmpireRealms.starOf(server, at).isPresent()) return at;
        return Optional.ofNullable(EmpireRealms.realms(server).get(giver)).map(r -> Galaxies.STAR + r.home()).orElse(PlanetRules.HOME);
    }

    private static String planetName(String id) {
        return Planets.get(id).map(Planet::name).orElse(id);
    }

    static CompoundTag row(EmpireJob j, String name, int have) {
        CompoundTag t = write(j);
        if (j.kind().hunt()) t.remove("Target"); // the place the clues are there to hide: kept in the save only
        t.putString("Name", name);
        t.putInt("Have", have);
        return t;
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    public static CompoundTag write(EmpireJob j) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", j.kind().id);
        t.putString("Target", j.target());
        t.putInt("Need", j.need());
        t.putInt("Base", j.base());
        t.putInt("Done", j.done());
        t.putInt("Pay", j.pay());
        t.putInt("Standing", j.standing());
        t.putString("Text", j.text());
        // A hunt's clues, and how far along it is: written only for a hunt, so other jobs save as they always did.
        if (!j.clues().isEmpty()) {
            ListTag clues = new ListTag();
            j.clues().forEach(c -> clues.add(net.minecraft.nbt.StringTag.valueOf(c.encode())));
            t.put("Clues", clues);
        }
        if (j.hop() != 0) t.putInt("Hop", j.hop());
        // A deadline and a chain's step, likewise only when there is one.
        if (j.left() >= 0) t.putInt("Left", j.left());
        if (!j.chain().isEmpty()) t.putString("Chain", j.chain());
        return t;
    }

    public static Optional<EmpireJob> read(CompoundTag t) {
        List<dev.primordia.core.galaxy.Clues.Clue> clues = new ArrayList<>();
        for (net.minecraft.nbt.Tag c : t.getList("Clues", net.minecraft.nbt.Tag.TAG_STRING)) dev.primordia.core.galaxy.Clues.Clue.decode(c.getAsString()).ifPresent(clues::add);
        return EmpireJob.Kind.byId(t.getString("Kind")).map(k -> new EmpireJob(k, t.getString("Target"), t.getInt("Need"), t.getInt("Base"), t.getInt("Done"),
                t.getInt("Pay"), t.getInt("Standing"), t.getString("Text"), clues, t.getInt("Hop"), t.contains("Left") ? t.getInt("Left") : -1, t.getString("Chain")));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<EmpireJob> forTestsOpen(MinecraftServer server, UUID town, String giver) {
        return List.copyOf(open(server, town, giver));
    }

    /** Every species of the home star's planets surveyed by this player. Returns how many. */
    public static int forTestsSurveyHome(ServerPlayer p) {
        int n = 0;
        for (String planet : Climates.homePlanets())
            for (String id : PlanetLife.speciesIds(p.server.overworld(), Planets.get(planet).orElseThrow()))
                if (Voyage.Data.get(p.server).addFirst(p.getUUID(), planet, SurveyRules.SPECIES + id)) n++;
        return n;
    }

    /** The written favours done, and these jobs open in place of any. */
    public static void forTestsPut(MinecraftServer server, UUID town, String giver, List<EmpireJob> jobs) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.computeIfAbsent(Empires.key(town, giver), k -> new EmpireRealms.Board());
        b.done = Math.max(b.done, Empires.get(giver).map(Empire::favours).orElse(List.of()).size());
        b.open.clear();
        b.open.addAll(jobs);
        d.setDirty();
    }

    /** As the screens list them, with how far along each is for this player. */
    public static List<Integer> forTestsProgress(ServerPlayer p, UUID town, String giver) {
        return open(p.server, town, giver).stream().map(j -> progress(p, town, giver, j)).toList();
    }

    public static ListTag forTestsRows(ServerPlayer p, UUID town, String giver) {
        return rows(p, town, giver);
    }

    /** Puts one job on a giver's board for a town, started as if offered now, in place of whatever is open there. */
    public static void forTestsPut(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        forTestsPut(server, town, giver, List.of(started(server, town, giver, j)));
    }

    public static boolean forTestsFinish(ServerPlayer p, UUID town, String giver) {
        return finish(p, town, giver);
    }

    public static void forTestsCorsairDown(ServerPlayer p, String star) {
        corsairDown(p, star(Galaxies.galaxy(p.server), star).orElseThrow());
    }
}

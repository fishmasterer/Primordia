package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.HomeStar;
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
        WorldClock.everyPlayer(100, Jobs::notice);
        NeoForge.EVENT_BUS.addListener((DeedEvent e) -> {
            if (e.getDeed().equals(DeedEvent.WORLD_RAISED)) Voyage.town(e.getServerPlayer()).ifPresent(t -> EmpireHails.deed(e.getServerPlayer().server, t.id(), EmpireDeeds.WORLD_RAISED, 1, e.getServerPlayer()));
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof Voids.CorsairEntity && e.getSource().getEntity() instanceof ServerPlayer p) corsairDown(p, Galaxies.at(p));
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

    /** The star a job names: by its part in the story, or its address. */
    private static Optional<Star> star(Galaxy g, String target) {
        for (Star.Role r : Star.Role.values()) if (r != Star.Role.NONE && r.id.equals(target)) return Optional.of(g.role(r));
        try {
            return g.star(Integer.parseInt(target));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    // ---- what is open -----------------------------------------------------------------------------------------

    /** The jobs a giver (an empire, or {@link #TOWN}) has open for a town, with any empty place filled. */
    static List<EmpireJob> open(MinecraftServer server, UUID town, String giver) {
        return open(server, town, giver, null);
    }

    /**
     * As above, from where a player is: a hunt offered now is told from that star ("about 30 from here"). With no
     * player, from the giver's home star.
     */
    static List<EmpireJob> open(MinecraftServer server, UUID town, String giver, @javax.annotation.Nullable Star here) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.computeIfAbsent(Empires.key(town, giver), k -> new EmpireRealms.Board());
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
        long seed = Empires.seed(server) ^ Empires.key(town, giver).hashCode() * 0x9E3779B97F4A7C15L;
        if (wantsNear) {
            Optional<EmpireJob> first = EmpireJob.next(seed, b.serial, nearChoices(server, town, choices, near), b.open);
            if (first.isPresent()) {
                if (b.open.size() >= EmpireJob.OPEN) b.open.remove(HomeStar.givesWay(b.open));
                b.serial++;
                b.open.add(started(server, town, giver, first.get()));
                d.setDirty();
            }
        }
        while (b.open.size() < EmpireJob.OPEN) {
            Optional<EmpireJob> next = EmpireJob.next(seed, b.serial, choices, b.open);
            if (next.isEmpty()) break;
            b.serial++;
            b.open.add(started(server, town, giver, next.get()));
            d.setDirty();
        }
        return b.open;
    }

    /** The jobs a first-drive ship can do now: spice only from a post that trades with the town, if there is one. */
    private static List<EmpireJob> nearChoices(MinecraftServer server, UUID town, List<EmpireJob> choices, Set<String> planets) {
        List<EmpireJob> near = choices.stream().filter(j -> HomeStar.near(j, planets)).toList();
        List<EmpireJob> open = near.stream().filter(j -> j.kind() != EmpireJob.Kind.DELIVER || planets.stream()
                .anyMatch(id -> Empires.nativeSpice(server, id).filter(s -> s.id.equals(j.target())).isPresent() && Empires.trades(server, town, id))).toList();
        return open.isEmpty() ? near : open;
    }

    private static EmpireJob started(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        if (giver.equals(TOWN)) j = HomeStar.paid(j, Climates.homePlanets());
        if (!giver.equals(TOWN)) j = j.paying(EmpireMinds.means(server, giver).quirk().jobPay); // a stingy empire pays less, a generous one more
        return j.kind() == EmpireJob.Kind.CHART && j.target().isEmpty() ? j.withBase(Galaxies.Data.get(server).charted(town).size()) : j;
    }

    /** Everything this giver could ask of this town now. Nothing already done is among them. */
    private static List<EmpireJob> choices(MinecraftServer server, UUID town, String giver, @javax.annotation.Nullable Star here, int serial) {
        List<EmpireJob> out = new ArrayList<>();
        Galaxy g = Galaxies.galaxy(server);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(giver);
        Star from = realm == null ? g.home() : g.star(realm.home()).orElseThrow();
        out.addAll(Hunts.choices(server, town, giver, here == null ? from : here, serial));
        for (Spice s : Spice.values()) {
            if (s == Spice.DUSTROOT) continue; // only a living Fallow grows it: too much to ask
            out.add(new EmpireJob(EmpireJob.Kind.DELIVER, s.id, 2 * SpiceRules.LOT, 4 * s.base, 5));
        }
        for (var e : Planets.all().entrySet()) {
            Planet p = e.getValue();
            if (p.life().isNone() || !p.reachable()) continue;
            int all = PlanetLife.speciesIds(server.overworld(), p).size(), had = surveyed(server, town, e.getKey(), p);
            if (had < all) out.add(new EmpireJob(EmpireJob.Kind.SURVEY, e.getKey(), Math.min(all, had + 2), 8 + 8 * p.ring(), 6));
        }
        Set<Integer> charted = Galaxies.Data.get(server).charted(town);
        Charting.known(g, charted, Charting.sight(2)).entrySet().stream().filter(e -> e.getValue() == Charting.State.SEEN).map(e -> g.star(e.getKey()).orElseThrow())
                .filter(s -> s.role() == Star.Role.NONE).sorted(Comparator.comparingDouble(from::distance)).limit(6)
                .forEach(s -> out.add(new EmpireJob(EmpireJob.Kind.CHART, String.valueOf(s.address()), 1, 16, 5)));
        for (Star.Role r : List.of(Star.Role.NEAR, Star.Role.FAR)) // where planets with Corsairs over them are, until others can be landed on
            out.add(new EmpireJob(EmpireJob.Kind.CORSAIRS, r.id, 3, 12 + 6 * r.ring, 6));
        EmpireRealms.realms(server).values().stream().filter(r -> !r.id().equals(giver) && EmpireRealms.Data.get(server).contact(town, r.id()).isEmpty())
                .sorted(Comparator.comparingDouble(r -> from.distance(g.star(r.home()).orElseThrow()))).limit(3)
                .forEach(r -> out.add(new EmpireJob(EmpireJob.Kind.CONTACT, r.id(), 1, 20, 6)));
        return out;
    }

    /** The most species of a planet any one of a town's players has surveyed. */
    private static int surveyed(MinecraftServer server, UUID town, String planetId, Planet planet) {
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return 0;
        List<String> ids = PlanetLife.speciesIds(server.overworld(), planet);
        return RivalCities.members(server, t).stream().mapToInt(m -> SurveyRules.surveyed(Voyage.Data.get(server).firsts(m, planetId), ids)).max().orElse(0);
    }

    /** How much of a job is done, up to what it needs. Spice counts what the player carries. */
    static int progress(ServerPlayer p, UUID town, String giver, EmpireJob j) {
        MinecraftServer server = p.server;
        int n = switch (j.kind()) {
            case DELIVER -> Spice.byId(j.target()).map(s -> Empires.count(p, Empires.item(s))).orElse(0);
            case SURVEY -> Planets.get(j.target()).map(planet -> surveyed(server, town, j.target(), planet)).orElse(0);
            case CHART -> {
                Set<Integer> charted = Galaxies.Data.get(server).charted(town);
                yield j.target().isEmpty() ? charted.size() - j.base() : star(Galaxies.galaxy(server), j.target()).filter(s -> charted.contains(s.address())).isPresent() ? 1 : 0;
            }
            case CONTACT -> EmpireRealms.Data.get(server).contact(town, j.target()).isPresent() ? 1 : 0;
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

    private static boolean pay(ServerPlayer p, UUID town, String giver, int index) {
        List<EmpireJob> open = open(p.server, town, giver);
        EmpireJob j = open.get(index);
        if (j.kind() == EmpireJob.Kind.DELIVER) Empires.take(p, Empires.item(Spice.byId(j.target()).orElseThrow()), j.need());
        if (j.kind().hunt()) Hunts.takeAll(p, Hunts.key(town, giver, j));
        Money.earn(p, j.pay(), MoneyRules.JOB);
        open.remove(index);
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        d.boards.get(Empires.key(town, giver)).done++;
        d.setDirty();
        if (!giver.equals(TOWN)) Standing.feel(p.server, town, giver, EmpireDeeds.JOB_DONE, j.standing(), p);
        open(p.server, town, giver, Galaxies.at(p));
        Notify.news(p, Notify.Tone.NEWS, giver.equals(TOWN) ? "voyage.job.done_town" : "voyage.job.done", Money.text(j.pay()), Empires.get(giver).map(Empire::name).orElse(""), j.standing());
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.JOB_DONE, j.kind().id));
        return true;
    }

    /** The jobs as the hail screen lists them, each with what it is about by name. */
    static ListTag rows(ServerPlayer p, UUID town, String giver) {
        ListTag out = new ListTag();
        for (EmpireJob j : open(p.server, town, giver, Galaxies.at(p))) {
            String name = switch (j.kind()) {
                case SURVEY -> Planets.get(j.target()).map(Planet::name).orElse(j.target());
                case CONTACT -> Empires.get(j.target()).map(Empire::name).orElse(j.target());
                case FETCH, SEEK -> Empires.get(giver).map(Empire::name).orElse(giver); // the place is for the clues to tell
                default -> star(Galaxies.galaxy(p.server), j.target()).map(Star::name).orElse(j.target());
            };
            CompoundTag row = row(j, name, progress(p, town, giver, j));
            if (j.kind().hunt()) row.put("Marks", Hunts.marks(p.server, town, j));
            out.add(row);
        }
        return out;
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
        return t;
    }

    public static Optional<EmpireJob> read(CompoundTag t) {
        List<dev.primordia.core.galaxy.Clues.Clue> clues = new ArrayList<>();
        for (net.minecraft.nbt.Tag c : t.getList("Clues", net.minecraft.nbt.Tag.TAG_STRING)) dev.primordia.core.galaxy.Clues.Clue.decode(c.getAsString()).ifPresent(clues::add);
        return EmpireJob.Kind.byId(t.getString("Kind")).map(k -> new EmpireJob(k, t.getString("Target"), t.getInt("Need"), t.getInt("Base"), t.getInt("Done"),
                t.getInt("Pay"), t.getInt("Standing"), t.getString("Text"), clues, t.getInt("Hop")));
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

    public static void forTestsCorsairDown(ServerPlayer p, String star) {
        corsairDown(p, star(Galaxies.galaxy(p.server), star).orElseThrow());
    }
}

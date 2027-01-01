package dev.primordia.neoforge.civ.war;

import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.util.Ids;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Thanks;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.neoforge.civ.field.LordMeetings;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.roam.LeaderRules;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.Deserters;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.TargetRules;
import dev.primordia.core.civ.roam.RoamRules.Want;
import dev.primordia.core.civ.roam.Pack;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.StopRules;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.Roamer.Purpose;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.species.GivenNames;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.Caravans;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.rival.Safety;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.RivalLife;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Parties on the roads that are no player's (docs/roaming-parties.md, rules in {@link RoamRules}): each rival city's lord with troops
 * of their own, and bands of robbers. Every one of them is out for a reason and says which. They are records in a file of their
 * own, moved a step at a time whether or not anyone sees them; while a player is near, a banner bearer and a few troops walk
 * for one, and none of those creatures is ever saved. Nothing here changes a rival city's record, its garrison or an army.
 */
public final class Roamers {
    private Roamers() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /**
     * Something on a road that lords should know of: robbers seen, or traders robbed.
     *
     * @param a    the city the road leads from, and {@code b} the one it leads to
     * @param band the robbers, while they are about
     */
    public record Trouble(UUID a, UUID b, Optional<UUID> band, double x, double z, long tick) {
        public boolean on(UUID from, UUID to) {
            return a.equals(from) && b.equals(to) || a.equals(to) && b.equals(from);
        }
    }

    /**
     * @param rested  the day each city's lord last came home
     * @param walked  the day each road was last walked to its end by a lord, by {@link #road}
     * @param day     the day whose dawn they last ate at
     * @param home    the parties whose lords are at home, as they came back: they set out again with what is left of them
     */
    public record Kept(List<Roamer> out, Map<UUID, Long> rested, List<Trouble> trouble, Map<String, Long> walked, long day, List<Roamer> home) {
        static final Kept NONE = new Kept(List.of(), Map.of(), List.of(), Map.of(), -1, List.of());

        public Kept {
            out = List.copyOf(out);
            rested = Map.copyOf(rested);
            trouble = List.copyOf(trouble);
            walked = Map.copyOf(walked);
            home = List.copyOf(home);
        }

        Kept withOut(List<Roamer> now) {
            return new Kept(now, rested, trouble, walked, day, home);
        }
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_roamers";
        /** A stack as garrisons and armies save one ({@link SquadNbt}). */
        private static final Codec<Squad> SQUAD = CompoundTag.CODEC.comapFlatMap(t -> SquadNbt.read(t).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Not a stack: " + t)), SquadNbt::write);
        private static final Codec<Roster> ROSTER = WorldCodecs.list(SQUAD).xmap(Roster::new, Roster::stacks);
        private static final Codec<Purpose> PURPOSE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(Goal::byId, g -> g.name().toLowerCase(java.util.Locale.ROOT), "goal").fieldOf("Goal").forGetter(Purpose::goal),
                WorldCodecs.UUID.fieldOf("Target").forGetter(Purpose::target),
                WorldCodecs.field(Codec.DOUBLE, "X", 0.0).forGetter(Purpose::x),
                WorldCodecs.field(Codec.DOUBLE, "Z", 0.0).forGetter(Purpose::z),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Purpose::since)
        ).apply(i, Purpose::new));
        private static final Codec<Roamer.Loot> LOOT = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("From").forGetter(Roamer.Loot::from),
                WorldCodecs.UUID.fieldOf("To").forGetter(Roamer.Loot::to),
                Codec.STRING.fieldOf("Item").forGetter(Roamer.Loot::item),
                Codec.INT.fieldOf("Crates").forGetter(Roamer.Loot::crates)
        ).apply(i, Roamer.Loot::new));
        private static final Codec<Pack> PACK = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Money", 0).forGetter(Pack::money),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Crates", Map.<String, Integer>of()).forGetter(Pack::crates),
                WorldCodecs.field(ROSTER, "Captives", Roster.NONE).forGetter(Pack::captives),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "Stops", Map.<UUID, Long>of()).forGetter(Pack::stops)
        ).apply(i, Pack::new));

        /** Where a band hides: two fields read as one, since a record has room for 16. */
        private record Hide(double x, double z) {}

        private static final com.mojang.serialization.MapCodec<Hide> HIDE = RecordCodecBuilder.mapCodec(i -> i.group(
                WorldCodecs.field(Codec.DOUBLE, "HideX", 0.0).forGetter(Hide::x),
                WorldCodecs.field(Codec.DOUBLE, "HideZ", 0.0).forGetter(Hide::z)
        ).apply(i, Hide::new));
        private static final Codec<Roamer> ROAMER = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Roamer::id),
                WorldCodecs.byName(Roamer.Kind.class).fieldOf("Kind").forGetter(Roamer::kind),
                WorldCodecs.UUID.fieldOf("City").forGetter(Roamer::city),
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Roamer::name),
                WorldCodecs.field(ROSTER, "Stacks", Roster.NONE).forGetter(Roamer::roster),
                PURPOSE.fieldOf("Purpose").forGetter(Roamer::purpose),
                Codec.STRING.fieldOf("Dim").forGetter(Roamer::dim),
                Codec.DOUBLE.fieldOf("X").forGetter(Roamer::x),
                Codec.DOUBLE.fieldOf("Z").forGetter(Roamer::z),
                HIDE.forGetter(r -> new Hide(r.hx(), r.hz())),
                WorldCodecs.field(Codec.INT, "Food", 0).forGetter(Roamer::food),
                WorldCodecs.field(Codec.LONG, "SetOut", 0L).forGetter(Roamer::setOut),
                WorldCodecs.field(Codec.LONG, "Inside", 0L).forGetter(Roamer::inside),
                WorldCodecs.field(Codec.LONG, "Until", 0L).forGetter(Roamer::until),
                WorldCodecs.optional(LOOT, "Loot").forGetter(Roamer::loot),
                WorldCodecs.optional(PACK, "Pack").forGetter(r -> Optional.of(r.pack()).filter(k -> !k.equals(Pack.NONE)))
        ).apply(i, (id, kind, city, name, roster, purpose, dim, x, z, hide, food, setOut, inside, until, loot, pack) ->
                new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hide.x(), hide.z(), food, setOut, inside, until, loot, pack.orElse(Pack.NONE))));
        private static final Codec<Trouble> TROUBLE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("A").forGetter(Trouble::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Trouble::b),
                WorldCodecs.optional(WorldCodecs.UUID, "Band").forGetter(Trouble::band),
                Codec.DOUBLE.fieldOf("X").forGetter(Trouble::x),
                Codec.DOUBLE.fieldOf("Z").forGetter(Trouble::z),
                Codec.LONG.fieldOf("Tick").forGetter(Trouble::tick)
        ).apply(i, Trouble::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ROAMER, () -> dev.primordia.neoforge.save.SaveBackups.unreadable(NAME)), "Out", List.<Roamer>of()).forGetter(Kept::out),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "Rested", Map.<UUID, Long>of()).forGetter(Kept::rested),
                WorldCodecs.field(WorldCodecs.list(TROUBLE, () -> dev.primordia.neoforge.save.SaveBackups.unreadable(NAME)), "Trouble", List.<Trouble>of()).forGetter(Kept::trouble),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "Walked", Map.<String, Long>of()).forGetter(Kept::walked),
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Kept::day),
                WorldCodecs.field(WorldCodecs.list(ROAMER, () -> dev.primordia.neoforge.save.SaveBackups.unreadable(NAME)), "Home", List.<Roamer>of()).forGetter(Kept::home)
        ).apply(i, Kept::new));
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.ROAMERS, CODEC, () -> Kept.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** What one look works on: the file's lists, changed freely and written back once. */
    static final class Work {
        final MinecraftServer server;
        final long now, day;
        final Map<UUID, Roamer> out = new LinkedHashMap<>();
        final Map<UUID, Long> rested;
        /** The parties at home, by their city. */
        final Map<UUID, Roamer> home = new LinkedHashMap<>();
        final List<Trouble> trouble;
        final Map<String, Long> walked;
        final List<RivalRoads.Out> roads;
        /** Which caravan each of those is, by the note itself: a city and players can own several from one place. */
        final Map<RivalRoads.Out, UUID> carts = new java.util.IdentityHashMap<>();
        /** The carts of cities' tribes: robbers go for them as they do for traders, but no lord guards them. */
        final List<RivalRoads.Out> wagons = new ArrayList<>();
        long fed;
        /** How many caravans have chosen where to go next in this step: each looks at every market, so the others wait for the step after. */
        int chose;
        private List<LordMeetings.Army> armies;
        /** The usual gap between neighbouring cities here, which every distance is weighed against. */
        final double gap;

        Work(MinecraftServer server) {
            this.server = server;
            targets = Targets.of(server);
            now = WorldClock.now(server);
            day = WorldClock.day(server);
            Kept k = Data.get(server).get();
            k.out().forEach(r -> out.put(r.id(), r));
            rested = new HashMap<>(k.rested());
            k.home().forEach(r -> home.put(r.city(), r));
            trouble = new ArrayList<>(k.trouble());
            walked = new HashMap<>(k.walked());
            roads = new ArrayList<>(RivalRoads.enabled() ? RivalRoads.out(server) : List.of());
            // Caravans are traders to those who guard the roads and those who rob them. One whose owners aren't on waits, and nobody touches it.
            for (Roamer r : k.out()) if (r.caravan() && !r.inside(now) && r.inside() == 0 && answers(server, r)) {
                RivalRoads.Out o = new RivalRoads.Out(RoadParties.Kind.TRADE, r.city(), r.purpose().target(), new RoadParties.Spot(r.x(), r.z(), 1, 0), 0);
                roads.add(o);
                carts.put(o, r.id());
            }
            for (Roamer r : k.out()) if (r.cart()) {
                RivalRoads.Out o = new RivalRoads.Out(RoadParties.Kind.TRADE, r.city(), r.city(), new RoadParties.Spot(r.x(), r.z(), 1, 0), 0);
                wagons.add(o);
                carts.put(o, r.id());
            }
            fed = k.day();
            gap = RoamRules.gap(RivalCityData.get(server).all().stream().filter(c -> RivalCityData.get(server).onMap(c) && c.dim().equals("minecraft:overworld")).map(c -> new double[]{c.x(), c.z()}).toList());
        }

        /** A lord's party is home, or what is left of it: it rests a day, and sets out again as it is now. */
        void home(Roamer r) {
            out.remove(r.id());
            rested.put(r.city(), day);
            home.put(r.city(), r.withInside(0));
        }

        void keep() {
            Kept next = new Kept(List.copyOf(out.values()), rested, trouble, walked, fed, List.copyOf(home.values()));
            change(server, k -> k.equals(next) ? k : next);
        }

        private List<LordMeetings.Army> travellers;

        /** The players robbers could go for, with an army or alone, looked up once in a step, and only if there are robbers. */
        List<LordMeetings.Army> travellers() {
            if (travellers == null) travellers = LordMeetings.travellers(server);
            return travellers;
        }

        /** The armies players have with them, looked up once in a step, and only if a lord asks. */
        List<LordMeetings.Army> armies() {
            if (armies == null) armies = LordMeetings.armies(server);
            return armies;
        }

        private List<RivalCity> shelters;

        /** The cities and castles somebody on the road may run to, looked up once in a step, and only if one has to. */
        List<RivalCity> shelters() {
            if (shelters == null) shelters = RivalCityData.get(server).places().stream().filter(c -> !Sieges.shut(server, c.id())).toList();
            return shelters;
        }

        final Targets targets;

        /** A city or castle, or where a lord without a city lives ({@link Clans#home}). */
        Optional<RivalCity> city(UUID id) {
            return Clans.home(server, id);
        }

        /** Lords who go by another id since this step began. */
        final Map<UUID, UUID> renamed = new HashMap<>();

        long troubleAgo(UUID a, UUID b) {
            return trouble.stream().filter(t -> t.on(a, b)).mapToLong(t -> now - t.tick()).min().orElse(Long.MAX_VALUE);
        }

        /** Robbers were seen, or did something, on a road: one note for each band, the latest. */
        void report(UUID a, UUID b, @Nullable UUID band, double x, double z) {
            // Robbers seen again are still the trouble of the road they were first known on.
            Trouble was = band == null ? null : trouble.stream().filter(t -> t.band().filter(band::equals).isPresent()).findFirst().orElse(null);
            trouble.removeIf(t -> band != null ? t.band().filter(band::equals).isPresent() : t.band().isEmpty() && t.on(a, b));
            trouble.add(new Trouble(was == null ? a : was.a(), was == null ? b : was.b(), Optional.ofNullable(band), x, z, now));
        }
    }

    /** Robbers who run from a lord run this much faster than they walk. */
    private static final double FLEES = 1.1;

    static String road(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? a + " " + b : b + " " + a;
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.ROAMING_PARTIES) && RivalCities.enabled();
    }

    public static List<Roamer> all(MinecraftServer server) {
        return Data.get(server).get().out();
    }

    /**
     * Whether a lord's party has nobody to lead it: whoever set out with it has fallen, and another leads its city now, from home
     * ({@link Leaders}). Its troops go home, and only then does the new leader set out with a party of their own.
     */
    public static boolean leaderless(MinecraftServer server, Roamer r) {
        return r.lord() && !r.name().equals(Leaders.name(server, r.city()));
    }

    /** Whether a city's lord is out on the roads. A capital's lord is its ruler. */
    public static boolean away(MinecraftServer server, UUID city) {
        return all(server).stream().anyMatch(r -> r.lord() && r.city().equals(city) && !leaderless(server, r));
    }

    /** The party of a city's lord, if they are out with it. */
    public static Optional<Roamer> lordOf(MinecraftServer server, UUID city) {
        return all(server).stream().filter(r -> r.lord() && r.city().equals(city) && !leaderless(server, r)).findFirst();
    }

    /** The city whose walls a party is within, if it is in one. */
    public static Optional<RivalCity> within(MinecraftServer server, Roamer r) {
        return r.inside(WorldClock.now(server)) ? RivalCityData.get(server).get(Clans.place(server, r.purpose().target())) : Optional.empty();
    }

    /** The lords who are within a city now, for food, for troops or to be safe. */
    public static List<Roamer> guests(MinecraftServer server, UUID city) {
        return all(server).stream().filter(r -> r.lord() && !leaderless(server, r) && within(server, r).filter(c -> c.id().equals(city)).isPresent()).toList();
    }

    /** Whether a lord came home so lately that they aren't riding out yet. */
    public static boolean rests(MinecraftServer server, UUID city) {
        return WorldClock.day(server) - Data.get(server).get().rested().getOrDefault(city, -100L) <= RoamRules.REST;
    }

    /** Every change to who is out. When a lord sets out or comes home, who stands by their city's bell is named anew: a capital has its ruler there, or a governor. */
    private static void change(MinecraftServer server, UnaryOperator<Kept> how) {
        Set<UUID> was = lords(server);
        Data.get(server).update(how);
        Set<UUID> now = lords(server);
        for (UUID c : was) if (!now.contains(c)) RivalCityWorld.titleChief(server, c);
        for (UUID c : now) if (!was.contains(c)) RivalCityWorld.titleChief(server, c);
    }

    private static Set<UUID> lords(MinecraftServer server) {
        return all(server).stream().filter(r -> r.lord() && !leaderless(server, r)).map(Roamer::city).collect(Collectors.toSet());
    }

    public static Optional<Roamer> get(MinecraftServer server, UUID id) {
        return all(server).stream().filter(r -> r.id().equals(id)).findFirst();
    }

    /** How many of a party can fight: what its flag shows. */
    public static int number(MinecraftServer server, Roamer r) {
        return r.roster().fit(WorldClock.day(server));
    }

    public static double strength(MinecraftServer server, Roamer r) {
        return SquadRules.strength(r.roster().stacks(), WorldClock.day(server));
    }

    /** How many of a city's garrison are out as its patrol: they keep it safe as those on its walls do, and nobody takes their places. */
    public static int patrolling(MinecraftServer server, UUID city) {
        int n = 0;
        for (Roamer r : all(server)) if (r.guards() && r.city().equals(city)) n += number(server, r);
        return n;
    }

    /** Blocks a second it makes; robbers who carry crates are slower, and a patrol, which carries nothing, is faster. */
    public static double pace(Roamer r) {
        if (r.caravan() || r.cart()) return RoadParties.SPEED * Caravans.bodyNow(r.id()).pace();
        return PartyRules.march(r.roster().stacks()) * (r.loot().isPresent() ? RoamRules.LADEN : 1) * (r.guards() ? dev.primordia.core.civ.roam.PatrolRules.LIGHT : 1);
    }

    /** The cities that stand under one ruler with this one, itself among them. */
    public static List<UUID> realm(MinecraftServer server, UUID city) {
        if (RivalActs.holder(server, city).isPresent()) return List.of(city); // a city players hold has no lords, and none comes to help it
        return Civilizations.of(server, city).map(Civilization::cities).orElse(List.of(city));
    }

    /** A city rises against its ruler ({@code Unrest}): this share of its garrison stays true to them and falls, its people take up arms until it is as full as it fills itself, and its own lord, who is one of its people, makes for home. */
    public static void rose(MinecraftServer server, UUID city, double falls) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElseThrow();
        Roster all = new Roster(c.roster().garrison());
        data.put(dev.primordia.core.civ.rival.Garrisons.armed(c.withGarrison(fewer(all, (int) Math.round(all.size() * falls)).stacks()), c.guardsAtMost()));
        long now = WorldClock.now(server);
        change(server, k -> new Kept(k.out().stream().map(r -> r.lord() && r.city().equals(city) ? r.with(new Purpose(Goal.HOME, city, c.x() + 0.5, c.z() + 0.5, now)) : r).toList(), k.rested(), k.trouble(), k.walked(), k.day(), k.home()));
    }

    /** The same with the castles their lords hold: all that they defend. */
    static List<UUID> lands(MinecraftServer server, UUID city) {
        List<UUID> cities = realm(server, city), out = new ArrayList<>(cities);
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : data.castles()) if (data.lord(c.id()).filter(cities::contains).isPresent()) out.add(c.id());
        return out;
    }

    /** Whether a party is of a side with these cities: its lord's city is one of them, or the capital a lord without one lives at. */
    static boolean ours(MinecraftServer server, List<UUID> realm, Roamer r) {
        return realm.contains(r.city()) || r.lord() && realm.contains(Clans.place(server, r.city()));
    }

    /** What every lord of a side goes by: its cities, and its families without one. */
    private static List<UUID> side(MinecraftServer server, UUID city) {
        List<UUID> out = new ArrayList<>(realm(server, city));
        for (var c : Clans.landless(server)) if (out.contains(Clans.place(server, c.id()))) out.add(c.id());
        return out;
    }

    /** How many troops the lord of a city should have, or one without a city. */
    public static int full(MinecraftServer server, RivalCity c) {
        return RoamRules.troops(Clans.leads(server, c), Civilizations.isSeat(server, c.id()) && realm(server, c.id()).size() > 1);
    }

    /** Whether a city is one a lord rides from or to: it stands, acts for itself, and its people walk on dry land. */
    static boolean stands(MinecraftServer server, RivalCity c) {
        RivalCity at = Clans.real(server, c);
        return RivalCityData.get(server).onMap(at) && c.dwelling().buildable() && RivalActs.free(server, at.id());
    }

    /**
     * Whether a lord of {@code home} may go against a city: one that stands, or one a town of players holds while that lord's side is
     * at war with them and the war goes on ({@code docs/town-wars.md}).
     */
    static boolean foe(MinecraftServer server, RivalCity home, RivalCity c) {
        if (dev.primordia.neoforge.civ.rival.Conquest.sheltered(server, home, c)) return false;
        if (stands(server, c)) return true;
        return RivalCityData.get(server).onMap(c) && c.dwelling().buildable() && TownSides.enabled() && RivalActs.holder(server, c.id()).isPresent() && RealmWars.atWar(server, home.id(), c.id());
    }

    /** Whether robbing what a city waits for is fair: a city a town holds can do nothing about it while nobody of that town is on. */
    static boolean answers(MinecraftServer server, UUID city) {
        return RivalActs.holder(server, city).map(t -> dev.primordia.neoforge.civ.rival.RivalMinds.on(server, t)).orElse(true);
    }

    /** The same for a caravan: a player's waits while nobody of their town is on. */
    private static boolean answers(MinecraftServer server, Roamer caravan) {
        return Caravans.trade(server, caravan.id()).owner().map(o -> dev.primordia.neoforge.civ.rival.PlayerCaravans.on(server, o)).orElseGet(() -> answers(server, caravan.city()));
    }

    /** How far from a city's middle someone stands who comes from that way. */
    private static double out(RivalCity c, double dx, double dz) {
        return c.ground().wayOut(dx, dz, c.size()) + 10;
    }

    /** The farthest anyone who stands outside a city is from its middle. */
    static int out(RivalCity c) {
        return c.reach() + 10;
    }

    /** Where somebody who comes to a city from a place stops: outside its wall, on their side of it. */
    static double[] gate(RivalCity c, double x, double z) {
        double dx = x - (c.x() + 0.5), dz = z - (c.z() + 0.5), l = Math.hypot(dx, dz);
        if (l < 1e-6) return gate(c, x + 1, z);
        double out = out(c, dx, dz);
        return new double[]{c.x() + 0.5 + dx / l * out, c.z() + 0.5 + dz / l * out};
    }

    static boolean at(Roamer r, RivalCity c) {
        return r.from(c.x() + 0.5, c.z() + 0.5) <= out(c, r.x() - c.x() - 0.5, r.z() - c.z() - 0.5) + RoamRules.THERE;
    }

    /** How strong the lord of a city's troops are, out on the roads or as they last set out; 0 at home. */
    public static double leads(MinecraftServer server, UUID city) {
        return Data.get(server).get().out().stream().filter(o -> o.lord() && o.city().equals(city)).mapToDouble(o -> strength(server, o)).sum();
    }

    // ---- each look --------------------------------------------------------------------------------------------------

    public static void register() {
        WorldClock.every(PartyRules.STEP, Roamers::tick);
        WorldClock.every(10, server -> {
            for (var e : List.copyOf(SHOWN.get().entrySet())) e.getValue().walk(HEADS.get().get(e.getKey()));
            ENTERING.get().values().removeIf(Shown::entered);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CreatureEntity c)) return;
            walksFor(c).or(() -> CartGuards.of(c).map(CartGuards::caravan)).flatMap(id -> get(p.server, id)).ifPresent(r -> {
                // Lords, robbers and caravans are spoken to (LordMeetings); whoever can't be only says what they are about.
                if (!dev.primordia.neoforge.civ.field.LordMeetings.open(p, r, r.caravan() ? bearer(r.id()).orElse(c) : c)) Notify.bar(p, Notify.Tone.NOTE, "civ.roam.says", who(p.server, r), number(p.server, r), doing(p.server, r));
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            });
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Roamers::struckDown);
    }

    /**
     * A player in Creative, whom alone nothing keeps from it, has struck down one who bears a party's banner. They are dead: a leader's city has
     * another from now, and the next in the column takes up the banner. Where leaders can't fall they are unhurt.
     */
    private static void struckDown(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || !(e.getSource().getEntity() instanceof ServerPlayer p) || Armies.lies(c)) return;
        MinecraftServer server = p.server;
        for (var shown : List.of(SHOWN.get(), ENTERING.get())) {
            UUID id = shown.entrySet().stream().filter(x -> x.getValue().bearer == c).map(Map.Entry::getKey).findFirst().orElse(null);
            Roamer r = id == null ? null : get(server, id).orElse(null);
            if (r == null) continue;
            if (r.lord() && !leaderless(server, r)) {
                if (!Leaders.canFall()) {
                    c.setHealth(c.getMaxHealth());
                    e.setCanceled(true);
                    return;
                }
                Leaders.struckDown(server, r.city(), p.getDisplayName());
            }
            if (!Armies.lies(c)) bannerFalls(server, r, shown); // robbers, whoever leads a party without a leader, or one on their way in by a gate
            return;
        }
    }

    static void tick(MinecraftServer server) {
        if (!enabled() || server.getPlayerList().getPlayerCount() == 0) {
            for (UUID id : showing()) putAway(id);
            return;
        }
        step(server);
    }

    private static void step(MinecraftServer server) {
        Work w = new Work(server);
        boolean look = w.now / RoamRules.LOOK != (w.now - PartyRules.STEP) / RoamRules.LOOK;
        if (w.fed != w.day) dawn(w);
        for (Roamer r : List.copyOf(w.out.values())) {
            if (!w.out.containsKey(r.id())) continue; // beaten by one that went before it
            if (met(r.id(), w.now)) continue; // a player speaks to them, or fights them
            Roamer next = next(w, r, r.lord() && looks(w, r));
            if (next == null) w.out.remove(r.id());
            else w.out.put(r.id(), next);
        }
        LordRaids.prune(w.out);
        meet(w);
        LordSieges.step(w, look);
        if (look && dev.primordia.neoforge.civ.rival.RealmBench.asked()) benched(w);
        TownSides.seen(w.server);
        LordArmies.step(w, look);
        if (look && !dev.primordia.neoforge.util.SharedTestWorld.is(server)) { // on the test server only a test sends anyone out
            setOut(w);
            TownPatrols.setOut(w);
        }
        w.trouble.removeIf(t -> w.now - t.tick() > RoamRules.TROUBLED || t.band().isPresent() && !w.out.containsKey(t.band().get()) && w.now - t.tick() > RoamRules.FRESH);
        w.keep();
        Caravans.only(server, w.out.keySet());
        for (var e : List.copyOf(SHOWN.get().entrySet())) {
            Roamer last = e.getValue().last;
            if (!w.out.containsKey(e.getKey())) enter(server, e.getKey(), last.lord() || last.guards() ? w.city(last.city()).orElse(null) : null); // home
        }
        HEADS.get().keySet().retainAll(w.out.keySet());
        PUT.get().retainAll(w.out.keySet());
        LEGS.get().keySet().retainAll(w.out.keySet());
        PLANS.get().keySet().retainAll(w.out.keySet());
        GAVE_UP.get().values().removeIf(until -> until <= w.now);
        SIGHTED.get().keySet().removeIf(c -> !w.out.containsKey(c.lord()) || !w.out.get(c.lord()).purpose().same(Goal.HUNT, c.foe()));
        for (Roamer r : w.out.values()) show(server, r, w.now);
        FROM.get().keySet().removeIf(id -> !ENTERING.get().containsKey(id));
    }

    /** One step of any party; null once it is off the roads. */
    @Nullable
    private static Roamer next(Work w, Roamer r, boolean look) {
        return switch (r.kind()) {
            case LORD -> lord(w, r, look);
            case BAND, DESERTERS -> band(w, r);
            case CARAVAN -> caravan(w, r);
            case CART -> TribeCarts.step(w, r);
            case GUARDS -> TownPatrols.step(w, r);
        };
    }

    /** Whether a lord thinks again now. Each does at every {@link RoamRules#LOOK}, but not all at the same step: with many on the roads that step would be a long one. */
    private static boolean looks(Work w, Roamer r) {
        return Math.floorMod(w.now / PartyRules.STEP + r.id().hashCode(), RoamRules.LOOK / PartyRules.STEP) == 0;
    }

    /** A new day: every party on the road eats, and a lord's with nothing left loses somebody. */
    private static void dawn(Work w) {
        boolean first = w.fed < 0;
        w.fed = w.day;
        if (first) return;
        for (Roamer r : List.copyOf(w.out.values())) {
            if (!r.lord() || r.inside(w.now)) continue;
            Roamer fed = (r.food() > 0 ? r : r.with(fewer(r.roster(), 1))).withFood(r.food() - 1);
            fed = fed.with(fed.pack().with(Stops.guarded(fed.pack().captives(), fed.roster().fit(w.day))));
            RivalCity home = w.city(r.city()).orElse(null);
            w.out.put(r.id(), home == null ? fed : Stops.income(fed, home));
        }
        w.home.keySet().removeIf(id -> w.city(id).isEmpty()); // a family that is no more
        // Those at home find new troops there each dawn.
        w.home.replaceAll((city, r) -> w.city(city).map(c -> Stops.leave(w.server, Stops.income(r, c), c, c, full(w.server, c))).orElse(r));
        Caravans.dawn(w.server, w.out.values());
        if (!dev.primordia.neoforge.util.SharedTestWorld.is(w.server)) caravans(w); // on the test server only a test sends anyone out
    }

    /** A roster with so many fewer, the least trained first; the last one always stays. */
    static Roster fewer(Roster roster, int n) {
        Roster r = roster;
        for (int i = 0; i < n && r.size() > 1; i++) {
            Squad s = r.stacks().stream().min(Comparator.comparing(Squad::rank).thenComparing(Squad::id)).orElseThrow();
            r = r.change(s.id(), x -> x.withSize(x.size() - 1));
        }
        return r;
    }

    /** So many fall in a fight nobody sees: some dead, the others hurt ({@link StopRules#fall}). */
    static Roster fall(MinecraftServer server, Roster roster, int n, long today) {
        return StopRules.fall(roster, n, today, server.overworld().getRandom()::nextDouble);
    }

    // ---- a lord -----------------------------------------------------------------------------------------------------

    /** One step of a lord; null once they are home, or their city is no longer theirs to serve. */
    @Nullable
    private static Roamer lord(Work w, Roamer r, boolean look) {
        MinecraftServer server = w.server;
        RivalCity home = w.city(r.city()).filter(c -> stands(server, c)).orElse(null);
        if (home == null) return null;
        if (LordSieges.storms(r)) return go(w, r);
        if (r.inside(w.now)) return r;
        if (leaderless(server, r)) { // they take up nothing new, and are home for good once they are there
            if (at(r, home)) {
                w.home(r);
                return null;
            }
            double[] door = gate(home, r.x(), r.z());
            return go(w, aimed(w, r.withInside(0), Goal.HOME, home.id(), door[0], door[1]));
        }
        Roamer led = LordArmies.led(w, r); // one who has joined an army goes where its leader goes
        if (led != null) return led;
        Roamer now = r;
        boolean think = look;
        int full = full(server, home);
        if (r.inside() != 0) { // they come out of a city fed, and with those who would join
            RivalCity in = w.city(r.purpose().target()).or(() -> r.purpose().goal() == Goal.FLEE ? refuge(w, r) : Optional.empty()).orElse(null);
            if (in != null) FROM.get().put(r.id(), in.id());
            now = now.withInside(0);
            if (in != null) now = Stops.leave(server, now, home, in, full);
            Purpose plan = PLANS.get().remove(r.id());
            if (plan != null) now = now.with(plan); // who ran in here goes on with what they were about
            think = true;
        } else if (arrived(w, now)) {
            switch (now.purpose().goal()) {
                case HOME -> {
                    w.home(Stops.arrive(server, now, home));
                    return null;
                }
                case RECRUIT, SUPPLY -> {
                    var camp = LordRaids.tribe(server, now.purpose().target()).orElse(null);
                    RivalCity in = w.city(now.purpose().target()).orElse(null);
                    if (in != null && !now.pack().stoppedAt(in.id(), w.day)) return Stops.arrive(server, now, in).withInside(w.now + RoamRules.STAY);
                    if (camp != null) now = Stops.hire(server, now, camp, full);
                    think = true;
                }
                case PATROL -> {
                    if (!now.purpose().target().equals(r.city())) w.walked.put(road(r.city(), now.purpose().target()), w.day); // walked once they reach its far end
                    RivalCity in = w.city(now.purpose().target()).orElse(null);
                    if (in != null && Stops.passes(server, now, home, in, full)) return Stops.arrive(server, now, in).withInside(w.now + RoamRules.STAY);
                    think = true;
                }
                case FLEE -> { // safe behind a wall of their side's
                    RivalCity in = refuge(w, now).orElse(null);
                    return (in == null ? now : Stops.arrive(server, now, in)).withInside(w.now + RoamRules.STAY);
                }
                case RAID -> {
                    // A town of players, in a war with them: they wait outside it for a night with somebody home (TownRaids.lord).
                    var town = dev.primordia.neoforge.civ.TownSavedData.get(server).get(now.purpose().target()).orElse(null);
                    if (town != null) {
                        var ended = TownRaids.lordResult(now.id()).orElse(null);
                        if (ended != null) {
                            Roamer came = now;
                            now = now.with(fewer(now.roster(), ended.killed()));
                            if (ended.beaten()) deserted(w, List.of(came), Map.of(came.id(), Deserters.gone(came.roster(), now.roster())), came.roster().size() - now.roster().size(), false);
                            if (ended.beaten() && now.roster().size() < RoamRules.BROKEN) {
                                w.home(now);
                                return null;
                            }
                            return go(w, now.with(new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now)));
                        }
                        if (TownRaids.lordAt(town.id(), now.id())) break; // it goes on
                        if (!TownRaids.lordMay(server, town, Clans.real(server, home))) return go(w, now.with(new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now)));
                        TownRaids.lordCamps(server, town, Clans.real(server, home), now.id(), now.name(), now.roster().size());
                        // The ruler himself comes to take it, after a day before it. Any other lord raids it the first night.
                        boolean ruler = HeldTowns.enabled() && Civilizations.isSeat(server, home.id());
                        if (!ruler || TownRaids.lordCamped(server, now.id())) TownRaids.lord(server, town, Clans.real(server, home), now.id(), now.name(), now.roster().size(), ruler);
                        break;
                    }
                    var camp = LordRaids.tribe(server, now.purpose().target()).orElse(null);
                    RivalCity victim = camp == null ? w.city(now.purpose().target()).orElse(null) : dev.primordia.neoforge.tribe.Villages.city(server, camp.id()).orElse(null);
                    // Not past a lord of theirs who stands there and would dare to fight: that one has to be beaten first.
                    Roamer at = now;
                    double guards = victim == null ? 0 : w.out.values().stream().filter(o -> (o.lord() || o.guards()) && !o.inside(w.now) && ours(server, realm(server, victim.id()), o) && o.from(at.x(), at.z()) <= RoamRules.DEFENDS)
                            .mapToDouble(o -> strength(server, o)).sum();
                    boolean may = victim != null && w.city(r.city()).filter(h -> foe(server, h, victim)).isPresent() && RealmWars.atWar(server, r.city(), victim.id()) && !RoamRules.runs(strength(server, now), guards);
                    if (may && camp != null) {
                        LordRaids.Went went = LordRaids.step(server, now, home, camp, w.day);
                        now = went.lord().with(fall(server, went.lord().roster(), went.fell(), w.day));
                        if (went.step() == LordRaids.Step.GOES_ON) break; // they stay until they have everything
                        if (went.step() == LordRaids.Step.BEATEN && now.roster().fit(w.day) < RoamRules.BROKEN) {
                            w.home(now);
                            return null;
                        }
                    } else if (may && victim.lastDefeatDay() < w.day) RivalActs.raidCity(server, home, victim);
                    return go(w, now.with(new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now)));
                }
                case GARRISON -> {
                    now = LordSieges.leave(server, now, now.purpose().target(), full);
                    think = true;
                }
                case HUNT -> { // nobody is where they were seen
                    UUID band = now.purpose().target();
                    if (!w.out.containsKey(band) || w.out.get(band).from(now.x(), now.z()) > RoamRules.SEES * CityPeople.eyes(server, now)) w.trouble.removeIf(t -> t.band().filter(band::equals).isPresent());
                    think = true;
                }
                default -> {}
            }
        }
        // Robbers a lord sees are known to every lord.
        double sees = RoamRules.SEES * CityPeople.eyes(server, now);
        for (Roamer o : w.out.values())
            if (o.band() && o.from(now.x(), now.z()) <= sees) {
                if (!now.purpose().same(Goal.HUNT, o.id())) think = true; // seen this step: nobody waits for the next look to go for them
                w.report(o.city(), RivalActs.Data.get(server).partner(o.city()).orElse(o.city()), o.id(), o.x(), o.z());
            }
        // One who has chased long enough has lost them, until somebody sees them again.
        if (now.purpose().goal() == Goal.HUNT && w.now - now.purpose().since() > RoamRules.CHASE) {
            UUID lost = now.purpose().target();
            w.trouble.removeIf(t -> t.band().filter(lost::equals).isPresent());
            think = true;
        }
        // Whoever is near and could be fought, or has to be run from, comes before the plan. Afterwards they take it up again.
        PartyWits.Act act = weigh(w, now, home);
        if (act.what() != PartyWits.What.CARRY_ON) return go(w, turnedTo(w, now, act));
        Purpose plan = PLANS.get().remove(now.id());
        if (plan != null || now.purpose().goal() == Goal.FLEE) {
            if (plan != null) now = now.with(plan);
            think = true;
        }
        if (think) {
            Roamer asked = now;
            Optional<Want> best = RoamRules.best(wants(w, now, home), Optional.of(now.purpose()));
            if (best.isEmpty()) return now.with(new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now));
            Want want = best.get();
            now = now.with(asked.purpose().same(want.goal(), want.target()) ? asked.purpose().to(want.x(), want.z()) : new Purpose(want.goal(), want.target(), want.x(), want.z(), w.now));
        } else now = now.with(now.purpose().to(aim(w, now)[0], aim(w, now)[1]));
        return go(w, now);
    }

    // ---- whom a lord meets (PartyWits) --------------------------------------------------------------------------------

    private static final ServerScoped<Map<UUID, Purpose>> PLANS = ServerScoped.of(HashMap::new); // memory-only: what a lord was about before they turned to somebody near; after a restart they weigh everything anew
    private record Chase(UUID lord, UUID foe) {}
    private static final ServerScoped<Map<Chase, Long>> GAVE_UP = ServerScoped.of(HashMap::new); // memory-only: until when a lord leaves alone whom they chased in vain; a restart lets them try again

    private static final ServerScoped<Map<Chase, Long>> SIGHTED = ServerScoped.of(HashMap::new); // memory-only: since when a lord has had whom they chase in sight; after a restart the chase begins anew

    /** For how long a lord has chased somebody: the way to them before they were in sight doesn't count, unless it was too long. */
    private static long chased(Work w, Roamer r, UUID foe, double far) {
        if (!r.purpose().same(Goal.HUNT, foe)) return 0;
        Long sighted = far <= 2 * PartyWits.SEES ? SIGHTED.get().computeIfAbsent(new Chase(r.id(), foe), k -> w.now) : SIGHTED.get().get(new Chase(r.id(), foe));
        long rode = w.now - r.purpose().since();
        return sighted != null ? w.now - sighted : rode > RoamRules.RIDES ? rode : 0;
    }

    private static boolean gaveUp(UUID lord, UUID foe, long now) {
        return GAVE_UP.get().getOrDefault(new Chase(lord, foe), 0L) > now;
    }

    /**
     * What a lord makes of the enemies near them, as a lord does in Bannerlord ({@link PartyWits}): enemy lords and players' armies alike, each
     * with the friends beside it. One they can beat and catch they go for, from a stronger one they run.
     */
    private static PartyWits.Act weigh(Work w, Roamer r, RivalCity home) {
        MinecraftServer server = w.server;
        if (!RealmWars.atWar(server, r.city())) return PartyWits.NOTHING;
        double eyes = CityPeople.eyes(server, r), look = 2 * PartyWits.SEES * eyes;
        boolean army = LordArmies.joined(server, r.city()) > 0;
        List<PartyWits.Other> foes = new ArrayList<>(), friends = new ArrayList<>();
        Map<UUID, LordMeetings.Army> players = new HashMap<>();
        for (Roamer o : w.out.values())
            if (o.lord() && !o.inside(w.now) && o.dim().equals(r.dim()) && o.from(r.x(), r.z()) <= look && RealmWars.atWar(server, r.city(), o.city())) foes.add((army ? other(server, o).plain() : other(server, o)).seen(eyes));
        for (LordMeetings.Army a : w.armies()) {
            double far = r.from(a.x(), a.z());
            if (!a.dim().equals(r.dim()) || far > look * a.shown() || !RealmWars.atWar(server, r.city(), a.town().id()) || TownRaids.lordAt(a.town().id(), r.id())) continue;
            players.put(a.party(), a);
            foes.add(new PartyWits.Other(a.party(), a.x(), a.z(), a.strength() / LordMeetings.scale(server, r), a.pace(), far <= MeetingRules.CALL, eyes * a.shown())); // this near, an army is met however fast it is
        }
        if (foes.isEmpty()) return PartyWits.NOTHING;
        // Nobody is chased for ever.
        if (r.purpose().goal() == Goal.HUNT && foes.stream().anyMatch(f -> f.id().equals(r.purpose().target()) && chased(w, r, f.id(), r.from(f.x(), f.z())) > RoamRules.CHASE))
            GAVE_UP.get().put(new Chase(r.id(), r.purpose().target()), w.now + MeetingRules.PARTED);
        List<UUID> realm = realm(server, r.city());
        for (Roamer o : w.out.values())
            if (o.lord() && !o.id().equals(r.id()) && !o.inside(w.now) && o.dim().equals(r.dim()) && o.from(r.x(), r.z()) <= PartyWits.SEES && ours(w.server, realm, o)) friends.add(other(server, o));
        int valour = home.trait() == RivalTrait.MARTIAL ? 1 : 0, mercy = Math.max(0, TargetRules.mercy(home.trait()));
        return PartyWits.decide(other(server, r), friends, friends, foes, r.x(), r.z(), look * ScoutRules.LARGE, true, r.purpose().goal() == Goal.FLEE,
                PartyWits.nerve(valour, mercy) * turnsAside(w, r), f -> r.from(f.x(), f.z()) <= PartyWits.SEES * eyes * (players.containsKey(f.id()) ? players.get(f.id()).shown() : 1)
                        && !gaveUp(r.id(), f.id(), w.now) && (!players.containsKey(f.id()) || mayHunt(w, r, players.get(f.id()))));
    }

    static PartyWits.Other other(MinecraftServer server, Roamer r) {
        return new PartyWits.Other(r.id(), r.x(), r.z(), strength(server, r), pace(r), false, r.lord() ? PartyWits.looms(LordArmies.joined(server, r.city())) : 1);
    }

    /** How readily a lord leaves what they are about for a foe: not at all in need or on the way home, in an army, or at a siege or a raid; hardly on the way to defend a place. */
    private static double turnsAside(Work w, Roamer r) {
        Purpose p = r.purpose().goal() == Goal.HUNT ? PLANS.get().getOrDefault(r.id(), r.purpose()) : r.purpose();
        if (r.food() <= 0 || LordArmies.of(w.server, r.city()).isPresent()) return 0;
        return switch (p.goal()) {
            case FLEE, HOME, RECRUIT, SUPPLY, BESIEGE -> 0;
            case RAID -> p.equals(r.purpose()) && arrived(w, r) ? 0 : 1;
            case DEFEND -> r.from(p.x(), p.z()) <= PartyWits.SEES ? 1 : PartyWits.BUSY; // once there, whoever threatens the place is what they came for
            default -> 1;
        };
    }

    /**
     * Whether a lord may go for a player's army. Only one lord does at a time, with those beside them; and nobody begins it far from their own
     * side's land or by the army's own Hall, where a siege and a raid have rules of their own.
     */
    private static boolean mayHunt(Work w, Roamer r, LordMeetings.Army a) {
        if (!a.open() || LordMeetings.leaves(w.server, a.player(), r)) return false;
        if (r.purpose().same(Goal.HUNT, a.party())) return true;
        if (w.out.values().stream().anyMatch(o -> !o.id().equals(r.id()) && o.lord() && o.purpose().same(Goal.HUNT, a.party()) && o.from(r.x(), r.z()) > PartyWits.TOGETHER)) return false;
        if (a.town().hall().dim().equals(a.dim()) && Math.hypot(a.town().hall().x() - a.x(), a.town().hall().z() - a.z()) < RoamRules.HALL) return false;
        return inLand(w, r.city(), r.dim(), r.x(), r.z());
    }

    /** A lord who goes for somebody, or runs from them: to a safe place of their side's near by, or behind a friend who is the stronger. */
    private static Roamer turnedTo(Work w, Roamer r, PartyWits.Act act) {
        PartyWits.Other foe = act.foe().orElseThrow();
        if (r.purpose().goal() != Goal.FLEE && !r.purpose().same(Goal.HUNT, foe.id())) PLANS.get().putIfAbsent(r.id(), r.purpose());
        if (act.what() == PartyWits.What.ATTACK) return aimed(w, r, Goal.HUNT, foe.id(), foe.x(), foe.z());
        List<double[]> safe = new ArrayList<>();
        for (RivalCity c : refuges(w, r)) safe.add(gate(c, r.x(), r.z()));
        List<UUID> realm = realm(w.server, r.city());
        for (Roamer o : w.out.values())
            if (o.lord() && !o.id().equals(r.id()) && !o.inside(w.now) && o.dim().equals(r.dim()) && ours(w.server, realm, o) && strength(w.server, o) > foe.strength()) safe.add(new double[]{o.x(), o.z()});
        double[] to = PartyWits.away(other(w.server, r), List.of(foe), safe);
        return aimed(w, r, Goal.FLEE, foe.id(), to[0], to[1]);
    }

    /** The cities and castles of their side a lord can go into now. */
    static List<RivalCity> refuges(Work w, Roamer r) {
        return lands(w.server, r.city()).stream().map(w::city).flatMap(Optional::stream).filter(c -> stands(w.server, c) && c.dim().equals(r.dim()) && LordSieges.on(w.server, c.id()).isEmpty() && Sieges.on(w.server, c.id()).isEmpty()).toList();
    }

    /** The one of them whose gate a lord stands at. */
    private static Optional<RivalCity> refuge(Work w, Roamer r) {
        return refuges(w, r).stream().filter(c -> at(r, c)).findFirst();
    }

    /** Whether a lord has got where their purpose takes them. */
    private static boolean arrived(Work w, Roamer r) {
        return switch (r.purpose().goal()) {
            case PATROL, RECRUIT, SUPPLY, HOME, GARRISON -> w.city(r.purpose().target()).map(c -> at(r, c))
                    .or(() -> LordRaids.tribe(w.server, r.purpose().target()).map(t -> r.from(t.camp().x() + 0.5, t.camp().z() + 0.5) <= RoamRules.THERE)).orElse(true);
            case HUNT -> r.from(r.purpose().x(), r.purpose().z()) <= RoamRules.THERE;
            case RAID -> dev.primordia.neoforge.civ.TownSavedData.get(w.server).get(r.purpose().target()).isPresent() ? r.from(r.purpose().x(), r.purpose().z()) <= RoamRules.THERE
                    : w.city(r.purpose().target()).map(c -> at(r, c)).or(() -> LordRaids.tribe(w.server, r.purpose().target()).map(t -> r.from(t.camp().x() + 0.5, t.camp().z() + 0.5) <= RoamRules.THERE)).orElse(true);
            case FLEE -> refuge(w, r).isPresent();
            default -> false;
        };
    }

    /** Where what a party is about is now: robbers move, and so do traders. */
    private static double[] aim(Work w, Roamer r) {
        Purpose p = r.purpose();
        switch (p.goal()) {
            case HUNT -> {
                Roamer band = w.out.get(p.target());
                if (band != null && band.from(r.x(), r.z()) <= RoamRules.SEES * 2) return new double[]{band.x(), band.z()};
                for (LordMeetings.Army a : w.armies()) if (a.party().equals(p.target())) return new double[]{a.x(), a.z()};
            }
            case ESCORT, AMBUSH -> {
                for (RivalRoads.Out o : w.roads) if (o.kind() == RoadParties.Kind.TRADE && o.from().equals(p.target()) && o.at() != null) return new double[]{o.at().x(), o.at().z()};
            }
            case FOLLOW -> {
                Roamer leader = w.out.get(p.target());
                if (leader != null) return new double[]{leader.x(), leader.z()};
            }
            case PATROL, RECRUIT, SUPPLY, HOME, DEFEND, RAID, BESIEGE, GARRISON, MUSTER -> {
                RivalCity c = w.city(p.target()).orElse(null);
                if (c != null) return p.goal() == Goal.BESIEGE ? LordCamps.post(w.server, c, r.x(), r.z()) : gate(c, r.x(), r.z());
                var camp = LordRaids.tribe(w.server, p.target()).orElse(null);
                if (camp != null) return new double[]{camp.camp().x() + 0.5, camp.camp().z() + 0.5};
            }
            default -> {}
        }
        return new double[]{p.x(), p.z()};
    }

    /** Everything a lord could do now, each with what it is worth ({@link RoamRules}). */
    static List<Want> wants(Work w, Roamer r, RivalCity home) {
        return LordArmies.narrow(w, r, all(w, r, home));
    }

    private static List<Want> all(Work w, Roamer r, RivalCity home) {
        MinecraftServer server = w.server;
        List<Want> out = new ArrayList<>();
        List<UUID> realm = realm(server, home.id()), lands = lands(server, home.id());
        boolean ruler = Civilizations.isSeat(server, home.id()) && realm.size() > 1;
        int troops = r.roster().size(), full = full(server, home);
        double own = strength(server, r), pace = pace(r);
        Stops.wants(w, r, home, realm, troops, full, out);
        double[] door = gate(home, r.x(), r.z());
        out.add(new Want(Goal.HOME, home.id(), door[0], door[1], RoamRules.home(w.day - r.setOut(), full <= 0 ? 1 : (double) r.roster().fit(w.day) / full)));
        for (RivalRoads.Out o : w.roads) {
            RivalCity to = w.city(o.to()).orElse(null), from = w.city(o.from()).orElse(null);
            if (to == null || from == null || !to.dim().equals(r.dim())) continue;
            // Raiders on their way to a city of their ruler's.
            if (o.kind() == RoadParties.Kind.RAID && realm.contains(o.to()) && stands(server, to)) {
                double[] g = gate(to, from.x(), from.z());
                out.add(new Want(Goal.DEFEND, to.id(), g[0], g[1], RoamRules.defend(Math.hypot(g[0] - r.x(), g[1] - r.z()), RoamRules.far(Math.hypot(g[0] - r.x(), g[1] - r.z()), w.gap), pace, o.arrives() - w.now, Civilizations.isSeat(server, to.id()), own / RoamRules.RAIDERS)));
            }
            // Their ruler's traders, out on a road that had trouble.
            if (o.kind() == RoadParties.Kind.TRADE && realm.contains(o.from()) && o.at() != null)
                out.add(new Want(Goal.ESCORT, o.from(), o.at().x(), o.at().z(), RoamRules.escort(RoamRules.far(r.from(o.at().x(), o.at().z()), w.gap), w.troubleAgo(o.from(), o.to()))));
        }
        double sees = 2 * RoamRules.SEES * CityPeople.eyes(server, r);
        // Robbers somebody saw on a road of their ruler's.
        for (Trouble t : w.trouble) {
            Roamer band = t.band().map(w.out::get).orElse(null);
            if (band == null || !realm.contains(t.a()) && !realm.contains(t.b())) continue;
            boolean seen = band.from(r.x(), r.z()) <= sees;
            double x = seen ? band.x() : t.x(), z = seen ? band.z() : t.z();
            long chased = r.purpose().same(Goal.HUNT, band.id()) ? w.now - r.purpose().since() : 0;
            out.add(new Want(Goal.HUNT, band.id(), x, z, RoamRules.hunt(own, strength(server, band), RoamRules.far(r.from(x, z), w.gap), seen ? 0 : w.now - t.tick(), chased, pace / (pace(band) * FLEES))));
        }
        boolean called = false;
        // In a war: enemy lords in sight, enemy cities to raid, and their own that an enemy lord is making for.
        for (Roamer o : w.out.values()) {
            if (!o.lord() || o.inside(w.now) || !o.dim().equals(r.dim()) || !RealmWars.atWar(server, r.city(), o.city())) continue;
            if (o.from(r.x(), r.z()) <= sees && !gaveUp(r.id(), o.id(), w.now)) {
                long chased = chased(w, r, o.id(), o.from(r.x(), r.z()));
                out.add(new Want(Goal.HUNT, o.id(), o.x(), o.z(), RoamRules.huntLord(own + friends(w, r, false), strength(server, o) + RoamRules.THEIR_FRIENDS * friends(w, o, false),
                        RoamRules.far(o.from(r.x(), r.z()), w.gap), chased, pace / Math.max(0.01, pace(o)))));
            }
            boolean besieges = o.purpose().goal() == Goal.BESIEGE;
            RivalCity aim = o.purpose().goal() == Goal.RAID || besieges ? w.city(o.purpose().target()).orElse(null) : null;
            if (aim != null && lands.contains(aim.id()) && stands(server, aim)) {
                double[] g = gate(aim, o.x(), o.z());
                double blocks = Math.hypot(g[0] - r.x(), g[1] - r.z());
                out.add(new Want(Goal.DEFEND, aim.id(), g[0], g[1], (LordSieges.on(server, aim.id()).isPresent() ? dev.primordia.core.civ.war.LordSiegeRules.RELIEF : 1) * RoamRules.defend(blocks, RoamRules.far(blocks, w.gap), pace, besieges ? Long.MAX_VALUE : Math.round(o.from(g[0], g[1]) / Math.max(0.1, pace(o)) * 20), // a siege can still be broken once it stands
                        Civilizations.isSeat(server, aim.id()), helps(w, r, aim.id(), blocks, threat(w, r, aim.id())))));
            }
            // Or a tribe of theirs, for which they can still come while the raid goes on.
            var camp = o.purpose().goal() == Goal.RAID && aim == null ? LordRaids.tribe(server, o.purpose().target()).orElse(null) : null;
            // They hear of it once the raider is near, or at it: until then nobody but the raider knows where he is going.
            if (camp != null && o.from(camp.camp().x() + 0.5, camp.camp().z() + 0.5) <= RoamRules.ALARM && dev.primordia.neoforge.tribe.Villages.city(server, camp.id()).filter(c -> realm.contains(c.id()) && stands(server, c)).isPresent()) {
                double x = camp.camp().x() + 0.5, z = camp.camp().z() + 0.5, blocks = r.from(x, z);
                out.add(new Want(Goal.DEFEND, camp.id(), x, z, RoamRules.defendTribe(blocks, RoamRules.far(blocks, w.gap), pace, LordRaids.left(o, pace(o), camp, w.day), helps(w, r, camp.id(), blocks, threat(w, r, camp.id())))));
                called |= own >= strength(server, o) && out.get(out.size() - 1).worth() > 0;
            }
        }
        // Players' armies: those that besiege a place of theirs, and one that stands in their land.
        if (RealmWars.atWar(server, home.id()) && !w.armies().isEmpty()) armies(w, r, own, pace, lands, out);
        double reach = RivalCityData.get(server).rings().wide(RoamRules.REACH);
        if (RealmWars.atWar(server, home.id()))
            for (RivalCity c : RivalCityData.get(server).places()) {
                // A city a player's town holds is gone for only in a war with them that goes on, which it doesn't while they are away.
                if (!c.dim().equals(r.dim()) || c.distanceTo(home.x(), home.z()) > reach || !foe(server, home, c) || !RealmWars.atWar(server, home.id(), c.id())) continue;
                List<UUID> theirs = realm(server, c.id());
                // Its tribes are what they raid. Only a city that has none is raided itself.
                var tribes = dev.primordia.neoforge.tribe.Villages.of(server, c.id());
                for (var t : tribes) {
                    if (dev.primordia.neoforge.tribe.Villages.mends(server, t.id()) > 0) continue;
                    double x = t.camp().x() + 0.5, z = t.camp().z() + 0.5, meet = LordRaids.folk(t);
                    for (Roamer o : w.out.values()) if (o.lord() && o.dim().equals(r.dim()) && o.from(x, z) <= RoamRules.DEFENDS && ours(w.server, theirs, o)) meet += strength(server, o);
                    out.add(new Want(Goal.RAID, t.id(), x, z, w.targets.raid(home, c, t) * RoamRules.raidTribe(own, meet, RoamRules.far(r.from(x, z), w.gap), r.food(), r.purpose().same(Goal.RAID, t.id()))));
                }
                if (c.lastDefeatDay() >= w.day && !r.purpose().same(Goal.BESIEGE, c.id())) continue;
                double there = SquadRules.strength(c.roster() == null ? List.<Squad>of() : c.roster().garrison(), w.day);
                for (Roamer o : w.out.values()) if (o.lord() && o.from(c.x(), c.z()) <= out(c) + RoamRules.DEFENDS && ours(w.server, theirs, o)) there += strength(server, o);
                double[] g = gate(c, r.x(), r.z()), post = LordCamps.post(server, c, r.x(), r.z());
                double far = RoamRules.far(r.from(c.x(), c.z()), w.gap);
                boolean headed = r.purpose().same(Goal.BESIEGE, c.id());
                double siege = LordSieges.may(server, home, c) ? (LordSieges.before(server, r, c) ? 1 : w.targets.siege(home, c, lands)) * dev.primordia.core.civ.war.LordSiegeRules.worth(own + friends(w, r, false) + LordArmies.coming(w, r), LordSieges.against(w, c),
                        c.level(), RoamRules.near(far), headed, headed && LordSieges.before(server, r, c), full <= 0 ? 1 : (double) troops / full, (double) r.food() / RoamRules.FED) : 0;
                out.add(new Want(Goal.BESIEGE, c.id(), post[0], post[1], siege));
                // Whoever dares to take a city doesn't rob it, and nobody robs one that is besieged.
                if (!c.castle() && tribes.isEmpty() && siege <= 0 && LordSieges.on(server, c.id()).isEmpty()) out.add(new Want(Goal.RAID, c.id(), g[0], g[1], w.targets.raid(home, c) * RoamRules.raid(own, there, far)));
            }
        // A town of players their side is at war with, itself: only while somebody of it is on, and with twice what stands guard there.
        if (TownSides.enabled() && RealmWars.atWar(server, home.id()))
            for (var t : dev.primordia.neoforge.civ.TownSavedData.get(server).all()) {
                if (!t.hall().dim().equals(r.dim()) || home.distanceTo(t.hall().x(), t.hall().z()) > reach) continue;
                boolean theirs = r.purpose().same(Goal.RAID, t.id());
                boolean on = theirs && (TownRaids.lordAt(t.id(), r.id()) || TownRaids.lordEnded(r.id()));
                if (!on && !TownRaids.lordMay(server, t, home)) continue;
                // They stand off the town, on their own side of it.
                double away = Math.max(1, home.distanceTo(t.hall().x(), t.hall().z())), off = dev.primordia.core.civ.war.LordRaidRules.CAMP;
                double x = t.hall().x() + (home.x() - t.hall().x()) / away * off, z = t.hall().z() + (home.z() - t.hall().z()) / away * off;
                double guards = TownSides.guard(server, t);
                out.add(new Want(Goal.RAID, t.id(), x, z, on ? 10 : dev.primordia.core.civ.war.LordRaidRules.dares(own, guards) || theirs ? Math.max(theirs ? 1 : 0, RoamRules.raid(own, guards, RoamRules.far(r.from(x, z), w.gap))) : 0));
            }
        // Troops for a city of their ruler's that has too few.
        for (UUID id : lands) {
            RivalCity c = w.city(id).filter(x -> stands(server, x) && x.dim().equals(r.dim()) && LordSieges.on(server, x.id()).isEmpty() && Sieges.on(server, x.id()).isEmpty()).orElse(null);
            if (c == null) continue;
            double[] g = gate(c, r.x(), r.z());
            out.add(new Want(Goal.GARRISON, c.id(), g[0], g[1], dev.primordia.core.civ.war.LordSiegeRules.leave(c.roster().size(), c.guardsAtMost(), troops, full, RoamRules.near(RoamRules.far(r.from(c.x(), c.z()), w.gap)))));
        }
        // One in an army is not called away: its leader goes on weighing the siege, and an army defends nothing smaller than a city.
        if (called && LordArmies.of(server, r.city()).isEmpty()) return out; // nobody keeps to a quiet road while a tribe they could save is raided
        // And the roads of their own city, walked from whichever end they are nearer to the other, with the ways to the castles they hold.
        List<RivalCity> ways = new ArrayList<>(neighbours(server, home));
        dev.primordia.neoforge.civ.rival.Castles.of(server, home.id()).stream().filter(c -> reaches(server, home, c)).forEach(ways::add);
        for (RivalCity n : ways) {
            double toHome = r.from(home.x(), home.z()), toThere = r.from(n.x(), n.z());
            // A road is walked to its end: one who is on it keeps the end they are making for, however far along they think again.
            boolean there = r.purpose().same(Goal.PATROL, n.id()) && !at(r, n), back = r.purpose().same(Goal.PATROL, home.id()) && !at(r, home);
            RivalCity end = there ? n : back ? home : toHome <= toThere ? n : home;
            double[] g = gate(end, r.x(), r.z());
            long since = w.walked.containsKey(road(home.id(), n.id())) ? w.day - w.walked.get(road(home.id(), n.id())) : 4;
            out.add(new Want(Goal.PATROL, end.id(), g[0], g[1], RoamRules.patrol(RoamRules.far(Math.min(toHome, toThere), w.gap), since, w.troubleAgo(home.id(), n.id()), TargetRules.seen(seen(w, r, n), own),
                    (int) w.out.values().stream().filter(o -> o.lord() && !o.id().equals(r.id()) && o.purpose().goal() == Goal.PATROL && (o.city().equals(home.id()) || o.city().equals(n.id()))
                            && (o.purpose().target().equals(home.id()) || o.purpose().target().equals(n.id()))).count())));
        }
        return out;
    }

    /** How strong the enemies are who stand within half the usual gap of a city: a lord keeps the road to it first. Those about to raid or besiege a place they come to defend. */
    private static double seen(Work w, Roamer r, RivalCity c) {
        if (!RealmWars.atWar(w.server, r.city())) return 0;
        double sum = 0, near = w.gap / 2;
        for (Roamer o : w.out.values())
            if (o.lord() && !o.inside(w.now) && o.purpose().goal() != Goal.RAID && o.purpose().goal() != Goal.BESIEGE && o.dim().equals(c.dim()) && o.from(c.x(), c.z()) <= near && RealmWars.atWar(w.server, r.city(), o.city())) sum += strength(w.server, o);
        for (LordMeetings.Army a : w.armies())
            if (a.dim().equals(c.dim()) && Math.hypot(a.x() - c.x(), a.z() - c.z()) <= near && RealmWars.atWar(w.server, r.city(), a.town().id())) sum += a.strength() / LordMeetings.scale(w.server, r);
        return sum;
    }

    /** What players' armies give a lord to do: a siege of theirs to break, and an army in their side's land to stop. */
    private static void armies(Work w, Roamer r, double own, double pace, List<UUID> lands, List<Want> out) {
        MinecraftServer server = w.server;
        double scale = LordMeetings.scale(server, r);
        List<LordMeetings.Army> foes = w.armies().stream().filter(a -> a.dim().equals(r.dim()) && RealmWars.atWar(server, r.city(), a.town().id())).toList();
        for (UUID id : lands) {
            RivalCity c = w.city(id).filter(x -> x.dim().equals(r.dim())).orElse(null);
            if (c == null || Sieges.on(server, id).isEmpty()) continue;
            // Nobody comes for a camp its players have left: only for those who stand there now.
            List<LordMeetings.Army> there = foes.stream().filter(a -> Math.hypot(a.x() - c.x(), a.z() - c.z()) <= out(c) + RoamRules.DEFENDS).toList();
            if (there.isEmpty()) continue;
            double foe = there.stream().mapToDouble(LordMeetings.Army::strength).sum() / scale;
            double[] g = gate(c, there.getFirst().x(), there.getFirst().z());
            double blocks = Math.hypot(g[0] - r.x(), g[1] - r.z());
            out.add(new Want(Goal.DEFEND, id, g[0], g[1], dev.primordia.core.civ.war.LordSiegeRules.RELIEF
                    * RoamRules.defend(blocks, RoamRules.far(blocks, w.gap), pace, Long.MAX_VALUE, Civilizations.isSeat(server, id), helps(w, r, id, blocks, foe))));
        }
        for (LordMeetings.Army a : foes) {
            double far = r.from(a.x(), a.z());
            if (far > w.gap || gaveUp(r.id(), a.party(), w.now) || !mayHunt(w, r, a) || !inLand(w, r.city(), a.dim(), a.x(), a.z())) continue;
            double theirs = foes.stream().filter(o -> !o.party().equals(a.party())).mapToDouble(o -> o.strength() * PartyWits.beside(Math.hypot(o.x() - a.x(), o.z() - a.z()))).sum() + a.strength();
            out.add(new Want(Goal.HUNT, a.party(), a.x(), a.z(), RoamRules.huntLord(own + friends(w, r, false), theirs / scale, RoamRules.far(far, w.gap), chased(w, r, a.party(), far), pace / Math.max(0.01, a.pace()))));
        }
    }

    /** Whether a spot lies in the land of a city's side: within one usual gap of a place they hold. */
    private static boolean inLand(Work w, UUID city, String dim, double x, double z) {
        return lands(w.server, city).stream().map(w::city).flatMap(Optional::stream).anyMatch(c -> c.dim().equals(dim) && Math.hypot(c.x() - x, c.z() - z) <= w.gap);
    }

    /** For the bench: how the help that has come to each place under siege stands against its besiegers, where any has. */
    private static void benched(Work w) {
        long most = 0;
        for (RivalCity c : RivalCityData.get(w.server).places()) {
            long by = w.out.values().stream().filter(o -> !o.inside(w.now) && o.from(c.x(), c.z()) <= SHOW).count();
            dev.primordia.neoforge.civ.rival.RealmBench.note("parties that one at a place would see", by);
            most = Math.max(most, by);
        }
        dev.primordia.neoforge.civ.rival.RealmBench.note("and at the busiest place", most);
        Set<UUID> places = new java.util.HashSet<>();
        for (Roamer o : w.out.values()) if (o.lord() && o.purpose().goal() == Goal.BESIEGE) places.add(o.purpose().target());
        for (UUID id : places) {
            RivalCity c = w.city(id).orElse(null);
            if (c == null || LordSieges.on(w.server, id).isEmpty()) continue;
            double foes = 0, near = 0, coming = 0;
            for (Roamer o : w.out.values()) {
                if (!o.lord() || !o.purpose().target().equals(id)) continue;
                double s = strength(w.server, o);
                if (o.purpose().goal() == Goal.BESIEGE && at(o, c)) foes += s;
                if (o.purpose().goal() != Goal.DEFEND) continue;
                coming += s;
                if (o.from(c.x(), c.z()) <= out(c) + RoamRules.DEFENDS) near += s;
            }
            if (foes <= 0) continue;
            dev.primordia.neoforge.civ.rival.RealmBench.note("help on its way to a siege: any", coming > 0 ? 1 : 0);
            if (coming > 0) dev.primordia.neoforge.civ.rival.RealmBench.note("help on its way, over what it takes", coming / foes / RoamRules.NEEDED);
            if (near > 0) dev.primordia.neoforge.civ.rival.RealmBench.note("help that stands there, over what it takes", near / foes / RoamRules.NEEDED);
            if (near > 0) dev.primordia.neoforge.civ.rival.RealmBench.note("help that stands there, over half again what it takes", near / foes / RoamRules.NEEDED > 1.5 ? 1 : 0);
        }
    }

    /** All enemy lords who are at a place now, or making for it. */
    private static double threat(Work w, Roamer r, UUID place) {
        return w.out.values().stream().filter(o -> o.lord() && (o.purpose().goal() == Goal.RAID || o.purpose().goal() == Goal.BESIEGE) && o.purpose().target().equals(place)
                && RealmWars.atWar(w.server, r.city(), o.city())).mapToDouble(o -> strength(w.server, o)).sum();
    }

    /** What a lord's help for a place stands for ({@link RoamRules#helps}), with those of their side who are on the way to it too. */
    private static double helps(Work w, Roamer r, UUID place, double blocks, double foes) {
        List<UUID> realm = realm(w.server, r.city());
        double others = 0, sooner = 0;
        for (Roamer o : w.out.values()) {
            if (!o.lord() || o.id().equals(r.id()) || !o.dim().equals(r.dim()) || !o.purpose().same(Goal.DEFEND, place) || !ours(w.server, realm, o)) continue;
            double s = strength(w.server, o), left = o.from(o.purpose().x(), o.purpose().z());
            others += s * (1 - PartyWits.beside(o.from(r.x(), r.z()))); // those beside them count as their own already
            if (left < blocks || left == blocks && o.id().compareTo(r.id()) < 0) sooner += s;
        }
        return RoamRules.helps(strength(w.server, r) + friends(w, r, false), others, sooner, foes);
    }

    /**
     * The cities a lord's own roads lead to: the others under their ruler, and the one their city trades with. A city that has
     * neither keeps the way to its nearest neighbour.
     */
    static List<RivalCity> neighbours(MinecraftServer server, RivalCity home) {
        RivalCityData data = RivalCityData.get(server);
        RivalActs.Data acts = RivalActs.Data.get(server);
        Map<UUID, RivalCity> out = new LinkedHashMap<>();
        for (UUID id : realm(server, home.id())) data.get(id).ifPresent(c -> out.put(id, c));
        acts.partner(home.id()).flatMap(data::get).ifPresent(c -> out.put(c.id(), c));
        for (RivalCity c : data.all()) if (acts.partner(c.id()).filter(home.id()::equals).isPresent()) out.put(c.id(), c);
        out.remove(home.id());
        out.values().removeIf(c -> !reaches(server, home, c));
        if (out.isEmpty()) data.all().stream().filter(c -> !c.id().equals(home.id()) && reaches(server, home, c))
                .min(Comparator.comparingDouble((RivalCity c) -> c.distanceTo(home.x(), home.z())).thenComparing(RivalCity::id)).ifPresent(c -> out.put(c.id(), c));
        return List.copyOf(out.values());
    }

    private static boolean reaches(MinecraftServer server, RivalCity home, RivalCity c) {
        return RivalCityData.get(server).onMap(c) && c.dim().equals(home.dim()) && c.dwelling().buildable() && !dev.primordia.neoforge.civ.rival.EarlyCities.asleep(server, c.id())
                && c.distanceTo(home.x(), home.z()) <= RivalCityData.get(server).rings().wide(RoamRules.REACH);
    }

    /** A lord's troops as they set out: their city's own kinds, the better the larger it is. */
    private static Roster troops(MinecraftServer server, RivalCity c, int n) {
        Roster r = Roster.NONE;
        int[] tiers = RoamRules.tiers(n, c.level());
        for (int t = 0; t < tiers.length; t++)
            if (tiers[t] > 0) r = r.with(RivalArmies.trooped(server, c, Squad.trained(Ids.next(), Squad.Rank.at(t + 1), Optional.empty(), tiers[t], c.species(), RivalCityWorld.claimant(c.id()))));
        return r;
    }

    static Roster recruited(MinecraftServer server, RivalCity c, Roster r, int n) {
        return n <= 0 ? r : r.with(RivalArmies.trooped(server, c, Squad.trained(Ids.next(), Squad.Rank.LEVY, Optional.empty(), n, c.species(), RivalCityWorld.claimant(c.id()))));
    }

    // ---- robbers ----------------------------------------------------------------------------------------------------

    /** One step of a band; null once it is gone. */
    @Nullable
    private static Roamer band(Work w, Roamer r) {
        MinecraftServer server = w.server;
        if (r.loot().isEmpty() && w.now >= r.until() || r.from(r.hx(), r.hz()) > RoamRules.GONE) return null;
        double own = strength(server, r), eyes = CityPeople.eyes(server, r);
        Roamer lord = w.out.values().stream().filter(o -> (o.lord() || o.guards()) && !o.inside(w.now) && o.dim().equals(r.dim()) && strength(server, o) > own)
                .min(Comparator.comparingDouble(o -> o.from(r.x(), r.z()))).orElse(null);
        // Traders in sight of where it hides, with no lord or patrol beside them.
        RivalRoads.Out traders = java.util.stream.Stream.concat(w.roads.stream(), w.wagons.stream()).filter(o -> o.kind() == RoadParties.Kind.TRADE && o.at() != null && Math.hypot(o.at().x() - r.hx(), o.at().z() - r.hz()) <= RoamRules.SPIES * eyes * cart(w, o).map(c -> Caravans.body(server, c).seen()).orElse(1.0)
                        && w.city(o.from()).filter(c -> c.dim().equals(r.dim())).isPresent() && answers(server, o.to())
                        && cart(w, o).map(c -> c.dim().equals(r.dim()) && UnseenFight.dares(own, strength(server, c) * Caravans.body(server, c).looks())).orElse(true)
                        && w.out.values().stream().noneMatch(l -> (l.lord() || l.guards()) && !l.inside(w.now) && l.from(o.at().x(), o.at().z()) <= RoamRules.GUARDED))
                .min(Comparator.comparingDouble(o -> Math.hypot(o.at().x() - r.hx(), o.at().z() - r.hz()))).orElse(null);
        Goal goal = RoamRules.band(r.loot().isPresent(), lord == null ? Double.MAX_VALUE : lord.from(r.x(), r.z()) / eyes, traders == null ? Double.MAX_VALUE : 0);
        Roamer now = r;
        Roamer turned = goal == Goal.FLEE || goal == Goal.CARRY ? null : wary(w, r); // a lord comes first, and what it took goes home
        if (turned != null) return go(w, turned);
        switch (goal) {
            case FLEE -> {
                double[] to = RoamRules.away(r.x(), r.z(), lord.x(), lord.z(), 32);
                ServerLevel level = SHOWN.get().containsKey(r.id()) ? RivalCities.level(server, r.dim()).orElse(null) : null;
                if (level != null) to = Footing.run(Grounds.of(level), r.x(), r.z(), to[0], to[1]); // seen, it runs where one can
                now = aimed(w, r, Goal.FLEE, lord.id(), to[0], to[1]);
            }
            case CARRY -> {
                if (r.from(r.hx(), r.hz()) <= RoamRules.THERE) { // what it took goes to the hideout
                    if (r.deserters()) return aimed(w, r.with(Optional.<Roamer.Loot>empty()), Goal.LURK, r.city(), r.hx(), r.hz()); // they have no hideout: they share it out and wait for more
                    Hideouts.stash(server, r);
                    return null;
                }
                now = aimed(w, r, Goal.CARRY, r.city(), r.hx(), r.hz());
            }
            case AMBUSH -> {
                if (r.from(traders.at().x(), traders.at().z()) <= RoamRules.TAKES) {
                    w.report(traders.from(), traders.to(), r.id(), r.x(), r.z());
                    Roamer guards = cart(w, traders).orElse(null);
                    if (guards != null) return rob(w, r, guards);
                    Optional<Roamer.Loot> took = Markets.carriedOff(server, traders.from(), traders.to()).map(l -> new Roamer.Loot(l.from(), l.to(), l.item(), l.crates()));
                    RivalRoads.robbed(server, traders.from());
                    dev.primordia.neoforge.civ.rival.RealmBench.note("robbers stop a city's cart", 1);
                    Safety.robbed(server, r.dim(), r.x(), r.z());
                    return aimed(w, r.with(took), took.isPresent() ? Goal.CARRY : Goal.LURK, r.city(), r.hx(), r.hz());
                }
                now = aimed(w, r, Goal.AMBUSH, traders.from(), traders.at().x(), traders.at().z());
            }
            default -> now = aimed(w, r, Goal.LURK, r.purpose().goal() == Goal.LURK ? r.purpose().target() : r.city(), r.hx(), r.hz());
        }
        return go(w, now);
    }

    /**
     * What robbers make of the players near them, as lords do of their enemies ({@link PartyWits}, with the same sight and the same limit on a
     * chase): they go for one they think they can beat who is near where they hide, with an army or alone, and run from a stronger one. Null if
     * they carry on. Nobody is gone for by their own Hall, under a roof, or while they are left alone ({@link LordMeetings#spared}).
     */
    @Nullable
    private static Roamer wary(Work w, Roamer r) {
        MinecraftServer server = w.server;
        double eyes = CityPeople.eyes(server, r);
        List<PartyWits.Other> foes = new ArrayList<>();
        Map<UUID, LordMeetings.Army> players = new HashMap<>();
        for (LordMeetings.Army a : w.travellers()) {
            double far = r.from(a.x(), a.z());
            if (!a.dim().equals(r.dim()) || far > 2 * PartyWits.SEES * eyes * a.shown()) continue;
            players.put(a.party(), a);
            foes.add(new PartyWits.Other(a.party(), a.x(), a.z(), a.strength() / LordMeetings.scale(server, r), a.pace(), far <= MeetingRules.CALL, eyes * a.shown()));
        }
        if (foes.isEmpty()) return null;
        Purpose was = r.purpose();
        if (was.goal() == Goal.HUNT && w.now - was.since() > RoamRules.CHASE && players.containsKey(was.target())) GAVE_UP.get().put(new Chase(r.id(), was.target()), w.now + MeetingRules.PARTED); // nobody is chased for ever
        PartyWits.Act act = PartyWits.decide(other(server, r), List.of(), List.of(), foes, r.hx(), r.hz(), RoamRules.SPIES * eyes * ScoutRules.LARGE, true, was.goal() == Goal.FLEE, 1, f -> {
            LordMeetings.Army a = players.get(f.id());
            if (!a.open() || Math.hypot(a.x() - r.hx(), a.z() - r.hz()) > RoamRules.SPIES * eyes * a.shown() || gaveUp(r.id(), f.id(), w.now) || LordMeetings.spared(a.player(), r)) return false;
            return was.same(Goal.HUNT, f.id()) || a.town() == null || !a.town().hall().dim().equals(a.dim()) || Math.hypot(a.town().hall().x() - a.x(), a.town().hall().z() - a.z()) >= RoamRules.HALL;
        });
        if (act.what() == PartyWits.What.CARRY_ON) return null;
        PartyWits.Other foe = act.foe().orElseThrow();
        if (act.what() == PartyWits.What.ATTACK) return aimed(w, r, Goal.HUNT, foe.id(), foe.x(), foe.z());
        double[] to = PartyWits.away(other(server, r), List.of(foe), List.of(new double[]{r.hx(), r.hz()}));
        return aimed(w, r, Goal.FLEE, foe.id(), to[0], to[1]);
    }

    /** Robbers and a caravan's guards ({@link UnseenFight}, the robbers beginning it). Null if too few robbers are left. */
    @Nullable
    private static Roamer rob(Work w, Roamer r, Roamer caravan) {
        UnseenFight fight = UnseenFight.of(strength(w.server, r), strength(w.server, caravan), r.roster().size(), caravan.roster().size(), w.server.overworld().getRandom().nextDouble());
        dev.primordia.neoforge.civ.rival.RealmBench.note("robbers fight a caravan's guards and win", fight.won() ? 1 : 0);
        Roamer left = r.with(fewer(r.roster(), fight.own()));
        if (!fight.won()) {
            w.out.put(caravan.id(), caravan.with(fewer(caravan.roster(), fight.foes())));
            if (left.roster().size() >= RoamRules.BAND_LEAST) return aimed(w, left, Goal.LURK, r.city(), r.hx(), r.hz());
            Safety.beaten(w.server, r.dim(), r.x(), r.z());
            return null;
        }
        w.out.remove(caravan.id());
        if (caravan.cart()) {
            TribeCarts.taken(w.server, caravan, "civ.tribe_cart.robbers", r.name());
            return aimed(w, left.with(caravan.loot()), Goal.CARRY, r.city(), r.hx(), r.hz());
        }
        Safety.robbed(w.server, r.dim(), r.x(), r.z());
        Caravans.Trade took = Caravans.carriedOff(w.server, caravan);
        return aimed(w, left.with(took.most().map(item -> new Roamer.Loot(caravan.city(), caravan.purpose().target(), item, took.crates().get(item)))), took.most().isPresent() ? Goal.CARRY : Goal.LURK, r.city(), r.hx(), r.hz());
    }

    // ---- caravans ---------------------------------------------------------------------------------------------------

    /** The caravan a city owns, while it is on the road. Those of players are nobody else's. */
    private static Optional<Roamer> caravan(Work w, UUID city) {
        return w.out.values().stream().filter(r -> r.caravan() && r.city().equals(city) && Caravans.trade(w.server, r.id()).owner().isEmpty()).findFirst();
    }

    private static Optional<Roamer> cart(Work w, RivalRoads.Out o) {
        return Optional.ofNullable(w.carts.get(o)).map(w.out::get);
    }

    /** A caravan of a player's is ready in a city, with so many guards, and buys what is cheap there before it goes. */
    public static UUID sendOut(MinecraftServer server, RivalCity c, int guards) {
        Work w = new Work(server);
        Roamer r = caravan(w, c);
        r = r.with(recruited(server, c, Roster.NONE, guards));
        w.out.put(r.id(), r);
        w.keep();
        return r.id();
    }

    /**
     * One step of a caravan. It chooses where to go only as it leaves a city, and on the road only if it wouldn't be let in any more.
     * It fights nobody and runs from nobody. Null once its city is gone.
     */
    @Nullable
    private static Roamer caravan(Work w, Roamer r) {
        MinecraftServer server = w.server;
        Optional<Caravans.Owner> owner = Caravans.trade(server, r.id()).owner();
        Caravans.body(server, r); // its pace goes by this
        RivalCity home = w.city(r.city()).filter(c -> owner.isPresent() || Caravans.owns(server, c)).orElse(null);
        if (owner.isPresent() && (home == null || owner.get().ending())) return answers(server, r) ? ending(w, r, owner.get()) : r;
        if (home == null) return null;
        if (r.inside(w.now) || !answers(server, r)) return r; // a town's own caravan, or a player's, waits while nobody of that town is on
        RivalCity to = w.city(r.purpose().target()).orElse(null);
        if (r.inside() != 0) {
            // Shut in with its own city, or in one that is besieged, it stays where it is.
            if (to != null && Sieges.shut(server, to.id())) return r.withInside(w.now + RoamRules.STAY);
            if (w.chose++ >= CHOOSE) return r;
            if (to != null) Caravans.buy(server, r, to);
            Optional<RivalCity> next = Caravans.next(server, r, home, to == null ? null : to.id(), w.gap);
            if (next.isEmpty()) return r.withInside(w.now + 1000);
            Roamer out = to == null ? r : r.at(gate(to, next.get().x(), next.get().z())[0], gate(to, next.get().x(), next.get().z())[1]);
            return bound(w, out.withInside(0), next.get());
        }
        if (to == null || !Caravans.open(server, r, home, to)) {
            if (w.chose++ >= CHOOSE) return r;
            Optional<RivalCity> next = Caravans.next(server, r, home, null, w.gap);
            return next.isEmpty() ? r : bound(w, r, next.get());
        }
        if (at(r, to)) {
            Caravans.arrive(server, r, to);
            dev.primordia.neoforge.civ.rival.RealmBench.note("caravan arrives", 1);
            int full = owner.map(o -> CaravanRules.guards(home.level(), o.large())).orElseGet(() -> CaravanRules.guards(home.level()));
            Roamer in = r.withInside(w.now + CaravanRules.stay(server.overworld().getRandom().nextDouble()));
            return to.id().equals(home.id()) && r.roster().size() < full ? in.with(recruited(server, home, r.roster(), full - r.roster().size())) : in;
        }
        if (RivalRoads.late(r.id())) return r;
        double[] safe = shelter(w, r);
        return go(w, safe != null ? r.with(r.purpose().to(safe[0], safe[1])) : bound(w, r, to));
    }

    /**
     * Where a caravan or a tribe's cart turns to when robbers who would beat its guards come for it: the nearest city that isn't beyond them,
     * its own goal among them. Null while nobody does: robbers who lie in wait are seen by nobody. A cart runs from enemy lords too, who
     * take carts and leave caravans alone.
     */
    @Nullable
    static double[] shelter(Work w, Roamer r) {
        double eyes = CityPeople.eyes(w.server, r);
        List<PartyWits.Other> foes = w.out.values().stream().filter(o -> (o.band() && o.purpose().goal() == Goal.AMBUSH || r.cart() && o.lord() && !o.inside(w.now) && RealmWars.atWar(w.server, o.city(), r.city())) && o.dim().equals(r.dim()) && o.from(r.x(), r.z()) <= PartyWits.SEES * eyes * (o.lord() ? PartyWits.LOOMS : 1)).map(o -> other(w.server, o).seen(eyes)).toList();
        if (foes.isEmpty()) return null;
        PartyWits.Other own = other(w.server, r);
        List<PartyWits.Other> help = w.out.values().stream().filter(o -> (o.lord() || o.guards()) && !o.inside(w.now) && o.dim().equals(r.dim()) && o.from(r.x(), r.z()) <= PartyWits.SEES && !RealmWars.atWar(w.server, o.city(), r.city())).map(o -> other(w.server, o)).toList();
        if (PartyWits.decide(own, List.of(), help, foes, r.x(), r.z(), 0, true, false).what() != PartyWits.What.FLEE) return null;
        List<double[]> safe = w.shelters().stream().filter(c -> c.dim().equals(r.dim()) && r.from(c.x(), c.z()) <= PartyWits.REFUGE + 100).map(c -> gate(c, r.x(), r.z())).toList();
        dev.primordia.neoforge.civ.rival.RealmBench.note(r.cart() ? "a cart runs, steps" : "a caravan runs from robbers, steps", 1);
        return PartyWits.away(own, foes, safe);
    }

    /** One step of a player's caravan that was called in: to the nearest city that lets it in, and there it is no more. */
    @Nullable
    private static Roamer ending(Work w, Roamer r, Caravans.Owner owner) {
        RivalCity in = r.inside() != 0 ? w.city(r.purpose().target()).orElse(null) : null;
        RivalCity to = in != null ? in : dev.primordia.neoforge.civ.rival.PlayerCaravans.refuge(w.server, r, owner).orElse(null);
        if (to != null && in == null && !at(r, to)) return RivalRoads.late(r.id()) ? r : go(w, bound(w, r, to));
        dev.primordia.neoforge.civ.rival.PlayerCaravans.ended(w.server, r, owner, to);
        return null;
    }

    private static Roamer bound(Work w, Roamer r, RivalCity to) {
        double[] g = gate(to, r.x(), r.z());
        return aimed(w, r, Goal.TRADE, to.id(), g[0], g[1]);
    }

    /** At dawn each city that could own a caravan and has none sends a new one, three times in four, while there is room. Merchants first. */
    private static void caravans(Work w) {
        for (RivalCity c : RivalCityData.get(w.server).all().stream().sorted(Comparator.comparing((RivalCity c) -> c.trait() != dev.primordia.core.civ.rival.RivalTrait.MERCHANT).thenComparing(RivalCity::id)).toList()) {
            if (!RoamRules.room(w.out.values().stream().filter(r -> !r.caravan() || Caravans.trade(w.server, r.id()).owner().isEmpty()).toList(), Roamer.Kind.CARAVAN, List.of(), limits(w.server))) return;
            if (caravan(w, c.id()).isPresent() || !Caravans.owns(w.server, c) || !answers(w.server, c.id()) || Sieges.shut(w.server, c.id())
                    || w.server.overworld().getRandom().nextDouble() >= CaravanRules.AGAIN) continue;
            Roamer r = caravan(w, c);
            w.out.put(r.id(), r);
        }
    }

    /** A new caravan, in its own city and about to buy. */
    private static Roamer caravan(Work w, RivalCity c) {
        double x = c.x() + 0.5, z = c.z() + 0.5;
        return new Roamer(Ids.next(), Roamer.Kind.CARAVAN, c.id(), "", recruited(w.server, c, Roster.NONE, CaravanRules.guards(c.level())), new Purpose(Goal.TRADE, c.id(), x, z, w.now),
                c.dim(), x, z, x, z, 0, w.day, w.now, 0, Optional.empty());
    }

    /** One more party is on the roads. */
    static void add(MinecraftServer server, Roamer r) {
        change(server, k -> k.withOut(java.util.stream.Stream.concat(k.out().stream(), java.util.stream.Stream.of(r)).toList()));
    }

    /** Where the cart of a caravan or a tribe is now, and which way it goes; empty while it is in a city, or waits for its owners. */
    public static Optional<RoadParties.Spot> cart(MinecraftServer server, UUID id) {
        Roamer r = get(server, id).filter(x -> x.caravan() && x.inside() == 0 && answers(server, x) || x.cart() && answers(server, x.city())).orElse(null);
        if (r == null) return Optional.empty();
        Vec3 to = HEADS.get().get(id);
        double dx = to == null ? 1 : to.x - r.x(), dz = to == null ? 0 : to.z - r.z(), l = Math.max(1e-6, Math.hypot(dx, dz));
        double on = to == null || RivalRoads.late(id) ? 0 : Math.min(l, Math.floorMod(WorldClock.now(server), (long) PartyRules.STEP) / 20.0 * pace(r)); // it moves on between two steps
        return Optional.of(new RoadParties.Spot(r.x() + dx / l * on, r.z() + dz / l * on, dx / l, dz / l));
    }

    /** Somebody stopped the cart of a caravan or a tribe: it is off the roads, and its goods lie there. */
    public static void stopped(ServerLevel level, BlockPos at, UUID id) {
        MinecraftServer server = level.getServer();
        get(server, id).filter(r -> r.caravan() || r.cart()).ifPresent(r -> {
            Data.get(server).update(k -> k.withOut(k.out().stream().filter(o -> !o.id().equals(id)).toList()));
            HEADS.get().remove(id);
            if (r.cart()) TribeCarts.stopped(level, at, r);
            else Caravans.stopped(level, at, r);
        });
    }

    /** A party comes out by the gate of a city, for whoever is there to see it. */
    static void leaves(UUID id, UUID city) {
        FROM.get().put(id, city);
    }

    static Roamer aimed(Work w, Roamer r, Goal goal, UUID target, double x, double z) {
        return r.with(r.purpose().same(goal, target) ? r.purpose().to(x, z) : new Purpose(goal, target, x, z, w.now));
    }

    /** Whether a party belongs to an army on the march that doesn't stop for one so much weaker, unless that one is about to raid or besiege somebody: no army walks past those. */
    private static boolean passesBy(MinecraftServer server, Roamer r, Roamer small, double own, double theirs) {
        return r.lord() && small.purpose().goal() != Goal.RAID && small.purpose().goal() != Goal.BESIEGE && LordArmies.joined(server, r.city()) > 0 && PartyWits.passesBy(own, theirs);
    }

    /** Lords and robbers that have come upon each other. A lord who dares begins it, and it goes as any fight nobody sees ({@link UnseenFight}). */
    private static void meet(Work w) {
        clash(w);
        for (Roamer lord : List.copyOf(w.out.values())) {
            if (!lord.lord() && !lord.guards() || lord.inside(w.now) || !w.out.containsKey(lord.id())) continue;
            for (Roamer band : List.copyOf(w.out.values())) {
                Roamer l = w.out.get(lord.id());
                if (!band.band() || !w.out.containsKey(band.id()) || !band.dim().equals(l.dim()) || band.from(l.x(), l.z()) > RoamRules.CATCH) continue;
                double own = strength(w.server, l) + friends(w, l, false), theirs = strength(w.server, band) + RoamRules.THEIR_FRIENDS * friends(w, band, true);
                if (!UnseenFight.dares(own, theirs) || passesBy(w.server, l, band, own, theirs)) continue; // too few to try it: they pass each other by
                UnseenFight fight = UnseenFight.of(own, theirs, l.roster().fit(w.day), band.roster().size(), w.server.overworld().getRandom().nextDouble());
                if (fight.won()) Clans.won(w.server, together(w, l), dev.primordia.core.civ.clan.ClanRules.Fight.FIELD, theirs, own, 0);
                Roamer after = l.with(fall(w.server, l.roster(), fight.own(), w.day));
                boolean over = fight.won() || band.roster().size() - fight.foes() < RoamRules.BAND_LEAST;
                w.out.put(l.id(), over && band.loot().isPresent() ? after.with(after.pack().with(band.loot().get().item(), band.loot().get().crates())) : after);
                Roster left = fewer(band.roster(), fight.foes());
                // Robbers who lost, or of whom too few are left to rob anyone, are gone.
                if (over) {
                    w.out.remove(band.id());
                    w.trouble.removeIf(t -> t.band().filter(band.id()::equals).isPresent());
                    Safety.beaten(w.server, band.dim(), band.x(), band.z());
                    w.city(l.city()).ifPresent(c -> {
                        for (var t : RivalActs.townsKnowing(w.server, c.id()))
                            RivalActs.tell(w.server, t, Notify.text("civ.roam.scattered", who(w.server, l), band.name()).withStyle(ChatFormatting.GRAY));
                    });
                } else w.out.put(band.id(), band.with(left));
            }
        }
    }

    /**
     * Lords of two sides at war who have come upon each other. The stronger begins it if they dare, friends beside each counting, and
     * it goes as any fight nobody sees. Whoever loses runs for home; one beaten down to a handful is off the roads.
     */
    private static void clash(Work w) {
        MinecraftServer server = w.server;
        List<Roamer> lords = w.out.values().stream().filter(r -> (r.lord() || r.guards()) && !r.inside(w.now)).toList();
        for (Roamer first : lords) {
            for (Roamer second : lords) {
                if (first.id().compareTo(second.id()) >= 0 || first.guards() && second.guards() || first.from(second.x(), second.z()) > RoamRules.CATCH) continue; // nobody moves meanwhile
                Roamer a = w.out.get(first.id()), b = w.out.get(second.id());
                if (a == null || b == null || a.id().compareTo(b.id()) >= 0 || a.inside(w.now) || b.inside(w.now) || !a.dim().equals(b.dim())
                        || a.from(b.x(), b.z()) > RoamRules.CATCH || !RealmWars.atWar(server, a.city(), b.city())) continue;
                double sa = strength(server, a) + friends(w, a, false), sb = strength(server, b) + friends(w, b, false);
                if (passesBy(server, sa >= sb ? a : b, sa >= sb ? b : a, Math.max(sa, sb), Math.min(sa, sb))) continue;
                Roamer begins = sa >= sb ? a : b, other = begins == a ? b : a;
                double own = Math.max(sa, sb), theirs = Math.min(sa, sb);
                if (!UnseenFight.dares(own, theirs)) continue; // neither dares: they pass each other by
                if (dev.primordia.neoforge.civ.field.LordMeetings.inBattle(a.id()) || dev.primordia.neoforge.civ.field.LordMeetings.inBattle(b.id()) || SiegeAllies.lent(a.id()) || SiegeAllies.lent(b.id()) || waits(w, a, b)) continue; // players have a part in it
                UnseenFight fight = UnseenFight.of(own, theirs, begins.roster().fit(w.day), other.roster().fit(w.day), server.overworld().getRandom().nextDouble());
                Roamer won = fight.won() ? begins : other, lost = fight.won() ? other : begins;
                int wonFell = fight.won() ? fight.own() : fight.foes(), lostFell = fight.won() ? fight.foes() : fight.own();
                Roster wonLeft = fall(server, won.roster(), wonFell, w.day);
                // The winner has all that the others carried, and some of their hurt.
                Roster down = fall(server, lost.roster(), lostFell, w.day);
                StopRules.Caught caught = StopRules.caught(down, wonLeft.fit(w.day), won.pack().captives().size(), w.day);
                Roster lostLeft = caught.left();
                RealmWars.count(server, won.city(), lost.city(), wonFell, 0, 0);
                RealmWars.count(server, lost.city(), won.city(), lostFell, 0, 0);
                Pack took = won.pack().with(lost.pack());
                Clans.won(server, together(w, won), dev.primordia.core.civ.clan.ClanRules.Fight.FIELD, won == a ? sb : sa, won == a ? sa : sb, 0);
                w.out.put(won.id(), won.with(wonLeft).with(took.with(took.captives().with(caught.captives().stacks()))));
                // Either leader may have gone down in it, and one who goes down may die (docs/leaders.md). The beaten one who went down is off the roads.
                var luck = server.overworld().getRandom();
                Component winner = who(server, won), loser = who(server, lost);
                Leaders.fought(server, won, false, won.roster().fit(w.day), wonLeft.fit(w.day), false, loser, luck::nextDouble);
                Leaders.Fate fate = Leaders.fought(server, lost, true, lost.roster().fit(w.day), lostLeft.fit(w.day), lostLeft.fit(w.day) < RoamRules.BROKEN, winner, luck::nextDouble);
                Roamer beaten = lost.with(lostLeft).with(Pack.NONE);
                if (lostLeft.fit(w.day) < RoamRules.BROKEN || fate == Leaders.Fate.DOWN) { // those whose leader died walk home without one
                    if (lost.lord()) w.home(beaten);
                    else w.out.remove(lost.id());
                } else {
                    RivalCity home = w.city(lost.city()).orElse(null);
                    double[] door = home == null ? new double[]{lost.x(), lost.z()} : gate(home, lost.x(), lost.z());
                    w.out.put(lost.id(), beaten.with(new Purpose(Goal.FLEE, won.id(), door[0], door[1], w.now)));
                }
                deserted(w, List.of(lost), Map.of(lost.id(), Deserters.gone(lost.roster(), down)), lostFell, friends(w, a, false) > 0 && friends(w, b, false) > 0);
                Set<UUID> heard = new java.util.HashSet<>();
                for (UUID city : List.of(won.city(), lost.city()))
                    for (var t : RivalActs.townsKnowing(server, city))
                        if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text("civ.war.beat", winner, loser).withStyle(ChatFormatting.GRAY));
            }
        }
    }

    /** Two lords who are about to fight, the one with the lesser id first. */
    public record Facing(UUID a, UUID b) {}

    private static final ServerScoped<Map<Facing, Long>> FACING = ServerScoped.of(HashMap::new); // memory-only: until when two lords wait for a player to take a side; after a restart they fight at once, or ask again
    /** For how long two lords who are about to fight wait for a player near who may take a side, and for how long after that they ask nobody again. */
    public static final int WAITS = dev.primordia.core.field.MeetingRules.ANSWER, ASKED = dev.primordia.core.field.MeetingRules.PARTED;

    /**
     * Whether two lords who would fight now wait with it (docs/joining-battles.md): a player near may take a side, and was told so. They wait
     * once; when the time is up, or the battle players joined was not fought out, it is settled as ever.
     */
    private static boolean waits(Work w, Roamer a, Roamer b) {
        Map<Facing, Long> facing = FACING.get();
        facing.values().removeIf(until -> w.now > until + ASKED);
        Facing f = new Facing(a.id(), b.id());
        Long until = facing.get(f);
        if (until != null) return w.now < until;
        if (!a.lord() || !b.lord() || !dev.primordia.neoforge.civ.field.LordMeetings.offer(w.server, a, b)) return false;
        facing.put(f, w.now + WAITS);
        hold(a.id(), w.now + WAITS);
        hold(b.id(), w.now + WAITS);
        return true;
    }

    /** The lords who wait for a player to take a side now. */
    public static List<Facing> facing(MinecraftServer server) {
        long now = WorldClock.now(server);
        return FACING.get().entrySet().stream().filter(e -> now < e.getValue()).map(Map.Entry::getKey).toList();
    }

    /** The lord another is about to fight, while they wait for a player to take a side. */
    public static Optional<UUID> faces(MinecraftServer server, UUID id) {
        return facing(server).stream().filter(f -> f.a().equals(id) || f.b().equals(id)).map(f -> f.a().equals(id) ? f.b() : f.a()).findFirst();
    }

    /** A player has taken a side between two lords: the waiting is over, and nobody is asked again for a while. */
    public static void joined(MinecraftServer server, UUID one, UUID other) {
        Facing f = one.compareTo(other) < 0 ? new Facing(one, other) : new Facing(other, one);
        FACING.get().put(f, WorldClock.now(server));
    }

    /** The strength of a party's friends near enough to count in its fight: lords of the same ruler for a lord, other robbers for robbers. */
    private static double friends(Work w, Roamer r, boolean band) {
        List<UUID> realm = band ? List.of() : realm(w.server, r.city());
        double sum = 0;
        for (Roamer o : w.out.values()) {
            if (o.id().equals(r.id()) || (band ? !o.band() : !o.lord() && !o.guards()) || !o.dim().equals(r.dim()) || o.inside(w.now) || !band && !ours(w.server, realm, o)) continue;
            double far = o.from(r.x(), r.z());
            sum += strength(w.server, o) * (band ? RoamRules.beside(far) : PartyWits.beside(far)); // lords count each other as they do when they weigh going for somebody
        }
        return sum;
    }

    /** A party and the lords of its side who stand near enough to fight beside it: they share what a win is worth. */
    private static List<Roamer> together(Work w, Roamer r) {
        List<UUID> realm = realm(w.server, r.city());
        List<Roamer> out = new ArrayList<>(List.of(r));
        for (Roamer o : w.out.values())
            if (!o.id().equals(r.id()) && o.lord() && o.dim().equals(r.dim()) && !o.inside(w.now) && ours(w.server, realm, o) && PartyWits.beside(o.from(r.x(), r.z())) > 0) out.add(o);
        return out;
    }

    /**
     * Raiders have come to a city (docs/rivals-act.md). If a lord of its ruler's stands there, they have to get past that lord first
     * ({@link UnseenFight}, the raiders beginning it). Beaten, nothing comes of their raid.
     */
    public static boolean beatsOff(MinecraftServer server, RivalCity raider, RivalCity victim) {
        if (!enabled()) return false;
        List<UUID> realm = realm(server, victim.id());
        Roamer lord = all(server).stream().filter(r -> r.lord() && ours(server, realm, r) && r.dim().equals(victim.dim()) && r.from(victim.x(), victim.z()) <= out(victim) + RoamRules.DEFENDS)
                .max(Comparator.comparingDouble(r -> strength(server, r))).orElse(null);
        if (lord == null) return false;
        long today = WorldClock.day(server);
        UnseenFight fight = UnseenFight.of(RoamRules.RAIDERS, strength(server, lord), RoamRules.RAIDERS, lord.roster().fit(today), server.overworld().getRandom().nextDouble());
        Roamer after = lord.with(fall(server, lord.roster(), fight.foes(), today));
        change(server, k -> k.withOut(k.out().stream().map(r -> r.id().equals(after.id()) ? after : r).toList()));
        if (fight.won()) return false;
        for (var t : RivalActs.townsKnowing(server, victim.id()))
            RivalActs.tell(server, t, Notify.text("civ.roam.beat_off", who(server, lord), raider.name(), victim.name()).withStyle(ChatFormatting.GRAY));
        return true;
    }

    /** Whether a lord would dare to go for a hideout, with all who are at home there. */
    public static boolean dares(MinecraftServer server, Roamer lord, Hideout h) {
        return UnseenFight.dares(strength(server, lord), SquadRules.strength(Hideouts.withBand(server, h).roster().stacks(), WorldClock.day(server)));
    }

    /** A lord goes for a hideout, as any fight nobody sees. True if it has fallen; else those who are left hold it. */
    public static boolean clears(MinecraftServer server, Roamer lord, Hideout camp) {
        Hideout h = Hideouts.attacked(server, camp.id()).orElse(null);
        if (h == null) return false;
        UnseenFight fight = UnseenFight.of(strength(server, lord), SquadRules.strength(h.roster().stacks(), WorldClock.day(server)), lord.roster().size(), h.roster().size(), server.overworld().getRandom().nextDouble());
        change(server, k -> k.withOut(k.out().stream().map(r -> r.id().equals(lord.id()) ? r.with(fewer(r.roster(), fight.own())) : r).toList()));
        if (fight.won()) return Hideouts.fallen(server, h.id()).isPresent();
        Hideouts.change(server, h.id(), x -> x.with(fewer(x.roster(), fight.foes())));
        Hideouts.kept(h.id());
        return false;
    }

    // ---- setting out ------------------------------------------------------------------------------------------------

    /** The most caravans that choose their next city in one step. */
    private static final int CHOOSE = 1;

    /** How many may be on the roads. */
    static RoamRules.Limits limits(MinecraftServer server) {
        return dev.primordia.neoforge.civ.rival.RealmBench.full() || dev.primordia.neoforge.civ.rival.Conquest.open(server) ? RoamRules.CONQUEST : RoamRules.STAGE;
    }

    /** Whoever went by one id goes by another ({@link Clans}): their party, on the road or at home, is theirs still. */
    static void renamed(Work w, UUID was, UUID now) {
        w.renamed.put(was, now);
        for (Roamer r : List.copyOf(w.out.values())) if (r.lord() && r.city().equals(was) && r.name().equals(Leaders.name(w.server, now))) {
            Roamer next = r.by(now);
            if (r.purpose().target().equals(was)) next = w.city(now).map(c -> r.by(now).with(new Purpose(Goal.HOME, now, c.x() + 0.5, c.z() + 0.5, w.now))).orElse(next);
            w.out.put(r.id(), next);
        }
        Roamer home = w.home.remove(was);
        if (home != null) w.home.put(now, home.by(now));
        Long rested = w.rested.remove(was);
        if (rested != null) w.rested.put(now, rested);
        LordArmies.renamed(w.server, was, now);
        LordCaptives.renamed(w.server, was, now);
    }

    /** Nobody goes by this id any more. */
    static void gone(MinecraftServer server, UUID id) {
        all(server).stream().filter(r -> r.lord() && r.city().equals(id)).forEach(r -> putAway(r.id()));
        change(server, k -> new Kept(k.out().stream().filter(r -> !r.lord() || !r.city().equals(id)).toList(), k.rested(), k.trouble(), k.walked(), k.day(), k.home().stream().filter(r -> !r.city().equals(id)).toList()));
    }

    /** At most one party sets out at each look: the lord who has been home longest, or by night robbers to a road nobody keeps. */
    private static void setOut(Work w) {
        MinecraftServer server = w.server;
        RivalCityData data = RivalCityData.get(server);
        // Whoever has no city sets out from their ruler's.
        Optional<RivalCity> next = java.util.stream.Stream.concat(data.all().stream(), Clans.landless(server).stream().map(c -> w.city(c.id())).flatMap(Optional::stream)).filter(c -> stands(server, c) && RivalCities.level(server, c.dim()).isPresent() && !Sieges.shut(server, Clans.place(server, c.id()))
                        && w.out.values().stream().noneMatch(r -> r.lord() && r.city().equals(c.id())) && !Leaders.hiding(server, c.id()) && w.day - w.rested.getOrDefault(c.id(), -100L) > RoamRules.REST
                        && RoamRules.room(w.out.values(), Roamer.Kind.LORD, side(server, c.id()), limits(server)) && !neighbours(server, c).isEmpty())
                .min(Comparator.comparingLong((RivalCity c) -> w.rested.getOrDefault(c.id(), -100L)).thenComparing(RivalCity::id));
        if (next.isPresent()) {
            Roamer r = again(w, next.get(), next.get().x() + 0.5 + out(next.get(), 1, 0), next.get().z() + 0.5);
            Want first = RoamRules.best(wants(w, r, next.get()), Optional.empty()).orElseThrow();
            double[] gate = Gateway.outside(server, next.get(), first.x(), first.z());
            FROM.get().put(r.id(), next.get().id());
            w.out.put(r.id(), r.at(gate[0], gate[1]).with(new Purpose(first.goal(), first.target(), first.x(), first.z(), w.now)));
            return;
        }
        if (!WorldClock.isNight(server) || !RivalRoads.enabled() || !RoamRules.room(w.out.values(), Roamer.Kind.BAND, List.of(), limits(server))) return;
        if (server.overworld().getRandom().nextDouble() >= RoamRules.COME) return;
        for (RivalCity[] way : tradersRoads(w)) {
            RivalCity c = way[0], to = way[1];
            if (!stands(server, c) || !answers(server, to.id()) || !data.onMap(to) || !to.dim().equals(c.dim()) || w.walked.getOrDefault(road(c.id(), to.id()), -1L) == w.day) continue;
            if (w.out.values().stream().anyMatch(r -> r.band() && r.city().equals(c.id()) || r.lord() && (r.purpose().same(Goal.PATROL, to.id()) || r.purpose().same(Goal.ESCORT, c.id())))) continue;
            if (!Hideouts.open(server, c.id(), to.id(), limits(server).bands())) continue;
            double[] hide = Hideouts.on(server, c.id(), to.id()).map(h -> new double[]{h.x(), h.z()})
                    .orElseGet(() -> RoamRules.hideout(line(server, c, to), server.overworld().getRandom().nextDouble()));
            if (dev.primordia.neoforge.civ.rival.Castles.watched(server, c.dim(), hide[0], hide[1])) continue; // nobody robs under a castle's walls
            band(server, c, to, hide[0], hide[1], w.now).ifPresent(r -> {
                Hideouts.settle(server, c.id(), to.id(), r);
                dev.primordia.neoforge.civ.rival.RealmBench.note("a band comes to a road", 1);
                w.out.put(r.id(), r);
            });
            return;
        }
    }

    /**
     * The roads robbers may come to, as the two cities at their ends, in the order they are tried: those that caravans are on now, whichever
     * comes first, then those from each city to the one it trades with.
     */
    private static List<RivalCity[]> tradersRoads(Work w) {
        RivalCityData data = RivalCityData.get(w.server);
        List<RivalCity[]> on = new ArrayList<>(), partners = new ArrayList<>();
        for (Roamer r : w.out.values()) {
            RivalCity to = r.caravan() && r.inside() == 0 && answers(w.server, r) ? w.city(r.purpose().target()).orElse(null) : null;
            if (to == null) continue;
            data.all().stream().filter(c -> !c.id().equals(to.id()) && c.dim().equals(r.dim())).min(Comparator.comparingDouble(c -> r.from(c.x(), c.z()))).ifPresent(c -> on.add(new RivalCity[] {c, to}));
        }
        for (RivalCity c : data.all()) RivalActs.Data.get(w.server).partner(c.id()).flatMap(data::get).ifPresent(to -> partners.add(new RivalCity[] {c, to}));
        java.util.Random random = new java.util.Random(w.server.overworld().getRandom().nextLong());
        java.util.Collections.shuffle(on, random);
        java.util.Collections.shuffle(partners, random);
        on.addAll(partners);
        return on;
    }

    /** Takes bands off the roads, back to their hideout or gone with it. Returns who they were. */
    static List<Roamer> takeBands(MinecraftServer server, java.util.function.Predicate<Roamer> which) {
        List<Roamer> took = all(server).stream().filter(Roamer::band).filter(which).toList();
        if (took.isEmpty()) return took;
        Set<UUID> ids = took.stream().map(Roamer::id).collect(Collectors.toSet());
        ids.forEach(Roamers::putAway);
        change(server, k -> new Kept(k.out().stream().filter(r -> !ids.contains(r.id())).toList(), k.rested(), k.trouble().stream().filter(t -> t.band().filter(ids::contains).isEmpty()).toList(), k.walked(), k.day(), k.home()));
        return took;
    }

    /** A lord who has rested sets out with those who came home with them, and with whoever joins them there. One who was never out has all their troops. */
    private static Roamer again(Work w, RivalCity c, double x, double z) {
        Roamer fresh = lord(w.server, c, x, z, w.now, w.day), was = w.home.remove(c.id());
        return was == null ? fresh : Stops.leave(w.server, fresh.with(was.roster()).withFood(was.food()).with(was.pack()), c, c, fresh.roster().size());
    }

    private static Roamer lord(MinecraftServer server, RivalCity c, double x, double z, long now, long day) {
        String name = Leaders.name(server, c.id());
        int many = full(server, c);
        return new Roamer(Ids.next(), Roamer.Kind.LORD, c.id(), name, troops(server, c, many), new Purpose(Goal.HOME, c.id(), x, z, now),
                c.dim(), x, z, c.x() + 0.5, c.z() + 0.5, RoamRules.FOOD, day, 0, 0, Optional.empty(), Pack.NONE.withMoney(Stops.purse(many)));
    }

    /** Robbers by the road from one city to another: of the nearest free tribe, or outcasts of the city itself. */
    private static Optional<Roamer> band(MinecraftServer server, RivalCity c, RivalCity to, double x, double z, long now) {
        Optional<RivalTribe> tribe = dev.primordia.neoforge.tribe.Villages.onTheirOwn(server).stream().filter(t -> t.dwelling() == dev.primordia.core.dwell.Dwelling.LAND && t.camp().dim().equals(c.dim()) && Math.hypot(t.camp().x() - x, t.camp().z() - z) <= RivalCityData.get(server).rings().wide(RoamRules.REACH))
                .min(Comparator.comparingDouble(t -> Math.hypot(t.camp().x() - x, t.camp().z() - z)));
        UUID species = tribe.map(RivalTribe::species).orElse(c.species());
        if (SpeciesRegistry.get(server).find(species).isEmpty()) return Optional.empty();
        UUID id = Ids.next();
        Roster roster = new Roster(List.of(Squad.trained(Ids.next(), Squad.Rank.LEVY, Optional.empty(), RoamRules.band(id.getLeastSignificantBits()), species, new Claimant(Claimant.SPECIES, species))));
        return Optional.of(new Roamer(id, Roamer.Kind.BAND, c.id(), tribe.map(RivalTribe::name).orElse(c.name()), roster, new Purpose(Goal.LURK, to.id(), x, z, now),
                c.dim(), x, z, x, z, 0, WorldClock.day(server), 0, now + RoamRules.WAITS, Optional.empty()));
    }

    /**
     * A battle is lost, and some of the beaten lords' troops have run and don't go back ({@link Deserters}). They hide by roads near by that no other robbers are on.
     *
     * @param lords  the beaten, as they were before it
     * @param gone   whom each of them has lost: a lord keeps the hurt, so only the others can have run
     * @param lost   how many of theirs went down in it, the hurt with them
     * @param armies whether lords stood together on both sides
     */
    static void deserted(Work w, List<Roamer> lords, Map<UUID, List<Squad>> gone, int lost, boolean armies) {
        MinecraftServer server = w.server;
        var luck = server.overworld().getRandom();
        if (lost < Deserters.LOST || !RivalRoads.enabled() || luck.nextDouble() >= Deserters.CHANCE) return;
        boolean early = Deserters.early(limits(server));
        int room = Deserters.room(limits(server)) - (int) w.out.values().stream().filter(Roamer::deserters).count();
        List<Squad> all = gone.values().stream().flatMap(List::stream).toList();
        Roamer led = lords.stream().max(Comparator.comparingInt(r -> r.roster().size())).orElseThrow();
        String from = w.city(led.city()).map(c -> Clans.of(server, c)).orElse(led.name());
        for (int n : Deserters.bands(lost, armies, room, early ? Deserters.FULL_EARLY : Deserters.FULL)) {
            Roster who = Deserters.band(all, n, luck::nextInt);
            if (early) who = Deserters.early(who);
            if (who.size() < RoamRules.BAND_LEAST) continue; // too few are left to rob anybody
            Roamer some = hiding(w, led, from, who).orElse(null);
            if (some == null) return; // no road near by that has traders and no robbers
            w.out.put(some.id(), some);
            dev.primordia.neoforge.civ.rival.RealmBench.note("deserters on a road", who.size());
            RivalCity c = w.city(some.city()).orElseThrow(), to = w.city(some.purpose().target()).orElseThrow();
            Set<UUID> heard = new java.util.HashSet<>();
            for (RivalCity x : List.of(c, to)) for (var t : RivalActs.townsKnowing(server, x.id()))
                if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text("civ.deserters.out", from, c.name(), to.name()).withStyle(ChatFormatting.GRAY));
        }
    }

    /** A band of deserters by a road near where their lord was beaten. */
    private static Optional<Roamer> hiding(Work w, Roamer lord, String from, Roster who) {
        MinecraftServer server = w.server;
        for (RivalCity[] way : tradersRoads(w)) {
            RivalCity c = way[0], to = way[1];
            if (!c.dim().equals(lord.dim()) || !to.dim().equals(c.dim()) || !stands(server, c) || !answers(server, to.id()) || !RivalCityData.get(server).onMap(to)) continue;
            if (Hideouts.on(server, c.id(), to.id()).isPresent() || w.out.values().stream().anyMatch(r -> r.band() && r.city().equals(c.id()))) continue;
            double[] hide = RoamRules.hideout(line(server, c, to), server.overworld().getRandom().nextDouble());
            if (lord.from(hide[0], hide[1]) > Deserters.GAPS * w.gap || dev.primordia.neoforge.civ.rival.Castles.watched(server, c.dim(), hide[0], hide[1])) continue;
            return Optional.of(deserters(server, c, to, from, who, hide[0], hide[1], w.now));
        }
        return Optional.empty();
    }

    private static Roamer deserters(MinecraftServer server, RivalCity c, RivalCity to, String from, Roster who, double x, double z, long now) {
        return new Roamer(Ids.next(), Roamer.Kind.DESERTERS, c.id(), from, who, new Purpose(Goal.LURK, to.id(), x, z, now), c.dim(), x, z, x, z, 0, WorldClock.day(server), 0, now + Deserters.STAYS, Optional.empty());
    }

    /** The same after a battle that a player won. */
    public static void deserted(MinecraftServer server, List<Roamer> lords, Map<UUID, List<Squad>> gone) {
        Work w = new Work(server);
        deserted(w, lords, gone, gone.values().stream().flatMap(List::stream).mapToInt(Squad::size).sum(), false);
        w.keep();
    }

    // ---- the way ----------------------------------------------------------------------------------------------------

    /** The road between two cities, whoever built it; a straight line where there is none. */
    static RouteLine line(MinecraftServer server, RivalCity a, RivalCity b) {
        Roads.Data roads = Roads.Data.get(server);
        return roads.get(a.id(), b.id()).map(Roads.Road::line).filter(RouteLine::usable)
                .or(() -> roads.get(b.id(), a.id()).map(Roads.Road::line).filter(RouteLine::usable))
                .orElseGet(() -> new RouteLine(RouteLine.straight(new RouteLine.Point(a.x(), a.z()), new RouteLine.Point(b.x(), b.z()))));
    }

    /** Where a party is going next on its way, this far ahead at most where it goes by road. */
    private static double[] waypoint(MinecraftServer server, Roamer r, double ahead) {
        return Grounds.next(server, r.x(), r.z(), r.purpose().x(), r.purpose().z(), ahead);
    }

    /** The stretch a party nobody sees is on: where it leads, for which goal, where the party was last, and when that was worked out. */
    private record Leg(double x, double z, double tx, double tz, double wasX, double wasZ, long since) {}

    private static final ServerScoped<Map<UUID, Leg>> LEGS = ServerScoped.of(HashMap::new); // memory-only: worked out again from every party's place
    /** Nearer than this to the end of a stretch the next is worked out; so it is for one who is suddenly this far from where they were, and after so long anyway. */
    private static final int LEG_ENDS = 9, LEG_LOST = 24, LEG_LASTS = 60 * 20;

    /** The next stretch, kept until it is walked: finding a way by road looks at every road of the world. */
    private static double[] leg(MinecraftServer server, Roamer r) {
        long now = WorldClock.now(server);
        double tx = r.purpose().x(), tz = r.purpose().z();
        Leg l = LEGS.get().get(r.id());
        if (l == null || r.from(l.x, l.z) <= LEG_ENDS || Math.hypot(l.tx - tx, l.tz - tz) > 1 || r.from(l.wasX, l.wasZ) > LEG_LOST || now < l.since || now - l.since > LEG_LASTS) {
            double[] to = waypoint(server, r, RoamRules.AHEAD);
            l = new Leg(to[0], to[1], tx, tz, r.x(), r.z(), now);
        } else l = new Leg(l.x, l.z, tx, tz, r.x(), r.z(), l.since);
        LEGS.get().put(r.id(), l);
        return new double[] {l.x, l.z};
    }

    /** One step on its way. A party with bodies in the world is where its bearer is. */
    static Roamer go(Work w, Roamer r) {
        MinecraftServer server = w.server;
        Shown s = SHOWN.get().get(r.id());
        boolean seen = s != null && !s.bearer.isRemoved();
        double[] to = seen ? waypoint(server, r, Grounds.AHEAD) : leg(server, r);
        double near = switch (r.purpose().goal()) {
            case ESCORT -> 6;
            case LURK, DEFEND, BESIEGE, MUSTER -> 2;
            case FOLLOW -> 6;
            default -> 0;
        };
        boolean stays = Math.hypot(to[0] - r.x(), to[1] - r.z()) <= near;
        HEADS.get().put(r.id(), stays ? null : new Vec3(to[0], 0, to[1]));
        if (stays) HEADS.get().remove(r.id());
        if (ENTERING.get().containsKey(r.id()) || seen && (s.gateway != null || s.joins != null)) return r; // it goes on once they are all in, or out, or there
        if (seen) return r.at(s.bearer.getX(), s.bearer.getZ());
        if (stays) return r;
        ServerLevel level = RivalCities.level(server, r.dim()).orElse(null);
        if (level == null) return r;
        double far = Math.hypot(to[0] - r.x(), to[1] - r.z()), step = Math.min(far - near, pace(r) * (r.purpose().goal() == Goal.FLEE ? FLEES : 1) * PartyRules.STEP / 20);
        // Round the land of every town, unless it stands on some already.
        boolean inside = town(server, level, r.x(), r.z());
        double[] at = PartyRules.round(r.x(), r.z(), to[0], to[1], step, (x, z) -> !inside && town(server, level, x, z));
        return r.at(at[0], at[1]);
    }

    private static boolean town(MinecraftServer server, ServerLevel level, double x, double z) {
        return Claims.ownerAt(server, level.dimension(), BlockPos.containing(x, 0, z)).filter(o -> o.kind().equals(Claimant.SETTLEMENT)).isPresent();
    }

    // ---- what is seen of them ---------------------------------------------------------------------------------------

    /** Bodies stand in the world while a player is this near, and until the second: from further off than they can be told apart, so that a party is seen coming. */
    static final int SHOW = 112, HIDE = 136;
    /** How far from its place a party's bodies may come into the world so that nobody sees it, how far from any player then, and which ways off its way back are tried. */
    private static final int ASIDE = 64, APART = 24;
    private static final int[] TURNS = {0, 45, -45, 90, -90};
    /** The most who walk behind a bearer. */
    private static final int COLUMN = 4;
    private static final double BEHIND_EACH = 1.8;

    /** A party's bodies in the world: its bearer, and one of each of its stacks behind. */
    private static final class Shown {
        final CreatureEntity bearer;
        final ArmyWalk walk;
        final List<CreatureEntity> column = new ArrayList<>();
        final List<ArmyWalk> walks = new ArrayList<>();
        final ArrayDeque<Vec3> trail = new ArrayDeque<>();
        String label = "";
        /** The party as it was last on the road. */
        Roamer last;
        /** The way it is on into a city or out of one, whether it has come before the gate, and for how many looks. */
        @Nullable
        Gateway gateway;
        boolean before;
        int looks;
        /** Where the party is, while its bodies still walk there from where nobody saw them come into the world. */
        @Nullable
        Vec3 joins;
        /** Those who are still behind the door they come out of. */
        final ArrayDeque<java.util.function.Supplier<CreatureEntity>> behind = new ArrayDeque<>();

        Shown(CreatureEntity bearer) {
            this.bearer = bearer;
            this.walk = new ArmyWalk(bearer, false, () -> column);
        }

        /** Looks after which it goes on from wherever its bodies have come. */
        private static final int JOINS = 80;
        /** Looks after which a party that can't get in or out is let through once nobody sees it, and anyway. */
        private static final int UNSEEN = 240, ANYWAY = 600;

        List<CreatureEntity> all() {
            return java.util.stream.Stream.concat(java.util.stream.Stream.of(bearer), column.stream()).filter(c -> !c.isRemoved()).toList();
        }

        private static double pace(CreatureEntity c) {
            return Math.max(1, CompanionRules.catchUp(c.getAttributeValue(Attributes.MOVEMENT_SPEED)) * 0.8);
        }

        /** One look at a party on its way into a city: to its gate, and through it to the door of a house. Returns whether all of them are in. */
        boolean entered() {
            List<CreatureEntity> all = all();
            if (all.isEmpty()) return true;
            ServerLevel level = (ServerLevel) all.get(0).level();
            boolean near = level.players().stream().anyMatch(p -> !p.isSpectator() && all.stream().anyMatch(c -> c.distanceTo(p) <= Armies.HIDE));
            if (!near || ++looks > ANYWAY || looks > UNSEEN && !Gateway.seen(level, all)) {
                all.forEach(Armies::unmake);
                return true;
            }
            if (!before && !bearer.isRemoved()) {
                onward(gateway.front());
                before = gateway.before(bearer, 4);
                return false;
            }
            for (int i = 0; i < all.size(); i++) {
                CreatureEntity c = all.get(i);
                if (gateway.through(c)) {
                    gateway.sound(false);
                    Armies.unmake(c);
                } else gateway.walk(c, true, i, pace(c));
            }
            return false;
        }

        /** One look at a party that comes out: one after the other out of the door, and on once they are together before the gate. */
        private void out() {
            CreatureEntity next = ++looks % 2 != 0 || behind.isEmpty() ? null : behind.poll().get();
            if (next != null) {
                gateway.sound(true);
                column.add(next);
                walks.add(new ArmyWalk(next, false, bearer));
            }
            List<CreatureEntity> all = all();
            for (int i = 0; i < all.size(); i++) if (!gateway.before(all.get(i), 2 + i)) gateway.walk(all.get(i), false, i, pace(all.get(i)));
            if (looks <= UNSEEN && !(behind.isEmpty() && all.stream().allMatch(c -> gateway.before(c, 4 + COLUMN)) && gateway.before(bearer, 4))) return;
            gateway = null;
            trail.clear();
        }

        void walk(@Nullable Vec3 to) {
            if (bearer.isRemoved()) return;
            if (gateway != null) out();
            else if (joins != null && Math.hypot(joins.x - bearer.getX(), joins.z - bearer.getZ()) > 4 && ++looks < JOINS) onward(joins);
            else {
                joins = null;
                walk.round = false;
                onward(to);
            }
        }

        private void onward(@Nullable Vec3 to) {
            double own = bearer.getAttributeValue(Attributes.MOVEMENT_SPEED);
            if (walk.to(to, false, Math.max(1, CompanionRules.catchUp(own) * 0.8), 2)) trail.clear(); // those behind it came along, and don't look for the way it never walked
            if (trail.isEmpty() || trail.peekFirst().distanceToSqr(bearer.position()) >= BEHIND_EACH * BEHIND_EACH) trail.addFirst(bearer.position());
            while (trail.size() > COLUMN + 1) trail.removeLast();
            List<Vec3> way = List.copyOf(trail);
            for (int i = 0; i < column.size(); i++) {
                CreatureEntity c = column.get(i);
                if (c.isRemoved()) continue;
                Vec3 at = way.get(Math.min(way.size() - 1, i + 1));
                double speed = CompanionRules.catchUp(c.getAttributeValue(Attributes.MOVEMENT_SPEED));
                walks.get(i).to(at, true, c.position().distanceTo(at) > 4 ? speed * 1.15 : Math.max(1, speed * 0.8), 1);
            }
        }
    }

    private static final ServerScoped<Map<UUID, Shown>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: put back from each party's place
    private static final ServerScoped<Map<UUID, Shown>> ENTERING = ServerScoped.of(HashMap::new); // memory-only: bodies on their way into a city that their party is in already
    private static final ServerScoped<Map<UUID, UUID>> FROM = ServerScoped.of(HashMap::new); // memory-only: the city a party has come out of at this step
    private static final ServerScoped<Set<UUID>> PUT = ServerScoped.of(java.util.HashSet::new); // memory-only: whom a test or the Test menu has put somewhere, to be seen there at once
    private static final ServerScoped<Map<UUID, Vec3>> HEADS = ServerScoped.of(HashMap::new); // memory-only: where each bearer walks next, worked out again at every step

    /** Whether a creature is in a party on the open road, which has its own help for one who is stuck ({@link ArmyWalk}). By a city's gate it has none. */
    public static boolean marches(CreatureEntity c) {
        return SHOWN.get().values().stream().anyMatch(s -> s.gateway == null && (s.bearer == c || s.column.contains(c)));
    }

    /** Whether a creature is in a party on its way in or out by a city's gate. */
    public static boolean atGate(CreatureEntity c) {
        return java.util.stream.Stream.concat(SHOWN.get().values().stream(), ENTERING.get().values().stream()).anyMatch(s -> s.gateway != null && (s.bearer == c || s.column.contains(c)));
    }

    /** The party a creature walks for, if it is one of these. */
    public static Optional<UUID> walksFor(CreatureEntity c) {
        return SHOWN.get().entrySet().stream().filter(e -> e.getValue().bearer == c || e.getValue().column.contains(c)).map(Map.Entry::getKey).findFirst();
    }

    /** Its bearer, if it stands in the world now. */
    public static Optional<CreatureEntity> bearer(UUID id) {
        return Optional.ofNullable(SHOWN.get().get(id)).map(s -> s.bearer).filter(c -> !c.isRemoved()).or(() -> CartGuards.leader(id)); // a caravan's master speaks for it
    }

    /** Every party with bodies in the world. */
    private static List<UUID> showing() {
        return java.util.stream.Stream.concat(SHOWN.get().keySet().stream(), ENTERING.get().keySet().stream()).distinct().toList();
    }

    /** A party that is seen has arrived at a city, or is home: its bodies go in by the gate. Anywhere else they are put away. */
    private static void enter(MinecraftServer server, UUID id, @Nullable RivalCity c) {
        Shown s = SHOWN.get().get(id);
        if (s != null && c != null && !s.bearer.isRemoved() && s.bearer.level() instanceof ServerLevel level && c.dim().equals(s.last.dim()) && at(s.last.at(s.bearer.getX(), s.bearer.getZ()), c)) {
            s.gateway = Gateway.of(level, c, s.bearer.getX(), s.bearer.getZ());
            if (s.gateway != null) {
                s.looks = 0;
                SHOWN.get().remove(id);
                HEADS.get().remove(id);
                ENTERING.get().put(id, s);
                return;
            }
        }
        putAway(id);
    }

    private static void show(MinecraftServer server, Roamer r, long now) {
        if (r.caravan() || r.cart()) return; // its cart is shown with the others on the road ({@link RivalRoads})
        ServerLevel level = RivalCities.level(server, r.dim()).orElse(null);
        Shown s = SHOWN.get().get(r.id());
        double near = level == null ? Double.MAX_VALUE : level.players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> r.from(p.getX(), p.getZ())).min().orElse(Double.MAX_VALUE);
        if (s != null && (s.bearer.isRemoved() || near > HIDE || r.inside(now))) {
            if (r.inside(now)) enter(server, r.id(), RivalCityData.get(server).get(r.purpose().target()).orElse(null));
            else putAway(r.id());
            s = null;
        }
        int number = number(server, r);
        if (s != null) {
            s.last = r;
            s.bearer.setArmyFlag(number);
            name(server, r, s);
            // An heir who takes over a party in view is seen at once, not the lord who fell.
            if (r.lord() && !leaderless(server, r)) lead(server, r, s.bearer, Clans.home(server, r.city()).map(c -> Civilizations.colour(server, c)).orElse(0x808080));
            return;
        }
        BlockPos at = BlockPos.containing(r.x(), 0, r.z());
        if (level == null || r.inside(now) || near > SHOW || number == 0 || !level.isPositionEntityTicking(at) || ENTERING.get().containsKey(r.id())) return;
        List<Squad> stacks = r.roster().stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed()).toList();
        Genome body = stacks.isEmpty() ? null : SpeciesRegistry.get(server).find(stacks.get(0).species()).map(x -> x.body()).orElse(null);
        if (body == null) return;
        int colour = r.lord() || r.guards() ? Clans.home(server, r.city()).map(c -> Civilizations.colour(server, c)).orElse(0x808080) : 0x3A3A3A;
        Gateway gateway = Optional.ofNullable(FROM.get().remove(r.id())).flatMap(RivalCityData.get(server)::get).map(c -> Gateway.of(level, c, r.x(), r.z())).orElse(null);
        Vec3 from = gateway != null ? new Vec3(r.x(), 0, r.z()) : PUT.get().remove(r.id()) ? new Vec3(r.x(), 0, r.z()) : unseen(level, r, near);
        if (from == null) return; // a player looks at the spot, and there is nowhere to come from: it waits until they look away
        BlockPos ground = (gateway != null ? gateway.door() : Grounds.stand(level, from.x, from.z, r.purpose().x(), r.purpose().z())).below();
        CreatureEntity bearer = make(level, r, stacks.get(0), body, colour, ground);
        if (bearer == null) return;
        bearer.setArmyFlag(number);
        if (r.lord() && !leaderless(server, r)) lead(server, r, bearer, colour);
        Shown made = new Shown(bearer);
        made.last = r;
        made.gateway = gateway;
        if (gateway != null) gateway.sound(true);
        else if (r.from(from.x, from.z) > 1) {
            made.joins = new Vec3(r.x(), 0, r.z());
            made.walk.round = true;
        }
        for (int i = 0; i < Math.min(COLUMN, Math.min(number - 1, Math.max(stacks.size(), 2))); i++) {
            Squad stack = stacks.get(i % stacks.size());
            if (gateway != null) {
                made.behind.add(() -> make(level, r, stack, body, colour, ground));
                continue;
            }
            CreatureEntity c = make(level, r, stack, body, colour, ground);
            if (c == null) break;
            made.column.add(c);
            made.walks.add(new ArmyWalk(c, false, bearer));
        }
        SHOWN.get().put(r.id(), made);
        name(server, r, made);
    }

    /**
     * Where a party's bodies come into the world: at its place, or where no player sees them if one looks at that. Then they walk up from
     * behind a hill or a wall, the way they came if they can. Far enough off they may be seen to come. Null if there is no such place now.
     */
    @Nullable
    private static Vec3 unseen(ServerLevel level, Roamer r, double near) {
        Vec3 here = new Vec3(r.x(), 0, r.z());
        if (near >= edge(level) || !sighted(level, here)) return here;
        List<RivalCity> cities = RivalCityData.get(level.getServer()).places().stream().filter(c -> c.dim().equals(r.dim()) && r.from(c.x(), c.z()) <= out(c) + ASIDE + RoamRules.THERE).toList();
        double back = Math.atan2(r.z() - r.purpose().z(), r.x() - r.purpose().x());
        for (int far = 8; far <= ASIDE; far += 8)
            for (int turn : TURNS) {
                double a = back + Math.toRadians(turn);
                Vec3 at = here.add(Math.cos(a) * far, 0, Math.sin(a) * far);
                if (!level.isPositionEntityTicking(BlockPos.containing(at)) || town(level.getServer(), level, at.x, at.z) || cities.stream().anyMatch(c -> at(r.at(at.x, at.z), c))) continue; // never inside anybody's walls
                double player = level.players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> Math.hypot(p.getX() - at.x, p.getZ() - at.z)).min().orElse(Double.MAX_VALUE);
                if (player >= APART && (player >= edge(level) || !sighted(level, at)) && dry(level, at, here)) return at;
            }
        return null;
    }

    /** Whether no water lies between two spots, so that nobody has to swim over a river and back again. */
    private static boolean dry(ServerLevel level, Vec3 a, Vec3 b) {
        int steps = (int) Math.ceil(a.distanceTo(b) / 3);
        for (int i = 0; i < steps; i++) {
            BlockPos at = BlockPos.containing(a.lerp(b, (double) i / steps));
            if (!level.getFluidState(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below()).isEmpty()) return false;
        }
        return true;
    }

    /** From this far off a party may come into the world before a player's eyes: where they see hardly anything of it, or nothing. */
    private static double edge(ServerLevel level) {
        var players = level.getServer().getPlayerList();
        int chunks = Math.min(players.getViewDistance(), players.getSimulationDistance());
        return chunks <= 0 ? SHOW - 16 : Math.max(48, Math.min(SHOW - 16, 16 * (chunks - 1))); // the test server has none set
    }

    private static boolean sighted(ServerLevel level, Vec3 at) {
        return dev.primordia.neoforge.civ.vehicle.RoadDriver.inSight(level, Vec3.atBottomCenterOf(level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at))));
    }

    /** Makes a body the lord or ruler who leads a party: in their cloak, and as strong as they are, not as the troop the body was made for. */
    private static void lead(MinecraftServer server, Roamer r, CreatureEntity body, int colour) {
        boolean ruler = ruler(server, r);
        RivalLife.cloak(body, colour, ruler, Civilizations.look(server, r.city()));
        GuardPosts.kit(body, (GuardRules.Kit) null, LeaderRules.rank(ruler).body());
        body.setHealth(body.getMaxHealth());
    }

    /** Makes a body a city's lord, as they look at the head of their troops. */
    public static void dress(MinecraftServer server, UUID city, CreatureEntity body) {
        RivalLife.cloak(body, Clans.home(server, city).map(c -> Civilizations.colour(server, c)).orElse(0x808080), rules(server, city), Civilizations.look(server, city));
        GuardPosts.kit(body, (GuardRules.Kit) null, LeaderRules.rank(rules(server, city)).body());
        body.setHealth(body.getMaxHealth());
    }

    /** What a city's lord is called, wherever they are. */
    public static Component leader(MinecraftServer server, UUID city) {
        Optional<RivalCity> c = Clans.home(server, city);
        return rules(server, city) ? Notify.text("civ.roam.ruler", Leaders.name(server, city), Civilizations.label(server, c.get()))
                : Notify.text("civ.roam.lord", Leaders.name(server, city), c.map(x -> Clans.of(server, x)).orElse("?"));
    }

    public static boolean rules(MinecraftServer server, UUID city) {
        return Civilizations.isSeat(server, city) && realm(server, city).size() > 1;
    }

    /** A city's leader dies ({@link Leaders}). Where their party stands in sight they fall there, and the next in their column takes up the banner. */
    static void leaderFalls(MinecraftServer server, UUID city) {
        for (Roamer r : all(server)) if (r.lord() && r.city().equals(city) && !leaderless(server, r)) bannerFalls(server, r, SHOWN.get());
    }

    /** Whoever bears a party's banner dies where they stand, and the next in their column takes it up. */
    private static void bannerFalls(MinecraftServer server, Roamer r, Map<UUID, Shown> shown) {
        Shown s = shown.get(r.id());
        if (s == null || s.bearer.isRemoved()) return;
        s.bearer.setCustomName(who(server, r));
        int number = s.bearer.armyFlag();
        s.bearer.setArmyFlag(0);
        shown.remove(r.id());
        HEADS.get().remove(r.id());
        Shown next = null;
        for (CreatureEntity c : s.column) {
            if (c.isRemoved() || c.isDeadOrDying()) continue;
            if (next == null) {
                next = new Shown(c);
                next.last = s.last;
                next.gateway = s.gateway; // they may still be on their way out of a city, or into one
                next.before = s.before;
                next.joins = s.joins;
                next.looks = s.looks;
                next.behind.addAll(s.behind);
                c.setArmyFlag(number);
            } else {
                next.column.add(c);
                next.walks.add(new ArmyWalk(c, false, next.bearer));
            }
        }
        if (next != null) shown.put(r.id(), next);
        Armies.dies(s.bearer);
    }

    /** Whether a creature walks with a party of robbers. */
    public static boolean robs(MinecraftServer server, CreatureEntity c) {
        return walksFor(c).flatMap(id -> get(server, id)).filter(Roamer::band).isPresent();
    }

    /** One body of a party. Nobody can hurt it yet: what a player may do about a party is the next step (docs/roaming-parties.md). */
    @Nullable
    private static CreatureEntity make(ServerLevel level, Roamer r, Squad stack, Genome body, int colour, BlockPos ground) {
        CreatureEntity e = Armies.fighter(level, r.id(), stack, body, colour).orElse(null);
        if (e == null) return null;
        e.setInvulnerable(true);
        Armies.set(level, e, ground);
        if (!level.addFreshEntity(e)) {
            Armies.unmake(e);
            return null;
        }
        e.setArmyFlag(CreatureEntity.TRAVELS);
        e.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
        return e;
    }

    /** Over its bearer: who they are and what they are about. */
    private static void name(MinecraftServer server, Roamer r, Shown s) {
        MutableComponent label = Notify.text("civ.roam.tag", who(server, r), doing(server, r)).withStyle(r.lord() || r.guards() ? ChatFormatting.WHITE : ChatFormatting.DARK_RED);
        if (label.getString().equals(s.label)) return;
        s.label = label.getString();
        s.bearer.setCustomName(label);
        s.bearer.setCustomNameVisible(true);
    }

    /** Who leads it. */
    public static Component who(MinecraftServer server, Roamer r) {
        Optional<Caravans.Owner> owner = r.caravan() ? Caravans.trade(server, r.id()).owner() : Optional.empty();
        if (owner.isPresent()) return Notify.text("civ.roam.own_caravan", dev.primordia.neoforge.civ.hero.Heroes.get(server, owner.get().hero()).map(dev.primordia.core.civ.hero.Hero::name).orElse("?"));
        if (r.caravan()) return Notify.text("civ.roam.caravan", RivalCityData.get(server).get(r.city()).map(RivalCity::name).orElse("?"));
        if (r.cart()) return Notify.text("civ.roam.cart", r.name());
        if (r.guards()) return Notify.text("civ.roam.guards", RivalCityData.get(server).get(r.city()).map(RivalCity::name).orElse("?"));
        if (!r.lord()) return Notify.text(r.deserters() ? "civ.roam.deserters" : "civ.roam.band", r.name());
        Optional<RivalCity> c = Clans.home(server, r.city());
        if (c.isPresent() && leaderless(server, r)) return Notify.text("civ.roam.leaderless", Clans.of(server, c.get()));
        return ruler(server, r) ? Notify.text("civ.roam.ruler", r.name(), Civilizations.label(server, c.get())) : Notify.text("civ.roam.lord", r.name(), c.map(x -> Clans.of(server, x)).orElse("?"));
    }

    /** Whether a party's lord rules a civilization. */
    private static boolean ruler(MinecraftServer server, Roamer r) {
        return r.lord() && Civilizations.isSeat(server, r.city()) && realm(server, r.city()).size() > 1;
    }

    /** What it is about, in words. */
    public static Component doing(MinecraftServer server, Roamer r) {
        if (leaderless(server, r)) return Notify.text("civ.roam.doing.leaderless");
        if (r.guards() && r.purpose().goal() == Goal.PATROL) return Notify.text("civ.roam.doing.guards", RivalCityData.get(server).get(r.city()).map(RivalCity::name).orElse("?"));
        Optional<String> army = r.purpose().goal() == Goal.HUNT || r.purpose().goal() == Goal.FLEE ? Armies.get(server, r.purpose().target()).flatMap(a -> dev.primordia.neoforge.civ.TownSavedData.get(server).get(a.town())).map(t -> t.name()) : Optional.empty();
        if (army.isPresent()) return Notify.text(r.purpose().goal() == Goal.HUNT ? "civ.roam.doing.hunt_army" : "civ.roam.doing.flee_army", army.get());
        ServerPlayer one = r.band() && (r.purpose().goal() == Goal.HUNT || r.purpose().goal() == Goal.FLEE) ? server.getPlayerList().getPlayer(r.purpose().target()) : null;
        if (one != null) return Notify.text(r.purpose().goal() == Goal.HUNT ? "civ.roam.doing.hunt_one" : "civ.roam.doing.flee_one", one.getGameProfile().getName());
        Optional<Roamer> lord = r.purpose().goal() == Goal.HUNT ? get(server, r.purpose().target()).filter(Roamer::lord) : Optional.empty();
        if (lord.isPresent()) return Notify.text("civ.roam.doing.hunt_lord", who(server, lord.get()));
        if (r.purpose().goal() == Goal.FOLLOW) return Notify.text("civ.roam.doing.follow", get(server, r.purpose().target()).map(o -> who(server, o).getString()).orElse("?"));
        String target = Clans.home(server, r.purpose().target()).map(RivalCity::name).or(() -> LordRaids.tribe(server, r.purpose().target()).map(dev.primordia.core.tribe.RivalTribe::name)).orElse("");
        return Notify.text("civ.roam.doing." + r.purpose().goal().name().toLowerCase(java.util.Locale.ROOT), target);
    }

    private static void putAway(UUID id) {
        HEADS.get().remove(id);
        for (Shown s : java.util.Arrays.asList(SHOWN.get().remove(id), ENTERING.get().remove(id))) {
            if (s == null) continue;
            Armies.unmake(s.bearer);
            s.column.forEach(Armies::unmake);
        }
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** A city's lord sets out from a place now, whatever the limits say, with whatever they find best to do. */
    public static Roamer forTestsLord(MinecraftServer server, UUID city, double x, double z) {
        Work w = new Work(server);
        RivalCity c = w.city(city).orElseThrow();
        Roamer r = lord(server, c, x, z, w.now, w.day);
        Roamer set = RoamRules.best(wants(w, r, c), Optional.empty()).map(want -> r.with(new Purpose(want.goal(), want.target(), want.x(), want.z(), w.now))).orElse(r);
        w.out.values().removeIf(o -> o.lord() && o.city().equals(city));
        w.out.put(set.id(), set);
        w.keep();
        PUT.get().add(set.id());
        return set;
    }

    /** A city's caravan, with these goods, is on its way from a place to another city. */
    public static Roamer forTestsCaravan(MinecraftServer server, UUID city, UUID to, double x, double z, Map<String, Integer> crates) {
        Work w = new Work(server);
        w.out.values().removeIf(o -> o.caravan() && o.city().equals(city) && Caravans.trade(server, o.id()).owner().isEmpty());
        Roamer r = bound(w, caravan(w, w.city(city).orElseThrow()).at(x, z).withInside(0), w.city(to).orElseThrow());
        w.out.put(r.id(), r);
        w.keep();
        Caravans.forTestsTrade(server, r.id(), crates, CaravanRules.START, w.now);
        return r;
    }

    /** No robbers are out any more. */
    public static void forTestsForgetBands(MinecraftServer server) {
        takeBands(server, r -> true);
    }

    /** Robbers by the road from one city to another, hiding at a place. */
    public static Roamer forTestsBand(MinecraftServer server, UUID from, UUID to, double x, double z) {
        Work w = new Work(server);
        Roamer r = band(server, w.city(from).orElseThrow(), w.city(to).orElseThrow(), x, z, w.now).orElseThrow();
        w.out.put(r.id(), r);
        w.keep();
        PUT.get().add(r.id());
        return r;
    }

    /** The Test menu: a patrol of the nearest city that has the troops, before a player. */
    public static Optional<Roamer> forTestsPatrolNear(ServerPlayer p) {
        String dim = p.level().dimension().location().toString();
        long day = WorldClock.day(p.server);
        return RivalCityData.get(p.server).all().stream().filter(c -> c.dim().equals(dim) && stands(p.server, c) && c.guards(day) > dev.primordia.core.civ.roam.PatrolRules.STAGE.full())
                .min(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).map(c -> {
                    Roamer r = forTestsPatrol(p.server, c.id()).at(p.getX() + p.getLookAngle().x * 8, p.getZ() + p.getLookAngle().z * 8);
                    FROM.get().remove(r.id());
                    forTestsPut(p.server, r);
                    return r;
                });
    }

    /** A city's patrol sets out by its gate now, whatever the limits say. */
    public static Roamer forTestsPatrol(MinecraftServer server, UUID city) {
        Work w = new Work(server);
        Roamer r = TownPatrols.send(w, w.city(city).orElseThrow());
        w.keep();
        return r;
    }

    /** Deserters of a city hide at a place by the road between it and another. */
    public static Roamer forTestsDeserters(MinecraftServer server, UUID city, UUID to, int n, double x, double z) {
        RivalCity c = RivalCityData.get(server).get(city).orElseThrow(), other = RivalCityData.get(server).get(to).orElseThrow();
        Roamer r = deserters(server, c, other, c.name(), Deserters.band(troops(server, c, Math.max(RoamRules.LEAST, n)).stacks(), n, server.overworld().getRandom()::nextInt), x, z, WorldClock.now(server));
        forTestsPut(server, r);
        return r;
    }

    /** The party a creature belongs to, on the road or on its way into a city. */
    public static Optional<UUID> forTestsSeen(CreatureEntity c) {
        return java.util.stream.Stream.concat(SHOWN.get().entrySet().stream(), ENTERING.get().entrySet().stream()).filter(e -> e.getValue().all().contains(c)).map(Map.Entry::getKey).findFirst();
    }

    /** Shows one party where it is, without a step of it. */
    public static void forTestsShow(MinecraftServer server, UUID id) {
        show(server, get(server, id).orElseThrow(), WorldClock.now(server));
    }

    /** One party is home and on the road no more. */
    public static void forTestsHome(MinecraftServer server, UUID id) {
        Roamer r = get(server, id).orElseThrow();
        change(server, k -> k.withOut(k.out().stream().filter(o -> !o.id().equals(id)).toList()));
        enter(server, id, Clans.home(server, r.city()).orElse(null));
    }

    /** Changes one party as a test wants it. */
    public static void forTestsPut(MinecraftServer server, Roamer r) {
        putAway(r.id());
        PUT.get().add(r.id());
        change(server, k -> k.withOut(java.util.stream.Stream.concat(k.out().stream().filter(o -> !o.id().equals(r.id())), java.util.stream.Stream.of(r)).toList()));
    }

    /** Puts one party somewhere, and it comes into the world there as any other would. */
    public static void forTestsPutUnseen(MinecraftServer server, Roamer r) {
        forTestsPut(server, r);
        PUT.get().remove(r.id());
    }

    /** Nobody is on the roads any more, and nothing is remembered of them. */
    public static int forTestsClear(MinecraftServer server) {
        int n = all(server).size();
        for (UUID id : showing()) putAway(id);
        change(server, k -> Kept.NONE);
        return n;
    }

    /**
     * The Test menu: the lord of the city nearest a player sets out a few steps before them, or robbers hide there by that city's road.
     * Empty where no city is near enough to have either.
     */
    public static Optional<Roamer> forTestsNear(ServerPlayer p, boolean lord) {
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        RivalCity c = RivalCityData.get(server).all().stream().filter(x -> x.dim().equals(dim) && stands(server, x) && !neighbours(server, x).isEmpty() && x.distanceTo(p.getBlockX(), p.getBlockZ()) <= RivalCityData.get(server).rings().wide(RoamRules.REACH))
                .min(Comparator.comparingDouble(x -> x.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
        if (c == null) return Optional.empty();
        double x = p.getX() + p.getLookAngle().x * 8, z = p.getZ() + p.getLookAngle().z * 8;
        if (lord) return Optional.of(forTestsLord(server, c.id(), x, z));
        return band(server, c, neighbours(server, c).get(0), x, z, WorldClock.now(server)).map(r -> {
            forTestsPut(server, r);
            return r;
        });
    }

    /** The Test menu: ten troops of the city nearest a player have run and hide a few steps before them. */
    public static Optional<Roamer> forTestsDesertersNear(ServerPlayer p) {
        return forTestsNear(p, false).map(r -> {
            takeBands(p.server, o -> o.id().equals(r.id()));
            return forTestsDeserters(p.server, r.city(), r.purpose().target(), 10, r.x(), r.z());
        });
    }

    /** The Test menu: a caravan of the city nearest a player sets out a few steps before them, with the goods its city has most of. */
    public static Optional<Roamer> forTestsCaravanNear(ServerPlayer p) {
        MinecraftServer server = p.server;
        RivalCity c = RivalCityData.get(server).all().stream().filter(x -> Caravans.owns(server, x) && x.dim().equals(p.level().dimension().location().toString()) && x.distanceTo(p.getBlockX(), p.getBlockZ()) <= RivalCityData.get(server).rings().wide(RoamRules.REACH))
                .min(Comparator.comparingDouble(x -> x.distanceTo(p.getBlockX(), p.getBlockZ()))).orElse(null);
        if (c == null) return Optional.empty();
        Work w = new Work(server);
        Roamer r = caravan(w, c);
        Caravans.buy(server, r, c);
        RivalCity to = Caravans.next(server, r, c, c.id(), w.gap).orElse(null);
        if (to == null) return Optional.empty();
        return Optional.of(forTestsCaravan(server, c.id(), to.id(), p.getX() + p.getLookAngle().x * 12, p.getZ() + p.getLookAngle().z * 12, Caravans.trade(server, r.id()).crates()));
    }

    /** The Test menu: everything the lord nearest a player could do now, each with what it is worth, the best first. */
    public static Optional<String> forTestsScores(ServerPlayer p) {
        Work w = new Work(p.server);
        Roamer r = w.out.values().stream().filter(Roamer::lord).min(Comparator.comparingDouble(o -> o.from(p.getX(), p.getZ()))).orElse(null);
        RivalCity home = r == null ? null : w.city(r.city()).orElse(null);
        if (home == null) return Optional.empty();
        StringBuilder out = new StringBuilder(who(p.server, r).getString()).append(", ").append(doing(p.server, r).getString()).append(" (x").append(RoamRules.KEEPS).append(" for that):");
        wants(w, r, home).stream().sorted(Comparator.comparingDouble(Want::worth).reversed()).forEach(want -> out.append(String.format(java.util.Locale.ROOT, " %s %s %.2f;",
                want.goal().name().toLowerCase(java.util.Locale.ROOT), w.city(want.target()).map(RivalCity::name).or(() -> LordRaids.tribe(p.server, want.target()).map(dev.primordia.core.tribe.RivalTribe::name)).orElse(Optional.ofNullable(w.out.get(want.target())).filter(Roamer::lord).map(o -> who(p.server, o).getString()).orElse("robbers")), want.worth())));
        return Optional.of(out.toString());
    }

    /** The farthest anyone at a city's gate is from its middle. */
    public static int forTestsOut(RivalCity c) {
        return out(c);
    }

    /** What a city's lord weighs now, as its goal and whom or what it is about. */
    public static List<Purpose> forTestsWants(MinecraftServer server, UUID city) {
        Work w = new Work(server);
        Roamer r = w.out.values().stream().filter(x -> x.kind() == Roamer.Kind.LORD && x.city().equals(city)).findFirst().orElseThrow();
        return wants(w, r, w.city(city).orElseThrow()).stream().map(x -> new Purpose(x.goal(), x.target(), x.x(), x.z(), w.now)).toList();
    }

    /** The Test menu: a city's lord sets out 40 blocks from a tribe to raid it. */
    public static Roamer forTestsRaider(MinecraftServer server, UUID city, dev.primordia.core.tribe.RivalTribe tribe) {
        double x = tribe.camp().x() + 0.5, z = tribe.camp().z() + 0.5;
        Roamer r = forTestsLord(server, city, x + 40, z).with(new Purpose(Goal.RAID, tribe.id(), x, z, WorldClock.now(server)));
        forTestsPut(server, r);
        return r;
    }

    public static List<Trouble> forTestsTrouble(MinecraftServer server) {
        return Data.get(server).get().trouble();
    }

    /** A lord who is at home sets out again, as after their rest. */
    public static Roamer forTestsAgain(MinecraftServer server, UUID city) {
        Work w = new Work(server);
        RivalCity c = w.city(city).orElseThrow();
        Roamer r = again(w, c, c.x() + out(c) + 4, c.z());
        w.out.put(r.id(), r);
        w.keep();
        return r;
    }

    public static void forTestsTick(MinecraftServer server) {
        step(server);
    }

    /** Takes the parties of some cities off the roads, as a test leaves. */
    public static void forTestsForget(MinecraftServer server, Set<UUID> cities) {
        TownPatrols.forget(cities);
        Targets.forget();
        for (Roamer r : all(server)) if (cities.contains(r.city())) putAway(r.id());
        change(server, k -> new Kept(k.out().stream().filter(r -> !cities.contains(r.city())).toList(), k.rested(), k.trouble().stream().filter(t -> !cities.contains(t.a()) && !cities.contains(t.b())).toList(), k.walked(), k.day(), k.home().stream().filter(r -> !cities.contains(r.city())).toList()));
    }

    /**
     * Reads what is kept with one party, one stack of the first party and one report more, none of which can be read. Returns how many
     * parties, stacks of the first and reports come back, then how many there were.
     */
    public static int[] forTestsTorn(MinecraftServer server) {
        Kept k = Data.get(server).get();
        CompoundTag t = (CompoundTag) Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, k).getOrThrow();
        CompoundTag odd = new CompoundTag();
        odd.putString("Kind", "LORD");
        t.getList("Out", 10).add(odd.copy());
        t.getList("Out", 10).getCompound(0).getList("Stacks", 10).add(odd.copy());
        t.getList("Trouble", 10).add(odd.copy());
        Kept read = Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).getOrThrow();
        return new int[]{read.out().size(), read.out().get(0).roster().stacks().size(), read.trouble().size(), k.out().size(), k.out().get(0).roster().stacks().size(), k.trouble().size()};
    }

    /** Whether everything kept reads back as it was written. */
    public static boolean forTestsReadsBack(MinecraftServer server) {
        Kept k = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, k).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(k::equals).isPresent();
    }

    /** Has every party think again at once, as at a look. */
    public static void forTestsLook(MinecraftServer server) {
        Work w = new Work(server);
        for (Roamer r : List.copyOf(w.out.values())) {
            if (!w.out.containsKey(r.id())) continue;
            Roamer next = next(w, r, true);
            if (next == null) w.out.remove(r.id());
            else w.out.put(r.id(), next);
        }
        meet(w);
        LordSieges.step(w, true);
        LordArmies.step(w, true);
        w.keep();
    }

    public static Set<UUID> forTestsShown() {
        return Set.copyOf(SHOWN.get().keySet());
    }

    // ---- met by a player (LordMeetings) -------------------------------------------------------------------------------

    private static final ServerScoped<Map<UUID, Long>> MET = ServerScoped.of(HashMap::new); // memory-only: until when a lord stands still for a player who speaks to them or fights them; a restart lets them go

    /** A lord's party stands where it is until {@code until}, for a player who speaks to it or fights it; 0 lets it go. */
    public static void hold(UUID id, long until) {
        if (until <= 0) MET.get().remove(id);
        else MET.get().put(id, until);
    }

    /** The lords who stand with a lord in a fight a player brings: those of the same ruler within twice {@link RoamRules#CATCH}, where a friend counts for half or more. */
    public static List<Roamer> beside(MinecraftServer server, Roamer r) {
        long now = WorldClock.now(server);
        List<UUID> realm = realm(server, r.city());
        return all(server).stream().filter(o -> o.lord() && !o.id().equals(r.id()) && o.dim().equals(r.dim()) && !o.inside(now) && ours(server, realm, o) && o.from(r.x(), r.z()) <= 2 * RoamRules.CATCH).toList();
    }

    private static boolean met(UUID id, long now) {
        Long until = MET.get().get(id);
        if (until != null && until <= now) MET.get().remove(id);
        return until != null && until > now;
    }

    private static void one(MinecraftServer server, UUID id, UnaryOperator<Roamer> how) {
        change(server, k -> k.withOut(k.out().stream().map(r -> r.id().equals(id) ? how.apply(r) : r).toList()));
    }

    /** One of a party's troops fell to a player's: lost for good, or hurt for a while. */
    public static void fell(MinecraftServer server, UUID id, UUID squad, boolean killed) {
        long today = WorldClock.day(server);
        one(server, id, r -> r.with(r.roster().fell(squad, killed, today, today + RivalArmies.HEALED)));
    }

    /** Up to {@code n} of a squad's hurt are captives of whoever beat the party. */
    public static void captured(MinecraftServer server, UUID id, UUID squad, int n) {
        one(server, id, r -> r.with(r.roster().captured(squad, n, WorldClock.day(server))));
    }

    /**
     * A player's army beat a lord's party that was {@code had} strong. Its leader may have gone down, and one who goes down may die (docs/leaders.md).
     * A party that is broken, or whose leader went down, is off the roads; any other makes for home.
     */
    public static Leaders.Fate beaten(MinecraftServer server, UUID id, int had, Component by) {
        return beaten(server, id, had, by, null);
    }

    /** The same, and with {@code down} not null their leader fought in person and was seen to go down, or not to: then that is not left to chance. */
    public static Leaders.Fate beaten(MinecraftServer server, UUID id, int had, Component by, @javax.annotation.Nullable Boolean down) {
        Roamer r = get(server, id).filter(Roamer::lord).orElse(null);
        if (r == null) return Leaders.Fate.UNHURT;
        MET.get().remove(id);
        var luck = server.overworld().getRandom();
        int left = r.roster().size();
        boolean broken = left < RoamRules.BROKEN;
        Leaders.Fate fate = down == null ? Leaders.fought(server, r, true, had, left, broken, by, luck::nextDouble) : down ? Leaders.wentDown(server, r, true, by, luck::nextDouble) : Leaders.Fate.UNHURT;
        if (broken || fate != Leaders.Fate.UNHURT) change(server, k -> {
            Map<UUID, Long> rested = new HashMap<>(k.rested());
            rested.put(r.city(), k.day());
            // What is left of it is home, without what it carried.
            List<Roamer> home = new ArrayList<>(k.home().stream().filter(x -> !x.city().equals(r.city())).toList());
            home.add(r.with(Pack.NONE));
            return new Kept(k.out().stream().filter(x -> !x.id().equals(id)).toList(), rested, k.trouble(), k.walked(), k.day(), home);
        });
        else sentHome(server, id);
        return fate;
    }

    /**
     * Whom a party is a danger to now, for whoever beats it ({@link Thanks}): robbers with nothing yet, to the caravans and carts near them that no
     * lord guards and that they would dare to stop; a lord, to the tribe or city they came to raid or besiege, once they are near it.
     */
    public static List<Thanks.Saved> threatens(MinecraftServer server, Roamer r) {
        if (r.lord()) return comesFor(server, r).stream().toList();
        List<Thanks.Saved> out = new ArrayList<>();
        if (r.band() && r.loot().isEmpty()) {
            Work w = new Work(server);
            double own = strength(server, r);
            for (RivalRoads.Out o : java.util.stream.Stream.concat(w.roads.stream(), w.wagons.stream()).toList()) {
                RivalCity c = o.kind() == RoadParties.Kind.TRADE && o.at() != null ? w.city(o.from()).orElse(null) : null;
                if (c == null || !c.dim().equals(r.dim()) || r.from(o.at().x(), o.at().z()) > Thanks.ROAD) continue;
                Roamer cart = cart(w, o).orElse(null);
                if (cart != null && (cart.caravan() && Caravans.trade(server, cart.id()).owner().isPresent() || !UnseenFight.dares(own, strength(server, cart)))) continue; // a player's own is no city's
                if (w.out.values().stream().anyMatch(l -> l.lord() && !l.inside(w.now) && l.dim().equals(r.dim()) && l.from(o.at().x(), o.at().z()) <= RoamRules.GUARDED)) continue;
                boolean wagon = cart != null && cart.cart() && cart.loot().isPresent();
                out.add(new Thanks.Saved(wagon ? Thanks.Kind.CART : Thanks.Kind.CARAVAN, c.id(), wagon ? cart.loot().get().from() : c.id()));
            }
        }
        return out.stream().distinct().toList();
    }

    /** The tribe or city a lord came to raid or besiege, if they are near it. */
    private static Optional<Thanks.Saved> comesFor(MinecraftServer server, Roamer r) {
        Purpose p = r.purpose().goal() == Goal.HUNT || r.purpose().goal() == Goal.FLEE ? PLANS.get().getOrDefault(r.id(), r.purpose()) : r.purpose();
        if (p.goal() != Goal.RAID && p.goal() != Goal.BESIEGE || r.from(p.x(), p.z()) > Thanks.PLACE) return Optional.empty();
        if (LordRaids.tribe(server, p.target()).isPresent())
            return Villages.city(server, p.target()).filter(c -> Villages.mends(server, p.target()) == 0).map(c -> new Thanks.Saved(Thanks.Kind.TRIBE, c.id(), p.target()));
        return RivalCityData.get(server).get(p.target()).filter(c -> !c.castle()).map(c -> new Thanks.Saved(Thanks.Kind.CITY, c.id(), c.id()));
    }

    /** Whether nobody else is about to do the same to it: a tribe or a city is only saved once the last of them is gone. */
    public static boolean safe(MinecraftServer server, Thanks.Saved s) {
        return s.kind() != Thanks.Kind.TRIBE && s.kind() != Thanks.Kind.CITY
                || Villages.mends(server, s.place()) == 0 && all(server).stream().filter(Roamer::lord).noneMatch(r -> comesFor(server, r).filter(s::equals).isPresent());
    }

    /** Robbers a player's army beat, or who gave themselves up, are gone, and nobody looks for them any more. */
    public static void scattered(MinecraftServer server, UUID id) {
        MET.get().remove(id);
        get(server, id).filter(Roamer::band).ifPresent(r -> Safety.beaten(server, r.dim(), r.x(), r.z()));
        change(server, k -> new Kept(k.out().stream().filter(x -> !x.id().equals(id) || !x.band()).toList(), k.rested(), k.trouble().stream().filter(t -> t.band().filter(id::equals).isEmpty()).toList(), k.walked(), k.day(), k.home()));
    }

    /** Whoever beat a party has what it carried: its money and those it held, and its goods too if they can take them. It has them no more. */
    public static Pack plundered(MinecraftServer server, UUID id, boolean goods) {
        Pack had = get(server, id).map(Roamer::pack).orElse(Pack.NONE);
        Map<String, Integer> crates = goods ? had.crates() : Map.of();
        if (had.money() == 0 && crates.isEmpty() && had.captives().size() == 0) return Pack.NONE;
        one(server, id, r -> r.with(new Pack(0, goods ? Map.of() : r.pack().crates(), Roster.NONE, r.pack().stops())));
        return new Pack(had.money(), crates, had.captives(), Map.of());
    }

    /** Whether a spot is under ground, as a travelling party sees it ({@link ArmyWalk#under}). */
    public static boolean underGround(ServerLevel level, BlockPos feet) {
        return ArmyWalk.under(level, feet);
    }

    /** A lord's party turns for home and stays on that road: it has been out long enough, as far as it knows. */
    public static void sentHome(MinecraftServer server, UUID id) {
        MET.get().remove(id);
        long now = WorldClock.now(server), day = WorldClock.day(server);
        one(server, id, r -> {
            RivalCity home = Clans.home(server, r.city()).orElse(null);
            if (home == null) return r;
            double[] door = gate(home, r.x(), r.z());
            return r.with(new Purpose(Goal.HOME, home.id(), door[0], door[1], now)).withSetOut(day - RoamRules.TOUR - 100);
        });
    }
}

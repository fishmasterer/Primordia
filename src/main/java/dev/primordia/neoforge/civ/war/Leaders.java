package dev.primordia.neoforge.civ.war;

import dev.primordia.core.util.Ids;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.clan.Clan;
import dev.primordia.core.civ.clan.Standing;
import dev.primordia.core.civ.clan.VoteRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.civ.roam.LeaderRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.species.GivenNames;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * The leader of each rival city (docs/leaders.md), kept in {@code primordia_leaders}: who they are, that they can fall in a battle
 * nobody sees, and who follows them. A city's first leader is made when somebody first asks for them, with the name and look its
 * id gave before there were leaders, so old worlds need nothing.
 */
public final class Leaders {
    private Leaders() {}

    /**
     * @param clans     the families that have no city ({@link Clans}): their heads are among the others, under the family's id
     * @param standings the renown and sway of each family that has won or spent any, by what its lord goes by
     * @param votes     the places taken in war that are still to be voted on
     */
    public record Kept(List<Leader> all, List<Clan> clans, Map<UUID, Standing> standings, List<VoteRules.Vote> votes) {
        static final Kept NONE = new Kept(List.of(), List.of(), Map.of(), List.of());

        public Kept {
            all = List.copyOf(all);
            clans = List.copyOf(clans);
            standings = Map.copyOf(standings);
            votes = List.copyOf(votes);
        }

        Kept voting(List<VoteRules.Vote> on) {
            return new Kept(all, clans, standings, on);
        }

        Kept with(Map<UUID, Standing> more) {
            Map<UUID, Standing> next = new java.util.HashMap<>(standings);
            next.putAll(more);
            return new Kept(all, clans, next, votes);
        }

        Kept with(Leader l) {
            List<Leader> next = new ArrayList<>(all);
            next.removeIf(o -> o.city().equals(l.city()));
            next.add(l);
            return new Kept(next, clans, standings, votes);
        }

        Kept with(Clan c) {
            List<Clan> next = new ArrayList<>(clans);
            next.removeIf(o -> o.id().equals(c.id()));
            next.add(c);
            return new Kept(all, next, standings, votes);
        }

        Kept without(UUID clan) {
            return new Kept(all, clans.stream().filter(c -> !c.id().equals(clan)).toList(), standings, votes);
        }

        /** Who went by one id goes by another, in the place of whoever did. */
        Kept renamed(UUID was, UUID now) {
            Map<UUID, Standing> next = new java.util.HashMap<>(standings);
            Standing its = next.remove(was);
            if (its == null) next.remove(now);
            else next.put(now, its);
            return new Kept(all.stream().filter(l -> !l.city().equals(now)).map(l -> l.city().equals(was) ? l.leading(now) : l).toList(), clans, next, votes.stream().map(v -> v.renamed(was, now)).toList());
        }

        Kept unled(UUID id) {
            Map<UUID, Standing> next = new java.util.HashMap<>(standings);
            next.remove(id);
            return new Kept(all.stream().filter(l -> !l.city().equals(id)).toList(), clans, next, votes);
        }
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_leaders";
        private static final Codec<RivalTrait> TRAIT = Codec.STRING.xmap(s -> java.util.Arrays.stream(RivalTrait.values()).filter(t -> t.name().equalsIgnoreCase(s)).findFirst().orElse(RivalTrait.BUILDER), Enum::name);
        private static final Codec<Leader> LEADER = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Leader::id),
                WorldCodecs.UUID.fieldOf("City").forGetter(Leader::city),
                Codec.STRING.fieldOf("Name").forGetter(Leader::name),
                Codec.LONG.fieldOf("LookSeed").forGetter(Leader::lookSeed),
                WorldCodecs.field(Codec.LONG, "ParentSeed", 0L).forGetter(Leader::parentSeed),
                WorldCodecs.field(TRAIT, "Trait", RivalTrait.BUILDER).forGetter(Leader::trait),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Leader::since),
                WorldCodecs.field(Codec.BOOL, "Hiding", false).forGetter(Leader::hiding)
        ).apply(i, Leader::new));
        private static final Codec<Clan> CLAN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Clan::id),
                WorldCodecs.UUID.fieldOf("Side").forGetter(Clan::side),
                WorldCodecs.optional(WorldCodecs.UUID, "Lost").forGetter(Clan::lost),
                WorldCodecs.field(Codec.INT, "Level", 1).forGetter(Clan::level),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(Clan::since)
        ).apply(i, Clan::new));
        private static final Codec<Standing> STANDING = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.DOUBLE, "Renown", 0.0).forGetter(Standing::renown),
                WorldCodecs.field(Codec.DOUBLE, "Sway", 0.0).forGetter(Standing::sway)
        ).apply(i, Standing::new));
        private static final Codec<VoteRules.Vote> VOTE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID_TEXT.fieldOf("Place").forGetter(VoteRules.Vote::place),
                WorldCodecs.UUID_TEXT.fieldOf("Side").forGetter(VoteRules.Vote::side),
                WorldCodecs.UUID_TEXT.fieldOf("Took").forGetter(VoteRules.Vote::took),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(VoteRules.Vote::day)
        ).apply(i, VoteRules.Vote::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(LEADER, () -> SaveBackups.unreadable(NAME)), "Leaders", List.<Leader>of()).forGetter(Kept::all),
                WorldCodecs.field(WorldCodecs.list(CLAN, () -> SaveBackups.unreadable(NAME)), "Clans", List.<Clan>of()).forGetter(Kept::clans),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, STANDING), "Standings", Map.<UUID, Standing>of()).forGetter(Kept::standings),
                WorldCodecs.field(VOTE.listOf(), "Votes", List.<VoteRules.Vote>of()).forGetter(Kept::votes)
        ).apply(i, Kept::new));
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.LEADERS, CODEC, () -> Kept.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** Who goes by which id, worked out anew whenever what is kept has changed: this is asked thousands of times a second. */
        private Kept indexed;
        private Map<UUID, Leader> leaders = Map.of();
        private Map<UUID, Clan> clans = Map.of();

        private void index() {
            Kept now = get();
            if (indexed == now) return;
            Map<UUID, Leader> byCity = new java.util.HashMap<>();
            for (Leader l : now.all()) byCity.putIfAbsent(l.city(), l);
            Map<UUID, Clan> byId = new java.util.HashMap<>();
            for (Clan c : now.clans()) byId.putIfAbsent(c.id(), c);
            leaders = byCity;
            clans = byId;
            indexed = now;
        }

        Optional<Leader> leader(UUID city) {
            index();
            return Optional.ofNullable(leaders.get(city));
        }

        Optional<Clan> clan(UUID id) {
            index();
            return Optional.ofNullable(clans.get(id));
        }
    }

    /** What became of a leader in a fight. */
    public enum Fate { UNHURT, DOWN, FELL }

    /** Whether leaders can fall in battle in this world. */
    public static boolean canFall() {
        return PrimordiaConfig.get(PrimordiaConfig.LEADERS_FALL);
    }

    /** A city's leader. Its first is made here, as its id always named them. Nobody, for a city that is not there. */
    public static Optional<Leader> of(MinecraftServer server, UUID city) {
        Optional<Leader> kept = Data.get(server).leader(city);
        if (kept.isPresent()) return kept;
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        if (c == null) return Optional.empty();
        long seed = LeaderRules.firstSeed(city);
        Leader first = new Leader(UUID.nameUUIDFromBytes(("leader:" + city).getBytes(java.nio.charset.StandardCharsets.UTF_8)), city, GivenNames.pick(sounds(server, c), seed, List.of()), seed, 0, c.trait(), 0, false);
        put(server, first);
        return Optional.of(first);
    }

    public static String name(MinecraftServer server, UUID city) {
        return of(server, city).map(Leader::name).orElse("?");
    }

    /** Whether a city's leader is in hiding, so that it has nobody to send out. */
    public static boolean hiding(MinecraftServer server, UUID city) {
        return Data.get(server).leader(city).filter(Leader::hiding).isPresent();
    }

    private static String sounds(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> s.name()).orElse(c.name());
    }

    /** Whether whoever goes by this id is nobody's captive and not in hiding. */
    static boolean free(MinecraftServer server, UUID id) {
        return !hiding(server, id) && !LordCaptives.captive(server, id);
    }

    /** Somebody new leads a city whose lord has left it: nobody's kin, with a temperament of their own. */
    static void stranger(MinecraftServer server, RivalCity c) {
        var luck = server.overworld().getRandom();
        long seed = luck.nextLong();
        List<RivalTrait> all = java.util.Arrays.stream(RivalTrait.values()).filter(t -> t != RivalTrait.HERMIT).toList();
        put(server, new Leader(Ids.next(), c.id(), GivenNames.pick(sounds(server, c), seed, List.of()), seed == 0 ? 1 : seed, 0, all.get(luck.nextInt(all.size())), WorldClock.day(server), false));
    }

    private static void put(MinecraftServer server, Leader l) {
        Data.get(server).update(k -> k.with(l));
    }

    /** A leader is somebody's captive, or free again: held, their city has nobody to send out, as while they hide ({@link LordCaptives}). */
    static void held(MinecraftServer server, UUID city, boolean now) {
        of(server, city).filter(l -> l.hiding() != now).ifPresent(l -> put(server, l.hiding(now)));
    }

    /** Each dawn a leader in hiding may be back. Not one who is held. */
    public static void newDay(MinecraftServer server) {
        if (SharedTestWorld.is(server)) return;
        WonOver.newDay(server);
        for (Leader l : Data.get(server).get().all())
            if (l.hiding() && !LordCaptives.captive(server, l.city()) && server.overworld().getRandom().nextDouble() < LeaderRules.BACK) put(server, l.hiding(false));
    }

    /**
     * A lord's party has been in a fight nobody saw. They may have gone down in it, and one who goes down may die: then an heir
     * leads the city from now, and the towns that know it hear. One who went down and lost goes into hiding.
     *
     * @param had    how many the party was, and {@code left} how many it is now
     * @param broken too few are left for it to go on
     * @param by     who beat or fought them, for the telling
     * @param luck   numbers from 0 to 1
     */
    public static Fate fought(MinecraftServer server, Roamer lord, boolean lost, int had, int left, boolean broken, net.minecraft.network.chat.Component by, DoubleSupplier luck) {
        Leader l = lord.lord() && !Roamers.leaderless(server, lord) ? of(server, lord.city()).orElse(null) : null;
        RivalCity c = l == null ? null : Clans.home(server, lord.city()).orElse(null);
        if (c == null || !LeaderRules.down(had, left, broken && lost, luck.getAsDouble())) return Fate.UNHURT;
        return went(server, c, l, lost, by, luck);
    }

    /**
     * A lord or ruler went down where somebody saw it: on a battlefield, among their own troops (docs/leaders.md, "On the field"). What
     * becomes of them is as after any fight: they may die of it, and one who lives and lost goes into hiding.
     */
    public static Fate wentDown(MinecraftServer server, Roamer lord, boolean lost, net.minecraft.network.chat.Component by, DoubleSupplier luck) {
        Leader l = lord.lord() && !Roamers.leaderless(server, lord) ? of(server, lord.city()).orElse(null) : null;
        RivalCity c = l == null ? null : Clans.home(server, lord.city()).orElse(null);
        return c == null ? Fate.UNHURT : went(server, c, l, lost, by, luck);
    }

    private static Fate went(MinecraftServer server, RivalCity c, Leader l, boolean lost, net.minecraft.network.chat.Component by, DoubleSupplier luck) {
        if (canFall() && luck.getAsDouble() < LeaderRules.dies(Clans.of(server, c.id()).map(Clan::level).orElse(c.level()))) {
            fall(server, c, l, by, luck);
            return Fate.FELL;
        }
        if (lost) put(server, l.hiding(true));
        return Fate.DOWN;
    }

    /** A player has struck down a city's leader on the road. */
    static void struckDown(MinecraftServer server, UUID city, net.minecraft.network.chat.Component by) {
        RivalCity c = Clans.home(server, city).orElse(null);
        Leader l = c == null ? null : of(server, city).orElse(null);
        if (l != null) fall(server, c, l, by, server.overworld().getRandom()::nextDouble);
    }

    /** A leader is dead. Whoever follows leads at once, from home, while the party of the dead one goes back without a leader; towns keep most of what they thought of the city, and an heir who isn't kin brings their own temperament. */
    private static void fall(MinecraftServer server, RivalCity c, Leader fallen, net.minecraft.network.chat.Component by, DoubleSupplier luck) {
        if (Clans.of(server, c.id()).isPresent()) { // nobody follows them where there is nothing to have
            Roamers.leaderFalls(server, c.id());
            for (var t : RivalActs.townsKnowing(server, c.id())) RivalActs.tell(server, t, Notify.text("civ.clan.ends", fallen.name(), Civilizations.label(server, c), by).withStyle(ChatFormatting.GOLD));
            Clans.ends(server, c.id());
            return;
        }
        long seed = server.overworld().getRandom().nextLong();
        Leader heir = LeaderRules.heir(fallen, Ids.next(), GivenNames.pick(sounds(server, c), seed, List.of(fallen.name())), seed, WorldClock.day(server), luck.getAsDouble(), luck.getAsDouble());
        boolean ruler = Civilizations.isSeat(server, c.id()) && Civilizations.of(server, c.id()).filter(x -> x.cities().size() > 1).isPresent();
        String of = ruler ? Civilizations.label(server, c) : c.name();
        Roamers.leaderFalls(server, c.id()); // while the party is still theirs
        put(server, heir);
        dev.primordia.neoforge.civ.rival.RivalCityWorld.titleChief(server, c.id()); // a ruler by the bell has the heir's look from now
        if (heir.trait() != c.trait()) RivalCityData.get(server).put(c.withTrait(heir.trait()));
        if (ruler) Civilizations.of(server, c.id()).ifPresent(v -> Clans.crownless(server, v));
        for (var t : RivalActs.townsKnowing(server, c.id())) {
            int was = RivalCities.relation(server, c, t);
            if (Civilizations.isSeat(server, c.id())) RivalCities.addRelation(server, c.id(), t.id(), LeaderRules.carried(was) - was, "heir"); // a governor doesn't speak for the nation
            RivalActs.tell(server, t, Notify.text(ruler ? "civ.leader.ruler_fell" : "civ.leader.fell", fallen.name(), of, by).withStyle(ChatFormatting.GOLD));
            RivalActs.tell(server, t, Notify.text(heir.family() ? "civ.leader.heir_family" : "civ.leader.heir", heir.name(), fallen.name()).withStyle(ChatFormatting.GOLD));
        }
    }

    /**
     * A leader has left their side for good and follows a town ({@link WonOver}). As when one falls, somebody else leads their city
     * from now and their party is no more, but nobody is dead: there is no hiding, and the family of one without a city ends.
     *
     * @param c the city they rode from, seen under their id ({@link Clans#home})
     */
    static void leaves(MinecraftServer server, RivalCity c, Leader gone, String to) {
        var luck = server.overworld().getRandom();
        if (Clans.of(server, c.id()).isPresent()) {
            for (var t : RivalActs.townsKnowing(server, c.id())) RivalActs.tell(server, t, Notify.text("civ.won_over.left", gone.name(), Civilizations.label(server, c), to).withStyle(ChatFormatting.GOLD));
            Clans.ends(server, c.id());
            return;
        }
        long seed = luck.nextLong();
        Leader heir = LeaderRules.heir(gone, Ids.next(), GivenNames.pick(sounds(server, c), seed, List.of(gone.name())), seed, Math.max(1, WorldClock.day(server)), luck.nextDouble(), luck.nextDouble()); // never 0, which is a city's first
        Roamers.gone(server, c.id());
        put(server, heir);
        dev.primordia.neoforge.civ.rival.RivalCityWorld.titleChief(server, c.id());
        if (heir.trait() != c.trait()) RivalCityData.get(server).put(c.withTrait(heir.trait()));
        for (var t : RivalActs.townsKnowing(server, c.id())) {
            RivalActs.tell(server, t, Notify.text("civ.won_over.left", gone.name(), c.name(), to).withStyle(ChatFormatting.GOLD));
            RivalActs.tell(server, t, Notify.text(heir.family() ? "civ.leader.heir_family" : "civ.leader.heir", heir.name(), gone.name()).withStyle(ChatFormatting.GOLD));
        }
    }

    /** Everybody who leads anything. */
    static List<Leader> all(MinecraftServer server) {
        return List.copyOf(Data.get(server).get().all());
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** The Test menu: a city's leader falls now, whatever the setting, and who follows is returned. */
    public static Optional<Leader> forTestsFall(MinecraftServer server, UUID city) {
        RivalCity c = Clans.home(server, city).orElse(null);
        Leader l = c == null ? null : of(server, city).orElse(null);
        if (l == null) return Optional.empty();
        var luck = server.overworld().getRandom();
        fall(server, c, l, net.minecraft.network.chat.Component.literal("robbers"), luck::nextDouble);
        return of(server, city);
    }

    public static void forTestsForget(MinecraftServer server, java.util.Set<UUID> cities) {
        Data.get(server).update(k -> new Kept(k.all().stream().filter(l -> !cities.contains(l.city())).toList(), k.clans(), k.standings().entrySet().stream().filter(e -> !cities.contains(e.getKey())).collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                k.votes().stream().filter(v -> !cities.contains(v.place())).toList()));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Kept k = Data.get(server).get();
        var nbt = Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, k).result().orElse(null);
        return nbt != null && Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).result().filter(k::equals).isPresent();
    }
}

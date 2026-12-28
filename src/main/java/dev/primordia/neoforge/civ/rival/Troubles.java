package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.CityTroubles.Kind;
import dev.primordia.core.civ.rival.CityTroubles.Trouble;
import dev.primordia.core.civ.rival.Garrisons;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RequestRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.hero.Duties;
import dev.primordia.neoforge.civ.war.Hideouts;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Where;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What is wrong in each rival city, in the world (docs/city-troubles.md, rules in {@link CityTroubles}): found at dawn from robbers'
 * hideouts, garrisons, markets and raided tribes, spoken of by the city's people ({@link CityVoices}), and put right by a player, a
 * hero a player sends, or a lord of the city's own.
 */
public final class Troubles {
    private Troubles() {}

    /** World data {@code primordia_city_troubles}. */
    public static final class Data extends WorldStore<CityTroubles.State> {
        public static final String NAME = "primordia_city_troubles";
        private static final Codec<Trouble> TROUBLE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byName(CityTroubles.Kind.class).fieldOf("Kind").forGetter(Trouble::kind),
                WorldCodecs.field(WorldCodecs.UUID_TEXT, "About", CityTroubles.ITSELF).forGetter(Trouble::about),
                WorldCodecs.field(Codec.STRING, "Item", "").forGetter(Trouble::item),
                WorldCodecs.field(Codec.INT, "Count", 0).forGetter(Trouble::count),
                WorldCodecs.field(Codec.INT, "Days", 0).forGetter(Trouble::days)
        ).apply(i, Trouble::new));
        private static final Codec<CityTroubles.Solved> SOLVED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byName(CityTroubles.Kind.class).fieldOf("Kind").forGetter(CityTroubles.Solved::kind),
                Codec.LONG.fieldOf("Day").forGetter(CityTroubles.Solved::day),
                WorldCodecs.optional(WorldCodecs.UUID_TEXT, "Town").forGetter(CityTroubles.Solved::town),
                WorldCodecs.field(Codec.STRING, "By", "").forGetter(CityTroubles.Solved::by)
        ).apply(i, CityTroubles.Solved::new));
        private static final Codec<CityTroubles.City> CITY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(TROUBLE), "Open", List.<Trouble>of()).forGetter(CityTroubles.City::open),
                WorldCodecs.field(WorldCodecs.list(SOLVED), "Solved", List.<CityTroubles.Solved>of()).forGetter(CityTroubles.City::solved)
        ).apply(i, CityTroubles.City::new));
        static final Codec<CityTroubles.State> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, CITY, () -> SaveBackups.unreadable(NAME)), "Cities", Map.<UUID, CityTroubles.City>of())
                .codec().xmap(CityTroubles.State::new, CityTroubles.State::cities);
        public static final WorldStore.Kind<CityTroubles.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_TROUBLES, CODEC, () -> CityTroubles.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(CityTroubles.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static final String GIVE = "voice:trouble_give", HERO = "voice:trouble_hero";
    /** How near a lord's party stands to a city, or to the hideout, to see to a trouble of its. */
    private static final int NEAR_CITY = 160, NEAR_HIDEOUT = 400;

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static CityTroubles.City of(MinecraftServer server, UUID city) {
        return Data.get(server).get().of(city);
    }

    /** What one of a city's people has to ask of a town, if the two deal with each other. */
    static Optional<Trouble> asked(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        return CityRequests.deals(server, c, t) ? of(server, c.id()).of(r) : Optional.empty();
    }

    /** The same by its kind, for a hero who may go there. */
    public static Optional<Trouble> asked(MinecraftServer server, UUID city, Town t, Kind k) {
        return RivalCityData.get(server).get(city).flatMap(c -> asked(server, c, t, k.who)).filter(x -> x.kind() == k);
    }

    private static CityTroubles.Facts facts(MinecraftServer server, RivalCity c) {
        double fed = Markets.fed(server, c);
        Markets.Short food = Markets.shortOf(server, c);
        // Under siege nobody carts anything in, and who could help is outside: that is the siege's doing, and no trouble of its own.
        boolean shut = Sieges.shut(server, c.id());
        // A town that has just been paid for driving some off isn't asked again at once: the same days as with any trouble goods put right.
        long day = WorldClock.day(server);
        boolean rests = of(server, c.id()).solved().stream().anyMatch(s -> s.kind() == Kind.ROBBERS && day - s.day() < CityTroubles.REST);
        return new CityTroubles.Facts(java.util.stream.Stream.concat(Hideouts.all(server).stream().filter(h -> h.a().equals(c.id()) || h.b().equals(c.id())).map(Hideout::id),
                        Roamers.all(server).stream().filter(r -> r.deserters() && r.city().equals(c.id()) && !rests).map(Roamer::id)).toList(),
                c.roster().size(), shut ? 0 : c.resting(), shut ? 1 : fed, food.item(), food.crates(),
                Villages.of(server, c.id()).stream().filter(r -> Villages.mends(server, r.id()) > VillageRules.HELPED).map(RivalTribe::id).toList());
    }

    // ---- each dawn --------------------------------------------------------------------------------------------------

    static void dawn(MinecraftServer server, UUID city) {
        RivalCity c = RivalCityData.get(server).get(city).filter(x -> x.placed() && !x.castle() && Safety.counts(server, x)).orElse(null);
        if (c == null) return;
        CityTroubles.City was = of(server, city), now = CityTroubles.dawn(was, facts(server, c), WorldClock.day(server));
        put(server, city, now);
        for (Trouble t : now.open()) {
            RealmBench.note("city trouble: " + t.kind().id(), t.days());
            if (was.of(t.kind()).filter(x -> x.about().equals(t.about())).isEmpty())
                RivalActs.holder(server, city).ifPresent(own -> Notify.eventAll(server, RivalCities.members(server, own), "town", "civ.troubles.new." + words(server, t), CityVoices.title(server, c, t.kind().who)));
            else lord(server, c, t).ifPresent(l -> byLord(server, c, t, l));
        }
    }

    private static void put(MinecraftServer server, UUID city, CityTroubles.City c) {
        Data.get(server).update(s -> s.of(city).equals(c) ? s : s.with(city, c));
    }

    /** A lord of the city's own ruler who is there and sees to it this dawn. Robbers take one who would dare to go for their hideout. */
    private static Optional<Roamer> lord(MinecraftServer server, RivalCity c, Trouble t) {
        if (!CityTroubles.lordHelps(t, server.overworld().getRandom().nextDouble())) return Optional.empty();
        List<UUID> realm = Roamers.realm(server, c.id());
        Hideout h = t.kind() == Kind.ROBBERS ? Hideouts.get(server, t.about()).orElse(null) : null;
        if (t.kind() == Kind.ROBBERS && (h == null || Hideouts.busy(h.id()))) return Optional.empty();
        return Roamers.all(server).stream().filter(r -> r.lord() && realm.contains(dev.primordia.neoforge.civ.war.Clans.place(server, r.city())) && r.dim().equals(c.dim()))
                .filter(r -> h == null ? r.from(c.x(), c.z()) <= NEAR_CITY : r.from(h.x(), h.z()) <= NEAR_HIDEOUT && Roamers.dares(server, r, h)).findFirst();
    }

    private static void byLord(MinecraftServer server, RivalCity c, Trouble t, Roamer lord) {
        Component who = Roamers.who(server, lord);
        if (t.kind() == Kind.ROBBERS) {
            Hideout h = Hideouts.get(server, t.about()).orElse(null);
            if (h == null || !Roamers.clears(server, lord, h)) return; // they were driven off
            RealmBench.note("hideouts cleared by lords", 1);
        } else helped(server, c, t);
        over(server, c.id(), t, Optional.empty(), who.getString());
        RealmBench.note("city troubles seen to by lords", t.days());
        for (Town x : RivalActs.townsKnowing(server, c.id())) RivalActs.tell(server, x, Notify.text("civ.troubles.lord." + t.kind().id(), who, c.name()).withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** What the goods do. */
    private static void helped(MinecraftServer server, RivalCity c, Trouble t) {
        switch (t.kind()) {
            case ROBBERS -> { }
            case HUNGER -> Markets.move(server, c, t.item(), (double) t.count() / TradeRoute.CRATE);
            case RAID -> Villages.helped(server, t.about());
            case GUARDS -> RivalCityData.get(server).get(c.id()).ifPresent(x -> RivalCityData.get(server).put(Garrisons.armed(x, CityTroubles.recruits(x.resting()))));
        }
    }

    private static void over(MinecraftServer server, UUID city, Trouble t, Optional<UUID> town, String by) {
        long day = WorldClock.day(server);
        CityTroubles.City c = of(server, city);
        c.of(t.kind()).filter(x -> x.about().equals(t.about())).ifPresent(x -> put(server, city, c.solved(x, day, town, by)));
    }

    /** A town cleared out a hideout: whoever was troubled by it in the cities on that road thanks it. */
    public static void cleared(MinecraftServer server, Hideout h, Town t, String by) {
        for (UUID id : List.of(h.a(), h.b())) RivalCityData.get(server).get(id).ifPresent(c ->
                of(server, id).of(Kind.ROBBERS).filter(x -> x.about().equals(h.id())).ifPresent(x -> done(server, c, t, x, by, true)));
    }

    /** A town beat deserters: whoever was troubled by them in the city whose road they were on thanks it. */
    public static void beaten(MinecraftServer server, Roamer band, Town t, String by) {
        RivalCityData.get(server).get(band.city()).ifPresent(c ->
                of(server, c.id()).of(Kind.ROBBERS).filter(x -> x.about().equals(band.id())).ifPresent(x -> done(server, c, t, x, by, true)));
    }

    /** The deserters a trouble is about, if it is about any and they are still there. */
    private static Optional<Roamer> deserters(MinecraftServer server, Trouble x) {
        return x.kind() == Kind.ROBBERS ? Roamers.get(server, x.about()).filter(Roamer::deserters) : Optional.empty();
    }

    /** The end of the lang line for a trouble. */
    private static String words(MinecraftServer server, Trouble x) {
        return deserters(server, x).isPresent() ? "deserters" : x.kind().id();
    }

    /** A town put it right: the city pays its fund, unless a hero went for it, and it and whoever asked think better of the town. */
    private static void done(MinecraftServer server, RivalCity c, Town t, Trouble x, String by, boolean paid) {
        over(server, c.id(), x, Optional.of(t.id()), t.name());
        boolean deals = CityRequests.deals(server, c, t), held = CityRequests.holds(server, c, t);
        if (!deals) return; // they won't thank an enemy
        TownNames.did(server, t.id(), TownName.Deed.SOLVED_TROUBLE);
        int pay = paid && !held ? pay(server) : 0;
        Money.earnFund(server, t.id(), pay, MoneyRules.MISSION);
        CityVoices.helped(server, c, t, x.kind().who);
        if (held) RivalCities.addLoyalty(server, c.id(), t.id(), RequestRules.LOYALTY, LoyaltySource.REQUEST, false);
        else RivalCities.warm(server, c.id(), t.id(), CityTroubles.STANDING, "you dealt with its trouble");
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.troubles.done." + x.kind().id(), by, c.name());
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, held ? "civ.troubles.thanks_held" : pay > 0 ? "civ.troubles.thanks" : "civ.troubles.thanks_hero",
                CityVoices.title(server, c, x.kind().who), held ? RequestRules.LOYALTY : CityTroubles.STANDING, Money.text(pay));
    }

    private static int pay(MinecraftServer server) {
        return SellBack.difficulty(server).pays(CityMissions.now().whole("pay_voice"));
    }

    // ---- who speaks of it -------------------------------------------------------------------------------------------

    /** How many of what is asked for the player has at hand, with their party beside them. Hands {@code take} of it over, if that isn't 0. */
    private static int carried(ServerPlayer p, Trouble x, int take) {
        java.util.function.Predicate<ItemStack> is = s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(x.item());
        if (take > 0) PartyGoods.spend(p, is, take);
        return PartyGoods.count(p, is);
    }

    private static String about(MinecraftServer server, Trouble x) {
        return switch (x.kind()) {
            case ROBBERS -> Hideouts.get(server, x.about()).map(Hideout::name).orElse("");
            case RAID -> dev.primordia.neoforge.tribe.RivalSavedData.get(server).get(x.about()).map(RivalTribe::name).orElse("");
            default -> "";
        };
    }

    /** What one of a city's people says of their trouble, with what can be done about it. Who hears of a hideout knows where it is. */
    static void page(ServerPlayer p, RivalCity c, Town t, Trouble x, List<Component> notes, List<CityTalkPayload.Action> acts) {
        MinecraftServer server = p.server;
        String about = about(server, x);
        if (x.kind() == Kind.ROBBERS) {
            Hideout h = Hideouts.get(server, x.about()).orElse(null);
            Roamer some = deserters(server, x).orElse(null);
            if (h != null) {
                Hideouts.spot(p, h);
                notes.add(Notify.text("civ.troubles.robbers", c.name(), about, Where.describe(p, h.dim(), (int) h.x(), p.getBlockY(), (int) h.z())));
            } else if (some != null) notes.add(Notify.text("civ.troubles.deserters", some.roster().size(), some.name(), Where.describe(p, some.dim(), (int) some.hx(), p.getBlockY(), (int) some.hz())));
            else return;
        } else notes.add(Notify.text("civ.troubles." + x.kind().id(), c.name(), about, x.count(), RivalCityWorld.itemName(x.item())));
        if (x.drag(0) > 0) notes.add(Notify.text("civ.troubles.drag", c.name(), x.drag(0)));
        if (!x.kind().goods()) return;
        int have = carried(p, x, 0);
        boolean held = CityRequests.holds(server, c, t);
        acts.add(new CityTalkPayload.Action(GIVE, Notify.text("civ.folk_talk.give", x.count(), RivalCityWorld.itemName(x.item())).getString(),
                (have < x.count() ? Notify.text("civ.folk_talk.give.short", have) : held ? Notify.text("civ.troubles.reward_held", RequestRules.LOYALTY) : Notify.text("civ.troubles.reward", Money.text(pay(server)), CityTroubles.STANDING)).getString(), have >= x.count()));
        acts.add(new CityTalkPayload.Action(HERO, Notify.text("civ.troubles.hero").getString(), Notify.text("civ.troubles.hero.does", Money.text(price(server))).getString(), true));
    }

    /** Hands over what would help, from wherever in the bag it is. */
    static Optional<Component> give(ServerPlayer p, RivalCity c, Town t, Trouble x) {
        if (!x.kind().goods() || carried(p, x, 0) < x.count()) return Optional.empty();
        carried(p, x, x.count());
        helped(p.server, c, x);
        done(p.server, c, t, x, p.getGameProfile().getName(), true);
        p.level().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
        return Optional.of(Notify.text("civ.voices.give.said", t.name()));
    }

    // ---- a hero who is sent -----------------------------------------------------------------------------------------

    /** What the town's fund pays for the goods a hero takes along: as much as the city would have paid for them. */
    public static int price(MinecraftServer server) {
        return pay(server);
    }

    static void askHero(ServerPlayer p, RivalCity c, Trouble x) {
        Duties.helpers(p, c, x.kind());
    }

    /** A hero is there: they put it right or can't. Empty if there is nothing left to do. */
    public static Optional<Boolean> hero(MinecraftServer server, UUID city, Kind k, Town t, String name, int level) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Trouble x = asked(server, city, t, k).orElse(null);
        if (x == null) return Optional.empty();
        if (server.overworld().getRandom().nextDouble() < CityTroubles.fails(level)) return Optional.of(false);
        helped(server, c, x);
        done(server, c, t, x, name, false);
        return Optional.of(true);
    }

    // ---- the rest ---------------------------------------------------------------------------------------------------

    /** A city is gone. */
    public static void forget(MinecraftServer server, UUID city) {
        put(server, city, CityTroubles.City.NONE);
    }

    public static CityTroubles.City forTestsDawn(MinecraftServer server, UUID city) {
        dawn(server, city);
        return of(server, city);
    }

    /** Puts a trouble on a city outright. */
    public static void forTestsPut(MinecraftServer server, UUID city, List<Trouble> open) {
        put(server, city, new CityTroubles.City(open, List.of()));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        CityTroubles.State s = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}

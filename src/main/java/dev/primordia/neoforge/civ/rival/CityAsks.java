package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityMissions.State;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RequestRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What rival cities ask of a town, in the world (rules in {@link CityMissions}): the chief's ask, handing a delivery over,
 * and how each mission ends. A trader on the road is {@link TraderEscort}'s. Any member may take one on or do it; turning
 * one down costs the town's name, so that is for those who may spend its fund. Days count only while a member is on.
 */
public final class CityAsks {
    private CityAsks() {}

    private static final Codec<Mission> MISSION = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byName(Kind.class).fieldOf("Kind").forGetter(Mission::kind),
            WorldCodecs.UUID_TEXT.fieldOf("Giver").forGetter(Mission::giver),
            WorldCodecs.field(Codec.STRING, "Target", "").forGetter(Mission::target),
            WorldCodecs.field(Codec.LONG, "Window", 0L).forGetter(Mission::window),
            WorldCodecs.field(Codec.LONG, "Due", 0L).forGetter(Mission::due),
            WorldCodecs.field(Codec.INT, "From", 0).forGetter(Mission::from),
            WorldCodecs.byName(State.class).fieldOf("State").forGetter(Mission::state),
            WorldCodecs.field(Codec.LONG, "At", 0L).forGetter(Mission::at),
            WorldCodecs.flag("Sprung").forGetter(Mission::sprung)
    ).apply(i, Mission::new));

    /** Every town's answered asks. */
    public record Book(Map<UUID, List<Mission>> towns) {
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.list(MISSION)), "Towns", Map.<UUID, List<Mission>>of()).forGetter(Book::towns)
        ).apply(i, Book::new));
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_missions";
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.MISSIONS, Book.CODEC, () -> new Book(Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.CityEvent.Joined e) -> joined(e.getServer(), e.getCity(), e.getTown(), e.kind));
        TraderEscort.register();
        GapAsks.register();
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.CITY_MISSIONS) && RivalCities.enabled();
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    public static List<Mission> all(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, List.of());
    }

    static List<Mission> active(MinecraftServer server, UUID town) {
        return enabled() ? all(server, town).stream().filter(Mission::active).toList() : List.of();
    }

    private static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    private static long window(MinecraftServer server, UUID town) {
        return CityMissions.window(online(server, town));
    }

    /** What this city asked and the town is doing for it. */
    public static Optional<Mission> doing(MinecraftServer server, RivalCity c, Town t) {
        return active(server, t.id()).stream().filter(m -> m.giver().equals(c.id())).findFirst();
    }

    /** What the city's chief would ask the town now, if anything. */
    public static Optional<Ask> offer(MinecraftServer server, RivalCity c, Town t) {
        List<Mission> all = all(server, t.id());
        long window = window(server, t.id());
        if (!enabled() || !CityMissions.room(all) || CityMissions.answered(all, c.id(), window) || !fit(server, c, t)) return Optional.empty();
        boolean held = Dealings.standing(server, c.id(), t.id()).holds();
        Optional<String> need = Optional.empty();
        if (held) {
            var rows = PreachRules.rows(c, WorldClock.day(server));
            if (TownMood.target(rows) < dev.primordia.core.civ.mood.MoodValue.RESTLESS_FROM.get()) need = MoodState.worst(rows).map(TownMood.Row::source).flatMap(CityMissions::remedy);
        }
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        boolean near = !LowCities.is(c) && c.dim().equals(t.hall().dim()) && RivalCityData.get(server).rings().usual(Math.hypot(c.x() - hall.getX(), c.z() - hall.getZ())) <= CityMissions.now().get("escort_blocks");
        boolean festive = TownSavedData.get(server).buildings(t.id()).stream().anyMatch(b -> b.kind() == TownBuilding.TEMPLE && b.done());
        List<String> targets = Dealings.open(server, c, t) ? Dealings.targets(server, c, t, false).stream().map(o -> o.id().toString()).toList() : List.of();
        Optional<String> lacks = need;
        int relation = RivalCities.relation(server, c, t);
        return GapAsks.offer(server, c, t, window, needs -> CityMissions.offer(new CityMissions.Standing(c.id(), held, lacks, relation, c.wants(), targets, festive, near, needs), t.id(), window));
    }

    /** Whether the city deals with the town at all: standing, its own or the town's, not hostile and not besieged. */
    private static boolean fit(MinecraftServer server, RivalCity c, Town t) {
        return c.placed() && (!FreeCities.is(server, c.id()) || LowCities.is(c)) && !RivalCityData.get(server).isCharter(c.id()) && !RivalCities.heldByAnother(server, c.id(), t.id())
                && RivalCities.relation(server, c, t) > RivalCityRules.HOSTILE && Sieges.on(server, c.id()).isEmpty();
    }

    private static String cityName(MinecraftServer server, String id) {
        try {
            return RivalCityData.get(server).get(UUID.fromString(id)).map(RivalCity::name).orElse("");
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    // ---- words --------------------------------------------------------------------------------------------------

    private static Object subject(MinecraftServer server, Kind k, String target) {
        return k == Kind.SIEGE ? cityName(server, target) : k == Kind.DELIVER || k == Kind.FETCH ? Component.literal(RivalCityWorld.itemName(CityNeeds.item(target))) : "";
    }

    /** What the chief says it wants. */
    static Component asks(MinecraftServer server, RivalCity c, Town t, Ask a) {
        boolean held = Dealings.standing(server, c.id(), t.id()).holds();
        return Notify.text("civ.missions.ask." + (held ? "need" : CityMissions.id(a.kind()) + GapAsks.why(c, a)), c.name(), t.name(), subject(server, a.kind(), a.target()), a.kind() == Kind.FETCH ? CityNeeds.AMOUNT : TradeRoute.CRATE);
    }

    /** What it gives, by when, and what turning it down or failing costs. */
    static Component terms(MinecraftServer server, RivalCity c, Town t, Ask a) {
        var n = CityMissions.now();
        int days = n.whole("days_" + CityMissions.id(a.kind()));
        if (Dealings.standing(server, c.id(), t.id()).holds()) return Notify.text("civ.missions.terms_held", days, RequestRules.LOYALTY);
        return Notify.text("civ.missions.terms", Money.text(pay(server, a.kind())), n.whole("relation_done"), days, n.whole("relation_failed"), n.whole("relation_refused"));
    }

    static int pay(MinecraftServer server, Kind k) {
        return SellBack.difficulty(server).pays(CityMissions.pay(k));
    }

    /** One line for a mission being done, as the goal tracker and the chief show it. */
    static Component line(MinecraftServer server, Town t, Mission m) {
        if (m.kind() == Kind.SPIRITS) return Notify.text("civ.missions.goal.spirits", t.name(), Component.translatable("primordia.ui.town.mood.want." + m.target()));
        return Notify.text("civ.missions.goal." + CityMissions.id(m.kind()) + (m.kind().gap() && m.sprung() ? ".then" : ""), cityName(server, m.giver().toString()), t.name(),
                subject(server, m.kind(), m.target()), m.kind() == Kind.FETCH ? CityNeeds.AMOUNT : TradeRoute.CRATE, m.left(online(server, t.id())));
    }

    /** The town's missions, for the goal tracker, the one that runs out first at the top. */
    public static List<dev.primordia.core.progress.CreatureGoals.Goal> goals(MinecraftServer server, UUID town) {
        Optional<Town> t = TownSavedData.get(server).get(town);
        if (t.isEmpty()) return List.of();
        return active(server, town).stream().sorted(java.util.Comparator.comparingLong(Mission::due))
                .map(m -> new dev.primordia.core.progress.CreatureGoals.Goal(line(server, t.get(), m).getString(), 0, 0)).toList();
    }

    // ---- the chief ----------------------------------------------------------------------------------------------

    /** A member takes the city's ask on for the town. */
    public static boolean accept(ServerPlayer p, RivalCity c, Town t, BlockPos chief) {
        MinecraftServer server = p.server;
        Optional<Ask> a = offer(server, c, t);
        if (a.isEmpty()) return false;
        Optional<Mission> gap = a.get().kind().gap() ? GapAsks.taken(server, c, t, a.get(), window(server, t.id()), online(server, t.id())) : Optional.empty();
        if (a.get().kind().gap() && gap.isEmpty()) return false;
        Mission m = gap.orElseGet(() -> Mission.taken(a.get(), c.id(), window(server, t.id()), online(server, t.id()), chief.asLong()));
        add(server, t.id(), m);
        news(p, t, Notify.Tone.NEWS, "civ.missions.taken", c.name());
        if (m.kind() == Kind.ESCORT) TraderEscort.setOut(p.serverLevel(), t, m);
        return true;
    }

    public static boolean refuse(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        Optional<Ask> a = offer(server, c, t);
        if (a.isEmpty()) return false;
        if (!Dealings.may(p, t)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.rank", t.name());
            return false;
        }
        add(server, t.id(), Mission.refused(a.get(), c.id(), window(server, t.id())));
        if (!Dealings.standing(server, c.id(), t.id()).holds()) relation(server, c.id(), t, "relation_refused", "turned down its ask");
        news(p, t, Notify.Tone.NOTE, "civ.missions.refused", c.name());
        return true;
    }

    /** How many of the delivery's item the player carries. */
    static int carried(ServerPlayer p, Mission m) {
        return PartyGoods.count(p, s -> is(s, m));
    }

    private static boolean is(ItemStack s, Mission m) {
        return !s.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(CityNeeds.item(m.target()));
    }

    /** How many of its item a mission waits for at the governor's: none until what was to be fetched is fetched. */
    static int wants(Mission m) {
        return m.kind() == Kind.DELIVER ? TradeRoute.CRATE : m.kind() == Kind.FETCH && m.sprung() ? CityNeeds.AMOUNT : 0;
    }

    /** Hands a delivery, or what was fetched, over to the chief, from as many stacks as it takes. */
    public static boolean handOver(ServerPlayer p, RivalCity c, Town t) {
        Optional<Mission> m = doing(p.server, c, t).filter(x -> wants(x) > 0);
        if (m.isEmpty() || carried(p, m.get()) < wants(m.get())) return false;
        PartyGoods.spend(p, s -> is(s, m.get()), wants(m.get()));
        if (m.get().kind().gap()) GapAsks.finish(p.server, t, m.get(), p.getGameProfile().getName(), false, p.serverLevel(), p.position());
        else done(p.server, t, m.get(), p.getGameProfile().getName());
        p.level().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
        return true;
    }

    // ---- how it ends --------------------------------------------------------------------------------------------

    private static void add(MinecraftServer server, UUID town, Mission m) {
        long window = window(server, town);
        TownSavedData towns = TownSavedData.get(server);
        Data.get(server).update(b -> {
            Map<UUID, List<Mission>> all = new java.util.HashMap<>(b.towns());
            all.keySet().removeIf(id -> towns.get(id).isEmpty()); // a town that is gone takes its missions with it
            all.put(town, WorldCodecs.plus(CityMissions.kept(all.getOrDefault(town, List.of()), window), m));
            return new Book(Map.copyOf(all));
        });
    }

    /** Puts {@code to} in the place of {@code from}. False if that one is no longer there, so nothing pays twice. */
    static boolean swap(MinecraftServer server, UUID town, Mission from, Mission to) {
        List<Mission> l = new ArrayList<>(all(server, town));
        int i = l.indexOf(from);
        if (i < 0) return false;
        l.set(i, to);
        Data.get(server).update(b -> new Book(WorldCodecs.with(b.towns(), town, List.copyOf(l))));
        return true;
    }

    /** Done: the city pays the town's fund and thinks better of it, or a held city is more loyal. {@code who} did it, or nobody in particular. */
    static void done(MinecraftServer server, Town t, Mission m, String who) {
        done(server, t, m, who, false);
    }

    /** The same, for less if who was lost was only {@code guarded}. False if it had ended already. */
    static boolean done(MinecraftServer server, Town t, Mission m, String who, boolean guarded) {
        if (!m.active() || !swap(server, t.id(), m, m.ended(State.DONE))) return false;
        String city = cityName(server, m.giver().toString());
        String by = who.isEmpty() ? t.name() : who;
        TownNames.did(server, t.id(), TownName.Deed.KEPT_WORD);
        CityVoices.lean(server, m.giver(), t.id(), dev.primordia.core.civ.rival.Voice.Role.CHIEF, CityMissions.now().whole("voice_lean"));
        if (Dealings.standing(server, m.giver(), t.id()).holds()) {
            int got = RivalCities.addLoyalty(server, m.giver(), t.id(), RequestRules.LOYALTY, LoyaltySource.REQUEST);
            tell(server, t, "done_held", by, city, got);
            return true;
        }
        int pay = SellBack.difficulty(server).pays(CityMissions.pay(m.kind(), guarded));
        Money.earnFund(server, t.id(), pay, MoneyRules.MISSION);
        relation(server, m.giver(), t, "relation_done", "did as it asked");
        tell(server, t, "done", by, city, Money.text(pay), CityMissions.now().whole("relation_done"));
        return true;
    }

    static void failed(MinecraftServer server, Town t, Mission m, String why) {
        if (!m.active() || !swap(server, t.id(), m, m.ended(State.FAILED))) return;
        TownNames.did(server, t.id(), TownName.Deed.LET_DOWN);
        if (!Dealings.standing(server, m.giver(), t.id()).holds()) relation(server, m.giver(), t, "relation_failed", "let it down");
        tell(server, t, why, t.name(), cityName(server, m.giver().toString()));
    }

    /** Ended through nobody's fault: nothing is paid and nothing is lost. */
    static void closed(MinecraftServer server, Town t, Mission m) {
        if (!swap(server, t.id(), m, m.ended(State.CLOSED))) return;
        String city = cityName(server, m.giver().toString());
        if (!city.isEmpty()) tell(server, t, "closed", city, t.name());
    }

    private static void relation(MinecraftServer server, UUID city, Town t, String number, String reason) {
        int n = CityMissions.now().whole(number);
        if (n != 0) RivalCities.warm(server, city, t.id(), n, reason);
    }

    private static void news(ServerPlayer p, Town t, Notify.Tone tone, String key, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = p.getGameProfile().getName();
        System.arraycopy(args, 0, all, 1, args.length);
        Notify.newsAll(p.server, RivalCities.members(p.server, t), tone, key, all);
    }

    static void tell(MinecraftServer server, Town t, String key, Object... args) {
        Notify.eventAll(server, RivalCities.members(server, t).stream().filter(m -> server.getPlayerList().getPlayer(m) != null).toList(), "town", "civ.missions." + key, args);
    }

    /** The dawn of a town's new online day, after its mood has moved: what ran out has failed, what can't be done any more is closed, and unhappy citizens ask for what they miss. */
    public static void dawn(MinecraftServer server, Town t) {
        if (!enabled()) return;
        long online = online(server, t.id());
        for (Mission m : active(server, t.id())) {
            if (m.kind() == Kind.SPIRITS) continue;
            Optional<RivalCity> c = RivalCityData.get(server).get(m.giver());
            if (c.isEmpty() || !fit(server, c.get(), t) || m.kind() == Kind.SIEGE && taken(server, m, t)) closed(server, t, m);
            else if (m.late(online)) failed(server, t, m, "late");
        }
        spirits(server, t);
    }

    /** The city this mission is about was won by somebody, or is no longer there. */
    private static boolean taken(MinecraftServer server, Mission m, Town t) {
        UUID on = UUID.fromString(m.target());
        return RivalCityData.get(server).get(on).isEmpty() || RivalCities.holder(server, on).isPresent();
    }

    /** A city joined a town: by force it is what a chief may have asked for; any other way, or by another town, the ask is void. */
    private static void joined(MinecraftServer server, UUID city, UUID town, String kind) {
        if (!enabled()) return;
        for (Town t : TownSavedData.get(server).all())
            for (Mission m : active(server, t.id())) {
                if (m.kind() != Kind.SIEGE || !m.target().equals(city.toString())) continue;
                if (t.id().equals(town) && kind.equals(HeldKind.OCCUPIED.name())) done(server, t, m, "");
                else closed(server, t, m);
            }
    }

    /** A festival of the town's ended with these guests of honour. */
    public static void festival(MinecraftServer server, Town t, Set<UUID> guests, int stars) {
        if (stars < 1) return;
        for (Mission m : active(server, t.id())) if (m.kind() == Kind.FESTIVAL && guests.contains(m.giver())) done(server, t, m, "");
    }

    // ---- the town's own citizens --------------------------------------------------------------------------------

    /** Below Restless, the town's citizens ask for what they miss most: one such mission at a time, and one in each window. */
    private static void spirits(MinecraftServer server, Town t) {
        if (!dev.primordia.neoforge.civ.Moods.enabled()) return;
        MoodState s = TownSavedData.get(server).mood(t.id());
        List<Mission> all = all(server, t.id());
        Optional<Mission> on = all.stream().filter(m -> m.active() && m.kind() == Kind.SPIRITS).findFirst();
        if (s.band().atLeast(TownMood.Band.RESTLESS)) {
            on.ifPresent(m -> {
                if (swap(server, t.id(), m, m.ended(State.CLOSED))) tell(server, t, "spirits_over", t.name());
            });
            return;
        }
        long window = window(server, t.id());
        if (on.isPresent() || CityMissions.answered(all, t.id(), window)) return;
        MoodState.worst(dev.primordia.neoforge.civ.Moods.rows(server, t)).ifPresent(row -> {
            add(server, t.id(), Mission.spirits(t.id(), row.source().id(), row.value(), window));
            tell(server, t, "spirits", t.name(), Component.translatable("primordia.ui.town.mood.want." + row.source().id()));
        });
    }

    /** Sees whether what the citizens asked for was put right: the town's mood goes up a band at once. The mood after it, if it did. */
    public static Optional<MoodState> cheered(MinecraftServer server, Town t, MoodState s, List<TownMood.Row> rows) {
        for (Mission m : active(server, t.id())) {
            // What nobody protests for any more (work, until moods had six sources) counts as put right.
            if (m.kind() != Kind.SPIRITS || TownMood.Source.byId(m.target()).isPresent() && rows.stream().noneMatch(r -> r.source().id().equals(m.target()) && r.value() > m.from())) continue;
            if (!swap(server, t.id(), m, m.ended(State.DONE))) continue;
            tell(server, t, "spirits_done", t.name());
            return Optional.of(s.lifted());
        }
        return Optional.empty();
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** Gives a town a mission outright. */
    public static Mission forTestsTake(MinecraftServer server, Town t, RivalCity c, Kind k, String target, BlockPos at) {
        Mission m = Mission.taken(new Ask(k, target), c.id(), window(server, t.id()), online(server, t.id()), at.asLong());
        add(server, t.id(), m);
        return m;
    }

    /** Every mission as a restart would read it back from what is saved. */
    public static void forTestsAgain(MinecraftServer server) {
        var tag = Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        Book read = Data.FACTORY.deserializer().apply(tag, server.registryAccess()).get();
        Data.get(server).update(b -> read);
    }
}

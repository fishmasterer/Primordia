package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.faction.Side;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.tribe.Contracts;
import dev.primordia.core.tribe.Contracts.Bank;
import dev.primordia.core.tribe.Contracts.Hire;
import dev.primordia.core.tribe.Contracts.Work;
import dev.primordia.core.tribe.CreatureDeeds;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.EarlyDeeds;
import dev.primordia.neoforge.tribe.EarlyHunters;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.TribeOffers;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeUpgradeData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.core.vanilla.WayLines;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Cities hire a player's tribe (docs/early-peoples.md, "A tribe for hire"; the rules are {@link Contracts}). A
 * messenger walks to the Totem of a tribe of eight with one offer. Whoever of the tribe is there does the work, and what
 * it earns waits for the town it founds. A tribe that has a town is hired no more.
 */
public final class TribeContracts {
    private TribeContracts() {}

    /** @param hires each working tribe's one contract @param banks what each player's tribe has earned */
    record Book(Map<Side, Hire> hires, Map<UUID, Bank> banks) {
        static final Book NONE = new Book(Map.of(), Map.of());
    }

    /** World data {@code primordia_contracts}. */
    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_contracts";

        private static final Codec<Side> SIDE = Codec.STRING.comapFlatMap(s -> Side.parse(s).filter(x -> WorldCodecs.UUID_TEXT.parse(NbtOps.INSTANCE, StringTag.valueOf(x.id())).isSuccess()).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Not a side: " + s)), Side::key);
        private static final Codec<Hire> HIRE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Hire::id),
                SIDE.fieldOf("Hirer").forGetter(Hire::hirer),
                SIDE.fieldOf("Worker").forGetter(Hire::worker),
                WorldCodecs.byId(Work::byId, Work::id, "contract").fieldOf("Work").forGetter(Hire::work),
                Codec.INT.fieldOf("Price").forGetter(Hire::price),
                Codec.STRING.fieldOf("Dim").forGetter(Hire::dim),
                Codec.INT.fieldOf("X").forGetter(Hire::x),
                WorldCodecs.field(Codec.INT, "Y", Hire.NO_Y).forGetter(Hire::y),
                Codec.INT.fieldOf("Z").forGetter(Hire::z),
                WorldCodecs.optional(WorldCodecs.UUID, "Target").forGetter(Hire::target),
                Codec.LONG.fieldOf("Day").forGetter(Hire::day),
                WorldCodecs.flag("Taken").forGetter(Hire::taken)
        ).apply(i, Hire::new));

        private record Row(UUID tribe, Bank bank) {}

        private static final Codec<Row> BANK = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Tribe").forGetter(Row::tribe),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Standing", Map.<UUID, Integer>of()).forGetter(r -> r.bank().standing()),
                WorldCodecs.field(Codec.INT, "Credits", 0).forGetter(r -> r.bank().credits()),
                WorldCodecs.field(Codec.LONG, "Online", 0L).forGetter(r -> r.bank().online()),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "Rests", Map.<UUID, Long>of()).forGetter(r -> r.bank().rests()),
                WorldCodecs.field(Codec.LONG, "Last", -1L).forGetter(r -> r.bank().last())
        ).apply(i, (t, s, c, o, r, l) -> new Row(t, new Bank(s, c, o, r, l))));
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(HIRE), "Hires", List.<Hire>of()).forGetter(b -> List.copyOf(b.hires().values())),
                WorldCodecs.field(WorldCodecs.list(BANK, () -> SaveBackups.unreadable(NAME)), "Banks", List.<Row>of()).forGetter(b -> b.banks().entrySet().stream().map(e -> new Row(e.getKey(), e.getValue())).toList())
        ).apply(i, (hires, banks) -> {
            Map<Side, Hire> h = new LinkedHashMap<>();
            hires.forEach(x -> h.put(x.worker(), x));
            Map<UUID, Bank> b = new LinkedHashMap<>();
            banks.forEach(x -> b.put(x.tribe(), x.bank()));
            return new Book(h, b);
        }));
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.CONTRACTS, CODEC, () -> Book.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** How far from its Totem a chief may be for a messenger to come, and to stay. */
    private static final int HOME = 48;
    /** How near the work somebody must come for it to begin. */
    private static final int BEGINS = 48;
    /** How long since the cart was last walked with that it still counts as arriving in company. */
    private static final int LATELY = 200;

    /** A cart walked with on one of its journeys. */
    private static final class Walk {
        final long leg;
        double walked;
        RoadParties.Spot last;
        long seen;
        boolean robbers;

        Walk(long leg) {
            this.leg = leg;
        }
    }

    /** A night at a waystation. */
    private static final class Watch {
        final long night;
        int ticks, waves;

        Watch(long night) {
            this.night = night;
        }
    }

    private static final ServerScoped<Map<UUID, CreatureEntity>> messengers = ServerScoped.of(HashMap::new); // memory-only: the messenger at each tribe's Totem; the offer is saved, and brings another
    private static final ServerScoped<Map<UUID, Walk>> walks = ServerScoped.of(HashMap::new); // memory-only: a restart puts the cart elsewhere on its way
    private static final ServerScoped<Map<UUID, Watch>> watches = ServerScoped.of(HashMap::new); // memory-only: a night cut short by a restart is held again

    public static void register() {
        WorldClock.every(20, TribeContracts::tick);
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> {
            MinecraftServer server = e.getServer();
            for (Tribe t : TribeSavedData.get(server).all())
                if (server.getPlayerList().getPlayer(t.chief()) != null && !TribeUpgradeData.hasTown(server, t.id())) change(server, t.id(), bank(server, t.id()).dayOn());
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            tribeOf(e.getTarget()).ifPresent(tribe -> {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
                if (e.getHand() == InteractionHand.MAIN_HAND) talk(p, e.getTarget(), tribe);
            });
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            messengers.get().values().forEach(WellspringWorld::dismiss);
            messengers.get().clear();
            walks.get().clear();
            watches.get().clear();
        });
    }

    // ---- what is kept -----------------------------------------------------------------------------------------------

    public static Optional<Hire> hire(MinecraftServer server, UUID tribe) {
        return Optional.ofNullable(Data.get(server).get().hires().get(Side.tribe(tribe)));
    }

    public static Bank bank(MinecraftServer server, UUID tribe) {
        return Data.get(server).get().banks().getOrDefault(tribe, Bank.NONE);
    }

    private static void change(MinecraftServer server, UUID tribe, Bank b) {
        Data.get(server).update(d -> new Book(d.hires(), WorldCodecs.with(d.banks(), tribe, b)));
    }

    private static void put(MinecraftServer server, Hire h) {
        Data.get(server).update(d -> new Book(WorldCodecs.with(d.hires(), h.worker(), h), d.banks()));
    }

    /** A contract is over, one way or another: the messenger, the robbers and the waystation put up for it go. */
    private static void drop(MinecraftServer server, UUID tribe) {
        Hire h = hire(server, tribe).orElse(null);
        CreatureEntity e = messengers.get().remove(tribe);
        if (e != null) WellspringWorld.dismiss(e);
        if (h == null) return;
        Data.get(server).update(d -> new Book(WorldCodecs.without(d.hires(), h.worker()), d.banks()));
        EarlyHunters.drop(h.id());
        walks.get().remove(h.id());
        watches.get().remove(h.id());
        if (h.work() == Work.WAYSTATION && h.y() != Hire.NO_Y) RivalCities.level(server, h.dim()).ifPresent(level -> {
            BlockPos at = new BlockPos(h.x(), h.y(), h.z());
            if (level.getBlockState(at).is(Waystations.WAYSTATION.get())) level.removeBlock(at, false);
        });
    }

    /** The tribe is no more. */
    public static void forget(MinecraftServer server, UUID tribe) {
        drop(server, tribe);
        Data.get(server).update(d -> new Book(d.hires(), WorldCodecs.without(d.banks(), tribe)));
    }

    /** What a civilization, or a city of none, thinks of the town this tribe founded. */
    static int standing(MinecraftServer server, UUID tribe, UUID people) {
        return bank(server, tribe).standing().getOrDefault(people, 0);
    }

    /** The tribe is a town now: what was put by is paid into its fund, and nobody hires it any more. */
    public static void founded(ServerPlayer p, Town town) {
        drop(p.server, town.id());
        Bank b = bank(p.server, town.id());
        if (b.credits() <= 0) return;
        Money.earnFund(p.server, town.id(), b.credits(), MoneyRules.CONTRACTS);
        change(p.server, town.id(), b.paidOut());
        Notify.event(p, "town", "civ.hire.fund", Money.text(b.credits()));
    }

    private static UUID people(MinecraftServer server, UUID city) {
        return Civilizations.of(server, city).map(Civilization::id).orElse(city);
    }

    private static Optional<RivalCity> hirer(MinecraftServer server, Hire h) {
        return h.hirer().is(Side.CITY) ? RivalCityData.get(server).get(UUID.fromString(h.hirer().id())) : Optional.empty();
    }

    // ---- offers -----------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        long today = WorldClock.day(server);
        for (Tribe t : List.copyOf(TribeSavedData.get(server).all())) {
            Hire h = hire(server, t.id()).orElse(null);
            if (h == null) {
                offer(server, t, today);
                continue;
            }
            if (h.lapsed(today) || hirer(server, h).isEmpty()) {
                drop(server, t.id());
                if (h.taken()) tell(server, t, Notify.Tone.NOTE, "civ.hire.lapsed");
                continue;
            }
            if (!h.taken()) {
                messenger(server, t, h);
                continue;
            }
            ServerLevel level = RivalCities.level(server, h.dim()).orElse(null);
            if (level == null) continue;
            List<ServerPlayer> workers = workers(server, t).stream().filter(p -> p.level() == level).toList();
            switch (h.work()) {
                case ESCORT -> escort(level, t, h, workers);
                case LAIR -> lair(level, t, h, workers);
                case WAYSTATION -> watch(level, t, h, workers);
                case RAID -> {
                    if (h.target().flatMap(id -> RivalSavedData.get(server).get(id)).filter(r -> !r.won()).isEmpty()) {
                        drop(server, t.id());
                        tell(server, t, Notify.Tone.NOTE, "civ.hire.lapsed");
                        continue;
                    }
                }
            }
            if (WorldClock.now(server) / 20 % 60 == 0) for (ServerPlayer p : workers) remind(p, h);
        }
    }

    /** The tribe's players who are on. */
    private static List<ServerPlayer> workers(MinecraftServer server, Tribe t) {
        return server.getPlayerList().getPlayers().stream().filter(p -> p.isAlive() && !p.isSpectator() && Tribes.teamTribe(p).filter(o -> o.id().equals(t.id())).isPresent()).toList();
    }

    private static void tell(MinecraftServer server, Tribe t, Notify.Tone tone, String key, Object... args) {
        for (ServerPlayer p : workers(server, t)) Notify.news(p, tone, key, args);
    }

    /** The chief, if at home. */
    private static Optional<ServerPlayer> chief(MinecraftServer server, Tribe t) {
        ServerPlayer p = server.getPlayerList().getPlayer(t.chief());
        BlockPos totem = Tribes.totemPos(t);
        return Optional.ofNullable(p).filter(c -> c.isAlive() && c.level().dimension().location().toString().equals(t.totem().dim())
                && Math.hypot(c.getX() - totem.getX(), c.getZ() - totem.getZ()) <= HOME);
    }

    private static void offer(MinecraftServer server, Tribe t, long today) {
        if (!RivalCities.enabled() || t.population() < Contracts.MEMBERS || bank(server, t.id()).last() == today || Contracts.night(WorldClock.dayTime(server)) >= 0
                || TribeUpgradeData.hasTown(server, t.id()) || RivalRaids.raidOn(t.id()).isPresent() || chief(server, t).isEmpty()) return;
        Bank b = bank(server, t.id());
        List<RivalCity> cities = RivalCityData.get(server).all().stream()
                .filter(c -> c.dim().equals(t.totem().dim()) && c.distanceTo(t.totem().x(), t.totem().z()) <= Contracts.REACH && b.mayOffer(c.id(), today) && hires(server, c))
                .sorted(Comparator.comparingDouble(c -> c.distanceTo(t.totem().x(), t.totem().z()))).toList();
        for (RivalCity c : cities) {
            List<Work> open = new ArrayList<>();
            for (Work w : Work.values()) if (plan(server, t, c, w, today).isPresent()) open.add(w);
            Optional<Hire> h = Contracts.pick(open, t.id(), today).flatMap(w -> plan(server, t, c, w, today));
            if (h.isEmpty()) continue;
            change(server, t.id(), b.offered(c.id(), today));
            put(server, h.get());
            return;
        }
    }

    /** Whether a city may hire anyone: it is its own, asleep or awake, and nobody lies before it. */
    private static boolean hires(MinecraftServer server, RivalCity c) {
        return (EarlyCities.asleep(server, c.id()) || c.placed() && RivalActs.free(server, c.id())) && Sieges.on(server, c.id()).isEmpty();
    }

    /** One work a city has for a tribe today, or empty if it has none of that kind. */
    private static Optional<Hire> plan(MinecraftServer server, Tribe t, RivalCity c, Work w, long today) {
        boolean fights = PrimordiaConfig.hostileAllowed(server);
        return switch (w) {
            case ESCORT -> RivalRoads.cart(server, c.id()).isEmpty() ? Optional.empty() : Optional.of(hire(t, c, w, c.x(), c.z(), Optional.empty(), today));
            case LAIR, WAYSTATION -> !fights ? Optional.empty() : site(server, t, c, w == Work.LAIR ? 0 : 1).map(s -> hire(t, c, w, s.x(), s.z(), Optional.empty(), today));
            case RAID -> RivalSavedData.get(server).of(t.id()).stream().filter(r -> !r.won() && r.placed() && servesEnemy(server, r, c)).findFirst()
                    .map(r -> hire(t, c, w, r.camp().x(), r.camp().z(), Optional.of(r.id()), today));
        };
    }

    private static Hire hire(Tribe t, RivalCity c, Work w, int x, int z, Optional<UUID> target, long today) {
        return new Hire(UUID.randomUUID(), Side.city(c.id()), Side.tribe(t.id()), w, Contracts.CREDITS, c.dim(), x, Hire.NO_Y, z, target, today, false);
    }

    /** Whether a rival tribe serves an enemy of this city: it is of one people with a city near it that is at war with this one. */
    private static boolean servesEnemy(MinecraftServer server, RivalTribe r, RivalCity c) {
        for (RivalCity o : RivalCityData.get(server).all())
            if (o.species().equals(r.species()) && o.dim().equals(r.camp().dim()) && o.distanceTo(r.camp().x(), r.camp().z()) <= BOUND && Dealings.atWar(server, c, o)) return true;
        return false;
    }

    /** How near a city its own people's tribes serve it. */
    private static final int BOUND = 1200;

    /** Dry land on the way to the city, away from any camp. Asks no chunk. */
    private static Optional<RivalRules.Spot> site(MinecraftServer server, Tribe t, RivalCity c, int first) {
        ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
        if (level == null) return Optional.empty();
        for (int n = first; n < 12; n++) {
            RivalRules.Spot s = Contracts.site(t.totem().x(), t.totem().z(), c.x(), c.z(), n);
            Holder<Biome> b = level.getUncachedNoiseBiome(s.x() >> 2, level.getSeaLevel() >> 2, s.z() >> 2);
            if (!b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_RIVER)
                    && RivalSavedData.get(server).all().stream().noneMatch(r -> r.camp().dim().equals(c.dim()) && Math.hypot(r.camp().x() - s.x(), r.camp().z() - s.z()) < 80)) return Optional.of(s);
        }
        return Optional.empty();
    }

    // ---- the messenger ----------------------------------------------------------------------------------------------

    /** The messenger of an offer walks to the Totem, and waits there while the chief is at home. */
    private static void messenger(MinecraftServer server, Tribe t, Hire h) {
        ServerPlayer p = chief(server, t).orElse(null);
        CreatureEntity e = messengers.get().get(t.id());
        if (e != null && (p == null || !e.isAlive())) {
            messengers.get().remove(t.id());
            WellspringWorld.dismiss(e);
            if (p != null) drop(server, t.id()); // struck down: nobody asks again
            return;
        }
        if (p == null) return;
        BlockPos totem = Tribes.totemPos(t);
        if (e == null) {
            RivalCity c = hirer(server, h).orElseThrow();
            ServerLevel level = p.serverLevel();
            double a = Math.atan2(c.z() - totem.getZ(), c.x() - totem.getX());
            int x = totem.getX() + (int) Math.round(Math.cos(a) * 20), z = totem.getZ() + (int) Math.round(Math.sin(a) * 20);
            if (!level.isLoaded(new BlockPos(x, totem.getY(), z))) return;
            Vec3 at = new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
            WellspringWorld.guard(level, c, at, (float) Math.toDegrees(a) + 90, Notify.text("civ.hire.messenger", c.name())).ifPresent(m -> {
                messengers.get().put(t.id(), m);
                Notify.event(p, "tribe", "civ.hire.comes", Civilizations.label(server, c));
            });
            return;
        }
        if (e.distanceToSqr(totem.getCenter()) > 16) e.getNavigation().moveTo(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5, 1.0);
        else e.getNavigation().stop();
    }

    private static Optional<UUID> tribeOf(Entity e) {
        for (var m : messengers.get().entrySet()) if (m.getValue() == e) return Optional.of(m.getKey());
        return Optional.empty();
    }

    private static final String TAKE = "hire:take" + CityTalkPayload.CLOSES, NO = "hire:no" + CityTalkPayload.CLOSES;

    private static void talk(ServerPlayer p, Entity e, UUID tribe) {
        Hire h = hire(p.server, tribe).orElse(null);
        Tribe t = TribeSavedData.get(p.server).get(tribe).orElse(null);
        RivalCity c = h == null ? null : hirer(p.server, h).orElse(null);
        if (t == null || c == null) return;
        boolean may = p.getUUID().equals(t.chief());
        List<Component> notes = new ArrayList<>();
        notes.add(Notify.text("civ.hire.how." + h.work().id(), Math.round(Math.hypot(h.x() - p.getX(), h.z() - p.getZ())), way(p, h)));
        notes.add(Notify.text("civ.hire.pays." + h.work().id(), pay(t), h.work().standing, Civilizations.label(p.server, c)).withStyle(ChatFormatting.GREEN));
        notes.add(Notify.text("civ.hire.purse", Money.text(h.price()), Money.text(Contracts.CREDITS_MOST)).withStyle(ChatFormatting.GRAY));
        notes.add(Notify.text(may ? "civ.hire.days" : "civ.hire.chief_only", may ? Contracts.DAYS : t.name()).withStyle(ChatFormatting.GRAY));
        String no = may ? "" : "Only the chief takes contracts.";
        CityTalkPayload talk = new CityTalkPayload(e.getId(), c.id().toString(), Notify.text("civ.hire.messenger", c.name()), Notify.text("civ.hire.says." + h.work().id(), target(p.server, h)), notes,
                List.of(new CityTalkPayload.Action(TAKE, "Take the contract", may ? "You get a map to the place." : no, may),
                        new CityTalkPayload.Action(NO, "Not this time", may ? "Nobody holds it against you." : no, may)));
        if (Net.send(p, talk)) return;
        p.sendSystemMessage(talk.title().copy().withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(talk.said());
        notes.forEach(p::sendSystemMessage);
    }

    private static String target(MinecraftServer server, Hire h) {
        return h.target().flatMap(id -> RivalSavedData.get(server).get(id)).map(RivalTribe::name).orElse("");
    }

    private static int pay(Tribe t) {
        return TribeRules.upkeep(t.population()) * Contracts.MEAL_DAYS;
    }

    private static String way(ServerPlayer p, Hire h) {
        return WayLines.point(h.x() - p.getBlockX(), h.z() - p.getBlockZ());
    }

    /** A button pressed on the messenger's screen. Returns whether it was one of ours. */
    static boolean act(ServerPlayer p, Entity e, String action) {
        UUID tribe = tribeOf(e).orElse(null);
        if (tribe == null) return false;
        Tribe t = TribeSavedData.get(p.server).get(tribe).orElse(null);
        if (t == null || !t.chief().equals(p.getUUID()) || hire(p.server, tribe).filter(h -> !h.taken()).isEmpty()) return true;
        if (TAKE.equals(action)) take(p, t);
        else if (NO.equals(action)) drop(p.server, tribe);
        return true;
    }

    private static void take(ServerPlayer p, Tribe t) {
        Hire h = hire(p.server, t.id()).orElseThrow().take(WorldClock.day(p.server));
        put(p.server, h);
        CreatureEntity e = messengers.get().remove(t.id());
        if (e != null) WellspringWorld.dismiss(e);
        ItemStack map = MapItem.create(p.serverLevel(), h.x(), h.z(), (byte) 2, true, true);
        MapItemSavedData.addTargetDecoration(map, new BlockPos(h.x(), 64, h.z()), "+", MapDecorationTypes.RED_X);
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Notify.text("civ.hire.map"));
        give(p, map);
        Notify.event(p, "tribe", "civ.hire.taken." + h.work().id(), Math.round(Math.hypot(h.x() - p.getX(), h.z() - p.getZ())), way(p, h));
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    /** Once a minute, for whoever is not there yet. */
    private static void remind(ServerPlayer p, Hire h) {
        double far = Math.hypot(h.x() - p.getX(), h.z() - p.getZ());
        if (far > BEGINS && !walks.get().containsKey(h.id())) Notify.bar(p, Notify.Tone.HINT, "civ.hire.remind." + h.work().id(), Math.round(far), way(p, h));
    }

    // ---- the work ---------------------------------------------------------------------------------------------------

    private static List<ServerPlayer> near(List<ServerPlayer> workers, double x, double z, int reach) {
        return workers.stream().filter(p -> Math.hypot(p.getX() - x, p.getZ() - z) <= reach).toList();
    }

    /** Whoever is with the cart walks it to the next city. Robbers come once, a quarter of the way along. */
    private static void escort(ServerLevel level, Tribe t, Hire h, List<ServerPlayer> workers) {
        MinecraftServer server = level.getServer();
        RivalRoads.Cart cart = RivalRoads.cart(server, UUID.fromString(h.hirer().id())).orElse(null);
        Walk w = walks.get().get(h.id());
        long now = WorldClock.now(server);
        if (w != null && (cart == null || cart.at() == null || cart.leg() != w.leg)) {
            walks.get().remove(h.id());
            EarlyHunters.drop(h.id());
            if (cart == null) tell(server, t, Notify.Tone.DANGER, "civ.hire.cart_lost");
            else if (w.walked >= cart.length() * Contracts.WALKED && now - w.seen <= LATELY) kept(server, t, h);
            else tell(server, t, Notify.Tone.NOTE, "civ.hire.cart_alone");
            return;
        }
        if (cart == null || cart.at() == null || cart.vehicle() == null) return;
        List<ServerPlayer> by = near(workers, cart.vehicle().getX(), cart.vehicle().getZ(), Contracts.NEAR);
        if (w == null) {
            if (by.isEmpty()) return;
            w = new Walk(cart.leg());
            walks.get().put(h.id(), w);
            for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.NEWS, "civ.hire.cart_met");
        }
        if (!by.isEmpty()) {
            if (w.last != null) w.walked += Math.hypot(cart.at().x() - w.last.x(), cart.at().z() - w.last.z());
            w.seen = now;
            if (!w.robbers && w.walked >= cart.length() / 4 && PrimordiaConfig.hostileAllowed(server)) {
                w.robbers = true;
                List<CreatureEntity> crew = cart.crew();
                if (EarlyHunters.start(level, h.id(), cart.vehicle().position(), by.get(0), () -> crew, () -> tell(server, t, Notify.Tone.NEWS, "civ.hire.robbers_beaten")))
                    for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.DANGER, "civ.hire.robbers");
            }
        }
        w.last = cart.at();
    }

    /** The pack at the lair is there while somebody is near, and is whole again if they left it standing. */
    private static void lair(ServerLevel level, Tribe t, Hire h, List<ServerPlayer> workers) {
        List<ServerPlayer> by = near(workers, h.x(), h.z(), BEGINS);
        if (by.isEmpty() || EarlyHunters.out(h.id())) return;
        if (attack(level, t, h, by, () -> kept(level.getServer(), t, h))) for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.DANGER, "civ.hire.lair");
    }

    /** Hunters at the place of work, after whoever of the tribe is there. */
    private static boolean attack(ServerLevel level, Tribe t, Hire h, List<ServerPlayer> by, Runnable beaten) {
        if (!PrimordiaConfig.hostileAllowed(level.getServer()) || !level.isPositionEntityTicking(new BlockPos(h.x(), 64, h.z()))) return false;
        Vec3 at = new Vec3(h.x() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h.x(), h.z()), h.z() + 0.5);
        MinecraftServer server = level.getServer();
        return EarlyHunters.start(level, h.id(), at, by.get(0), () -> near(workers(server, t).stream().filter(p -> p.level() == level && !p.isCreative()).toList(), h.x(), h.z(), BEGINS), beaten);
    }

    /** A night at the waystation, which is put up when somebody first comes. Robbers try it twice. */
    private static void watch(ServerLevel level, Tribe t, Hire h, List<ServerPlayer> workers) {
        MinecraftServer server = level.getServer();
        if (h.y() == Hire.NO_Y && !near(workers, h.x(), h.z(), BEGINS).isEmpty() && level.isLoaded(new BlockPos(h.x(), 64, h.z()))) {
            BlockPos at = new BlockPos(h.x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h.x(), h.z()), h.z());
            if (level.getBlockState(at).canBeReplaced()) level.setBlockAndUpdate(at, Waystations.WAYSTATION.get().defaultBlockState());
            put(server, h.at(at.getY()));
        }
        long night = Contracts.night(WorldClock.dayTime(server));
        Watch w = watches.get().get(h.id());
        if (w != null && w.night != night) {
            watches.get().remove(h.id());
            EarlyHunters.drop(h.id());
            if (w.ticks >= Contracts.NIGHT_TICKS) {
                kept(server, t, h);
                return;
            }
            tell(server, t, Notify.Tone.NOTE, "civ.hire.night_missed");
            w = null;
        }
        List<ServerPlayer> by = night < 0 ? List.of() : near(workers, h.x(), h.z(), Contracts.NEAR);
        if (by.isEmpty()) return;
        if (w == null) {
            w = new Watch(night);
            watches.get().put(h.id(), w);
            for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.NEWS, "civ.hire.night");
        }
        w.ticks += 20;
        if (w.waves < 2 && w.ticks >= (w.waves == 0 ? 1_200 : 5_000) && !EarlyHunters.out(h.id()) && attack(level, t, h, by, () -> tell(server, t, Notify.Tone.NEWS, "civ.hire.robbers_beaten"))) {
            w.waves++;
            for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.DANGER, "civ.hire.robbers");
        }
    }

    /** The tribe conquered a rival. */
    public static void raided(MinecraftServer server, Tribe t, UUID rival) {
        hire(server, t.id()).filter(h -> h.taken() && h.target().filter(rival::equals).isPresent()).ifPresent(h -> kept(server, t, h));
    }

    // ---- the pay ----------------------------------------------------------------------------------------------------

    private static void kept(MinecraftServer server, Tribe was, Hire h) {
        Tribe t = TribeSavedData.get(server).get(was.id()).orElse(null);
        RivalCity c = hirer(server, h).orElse(null);
        if (t == null || c == null || hire(server, t.id()).filter(o -> o.id().equals(h.id())).isEmpty()) return;
        drop(server, t.id());
        Set<UUID> enemies = new LinkedHashSet<>();
        for (RivalCity o : RivalCityData.get(server).all()) if (!o.id().equals(c.id()) && Dealings.atWar(server, c, o)) enemies.add(people(server, o.id()));
        UUID people = people(server, c.id());
        Bank b = bank(server, t.id()).kept(h.work(), people, List.copyOf(enemies));
        change(server, t.id(), b);
        List<ServerPlayer> on = workers(server, t);
        dev.primordia.neoforge.progress.PlayerStats.all(on, dev.primordia.core.journal.LifeStats.Stat.CONTRACTS);
        ServerPlayer first = on.stream().filter(p -> p.getUUID().equals(t.chief())).findFirst().orElse(on.isEmpty() ? null : on.get(0));
        int food = pay(t), stored = Tribes.storeFood(server, t.id(), food);
        if (first != null) {
            if (stored < food) EarlyDeeds.food(first.serverLevel(), first.position(), CreatureDeeds.SCRAPS); // the store is full: some of it to eat now
            if (h.work().tool) {
                ItemStack tool = new ItemStack(tool(first));
                Notify.news(first, Notify.Tone.NEWS, "civ.hire.tool", tool.getHoverName());
                give(first, tool);
            }
            if (h.work().veteran) {
                boolean joined = TribeOffers.fighter(first, t.id(), t.chief(), SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()), "Veteran of " + c.name()) != null;
                Notify.news(first, joined ? Notify.Tone.NEWS : Notify.Tone.NOTE, joined ? "civ.hire.veteran" : "civ.hire.no_room", c.name());
            }
        }
        for (ServerPlayer p : on) Notify.event(p, "tribe", "civ.hire.kept", Civilizations.label(server, c), stored, b.standing().getOrDefault(people, 0), Money.text(b.credits()));
    }

    private static final List<Item> AXES = List.of(Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE);

    /** An axe one tier up from the best tool a player carries, of stone at least and diamond at most. */
    private static Item tool(ServerPlayer p) {
        int best = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++)
            if (p.getInventory().getItem(i).getItem() instanceof TieredItem tool) best = Math.max(best, tier(tool.getTier()));
        return AXES.get(Math.min(AXES.size() - 1, best + 1));
    }

    private static int tier(@Nullable Tier t) {
        return t == Tiers.STONE ? 1 : t == Tiers.IRON ? 2 : t == Tiers.DIAMOND || t == Tiers.NETHERITE ? 3 : 0;
    }

    // ---- test command and tests -------------------------------------------------------------------------------------

    /**
     * Test command: a messenger comes at once with this work, all of it close by. Makes two villages if no city is in
     * reach. Returns what is missing, or empty.
     */
    public static Optional<String> forTests(ServerPlayer p, Work w) {
        return forTests(p, w, 40);
    }

    public static Optional<String> forTests(ServerPlayer p, Work w, int blocks) {
        MinecraftServer server = p.server;
        Tribe t = Tribes.ledBy(p).orElse(null);
        if (t == null || TribeUpgradeData.hasTown(server, t.id())) return Optional.of("Lead a tribe without a town first");
        if (chief(server, t).isEmpty()) return Optional.of("Stand near your Totem first");
        RivalCity c = w == Work.ESCORT ? EarlyCities.forTestsCart(p.serverLevel(), p.blockPosition())
                : RivalCityData.get(server).all().stream().filter(o -> o.dim().equals(t.totem().dim()) && o.distanceTo(t.totem().x(), t.totem().z()) <= Contracts.REACH && hires(server, o)).findFirst()
                .orElseGet(() -> EarlyCities.forTests(p.serverLevel(), p.blockPosition().offset(400, 0, 0)).get(0));
        Optional<RivalTribe> rival = RivalSavedData.get(server).of(t.id()).stream().filter(r -> !r.won()).findFirst();
        if (w == Work.RAID && rival.isEmpty()) return Optional.of("No rival tribe to raid");
        Vec3 ahead = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(blocks));
        int x = w == Work.RAID ? rival.get().camp().x() : (int) Math.floor(ahead.x), z = w == Work.RAID ? rival.get().camp().z() : (int) Math.floor(ahead.z);
        drop(server, t.id());
        Hire h = hire(t, c, w, x, z, w == Work.RAID ? rival.map(RivalTribe::id) : Optional.empty(), WorldClock.day(server));
        put(server, h);
        messenger(server, t, h);
        return Optional.empty();
    }

    public static Optional<CreatureEntity> forTestsMessenger(UUID tribe) {
        return Optional.ofNullable(messengers.get().get(tribe));
    }

    public static void forTestsTake(ServerPlayer p) {
        act(p, forTestsMessenger(Tribes.ledBy(p).orElseThrow().id()).orElseThrow(), TAKE);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}

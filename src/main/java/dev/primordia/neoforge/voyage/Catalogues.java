package dev.primordia.neoforge.voyage;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.ShareCode;
import dev.primordia.core.journal.BodyHistory;
import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Card;
import dev.primordia.core.journal.Catalogue.Fact;
import dev.primordia.core.journal.Catalogue.Kind;
import dev.primordia.core.journal.Catalogue.Shared;
import dev.primordia.core.journal.PlanetPage;
import dev.primordia.core.journal.SpeciesRecord;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.faction.Side;
import dev.primordia.core.species.Species;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.OutfitRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.Outfits;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.WorkData;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.bus.api.IEventBus;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The journal's Catalogue ({@link Catalogue}), server side. Ships, vehicles, outfits, huts and buildings are written
 * down when a player comes near one ({@link #look}); everything else is read from what the world already keeps when the
 * tab is opened: species met, bodies worn, planets landed on, stars charted, empires met, relics found. So a player is
 * only ever sent what they have met or made.
 *
 * <p>The shared shelf holds designs their makers chose to share. A client names a card, never a design: what goes on
 * the shelf is the server's own copy of something that player made. Names pass the server's text filter, as chat does.
 */
public final class Catalogues {
    private Catalogues() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** How often a player's surroundings are looked over, in ticks, and how far. */
    static final int EVERY = 40;
    static final double SHIP_RANGE = 64, OUTFIT_RANGE = 16;
    static final int BUILDING_RANGE = 24, BUILDINGS_AGAIN = 8;

    private static final ServerScoped<Map<UUID, Long>> lastShare = ServerScoped.of(HashMap::new); // memory-only: a minute long
    private static final ServerScoped<Map<UUID, Long>> lastAsked = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long

    private static final ServerScoped<Map<UUID, Long>> lastLook = ServerScoped.perPlayer(HashMap::new); // memory-only: a moment long
    private static final ServerScoped<Map<UUID, net.minecraft.core.GlobalPos>> lastBuildings = ServerScoped.perPlayer(HashMap::new); // memory-only: where buildings were last looked for

    // ---- saved -------------------------------------------------------------------------------------------------

    /** What one player has written down, and their favourites. */
    record Page(Map<String, Card> seen, Set<String> favourites) {
        static final Page EMPTY = new Page(Map.of(), Set.of());
    }

    record Book(Map<UUID, Page> pages, List<Shared> shelf) {
        static final Book EMPTY = new Book(Map.of(), List.of());

        Page of(UUID player) {
            return pages.getOrDefault(player, Page.EMPTY);
        }

        Book with(UUID player, Page p) {
            return new Book(WorldCodecs.with(pages, player, p), shelf);
        }

        Book with(List<Shared> s) {
            return new Book(pages, List.copyOf(s));
        }
    }

    /** World data {@code primordia_catalogue}. */
    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_catalogue";

        private static final Codec<Fact> FACT = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Key").forGetter(Fact::key),
                WorldCodecs.field(Codec.STRING, "Value", "").forGetter(Fact::value)
        ).apply(i, Fact::new));
        static final Codec<Card> CARD = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(Catalogue.Kind::byId, (Catalogue.Kind k) -> k.id, "catalogue kind").fieldOf("Kind").forGetter(Card::kind),
                Codec.STRING.fieldOf("Id").forGetter(Card::id),
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Card::name),
                WorldCodecs.field(Codec.STRING, "Maker", "").forGetter(Card::maker),
                WorldCodecs.field(Codec.STRING, "Where", "").forGetter(Card::where),
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Card::day),
                WorldCodecs.field(Codec.STRING, "Look", "").forGetter(Card::look),
                WorldCodecs.flag("Made").forGetter(Card::made),
                WorldCodecs.field(WorldCodecs.list(FACT), "Facts", List.of()).forGetter(Card::facts)
        ).apply(i, Card::new));
        private static final Codec<Shared> SHARED = RecordCodecBuilder.create(i -> i.group(
                CARD.fieldOf("Card").forGetter(Shared::card),
                Codec.STRING.fieldOf("Owner").forGetter(Shared::owner)
        ).apply(i, Shared::new));
        /** The cards as a list, so the order they were met in is kept. */
        private static final Codec<Page> PAGE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(CARD), "Seen", List.of()).forGetter(p -> List.copyOf(p.seen().values())),
                WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Favourites", List.of()).forGetter(p -> p.favourites().stream().sorted().toList())
        ).apply(i, (seen, liked) -> {
            Map<String, Card> m = new java.util.LinkedHashMap<>();
            seen.forEach(c -> m.put(c.id(), c));
            return new Page(m, Set.copyOf(liked));
        }));
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, PAGE), "Pages", Map.of()).forGetter(Book::pages),
                WorldCodecs.field(WorldCodecs.list(SHARED), "Shelf", List.of()).forGetter(Book::shelf)
        ).apply(i, Book::new));

        public static final WorldStore.Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.CATALOGUE, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- messages ----------------------------------------------------------------------------------------------

    /** Client to server: what a player does on the Catalogue tab, to the card with this id. */
    public record Act(String what, String id) implements CustomPacketPayload {
        public static final String OPEN = "open", FAVOURITE = "favourite", SHARE = "share", REMOVE = "remove", PLAN = "plan", LOOK = "look";
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "catalogue_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), Act::what, ByteBufCodecs.stringUtf8(256), Act::id, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to client: the design code of one card, asked for when it is looked at. */
    public record Look(String id, String code) implements CustomPacketPayload {
        public static final Type<Look> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "catalogue_look"));
        public static final StreamCodec<ByteBuf, Look> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(256), Look::id, ByteBufCodecs.STRING_UTF8, Look::code, Look::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to client: the whole tab, when it is opened and after a change. Design codes are left out: see {@link Look}. */
    public record Pages(CompoundTag pages) implements CustomPacketPayload {
        public static final Type<Pages> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "catalogue"));
        public static final StreamCodec<ByteBuf, Pages> STREAM_CODEC = ByteBufCodecs.COMPOUND_TAG.map(Pages::new, Pages::pages);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(IEventBus modBus) {
        modBus.addListener((net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1");
            r.playToClient(Pages.TYPE, Pages.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.JournalCatalogue.receive(msg.pages())));
            r.playToClient(Look.TYPE, Look.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.JournalCatalogue.receive(msg)));
            r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p && inTime(p, msg)) act(p, msg); }));
        });
        WorldClock.everyPlayer(EVERY, Catalogues::look);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
                net.minecraft.commands.Commands.literal("primordia").requires(s -> s.hasPermission(2)).then(net.minecraft.commands.Commands.literal("shelf")
                        .then(net.minecraft.commands.Commands.literal("clear").then(net.minecraft.commands.Commands.argument("player", net.minecraft.commands.arguments.GameProfileArgument.gameProfile())
                                .executes(c -> {
                                    int n = 0;
                                    for (var who : net.minecraft.commands.arguments.GameProfileArgument.getGameProfiles(c, "player")) n += clear(c.getSource().getServer(), who.getId());
                                    int took = n;
                                    c.getSource().sendSuccess(() -> Notify.text("catalogue.cleared", took), true);
                                    return n;
                                }))))));
    }

    /** An act may send the whole tab back, so a client may not ask faster than a person clicks. */
    private static boolean inTime(ServerPlayer p, Act a) {
        boolean look = a.what().equals(Act.LOOK);
        var asked = (look ? lastLook : lastAsked).get();
        long now = p.server.getTickCount();
        Long last = asked.get(p.getUUID());
        if (last != null && now - last < (look ? 3 : a.what().equals(Act.OPEN) ? 20 : 4)) return false;
        asked.put(p.getUUID(), now);
        return true;
    }

    static void act(ServerPlayer p, Act a) {
        switch (a.what()) {
            case Act.OPEN -> send(p);
            case Act.FAVOURITE -> favourite(p, a.id());
            case Act.SHARE -> share(p, a.id());
            case Act.REMOVE -> remove(p, a.id());
            case Act.PLAN -> plan(p, a.id());
            case Act.LOOK -> find(p, a.id()).ifPresent(c -> Net.send(p, new Look(c.id(), c.look())));
            default -> { }
        }
    }

    static void send(ServerPlayer p) {
        Net.send(p, new Pages(write(p)));
    }

    // ---- writing down what is near -----------------------------------------------------------------------------

    /** Writes a card down for a player, unless they have it. */
    private static void note(ServerPlayer p, Card c) {
        Data d = Data.get(p.server);
        Page page = d.get().of(p.getUUID());
        Map<String, Card> next = Catalogue.remember(page.seen(), c, page.favourites());
        if (next != page.seen()) d.update(b -> b.with(p.getUUID(), new Page(next, page.favourites())));
    }

    /** Looks round a player for ships, vehicles, outfits and buildings they haven't written down. */
    static void look(ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive()) return;
        ServerLevel level = p.serverLevel();
        String where = where(p);
        long day = WorldClock.day(p.server);
        for (ShipEntity s : level.getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(SHIP_RANGE)))
            if (s.isAlive() && (s.getPassengers().contains(p) || p.hasLineOfSight(s))) note(p, ship(s.design(), shipMaker(s), p.getUUID().equals(s.owner()), where, day));
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, p.getBoundingBox().inflate(SHIP_RANGE)))
            if (v.isAlive() && (v.getPassengers().contains(p) || p.hasLineOfSight(v)))
                note(p, vehicle(v.design(), v.town() == null ? "" : townName(p.server, v.town()), ours(p, v.town()) || p.getUUID().equals(v.owner()), where, day));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(OUTFIT_RANGE)))
            if (e.isAlive() && (e == p || p.hasLineOfSight(e))) outfit(e, e == p, where, day).ifPresent(c -> note(p, c));
        // The buildings only again once they have walked on: it goes through every one the world has.
        net.minecraft.core.GlobalPos last = lastBuildings.get().get(p.getUUID());
        if (last != null && last.dimension() == level.dimension() && last.pos().closerThan(p.blockPosition(), BUILDINGS_AGAIN)) return;
        lastBuildings.get().put(p.getUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), p.blockPosition()));
        buildings(p, where, day);
    }

    private static boolean ours(ServerPlayer p, UUID town) {
        return town != null && Voyage.town(p).filter(t -> t.id().equals(town)).isPresent();
    }

    private static void buildings(ServerPlayer p, String where, long day) {
        String dim = p.level().dimension().location().toString();
        for (WorkOrder o : WorkData.get(p.server).board().all())
            if (o.status() == WorkOrder.Status.DONE && o.owner().kind() == Owner.Kind.SETTLEMENT && o.dimension().equals(dim)
                    && o.distanceSq(p.getX(), p.getY(), p.getZ()) < BUILDING_RANGE * BUILDING_RANGE)
                Blueprints.get(o.blueprint()).ifPresent(bp -> note(p, building(o.blueprint(), bp, townName(p.server, o.owner().id()), ours(p, o.owner().id()), where, day)));
        for (var c : RivalCityData.get(p.server).all()) {
            if (!c.dim().equals(dim) || Math.hypot(c.x() - p.getX(), c.z() - p.getZ()) > BUILDING_RANGE || !p.level().isLoaded(new BlockPos(c.x(), p.getBlockY(), c.z()))) continue;
            String palette = dev.primordia.neoforge.civ.TownBuildings.palette(p.level(), new BlockPos(c.x(), p.getBlockY(), c.z()), CityKit.Look.of(c.trait()));
            for (TownBuilding kind : java.util.EnumSet.copyOf(c.buildings().isEmpty() ? List.of(TownBuilding.HOUSE) : c.buildings())) {
                boolean ward = TownForms.wardSized(kind);
                String id = ward || TownForms.plotForm(kind) ? TownForms.id(kind, palette, ward) : kind.blueprint();
                Blueprints.get(id).ifPresent(bp -> note(p, building(id, bp, c.name(), false, where, day)));
            }
        }
    }

    /** Where a player is, as a card says it: a planet's name, a star's in the Deep, else "@" and the dimension. */
    static String where(ServerPlayer p) {
        if (Deep.is(p.level())) return Deep.systemOf(p).map(dev.primordia.core.galaxy.Star::name).orElse("");
        return Planets.at(p.level()).map(Planet::name).orElseGet(() -> "@" + p.level().dimension().location());
    }

    private static String townName(MinecraftServer server, UUID id) {
        return dev.primordia.neoforge.civ.TownSavedData.get(server).get(id).map(dev.primordia.core.civ.Town::name)
                .or(() -> TribeSavedData.get(server).get(id).map(dev.primordia.core.tribe.Tribe::name)).orElse("");
    }

    private static String playerName(MinecraftServer server, UUID id) {
        ServerPlayer on = server.getPlayerList().getPlayer(id);
        if (on != null) return on.getGameProfile().getName();
        return server.getProfileCache() == null ? "" : server.getProfileCache().get(id).map(com.mojang.authlib.GameProfile::getName).orElse("");
    }

    private static String shipMaker(ShipEntity s) {
        if (s.owner() != null) return playerName(s.getServer(), s.owner());
        if (s instanceof EmpireShips.AllyShip a) return Empires.get(a.lender()).map(Empire::name).orElse("");
        return "";
    }

    // ---- the cards ---------------------------------------------------------------------------------------------

    static Card ship(ShipLayout l, String maker, boolean mine, String where, long day) {
        String code = l.encode();
        ShipStats n = ShipStats.of(l);
        return new Card(Kind.SHIP, Catalogue.idOf(Kind.SHIP, code), l.name(), maker, where, day, code, mine, List.of(
                new Fact("class", l.shipClass().name()), new Fact("hull", String.valueOf(n.hull())), new Fact("shield", String.valueOf(n.shield())),
                new Fact("speed", String.valueOf(n.speed())), new Fact("cargo", String.valueOf(n.cargo())), new Fact("seats", String.valueOf(n.seats()))));
    }

    static Card vehicle(VehicleDesign d, String maker, boolean mine, String where, long day) {
        String code = d.encode();
        var n = VehicleRules.stats(d);
        return new Card(Kind.VEHICLE, Catalogue.idOf(Kind.VEHICLE, code), d.name(), maker, where, day, code, mine, List.of(
                new Fact("hull", String.valueOf(n.hull())), new Fact("speed", String.format(java.util.Locale.ROOT, "%.1f", Math.max(n.speed(), n.seaSpeed()))),
                new Fact("cargo", String.valueOf(n.cargo())), new Fact("seats", String.valueOf(n.seats()))));
    }

    private static Card building(String id, Blueprint bp, String maker, boolean mine, String where, long day) {
        boolean hut = dev.primordia.core.tribe.ReefHut.kind(id).isPresent() || java.util.Arrays.stream(HutKind.values()).anyMatch(k -> k.styles().stream().anyMatch(s -> s.blueprint().equals(id)));
        Kind kind = hut ? Kind.HUT : Kind.BUILDING;
        return new Card(kind, kind.id + ":" + id, bp.name(), maker, where, day, id, mine, List.of(new Fact("blocks", String.valueOf(bp.cells().stream().filter(c -> !c.isAir()).count()))));
    }

    static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** The Hide pieces someone wears, two or more: each as "item,colour,bead,grade", with ";" between. */
    static Optional<Card> outfit(LivingEntity e, boolean mine, String where, long day) {
        List<String> worn = new ArrayList<>();
        Map<OutfitRules.Stat, Integer> points = new java.util.EnumMap<>(OutfitRules.Stat.class);
        for (EquipmentSlot slot : WORN) {
            ItemStack s = e.getItemBySlot(slot);
            if (!(s.getItem() instanceof Outfits.OutfitItem)) continue;
            Optional<Outfits.Bead> bead = Outfits.bead(s);
            DyedItemColor dye = s.get(DataComponents.DYED_COLOR);
            worn.add(BuiltInRegistries.ITEM.getKey(s.getItem()) + "," + (dye == null ? "" : Integer.toHexString(dye.rgb() & 0xFFFFFF)) + ","
                    + bead.map(b -> b.stat().id + "," + b.grade()).orElse(","));
            bead.ifPresent(b -> points.merge(b.stat(), b.points(), Integer::sum));
        }
        if (worn.size() < 2) return Optional.empty();
        String look = String.join(";", worn);
        List<Fact> facts = new ArrayList<>(List.of(new Fact("pieces", String.valueOf(worn.size()))));
        points.forEach((stat, n) -> facts.add(new Fact(stat.id, String.valueOf(n))));
        return Optional.of(new Card(Kind.OUTFIT, "outfit:" + e.getUUID(), "", e.getName().getString(), where, day, look, mine, facts));
    }

    private static Card creature(String id, String name, Genome body, String maker, String where, long day, boolean mine, List<Fact> facts) {
        return new Card(Kind.CREATURE, id, name, maker, where, day, ShareCode.encode(body), mine, facts);
    }

    /** Every card of a player's: what is written down, and what the world keeps of what they have met and made. */
    static List<Card> cards(ServerPlayer p) {
        MinecraftServer server = p.server;
        String me = p.getGameProfile().getName();
        long day = WorldClock.day(server);
        // Designs that may be out of sight: the hangar and the vehicles in the garage and on the town's shelf.
        Voyage.Data v = Voyage.Data.get(server);
        v.ship(p.getUUID()).ifPresent(r -> note(p, ship(r.design(), me, true, "", day)));
        for (Hangars.Stowed s : v.away.getOrDefault(p.getUUID(), List.of())) note(p, ship(s.ship().design(), me, true, "", day));
        VehicleSavedData.get(server).garage(p.getUUID()).forEach(e -> e.design().ifPresent(d -> note(p, vehicle(d, me, true, "", day))));
        Voyage.town(p).ifPresent(t -> VehicleSavedData.get(server).shelf(t.id()).forEach(e -> e.design().ifPresent(d -> note(p, vehicle(d, e.author().isEmpty() ? t.name() : e.author(), true, "", day)))));
        List<Card> out = new ArrayList<>(Data.get(server).get().of(p.getUUID()).seen().values());

        var journal = Journals.get(p);
        for (BodyHistory.Entry b : journal.bodies()) {
            Card c = creature("", b.body().name(), b.body(), me, "", b.day(), true, List.of(new Fact("parts", String.valueOf(b.body().parts().size()))));
            String id = Catalogue.idOf(Kind.CREATURE, c.look());
            if (out.stream().noneMatch(o -> o.id().equals(id))) out.add(new Card(c.kind(), id, c.name(), c.maker(), c.where(), c.day(), c.look(), true, c.facts()));
        }
        SpeciesRegistry species = SpeciesRegistry.get(server);
        Map<String, Genome> bodies = Journals.metBodies(p);
        journal.species().forEach((id, rec) -> {
            Genome body = bodies.get(id);
            if (body == null) return;
            String maker = species.find(id).flatMap(Species::founder).map(f -> playerName(server, f)).orElse("");
            out.add(creature("creature:" + id, rec.name(), body, maker, place(rec.seen()), rec.firstMetDay(), false, List.of(
                    new Fact("parts", String.valueOf(body.parts().size())), new Fact("befriended", String.valueOf(rec.befriended())), new Fact("hunted", String.valueOf(rec.hunted())))));
        });

        for (PlanetPage.Entry e : PlanetLife.page(p).planets())
            out.add(new Card(Kind.PLANET, "planet:" + e.id(), e.name(), "", Landings.star(server, e.id()).map(dev.primordia.core.galaxy.Star::name).orElse(""), -1,
                    Landings.colours(server, e.id()), false, List.of(new Fact("firsts", e.done() + " / " + e.lines().size()), new Fact("cover", e.cover() + "%"))));
        Galaxies.Data stars = Galaxies.Data.get(server);
        for (int a : new java.util.TreeSet<>(stars.charted(Galaxies.team(p)))) Galaxies.galaxy(server).star(a).ifPresent(s -> {
            var first = stars.first(a);
            out.add(new Card(Kind.STAR, "star:" + a, s.name(), first.map(Galaxies.First::player).orElse(""), "", first.map(Galaxies.First::day).orElse(-1L), s.kind().id, false,
                    List.of(new Fact("star", s.kind().id), new Fact("planets", String.valueOf(dev.primordia.core.galaxy.StarSystem.of(s).worlds().size())))));
        });
        UUID town = Voyage.town(p).map(dev.primordia.core.civ.Town::id).orElse(null);
        CompoundTag empires = Empires.chart(p).getCompound("Empires");
        for (String id : empires.getAllKeys()) {
            CompoundTag t = empires.getCompound(id);
            Empire e = Empires.get(id).orElse(null);
            // The map marks the Gloam met from the start; here a town must truly have dealt with them.
            if (e == null || town == null || !Relations.ledger(server).known(Side.town(town), Empire.side(id))) continue;
            out.add(new Card(Kind.EMPIRE, "empire:" + id, e.name(), "", "", -1, ShareCode.encode(EmpireRealms.body(p.serverLevel(), id)), false,
                    List.of(new Fact("temper", e.temperament().name()), new Fact("standing", String.valueOf(t.getInt("Meter"))))));
        }
        RelicHunt.found(p).forEach((id, where) -> out.add(new Card(Kind.RELIC, "relic:" + id, "", "", where, -1, id, false)));
        return out;
    }

    private static String place(SpeciesRecord.Sighting s) {
        return !s.known() ? "" : Planets.get(s.dimension()).map(Planet::name).orElse("@" + s.dimension());
    }

    // ---- favourites and the shelf ------------------------------------------------------------------------------

    static void favourite(ServerPlayer p, String id) {
        Data d = Data.get(p.server);
        Page page = d.get().of(p.getUUID());
        // Taking one off always works; only a card they can see may be put on.
        if (!page.favourites().contains(id) && find(p, id).isEmpty()) return;
        d.update(b -> b.with(p.getUUID(), new Page(page.seen(), Catalogue.toggle(page.favourites(), id))));
        send(p);
    }

    /** A card this player may see: one they made, else one on the shelf (under its clean name), else one they have met. */
    private static Optional<Card> find(ServerPlayer p, String id) {
        Optional<Card> own = cards(p).stream().filter(c -> c.id().equals(id)).findFirst();
        return own.filter(Card::made).or(() -> !shelfOn() ? Optional.empty()
                : Data.get(p.server).get().shelf().stream().map(Shared::card).filter(c -> c.id().equals(id)).findFirst()).or(() -> own);
    }

    static boolean shelfOn() {
        return PrimordiaConfig.get(PrimordiaConfig.SHARED_SHELF);
    }

    /** Puts one of a player's own designs on the shelf. Returns why not, if it can't be. */
    static Optional<Catalogue.Refusal> share(ServerPlayer p, String id) {
        long now = p.server.overworld().getGameTime();
        Card mine = cards(p).stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
        String me = p.getUUID().toString();
        long since = Optional.ofNullable(lastShare.get().get(p.getUUID())).map(t -> now - t).orElse(Long.MAX_VALUE);
        Optional<Catalogue.Refusal> no = Catalogue.refusal(shelfOn(), mine, me, Data.get(p.server).get().shelf(), since);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "catalogue.refused." + no.get().name().toLowerCase(java.util.Locale.ROOT), Catalogue.SHARED_EACH);
            return no;
        }
        lastShare.get().put(p.getUUID(), now);
        String author = p.getGameProfile().getName();
        p.getTextFilter().processStreamMessage(mine.name()).thenAcceptAsync(f -> {
            Card out = named(mine, f.filteredOrEmpty(), author);
            // Looked at again: the filter may take a while, and the shelf may have changed.
            Data d = Data.get(p.server);
            if (Catalogue.refusal(shelfOn(), mine, me, d.get().shelf(), Long.MAX_VALUE).isPresent()) return;
            d.update(b -> b.with(Catalogue.shelve(b.shelf(), new Shared(out, me))));
            Notify.bar(p, Notify.Tone.NEWS, "catalogue.shared", out.name());
            send(p);
        }, p.server);
        return Optional.empty();
    }

    /** A card as the shelf shows it: under a clean name, in its share code too, and without where it was. */
    private static Card named(Card c, String filtered, String author) {
        String name = GenomeEdits.cleanName(filtered, author);
        String look = switch (c.kind()) {
            case SHIP -> ShipLayout.decode(c.look()).map(l -> l.withName(name).encode()).orElse("");
            case VEHICLE -> VehicleDesign.decode(c.look()).map(d -> d.withName(name).encode()).orElse("");
            default -> c.look();
        };
        return new Card(c.kind(), c.id(), name, author, "", c.day(), look, false, c.facts());
    }

    /** A creature on the shelf: what it is called, who shared it and under which name. */
    public record Design(String id, String name, UUID owner, String maker, Genome body) {}

    /** The creatures that others have put on the shelf. None while it is off. */
    public static List<Design> creatures(MinecraftServer server, UUID but) {
        if (!shelfOn()) return List.of();
        List<Design> out = new ArrayList<>();
        for (Shared s : Data.get(server).get().shelf()) {
            if (s.card().kind() != Kind.CREATURE || s.owner().equals(but.toString())) continue;
            try {
                UUID owner = UUID.fromString(s.owner()), id = UUID.nameUUIDFromBytes(("primordia:shelf:" + s.card().id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ShareCode.apply(s.card().look(), dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(owner)).ifPresent(g -> out.add(new Design(s.card().id(), s.card().name(), owner, s.card().maker(),
                        new Genome(g.format(), id, s.card().name(), owner, g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), 0, g.build()))));
            } catch (IllegalArgumentException e) {
                LOG.warn("Nobody knows who shared {}", s.card().id());
            }
        }
        return out;
    }

    /** Takes everything a player shared off the shelf. Returns how many. */
    static int clear(MinecraftServer server, UUID owner) {
        Data d = Data.get(server);
        int before = d.get().shelf().size();
        d.update(b -> b.with(b.shelf().stream().filter(s -> !s.owner().equals(owner.toString())).toList()));
        return before - d.get().shelf().size();
    }

    static boolean remove(ServerPlayer p, String id) {
        Data d = Data.get(p.server);
        Shared s = d.get().shelf().stream().filter(x -> x.card().id().equals(id)).findFirst().orElse(null);
        if (s == null || !Catalogue.mayRemove(s, p.getUUID().toString(), p.hasPermissions(2))) return false;
        d.update(b -> b.with(b.shelf().stream().filter(x -> x != s).toList()));
        if (!s.owner().equals(p.getUUID().toString()))
            LOG.info("{} took {} (by {}) off the shared shelf", p.getGameProfile().getName(), id, s.card().maker());
        Notify.bar(p, Notify.Tone.NOTE, "catalogue.unshared", s.card().name());
        send(p);
        return true;
    }

    /** Writes a ship they made, or one from the shelf, on a sheet of the player's paper, under its maker's name. */
    static boolean plan(ServerPlayer p, String id) {
        Optional<Card> c = shelfOn() ? Data.get(p.server).get().shelf().stream().map(Shared::card).filter(x -> x.id().equals(id)).findFirst() : Optional.empty();
        c = c.or(() -> cards(p).stream().filter(x -> x.id().equals(id) && x.made()).findFirst());
        return c.filter(x -> x.kind() == Kind.SHIP).map(x -> ShipPlans.write(p, x.look(), x.maker())).orElse(false);
    }

    // ---- over the network --------------------------------------------------------------------------------------

    private static CompoundTag write(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        List<Card> cards = cards(p);
        t.put("Cards", list(cards));
        ListTag liked = new ListTag();
        Data.get(p.server).get().of(p.getUUID()).favourites().forEach(f -> liked.add(net.minecraft.nbt.StringTag.valueOf(f)));
        t.put("Favourites", liked);
        t.putBoolean("ShelfOn", shelfOn());
        t.putBoolean("Operator", p.hasPermissions(2));
        List<Shared> shelf = shelfOn() ? Data.get(p.server).get().shelf() : List.of();
        // "Made" on a shelf card means it is this player's to take down.
        t.put("Shelf", list(shelf.stream().map(s -> new Card(s.card().kind(), s.card().id(), s.card().name(), s.card().maker(), "", s.card().day(), s.card().look(),
                s.owner().equals(p.getUUID().toString()), s.card().facts())).toList()));
        return t;
    }

    /** Whether a kind is drawn from a design's code. */
    public static boolean coded(Kind k) {
        return k.design || k == Kind.EMPIRE;
    }

    private static ListTag list(List<Card> cards) {
        ListTag out = new ListTag();
        // Codes run to thousands of letters each, and one message may only be so long: a card's comes when it is opened.
        for (Card c : cards) Data.CARD.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, coded(c.kind()) ? c.withLook("") : c).result().ifPresent(out::add);
        return out;
    }

    public static List<Card> read(CompoundTag t, String list) {
        List<Card> out = new ArrayList<>();
        for (Tag x : t.getList(list, Tag.TAG_COMPOUND)) Data.CARD.parse(net.minecraft.nbt.NbtOps.INSTANCE, x).result().ifPresent(out::add);
        return out;
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static List<Card> forTestsCards(ServerPlayer p) {
        return cards(p);
    }

    public static CompoundTag forTestsPage(ServerPlayer p) {
        return write(p);
    }

    public static void forTestsAct(ServerPlayer p, String what, String id) {
        act(p, new Act(what, id));
    }

    public static void forTestsLook(ServerPlayer p) {
        look(p);
    }

    /** Fills the shelf with this design, over and over, as other players' (or puts back what was there). */
    public static List<Shared> forTestsShelf(MinecraftServer server, List<Shared> next) {
        List<Shared> was = Data.get(server).get().shelf();
        Data.get(server).update(b -> b.with(next));
        return was;
    }

    public static int forTestsClear(MinecraftServer server, UUID owner) {
        return clear(server, owner);
    }

    public static Optional<String> forTestsCode(ServerPlayer p, String id) {
        return find(p, id).map(Card::look);
    }

    public static void forTestsRested(ServerPlayer p) {
        lastShare.get().remove(p.getUUID());
    }
}

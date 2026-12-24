package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.AnthemPayloads;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.level.NoteBlockEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's anthem ({@link Anthem}): written at the Hall, or played in on note blocks at an Anthem Stand. It is heard round
 * the Hall when the bell rings, a festival opens, a member comes home after a day away or a city joins, and in the cities
 * the town holds at dawn. Its vehicles sound the first notes as a horn. A rival city nobody holds plays one of its own, at
 * dawn and when a player first comes by that day. One place plays at most once in five minutes.
 */
public final class Anthems {
    private Anthems() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    public static final DeferredBlock<AnthemStandBlock> ANTHEM_STAND = BLOCKS.register("anthem_stand",
            () -> new AnthemStandBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f, 3f).sound(SoundType.WOOD).ignitedByLava().noOcclusion()));
    public static final DeferredItem<BlockItem> ANTHEM_STAND_ITEM = ITEMS.register("anthem_stand", () -> new BlockItem(ANTHEM_STAND.get(), new Item.Properties()));

    /** How near a stand a note block must be to be heard, and how long the stand waits for the next note, in ticks. */
    private static final int STAND_REACH = 8, STAND_WAIT = 100, FIRST_WAIT = 600;
    /** A vehicle sounds its horn at most once in this many ticks. */
    private static final int HORN_GAP = 600;
    private static final int LOOK = 100;

    /** What a town has written, and who wrote it. */
    public record Tune(String line, String by) {
        static final Codec<Tune> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.STRING, "Tune", "").forGetter(Tune::line),
                WorldCodecs.field(Codec.STRING, "By", "").forGetter(Tune::by)
        ).apply(i, Tune::new));
    }

    /** @param home when each player was last at their town's Hall, by the game's clock */
    public record Book(Map<UUID, Tune> towns, Map<UUID, Long> home) {
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Tune.CODEC), "Towns", Map.<UUID, Tune>of()).forGetter(Book::towns),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "Home", Map.<UUID, Long>of()).forGetter(Book::home)
        ).apply(i, Book::new));
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_anthems";
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.ANTHEMS, Book.CODEC, () -> new Book(Map.of(), Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** A stand that listens for its writer: the notes so far. */
    private static final class Listening {
        final UUID town;
        final ServerLevel level;
        final BlockPos stand;
        final List<Anthem.Strike> strikes = new ArrayList<>();
        Anthem.Voice voice = Anthem.Voice.HARP;
        long until;

        Listening(UUID town, ServerLevel level, BlockPos stand, long until) {
            this.town = town;
            this.level = level;
            this.stand = stand;
            this.until = until;
        }
    }

    private static final ServerScoped<Map<UUID, Listening>> listening = ServerScoped.perPlayer(HashMap::new); // memory-only: a tune being played in
    private static final ServerScoped<Map<UUID, Long>> played = ServerScoped.of(HashMap::new); // memory-only: when each place last played, for five minutes
    private static final ServerScoped<Map<UUID, Long>> horns = ServerScoped.of(HashMap::new); // memory-only: when each vehicle last sounded its horn
    private static final ServerScoped<Map<UUID, Long>> dawns = ServerScoped.of(HashMap::new); // memory-only: the day each city last played its dawn tune or greeted someone

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(ANTHEM_STAND_ITEM.get());
        });
        NeoForge.EVENT_BUS.addListener(Anthems::struck);
        WorldClock.every(10, Anthems::listenOn);
        WorldClock.every(LOOK, Anthems::cities);
        WorldClock.everyPlayer(LOOK, Anthems::comesHome);
    }

    public static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_ANTHEMS);
    }

    // ---- whose tune ---------------------------------------------------------------------------------------------

    public static Optional<Anthem> of(MinecraftServer server, UUID town) {
        return Optional.ofNullable(Data.get(server).get().towns().get(town)).flatMap(t -> Anthem.decode(t.line()));
    }

    /** Whether the town has one that is played. */
    public static boolean has(MinecraftServer server, UUID town) {
        return on() && of(server, town).isPresent();
    }

    /** Who wrote it. */
    public static Optional<String> writer(MinecraftServer server, UUID town) {
        return has(server, town) ? Optional.of(Data.get(server).get().towns().get(town).by()) : Optional.empty();
    }

    /** What a city plays: its holder's, or its own while nobody holds it or its holder has none. */
    public static Anthem ofCity(MinecraftServer server, RivalCity c) {
        return RivalCities.holder(server, c.id()).flatMap(t -> of(server, t)).orElseGet(() -> Anthem.ofCity(c.id().getLeastSignificantBits(), c.trait()));
    }

    // ---- writing it ---------------------------------------------------------------------------------------------

    /** The town whose tune this player may read here: the Hall's own, or at a stand the player's. */
    private static Optional<Town> at(ServerPlayer p, BlockPos pos) {
        if (p.distanceToSqr(pos.getCenter()) > (double) TownRules.USE_RANGE * TownRules.USE_RANGE) return Optional.empty();
        Optional<Town> own = RivalCities.townOf(p.server, p.getUUID());
        if (p.level().getBlockState(pos).is(ANTHEM_STAND.get())) return own;
        return p.level().getBlockEntity(pos) instanceof TownHallBlockEntity hall ? own.filter(t -> hall.town().filter(t.id()::equals).isPresent()) : Optional.empty();
    }

    /** Opens the anthem's screen at the player's Hall or a stand. */
    public static void open(ServerPlayer p, BlockPos pos) {
        if (!on()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.anthem.off");
            return;
        }
        Optional<Town> t = at(p, pos);
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.anthem.no_town");
            return;
        }
        Anthem now = of(p.server, t.get().id()).orElseGet(Anthem::blank);
        Net.send(p, new AnthemPayloads.Open(pos, t.get().name(), now.encode(), writer(p.server, t.get().id()).orElse(""),
                Roles.may(p.server, t.get(), p.getUUID(), TownRoles.Act.BUILD), p.level().getBlockState(pos).is(ANTHEM_STAND.get())));
    }

    /** Keeps a tune as the town's, if the player may ring its bell. */
    public static boolean write(ServerPlayer p, BlockPos pos, String line) {
        Optional<Town> t = on() ? at(p, pos) : Optional.empty();
        if (t.isEmpty() || !Roles.check(p, t.get(), TownRoles.Act.BUILD)) return false;
        Optional<Anthem> a = Anthem.decode(line);
        if (a.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.anthem.too_short", Anthem.LEAST);
            return false;
        }
        keep(p, t.get(), a.get());
        return true;
    }

    private static void keep(ServerPlayer p, Town t, Anthem a) {
        String who = p.getGameProfile().getName();
        Data.get(p.server).update(b -> new Book(WorldCodecs.with(b.towns(), t.id(), new Tune(a.encode(), who)), b.home()));
        Notify.newsAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NEWS, "civ.anthem.written", who, t.name());
    }

    // ---- playing it in ------------------------------------------------------------------------------------------

    /** The stand listens: the next note blocks struck near it are the tune. */
    public static boolean listen(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = on() && p.level().getBlockState(pos).is(ANTHEM_STAND.get()) ? at(p, pos) : Optional.empty();
        if (t.isEmpty() || !Roles.check(p, t.get(), TownRoles.Act.BUILD)) return false;
        listening.get().put(p.getUUID(), new Listening(t.get().id(), p.serverLevel(), pos.immutable(), WorldClock.now(p.server) + FIRST_WAIT));
        Notify.news(p, Notify.Tone.HINT, "civ.anthem.listening", Anthem.LEAST, Anthem.STEPS, STAND_REACH);
        return true;
    }

    private static void struck(NoteBlockEvent.Play e) {
        if (!(e.getLevel() instanceof ServerLevel level) || listening.get().isEmpty() || !e.getInstrument().isTunable()) return;
        for (var l : List.copyOf(listening.get().entrySet())) {
            Listening s = l.getValue();
            if (s.level != level || !s.stand.closerThan(e.getPos(), STAND_REACH + 0.5)) continue;
            long now = WorldClock.now(level.getServer());
            if (s.strikes.isEmpty()) s.voice = Anthem.Voice.byId(e.getInstrument().getSerializedName()).orElse(Anthem.Voice.HARP);
            s.strikes.add(new Anthem.Strike(e.getVanillaNoteId(), now));
            s.until = now + STAND_WAIT;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(l.getKey());
            if (p != null) Notify.bar(p, Notify.Tone.PLAIN, "civ.anthem.heard", s.strikes.size(), Anthem.STEPS);
            if (s.strikes.size() >= Anthem.STEPS) finish(level.getServer(), l.getKey(), s);
        }
    }

    private static void listenOn(MinecraftServer server) {
        if (listening.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (var l : List.copyOf(listening.get().entrySet())) if (now >= l.getValue().until) finish(server, l.getKey(), l.getValue());
    }

    private static void finish(MinecraftServer server, UUID player, Listening s) {
        listening.get().remove(player);
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        Optional<Town> t = TownSavedData.get(server).get(s.town);
        if (p == null || t.isEmpty() || !Roles.may(server, t.get(), player, TownRoles.Act.BUILD)) return;
        Optional<Anthem> a = Anthem.played(s.strikes, s.voice, of(server, s.town).orElseGet(Anthem::blank));
        if (a.isPresent()) keep(p, t.get(), a.get());
        else Notify.news(p, Notify.Tone.NOTE, "civ.anthem.too_few", s.strikes.size(), Anthem.LEAST);
    }

    // ---- playing it out -----------------------------------------------------------------------------------------

    /** Plays a town's anthem at its Hall. Nothing if it has none, or played in the last five minutes. */
    public static boolean play(MinecraftServer server, UUID town) {
        Optional<Town> t = TownSavedData.get(server).get(town);
        Optional<Anthem> a = of(server, town);
        ServerLevel level = t.map(x -> Towns.levelOf(server, x)).orElse(null);
        return level != null && a.isPresent() && sound(level, town, Towns.hallOf(t.get()), a.get());
    }

    private static boolean sound(ServerLevel level, UUID place, BlockPos pos, Anthem a) {
        if (!on()) return false;
        long now = WorldClock.now(level.getServer());
        Long last = played.get().get(place);
        if (last != null && now - last < Anthem.GAP) return false;
        played.get().put(place, now);
        send(level, pos, new AnthemPayloads.Play(place, pos, a.encode(), false));
        return true;
    }

    private static void send(ServerLevel level, BlockPos pos, AnthemPayloads.Play msg) {
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(pos, Anthem.RANGE)) Net.send(p, msg);
    }

    /** Someone takes a vehicle's helm: it sounds its town's first notes. */
    public static boolean horn(VehicleEntity v) {
        if (!(v.level() instanceof ServerLevel level) || v.town() == null || !on()) return false;
        Optional<Anthem> a = of(level.getServer(), v.town());
        long now = WorldClock.now(level.getServer());
        horns.get().values().removeIf(at -> now - at >= HORN_GAP);
        if (a.isEmpty() || horns.get().putIfAbsent(v.getUUID(), now) != null) return false;
        send(level, v.blockPosition(), new AnthemPayloads.Play(v.town(), v.blockPosition(), a.get().encode(), true));
        return true;
    }

    // ---- coming home, and the cities ----------------------------------------------------------------------------

    /** Keeps when a member was last by their Hall, and plays them in after a day away. */
    private static void comesHome(ServerPlayer p) {
        if (!on()) return;
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || !Towns.dim(p.level()).equals(t.get().hall().dim()) || !Towns.hallOf(t.get()).closerThan(p.blockPosition(), Anthem.RANGE)) return;
        long now = WorldClock.now(p.server);
        Long before = Data.get(p.server).get().home().get(p.getUUID());
        // Written once a minute at most, so that standing at home doesn't save the file over and over.
        if (before == null || now - before >= 1200) Data.get(p.server).update(b -> new Book(b.towns(), WorldCodecs.with(b.home(), p.getUUID(), now)));
        if (before != null && now - before >= Anthem.AWAY) play(p.server, t.get().id());
    }

    /** Each city with someone near plays once a day: at dawn, or, one that nobody holds, when the first of them comes by. */
    private static void cities(MinecraftServer server) {
        if (!on() || server.getPlayerList().getPlayers().isEmpty()) return;
        long time = Math.floorMod(WorldClock.dayTime(server), 24_000L), day = WorldClock.day(server);
        boolean dawn = time < 2 * LOOK;
        for (RivalCity c : RivalCityData.get(server).all()) {
            if (!c.placed()) continue;
            boolean held = RivalCities.holder(server, c.id()).isPresent();
            Long last = dawns.get().get(c.id());
            if (last != null && last == day || held && !dawn || Sieges.on(server, c.id()).isPresent()) continue;
            BlockPos at = new BlockPos(c.x(), c.y(), c.z());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!Towns.dim(p.level()).equals(c.dim()) || !p.blockPosition().closerThan(at, Anthem.RANGE)) continue;
                dawns.get().put(c.id(), day);
                sound(p.serverLevel(), c.id(), at, ofCity(server, c));
                break;
            }
        }
    }

    /** Forgets when each place last played. For tests. */
    public static void forTestsQuiet() {
        played.get().clear();
        horns.get().clear();
        dawns.get().clear();
    }
}

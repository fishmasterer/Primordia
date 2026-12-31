package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Transitions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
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
 * The Unity Spire (unity-spire-design.md). A town building with a Spire Stone at its foot and a banner hook for each
 * city on the town's Atlas. Banners hang themselves as cities join and come down as they leave; the leader raises the
 * last one at the Stone once the count is full, which ends the Civilization stage for good.
 */
public final class Spire {
    private Spire() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<SpireStoneBlock> SPIRE_STONE = BLOCKS.register("spire_stone",
            () -> new SpireStoneBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(-1f, 3600000f).sound(SoundType.STONE)
                    .lightLevel(s -> 7).noLootTable()));
    public static final DeferredItem<BlockItem> SPIRE_STONE_ITEM = ITEMS.register("spire_stone",
            () -> new BlockItem(SPIRE_STONE.get(), new Item.Properties()));

    /** The advancement for raising the last banner. */
    public static final String RAISED = "stages/spire";

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        WorldClock.every(200, Spire::tick);
        Endings.register();
        EndingChoice.register();
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    /** Where a town's Spire Stone stands. */
    public record Stone(String dim, BlockPos pos) {}

    /** What the way a town's stage ended has given it since ({@link dev.primordia.neoforge.voyage.EndingGifts}). */
    public static final class Gifts {
        private final Runnable dirty;
        /** The cities its last act took. */
        private final java.util.Set<UUID> taken = new java.util.HashSet<>();
        private final Map<UUID, Integer> flown = new HashMap<>();
        private boolean padPaid, welcomed;

        private Gifts(Runnable dirty) { this.dirty = dirty; }

        public java.util.Set<UUID> taken() { return java.util.Collections.unmodifiableSet(taken); }

        public void take(java.util.Collection<UUID> cities) { if (taken.addAll(cities)) dirty.run(); }

        public boolean padPaid() { return padPaid; }

        public void payPad() {
            padPaid = true;
            dirty.run();
        }

        public boolean welcomed() { return welcomed; }

        public void welcome() {
            welcomed = true;
            dirty.run();
        }

        /** How many flights an ally's ship has gone along on with this pilot. */
        public int flown(UUID pilot) { return flown.getOrDefault(pilot, 0); }

        public void fly(UUID pilot) {
            flown.merge(pilot, 1, Integer::sum);
            dirty.run();
        }

        private boolean none() { return taken.isEmpty() && flown.isEmpty() && !padPaid && !welcomed; }

        private CompoundTag save() {
            CompoundTag g = new CompoundTag(), f = new CompoundTag();
            ListTag l = new ListTag();
            taken.stream().map(UUID::toString).sorted().forEach(id -> l.add(net.minecraft.nbt.StringTag.valueOf(id)));
            if (!l.isEmpty()) g.put("Taken", l);
            flown.forEach((id, n) -> f.putInt(id.toString(), n));
            if (!f.isEmpty()) g.put("Flown", f);
            if (padPaid) g.putBoolean("Pad", true);
            if (welcomed) g.putBoolean("Welcomed", true);
            return g;
        }

        private void load(CompoundTag g) {
            for (Tag t : g.getList("Taken", Tag.TAG_STRING)) taken.add(UUID.fromString(t.getAsString()));
            CompoundTag f = g.getCompound("Flown");
            for (String k : f.getAllKeys()) flown.put(UUID.fromString(k), f.getInt(k));
            padPaid = g.getBoolean("Pad");
            welcomed = g.getBoolean("Welcomed");
        }
    }

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Stone> stones = new HashMap<>();
        /** The world day each town raised its last banner. Never cleared: the ending latches. */
        final Map<UUID, Long> raised = new HashMap<>();
        /** Towns whose allies' offer of a union has been told ({@link Union}). */
        final java.util.Set<UUID> offered = new java.util.HashSet<>();
        /** How each town's stage ended; none for one that ended before this was kept ({@link Endings#old}). */
        final Map<UUID, Ending> endings = new HashMap<>();
        /** Which ending a town's leader has said it works toward; its goal line reads it ({@link EndingChoice}). */
        final Map<UUID, Ending> aims = new HashMap<>();
        /** Members who were away when it ended, and have not been told yet. */
        final Map<UUID, java.util.Set<UUID>> absent = new HashMap<>();

        final Map<UUID, Gifts> gifts = new HashMap<>();

        public Gifts gifts(UUID town) { return gifts.computeIfAbsent(town, k -> new Gifts(this::setDirty)); }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_spire");
        }

        public Optional<Stone> stone(UUID town) {
            return Optional.ofNullable(stones.get(town));
        }

        public boolean raised(UUID town) {
            return raised.containsKey(town);
        }

        void told(UUID town, UUID member) {
            java.util.Set<UUID> left = absent.get(town);
            if (left == null || !left.remove(member)) return;
            if (left.isEmpty()) absent.remove(town);
            setDirty();
        }

        /** Forgets a town (tests, a disbanded town). */
        public void forget(UUID town) {
            if (stones.remove(town) != null | raised.remove(town) != null | offered.remove(town) | endings.remove(town) != null | aims.remove(town) != null | absent.remove(town) != null | gifts.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            stones.forEach((town, s) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Town", town);
                e.putString("Dim", s.dim());
                e.putLong("Pos", s.pos().asLong());
                list.add(e);
            });
            tag.put("Stones", list);
            CompoundTag r = new CompoundTag();
            raised.forEach((town, day) -> r.putLong(town.toString(), day));
            tag.put("Raised", r);
            ListTag o = new ListTag();
            for (UUID town : offered) o.add(net.minecraft.nbt.StringTag.valueOf(town.toString()));
            if (!o.isEmpty()) tag.put("Offered", o);
            CompoundTag how = new CompoundTag(), away = new CompoundTag();
            endings.forEach((town, e) -> how.putString(town.toString(), e.id));
            tag.put("Endings", how);
            CompoundTag aim = new CompoundTag();
            aims.forEach((town, e) -> aim.putString(town.toString(), e.id));
            if (!aim.isEmpty()) tag.put("Aims", aim);
            absent.forEach((town, ids) -> {
                ListTag l = new ListTag();
                for (UUID id : ids) l.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
                away.put(town.toString(), l);
            });
            if (!away.isEmpty()) tag.put("Absent", away);
            CompoundTag given = new CompoundTag();
            gifts.forEach((town, g) -> { if (!g.none()) given.put(town.toString(), g.save()); });
            if (!given.isEmpty()) tag.put("Gifts", given);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SPIRE);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SPIRE);
            Data d = new Data();
            for (Tag t : tag.getList("Stones", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.stones.put(e.getUUID("Town"), new Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))));
            }
            CompoundTag r = tag.getCompound("Raised");
            for (String k : r.getAllKeys()) d.raised.put(UUID.fromString(k), r.getLong(k));
            for (Tag t : tag.getList("Offered", Tag.TAG_STRING)) d.offered.add(UUID.fromString(t.getAsString()));
            CompoundTag how = tag.getCompound("Endings"), away = tag.getCompound("Absent"), aim = tag.getCompound("Aims");
            for (String k : aim.getAllKeys()) Ending.byId(aim.getString(k)).ifPresent(e -> d.aims.put(UUID.fromString(k), e));
            for (String k : how.getAllKeys()) Ending.byId(how.getString(k)).ifPresent(e -> d.endings.put(UUID.fromString(k), e));
            for (String k : away.getAllKeys()) for (Tag t : away.getList(k, Tag.TAG_STRING)) d.absent.computeIfAbsent(UUID.fromString(k), x -> new java.util.HashSet<>()).add(UUID.fromString(t.getAsString()));
            CompoundTag given = tag.getCompound("Gifts");
            for (String k : given.getAllKeys()) d.gifts(UUID.fromString(k)).load(given.getCompound(k));
            return d;
        }
    }

    // ---- the stone ----------------------------------------------------------------------------------------------

    /** The town whose land a block stands on. */
    static Optional<Town> townAt(ServerLevel level, BlockPos pos) {
        return Claims.ownerAt(level.getServer(), level.dimension(), pos)
                .filter(c -> c.kind().equals(Claimant.SETTLEMENT))
                .flatMap(c -> TownSavedData.get(level.getServer()).get(c.id()));
    }

    static void placed(ServerLevel level, BlockPos pos) {
        townAt(level, pos).ifPresent(t -> {
            Data d = Data.get(level.getServer());
            d.stones.put(t.id(), new Stone(level.dimension().location().toString(), pos.immutable()));
            d.setDirty();
        });
    }

    static void removed(ServerLevel level, BlockPos pos) {
        Data d = Data.get(level.getServer());
        String dim = level.dimension().location().toString();
        if (d.stones.values().removeIf(s -> s.dim().equals(dim) && s.pos().equals(pos))) d.setDirty();
    }

    // ---- the count ----------------------------------------------------------------------------------------------

    /** One hook's banner: whose it is, the city's colour, and the mark of how it joined. */
    public record Banner(UUID city, SpireRules.Hook hook, int colour, SpireRules.Mark mark) {}

    /** A banner for each city on the town's Atlas, in Atlas order. */
    public static List<Banner> banners(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<Banner> out = new ArrayList<>();
        for (UUID id : data.stageAtlas(t.id())) {
            if (dev.primordia.neoforge.civ.rival.FreeCities.is(server, id)) continue; // the contested middle never counts (research 13.5)
            Optional<RivalCity> c = data.get(id);
            int colour = c.map(RivalCity::colour).orElse(0xFFFFFF);
            // An absorbed city's banner goes with the city that absorbed it.
            UUID flies = RivalActs.Data.get(server).absorbedBy(id).orElse(id);
            Optional<CityStanding> mine = data.existing(flies, t.id()).filter(CityStanding::holds);
            if (mine.isPresent()) {
                out.add(new Banner(id, SpireRules.Hook.OWN, colour, Dealings.mark(mine.get())));
                continue;
            }
            Optional<CityStanding> ally = Optional.empty();
            boolean taken = false;
            for (CityStanding s : data.standingsOf(flies)) {
                if (!s.holds() || s.town().equals(t.id())) continue;
                if (Relations.allied(server, Side.town(t.id()), Side.town(s.town()))) ally = Optional.of(s);
                else if (TownSavedData.get(server).get(s.town()).isPresent()) taken = true;
            }
            // After a union an ally's own banner hangs with the rest.
            if (ally.isEmpty() && !taken && Data.get(server).endings.get(t.id()) == Ending.UNION && Dealings.treaty(server, flies, t.id())) {
                out.add(new Banner(id, SpireRules.Hook.ALLIED, colour, SpireRules.Mark.PLAIN));
                continue;
            }
            // Another town holds it: excused from the need (rival multiplayer design, step 6).
            SpireRules.Hook other = taken ? SpireRules.Hook.TAKEN : SpireRules.Hook.OUT;
            out.add(ally.map(h -> new Banner(id, SpireRules.Hook.ALLIED, colour, Dealings.mark(h)))
                    .orElse(new Banner(id, other, colour, SpireRules.Mark.PLAIN)));
        }
        return out;
    }

    public static SpireRules.Count count(MinecraftServer server, Town t) {
        return SpireRules.count(banners(server, t).stream().map(Banner::hook).toList());
    }

    /** Whether the town's Spire is finished. */
    public static boolean built(MinecraftServer server, Town t) {
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) if (b.kind() == TownBuilding.SPIRE && b.done()) return true;
        return false;
    }

    public static boolean raised(MinecraftServer server, UUID town) {
        return Data.get(server).raised(town);
    }

    /** As if a town had finished its Civilization stage, or not. */
    public static void forTestsRaised(MinecraftServer server, UUID town, boolean raised) {
        if (raised) Data.get(server).raised.put(town, WorldClock.day(server)); else Data.get(server).raised.remove(town);
    }

    /** As if a town had ended its Civilization stage this way. */
    public static void forTestsEnded(MinecraftServer server, UUID town, Ending how) {
        forTestsRaised(server, town, true);
        Data.get(server).endings.put(town, how);
    }

    /** The Spire's line for the Town Hall: the count, and what's next. */
    public static String line(MinecraftServer server, Town t) {
        String count = count(server, t).line();
        if (raised(server, t.id())) return count + ", last banner raised" + (dev.primordia.neoforge.civ.rival.ConquestTowns.conqueror(server, t.id()) ? ". Conqueror of the world" : "");
        if (!built(server, t)) return count + ". Build the Unity Spire to hang them";
        return count;
    }

    /** The Civilization goal line once the town's first steps are done. */
    public static dev.primordia.core.progress.CreatureGoals.Goal goal(MinecraftServer server, Town t) {
        SpireRules.Count c = count(server, t);
        boolean built = built(server, t);
        if (c.full() && built) return new dev.primordia.core.progress.CreatureGoals.Goal("Raise the last banner at the Unity Spire", 0, 0);
        // Every banner is won but nowhere to hang them: say how to get a Spire (Town Hall, Temple district).
        if (c.full()) return new dev.primordia.core.progress.CreatureGoals.Goal("Build the Unity Spire: take its Blueprint at the Town Hall", 0, 1);
        return new dev.primordia.core.progress.CreatureGoals.Goal("Unite your Atlas: banners for the Unity Spire", c.banners(), Math.max(1, c.atlas()));
    }

    // ---- using the stone ----------------------------------------------------------------------------------------

    static void used(ServerPlayer p, BlockPos pos) {
        MinecraftServer server = p.server;
        Optional<Town> at = townAt(p.serverLevel(), pos);
        if (at.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.spire.this_spire_stands_on");
            return;
        }
        Town t = at.get();
        SpireRules.Count c = count(server, t);
        if (!RivalCities.members(server, t).contains(p.getUUID())) {
            Notify.news(p, Notify.Tone.NOTE, "civ.spire.possessive", t.name(), c.line());
            return;
        }
        boolean leader = t.leader().equals(p.getUUID());
        Optional<SpireRules.Refusal> no = SpireRules.raise(leader, built(server, t), raised(server, t.id()), c);
        if (no.isEmpty()) {
            raise(p, t, pos);
            return;
        }
        if (!c.full() && EndingChoice.open(server, t)) {
            EndingChoice.open(p);
            return;
        }
        Notify.Readout out = Notify.readout("hall", Notify.text("civ.spire.title")).line(Component.literal(c.line()));
        String next = switch (no.get()) {
            case NOT_LEADER -> raised(server, t.id()) ? t.name() + " is one. " + Skyfall.fellLine(server, t.id(), pos).orElse("The last banner is raised.")
                    : c.full() ? "Every banner is in. Your leader can raise the last one here." : missing(server, t, pos);
            case NOT_BUILT -> "Your builders haven't finished the Spire yet.";
            case RAISED -> t.name() + " is one. " + Skyfall.fellLine(server, t.id(), pos).orElse("The last banner is raised.");
            case NOT_FULL -> missing(server, t, pos);
        };
        out.line(Component.literal(next).withStyle(ChatFormatting.GRAY));
        dev.primordia.neoforge.civ.act.GrandActs.lines(out, p, t);
        out.send(p);
    }

    /** The nearest city still out, and which way it lies. */
    static String missing(MinecraftServer server, Town t, BlockPos from) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity best = null;
        double bestD = Double.MAX_VALUE;
        int out = 0;
        for (Banner b : banners(server, t)) {
            if (b.hook() != SpireRules.Hook.OUT) continue;
            out++;
            Optional<RivalCity> c = data.get(b.city());
            if (c.isEmpty()) continue;
            double d = Math.hypot(c.get().x() - from.getX(), c.get().z() - from.getZ());
            if (d < bestD) { bestD = d; best = c.get(); }
        }
        SpireRules.Count c = count(server, t);
        if (best == null) return c.allied() > c.alliedCounted()
                ? "Allies hold too many of your cities: win more yourself, so at least half the banners are yours."
                : "No city is left out.";
        return out + " still out. Nearest: " + best.name() + ", " + (int) bestD + " blocks " + compass(best.x() - from.getX(), best.z() - from.getZ()) + ".";
    }

    public static String compass(double dx, double dz) {
        String[] names = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        double a = Math.toDegrees(Math.atan2(-dx, dz));
        return names[Math.floorMod((int) Math.round(a / 45), 8)];
    }

    /** The stage moment: the last banner goes up. */
    static void raise(ServerPlayer leader, Town t, BlockPos stone) {
        ended(leader, t, stone, Endings.unraised(leader.server, t.id()), false, Map.of(), List.of());
    }

    /** Where a stage that ends without a hand on the Spire Stone ends: at the Spire, or at the Hall of a town that built none. */
    static BlockPos foot(MinecraftServer server, Town t) {
        return Data.get(server).stone(t.id()).filter(s -> s.dim().equals(t.hall().dim()) && built(server, t)).map(Stone::pos).orElse(new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()));
    }

    /** A last act has brought every banner in, so the stage ends with it. {@code taken}: the cities it took, and the dye each flew before. */
    public static void byLastAct(ServerPlayer who, Town t, Map<UUID, String> taken) { ended(who, t, foot(who.server, t), Ending.LAST_ACT, true, taken, List.of()); }

    /** The stage ends for a town, at its Spire or, where it has none built, at its Hall. {@code called}: a last act ends it, and everyone has been told of that. */
    static void ended(ServerPlayer who, Town t, BlockPos stone, Ending ending, boolean called, Map<UUID, String> taken, List<UUID> allies) {
        MinecraftServer server = who.server;
        List<UUID> members = RivalCities.members(server, t);
        Data d = Data.get(server);
        d.raised.put(t.id(), WorldClock.day(server));
        d.endings.put(t.id(), ending);
        java.util.Set<UUID> absent = new java.util.HashSet<>(members);
        absent.removeIf(id -> server.getPlayerList().getPlayer(id) != null);
        if (absent.isEmpty()) d.absent.remove(t.id()); else d.absent.put(t.id(), absent);
        d.setDirty();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim())));
        if (level == null) level = who.serverLevel();
        boolean spire = d.stone(t.id()).filter(s -> s.pos().equals(stone)).isPresent();
        if (spire && built(server, t)) sync(level, t, stone);
        BlockPos top = stone.above(spire ? SpireRules.TIERS[SpireRules.TIERS.length - 1] + 5 : 4);
        for (ServerPlayer p : level.players()) { // the town's own see and hear it in what Endings shows them
            if (members.contains(p.getUUID()) || !p.blockPosition().closerThan(stone, Endings.NEAR)) continue;
            level.sendParticles(p, ParticleTypes.TOTEM_OF_UNDYING, true, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 80, 1.5, 2, 1.5, 0.4);
            level.sendParticles(p, ParticleTypes.END_ROD, true, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 40, 0.3, 4, 0.3, 0.05);
            p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.SPIRE_BELL.get(), SoundSource.BLOCKS, 1f, 0.7f);
        }
        for (UUID id : members) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m != null) Transitions.award(m, RAISED);
        }
        Endings.show(who, t, ending, level, stone, spire, taken, allies);
        Progression.giveDna(who, SpireRules.RAISED_DNA, ending == Ending.UNION ? "united with your allies" : !called ? "raised the last banner" : "called your town's last act");
        Skyfall.raised(server, t.id(), level.getGameTime());
        for (UUID id : members) {
            ServerPlayer m = server.getPlayerList().getPlayer(id);
            if (m != null) watchTheSky(m, spire);
            if (m != null && id.equals(t.leader()) && dev.primordia.neoforge.civ.rival.ConquestTowns.choice(m, t).isPresent()) Notify.news(m, Notify.Tone.NOTE, "civ.conquest.offer");
        }
        if (!called) server.getPlayerList().broadcastSystemMessage(Notify.text(ending == Ending.UNION ? "civ.union.made" : "civ.spire.raised_last_banner_on", who.getName().getString(), t.name()).withStyle(ChatFormatting.GOLD), false);
        NeoForge.EVENT_BUS.post(new CityEvent.SpireRaised(server, t.id()));
    }

    static void watchTheSky(ServerPlayer p, boolean spire) { Notify.news(p, Notify.Tone.NOTE, spire ? "civ.spire.watch_sky_star_will" : "civ.union.watch_sky"); }

    // ---- the banners --------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        Data d = Data.get(server);
        for (Map.Entry<UUID, Stone> e : new ArrayList<>(d.stones.entrySet())) {
            Optional<Town> t = TownSavedData.get(server).get(e.getKey());
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(e.getValue().dim())));
            if (t.isEmpty() || level == null) continue;
            BlockPos pos = e.getValue().pos();
            if (!level.isLoaded(pos) || !level.isLoaded(pos.above(SpireRules.TIERS[SpireRules.TIERS.length - 1]))) continue;
            if (!level.getBlockState(pos).is(SPIRE_STONE.get())) continue;
            sync(level, t.get(), pos);
            if (d.raised(t.get().id()) && built(server, t.get())) shines(level, t.get(), pos);
        }
    }

    /** How far off its light is seen. */
    private static final double SHINES = 256;

    /** The light at the top, in the colour of how the stage ended, for whoever is near enough to see it. */
    private static void shines(ServerLevel level, Town t, BlockPos stone) {
        dev.primordia.neoforge.network.SpireLightPayload m = null;
        for (ServerPlayer p : level.players()) {
            if (!p.blockPosition().closerThan(stone, SHINES)) continue;
            if (m == null) m = new dev.primordia.neoforge.network.SpireLightPayload(stone, Endings.colour(level.getServer(), t));
            dev.primordia.neoforge.network.Net.send(p, m);
        }
    }

    /** Hangs each hook's banner, or takes it down. Only a wall banner or air is ever replaced. */
    public static void sync(ServerLevel level, Town t, BlockPos stone) {
        if (!built(level.getServer(), t)) return;
        List<Banner> banners = banners(level.getServer(), t);
        List<SpireRules.HookPos> hooks = SpireRules.hooks();
        for (int i = 0; i < hooks.size(); i++) {
            SpireRules.HookPos h = hooks.get(i);
            BlockPos at = stone.offset(h.dx(), h.dy(), h.dz());
            if (!level.isLoaded(at)) continue;
            BlockState now = level.getBlockState(at);
            boolean ours = now.getBlock() instanceof WallBannerBlock;
            if (!ours && !now.isAir()) continue;
            Banner b = i < banners.size() ? banners.get(i) : null;
            if (b == null || b.hook() == SpireRules.Hook.OUT || b.hook() == SpireRules.Hook.TAKEN) {
                if (ours) level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                continue;
            }
            DyeColor base = nearest(b.colour());
            BannerPatternLayers layers = layers(level, b, base);
            Direction facing = switch (h.facing()) {
                case 'n' -> Direction.NORTH;
                case 'e' -> Direction.EAST;
                case 's' -> Direction.SOUTH;
                default -> Direction.WEST;
            };
            Block want = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(base.getName() + "_wall_banner"));
            if (now.is(want) && now.getValue(WallBannerBlock.FACING) == facing
                    && level.getBlockEntity(at) instanceof BannerBlockEntity be && be.getPatterns().equals(layers)) continue;
            level.setBlock(at, want.defaultBlockState().setValue(WallBannerBlock.FACING, facing), Block.UPDATE_ALL);
            if (level.getBlockEntity(at) instanceof BannerBlockEntity be) {
                ItemStack item = new ItemStack(Items.banner(base));
                item.set(DataComponents.BANNER_PATTERNS, layers);
                be.fromItem(item, base);
                be.setChanged();
                level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_ALL);
            }
        }
    }

    static BannerPatternLayers layers(Level level, Banner b, DyeColor base) {
        var patterns = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
        DyeColor ink = dark(base) ? DyeColor.WHITE : DyeColor.BLACK;
        BannerPatternLayers.Builder out = new BannerPatternLayers.Builder();
        ResourceKey<BannerPattern> mark = switch (b.mark()) {
            case COIN -> BannerPatterns.CIRCLE_MIDDLE;
            case LANTERN -> BannerPatterns.RHOMBUS_MIDDLE;
            case BLADE -> BannerPatterns.CROSS;
            case PLAIN -> null;
        };
        if (mark != null) out.addIfRegistered(patterns, mark, ink);
        if (b.hook() == SpireRules.Hook.ALLIED) out.addIfRegistered(patterns, BannerPatterns.CURLY_BORDER, ink);
        return out.build();
    }

    static boolean dark(DyeColor c) {
        return switch (c) {
            case BLACK, GRAY, BROWN, BLUE, PURPLE, GREEN, RED, CYAN, MAGENTA -> true;
            default -> false;
        };
    }

    /** The dye nearest a city's colour. */
    static DyeColor nearest(int rgb) {
        DyeColor best = DyeColor.WHITE;
        long bestD = Long.MAX_VALUE;
        for (DyeColor c : DyeColor.values()) {
            int d = c.getTextureDiffuseColor();
            long dr = ((d >> 16) & 0xFF) - ((rgb >> 16) & 0xFF), dg = ((d >> 8) & 0xFF) - ((rgb >> 8) & 0xFF), db = (d & 0xFF) - (rgb & 0xFF);
            long dist = dr * dr + dg * dg + db * db;
            if (dist < bestD) { bestD = dist; best = c; }
        }
        return best;
    }

    /** The banner item of a dye colour. */
    static final class Items {
        static Item banner(DyeColor c) {
            return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(c.getName() + "_banner"));
        }
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    /** A town's Spire as if it stood finished with its stone there; no block is placed. */
    public static void forTestsBuilt(MinecraftServer server, UUID town, String dim, BlockPos stone) {
        TownSavedData.get(server).addBuilding(town, new TownBuilding.Placed(TownBuilding.SPIRE,
                new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 2, 2), UUID.randomUUID(), true));
        Data d = Data.get(server);
        d.stones.put(town, new Stone(dim, stone));
        d.setDirty();
    }

    /** Uses the stone as a player would. */
    public static void forTestsUse(ServerPlayer p, BlockPos pos) {
        used(p, pos);
    }
}

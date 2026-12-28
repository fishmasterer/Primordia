package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.ShapeSitePayload;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Sculpting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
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
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Shaper's Hall's orders ({@link ShapeRules}). The leader or a steward marks a site with a Shaper's Stake, sees what
 * will change and what it costs, and orders it; the town pays, and from the next dawn its Earthworks crew does a day's
 * columns at a time, before any road work. The ground is moved by the ship Shaper's own code ({@link Sculpting.Crew}),
 * so a crew leaves alone whatever a ship must, and the town's own streets, buildings and roads as well.
 */
public final class Shaping {
    private Shaping() {}

    /** Ticks between two bits of work where people can see it, and between two looks at what is in the way. */
    private static final int PERIOD = 5, WAIT = 100;
    /** Looks at a column somebody stands on before the crew gives it up. */
    private static final int PATIENCE = 60;
    /** From the middle of a site to its corners, and blocks round it that must be loaded, so fluids are seen. */
    private static final int REACH = 12, MARGIN = REACH + Sculpt.LAVA_CLEAR;

    static void register() {
        WorldClock.every(PERIOD, Shaping::pass);
    }

    static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_SHAPING);
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    /** A paid order: the columns it changes, the height each ends at, and how many the crew has had days for. */
    static final class Order {
        final UUID town;
        final String dim;
        final ShapeRules.Site site;
        final ShapeRules.Choice choice;
        /** Columns by {@link ShapeRules.Site}'s numbering, and their heights to be. */
        final int[] at, to;
        final BitSet done;
        int due;
        /** When to look again, and how often nothing but someone standing there was in the way (memory-only). */
        transient long next;
        transient int waited;

        Order(UUID town, String dim, ShapeRules.Site site, ShapeRules.Choice choice, int[] at, int[] to, BitSet done, int due) {
            this.town = town;
            this.dim = dim;
            this.site = site;
            this.choice = choice;
            this.at = at;
            this.to = to;
            this.done = done;
            this.due = due;
        }

        boolean finished() {
            return done.cardinality() >= at.length;
        }
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_shaping";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        /** Each town's order under way: one at a time. */
        final Map<UUID, Order> orders = new HashMap<>();
        /** The day of each town's last order: one a day. */
        final Map<UUID, Long> days = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        public void forgetTown(UUID town) {
            if (orders.remove(town) != null | days.remove(town) != null) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (Order o : orders.values()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Town", o.town);
                e.putString("Dim", o.dim);
                e.putIntArray("Site", new int[]{o.site.x0(), o.site.z0(), o.site.x1(), o.site.z1(), o.site.y()});
                e.putInt("Choice", o.choice.index());
                e.putIntArray("At", o.at);
                e.putIntArray("To", o.to);
                e.putIntArray("Done", o.done.stream().toArray());
                e.putInt("Due", o.due);
                list.add(e);
            }
            tag.put("Orders", list);
            ListTag last = new ListTag();
            for (var d : days.entrySet()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Town", d.getKey());
                e.putLong("Day", d.getValue());
                last.add(e);
            }
            tag.put("Days", last);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SHAPING);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SHAPING);
            Data d = new Data();
            for (Tag t : tag.getList("Orders", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                int[] s = e.getIntArray("Site"), at = e.getIntArray("At"), to = e.getIntArray("To");
                if (s.length != 5 || at.length != to.length) continue;
                BitSet done = new BitSet();
                for (int i : e.getIntArray("Done")) if (i >= 0 && i < at.length) done.set(i);
                Order o = new Order(e.getUUID("Town"), e.getString("Dim"), new ShapeRules.Site(s[0], s[1], s[2], s[3], s[4]),
                        ShapeRules.Choice.of(e.getInt("Choice")), at, to, done, e.getInt("Due"));
                d.orders.put(o.town, o);
            }
            for (Tag t : tag.getList("Days", Tag.TAG_COMPOUND)) d.days.put(((CompoundTag) t).getUUID("Town"), ((CompoundTag) t).getLong("Day"));
            return d;
        }
    }

    // ---- the Hall -----------------------------------------------------------------------------------------------

    /** Whether the town's Shaper's Hall stands. */
    static boolean hasHall(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).buildings(town).stream().anyMatch(b -> b.kind() == TownBuilding.SHAPER && b.done());
    }

    /** The town the player may give orders for here, or empty, with the reason told. */
    private static Optional<Town> shaperTown(ServerPlayer p) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.BUILD);
        String no = !enabled() ? "off" : t.isEmpty() ? "not_leader" : !hasHall(p.server, t.get().id()) ? "no_hall"
                : !t.get().hall().dim().equals(Roads.dim(p)) ? "elsewhere" : null;
        if (no == null) return t;
        Notify.bar(p, Notify.Tone.DANGER, "civ.shaping." + no);
        return Optional.empty();
    }

    // ---- the stake ----------------------------------------------------------------------------------------------

    /** What a player's stake has marked: the corners, once set, and the work picked. */
    private record Marks(String dim, @Nullable BlockPos a, @Nullable BlockPos b, ShapeRules.Choice choice) {
        ShapeRules.Site site() {
            BlockPos from = a == null ? BlockPos.ZERO : a, to = b == null ? from : b;
            return new ShapeRules.Site(from.getX(), from.getZ(), to.getX(), to.getZ(), from.getY());
        }
    }

    private static final ServerScoped<Map<UUID, Marks>> MARKS = ServerScoped.perPlayer(HashMap::new); // memory-only: a site being marked

    /** The player's marks in this world; those made in another are dropped, and the work picked stays. */
    private static Marks marks(ServerPlayer p) {
        Marks m = MARKS.get().get(p.getUUID());
        String dim = Roads.dim(p);
        return m != null && m.dim().equals(dim) ? m : new Marks(dim, null, null, m == null ? ShapeRules.Choice.FIRST : m.choice());
    }

    private static void mark(ServerPlayer p, Marks m) {
        MARKS.get().put(p.getUUID(), m);
        Net.send(p, new ShapeSitePayload(m.a() == null ? 0 : m.b() == null ? 1 : 2, m.site(), m.choice().index()));
    }

    private static Component name(ShapeRules.Choice c) {
        return Notify.text("civ.shaping.work." + c.mode().name().toLowerCase(java.util.Locale.ROOT), c.amount());
    }

    /** The stake was used on a block: the first corner, then the one across from it, then a new first one. */
    static void corner(ServerPlayer p, BlockPos pos) {
        if (shaperTown(p).isEmpty()) return;
        Marks m = marks(p);
        // A plant or a fence clicked means the ground under it.
        int ground = Sculpting.ground(p.serverLevel(), pos.getX(), pos.getZ());
        BlockPos at = ground == Sculpt.NONE ? pos.immutable() : pos.atY(ground);
        if (m.a() == null || m.b() != null) {
            mark(p, new Marks(m.dim(), at, null, m.choice()));
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.first_corner", ShapeRules.MAX_SIDE);
            return;
        }
        Marks both = new Marks(m.dim(), m.a(), at, m.choice());
        if (both.site().tooBig()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.too_big", ShapeRules.MAX_SIDE);
            return;
        }
        mark(p, both);
        quote(p);
    }

    /** The stake was sneak-used: the next kind of work. */
    static void nextChoice(ServerPlayer p) {
        Marks m = marks(p);
        mark(p, new Marks(m.dim(), m.a(), m.b(), m.choice().next()));
        if (m.b() == null) Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.work_is", name(m.choice().next()));
        else if (shaperTown(p).isPresent()) quote(p);
    }

    /** Says what the marked site would cost. */
    private static void quote(ServerPlayer p) {
        Marks m = marks(p);
        Optional<Town> t = shaperTown(p);
        if (t.isEmpty()) return;
        Plan plan = plan(p, t.get(), m);
        if (plan.at().isEmpty()) nothing(p, plan);
        else Notify.bar(p, Notify.Tone.NOTE, plan.kept() == 0 ? "civ.shaping.quote" : "civ.shaping.quote_kept", name(m.choice()), plan.blocks(),
                ShapeRules.price(plan.blocks()), plan.kept());
    }

    private static void nothing(ServerPlayer p, Plan plan) {
        if (plan.no().isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.nothing");
        else Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.refused." + plan.no().get().name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * What an order would do as the ground lies now.
     *
     * @param kept columns that would have to change and may not
     * @param no   the reason among them a player most needs to hear
     */
    private record Plan(List<Integer> at, List<Integer> to, int blocks, int kept, Optional<Sculpt.Refusal> no) {}

    private static Plan plan(ServerPlayer p, Town town, Marks m) {
        ServerLevel level = p.serverLevel();
        ShapeRules.Site site = m.site();
        int[] targets = ShapeRules.targets(m.choice(), site, (x, z) -> Sculpting.ground(level, x, z));
        Sculpting.Crew crew = new Sculpting.Crew(level, town.id(), p, site.midX(), site.midZ(), REACH);
        List<Integer> at = new ArrayList<>(), to = new ArrayList<>();
        int blocks = 0, kept = 0;
        Sculpt.Refusal worst = null;
        for (int i = 0; i < targets.length; i++) {
            int x = site.x(i), z = site.z(i), y = Sculpting.ground(level, x, z);
            if (y == targets[i] && y != Sculpt.NONE) continue;
            Optional<Sculpt.Refusal> no = y == Sculpt.NONE ? Optional.of(Sculpt.Refusal.HOLLOW)
                    : laid(p.server, level, town, x, y, z) ? Optional.of(Sculpt.Refusal.BUILT) : crew.refusal(x, z, targets[i]);
            // Whoever stands there now will have moved on by the time the crew comes.
            if (no.isPresent() && no.get() != Sculpt.Refusal.OCCUPIED) {
                kept++;
                if (worst == null || no.get().ordinal() < worst.ordinal()) worst = no.get();
                continue;
            }
            at.add(i);
            to.add(targets[i]);
            blocks += Math.abs(targets[i] - y);
        }
        return new Plan(at, to, blocks, kept, Optional.ofNullable(worst));
    }

    /**
     * Whether the town has laid something at a column that could pass for bare ground: its square and the ground kept for
     * the Hall, a building's plot, a street, a road.
     */
    private static boolean laid(MinecraftServer server, ServerLevel level, Town town, int x, int y, int z) {
        int dx = x - town.hall().x(), dz = z - town.hall().z(), rings = Towns.size(server, town).rings;
        // Where a street goes, only soil and plain stone are sure to be bare ground: paving and kerbs come in many stones.
        String top = RoadLayer.id(level.getBlockState(new BlockPos(x, y, z)));
        boolean street = !RoadLayer.wild(top) && !top.equals("minecraft:stone");
        boolean here = switch (CityPlan.partAt(dx, dz, rings)) {
            case PLAZA, HALL, PLACE -> true;
            case AVENUE, STREET, VERGE -> street;
            case PLOT -> {
                CityPlan.Plot plot = CityPlan.plotAt(dx, dz, rings).orElseThrow();
                yield TownSavedData.get(server).buildings(town.id()).stream().anyMatch(b -> b.plots().contains(plot));
            }
            case OUTSIDE -> false;
        };
        return here || Roads.onRoad(server, town.id(), x, z);
    }

    /** The stake was used in the air: the marked site is ordered and paid for. */
    static boolean order(ServerPlayer p) {
        Optional<Town> t = shaperTown(p);
        if (t.isEmpty()) return false;
        Marks m = marks(p);
        if (m.a() == null || m.b() == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.mark_corners");
            return false;
        }
        Town town = t.get();
        Data d = Data.get(p.server);
        Order open = d.orders.get(town.id());
        if (open != null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.busy", open.done.cardinality(), open.at.length);
            return false;
        }
        long day = WorldClock.day(p.server);
        if (d.days.getOrDefault(town.id(), -1L) == day) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.tomorrow");
            return false;
        }
        Plan plan = plan(p, town, m);
        if (plan.at().isEmpty()) {
            nothing(p, plan);
            return false;
        }
        int price = ShapeRules.price(plan.blocks());
        var ledger = TownSavedData.get(p.server).ledger(town.id());
        if (ledger.amount(Resource.MATERIALS) < price) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.poor", price, ledger.amount(Resource.MATERIALS));
            return false;
        }
        TownSavedData.get(p.server).putLedger(town.id(), ledger.spend(Map.of(Resource.MATERIALS, (long) price)));
        d.orders.put(town.id(), new Order(town.id(), m.dim(), m.site(), m.choice(), plan.at().stream().mapToInt(Integer::intValue).toArray(),
                plan.to().stream().mapToInt(Integer::intValue).toArray(), new BitSet(), 0));
        d.days.put(town.id(), day);
        d.setDirty();
        mark(p, new Marks(m.dim(), null, null, m.choice()));
        p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        int crew = Roads.crew(p.server, town.id());
        if (crew == 0) Notify.news(p, Notify.Tone.NEWS, "civ.shaping.ordered_no_crew", name(m.choice()), price);
        else Notify.news(p, Notify.Tone.NEWS, "civ.shaping.ordered", name(m.choice()), price, Math.ceilDiv(plan.at().size(), ShapeRules.perDay(crew)));
        return true;
    }

    // ---- the crew -----------------------------------------------------------------------------------------------

    /** Dawn, with somebody of the town on: the crew has another day for its order. True if that is what it does today. */
    static boolean dawn(MinecraftServer server, Town town, int crew) {
        Data d = Data.get(server);
        Order o = d.orders.get(town.id());
        if (!enabled() || o == null || crew <= 0 || o.due >= o.at.length) return false;
        o.due = Math.min(o.at.length, o.due + ShapeRules.perDay(crew));
        o.next = 0;
        d.setDirty();
        return true;
    }

    /** The crews work on, a few columns at a time, where the land is loaded. */
    private static void pass(MinecraftServer server) {
        Data d = Data.get(server);
        if (d.orders.isEmpty() || !enabled()) return;
        long now = WorldClock.now(server);
        for (Order o : List.copyOf(d.orders.values())) if (now >= o.next && o.done.nextClearBit(0) < o.due) work(server, d, o, now);
    }

    private static void work(MinecraftServer server, Data d, Order o, long now) {
        Optional<Town> town = TownSavedData.get(server).get(o.town);
        if (town.isEmpty()) {
            d.forgetTown(o.town);
            return;
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(o.dim)));
        int mx = o.site.midX(), mz = o.site.midZ();
        if (level == null || !level.hasChunksAt(mx - MARGIN, mz - MARGIN, mx + MARGIN, mz + MARGIN)) {
            o.next = now + WAIT;
            return;
        }
        Sculpting.Crew crew = new Sculpting.Crew(level, o.town, null, mx, mz, REACH);
        int before = o.done.cardinality();
        int[] i = {o.done.nextClearBit(0)}, last = {-1};
        crew.run(() -> i[0] < o.due, () -> {
            int n = i[0], x = o.site.x(o.at[n]), z = o.site.z(o.at[n]);
            i[0] = o.done.nextClearBit(n + 1);
            // What was built, laid or claimed there since the order stays as it is.
            if (!laid(server, level, town.get(), x, Sculpting.ground(level, x, z), z)
                    && crew.shape(x, z, o.to[n]).equals(Optional.of(Sculpt.Refusal.OCCUPIED))) return 0;
            o.done.set(n);
            last[0] = n;
            return 1;
        });
        if (o.done.cardinality() > before) {
            o.waited = 0;
            BlockPos at = new BlockPos(o.site.x(o.at[last[0]]), o.to[last[0]], o.site.z(o.at[last[0]]));
            level.playSound(null, at, level.getBlockState(at).getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1, 0.7f);
            d.setDirty();
        } else if (i[0] >= o.due) {
            o.next = now + WAIT;
            if (++o.waited >= PATIENCE) o.done.set(0, o.due);
        }
        if (!o.finished()) return;
        d.orders.remove(o.town);
        d.setDirty();
        Roads.tell(server, town.get(), Notify.text("civ.shaping.finished", name(o.choice), mx, mz));
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    /** Marks two corners and picks the work, as using the stake does (tests). */
    public static void forTestsMark(ServerPlayer p, BlockPos a, BlockPos b, ShapeRules.Choice choice) {
        MARKS.get().put(p.getUUID(), new Marks(Roads.dim(p), null, null, choice));
        corner(p, a);
        corner(p, b);
    }

    public static boolean forTestsOrder(ServerPlayer p) {
        return order(p);
    }

    /** Lets a town order again, as on the next day (tests). */
    public static void forTestsNextDay(MinecraftServer server, UUID town) {
        Data.get(server).days.remove(town);
    }

    /** The crews work until they have used up the days they have had (tests). */
    public static void forTestsWork(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        for (int n = 0; n < 200 && d.orders.containsKey(town); n++) {
            Sculpting.forTestsFreshTick();
            work(server, d, d.orders.get(town), WorldClock.now(server));
        }
    }

    /** Columns of a town's order done and in all, or empty with none open (tests). */
    public static Optional<int[]> forTestsProgress(MinecraftServer server, UUID town) {
        return Optional.ofNullable(Data.get(server).orders.get(town)).map(o -> new int[]{o.done.cardinality(), o.at.length});
    }
}

package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Shaper's Hall's earthwork orders (cities-shape-the-world design, step 7). A leader or steward of a town with a
 * finished Shaper's Hall marks two corners with a Shaper's Stake, cycles the order (Level, Raise 1 to 4, Lower 1 to
 * 4) by sneak-using it in the air, sees the outline and the price, and uses it in the air to order it. The town pays
 * up front; each dawn the Earthworks crew shapes {@link ShapeRules#PACE} columns per citizen before it paves roads,
 * and the blocks go down when the land is loaded. Only natural ground on the town's own claimed land changes.
 */
public final class Shaping {
    private Shaping() {}

    /** Columns shaped per pass, so a big order doesn't stall a tick. */
    static final int PER_PASS = 128;

    /** A player's stakes in progress: corner a, then b, and the order picked. */
    record Pending(String dim, BlockPos a, BlockPos b, ShapeRules.Choice choice) {
        Optional<ShapeRules.Site> site() {
            return b == null ? Optional.empty() : Optional.of(new ShapeRules.Site(a.getX(), a.getZ(), b.getX(), b.getZ(), a.getY()));
        }
    }

    static final Map<UUID, Pending> pending = new HashMap<>();

    /** An order being worked: paid for, shaped up to {@code progress} columns, laid up to {@code done}. */
    public static final class Order {
        final UUID town;
        final String dim;
        final ShapeRules.Site site;
        final ShapeRules.Choice choice;
        int progress, done;

        Order(UUID town, String dim, ShapeRules.Site site, ShapeRules.Choice choice) {
            this.town = town;
            this.dim = dim;
            this.site = site;
            this.choice = choice;
        }

        public boolean finished() {
            return done >= site.columns();
        }
    }

    public static final class Data extends SavedData {
        static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final List<Order> orders = new ArrayList<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_shaping");
        }

        public List<Order> of(UUID town) {
            List<Order> out = new ArrayList<>();
            for (Order o : orders) if (o.town.equals(town)) out.add(o);
            return out;
        }

        public void forgetTown(UUID town) {
            if (orders.removeIf(o -> o.town.equals(town))) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (Order o : orders) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Town", o.town);
                e.putString("Dim", o.dim);
                e.putIntArray("Site", new int[]{o.site.x0(), o.site.z0(), o.site.x1(), o.site.z1(), o.site.y()});
                e.putInt("Choice", o.choice.index());
                e.putInt("Progress", o.progress);
                e.putInt("Done", o.done);
                list.add(e);
            }
            tag.put("Orders", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.SHAPING);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.SHAPING);
            Data d = new Data();
            for (Tag t : tag.getList("Orders", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                int[] s = e.getIntArray("Site");
                if (s.length != 5) continue;
                Order o = new Order(e.getUUID("Town"), e.getString("Dim"), new ShapeRules.Site(s[0], s[1], s[2], s[3], s[4]),
                        ShapeRules.Choice.of(e.getInt("Choice")));
                o.progress = e.getInt("Progress");
                o.done = e.getInt("Done");
                d.orders.add(o);
            }
            return d;
        }
    }

    // ---- the Hall -----------------------------------------------------------------------------------------------

    /** Whether the town's Shaper's Hall is finished. */
    public static boolean hasHall(MinecraftServer server, UUID town) {
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town)) if (b.kind() == TownBuilding.SHAPER && b.done()) return true;
        return false;
    }

    /** The town the player may give orders for: led or stewarded, with a finished Hall. Tells them why not. */
    static Optional<Town> shaperTown(ServerPlayer p) {
        Optional<Town> t = Roles.townFor(p, TownRoles.Act.BUILD);
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.not_leader");
            return Optional.empty();
        }
        if (!hasHall(p.server, t.get().id())) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.no_hall");
            return Optional.empty();
        }
        return t;
    }

    // ---- the stake ----------------------------------------------------------------------------------------------

    /** The stake was used on a block: the first corner, then the second (and the quote). */
    static void stakeUsedOn(ServerPlayer p, BlockPos pos) {
        if (shaperTown(p).isEmpty()) return;
        String dim = p.serverLevel().dimension().location().toString();
        Pending was = pending.get(p.getUUID());
        if (was == null || was.a() == null || was.b() != null || !was.dim().equals(dim)) {
            pending.put(p.getUUID(), new Pending(dim, pos.immutable(), null, was == null ? ShapeRules.Choice.FIRST : was.choice()));
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.first_corner", pos.getY());
            return;
        }
        Pending now = new Pending(dim, was.a(), pos.immutable(), was.choice());
        if (now.site().get().tooBig()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.shaping.too_big", ShapeRules.MAX_SIDE);
            return;
        }
        pending.put(p.getUUID(), now);
        quote(p, now);
    }

    /** The stake was used in the air: sneaking changes the order, otherwise it is placed. */
    static void stakeUsedInAir(ServerPlayer p, boolean sneak) {
        Pending was = pending.get(p.getUUID());
        if (sneak) {
            ShapeRules.Choice next = (was == null ? ShapeRules.Choice.FIRST : was.choice()).next();
            Pending now = was == null ? new Pending(p.serverLevel().dimension().location().toString(), null, null, next)
                    : new Pending(was.dim(), was.a(), was.b(), next);
            pending.put(p.getUUID(), now);
            if (now.b() != null) quote(p, now);
            else Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.order_is", next.label());
            return;
        }
        if (was == null || was.b() == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.shaping.mark_corners");
            return;
        }
        Optional<Town> t = shaperTown(p);
        if (t.isEmpty()) return;
        order(p, t.get(), was).ifPresent(o -> pending.remove(p.getUUID()));
    }

    /** Places an order: claim, price and payment. */
    static Optional<Order> order(ServerPlayer p, Town town, Pending pend) {
        ShapeRules.Site site = pend.site().orElseThrow();
        ServerLevel level = p.serverLevel();
        if (!ownLand(p.server, level, town.id(), site)) {
            Notify.chat(p, Notify.Tone.DANGER, "civ.shaping.outside_claim");
            return Optional.empty();
        }
        int price = ShapeRules.price(moved(level, site, pend.choice()));
        var ledger = TownSavedData.get(p.server).ledger(town.id());
        if (ledger.amount(Resource.MATERIALS) < price) {
            Notify.chat(p, Notify.Tone.DANGER, "civ.shaping.poor", price, ledger.amount(Resource.MATERIALS));
            return Optional.empty();
        }
        TownSavedData.get(p.server).putLedger(town.id(), ledger.spend(Map.of(Resource.MATERIALS, (long) price)));
        Order o = add(p.server, town.id(), pend.dim(), site, pend.choice());
        level.playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.chat(p, Notify.Tone.NEWS, "civ.shaping.ordered", pend.choice().label(), site.width(), site.depth(), price);
        if (Roads.crew(p.server, town.id()) == 0) Notify.chat(p, Notify.Tone.HINT, "civ.shaping.no_crew");
        return Optional.of(o);
    }

    static Order add(MinecraftServer server, UUID town, String dim, ShapeRules.Site site, ShapeRules.Choice choice) {
        Order o = new Order(town, dim, site, choice);
        Data d = Data.get(server);
        d.orders.add(o);
        d.setDirty();
        return o;
    }

    static void quote(ServerPlayer p, Pending pend) {
        ShapeRules.Site site = pend.site().orElseThrow();
        int moved = moved(p.serverLevel(), site, pend.choice());
        Notify.chat(p, Notify.Tone.HINT, pend.choice().kind() == ShapeRules.Kind.LEVEL ? "civ.shaping.quote_level" : "civ.shaping.quote",
                pend.choice().label(), site.width(), site.depth(), site.y(), moved, ShapeRules.price(moved));
    }

    static boolean ownLand(MinecraftServer server, ServerLevel level, UUID town, ShapeRules.Site site) {
        Claimant land = new Claimant(Claimant.SETTLEMENT, town);
        for (int i = 0; i < site.columns(); i++) {
            BlockPos c = new BlockPos(site.x(i), site.y(), site.z(i));
            if (Claims.ownerAt(server, level.dimension(), c).filter(land::equals).isEmpty()) return false;
        }
        return true;
    }

    /** Blocks an order would move, counting loaded dry columns. */
    static int moved(ServerLevel level, ShapeRules.Site site, ShapeRules.Choice choice) {
        int moved = 0;
        for (int i = 0; i < site.columns(); i++) {
            Optional<dev.primordia.core.civ.road.RoadRules.Ground> g = Roads.ground(level, site.x(i), site.z(i));
            if (g.isEmpty() || g.get().water()) continue;
            moved += Math.abs(ShapeRules.target(choice, site, g.get().y()) - g.get().y());
        }
        return moved;
    }

    /** The outline of the marked site, shown to a player holding the stake. */
    static void outline(ServerPlayer p) {
        if (!p.getMainHandItem().is(RoadBlocks.SHAPER_STAKE.get()) && !p.getOffhandItem().is(RoadBlocks.SHAPER_STAKE.get())) return;
        Pending pend = pending.get(p.getUUID());
        if (pend == null || pend.a() == null) return;
        ServerLevel level = p.serverLevel();
        if (!level.dimension().location().toString().equals(pend.dim())) return;
        if (pend.b() == null) {
            level.sendParticles(p, ParticleTypes.HAPPY_VILLAGER, true, pend.a().getX() + 0.5, pend.a().getY() + 1.2, pend.a().getZ() + 0.5, 4, 0.2, 0.2, 0.2, 0);
            return;
        }
        ShapeRules.Site site = pend.site().get();
        for (int i = 0; i < site.columns(); i++) {
            int x = site.x(i), z = site.z(i);
            boolean edge = x == site.minX() || x == site.maxX() || z == site.minZ() || z == site.maxZ();
            if (!edge) continue;
            Optional<dev.primordia.core.civ.road.RoadRules.Ground> g = Roads.ground(level, x, z);
            if (g.isEmpty()) continue;
            int y = ShapeRules.target(pend.choice(), site, g.get().y());
            level.sendParticles(p, ParticleTypes.HAPPY_VILLAGER, true, x + 0.5, y + 1.1, z + 0.5, 1, 0, 0, 0, 0);
        }
    }

    // ---- the crew -----------------------------------------------------------------------------------------------

    /**
     * Dawn: the town's Earthworks crew moves its first open order on by a day's columns. Returns whether the crew spent
     * the day shaping (so it doesn't also pave roads).
     */
    public static boolean dawn(MinecraftServer server, Town town, int crew) {
        if (crew <= 0) return false;
        Data d = Data.get(server);
        for (Order o : d.of(town.id())) {
            if (o.progress >= o.site.columns()) continue;
            o.progress = Math.min(o.site.columns(), o.progress + ShapeRules.perDay(crew));
            d.setDirty();
            return true;
        }
        return false;
    }

    /** Lays what the crews have shaped where the land is loaded; finished orders are told and dropped. */
    static void pass(MinecraftServer server) {
        Data d = Data.get(server);
        boolean dirty = false;
        for (Order o : List.copyOf(d.orders)) {
            if (o.done >= o.progress) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(o.dim)));
            if (level == null) continue;
            int budget = PER_PASS;
            while (o.done < o.progress && budget-- > 0) {
                int x = o.site.x(o.done), z = o.site.z(o.done);
                if (!level.isLoaded(new BlockPos(x, 0, z))) break;
                shape(level, x, z, o.site, o.choice);
                o.done++;
                dirty = true;
            }
            if (o.finished()) {
                d.orders.remove(o);
                TownSavedData.get(server).get(o.town).ifPresent(t -> Roads.tell(server, t,
                        Notify.text("civ.shaping.finished", o.choice.label(), o.site.width(), o.site.depth(), o.site.x0(), o.site.z0())));
            }
        }
        if (dirty) d.setDirty();
    }

    /** Shapes one column to its target height, keeping its top block; any built block in the way leaves it be. */
    static void shape(ServerLevel level, int x, int z, ShapeRules.Site site, ShapeRules.Choice choice) {
        Optional<dev.primordia.core.civ.road.RoadRules.Ground> g = Roads.ground(level, x, z);
        if (g.isEmpty() || g.get().water()) return;
        int top = g.get().y();
        int target = ShapeRules.target(choice, site, top);
        if (target == top) return;
        BlockPos topPos = new BlockPos(x, top, z);
        BlockState surface = level.getBlockState(topPos);
        if (!TownStreets.natural(RoadLayer.id(surface))) return;
        if (target < top) {
            for (int y = target; y <= top; y++) if (!TownStreets.natural(RoadLayer.id(level.getBlockState(new BlockPos(x, y, z))))) return;
            for (int y = target + 1; y <= top + 1; y++) clear(level, new BlockPos(x, y, z));
            RoadLayer.set(level, new BlockPos(x, target, z), surface);
        } else {
            for (int y = top + 1; y <= target + 1; y++) {
                BlockState s = level.getBlockState(new BlockPos(x, y, z));
                if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return;
            }
            BlockState fill = surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.PODZOL) || surface.is(Blocks.MYCELIUM) ? Blocks.DIRT.defaultBlockState() : surface;
            clear(level, topPos.above());
            for (int y = top; y < target; y++) RoadLayer.set(level, new BlockPos(x, y, z), fill);
            RoadLayer.set(level, new BlockPos(x, target, z), surface);
        }
    }

    /** Clears a plant or a block of natural ground, never a built block. */
    static void clear(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.isAir()) return;
        if (TownStreets.natural(RoadLayer.id(s)) || s.canBeReplaced() && s.getFluidState().isEmpty())
            RoadLayer.set(level, at, Blocks.AIR.defaultBlockState());
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    /** Orders an earthwork without the stake or payment (tests). */
    public static Order forTestsOrder(MinecraftServer server, UUID town, String dim, ShapeRules.Site site, ShapeRules.Choice choice) {
        return add(server, town, dim, site, choice);
    }

    public static void forTestsPass(MinecraftServer server) {
        pass(server);
    }

    public static int forTestsDone(Order o) {
        return o.done;
    }
}

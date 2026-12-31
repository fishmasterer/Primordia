package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ShipJob;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The dry dock: a ship on a pad built one module at a time ({@link ShipJob}), from the chests round the pad and then from the
 * builder's own inventory. It works while the pad is loaded, whoever is there. A job belongs to the ship that is out, so
 * there is one for each owner; it is saved with the ships and goes on after a restart.
 *
 * <p>Items are taken only as a module goes on, and the job remembers every one, so it can end in two ways and no other:
 * {@link #finish}, which gives back what came off and wasn't used, and {@link #stop}, which gives back all it took.
 */
public final class DryDock {
    private DryDock() {}

    /** Chests this far from the pad, on the same owner's land, are used: any beside the biggest landing deck, or under it. */
    static final int CHESTS = dev.primordia.core.voyage.ship.DeckRules.reach(dev.primordia.core.voyage.ship.ShipClass.C) + 2;
    /** A container has to hold more slots than this: furnaces, hoppers and crafters are left alone. */
    private static final int STORAGE = 9;
    /** How often a job that is short of something looks again, in ticks. */
    private static final int LOOK = 20;

    /** A job at a pad. {@code wait} counts ticks to the next step and isn't saved. */
    static final class Job {
        final Voyage.Site pad;
        ShipJob job;
        int wait;
        /** Whether it has said that what is aboard no longer fits. */
        private boolean full;
        /** What it said it was short of last, so it says so once. */
        Map<String, Integer> told = Map.of();

        Job(Voyage.Site pad, ShipJob job) {
            this.pad = pad;
            this.job = job;
        }

        CompoundTag write() {
            CompoundTag t = new CompoundTag(), taken = new CompoundTag();
            t.putString("Dim", pad.dim());
            t.putLong("Pos", pad.pos().asLong());
            t.putString("Kind", job.kind().name());
            t.putString("From", job.from().encode());
            t.putString("To", job.to().encode());
            t.putInt("Done", job.done());
            job.taken().forEach(taken::putInt);
            t.put("Taken", taken);
            t.putUUID("Builder", job.builder());
            return t;
        }

        static Optional<Job> read(CompoundTag t) {
            Optional<ShipLayout> from = ShipLayout.decode(t.getString("From")), to = ShipLayout.decode(t.getString("To"));
            if (from.isEmpty() || to.isEmpty() || !t.hasUUID("Builder")) return Optional.empty();
            ShipJob.Kind kind = ShipJob.Kind.REFIT;
            for (ShipJob.Kind k : ShipJob.Kind.values()) if (k.name().equals(t.getString("Kind"))) kind = k;
            Map<String, Integer> taken = new LinkedHashMap<>();
            CompoundTag items = t.getCompound("Taken");
            for (String k : items.getAllKeys()) taken.put(k, items.getInt(k));
            return Optional.of(new Job(new Voyage.Site(t.getString("Dim"), BlockPos.of(t.getLong("Pos"))),
                    new ShipJob(kind, from.get(), to.get(), t.getInt("Done"), taken, t.getUUID("Builder"))));
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    /** Set by tests in place of the option, or null. */
    @Nullable public static Integer forTestsSeconds;

    private static int seconds() {
        return forTestsSeconds != null ? forTestsSeconds : PrimordiaConfig.get(PrimordiaConfig.DRY_DOCK_SECONDS);
    }

    /** Whether the dry dock is at work on this ship. */
    public static boolean busy(ShipEntity ship) {
        return ship.work() != null;
    }

    // ---- starting ---------------------------------------------------------------------------------------------

    /**
     * Starts building at a pad. The caller has checked that the player may, and that the ship passes its flight check. In
     * creative it is done at once for nothing; with {@code dryDockSeconds} at 0 at once, if everything is there.
     *
     * @param owner whose ship it is; a new ship becomes the one that is out, and the one before it goes to the hangar
     * @return whether it was started or done
     */
    static boolean start(ServerPlayer builder, ServerLevel level, BlockPos pos, UUID owner, ShipJob job) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        if (d.jobs.containsKey(owner)) return false;
        boolean free = builder.getAbilities().instabuild, now = free || seconds() == 0 || job.finished();
        if (free) while (!job.finished()) job = job.with(job.missing()).next();
        else if (now) {
            while (!job.finished()) {
                job = job.with(take(level, pos, builder, job.missing()));
                if (!job.missing().isEmpty()) {
                    give(level, pos, builder, job.taken());
                    Notify.chat(builder, Notify.Tone.NOTE, "voyage.pad.needs", job.to().name(), Voyage.describe(new ShipJob(job.kind(), job.from(), job.to(), 0, Map.of(), owner).toCome()));
                    return false;
                }
                job = job.next();
            }
        }
        if (job.kind() != ShipJob.Kind.REFIT) {
            boolean room = Hangars.makeRoom(d, level.getServer(), owner);
            ShipRecord r = d.ship(owner).orElse(ShipRecord.fresh(owner, job.to()));
            if (!room || Hangars.body(d, level, pos, r, builder.getYRot()) == null) {
                if (!free) give(level, pos, builder, job.taken());
                return false;
            }
        }
        Job j = new Job(new Voyage.Site(Voyage.dim(level), pos.immutable()), job);
        if (now) return finish(level, d, owner, j, free);
        d.jobs.put(owner, j);
        d.setDirty();
        body(d, level.getServer(), owner).ifPresent(b -> {
            b.ejectPassengers();
            b.showWork(j.job);
        });
        level.playSound(null, pos, PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.5f, 1.4f);
        Notify.bar(builder, Notify.Tone.NEWS, "voyage.dock.started", job.to().name());
        return true;
    }

    /**
     * Rebuilds a ship at the Yard of an empire's headquarters: at once, by the Yard's own crew, from what the builder carries
     * and what is in the ship's hold. What comes off goes to the builder.
     */
    static boolean yard(ServerPlayer builder, BlockPos post, ShipEntity ship, ShipJob job) {
        ServerLevel level = builder.serverLevel();
        boolean free = builder.getAbilities().instabuild;
        List<IItemHandler> hold = List.of(new net.neoforged.neoforge.items.wrapper.InvWrapper(ship.bay()));
        Map<String, Integer> lacks = new LinkedHashMap<>();
        if (!free) { // looked at first, so that nothing is taken out of the hold and put back somewhere else
            Map<String, Integer> all = new ShipJob(job.kind(), job.from(), job.to(), 0, Map.of(), job.builder()).toCome();
            all.forEach((id, n) -> {
                int has = count(hold, builder, id);
                if (has < n) lacks.put(id, n - has);
            });
        }
        if (!lacks.isEmpty()) {
            Notify.chat(builder, Notify.Tone.NOTE, "voyage.yard.needs", job.to().name(), Voyage.describe(lacks));
            return false;
        }
        while (!job.finished()) job = job.with(free ? job.missing() : take(hold, builder, job.missing())).next();
        return finish(level, Voyage.Data.get(level.getServer()), ship.owner(), new Job(new Voyage.Site(Voyage.dim(level), post.immutable()), job), free, true);
    }

    private static Optional<ShipEntity> body(Voyage.Data d, MinecraftServer server, UUID owner) {
        return d.ship(owner).flatMap(r -> Voyage.findBody(server, r));
    }

    // ---- working ----------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        if (d.jobs.isEmpty()) return;
        for (Map.Entry<UUID, Job> e : List.copyOf(d.jobs.entrySet())) work(server, d, e.getKey(), e.getValue());
    }

    private static void work(MinecraftServer server, Voyage.Data d, UUID owner, Job j) {
        ServerLevel level = Jumps.level(server, j.pad.dim());
        if (level == null || !level.isLoaded(j.pad.pos())) return;
        if (level.getBlockState(j.pad.pos()).isAir()) { // the pad is gone
            stop(level, d, owner, j);
            return;
        }
        if (++j.wait < seconds() * 20) return;
        ServerPlayer builder = server.getPlayerList().getPlayer(j.job.builder());
        if (j.job.finished()) {
            if (!finish(level, d, owner, j, false)) j.wait -= LOOK;
            return;
        }
        Map<String, Integer> found = take(level, j.pad.pos(), builder, j.job.missing());
        if (!found.isEmpty()) {
            j.job = j.job.with(found);
            d.setDirty();
        }
        Map<String, Integer> lacks = j.job.missing();
        if (!lacks.isEmpty()) {
            j.wait -= LOOK;
            if (!lacks.equals(j.told)) {
                j.told = lacks;
                if (builder != null) Notify.bar(builder, Notify.Tone.NOTE, "voyage.dock.waits", j.job.to().name(), Voyage.describe(lacks));
                show(server, owner, j);
            }
            return;
        }
        ShipJob.Step step = j.job.steps().get(j.job.done());
        j.job = j.job.next();
        j.wait = 0;
        j.told = Map.of();
        d.setDirty();
        body(d, server, owner).ifPresent(b -> {
            b.showWork(j.job);
            Vec3 at = b.position().add(0, 1, 0);
            if (step.module() != null) {
                double[] p = dev.primordia.core.voyage.ShipMesh.middle(b.design(), step.module());
                at = b.position().add(new Vec3(p[0], p[1], p[2]).yRot(-b.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 14, 0.7, 0.6, 0.7, 0.2);
            level.playSound(null, at.x, at.y, at.z, PrimordiaSounds.CLANG.get(), SoundSource.BLOCKS, 0.5f, step.on() ? 1.2f : 0.8f);
        });
        show(server, owner, j);
        if (j.job.finished()) finish(level, d, owner, j, false);
    }

    /**
     * The ship is built: its record and its body become what was wanted, and what came off and wasn't used comes back. Only
     * a cargo that has no room any more holds it up.
     */
    private static boolean finish(ServerLevel level, Voyage.Data d, UUID owner, Job j, boolean free) {
        return finish(level, d, owner, j, free, false);
    }

    /** @param yard at an empire's Yard: what comes off goes to the builder, and the tank is filled only for who pays */
    private static boolean finish(ServerLevel level, Voyage.Data d, UUID owner, Job j, boolean free, boolean yard) {
        MinecraftServer server = level.getServer();
        ShipJob job = j.job;
        Optional<ShipRecord> rec = d.ship(owner);
        if (rec.isEmpty()) {
            stop(level, d, owner, j);
            return false;
        }
        Optional<ShipEntity> body = Voyage.findBody(server, rec.get());
        ServerPlayer builder = server.getPlayerList().getPlayer(job.builder());
        if (body.isPresent() && !Voyage.aboard(body.get()).fits(dev.primordia.core.voyage.ship.ShipStats.of(job.to()))) {
            if (builder != null && !j.full) Notify.bar(builder, Notify.Tone.NOTE, "voyage.dock.no_room", job.to().name());
            j.full = true;
            return false;
        }
        d.jobs.remove(owner);
        ShipJob.End end = job.end(rec.get().owed());
        ShipRecord r = rec.get().withDesign(job.to()).withOwed(end.owed());
        if (job.kind() == ShipJob.Kind.NEW) r = r.withEnergy(r.stats().tank()); // a new ship comes with a full tank
        d.putShip(r);
        body.ifPresent(b -> {
            b.showWork(null);
            if (job.kind() == ShipJob.Kind.REFIT) b.refit(job.to());
            Docking.refitted(b);
            level.sendParticles(ParticleTypes.END_ROD, b.getX(), b.getY() + 0.8, b.getZ(), 30, 1, 0.5, 1, 0.05);
        });
        if (!free) give(yard ? List.of() : chests(level, j.pad.pos()), level, j.pad.pos(), builder, end.back());
        if (!yard) Voyage.recharge(server, owner);
        level.playSound(null, j.pad.pos(), PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.9f, job.kind() == ShipJob.Kind.REFIT ? 1.0f : 0.8f);
        for (UUID id : java.util.Set.of(owner, job.builder().equals(owner) ? new UUID(0, 0) : job.builder())) {
            if (!(server.getPlayerList().getPlayer(id) instanceof ServerPlayer p)) continue;
            if (id.equals(owner)) for (ShipPart tool : job.to().belt())
                if (!job.from().belt().contains(tool)) dev.primordia.neoforge.stage.Transitions.award(p, "voyage/" + tool.id);
            if (job.kind() == ShipJob.Kind.REFIT) Notify.toast(p, "voyage.toast.refit", Notify.text("voyage.editor.refitted", job.to().name()));
            else Notify.toast(p, "voyage.toast.ship_ready", Notify.text(dev.primordia.neoforge.voyage.space.Deep.on() ? "voyage.pad.ship_ready_space" : "voyage.pad.ship_ready", job.to().name(),
                    dev.primordia.core.galaxy.DeepRules.LEAVE, net.minecraft.network.chat.Component.keybind("key.primordia.galaxy_map")));
        }
        close(server, owner, job);
        return true;
    }

    /**
     * Ends a job early: everything taken comes back and the ship is what it was. A new ship is gone again, and the one it
     * replaced comes back out.
     */
    static void stop(ServerLevel level, Voyage.Data d, UUID owner, Job j) {
        MinecraftServer server = level.getServer();
        if (d.jobs.remove(owner) == null) return;
        d.setDirty();
        Optional<ShipEntity> body = body(d, server, owner);
        body.ifPresent(b -> b.showWork(null));
        ServerPlayer builder = server.getPlayerList().getPlayer(j.job.builder());
        if (j.job.kind() != ShipJob.Kind.REFIT) {
            body.ifPresent(b -> {
                b.spillBay(); // nothing can have been put in it, but nothing is ever lost with it either
                b.discard();
            });
            Hangars.newestOut(d, level, j.pad.pos(), owner);
        }
        give(level, j.pad.pos(), builder, j.job.taken());
        if (builder != null) Notify.bar(builder, Notify.Tone.NOTE, "voyage.dock.stopped", j.job.to().name());
        close(server, owner, j.job);
    }

    /** Stops every job at a pad that is no more. */
    static void padGone(ServerLevel level, BlockPos pos) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        Voyage.Site site = new Voyage.Site(Voyage.dim(level), pos.immutable());
        for (var e : List.copyOf(d.jobs.entrySet())) if (e.getValue().pad.equals(site)) stop(level, d, e.getKey(), e.getValue());
    }

    // ---- the screen at the pad --------------------------------------------------------------------------------

    /** Shows a player the job on their ship, if there is one. */
    static boolean open(ServerPlayer p, UUID owner) {
        Job j = Voyage.Data.get(p.server).jobs.get(owner);
        if (j == null) return false;
        Net.send(p, message(owner, j, true));
        return true;
    }

    private static VoyagePayloads.Dock message(UUID owner, Job j, boolean open) {
        return new VoyagePayloads.Dock(j.pad.pos(), owner, j.job.to().encode(), j.job.done(), j.job.steps().size(), j.job.missing(), open);
    }

    /** Tells the owner and the builder how it stands; their game shows it only if the screen is open. */
    private static void show(MinecraftServer server, UUID owner, Job j) {
        for (UUID id : owner.equals(j.job.builder()) ? List.of(owner) : List.of(owner, j.job.builder()))
            if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer p) Net.send(p, message(owner, j, false));
    }

    private static void close(MinecraftServer server, UUID owner, ShipJob job) {
        VoyagePayloads.Dock over = new VoyagePayloads.Dock(BlockPos.ZERO, owner, "", 0, 0, Map.of(), false);
        for (UUID id : owner.equals(job.builder()) ? List.of(owner) : List.of(owner, job.builder()))
            if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer p) Net.send(p, over);
    }

    /** Stop, pressed at the pad: for the owner of the ship and whoever is building it. */
    public static boolean stop(ServerPlayer p, UUID owner) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Job j = d.jobs.get(owner);
        if (j == null || !p.getUUID().equals(owner) && !p.getUUID().equals(j.job.builder())) return false;
        if (!Voyage.dim(p.level()).equals(j.pad.dim()) || !near(p, j.pad.pos())) return false;
        stop(p.serverLevel(), d, owner, j);
        return true;
    }

    // ---- items ------------------------------------------------------------------------------------------------

    private static boolean near(ServerPlayer p, BlockPos pos) {
        double reach = Voyage.PARK + Voyage.REACH;
        return p.distanceToSqr(pos.getCenter()) <= reach * reach;
    }

    /** The storage round a pad, nearest first. */
    private static List<IItemHandler> chests(ServerLevel level, BlockPos pos) {
        var land = Claims.ownerAt(level.getServer(), level.dimension(), pos); // a neighbour's chests are never touched
        List<BlockEntity> near = new ArrayList<>();
        for (int cx = pos.getX() - CHESTS >> 4; cx <= pos.getX() + CHESTS >> 4; cx++) for (int cz = pos.getZ() - CHESTS >> 4; cz <= pos.getZ() + CHESTS >> 4; cz++) {
            if (!(level.getChunkSource().getChunkNow(cx, cz) instanceof LevelChunk c)) continue;
            for (BlockEntity be : c.getBlockEntities().values()) {
                BlockPos at = be.getBlockPos().subtract(pos);
                if (Math.max(Math.max(Math.abs(at.getX()), Math.abs(at.getY())), Math.abs(at.getZ())) <= CHESTS
                        && Claims.ownerAt(level.getServer(), level.dimension(), be.getBlockPos()).equals(land)) near.add(be);
            }
        }
        near.sort(java.util.Comparator.<BlockEntity>comparingDouble(b -> b.getBlockPos().distSqr(pos)).thenComparingLong(b -> b.getBlockPos().asLong()));
        List<IItemHandler> out = new ArrayList<>();
        for (BlockEntity be : near) {
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            for (Direction side : Direction.values())
                if (h == null) h = level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, side);
            if (h != null && h.getSlots() > STORAGE) out.add(h);
        }
        return out;
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** Only plain items are taken: never one with a name, a spell or a wear on it. */
    private static boolean plain(ItemStack s, Item item) {
        return s.is(item) && s.isComponentsPatchEmpty();
    }

    /** Takes as much of this as there is, from the chests and then from the builder if they are there. What it got. */
    static Map<String, Integer> take(ServerLevel level, BlockPos pos, @Nullable ServerPlayer builder, Map<String, Integer> want) {
        if (want.isEmpty()) return new LinkedHashMap<>();
        return take(chests(level, pos), builder != null && builder.level() == level && near(builder, pos) ? builder : null, want);
    }

    private static Map<String, Integer> take(List<IItemHandler> chests, @Nullable ServerPlayer from, Map<String, Integer> want) {
        Map<String, Integer> got = new LinkedHashMap<>();
        want.forEach((id, n) -> {
            Item item = item(id);
            int left = n;
            for (IItemHandler h : chests) for (int i = 0; i < h.getSlots() && left > 0; i++) {
                if (!plain(h.getStackInSlot(i), item)) continue;
                while (left > 0) {
                    ItemStack out = h.extractItem(i, left, false);
                    if (out.isEmpty()) break;
                    left -= out.getCount();
                }
            }
            if (from != null) for (ItemStack s : from.getInventory().items) {
                if (left <= 0 || !plain(s, item)) continue;
                int some = Math.min(left, s.getCount());
                s.shrink(some);
                left -= some;
            }
            if (left < n) got.put(id, n - left);
        });
        return got;
    }

    /** How many there are in the chests of each item that something on a ship is made of. */
    static net.minecraft.nbt.CompoundTag near(ServerLevel level, BlockPos pos) {
        return holds(chests(level, pos));
    }

    /** The same in a ship's own hold. */
    static net.minecraft.nbt.CompoundTag aboard(ShipEntity ship) {
        return holds(List.of(new net.neoforged.neoforge.items.wrapper.InvWrapper(ship.bay())));
    }

    private static net.minecraft.nbt.CompoundTag holds(List<IItemHandler> chests) {
        Map<Item, String> wanted = new java.util.HashMap<>();
        for (String module : dev.primordia.core.voyage.ship.Modules.ids())
            for (String id : dev.primordia.core.voyage.ship.Modules.get(module).orElseThrow().cost().keySet()) wanted.put(item(id), id);
        for (dev.primordia.core.voyage.ShipPart tool : dev.primordia.core.voyage.ShipPart.values()) for (String id : tool.cost.keySet()) wanted.put(item(id), id);
        net.minecraft.nbt.CompoundTag out = new net.minecraft.nbt.CompoundTag();
        for (IItemHandler h : chests) for (int i = 0; i < h.getSlots(); i++) {
            ItemStack s = h.getStackInSlot(i);
            String id = wanted.get(s.getItem());
            if (id != null && plain(s, s.getItem())) out.putInt(id, out.getInt(id) + s.getCount());
        }
        return out;
    }

    /** How many of an item {@link #take} would find. */
    static int count(ServerLevel level, BlockPos pos, ServerPlayer builder, String id) {
        return count(chests(level, pos), builder, id);
    }

    private static int count(List<IItemHandler> chests, ServerPlayer builder, String id) {
        Item item = item(id);
        int n = 0;
        for (IItemHandler h : chests) for (int i = 0; i < h.getSlots(); i++) if (plain(h.getStackInSlot(i), item)) n += h.getStackInSlot(i).getCount();
        for (ItemStack s : builder.getInventory().items) if (plain(s, item)) n += s.getCount();
        return n;
    }

    public static int forTestsCount(ServerPlayer p, BlockPos pos, String id) {
        return count(p.serverLevel(), pos, p, id);
    }

    public static Map<String, Integer> forTestsTake(ServerPlayer p, BlockPos pos, Map<String, Integer> want) {
        return take(p.serverLevel(), pos, p, want);
    }

    /** Gives items back: into the chests, then to the builder if they are there, and the rest falls on the pad. */
    static void give(ServerLevel level, BlockPos pos, @Nullable ServerPlayer builder, Map<String, Integer> items) {
        if (!items.isEmpty()) give(chests(level, pos), level, pos, builder, items);
    }

    private static void give(List<IItemHandler> chests, ServerLevel level, BlockPos pos, @Nullable ServerPlayer builder, Map<String, Integer> items) {
        boolean reach = builder != null && builder.level() == level && near(builder, pos);
        items.forEach((id, n) -> {
            Item item = item(id);
            int max = item.getDefaultMaxStackSize();
            for (int left = n; left > 0; left -= max) {
                ItemStack s = new ItemStack(item, Math.min(left, max));
                for (IItemHandler h : chests) if (!s.isEmpty()) s = ItemHandlerHelper.insertItemStacked(h, s, false);
                if (reach && !s.isEmpty()) builder.getInventory().add(s);
                if (s.isEmpty()) continue;
                ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, s);
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
        });
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** How far the job on a player's ship is, or empty when there is none. */
    public static Optional<ShipJob> forTestsJob(MinecraftServer server, UUID owner) {
        return Optional.ofNullable(Voyage.Data.get(server).jobs.get(owner)).map(j -> j.job);
    }

    /** Does the next step of a job now, or looks for what it is short of. */
    public static void forTestsStep(MinecraftServer server, UUID owner) {
        Voyage.Data d = Voyage.Data.get(server);
        Job j = d.jobs.get(owner);
        if (j == null) return;
        j.wait = 1 << 20;
        work(server, d, owner, j);
    }
}

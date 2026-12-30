package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.BodyMorph;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.tribe.JobBodies.Plan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.EditorSafety;
import dev.primordia.neoforge.network.JobBodyPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SaveGenomePayload;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.species.GenomeSync;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The bodies a chief designed for its tribe's jobs, in world data {@code primordia_tribe_bodies}, and kin growing into them
 * (docs/job-bodies.md). Rules: {@link JobBodies} and {@link BodyMorph}.
 */
public final class JobBodyData extends SavedData {
    public static final String NAME = "primordia_tribe_bodies";
    public static final Factory<JobBodyData> FACTORY = new Factory<>(JobBodyData::new, JobBodyData::load, null);

    private final Map<UUID, JobBodies> tribes = new HashMap<>();

    public static JobBodyData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static JobBodies of(MinecraftServer server, UUID tribe) {
        return get(server).tribes.getOrDefault(tribe, JobBodies.NONE);
    }

    /** A disbanded tribe's designs go with it. Returns the DNA that was spent on them. */
    public static int forget(MinecraftServer server, UUID tribe) {
        JobBodyData d = get(server);
        JobBodies had = d.tribes.remove(tribe);
        if (had == null) return 0;
        d.setDirty();
        return had.designs().values().stream().mapToInt(Genome::dnaSpent).sum();
    }

    // ---- designing -------------------------------------------------------------------------------------------

    /** Opens the editor on the body for a job, for a chief by their Totem or a Nest. */
    public static boolean open(ServerPlayer p, Plan plan) {
        Optional<Tribe> t = here(p);
        if (t.isEmpty()) return false;
        dev.primordia.neoforge.data.Evolution.sync(p);
        boolean nest = NestBlock.nestNear(p.level(), p.blockPosition());
        if (nest) EditorSafety.opened(p); // the Totem is no shelter from a raid
        Net.send(p, new JobBodyPayload.Open(plan.id(), of(p.server, t.get().id()).draft(plan, t.get().copy().body()), nest));
        return true;
    }

    /** The chief's tribe, if they may shape its bodies from where they stand. */
    private static Optional<Tribe> here(ServerPlayer p) {
        Optional<Tribe> t = Tribes.ledBy(p).map(x -> Tribes.refreshed(p.server, x)).filter(x -> x.copy().body() != null);
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.bodies.chief");
            return t;
        }
        boolean near = p.serverLevel().dimension().location().toString().equals(t.get().totem().dim()) && Tribes.totemPos(t.get()).closerThan(p.blockPosition(), 64)
                || dev.primordia.neoforge.civ.HallDoors.covers(p, Tribes.totemPos(t.get())) || NestBlock.nestNear(p.level(), p.blockPosition());
        if (near) return t;
        Notify.bar(p, Notify.Tone.NOTE, "tribe.bodies.far");
        return Optional.empty();
    }

    /** Saves the body for a job: checked and paid for as the chief's own body is. The living grow into it. */
    public static SaveGenomePayload.Result save(ServerPlayer p, Plan plan, Genome proposed) {
        EditorSafety.closed(p);
        Optional<Tribe> t = here(p);
        if (t.isEmpty()) return new SaveGenomePayload.Result(false, "", 0);
        Genome before = of(p.server, t.get().id()).draft(plan, t.get().copy().body());
        if (Diet.of(proposed, PartDataLoader.INSTANCE) == Diet.NONE) return new SaveGenomePayload.Result(false, "This body needs a mouth.", 0);
        var checked = SaveGenomePayload.validateAndCharge(p, before, proposed);
        if (!checked.result().ok()) return checked.result();
        JobBodyData d = get(p.server);
        d.tribes.put(t.get().id(), of(p.server, t.get().id()).with(plan, checked.genome()));
        d.setDirty();
        Notify.event(p, "tribe", "tribe.bodies.saved." + plan.id());
        return checked.result();
    }

    // ---- growing ---------------------------------------------------------------------------------------------

    /** On a kin that is changing: the body it had, the key of the one it is to have, when it began and the steps it has done; and the job it last had a body for. */
    public static final String TAG = "PrimordiaBodyGrowth", TAG_PLAN = "PrimordiaBodyPlan";

    /**
     * Has a kin grow toward the body of the job it holds: a little every eighth of a day, also for the time it was not loaded. One
     * between jobs keeps to the last. Only the tribe's own line changes: companions, people of other cities and heroes stay as they are.
     */
    public static void grow(CreatureEntity c, Tribe t, String job, JobBodies bodies) {
        Genome chief = t.copy().body(), now = c.genome().orElse(null);
        CompoundTag data = c.getPersistentData();
        if (chief == null || now == null || c.isBaby() || c.isDowned() || !now.id().equals(chief.id())
                || !t.find(c.getUUID()).map(TribeMember::kin).orElse(false) || Heroes.get(c.getServer(), c.getUUID()).isPresent()) return;
        Optional<Plan> plan = Plan.of(job).or(() -> Plan.byId(data.getString(TAG_PLAN)));
        plan.ifPresent(x -> data.putString(TAG_PLAN, x.id()));
        Genome to = bodies.body(plan, chief);
        if (JobBodies.alike(now, to)) {
            data.remove(TAG);
            return;
        }
        long time = c.level().getGameTime(), key = key(to);
        CompoundTag growth = data.getCompound(TAG);
        Genome from = growth.contains("From") ? read(growth.getCompound("From")) : null;
        if (from == null || growth.getLong("To") != key) { // a new way to go, from the body it has by now
            growth = new CompoundTag();
            growth.put("From", write(now));
            growth.putLong("To", key);
            growth.putLong("Since", time);
            data.put(TAG, growth);
            return;
        }
        int step = BodyMorph.step(time - growth.getLong("Since"));
        if (step <= growth.getInt("Step")) return;
        growth.putInt("Step", step);
        wear(c, BodyMorph.at(from, to, step, PartDataLoader.INSTANCE));
        if (step >= BodyMorph.STEPS) data.remove(TAG);
    }

    private static void wear(CreatureEntity c, Genome body) {
        float share = c.getHealth() / Math.max(1, c.getMaxHealth());
        c.setGenome(JobBodies.unspent(body));
        c.setHealth(Math.max(1, share * c.getMaxHealth()));
        if (c.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.ENCHANT, c.getX(), c.getY() + c.getBbHeight() * 0.6, c.getZ(), 8, 0.4, 0.4, 0.4, 0.5);
    }

    private static CompoundTag write(Genome g) {
        return GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast).orElseGet(CompoundTag::new);
    }

    private static Genome read(CompoundTag tag) {
        return GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, tag).result().orElse(null);
    }

    /** The same for the same looks, whatever was spent on them and however often they were saved. */
    private static long key(Genome g) {
        return GenomeSync.key(write(new Genome(g.format(), g.id(), "", g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), 0, 0, g.build())));
    }

    /** As if a kin's change had begun at this time. */
    public static void forTestsAge(CreatureEntity c, long since) { c.getPersistentData().getCompound(TAG).putLong("Since", since); }

    public void forTestsPut(UUID tribe, JobBodies bodies) {
        tribes.put(tribe, bodies);
        setDirty();
    }

    public JobBodies forTestsOf(UUID tribe) { return tribes.getOrDefault(tribe, JobBodies.NONE); }

    // ---- saving ----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        tribes.forEach((id, bodies) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Tribe", id);
            bodies.designs().forEach((plan, body) -> c.put(plan.id(), write(body)));
            list.add(c);
        });
        tag.put("Tribes", list);
        return Versioned.stamp(tag, SaveFormats.TRIBE_BODIES);
    }

    public static JobBodyData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.TRIBE_BODIES);
        JobBodyData d = new JobBodyData();
        for (Tag t : tag.getList("Tribes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            JobBodies bodies = JobBodies.NONE;
            for (Plan plan : Plan.values()) if (c.contains(plan.id())) {
                Genome body = read(c.getCompound(plan.id()));
                if (body != null) bodies = bodies.with(plan, body);
            }
            d.tribes.put(c.getUUID("Tribe"), bodies);
        }
        return d;
    }
}

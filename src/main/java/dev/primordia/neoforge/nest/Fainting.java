package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Order;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.Recovery;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * A player's own creature that nobody gets up in time faints instead of dying: the whole saved creature goes to its
 * owner's Nest (a resident's own, else the home Nest) or, with none, to Storage, and recovers there. The numbers are in
 * {@link Recovery}; the records are kept beside Storage in {@link CreatureStorage}, so an unloaded Nest is only read
 * through the {@link NestLedger}. Tribe members, wild creatures and rivals don't faint.
 */
public final class Fainting {
    private Fainting() {}

    /** On a hero who lived in a town when it fell. */
    private static final String TOWNS = "PrimordiaLivedInTown";
    /** How often recoveries go on, in ticks. */
    private static final int STEP = 20;

    /** One recovering creature: the whole saved creature, where it recovers (null: Storage) and how far it is. */
    public static final class Recovering {
        public final CompoundTag creature;
        @Nullable GlobalPos nest;
        final boolean resident;
        int left, eaten;
        /** It is well, and only waits for its Nest to load; its owner has been told. */
        boolean well;
        /** Shown on the Creatures tab: no food for it now, and how fast it goes. Worked out again each step. */
        boolean waits;
        int speed = 1;

        Recovering(CompoundTag creature, @Nullable GlobalPos nest, boolean resident, int left) {
            this.creature = creature;
            this.nest = nest;
            this.resident = resident;
            this.left = left;
        }

        public UUID id() { return creature.getUUID("UUID"); }

        @Nullable
        public GlobalPos nest() { return nest; }

        public int left() { return left; }

        /** What the tab's clock shows: seconds left, negative while it waits for food. */
        public int clock() {
            int s = Math.max(1, left / 20 / speed);
            return waits ? -s : s;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.put("Creature", creature.copy());
            t.putInt("Left", left);
            t.putInt("Eaten", eaten);
            t.putBoolean("Resident", resident);
            t.putBoolean("Well", well);
            if (nest != null) {
                t.putString("Dim", nest.dimension().location().toString());
                t.putLong("Pos", nest.pos().asLong());
            }
            return t;
        }

        static Recovering load(CompoundTag t) {
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            GlobalPos nest = !t.contains("Pos") || dim == null ? null
                    : GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), net.minecraft.core.BlockPos.of(t.getLong("Pos")));
            Recovering r = new Recovering(t.getCompound("Creature"), nest, t.getBoolean("Resident"), t.getInt("Left"));
            r.eaten = t.getInt("Eaten");
            r.well = t.getBoolean("Well");
            return r;
        }
    }

    static void register() {
        WorldClock.every(STEP, server -> pass(server, STEP));
        NeoForge.EVENT_BUS.addListener(Fainting::slept);
    }

    /** Whether death is for good here: the server's option, and always in a Hardcore world. */
    public static boolean permanentDeath(MinecraftServer server) {
        return server.getWorldData().isHardcore() || NestConfig.get(NestConfig.PERMANENT_DEATH);
    }

    /** Whether this creature faints instead of dying: a player's own, and not a tribe's or a town's. A hero always does ({@link Heroes#dies} aside), wherever it lives. */
    public static boolean faints(CreatureEntity c) {
        if (c.arenaCopy() || Heroes.of(c).isPresent()) return true;
        return c.level() instanceof ServerLevel level && c.isTame() && c.getOwnerUUID() != null && c.groupOwner().isEmpty() && !permanentDeath(level.getServer());
    }

    /** It leaves in a puff and starts to recover. */
    public static void faint(CreatureEntity c) {
        if (c.arenaCopy()) { // or there would be two of it
            dev.primordia.neoforge.arena.ArenaPacks.fell(c);
            return;
        }
        ServerLevel level = (ServerLevel) c.level();
        MinecraftServer server = level.getServer();
        boolean hero = Heroes.of(c).isPresent();
        UUID owner = Heroes.of(c).map(Hero::owner).orElse(c.getOwnerUUID());
        c.getPersistentData().remove(TOWNS);
        if (hero && c.groupOwner().isPresent()) { // one who lives in a town recovers as its player's own, and moves back in after
            Tribes.lost(server, c.getUUID());
            Ownership.assign(c, Owner.player(owner));
            c.getPersistentData().putBoolean(TOWNS, true);
        }
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        boolean resident = c.order() == Order.NEST && c.keptAt() != null && !dev.primordia.neoforge.tribe.Pens.penned(c);
        GlobalPos nest = resident ? GlobalPos.of(level.dimension(), c.keptAt()) : homeOf(server, owner, p, c);
        if (nest != null && !stands(server, owner, nest)) nest = null;
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + c.getBbHeight() / 2, c.getZ(), 20, 0.4, 0.4, 0.4, 0.03);
        level.playSound(null, c.blockPosition(), SoundEvents.FOX_TELEPORT, SoundSource.NEUTRAL, 0.7f, 0.8f);
        String name = c.getName().getString();
        PackGear.fainting(c); // its saddlebags drop where it fell
        c.wakeForRecord();
        c.nameIfKept();
        WhoRests.fell(c);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        CreatureStorage.markHealth(tag, Recovery.WAKES_AT);
        c.discard();
        Recovering r = new Recovering(tag, nest, resident && nest != null, hero ? (int) (Recovery.TICKS / (1 + Heroes.recovers(server, owner))) : nest == null ? Recovery.STORAGE_TICKS : Recovery.TICKS);
        CreatureStorage.get(server).recover(owner, r);
        if (nest != null && resident && level.getBlockEntity(nest.pos()) instanceof NestBlockEntity n) NestJobs.assign(n); // its work goes to the others
        if (p != null) Notify.alert(p, Notify.text(nest == null ? "nest.fainting.to_storage" : "nest.fainting.to_nest", name).withStyle(net.minecraft.ChatFormatting.RED));
    }

    /** One of a player's stored creatures comes to grief far from anybody, such as a hero who led a party: it recovers as one that fainted does. */
    public static void hurt(MinecraftServer server, UUID owner, UUID id) {
        CreatureStorage storage = CreatureStorage.get(server);
        CompoundTag tag = storage.take(owner, id);
        if (tag == null) return;
        CreatureStorage.markHealth(tag, Recovery.WAKES_AT);
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        GlobalPos nest = p != null && Nests.hasHome(p) ? p.getData(Primordia.HOME).get(0) : null;
        if (nest != null && !stands(server, owner, nest)) nest = null;
        storage.recover(owner, new Recovering(tag, nest, false, (int) (Recovery.TICKS / (1 + Heroes.recovers(server, owner)))));
    }

    /** The owner's home Nest; for one who is away, their Nest nearest the creature. */
    @Nullable
    private static GlobalPos homeOf(MinecraftServer server, UUID owner, @Nullable ServerPlayer p, CreatureEntity c) {
        if (p != null && Nests.hasHome(p)) return p.getData(Primordia.HOME).get(0);
        return NestLedger.ownedBy(server, owner).stream().min(java.util.Comparator.<GlobalPos>comparingInt(g -> g.dimension().equals(c.level().dimension()) ? 0 : 1)
                .thenComparingDouble(g -> g.pos().distToCenterSqr(c.position()))).orElse(null);
    }

    /** Whether the owner's Nest still stands there as far as is known without loading it. */
    private static boolean stands(MinecraftServer server, UUID owner, GlobalPos at) {
        NestLedger.Entry e = NestLedger.get(server).nests().get(at);
        return e != null && e.owner().equals(owner) && server.getLevel(at.dimension()) != null;
    }

    /** Every recovery goes on by {@code ticks}, and the ones that are well wake where they can. */
    public static void pass(MinecraftServer server, int ticks) {
        CreatureStorage storage = CreatureStorage.get(server);
        for (UUID owner : storage.recoveringOwners())
            for (Recovering r : storage.recovering(owner)) step(server, storage, owner, r, ticks);
    }

    /** Whoever of a player's recovers is well now, for the Test menu. */
    public static void well(ServerPlayer p) {
        CreatureStorage storage = CreatureStorage.get(p.server);
        for (Recovering r : storage.recovering(p.getUUID())) {
            r.left = 0;
            step(p.server, storage, p.getUUID(), r, 0);
        }
    }

    private static void step(MinecraftServer server, CreatureStorage storage, UUID owner, Recovering r, int ticks) {
        storage.setDirty();
        if (r.nest != null && !stands(server, owner, r.nest)) { // its Nest is gone: the rest happens in Storage
            r.nest = null;
            if (Heroes.get(server, r.id()).isEmpty()) r.left = Recovery.intoStorage(r.left);
            r.waits = false;
            r.speed = 1;
        }
        if (r.left > 0) {
            boolean sickBay = dev.primordia.neoforge.voyage.SickBays.cares(server, owner), cradle = sickBay && dev.primordia.neoforge.voyage.SickBays.cradles(server, owner);
            if (r.nest == null) {
                r.speed = Recovery.speed(false, sickBay, cradle);
                r.left -= Math.min(r.left, ticks * r.speed);
            } else atNest(server, r, ticks, sickBay, cradle);
        }
        if (r.left > 0) return;
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        if (p == null) return; // it waits for them to come back
        String name = name(r);
        if (!r.well) {
            r.well = true;
            if (!lived(r)) Notify.news(p, Notify.Tone.PLAIN, r.nest == null ? "nest.fainting.well_storage" : "nest.fainting.well", name);
        }
        if (r.nest == null) {
            storage.well(owner, r);
            storage.add(owner, r.creature, true);
            if (lived(r)) backToTown(p, r);
        } else wake(p, storage, r);
    }

    private static boolean lived(Recovering r) {
        return r.creature.getCompound("NeoForgeData").getBoolean(TOWNS);
    }

    /** A hero of a town with no Nest to recover at stands by its Totem again. While that is far off, or full, they wait in Storage. */
    private static void backToTown(ServerPlayer p, Recovering r) {
        var town = Tribes.ledBy(p).orElse(null);
        ServerLevel level = town == null || !Tribes.hasRoom(p) ? null : Tribes.level(p.server, town.id()).orElse(null);
        net.minecraft.core.BlockPos at = level == null ? null : new net.minecraft.core.BlockPos(town.totem().x(), town.totem().y(), town.totem().z());
        CreatureEntity c = at == null || !level.isLoaded(at) || !level.isPositionEntityTicking(at) ? null : CreatureStorage.release(p, r.id(), level, at);
        if (c == null) {
            Notify.news(p, Notify.Tone.PLAIN, "nest.fainting.well_storage", name(r));
            return;
        }
        c.setHealth(c.getMaxHealth() * Recovery.WAKES_AT);
        Learning.teach(p, Skill.HEALING, SkillRules.RECOVERED, false);
        movesIn(p, c);
    }

    /** Whether one who lived in the player's town lives there again. */
    private static boolean movesIn(ServerPlayer p, CreatureEntity c) {
        boolean lived = c.getPersistentData().getBoolean(TOWNS);
        c.getPersistentData().remove(TOWNS);
        if (!lived || !Tribes.adopt(p, c)) return false;
        Notify.news(p, Notify.Tone.PLAIN, "civ.heroes.home", c.getName().getString());
        return true;
    }

    private static void atNest(MinecraftServer server, Recovering r, int ticks, boolean sickBay, boolean cradle) {
        var tribe = Tribes.campAt(server, r.nest);
        NestLedger.Entry entry = NestLedger.get(server).nests().get(r.nest);
        ServerLevel level = server.getLevel(r.nest.dimension());
        NestBlockEntity here = level.isLoaded(r.nest.pos()) && level.getBlockEntity(r.nest.pos()) instanceof NestBlockEntity n ? n : null;
        boolean healer;
        int food;
        if (tribe.isPresent()) {
            healer = !tribe.get().starving() && tribe.get().members().stream().anyMatch(m -> m.role().equals(JobCatalogue.HEALER));
            food = tribe.get().food();
        } else {
            healer = NestDawnPay.workers(NestLedger.yard(server, r.nest), entry.living()).stream().anyMatch(w -> w.role().equals(JobCatalogue.HEALER));
            food = here != null ? here.food() : entry.food();
        }
        r.speed = Recovery.speed(healer, sickBay, cradle);
        Recovery.State now = Recovery.atNest(r.left, r.eaten, ticks * r.speed, food);
        r.left = now.left();
        r.eaten = now.eaten();
        r.waits = now.waits();
        if (now.took() == 0) return;
        if (tribe.isPresent()) Tribes.takeFood(server, tribe.get().id(), now.took());
        else if (here != null) here.takeFood(now.took());
        else NestLedger.owe(server, r.nest, food - now.took());
    }

    /** It stands at its Nest again once that is loaded: a resident in its place, one from the pack back in the pack if there is room. */
    private static void wake(ServerPlayer p, CreatureStorage storage, Recovering r) {
        ServerLevel level = p.server.getLevel(r.nest.dimension());
        if (level == null || !level.isLoaded(r.nest.pos()) || !level.isPositionEntityTicking(r.nest.pos())
                || !(level.getBlockEntity(r.nest.pos()) instanceof NestBlockEntity nest)) return;
        storage.well(p.getUUID(), r);
        storage.add(p.getUUID(), r.creature, true);
        boolean packRoom = CreatureEntity.packSize(p) < CreatureEntity.packLimit(p);
        if (!r.resident && !packRoom && !(lived(r) && Tribes.hasRoom(p)) && (nest.isCamp() || nest.residentCount() >= nest.residentCapacity())) return; // well, in Storage
        CreatureEntity c = CreatureStorage.release(p, r.id(), level, r.nest.pos());
        if (c == null) return;
        c.setHealth(c.getMaxHealth() * Recovery.WAKES_AT);
        Learning.teach(p, Skill.HEALING, SkillRules.RECOVERED, false);
        level.sendParticles(Motes.KIN.type(), c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.4, 0.4, 0.4, 0);
        if (movesIn(p, c)) return;
        if (!r.resident && packRoom) {
            if (c.distanceTo(p) > CreatureMoves.PACK_RANGE) c.setOrder(Order.STAY); // it waits here for you
        } else if (nest.isCamp() || NestKeeping.settle(nest, c) != null) CreatureStorage.store(p, c, true);
    }

    private static String name(Recovering r) {
        return CreatureMoves.nameOf(r.creature);
    }

    /** The hours slept through at a Nest count for whoever recovers there; in Storage, wherever its owner slept. */
    private static void slept(SleepFinishedTimeEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        long hours = e.getNewTime() - level.getDayTime();
        if (hours <= 0) return;
        CreatureStorage storage = CreatureStorage.get(level.getServer());
        for (ServerPlayer p : level.players()) if (p.isSleeping()) sleptBy(p, storage, (int) Math.min(hours, Recovery.TICKS));
    }

    public static void sleptBy(ServerPlayer p, CreatureStorage storage, int ticks) {
        storage.slept(p.getUUID(), ticks);
        for (Recovering r : storage.recovering(p.getUUID())) {
            boolean there = r.nest == null || r.nest.dimension().equals(p.level().dimension())
                    && Math.hypot(r.nest.pos().getX() - p.getX(), r.nest.pos().getZ() - p.getZ()) <= dev.primordia.core.nest.NestLevels.radius(Math.max(1, NestLedger.level(p.server, r.nest)));
            if (there) step(p.server, storage, p.getUUID(), r, ticks);
        }
    }

    /** {@code owner}'s creatures recovering at the Nest at {@code at}. */
    public static List<Recovering> at(MinecraftServer server, UUID owner, GlobalPos at) {
        return CreatureStorage.get(server).recovering(owner).stream().filter(r -> at.equals(r.nest)).toList();
    }

    /** Whether {@code owner}'s creature is recovering now. */
    public static boolean recovers(MinecraftServer server, UUID owner, UUID creature) {
        return owner != null && CreatureStorage.get(server).recovering(owner).stream().anyMatch(r -> r.id().equals(creature));
    }
}

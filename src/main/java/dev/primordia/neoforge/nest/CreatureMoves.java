package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Nest's Creatures tab on the server: what it lists and the moves between pack, this Nest and storage. Every
 * move is checked again here: the player must stand by the Nest, own it to touch its residents, and have room where
 * the creature goes. At a camp (a Totem on the Nest, step 4) "This Nest" is the tribe's companion members: moving one
 * out takes it out of the tribe, and moving one in makes it a member while the tribe has room. Kin always stay.
 */
public final class CreatureMoves {
    private CreatureMoves() {}

    /** Pack members within this many blocks of the player are listed (and can be moved). */
    public static final double PACK_RANGE = 16;
    /** The player must be this close to the Nest. */
    public static final double USE_RANGE = 8;

    /** Sends the Creatures tab for {@code nest}. False if the client can't show it. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        return Net.send(p, new OpenCreaturesPayload(nest.getBlockPos(), shell(p, nest), CreatureEntity.packLimit(p), nestCapacity(p, nest),
                CreatureStorage.CAPACITY, rows(p, nest)));
    }

    /** {@code p}'s pack nearby, who lives at {@code nest}, and {@code p}'s storage. */
    public static List<Row> rows(ServerPlayer p, NestBlockEntity nest) {
        List<Row> rows = new ArrayList<>();
        for (CreatureEntity c : pack(p)) rows.add(packRow(c));
        rows.addAll(nestRows(p, nest));
        rows.addAll(boxRows(p));
        return rows;
    }

    /** One of a player's pack, as a row. */
    public static Row packRow(CreatureEntity c) {
        return row(OpenCreaturesPayload.PACK, c).hero(dev.primordia.neoforge.civ.hero.Heroes.of(c).isPresent());
    }

    /** {@code p}'s storage, with those who recover there. */
    public static List<Row> boxRows(ServerPlayer p) {
        List<Row> rows = new ArrayList<>();
        CreatureStorage.get(p.server).nameUnnamed(p.getUUID());
        for (CompoundTag t : CreatureStorage.get(p.server).of(p.getUUID())) rows.add(row(p, OpenCreaturesPayload.STORAGE, t));
        for (var r : CreatureStorage.get(p.server).recovering(p.getUUID()))
            if (r.nest() == null) rows.add(row(p, OpenCreaturesPayload.STORAGE, r.creature).recovering(r.clock()));
        return rows;
    }

    /** What the frame round every Nest tab shows of {@code nest} for {@code p}. */
    public static OpenCreaturesPayload.Shell shell(ServerPlayer p, NestBlockEntity nest) {
        boolean owner = nest.isOwner(p);
        var camp = owner ? campTribe(p, nest) : Optional.<dev.primordia.core.tribe.Tribe>empty();
        int flags = (camp.isPresent() ? OpenCreaturesPayload.Shell.CAMP : 0)
                | (dev.primordia.neoforge.tribe.Tribes.ledBy(p).isPresent() ? OpenCreaturesPayload.Shell.TRIBE : 0)
                | (dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).isPresent() ? OpenCreaturesPayload.Shell.TOWN : 0);
        List<UUID> kin = camp.map(t -> t.members().stream().filter(m -> m.kin()).map(m -> m.id()).toList()).orElse(List.of());
        return new OpenCreaturesPayload.Shell(owner, nest.ownerName(), dev.primordia.neoforge.entity.Nests.isHome(p, nest), nest.nestLevel(), flags, kin);
    }

    /** How many live at {@code nest} for its owner: its resident places, or at a camp all the tribe's places (kin too). */
    public static int nestCapacity(ServerPlayer p, NestBlockEntity nest) {
        return campTribe(p, nest).map(t -> t.cap(dev.primordia.neoforge.tribe.Tribes.maxMembers(p.server, t.id())))
                .orElse(nest.residentCapacity());
    }

    /** Who lives at {@code nest}, as rows of the This Nest column; empty unless {@code p} owns it. */
    public static List<Row> nestRows(ServerPlayer p, NestBlockEntity nest) {
        ServerLevel level = p.serverLevel();
        List<Row> rows = new ArrayList<>();
        boolean owner = nest.isOwner(p);
        var camp = campTribe(p, nest);
        if (owner && camp.isPresent()) {
            var t = camp.get();
            // Friends first: they are who you came to move. Kin live at the camp too and take its places, but stay.
            List<dev.primordia.core.tribe.TribeMember> members = new ArrayList<>(t.members());
            members.sort(java.util.Comparator.comparing(m -> m.kin() ? 1 : 0));
            for (var m : members) {
                if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()) rows.add(row(OpenCreaturesPayload.NEST, c));
                else rows.add(new Row(OpenCreaturesPayload.NEST, m.id(), "?", Optional.empty(), 1, false));
            }
        } else if (owner) {
            nest.residents().forEach((id, kept) -> {
                if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive()) rows.add(row(OpenCreaturesPayload.NEST, c).role(kept.working()));
                else rows.add(new Row(OpenCreaturesPayload.NEST, id, kept.name(), kept.body(), 1, false, kept.working()).service(kept.days())
                        .might(dev.primordia.neoforge.entity.Mights.stored(p, kept.body(), null)));
            });
        }
        // Fainted ones getting well here: a resident in its own place, one from the pack after them.
        if (owner) for (var r : Fainting.at(p.server, p.getUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), nest.getBlockPos()))) {
            rows.removeIf(w -> w.id().equals(r.id()));
            rows.add(row(p, OpenCreaturesPayload.NEST, r.creature).recovering(r.clock()));
        }
        return rows;
    }

    /** The tribe {@code p} leads, if {@code nest} is its camp (its Totem stands on the Nest). */
    static Optional<dev.primordia.core.tribe.Tribe> campTribe(ServerPlayer p, NestBlockEntity nest) {
        if (!nest.isCamp() || !(nest.getLevel().getBlockEntity(nest.getBlockPos().above()) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity totem))
            return Optional.empty();
        return dev.primordia.neoforge.tribe.Tribes.ledBy(p).filter(t -> totem.tribe().filter(t.id()::equals).isPresent());
    }

    /** {@code p}'s pack members close enough to move. */
    static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(PACK_RANGE),
                c -> inPack(p, c));
    }

    /** Whether somebody goes with them who isn't a hero, and so stays behind when they go to a battlefield. */
    public static boolean leavesBehind(ServerPlayer p) {
        return pack(p).stream().anyMatch(c -> dev.primordia.neoforge.civ.hero.Heroes.of(c).isEmpty());
    }

    private static boolean inPack(ServerPlayer p, CreatureEntity c) {
        return ofPack(p, c) && c.distanceToSqr(p) <= PACK_RANGE * PACK_RANGE;
    }

    /** Whether one is of {@code p}'s pack, however far off, in another world too: {@code isOwnedBy} only knows players of its own. */
    public static boolean ofPack(ServerPlayer p, CreatureEntity c) {
        return c.isAlive() && c.isTame() && c.groupOwner().isEmpty() && p.getUUID().equals(c.getOwnerUUID()) && c.order().inPack() && !WhoRests.waits(c);
    }

    static Row row(int place, CreatureEntity c) {
        return new Row(place, c.getUUID(), c.getName().getString(), c.genome(), c.getHealth() / Math.max(1, c.getMaxHealth()), true).service(c.work.days()).might(c.might())
                .marks(grows(c, BoxMarks.of(c.getPersistentData(), c.bond.value(), c.isAlpha(), c.level().getServer())));
    }

    private static OpenCreaturesPayload.Marks grows(CreatureEntity c, OpenCreaturesPayload.Marks m) {
        return dev.primordia.neoforge.entity.BondGrowth.offer(c).isEmpty() ? m : m.with(OpenCreaturesPayload.Marks.GROWS);
    }

    /** A saved creature's name: its own, or else its species'. */
    static String nameOf(CompoundTag t) {
        return row(OpenCreaturesPayload.STORAGE, t).name();
    }

    /** A saved creature of {@code p}'s, with its Might. */
    public static Row row(ServerPlayer p, int place, CompoundTag t) {
        Row r = row(place, t);
        var s = CreatureRecord.summary(t);
        var bond = new dev.primordia.core.companion.Bond();
        if (s.bondTimes().length > 0) bond.load(s.bondTimes(), s.want(), s.favourite());
        if (place == OpenCreaturesPayload.STORAGE)
            r = r.health(CreatureStorage.shownHealth(t, dev.primordia.neoforge.clock.WorldClock.now(p.server)));
        boolean alpha = CreatureRecord.rank(t) == dev.primordia.core.progress.StageGoals.Rank.ALPHA.ordinal();
        return r.might(dev.primordia.neoforge.entity.Mights.stored(p, r.genome(), bond)).marks(BoxMarks.of(t.getCompound(BoxMarks.DATA), bond.value(), alpha, p.server));
    }

    private static Row row(int place, CompoundTag t) {
        var summary = CreatureRecord.summary(t);
        var genome = summary.genome().flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result());
        String name = t.getString(CreatureEntity.TAG_GIVEN_NAME);
        if (name.isEmpty()) name = genome.map(dev.primordia.core.genome.Genome::name).orElse("?");
        return new Row(place, t.getUUID("UUID"), name, genome, -1, true).service(summary.nestDays()); // health: see row(p, place, t)
    }

    /** A move from the Creatures tab. Refusals are told on the action bar; the tab is sent again either way. */
    public static void move(ServerPlayer p, BlockPos pos, UUID id, int from, int to, @Nullable UUID rests) {
        if (dev.primordia.neoforge.voyage.ShipBox.is(pos)) {
            if (from != to) dev.primordia.neoforge.voyage.ShipBox.move(p, pos.getX(), id, to, rests);
            return;
        }
        if (from == to || p.distanceToSqr(pos.getCenter()) > USE_RANGE * USE_RANGE && !dev.primordia.neoforge.civ.HallDoors.covers(p, pos)) return;
        if (!(p.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(p)) return;
        if (to == OpenCreaturesPayload.SEEN) { // it knows that itself
            BoxMarks.seen(p, id);
            return;
        }
        String refusal = rests == null ? tryMove(p, nest, id, from, to) : swap(p, nest, id, from, rests);
        if (refusal != null) Notify.bar(p, Notify.Tone.DANGER, refusal);
        open(p, nest);
    }

    /** A move into or out of the camp: joining or leaving the tribe. */
    @Nullable
    private static String campMove(ServerPlayer p, NestBlockEntity nest, UUID id, int from, int to, dev.primordia.core.tribe.Tribe t) {
        ServerLevel level = p.serverLevel();
        if (to == OpenCreaturesPayload.NEST) {
            if (!dev.primordia.neoforge.tribe.Tribes.hasRoom(p)) return "nest.creatures.nest_full";
            CreatureEntity c;
            if (from == OpenCreaturesPayload.STORAGE) {
                c = CreatureStorage.release(p, id, level, nest.getBlockPos());
                if (c == null) return "nest.creatures.away";
            } else if (level.getEntity(id) instanceof CreatureEntity e && inPack(p, e)) c = e;
            else return "nest.creatures.away";
            if (!dev.primordia.neoforge.tribe.Tribes.adopt(p, c)) {
                if (from == OpenCreaturesPayload.STORAGE) CreatureStorage.store(p, c, true);
                return "nest.creatures.nest_full";
            }
            return null;
        }
        // Out of the camp: a companion member leaves the tribe.
        if (to == OpenCreaturesPayload.PACK && CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p)) return "nest.creatures.pack_full";
        if (to == OpenCreaturesPayload.STORAGE && !CreatureStorage.get(p.server).hasRoom(p.getUUID())) return "nest.creatures.storage_full";
        var member = t.find(id);
        if (member.isEmpty()) return "nest.creatures.away";
        if (member.get().kin()) return "nest.creatures.kin_stay";
        if (!(level.getEntity(id) instanceof CreatureEntity c) || !c.isAlive()) return "nest.creatures.away";
        if (to == OpenCreaturesPayload.STORAGE && c.bagsHoldItems()) return "nest.creatures.empty_bags";
        if (!dev.primordia.neoforge.tribe.Tribes.release(p, c)) return "nest.creatures.away";
        if (to == OpenCreaturesPayload.STORAGE) CreatureStorage.store(p, c, true);
        else c.setOrder(Order.FOLLOW);
        return null;
    }

    /**
     * Lets a creature go back to the wild, from the pack, this Nest or storage: it is no longer anyone's, keeps its
     * name, and walks off from where it is (a stored one from beside the Nest). Kin stay with the tribe. Returns null,
     * or the lang key of why it can't.
     */
    @Nullable
    public static String release(ServerPlayer p, NestBlockEntity nest, UUID id, int from) {
        ServerLevel level = p.serverLevel();
        CreatureEntity c;
        switch (from) {
            case OpenCreaturesPayload.STORAGE -> {
                c = CreatureStorage.release(p, id, level, nest.getBlockPos());
                if (c == null) return "nest.creatures.away";
            }
            case OpenCreaturesPayload.PACK -> {
                if (!(level.getEntity(id) instanceof CreatureEntity e) || !e.isAlive() || !inPack(p, e)) return "nest.creatures.away";
                c = e;
            }
            case OpenCreaturesPayload.NEST -> {
                if (!nest.isOwner(p)) return "nest.creatures.not_yours";
                if (!(level.getEntity(id) instanceof CreatureEntity e) || !e.isAlive()) return "nest.creatures.away";
                var camp = campTribe(p, nest);
                if (camp.isPresent()) {
                    var member = camp.get().find(id);
                    if (member.isEmpty()) return "nest.creatures.away";
                    if (member.get().kin()) return "nest.creatures.kin_stay";
                    if (!dev.primordia.neoforge.tribe.Tribes.release(p, e)) return "nest.creatures.away";
                } else {
                    if (!nest.hasResident(id) || !e.isOwnedBy(p)) return "nest.creatures.away";
                    nest.removeResident(id);
                }
                c = e;
            }
            default -> {
                return "nest.creatures.away";
            }
        }
        goWild(c);
        Notify.bar(p, Notify.Tone.NOTE, "nest.creatures.released", c.getName().getString());
        return null;
    }

    /** The creature belongs to no one again: untamed, no group, free to roam. */
    static void goWild(CreatureEntity c) {
        c.setGroupOwner(null);
        c.setOwnerUUID(null);
        c.setTame(false, true);
        c.dropMobParts();
        c.clearRestriction();
    }

    /**
     * Takes one along in the place of another of the pack, which goes into storage. Storage may be full: one goes out as the other
     * goes in. From the Nest there must be room. Nothing has moved when it returns a reason why not.
     */
    @Nullable
    public static String swap(ServerPlayer p, NestBlockEntity nest, UUID id, int from, UUID rests) {
        if (from != OpenCreaturesPayload.STORAGE && from != OpenCreaturesPayload.NEST || id.equals(rests)) return "nest.creatures.away";
        String why = mayRest(p, rests);
        if (why != null) return why;
        if (from == OpenCreaturesPayload.NEST && !CreatureStorage.get(p.server).hasRoom(p.getUUID())) return "nest.creatures.storage_full";
        CreatureEntity other = (CreatureEntity) p.serverLevel().getEntity(rests);
        BlockPos stood = other.blockPosition();
        CreatureStorage.store(p, other, true);
        why = tryMove(p, nest, id, from, OpenCreaturesPayload.PACK);
        if (why != null) CreatureStorage.release(p, rests, p.serverLevel(), stood);
        return why;
    }

    /** Why one of the pack can't go into storage now, or null. */
    @Nullable
    static String mayRest(ServerPlayer p, UUID id) {
        if (!(p.serverLevel().getEntity(id) instanceof CreatureEntity c) || !inPack(p, c)) return "nest.creatures.away";
        return c.bagsHoldItems() ? "nest.creatures.empty_bags" : null;
    }

    /** Does the move; returns null, or the lang key of why it can't be done. */
    @Nullable
    public static String tryMove(ServerPlayer p, NestBlockEntity nest, UUID id, int from, int to) {
        if (to == OpenCreaturesPayload.STAR) return BoxMarks.star(p, id) ? null : "nest.creatures.away";
        if (to == OpenCreaturesPayload.WILD && BoxMarks.starred(p, id)) return "nest.creatures.starred";
        if (to == OpenCreaturesPayload.WILD) return Fainting.recovers(p.server, p.getUUID(), id) ? "nest.creatures.recovering" : release(p, nest, id, from);
        if (Fainting.recovers(p.server, p.getUUID(), id)) return "nest.creatures.recovering";
        ServerLevel level = p.serverLevel();
        CreatureStorage storage = CreatureStorage.get(p.server);
        boolean toNest = to == OpenCreaturesPayload.NEST, toPack = to == OpenCreaturesPayload.PACK, toStorage = to == OpenCreaturesPayload.STORAGE;
        if ((from == OpenCreaturesPayload.NEST || toNest) && !nest.isOwner(p)) return "nest.creatures.not_yours";
        var camp = campTribe(p, nest);
        if (camp.isPresent() && (from == OpenCreaturesPayload.NEST || toNest)) return campMove(p, nest, id, from, to, camp.get());
        if (toPack && CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p)) return "nest.creatures.pack_full";
        if (toStorage && !storage.hasRoom(p.getUUID())) return "nest.creatures.storage_full";
        if (toNest && nest.residentCount() >= nest.residentCapacity()) return "nest.creatures.nest_full";
        switch (from) {
            case OpenCreaturesPayload.PACK, OpenCreaturesPayload.NEST -> {
                if (!(level.getEntity(id) instanceof CreatureEntity c) || !c.isAlive()) return "nest.creatures.away";
                if (from == OpenCreaturesPayload.PACK && !inPack(p, c)) return "nest.creatures.away";
                if (from == OpenCreaturesPayload.NEST && (!nest.hasResident(id) || !c.isOwnedBy(p))) return "nest.creatures.away";
                if (toStorage && c.bagsHoldItems()) return "nest.creatures.empty_bags";
                if (toStorage) {
                    if (from == OpenCreaturesPayload.NEST) nest.removeResident(id);
                    CreatureStorage.store(p, c, false);
                } else if (toPack) {
                    c.setOrder(Order.FOLLOW); // leaving the Nest frees its place there
                    nest.removeResident(id);
                } else {
                    if (!c.elements().canLiveAt(nest.place())) return "nest.creatures.cant_breathe";
                    String why = NestKeeping.settle(nest, c);
                    if (why != null) return "nest.creatures.nest_full";
                }
                return null;
            }
            case OpenCreaturesPayload.STORAGE -> {
                if (!toPack && !toNest) return null;
                CreatureEntity c = CreatureStorage.release(p, id, level, nest.getBlockPos());
                if (c == null) return "nest.creatures.away";
                boolean lives = c.elements().canLiveAt(nest.place());
                if (toNest && NestKeeping.settle(nest, c) != null) {
                    CreatureStorage.store(p, c, true);
                    return lives ? "nest.creatures.nest_full" : "nest.creatures.cant_breathe";
                }
                return null;
            }
            default -> {
                return null;
            }
        }
    }
}

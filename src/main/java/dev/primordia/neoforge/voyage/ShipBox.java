package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.BoxMarks;
import dev.primordia.neoforge.nest.CreatureMoves;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.nest.NestTravels;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Shell;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The box at a ship: the Nest's Creatures tab ({@link CreatureMoves}) with who is aboard in the place of who lives at the Nest. It opens inside
 * any ship and, with a Bone Whistle, from beside one that has landed. Who is aboard is in its owner's storage all the while, with a note on the
 * ship ({@link Berths}), so no move here can lose or double anyone: each is one step into storage or out of it.
 */
public final class ShipBox {
    private ShipBox() {}

    /** How near a landed ship's hull the player must stand, in blocks. */
    private static final double REACH = 8;
    /** The height that says a place is no Nest's but a ship's, whose plot is its x. No world has blocks there. */
    private static final int MARK = -2048;

    /** The ship as the player has it before them. {@code body} is null while it isn't loaded. */
    private record At(int plot, ShipRecord ship, @Nullable ShipEntity body, boolean inside) {}

    /** Whether a place the Creatures tab names is a ship. */
    public static boolean is(BlockPos pos) {
        return pos.getY() == MARK;
    }

    private static Optional<At> at(ServerPlayer p, int plot) {
        if (plot <= 0 || BoardRules.hostilePlot(plot) || !p.isAlive() || p.isSpectator()) return Optional.empty();
        ShipEntity body = Interiors.body(p.server, plot).orElse(null);
        boolean inside = Interiors.plotOf(p) == plot;
        if (!inside && (body == null || body.level() != p.level() || !body.onGround() || body.distanceToHull(p.position()) > REACH * REACH)) return Optional.empty();
        return Interiors.record(p.server, plot).filter(r -> Hangars.mayCrew(p.server, p.getUUID(), r.owner())).map(r -> new At(plot, r, body, inside));
    }

    /** Opens the box in the ship the player is in. False if they may not bring creatures aboard it. */
    static boolean open(ServerPlayer p) {
        return at(p, Interiors.plotOf(p)).filter(at -> send(p, at)).isPresent();
    }

    /** A Bone Whistle used on a ship. False if it is nobody's, and the click means what it always does. */
    static boolean open(ServerPlayer p, ShipEntity ship) {
        ShipRecord r = ShipTools.record(ship).orElse(null);
        if (r == null) return false;
        if (!Hangars.mayCrew(p.server, p.getUUID(), r.owner())) Notify.bar(p, Notify.Tone.DANGER, "voyage.mate.not_yours");
        else if (!ship.onGround()) Notify.bar(p, Notify.Tone.NOTE, "voyage.box.land");
        else at(p, Interiors.plotted(p.server, r).plot()).ifPresent(at -> send(p, at));
        return true;
    }

    private static boolean send(ServerPlayer p, At at) {
        int flags = Shell.SHIP | (at.inside ? Shell.INSIDE : 0) | (dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).isPresent() ? Shell.TOWN : 0);
        return Net.send(p, new OpenCreaturesPayload(new BlockPos(at.plot, MARK, 0), new Shell(true, at.ship.design().name(), true, 0, flags, List.of()),
                CreatureEntity.packLimit(p), Berths.places(at.ship), CreatureStorage.CAPACITY, rows(p, at)));
    }

    private static List<Row> rows(ServerPlayer p, At at) {
        List<Row> rows = new ArrayList<>();
        for (CreatureEntity c : pack(p, at.plot)) rows.add(CreatureMoves.packRow(c));
        Set<UUID> aboard = new HashSet<>();
        for (Berths.Mate m : Berths.mates(p.server, at.plot)) {
            String job = m.job().map(j -> j.id()).orElse("off");
            aboard.add(m.id());
            Optional<CompoundTag> mine = m.owner().equals(p.getUUID()) ? CreatureStorage.get(p.server).stored(m.owner(), m.id()) : Optional.empty();
            rows.add(mine.map(t -> CreatureMoves.row(p, OpenCreaturesPayload.NEST, t).role(job))
                    .orElseGet(() -> new Row(OpenCreaturesPayload.NEST, m.id(), m.name(), Optional.of(m.body()), -1, false, job)));
        }
        for (Row r : CreatureMoves.boxRows(p)) if (!aboard.contains(r.id())) rows.add(r);
        return rows;
    }

    /** The player's pack that can go aboard or into the box: with them, and for one who is inside also those who wait by the landed ship. */
    static List<CreatureEntity> pack(ServerPlayer p, int plot) {
        List<CreatureEntity> out = new ArrayList<>();
        boolean inside = Interiors.plotOf(p) == plot;
        near(out, p, p.serverLevel(), inside ? Interiors.bounds(plot) : p.getBoundingBox().inflate(CreatureMoves.PACK_RANGE));
        if (inside) Interiors.body(p.server, plot).filter(ShipEntity::onGround).ifPresent(s -> near(out, p, (ServerLevel) s.level(), s.getBoundingBox().inflate(CreatureMoves.PACK_RANGE)));
        return out;
    }

    private static void near(List<CreatureEntity> out, ServerPlayer p, ServerLevel level, AABB where) {
        out.addAll(level.getEntitiesOfClass(CreatureEntity.class, where, c -> CreatureMoves.ofPack(p, c) && !c.isDowned() && !c.isVehicle() && !c.isPassenger()));
    }

    /** A move from the box at a ship. Refusals are told on the action bar; the box is sent again either way. */
    public static void move(ServerPlayer p, int plot, UUID id, int to, @Nullable UUID rests) {
        At at = at(p, plot).orElse(null);
        if (at == null) return;
        if (to == OpenCreaturesPayload.SEEN) {
            BoxMarks.seen(p, id);
            return;
        }
        String name = rows(p, at).stream().filter(r -> r.id().equals(id)).findFirst().map(Row::name).orElse("?"), no = tryMove(p, at, id, to, rests);
        if (no != null) Notify.bar(p, Notify.Tone.DANGER, no, name);
        send(p, at);
    }

    /** Does the move; returns null, or the lang key of why it can't be done, and then nobody has moved. */
    @Nullable
    private static String tryMove(ServerPlayer p, At at, UUID id, int to, @Nullable UUID rests) {
        if (to == OpenCreaturesPayload.STAR) return BoxMarks.star(p, id) ? null : "nest.creatures.away";
        if (Fainting.recovers(p.server, p.getUUID(), id)) return "nest.creatures.recovering";
        List<CreatureEntity> pack = pack(p, at.plot);
        return switch (to) {
            case OpenCreaturesPayload.NEST -> Berths.add(p, at.plot, at.ship, id);
            case OpenCreaturesPayload.STORAGE -> {
                if (Berths.mates(p.server, at.plot).stream().anyMatch(m -> m.id().equals(id))) yield Berths.home(p, at.plot, at.ship, id);
                CreatureEntity c = find(pack, id);
                if (c == null) yield "nest.creatures.away";
                if (c.bagsHoldItems()) yield "nest.creatures.empty_bags";
                yield CreatureStorage.store(p, c, false) ? null : "nest.creatures.storage_full";
            }
            case OpenCreaturesPayload.PACK -> along(p, at, id, pack, rests);
            default -> "nest.creatures.away"; // nobody is let go into the wild from a ship
        };
    }

    /** One comes out of storage to walk with the player, whether it was aboard or not. A ship goes everywhere, so nobody fresh comes out of it in a fight. */
    @Nullable
    private static String along(ServerPlayer p, At at, UUID id, List<CreatureEntity> pack, @Nullable UUID rests) {
        if (CreatureStorage.get(p.server).stored(p.getUUID(), id).isEmpty()) return "nest.creatures.away";
        if (NestTravels.fights(p)) return "voyage.box.fight";
        CreatureEntity other = rests == null ? null : find(pack, rests);
        if (rests != null && other == null) return "nest.creatures.away";
        if (other != null && other.bagsHoldItems()) return "nest.creatures.empty_bags";
        if (other == null && CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p)) return "nest.creatures.pack_full";
        CreatureEntity c = CreatureStorage.release(p, id, p.serverLevel(), p.blockPosition().below());
        if (c == null) return "nest.creatures.away";
        c.refreshDimensions(); // it has not ticked yet
        if (at.inside && !ShipDoor.fits(c.getBbWidth(), c.getBbHeight())) {
            CreatureStorage.store(p, c, true);
            return "voyage.box.too_big";
        }
        if (other != null) CreatureStorage.store(p, other, true); // one came out for it
        Berths.gone(p.server, id);
        return null;
    }

    @Nullable
    private static CreatureEntity find(List<CreatureEntity> pack, UUID id) {
        return pack.stream().filter(c -> c.getUUID().equals(id)).findFirst().orElse(null);
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** What the box shows, or nothing where it wouldn't open. */
    public static Optional<List<Row>> forTestsRows(ServerPlayer p, int plot) {
        return at(p, plot).map(at -> rows(p, at));
    }

    /** A move as the screen asks for it: why not, or nothing once it is done. */
    public static Optional<String> forTestsMove(ServerPlayer p, int plot, UUID id, int to, @Nullable UUID rests) {
        return at(p, plot).map(at -> Optional.ofNullable(tryMove(p, at, id, to, rests))).orElse(Optional.of("closed"));
    }
}

package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What comes along when a tribe's Totem is raised somewhere else: its land, a fire, and the members left at the old camp.
 * The huts are {@link TribeHuts#leftBehind}'s. None of that is saved.
 *
 * <p>The chief can also pack the whole camp up at the Totem ({@link #pack}, saved in {@link TribeMoves}): the huts come down, the
 * Totem goes in the bag with its stores, the tribe follows the chief, and the huts are set out again as they stood once the Totem is up.
 */
public final class TribeMove {
    private TribeMove() {}

    public static final String STORE = TribeMoves.NAME;
    public static final net.minecraft.world.level.saveddata.SavedData.Factory<?> FACTORY = TribeMoves.KIND.factory();

    /** How often the next packed hut is set out, in ticks. */
    static final int NEXT_HUT = 60;
    /** How far up or down from its old height over the Totem a hut may find its ground. */
    static final int RISE = 4;

    static void register() {
        dev.primordia.neoforge.clock.WorldClock.every(NEXT_HUT, TribeMove::setOut);
    }

    /** Whether the tribe has its camp packed: its Totem is in a bag and everyone follows the chief. */
    public static boolean underway(net.minecraft.server.MinecraftServer server, UUID tribe) {
        return TribeMoves.of(server, tribe).filter(TribeMoves.Move::underway).isPresent();
    }

    /**
     * The chief packs up the camp at this Totem. The huts the tribe built come down; one with anything in its chests, one
     * in an unloaded chunk and a room dug by hand stay as they are. No block but a hut's own is touched. Returns whether it was packed.
     */
    public static boolean pack(ServerPlayer p, TotemBlockEntity totem) {
        Tribe t = totem.tribe().flatMap(id -> TribeSavedData.get(p.server).get(id)).orElse(null);
        if (t == null || !t.chief().equals(p.getUUID()) || !(totem.getLevel() instanceof ServerLevel level) || !Tribes.totemPos(t).equals(totem.getBlockPos())) return false;
        if (TownSavedData.get(p.server).get(t.id()).isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.totem_block.town_totem_stays");
            return false;
        }
        if (RivalRaids.raidOn(t.id()).isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.tribe_move.not_in_a_raid");
            return false;
        }
        var board = WorkData.get(p.server).board();
        List<UUID> packed = new ArrayList<>();
        for (HutPlan h : TribeHuts.here(p.server, t)) {
            WorkOrder o = board.get(h.order()).orElse(null);
            if (o == null || HutRooms.isRoom(o)) continue;
            packed.add(o.id());
            if (TribeHuts.hutBlocks(o).stream().allMatch(b -> level.isLoaded(b) && !(level.getBlockEntity(b) instanceof Container c && !c.isEmpty()))) Building.takeDown(level, o);
        }
        BlockPos at = totem.getBlockPos();
        ItemStack bag = new ItemStack(Primordia.TOTEM_ITEM.get());
        if (!totem.isEmpty()) bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(totem.getItems()));
        totem.clearContent(); // in the bag, not on the ground
        TribeMoves.put(p.server, t.id(), new TribeMoves.Move(true, at, List.copyOf(packed)));
        TotemBlock.setTrophies(level, at, List.of()); // the heads go back on by themselves
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        if (!p.getInventory().add(bag)) p.drop(bag, false);
        HutLife.refresh();
        p.closeContainer();
        level.playSound(null, at, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.BLOCKS, 1, 0.8f);
        Notify.event(p, "tribe", "tribe.tribe_move.packed", t.name());
        for (ServerPlayer mate : Teams.onlineTeammates(p)) if (mate != p) Notify.news(mate, Notify.Tone.NOTE, "tribe.tribe_move.mate_packed", t.name());
        return true;
    }

    /** The Totem of a packed camp stands again: huts whose ground is still the tribe's go up where they stood, the rest wait their turn. */
    static void arrived(ServerPlayer p, Tribe t) {
        TribeMoves.Move m = TribeMoves.of(p.server, t.id()).filter(TribeMoves.Move::underway).orElse(null);
        if (m == null) return;
        List<UUID> far = new ArrayList<>();
        for (UUID id : m.huts()) {
            HutPlan h = TribeRoles.work(p.server, t).huts().stream().filter(x -> x.order().equals(id)).findFirst().orElse(null);
            if (h == null) continue;
            if (TribeHuts.leftBehind(p.server, t, h)) far.add(id);
            else TribeHuts.backUp(p.server, t.id(), h);
        }
        if (far.isEmpty()) TribeMoves.end(p.server, t.id());
        else TribeMoves.put(p.server, t.id(), new TribeMoves.Move(false, m.from(), List.copyOf(far)));
        for (ServerPlayer mate : Teams.onlineTeammates(p)) if (mate != p) Notify.news(mate, Notify.Tone.NOTE, "tribe.tribe_move.mate_settled", t.name());
    }

    /** Every few seconds: a tribe that has moved and has nothing under way starts on its next packed hut. */
    static void setOut(net.minecraft.server.MinecraftServer server) {
        for (var e : TribeMoves.all(server).entrySet()) {
            TribeMoves.Move m = e.getValue();
            Tribe t = TribeSavedData.get(server).get(e.getKey()).orElse(null);
            if (t == null || !m.underway() && m.huts().isEmpty()) {
                TribeMoves.end(server, e.getKey());
                continue;
            }
            ServerLevel level = Tribes.levelOf(server, t);
            if (m.underway() || level == null || !level.isLoaded(Tribes.totemPos(t)) || !Tribes.totemStands(level, t)
                    || dev.primordia.core.tribe.HutRules.building(TribeHuts.here(server, t)).isPresent()) continue;
            UUID next = m.huts().get(0);
            TribeRoles.work(server, t).huts().stream().filter(h -> h.order().equals(next) && TribeHuts.leftBehind(server, t, h)).findFirst()
                    .ifPresent(h -> place(server, level, t, m.from(), h));
            if (m.huts().size() > 1) {
                TribeMoves.put(server, t.id(), new TribeMoves.Move(false, m.from(), List.copyOf(m.huts().subList(1, m.huts().size()))));
                continue;
            }
            TribeMoves.end(server, t.id());
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null) tellWaiting(chief, t);
        }
    }

    /** Sets a hut out where it stood from the Totem, else at a spot the tribe would pick. One that fits nowhere waits on the Huts page. */
    private static void place(net.minecraft.server.MinecraftServer server, ServerLevel level, Tribe t, BlockPos from, HutPlan h) {
        WorkOrder was = WorkData.get(server).board().get(h.order()).orElse(null);
        Blueprint bp = was == null ? null : Blueprints.get(was.blueprint()).orElse(null);
        BlockPos totem = Tribes.totemPos(t);
        if (bp == null || TribeHuts.reef(bp) != CampGround.wet(level, totem)) return;
        List<BlockPos> spots = new ArrayList<>();
        BlockPos same = totem.offset(was.x() - from.getX(), was.y() - from.getY(), was.z() - from.getZ());
        if (CampGround.covered(level, totem)) spots.add(same);
        else { // on the ground there, never dug into it
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, same.getX(), same.getZ());
            if (Math.abs(y - same.getY()) <= RISE) spots.add(same.atY(y));
        }
        spots.addAll(TribeHuts.suggestions(level, totem, bp, was.turns(), List.of()));
        for (BlockPos at : spots)
            if (TribeHuts.trouble(level, bp, at, was.turns(), c -> TribeHuts.inClaim(server, t, level, c)).isEmpty() && TribeHuts.raise(server, level, t, h, at)) return;
    }

    private static void tellWaiting(ServerPlayer p, Tribe t) {
        long huts = TribeRoles.work(p.server, t).huts().stream().filter(h -> TribeHuts.leftBehind(p.server, t, h)).count();
        if (huts > 0) Notify.news(p, Notify.Tone.HINT, "tribe.tribe_move.huts_wait", huts);
    }

    /** A member farther than this from the Totem, in a chunk nobody is near, was left behind: work never takes one so far. */
    static final int LEFT = 2 * dev.primordia.core.tribe.TribeWorkRules.WORK_RANGE;
    /** Members left behind are looked for at most this often, in ticks. */
    static final int LOOK_EVERY = 600;

    /** The tribe's land lies round {@code pos} from now on, and no longer where its Totem stood. A town's lies round its Hall. */
    static void land(ServerPlayer p, Tribe t, BlockPos pos) {
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        String dim = p.serverLevel().dimension().location().toString();
        Optional<Town> town = TownSavedData.get(p.server).get(t.id());
        BlockPos middle = town.map(Towns::hallOf).orElse(pos);
        // A town that still has the ground of its Hall has its land, and what it claimed beyond.
        if (town.isPresent() && TotemBlock.inLand(p.serverLevel(), t, middle)) return;
        int radius = town.map(x -> TownRules.claimRadius(Towns.size(p.server, x))).orElse(t.claimRadius());
        Claims.releaseAll(p.server, land);
        for (ChunkRef c : TribeRules.claimChunks(dim, middle.getX(), middle.getZ(), radius)) Claims.claim(p.server, c, land, 0, p.getUUID());
    }

    /** Whether a town's Totem may stand here: near enough its Hall to be on the town's own ground. A tribe with no town may go where it likes. */
    static boolean byHall(ServerPlayer p, Tribe t, BlockPos pos) {
        Optional<Town> town = TownSavedData.get(p.server).get(t.id());
        if (town.isEmpty()) return true;
        BlockPos hall = Towns.hallOf(town.get());
        return town.get().hall().dim().equals(p.serverLevel().dimension().location().toString())
                && Math.max(Math.abs((hall.getX() >> 4) - (pos.getX() >> 4)), Math.abs((hall.getZ() >> 4) - (pos.getZ() >> 4))) <= TownRules.CLAIM_RADIUS;
    }

    /** The tribe has its Totem at a new place: a fire is lit there, its kin level the ground as at a new camp, its members come, and the chief hears of the huts that wait. */
    static void settle(ServerPlayer p, ServerLevel level, Tribe t) {
        BlockPos totem = Tribes.totemPos(t);
        if (TownSavedData.get(p.server).get(t.id()).isEmpty()) {
            Firepit.first(level, t, p.getZ() < totem.getZ() + 0.5 ? Direction.NORTH : Direction.SOUTH);
            if (level.getBlockEntity(totem) instanceof TotemBlockEntity stands) CampLeveller.founded(level, stands);
        }
        HutLife.refresh();
        for (TribeMember m : t.members())
            for (ServerLevel l : p.server.getAllLevels())
                if (l.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !TribeGoals.away(c) && !c.isPassenger()
                        && (l == level ? c.distanceToSqr(totem.getCenter()) > TribeGoals.HOME_CATCH_UP * TribeGoals.HOME_CATCH_UP : l.dimension().location().toString().equals(t.totem().dim())))
                    CompanionRecall.bring(c, level, totem);
        fetch(p, t);
        if (TribeMoves.of(p.server, t.id()).isEmpty()) tellWaiting(p, t); // a packed camp sets its own huts out first
    }

    /**
     * Sends for the members in chunks nobody is near, far from the Totem on its own world. A town's people have errands,
     * posts and garrisons far off, so only a tribe's are sent for. Returns how many.
     */
    public static int fetch(ServerPlayer p, Tribe t) {
        if (TownSavedData.get(p.server).get(t.id()).isPresent()) return 0;
        ServerLevel level = Tribes.levelOf(p.server, t);
        if (level == null) return 0;
        BlockPos totem = Tribes.totemPos(t);
        var roster = OwnershipData.get(p.server).roster();
        int n = 0;
        for (TribeMember m : t.members()) {
            if (level.getEntity(m.id()) != null) continue;
            var e = roster.get(m.id()).orElse(null);
            if (e == null || !e.dimension().equals(t.totem().dim()) || totem.distToCenterSqr(e.x(), totem.getY(), e.z()) <= (double) LEFT * LEFT) continue;
            CompanionRecall.send(p, e, GlobalPos.of(level.dimension(), totem));
            n++;
        }
        return n;
    }

    /** The chief looks in at the Totem: members left at an old camp are sent for, as in a world where it moved before they came along. */
    static void look(ServerPlayer p, Tribe t) {
        if (t.chief().equals(p.getUUID()) && dev.primordia.neoforge.clock.WorldClock.tryCooldown(p.server, "tribe_left_behind", p.getUUID(), LOOK_EVERY)) fetch(p, t);
    }
}

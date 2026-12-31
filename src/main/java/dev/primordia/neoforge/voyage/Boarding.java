package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.fight.AdriftRules;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Boarding an adrift AI ship (boarding design 5 and 7, brief B2 step 1). Holding the way open starts a boarding: the
 * prize's rooms are drawn from its design in a hostile plot of the ships' world, a plot players' ships never use, and
 * the claiming team goes in. The prize stops its adrift clock and can't be hit while a boarding goes on. Nothing of a
 * boarding is saved: its plot is cleared when it ends, and when the server stops.
 *
 * <p>Only an adrift AI ship is ever boarded. A player's ship, crippled or not, is never opened, entered or made hostile
 * here, and a plot with an owner is never hostile. Nobody is killed aboard: a boarder who falls wakes outside at half
 * health with all they carried, and may go back once. Players never hurt players. Its
 * crew fight back ({@link PrizeCrew}): the ship is won when its captain yields, and gets away when its engines are
 * started again or its party is gone.
 */
public final class Boarding {
    private Boarding() {}

    /** Where a boarder came in from, to be put back there. */
    private record Back(String dim, Vec3 at, @Nullable UUID ownShip) {}

    /** One boarding: its prize, its plot, its party, its clocks. */
    static final class Party {
        final UUID prize;
        /** The world the prize is in, kept open while its party is aboard. */
        final String prizeDim;
        final int plot;
        final String design;
        final String team;
        final UUID leader;
        final BoardRules.Way way;
        final int most;
        final int started;
        /** Whether it is a wreck an adventure put out, with nobody to repel its party and no ship of theirs to go back to. */
        boolean wreck;
        /** Everyone who has been inside, and how many times they fell. */
        final Map<UUID, Integer> falls = new HashMap<>();
        final Map<UUID, Back> back = new HashMap<>();
        int emptySince = -1;
        /** The ship whose collar is joined to the prize, and the plot of its rooms, whose crew walk across by its hatch; null if none. */
        @Nullable UUID collarShip;
        int collarPlot;
        /** Its crew; null aboard a wreck, which has none. */
        @Nullable PrizeCrew crew;
        /** Seconds it lasts at most. */
        int seconds = BoardRules.MOST_SECONDS;
        /** Its captain has yielded: nothing takes the ship from them any more. */
        boolean won;
        /** Who was inside at that moment: what the ship gives is theirs. */
        final Set<UUID> sharers = new LinkedHashSet<>();
        /** They were told that a minute is left. */
        boolean warned;
        int endedAt = -1;
        boolean repelled;

        Party(UUID prize, String prizeDim, int plot, String design, String team, UUID leader, BoardRules.Way way, int most, int started) {
            this.prize = prize;
            this.prizeDim = prizeDim;
            this.plot = plot;
            this.design = design;
            this.team = team;
            this.leader = leader;
            this.way = way;
            this.most = most;
            this.started = started;
        }

        boolean over() {
            return endedAt >= 0;
        }
    }

    /** Boardings by their plot. Memory-only: nothing of a boarding outlives the server. */
    private static final ServerScoped<Map<Integer, Party>> parties = ServerScoped.of(HashMap::new); // memory-only: a boarding is never saved
    /** Players holding a prize's way open: the prize, the ticks held and the tick of their last use. */
    private record Holding(UUID prize, int held, long last) {}

    private static final ServerScoped<Map<UUID, Holding>> holding = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds

    /** Ships holding still beside a prize to join collars: the prize and the seconds held. */
    private record Joining(UUID prize, int seconds) {}

    private static final ServerScoped<Map<UUID, Joining>> joining = ServerScoped.of(HashMap::new); // memory-only: seconds
    /** Ships whose pilot let go of a prize, and that prize: its collar isn't joined again until they press for it or have been away. */
    private static final ServerScoped<Map<UUID, UUID>> released = ServerScoped.of(HashMap::new); // memory-only: until they fly off

    static void register() {
        WorldClock.every(20, Boarding::second);
        PrizeCrew.register();
        // Nobody is killed aboard a prize: a boarder who would fall is thrown back out at half health, with all they carry.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !Interiors.is(p.level())) return;
            Party b = of(Interiors.plotOf(p));
            if (b == null) return;
            if (e.getSource().getEntity() instanceof Player by && by != p) {
                e.setCanceled(true); // players never hurt players aboard, at war or not
                return;
            }
            if (e.getAmount() >= p.getHealth()) {
                e.setCanceled(true);
                fall(p, b);
            }
        });
        // A backstop: should anything raise the damage past the check above, the death itself is turned into a fall.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && Interiors.is(p.level()) && of(Interiors.plotOf(p)) instanceof Party b) {
                e.setCanceled(true);
                fall(p, b);
            }
        });
        // What a boarder drops aboard would be cleared away with the rooms: it stays in their hands.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.item.ItemTossEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && hostile(Interiors.plotOf(p))) {
                e.setCanceled(true);
                p.getInventory().add(e.getEntity().getItem());
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && of(Interiors.plotOf(p)) instanceof Party b) {
                putBack(p, b);
                Notify.bar(p, Notify.Tone.NOTE, "voyage.board.logged_out");
            }
        });
        // An owned creature that loads into a prize's plot with no boarding open is sent out at the next second.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof dev.primordia.neoforge.entity.CreatureEntity c) || c.getOwnerUUID() == null
                    || !Interiors.is(e.getLevel())) return;
            int plot = Interiors.plotOf(c);
            if (BoardRules.hostilePlot(plot) && !(of(plot) instanceof Party b && !b.over())) strays.get().add(c);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (Party b : List.copyOf(parties.get().values())) clear(e.getServer(), b);
        });
    }

    // ---- who may -----------------------------------------------------------------------------------------------

    /** Whether a plot is a boarding's, hostile: the only plot where anyone can be hurt aboard. */
    public static boolean hostile(int plot) {
        return BoardRules.hostilePlot(plot) && parties.get().containsKey(plot);
    }

    @Nullable
    static Party of(int plot) {
        return BoardRules.hostilePlot(plot) ? parties.get().get(plot) : null;
    }

    /** The design a hostile plot's rooms are drawn from, or null if it isn't one. */
    @Nullable
    static String design(int plot) {
        Party b = of(plot);
        return b == null ? null : b.design;
    }

    @Nullable
    static Party ofPrize(UUID prize) {
        for (Party b : parties.get().values()) if (b.prize.equals(prize) && !b.over()) return b;
        return null;
    }

    /** Whether a prize with its party inside is in this world, which then has to stay open. */
    static boolean prizeIn(ServerLevel level) {
        String dim = Voyage.dim(level);
        for (Party b : parties.get().values()) if (!b.over() && b.prizeDim.equals(dim) && Interiors.anyone(level.getServer(), b.plot)) return true;
        return false;
    }

    /** Whether a ship is being boarded now: it can't be hit, and its adrift clock waits. */
    public static boolean boarded(ShipEntity ship) {
        return ofPrize(ship.getUUID()) != null;
    }

    /** Whether a ship could be boarded at all: an adrift AI ship. Never a player's ship. */
    public static boolean boardable(ShipEntity ship) {
        return ship instanceof Voids.CorsairEntity c && ship.owner() == null && c.adrift() && c.isAlive() && Voids.boarding();
    }

    /** Why this player can't open a prize's way, as a message key, if they can't. */
    static Optional<String> openRefusal(ServerPlayer p, ShipEntity ship) {
        return openRefusal(p, ship, BoardRules.Way.HAND);
    }

    static Optional<String> openRefusal(ServerPlayer p, ShipEntity ship, BoardRules.Way way) {
        if (!boardable(ship)) return Optional.of(ship.owner() != null ? "voyage.board.never_players" : "voyage.board.not_adrift");
        Voids.CorsairEntity c = (Voids.CorsairEntity) ship;
        if (c.repelled(Voids.CorsairEntity.team(p))) return Optional.of("voyage.board.repelled");
        if (!c.claim.mayTake(Voids.CorsairEntity.team(p), p.serverLevel().getGameTime())) return Optional.of("voyage.board.claimed");
        if (way != BoardRules.Way.COLLAR && p.isPassenger() || p.isSpectator() || !p.isAlive()) return Optional.of("voyage.board.on_foot");
        if (Interiors.shellOf(ship.design().encode()).none()) return Optional.of("voyage.board.no_door");
        if (free(p.server) < 0) return Optional.of("voyage.board.sealed");
        return Optional.empty();
    }

    /** Why this player can't go into a boarding that is on, as a message key, if they can't. */
    static Optional<String> enterRefusal(ServerPlayer p, Party b) {
        return enterRefusal(p, b, Voids.CorsairEntity.team(p));
    }

    private static Optional<String> enterRefusal(ServerPlayer p, Party b, String team) {
        if (b.over()) return Optional.of("voyage.board.over");
        if (!b.team.equals(team)) return Optional.of("voyage.board.other_party");
        if (b.falls.getOrDefault(p.getUUID(), 0) > returns(p.server, b)) return Optional.of("voyage.board.fell_twice");
        if (!b.falls.containsKey(p.getUUID()) && b.falls.size() >= b.most) return Optional.of("voyage.board.party_full");
        if (p.isPassenger() || p.isSpectator() || !p.isAlive()) return Optional.of("voyage.board.on_foot");
        return Optional.empty();
    }

    /** How often each boarder may go back in after a fall: once, and once more while a medic is at work aboard the ship they came by. */
    private static int returns(MinecraftServer server, Party b) {
        ShipEntity ship = b.collarShip == null ? null : Jumps.find(server, b.collarShip).orElse(null);
        return BoardRules.returns(ship != null && Berths.pips(ship, dev.primordia.core.voyage.ship.CrewWork.Job.MEDIC) > 0);
    }

    /** Every boarding, over or not. */
    static List<Party> all() {
        return List.copyOf(parties.get().values());
    }

    /** The first free boarding slot, or -1 if as many are on as the server allows. */
    private static int free(MinecraftServer server) {
        int most = Math.min(64, mostAtOnce());
        for (int i = 0; i < most; i++) if (!parties.get().containsKey(BoardRules.plot(i))) return i;
        return -1;
    }

    private static int mostAtOnce() {
        try {
            return dev.primordia.neoforge.PrimordiaConfig.BOARDINGS.get();
        } catch (IllegalStateException e) {
            return BoardRules.MOST_AT_ONCE; // the config isn't loaded (tests)
        }
    }

    // ---- the way in --------------------------------------------------------------------------------------------

    /**
     * A player used an AI ship. If a boarding is on, they go in. Else, if it can be boarded, they hold its way open:
     * 6 seconds at the bay door of one that settled, 8 by hand in the Deep or the air. Returns whether it was for this.
     */
    static boolean use(ServerPlayer p, Voids.CorsairEntity prize) {
        Party on = ofPrize(prize.getUUID());
        if (on != null) {
            enter(p, prize, on);
            return true;
        }
        if (!prize.adrift()) return false;
        Optional<String> no = openRefusal(p, prize);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return true;
        }
        if (p.distanceTo(prize) > BoardRules.DOOR_REACH + prize.getBbWidth()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.board.closer");
            return true;
        }
        BoardRules.Way way = BoardRules.way(false, prize.onGround());
        long now = p.serverLevel().getGameTime();
        Holding h = holding.get().get(p.getUUID());
        int held = h != null && h.prize().equals(prize.getUUID()) ? BoardRules.held(h.held(), h.last(), now) : 0;
        if (h == null || !h.prize().equals(prize.getUUID())) PrizeCrew.hint(p, prize);
        holding.get().put(p.getUUID(), new Holding(prize.getUUID(), held, now));
        if (!BoardRules.opened(way, held)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.board.forcing." + way.name().toLowerCase(java.util.Locale.ROOT), held * 100 / (way.seconds * 20));
            if (held % 20 == 0) p.serverLevel().playSound(null, prize.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.6f, 0.5f);
            return true;
        }
        holding.get().remove(p.getUUID());
        Party b = open(p, prize, way);
        if (b != null) enter(p, prize, b);
        return true;
    }

    /** Opens a prize's way: its plot is drawn and its boarding starts. Null if it can't be. */
    @Nullable
    static Party open(ServerPlayer p, Voids.CorsairEntity prize, BoardRules.Way way) {
        if (openRefusal(p, prize, way).isPresent()) return null;
        int slot = free(p.server);
        int plot = BoardRules.plot(slot);
        String code = prize.design().encode();
        Party b = new Party(prize.getUUID(), Voyage.dim(prize.level()), plot, code, Voids.CorsairEntity.team(p), p.getUUID(), way,
                BoardRules.party(prize.kind().shipClass), p.server.getTickCount());
        b.crew = new PrizeCrew(p.server, b, prize);
        b.seconds = BoardRules.mostSeconds(prize.kind().shipClass);
        parties.get().put(plot, b);
        Interiors.drawHostile(p.server, plot, prize.design());
        prize.boardedBy(b.team);
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, prize.blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 1.2f, 0.6f);
        for (ServerPlayer o : sl.players())
            if (o != p && o.distanceTo(prize) <= AdriftRules.TERMS_RANGE && Voids.CorsairEntity.team(o).equals(b.team))
                Notify.bar(o, Notify.Tone.NEWS, "voyage.board.opened", p.getGameProfile().getName(), prize.getDisplayName());
        return b;
    }

    /** As many as may be inside a wreck at once. */
    private static final int WRECK_PARTY = 8;

    /** Opens an adventure's wreck by its Bay door, or goes in if it is open. It takes a boarding's plot, and its rules. */
    static boolean enterWreck(ServerPlayer p, ShipEntity wreck, String team) {
        Party b = ofPrize(wreck.getUUID());
        if (b == null) {
            int slot = free(p.server);
            if (slot < 0) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.board.sealed");
                return false;
            }
            int plot = BoardRules.plot(slot);
            b = new Party(wreck.getUUID(), Voyage.dim(wreck.level()), plot, wreck.design().encode(), team, p.getUUID(), BoardRules.way(false, true), WRECK_PARTY, p.server.getTickCount());
            b.wreck = true;
            parties.get().put(plot, b);
            Interiors.drawHostile(p.server, plot, wreck.design());
            p.serverLevel().playSound(null, wreck.blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 1.2f, 0.6f);
        }
        return enter(p, wreck, b, team);
    }

    /** Takes a player into a boarding that is on. */
    static boolean enter(ServerPlayer p, ShipEntity prize, Party b) {
        return enter(p, prize, b, Voids.CorsairEntity.team(p));
    }

    private static boolean enter(ServerPlayer p, ShipEntity prize, Party b, String team) {
        Optional<String> no = enterRefusal(p, b, team);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, no.get());
            return false;
        }
        joined(p, b, p.position());
        List<dev.primordia.neoforge.entity.CreatureEntity> pack = companions(p, b);
        Interiors.toHostile(p, b.plot);
        for (var c : pack) c.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), Set.of(), c.getYRot(), c.getXRot());
        Notify.bar(p, Notify.Tone.NEWS, "voyage.board.in", prize.getDisplayName());
        return true;
    }

    /** Writes someone who goes in down as one of the party, with the place they are put back to. */
    private static void joined(ServerPlayer p, Party b, Vec3 from) {
        b.falls.putIfAbsent(p.getUUID(), 0);
        UUID own = b.wreck ? null : Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r)).map(ShipEntity::getUUID).orElse(null);
        b.back.put(p.getUUID(), new Back(Voyage.dim(p.level()), from, own));
        b.emptySince = -1;
        if (b.crew != null) b.crew.muster();
    }

    /**
     * The companions that cross with a boarder (design 5.3): up to 2 of theirs that travel with them and are near, up to
     * 4 in the party. A body that can't pass a doorway (2 wide, 3 high) stays behind, and they are told. Berthed crew of a
     * ship never cross: only creatures out with their owner do.
     */
    private static List<dev.primordia.neoforge.entity.CreatureEntity> companions(ServerPlayer p, Party b) {
        List<dev.primordia.neoforge.entity.CreatureEntity> out = new ArrayList<>();
        if (Interiors.is(p.level()) && hostile(Interiors.plotOf(p))) return out; // already aboard
        int inParty = 0;
        for (var c : aboardCreatures(p.server, b)) if (c.getOwnerUUID() != null) inParty++;
        for (var c : p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(BoardRules.COMPANION_REACH),
                c -> c.isAlive() && !c.isDowned() && !c.isVehicle() && !c.isPassenger() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner())) {
            if (out.size() >= BoardRules.COMPANIONS_EACH || inParty + out.size() >= BoardRules.COMPANIONS_MOST) break;
            if (!BoardRules.fitsDoorway(c.getBbWidth(), c.getBbHeight())) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.board.too_big", c.getDisplayName());
                continue;
            }
            out.add(c);
        }
        return out;
    }

    /** The creatures in a boarding's plot. */
    private static List<dev.primordia.neoforge.entity.CreatureEntity> aboardCreatures(MinecraftServer server, Party b) {
        return Interiors.level(server).getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, Interiors.bounds(b.plot), c -> true);
    }

    /** Companions aboard go back with their owner, or to them wherever they are; none is ever left to be cleared away. */
    private static void carryOut(MinecraftServer server, Party b, @Nullable ServerPlayer only) {
        for (var c : aboardCreatures(server, b)) {
            UUID owner = c.getOwnerUUID();
            if (owner == null || only != null && !only.getUUID().equals(owner)) continue;
            sendOut(server, c, b.back.get(owner));
        }
    }

    /**
     * Sends an owned creature out of a boarding plot: to its owner if they are online and not in a prize, else to where
     * its owner came in from, else to the world's spawn. It lands on solid ground and is not revived on the way.
     */
    private static void sendOut(MinecraftServer server, dev.primordia.neoforge.entity.CreatureEntity c, @Nullable Back to) {
        ServerPlayer p = c.getOwnerUUID() == null ? null : server.getPlayerList().getPlayer(c.getOwnerUUID());
        ServerLevel level = null;
        Vec3 at = null;
        if (p != null && !hostile(Interiors.plotOf(p))) {
            level = p.serverLevel();
            at = p.position();
        } else if (to != null && Jumps.level(server, to.dim()) instanceof ServerLevel l && !(Interiors.is(l) && hostile(dev.primordia.core.voyage.ship.Rooms.plotAt(net.minecraft.util.Mth.floor(to.at().x), net.minecraft.util.Mth.floor(to.at().z))))) {
            level = l;
            at = to.at();
        }
        if (level == null) {
            level = server.overworld();
            at = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        }
        c.carryTo(level, at);
    }

    /** Owned creatures that turned up in a boarding plot no boarding holds (left by a crash, or by an owner who went some other way). */
    private static final ServerScoped<Set<dev.primordia.neoforge.entity.CreatureEntity>> strays = ServerScoped.of(HashSet::new); // memory-only: found again as they load

    private static void sendStraysOut(MinecraftServer server) {
        var found = strays.get();
        for (var c : List.copyOf(found)) if (c.isAlive() && !c.isRemoved() && Interiors.is(c.level())) sendOut(server, c, null);
        found.clear();
    }

    // ---- the collar ----------------------------------------------------------------------------------------------

    /** Whether a ship has a docking collar its crew can walk to. */
    static boolean hasCollar(ShipEntity ship) {
        return !ship.design().of(dev.primordia.core.voyage.ship.ModuleKind.COLLAR).isEmpty() && Interiors.hasHatch(ship.design());
    }

    /** Blocks from a ship's collar to a prize's hull. */
    static double collarGap(ShipEntity ship, ShipEntity prize) {
        if (ship.level() != prize.level()) return Double.MAX_VALUE;
        Vec3 at = ship.collar().map(c -> c[0]).orElse(ship.position());
        return Math.max(0, at.distanceTo(prize.position()) - prize.getBbWidth() / 2);
    }

    /**
     * Once a second for each pilot: a ship with a collar that holds within 10 blocks of an adrift prize at under a fifth
     * of its speed for 4 seconds joins its collar to the prize's door (design 5.1). Its crew then cross by its hatch.
     */
    private static void collars(MinecraftServer server) {
        Set<UUID> seen = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ShipEntity ship = Jumps.piloting(p).orElse(null);
            if (ship == null || !hasCollar(ship) || ship.docked() != 0 || collaredTo(ship.getUUID()) != null || held(server, ship)) continue;
            ServerLevel level = (ServerLevel) ship.level();
            Voids.CorsairEntity near = null;
            for (Voids.CorsairEntity c : level.getEntitiesOfClass(Voids.CorsairEntity.class, ship.getBoundingBox().inflate(BoardRules.COLLAR_RANGE + 16),
                    c -> boardable(c) && (!boarded(c) || mayRejoin(p, c)) && collarGap(ship, c) <= BoardRules.COLLAR_RANGE))
                if (near == null || collarGap(ship, c) < collarGap(ship, near)) near = c;
            double speed = ship.getDeltaMovement().length() * 20;
            if (near == null || speed >= BoardRules.COLLAR_SPEED_SHARE * Math.max(1, ship.stats().speed())) continue;
            seen.add(ship.getUUID());
            Party on = ofPrize(near.getUUID());
            Optional<String> no = on != null ? Optional.empty() : openRefusal(p, near, BoardRules.Way.COLLAR);
            if (no.isPresent()) {
                Notify.bar(p, Notify.Tone.NOTE, no.get());
                continue;
            }
            Joining j = joining.get().get(ship.getUUID());
            int n = j != null && j.prize().equals(near.getUUID()) ? j.seconds() + 1 : 1;
            if (n == 1 && on == null) PrizeCrew.hint(p, near);
            if (n < BoardRules.Way.COLLAR.seconds) {
                joining.get().put(ship.getUUID(), new Joining(near.getUUID(), n));
                Notify.bar(p, Notify.Tone.NOTE, "voyage.board.forcing.collar", n * 100 / BoardRules.Way.COLLAR.seconds);
                continue;
            }
            if (ShipTools.record(ship).isEmpty()) continue;
            Party b = on != null ? on : open(p, near, BoardRules.Way.COLLAR);
            if (b == null || !join(server, b, ship, near)) continue;
            level.playSound(null, ship.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.2f, 0.6f);
            for (var e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NEWS, "voyage.board.collared", near.getDisplayName());
        }
        joining.get().keySet().retainAll(seen);
    }

    /** Whether a ship's pilot let go of a prize they are still beside. */
    private static boolean held(MinecraftServer server, ShipEntity ship) {
        UUID of = released.get().get(ship.getUUID());
        if (of == null) return false;
        if (Jumps.find(server, of).filter(c -> collarGap(ship, c) <= BoardRules.COLLAR_RANGE).isPresent()) return true;
        released.get().remove(ship.getUUID());
        return false;
    }

    /** Whether a boarding that is on has no collar joined, and this player is of its team: their ship may still come alongside. */
    private static boolean mayRejoin(ServerPlayer p, ShipEntity prize) {
        Party b = ofPrize(prize.getUUID());
        return b != null && !b.wreck && b.collarShip == null && b.team.equals(Voids.CorsairEntity.team(p));
    }

    /** Joins a ship's collar to a prize: it is drawn in and holds still, and its hatch opens onto the prize's rooms. */
    private static boolean join(MinecraftServer server, Party b, ShipEntity ship, ShipEntity prize) {
        dev.primordia.core.voyage.ShipRecord r = ShipTools.record(ship).orElse(null);
        if (r == null) return false;
        b.collarShip = ship.getUUID();
        b.collarPlot = Interiors.prepare(server, ship, r);
        ship.setDocked(prize.getId());
        ship.setDeltaMovement(Vec3.ZERO);
        Docking.pull(ship, prize);
        return true;
    }

    /** Unmarks the ship whose collar was joined. */
    private static void unjoin(MinecraftServer server, Party b) {
        if (b.collarShip == null) return;
        Jumps.find(server, b.collarShip).ifPresent(s -> s.setDocked(0));
        b.collarShip = null;
        b.collarPlot = 0;
    }

    /** A ship is taken elsewhere or lost: its collar comes off, and those aboard leave by the prize's door. */
    static void tornOff(ShipEntity ship) {
        Party b = collaredTo(ship.getUUID());
        if (b == null) return;
        MinecraftServer server = ship.getServer();
        broke(server, b, Jumps.find(server, b.prize).orElse(null));
    }

    /** A pilot lets go of the prize their collar is joined to: their party comes back aboard first. */
    static void letGo(MinecraftServer server, ShipEntity ship) {
        Party b = collaredTo(ship.getUUID());
        if (b == null) return;
        for (ServerPlayer p : aboard(server, b)) {
            putBack(p, b);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.dock.back");
        }
        released.get().put(ship.getUUID(), b.prize);
        unjoin(server, b);
        ship.level().playSound(null, ship.blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 1.2f, 0.6f);
        for (var e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NOTE, "voyage.board.let_go");
    }

    /** A pilot who let go presses to join again. Whether it was for this. */
    static boolean again(MinecraftServer server, ShipEntity ship) {
        return held(server, ship) && released.get().remove(ship.getUUID()) != null;
    }

    /** The doorway of a prize's rooms that a collar joins: its own hatch, or its bay door if it has none. */
    @Nullable
    private static dev.primordia.core.voyage.ShipDoor.Frame way(MinecraftServer server, int plot) {
        var hatch = Interiors.hatchFrame(server, plot);
        return hatch != null ? hatch : Interiors.doorFrame(server, plot);
    }

    /** The open way between a boarding ship and its prize, from the rooms of either ({@link Doorways}). */
    static Optional<Doorways.Pass> pass(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        if (plot == 0) return Optional.empty();
        for (Party b : parties.get().values()) {
            if (b.over() || b.collarShip == null || plot != b.plot && plot != b.collarPlot || Docking.pulling(b.collarShip)) continue;
            MinecraftServer server = p.server;
            var own = Interiors.hatchFrame(server, b.collarPlot);
            var theirs = way(server, b.plot);
            if (own == null || theirs == null) return Optional.empty();
            int kind = Interiors.hatchFrame(server, b.plot) != null ? Doorways.HATCH : Doorways.DOOR;
            if (plot == b.collarPlot) {
                if (enterRefusal(p, b).isPresent()) return Optional.empty();
                return Optional.of(new Doorways.Pass(b.prize, own, theirs.turned(), Interiors.KEY, b.plot, 0, Doorways.HATCH, kind, (who, to, yaw) -> {
                    double[] from = own.at(-1.5, 0, 0);
                    joined(who, b, new Vec3(from[0], from[1], from[2]));
                    Interiors.walkTo(who, Interiors.level(server), to, yaw);
                }));
            }
            // Only the party is ever in there. Whoever came in another way may leave by this ship if its owner lets them.
            ShipEntity ship = Jumps.find(server, b.collarShip).orElse(null);
            if (ship == null || !b.falls.containsKey(p.getUUID()) || !cameBy(p, b) && Voyage.strangerRefusal(p, ship).isPresent()) return Optional.empty();
            return Optional.of(new Doorways.Pass(b.prize, theirs, own.turned(), Interiors.KEY, b.collarPlot, 0, kind, Doorways.HATCH, (who, to, yaw) -> {
                Interiors.walkTo(who, Interiors.level(server), to, yaw);
                carryOut(server, b, who);
            }));
        }
        return Optional.empty();
    }

    /** Whether someone came aboard a prize from the rooms of the ship that is joined to it. */
    private static boolean cameBy(ServerPlayer p, Party b) {
        Back from = b.back.get(p.getUUID());
        return from != null && from.dim().equals(Voyage.dim(Interiors.level(p.server)))
                && dev.primordia.core.voyage.ship.Rooms.plotAt(net.minecraft.util.Mth.floor(from.at().x), net.minecraft.util.Mth.floor(from.at().z)) == b.collarPlot;
    }

    /** Which of someone's companions go through a doorway with them: into a prize no more than its rules let in. */
    static List<dev.primordia.neoforge.entity.CreatureEntity> crossing(ServerPlayer p, int to, List<dev.primordia.neoforge.entity.CreatureEntity> pack) {
        Party b = of(to);
        return b == null ? pack : companions(p, b);
    }

    /** The boarding a ship's collar is joined to, if any. */
    @Nullable
    static Party collaredTo(UUID ship) {
        for (Party b : parties.get().values()) if (!b.over() && ship.equals(b.collarShip)) return b;
        return null;
    }

    /** Whether a ship's collar is joined to a prize, so it can't dock to another ship meanwhile. */
    static boolean collared(ShipEntity ship) {
        return collaredTo(ship.getUUID()) != null;
    }

    /** Someone used the hatch inside their own ship: if its collar is joined to a prize, they cross into it. Whether it was for this. */
    static boolean throughHatch(ServerPlayer p, int plot) {
        for (Party b : parties.get().values()) {
            if (b.over() || b.collarShip == null || b.collarPlot != plot) continue;
            if (Jumps.find(p.server, b.prize).orElse(null) instanceof Voids.CorsairEntity prize) enter(p, prize, b);
            return true;
        }
        return false;
    }

    /** A joined collar holds while the ship stays by the prize. */
    private static void holdCollar(MinecraftServer server, Party b, @Nullable ShipEntity prize) {
        if (b.collarShip == null) return;
        ShipEntity ship = Jumps.find(server, b.collarShip).orElse(null);
        if (ship != null && prize != null && collarGap(ship, prize) <= BoardRules.COLLAR_RANGE + 6) {
            ship.setDocked(prize.getId()); // a body that was unloaded and came back has a new id, and no mark
            Docking.follow(ship, prize);
            Jumps.hold((ServerLevel) ship.level(), ship.blockPosition());
            return;
        }
        broke(server, b, prize);
    }

    private static void broke(MinecraftServer server, Party b, @Nullable ShipEntity prize) {
        unjoin(server, b);
        // Those who crossed by it now leave by the prize's door, beside it, not back into a ship that flew off.
        if (prize != null) {
            Vec3 by = prize.position().add(0, prize.getBbHeight() + 0.5, 0);
            b.back.replaceAll((id, back) -> back.ownShip() != null && back.dim().equals(Voyage.dim(Interiors.level(server))) ? new Back(Voyage.dim(prize.level()), by, null) : back);
        }
        for (ServerPlayer p : aboard(server, b)) Notify.bar(p, Notify.Tone.DANGER, "voyage.board.collar_broke");
    }

    /** Joins a ship's collar to a prize at once, for tests. */
    @Nullable
    public static Object forTestsCollar(ServerPlayer pilot, ShipEntity ship, Voids.CorsairEntity prize) {
        Party b = open(pilot, prize, BoardRules.Way.COLLAR);
        if (b != null) join(pilot.server, b, ship, prize);
        return b;
    }

    public static void forTestsLetGo(ShipEntity ship) {
        letGo(ship.getServer(), ship);
    }

    /** Joins a ship's collar again to a prize whose boarding is still on. */
    public static boolean forTestsRejoin(ServerPlayer p, ShipEntity ship, Voids.CorsairEntity prize) {
        return mayRejoin(p, prize) && again(p.server, ship) && join(p.server, ofPrize(prize.getUUID()), ship, prize);
    }

    /** Uses a prize's door from inside. */
    public static void forTestsLeave(ServerPlayer p) {
        leave(p, Interiors.plotOf(p));
    }

    public static boolean forTestsThroughHatch(ServerPlayer p, int plot) {
        return throughHatch(p, plot);
    }

    // ---- inside ------------------------------------------------------------------------------------------------

    /** Once a second for each player in a hostile plot: anyone not of its party is put out. */
    static void inside(ServerPlayer p, int plot) {
        Party b = of(plot);
        if (b == null || b.over() || !b.falls.containsKey(p.getUUID())) {
            if (b != null && b.back.containsKey(p.getUUID())) putBack(p, b);
            else Planets.sendHome(p);
        }
    }

    /** A boarder used the way out from inside: they go back where they came in. */
    static void leave(ServerPlayer p, int plot) {
        Party b = of(plot);
        if (b == null) {
            Planets.sendHome(p);
            return;
        }
        putBack(p, b);
        Notify.bar(p, Notify.Tone.NOTE, "voyage.board.left");
    }

    /** A boarder fell: out at half health with all they carry. They may go back once. */
    static void fall(ServerPlayer p, Party b) {
        b.falls.merge(p.getUUID(), 1, Integer::sum);
        p.setHealth(Math.max(1, p.getMaxHealth() / 2));
        p.clearFire();
        putBack(p, b);
        Notify.bar(p, Notify.Tone.DANGER, b.falls.get(p.getUUID()) > returns(p.server, b) ? "voyage.board.thrown_out" : "voyage.board.thrown_back");
    }

    /** Puts a boarder back on their own ship if it is near the prize, else where they came in, with their companions. */
    private static void putBack(ServerPlayer p, Party b) {
        putBackAlone(p, b);
        carryOut(p.server, b, p);
    }

    private static void putBackAlone(ServerPlayer p, Party b) {
        Back to = b.back.get(p.getUUID());
        if (to != null && to.ownShip() != null) {
            Optional<ShipEntity> own = Jumps.find(p.server, to.ownShip());
            if (own.isPresent() && Voyage.dim(own.get().level()).equals(to.dim()) && own.get().position().distanceTo(to.at()) < 64 && Interiors.enter(p, own.get())) return;
        }
        ServerLevel level = to == null ? null : Jumps.level(p.server, to.dim()); // opens a planet that closed meanwhile
        if (level == null) {
            Planets.sendHome(p);
            return;
        }
        p.teleportTo(level, to.at().x, to.at().y, to.at().z, p.getYRot(), p.getXRot());
        p.resetFallDistance();
    }

    // ---- the clock ---------------------------------------------------------------------------------------------

    private static void second(MinecraftServer server) {
        int now = server.getTickCount();
        for (Party b : List.copyOf(parties.get().values())) {
            if (b.over()) {
                if (now - b.endedAt >= BoardRules.CLEAR_AFTER_SECONDS * 20) clear(server, b);
                continue;
            }
            ShipEntity prize = Jumps.find(server, b.prize).orElse(null);
            boolean anyone = Interiors.anyone(server, b.plot);
            if (prize != null) Jumps.hold((ServerLevel) prize.level(), prize.blockPosition()); // the prize stays while anyone is inside
            holdCollar(server, b, prize);
            if (b.won) continue; // the captain kneels, and then it ends by itself
            if (anyone || b.falls.isEmpty()) b.emptySince = -1; // nobody has crossed yet (a collar's crew is on its way): no clock
            else if (b.emptySince < 0) b.emptySince = now;
            if (!b.wreck && now - b.started >= (b.seconds - BoardRules.LAST_SECONDS) * 20 && !b.warned) {
                b.warned = true;
                for (ServerPlayer p : aboard(server, b)) Notify.chat(p, Notify.Tone.DANGER, "voyage.board.last_minute");
            }
            if (prize == null || !prize.isAlive() || now - b.started >= b.seconds * 20
                    || !anyone && b.emptySince >= 0 && now - b.emptySince >= BoardRules.emptySeconds(b.collarShip != null) * 20) end(server, b, true);
        }
        collars(server);
        if (Voids.boarding()) for (ServerPlayer p : server.getPlayerList().getPlayers()) Prizes.meets(p);
        sendStraysOut(server);
        holding.get().values().removeIf(h -> server.overworld().getGameTime() - h.last() > 200);
    }

    /** Ends a boarding. Repelled, the prize mends and leaves, and that team can't board it again. Its plot is cleared a minute on. */
    static void end(MinecraftServer server, Party b, boolean repelled) {
        if (b.over()) return;
        b.endedAt = server.getTickCount();
        b.repelled = repelled;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (Interiors.plotOf(p) == b.plot) putBack(p, b);
        carryOut(server, b, null);
        unjoin(server, b);
        Jumps.find(server, b.prize).ifPresent(s -> {
            if (!(s instanceof Voids.CorsairEntity c)) return;
            c.boardingEnded(b.team, repelled);
            if (!repelled) taken(server, b, c);
        });
        if (!b.wreck) for (UUID id : b.falls.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Notify.bar(p, Notify.Tone.NOTE, repelled ? "voyage.board.repelled_now" : "voyage.board.won");
        }
    }

    /** The ship is theirs: it lies there for whoever led them, or one who was with them, to claim or strip. */
    private static void taken(MinecraftServer server, Party b, Voids.CorsairEntity prize) {
        Set<UUID> party = !b.sharers.isEmpty() ? b.sharers : b.falls.isEmpty() ? Set.of(b.leader) : b.falls.keySet(); // it can yield to poison with nobody aboard
        ServerPlayer to = server.getPlayerList().getPlayer(b.leader);
        for (UUID id : party) if (to == null) to = server.getPlayerList().getPlayer(id);
        UUID leads = to == null ? b.leader : to.getUUID();
        Prizes.Prize taken = Prizes.taken((ServerLevel) prize.level(), prize, leads, party);
        if (to == null) Prizes.scrapped(server, taken, leads); // nobody is there to choose, and a hulk doesn't wait
        else Hulks.leave((ServerLevel) prize.level(), prize.position(), prize.getYRot(), prize.design(), leads).ifPresent(h -> h.prize = taken);
        prize.discard();
    }

    /** Clears a boarding's plot to nothing and forgets it. */
    private static void clear(MinecraftServer server, Party b) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (Interiors.plotOf(p) == b.plot) putBack(p, b);
        carryOut(server, b, null);
        Interiors.clearPlot(server, b.plot);
        parties.get().remove(b.plot);
    }

    /** Players inside a boarding's plot now. */
    static Set<ServerPlayer> aboard(MinecraftServer server, Party b) {
        Set<ServerPlayer> out = new LinkedHashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (Interiors.plotOf(p) == b.plot) out.add(p);
        return out;
    }

    /** Whether a player's ship can't be hurt by players because its owner is inside a boarding (design 7). */
    static boolean pilotAboard(MinecraftServer server, ShipEntity ship) {
        UUID owner = ship.owner();
        if (owner == null) return false;
        ServerPlayer p = server.getPlayerList().getPlayer(owner);
        return p != null && hostile(Interiors.plotOf(p));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Opens a prize's way at once, as holding it for its time would. */
    @Nullable
    public static Object forTestsOpen(ServerPlayer p, Voids.CorsairEntity prize) {
        Party b = open(p, prize, BoardRules.way(false, prize.onGround()));
        if (b != null) enter(p, prize, b);
        return b;
    }

    /** Uses a prize, as a held use does each time it repeats, this many ticks after the last. */
    public static boolean forTestsUse(ServerPlayer p, Voids.CorsairEntity prize) {
        return use(p, prize);
    }

    public static Optional<String> forTestsEnterRefusal(ServerPlayer p, Voids.CorsairEntity prize) {
        Party b = ofPrize(prize.getUUID());
        return b == null ? openRefusal(p, prize) : enterRefusal(p, b);
    }

    public static boolean forTestsEnter(ServerPlayer p, Voids.CorsairEntity prize) {
        Party b = ofPrize(prize.getUUID());
        return b != null && enter(p, prize, b);
    }

    /** The plot of a prize's boarding, or 0. */
    public static int forTestsPlot(Voids.CorsairEntity prize) {
        Party b = ofPrize(prize.getUUID());
        return b == null ? 0 : b.plot;
    }

    /** Ends every boarding, repelled, and clears their plots at once. */
    public static void forTestsEndAll(MinecraftServer server) {
        for (Party b : new ArrayList<>(parties.get().values())) {
            end(server, b, true);
            clear(server, b);
        }
    }

    /** Ends a prize's boarding as repelled, without clearing it yet. */
    public static void forTestsRepel(MinecraftServer server, Voids.CorsairEntity prize) {
        Party b = ofPrize(prize.getUUID());
        if (b != null) end(server, b, true);
    }

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    /** The companions in a prize's rooms, for tests. */
    public static int forTestsCompanionsAboard(MinecraftServer server, Voids.CorsairEntity prize) {
        Party b = ofPrize(prize.getUUID());
        return b == null ? 0 : (int) aboardCreatures(server, b).stream().filter(c -> c.getOwnerUUID() != null).count();
    }

    /** Whether a plot is hostile, and its party, for tests. */
    public static Set<UUID> forTestsParty(int plot) {
        Party b = of(plot);
        return b == null ? Set.of() : new HashSet<>(b.falls.keySet());
    }
}

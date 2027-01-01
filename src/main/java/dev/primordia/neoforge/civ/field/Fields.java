package dev.primordia.neoforge.civ.field;

import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Ground;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldPlaces;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.network.FieldDefencesPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Battles standing on a battlefield (docs/battlefields.md): the ground is made while everyone waits where they are, then they
 * are brought there, form up on their own side until the horn, and go back where they came from when they leave.
 * {@link FieldBattle} does the fighting, where there is any. All of it is for the server thread.
 */
public final class Fields {
    private Fields() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Chunks kept loaded round the middle, and how many of them must be there before anyone arrives: the largest field and a little past it. */
    private static final int HELD = 13, NEEDED = 11;
    /**
     * Ticks everyone may stay once a battle is decided, how long they surely may when another battle needs the room, and how soon they
     * may ask to go: an order given just as it ended isn't meant for that.
     */
    private static final int STAY = 12000, AFTER = 1200, LULL = 40;
    private static final TicketType<UUID> TICKET = TicketType.create("primordia_battlefield", UUID::compareTo);

    public enum Phase { MAKING, LOADING, FORMING, FOUGHT }

    /** How asking for a battlefield went. */
    public enum Answer {
        COMING, ALREADY, NOT_HERE, NO_ROOM, STARTED;

        public String key() {
            return "civ.battlefield." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** One battle. */
    private static final class Stand {
        final UUID id = UUID.randomUUID();
        final String dim;
        final int x, z;
        final FieldSize size;
        /** How many troops may stand on it at once, both sides together. */
        int places;
        final CompletableFuture<FieldPlan> making;
        /** Everyone in it, and their side: those still to arrive too. */
        final Map<UUID, FieldSide> sides = new LinkedHashMap<>();
        final Set<UUID> arrived = new HashSet<>();
        final Map<UUID, Integer> outside = new java.util.HashMap<>();
        final ServerBossEvent bar = new ServerBossEvent(Notify.text("civ.battlefield.forming"), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
        Phase phase = Phase.MAKING;
        @Nullable FieldWorlds.Spot spot;
        @Nullable FieldPlan plan;
        int formed;
        /** The leaders who want the horn to sound now. */
        final Set<UUID> called = new HashSet<>();
        /** What stood where a banner of a zone does. */
        final Map<BlockPos, BlockState> covered = new LinkedHashMap<>();
        /** The two armies; empty when someone only came to look. */
        final Map<FieldSide, FieldForce> forces = new EnumMap<>(FieldSide.class);
        @Nullable CompletableFuture<Ground> ground;
        @Nullable FieldBattle battle;
        /** What stands before the lines; null where nobody fights. */
        @Nullable LaidDefences defences;
        int decided;
        /** Whose battle it is, where they met the foe, and the dice for it. Null where nobody fights. */
        @Nullable UUID host;
        Vec3 at = Vec3.ZERO;
        long seed;
        /** Whether friends may still ride in, and everyone who has been here: nobody comes back. */
        boolean open;
        final Set<UUID> been = new HashSet<>();
        private final long asked = Util.getMillis();

        Stand(String dim, int x, int z, FieldSize size, CompletableFuture<FieldPlan> making) {
            this.dim = dim;
            this.x = x;
            this.z = z;
            this.size = size;
            this.making = making;
        }

        boolean mayWait() {
            return Util.getMillis() - asked < FieldRules.PATIENCE;
        }

        int middle() {
            return FieldRules.middle(spot.slot());
        }

        ChunkPos centre() {
            return new ChunkPos(middle() >> 4, 0);
        }

        /** The height to stand at, by a spot from the field's middle. */
        int top(double dx, double dz) {
            return Math.max(plan.ground((int) Math.floor(dx), (int) Math.floor(dz)), FieldPlan.WATER) + 1;
        }
    }

    private static final ServerScoped<List<Stand>> stands = ServerScoped.of(ArrayList::new); // memory-only: a battle ends with the server; FieldTrip takes its people home
    private static final ServerScoped<Set<UUID>> moving = ServerScoped.perPlayer(HashSet::new); // memory-only: those being brought to a battlefield this instant

    /** Whether two in a battle are on different sides; empty when they aren't both in one. */
    public static Optional<Boolean> foes(Entity a, Entity b) {
        if (!(a.level() instanceof FieldLevel)) return Optional.empty();
        return battle(a).flatMap(f -> f.foes(a, b));
    }

    /** The battle somebody, player or troop, is fighting in. */
    static Optional<FieldBattle> battle(Entity e) {
        for (Stand s : stands.get()) if (s.battle != null && s.battle.has(e)) return Optional.of(s.battle);
        return Optional.empty();
    }

    // ---- asking -----------------------------------------------------------------------------------------------

    /**
     * Brings a player to the battlefield of the ground they stand on, on the first side nobody has taken. The first to ask
     * starts it, and others who ask on the same ground before the horn join it.
     *
     * @param land the kind of land to make instead of what is there, for looking at it; null for the ground's own
     */
    public static Answer visit(ServerPlayer p, @Nullable dev.primordia.core.field.FieldLand land) {
        return ask(p, land, Map.of(), 0);
    }

    /** The same for a battle between two armies, the player leading the one that attacks. Only they may come. */
    public static Answer fight(ServerPlayer p, @Nullable dev.primordia.core.field.FieldLand land, FieldForce own, FieldForce enemy) {
        return fight(p, land, own, enemy, false);
    }

    /** The same, and with {@code open} the player's friends near may ride in until the horn ({@link RideIn}). */
    static Answer fight(ServerPlayer p, @Nullable dev.primordia.core.field.FieldLand land, FieldForce own, FieldForce enemy, boolean open) {
        int friends = open ? RideIn.troops(RideIn.near(p)) : 0;
        Answer a = ask(p, land, Map.of(FieldSide.NORTH, own, FieldSide.SOUTH, enemy), friends);
        if (a == Answer.COMING) stand(p.getUUID()).open = open;
        return a;
    }

    /** A battle that others are in from the start, on the first one's side, whatever town they are of (PartyBench). */
    public static Answer forTestsTogether(List<ServerPlayer> all, dev.primordia.core.field.FieldLand land, FieldForce own, FieldForce enemy) {
        ServerPlayer host = all.getFirst();
        Answer a = fight(host, land, own, enemy, true);
        if (a == Answer.COMING) for (ServerPlayer p : all) if (p != host) ride(p, host.getUUID());
        return a;
    }

    /** The battle a player asked for that friends may still ride into: where it was met. */
    static Optional<Vec3> open(UUID host) {
        return stands.get().stream().filter(s -> s.open && host.equals(s.host)).map(s -> s.at).findFirst();
    }

    /** Everyone whose battle friends may still ride into. */
    static List<UUID> hosts() {
        return stands.get().stream().filter(s -> s.open).map(s -> s.host).toList();
    }

    /** Whether somebody has been in a player's battle, and so can't come to it again. */
    static boolean been(UUID host, UUID player) {
        return stands.get().stream().anyMatch(s -> host.equals(s.host) && s.been.contains(player));
    }

    /** Has a friend come to a player's battle, on that player's side. {@link RideIn} says who may. False once it is too late. */
    static boolean ride(ServerPlayer p, UUID host) {
        return ride(p, host, true);
    }

    /** The same, or with {@code beside} false on the other side: where towns take sides between two lords ({@link LordMeetings}). */
    static boolean ride(ServerPlayer p, UUID host, boolean beside) {
        Stand s = stands.get().stream().filter(x -> x.open && host.equals(x.host)).findFirst().orElse(null);
        if (s == null || stand(p.getUUID()) != null || s.been.contains(p.getUUID())) return false;
        s.sides.put(p.getUUID(), beside ? FieldSide.NORTH : FieldSide.SOUTH);
        return true;
    }

    /** How far a player's battle is, which goes on without them while a friend of theirs is there. */
    static Optional<Phase> phaseOf(UUID host) {
        Stand s = stand(host);
        if (s == null) s = stands.get().stream().filter(x -> x.decided == 0 && !x.sides.isEmpty() && host.equals(x.host)).findFirst().orElse(null);
        return Optional.ofNullable(s).map(x -> x.phase);
    }

    /** Whether a party is in a battle now, with its leader or without. */
    public static boolean fights(UUID party) {
        for (Stand s : stands.get()) if (s.decided == 0) for (FieldForce f : s.forces.values()) for (FieldLedger.Own o : f.owns()) if (o.is(party)) return true;
        return false;
    }

    private static Answer ask(ServerPlayer p, @Nullable dev.primordia.core.field.FieldLand land, Map<FieldSide, FieldForce> forces, int friends) {
        if (stand(p.getUUID()) != null) return Answer.ALREADY;
        if (p.level().dimension() != Level.OVERWORLD || !p.isAlive()) return Answer.NOT_HERE;
        ServerLevel level = p.serverLevel();
        int x = FieldRules.square(p.getBlockX()), z = FieldRules.square(p.getBlockZ());
        String dim = level.dimension().location() + (land == null ? "" : "/" + land.id());
        Stand here = stands.get().stream().filter(s -> s.x == x && s.z == z && s.dim.equals(dim)).findFirst().orElse(null);
        if (here != null && (here.phase == Phase.FOUGHT || !forces.isEmpty() || !here.forces.isEmpty())) return Answer.STARTED;
        if (here == null) {
            if (stands.get().size() >= FieldRules.WORLDS) { // whoever has looked round one long enough makes room
                Stand old = stands.get().stream().filter(s -> s.decided > AFTER).max(Comparator.comparingInt(s -> s.decided)).orElse(null);
                if (old == null) return Answer.NO_ROOM;
                end(p.server, old);
            }
            FieldBook book = FieldBook.get(p.server);
            Optional<FieldBook.Field> known = land == null ? book.find(dim, x, z) : Optional.empty();
            // Reading the land and judging plans take a good part of a second, so neither is done on the server thread.
            int all = forces.values().stream().mapToInt(FieldForce::count).sum();
            // What a battle doesn't fill others may have.
            int places = all == 0 ? 0 : FieldPlaces.free(PrimordiaConfig.get(PrimordiaConfig.FIELD_PLACES), stands.get().stream().filter(s -> s.decided == 0).mapToInt(s -> s.places).sum());
            if (all > 0 && places == 0) return Answer.NO_ROOM;
            FieldSize size = forces.isEmpty() ? FieldSize.SMALL : FieldSize.of(Math.min(all + friends, places));
            here = new Stand(dim, x, z, size, CompletableFuture.supplyAsync(() -> FieldPlan.of(known.map(FieldBook.Field::place).orElseGet(() -> {
                var there = FieldReader.read(level, x, z);
                return land == null ? there : new dev.primordia.core.field.FieldPlace(land, there.hills(), there.water(), there.woods(), there.seed());
            })), Util.backgroundExecutor()));
            here.places = Math.min(all, places);
            here.forces.putAll(forces);
            if (!forces.isEmpty()) here.host = p.getUUID();
            here.at = p.position();
            here.seed = level.getRandom().nextLong();
            stands.get().add(here);
        }
        Stand s = here;
        FieldSide side = FieldSide.NORTH;
        if (s.sides.containsValue(FieldSide.NORTH) && !s.sides.containsValue(FieldSide.SOUTH)) side = FieldSide.SOUTH;
        s.sides.put(p.getUUID(), side);
        return Answer.COMING;
    }

    /** Takes a player off the battlefield, or out of the one being made for them. False if they are in none. */
    public static boolean leave(ServerPlayer p) {
        Stand s = stand(p.getUUID());
        if (s == null && !(p.level() instanceof FieldLevel)) return false;
        if (s != null) gone(s, p);
        if (p.level() instanceof FieldLevel) FieldTrip.back(p);
        return true;
    }

    /** Whether someone is in a battle, or waiting for its ground. */
    public static Optional<Phase> phase(ServerPlayer p) {
        return Optional.ofNullable(stand(p.getUUID())).map(s -> s.phase);
    }

    public static Optional<FieldSide> side(ServerPlayer p) {
        return Optional.ofNullable(stand(p.getUUID())).map(s -> s.sides.get(p.getUUID()));
    }

    static boolean moving(UUID player) {
        return moving.get().contains(player);
    }

    @Nullable
    private static Stand stand(UUID player) {
        for (Stand s : stands.get()) if (s.sides.containsKey(player)) return s;
        return null;
    }

    /** Someone is no longer in a battle, wherever they are now. */
    static void gone(ServerPlayer p) {
        Stand s = stand(p.getUUID());
        if (s != null) gone(s, p);
    }

    private static void gone(Stand s, ServerPlayer p) {
        if (s.defences != null && p.server.isRunning()) { // a server that stops gives them back when they log in
            s.defences.left(p, s.phase == Phase.FORMING);
            if (s.phase == Phase.FORMING) tellLaid(p.server, s);
        }
        if (s.battle != null) s.battle.left(p);
        s.sides.remove(p.getUUID());
        s.arrived.remove(p.getUUID());
        s.outside.remove(p.getUUID());
        s.bar.removePlayer(p);
    }

    /** What is theirs and would be lost with the ground: a trident still lying there, and an animal that was on their shoulder. */
    public static void bringBelongings(ServerPlayer p, ServerLevel field) {
        for (ThrownTrident t : own(field, ThrownTrident.class, t -> t.getOwner() == p && t.pickup == net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED)) {
            FieldGuard.giveBack(p, t.getPickupItemStackOrigin().copy());
            t.discard();
        }
        FieldTrip trip = FieldTrip.of(p).orElse(null);
        ServerLevel to = trip == null ? null : trip.level(p).orElse(null);
        if (to != null) for (TamableAnimal a : own(field, TamableAnimal.class, a -> p.getUUID().equals(a.getOwnerUUID()) && !(a instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.standsFor().isPresent())))
            a.teleportTo(to, trip.x(), trip.y(), trip.z(), Set.of(), a.getYRot(), a.getXRot());
    }

    private static <T extends Entity> List<T> own(ServerLevel level, Class<T> type, Predicate<T> which) {
        List<T> out = new ArrayList<>();
        for (var e : level.getAllEntities()) if (type.isInstance(e) && which.test(type.cast(e))) out.add(type.cast(e));
        return out;
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (Stand s : List.copyOf(stands.get())) {
            boolean fine = false;
            try {
                fine = !s.sides.isEmpty() && step(server, s);
            } catch (RuntimeException e) {
                LOG.error("Primordia had to end a battle at {} {} {}", s.dim, s.x, s.z, e);
            }
            if (!fine) end(server, s);
        }
        Set<FieldLevel> wanted = new HashSet<>();
        for (Stand s : stands.get()) if (s.spot != null) wanted.add(s.spot.level());
        // Nobody stays on a battlefield with no battle.
        if (server.getTickCount() % 20 == 0) for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers()))
            if (p.level() instanceof FieldLevel && stand(p.getUUID()) == null) leave(p);
        FieldWorlds.tick(server, wanted);
    }

    /** False when the battle can't go on. */
    private static boolean step(MinecraftServer server, Stand s) {
        switch (s.phase) {
            case MAKING -> {
                if (!s.making.isDone()) return s.mayWait();
                s.plan = s.making.join();
                if (!FieldWorlds.hasRoom(s.plan.place().land())) return s.mayWait(); // one is closing
                s.spot = FieldWorlds.open(server, s.plan);
                if (s.spot == null) return false;
                if (!s.dim.contains("/")) FieldBook.get(server).keep(new FieldBook.Field(s.dim, s.x, s.z, s.plan.place()));
                s.spot.level().getChunkSource().addRegionTicket(TICKET, s.centre(), HELD, s.id);
                if (!s.forces.isEmpty()) {
                    FieldPlan plan = s.plan;
                    s.ground = CompletableFuture.supplyAsync(() -> Ground.of(plan, s.size), Util.backgroundExecutor());
                }
                s.phase = Phase.LOADING;
            }
            case LOADING -> {
                if (!loaded(s) || s.ground != null && !s.ground.isDone()) return s.mayWait();
                banners(s);
                zones(s);
                if (s.ground != null) muster(server, s);
                s.phase = Phase.FORMING;
                arrive(server, s);
            }
            case FORMING -> {
                arrive(server, s);
                form(server, s);
                if (s.battle != null) {
                    s.battle.place();
                    if (s.formed % 10 == 0) s.battle.tell((FieldRules.DEPLOY - s.formed + 19) / 20);
                }
                if (++s.formed >= FieldRules.DEPLOY || called(server, s) && s.arrived.size() == s.sides.size() && (s.battle == null || s.battle.placed())) horn(server, s);
            }
            case FOUGHT -> {
                if (s.spot.level().held()) return true;
                if (server.getTickCount() % 20 == 0) edges(server, s);
                if (s.battle != null) return fought(server, s);
            }
        }
        return true;
    }

    /** Draws up both armies, each led by the first player on its side. Their creatures come while everyone forms up. */
    private static void muster(MinecraftServer server, Stand s) {
        draw(server, s);
        s.defences = new LaidDefences(s.spot.level(), s.middle(), s.size, s.ground.join(), s::top);
        for (FieldSide side : s.forces.keySet()) s.battle.chosen(side).forEach(w -> s.defences.put(w, null));
    }

    /** The armies as they are now, under the one whose battle it is and the friends who have come. */
    private static void draw(MinecraftServer server, Stand s) {
        Map<FieldSide, List<ServerPlayer>> leaders = new EnumMap<>(FieldSide.class);
        s.sides.forEach((id, side) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && (id.equals(s.host) || s.arrived.contains(id))) leaders.computeIfAbsent(side, k -> new ArrayList<>()).add(p);
        });
        s.battle = new FieldBattle(s.spot.level(), s.plan, s.middle(), s.size, s.ground.join(), s.forces, leaders, s.places, s.seed, s.at);
    }

    /** A friend has come, with their army or without one: both sides are drawn up anew with them, and what was ordered stands. */
    private static void joined(MinecraftServer server, Stand s, FieldSide side, @Nullable FieldForce with) {
        if (with != null) s.forces.put(side, s.forces.get(side).with(with));
        int all = s.forces.values().stream().mapToInt(FieldForce::count).sum();
        int free = FieldPlaces.free(PrimordiaConfig.get(PrimordiaConfig.FIELD_PLACES), stands.get().stream().filter(o -> o != s && o.decided == 0).mapToInt(o -> o.places).sum());
        s.places = Math.max(s.places, Math.min(all, free));
        FieldBattle was = s.battle;
        was.clear();
        draw(server, s);
        s.battle.carry(was);
        s.formed = Math.min(s.formed, FieldRules.DEPLOY - RideIn.READY);
    }

    /** Whether all who may have asked for the horn: those who have the say on their side, or everyone where nobody fights. */
    private static boolean called(MinecraftServer server, Stand s) {
        List<UUID> ask = s.battle == null ? List.copyOf(s.arrived) : s.arrived.stream().filter(id -> server.getPlayerList().getPlayer(id) instanceof ServerPlayer p && s.battle.says(p)).toList();
        return !ask.isEmpty() && s.called.containsAll(ask);
    }

    // ---- defences ---------------------------------------------------------------------------------------------

    /** A player lays the defence they hold at a block, if their side is forming up. */
    static void lay(ServerPlayer p, ItemStack held, BlockPos at) {
        Stand s = stand(p.getUUID());
        FieldWork.Kind kind = FieldDefences.held(held).orElse(null);
        if (s == null || kind == null || s.defences == null || !s.arrived.contains(p.getUUID()) || p.isSpectator()) return;
        if (s.phase != Phase.FORMING) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.defences.late");
            return;
        }
        LaidDefences.Answer a = s.defences.lay(p, s.sides.get(p.getUUID()), held, kind, at);
        if (a == LaidDefences.Answer.LAID) tellLaid(p.server, s);
        else Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.defences." + a.name().toLowerCase(java.util.Locale.ROOT), FieldWork.most(s.size));
    }

    /** A player takes a defence of their side up again. False if none stands there, or it is too late. */
    static boolean takeUp(ServerPlayer p, BlockPos at) {
        Stand s = stand(p.getUUID());
        if (s == null || s.defences == null || s.phase != Phase.FORMING || !s.arrived.contains(p.getUUID()) || p.isSpectator() || !s.defences.takeUp(p, s.sides.get(p.getUUID()), at)) return false;
        tellLaid(p.server, s);
        return true;
    }

    /** Tells everyone on the field how many their side has laid. */
    private static void tellLaid(MinecraftServer server, Stand s) {
        for (UUID id : s.arrived) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Net.send(p, new FieldDefencesPayload(s.middle(), s.size, s.sides.get(id), s.defences.count(s.sides.get(id))));
        }
    }

    /** A tick of the fighting, or of the time after it, when everyone looks round for as long as they like. False when it is time to go home. */
    private static boolean fought(MinecraftServer server, Stand s) {
        if (s.decided > 0) {
            s.battle.after(++s.decided);
            return s.decided < STAY;
        }
        s.battle.tick();
        for (FieldWork w : s.battle.broken()) s.defences.broke(server, w);
        if (server.getTickCount() % 10 == 0) s.battle.tell();
        if (s.battle.over()) {
            s.decided = 1;
            s.battle.tell(); // the last of it, whatever tick it is
            s.battle.settle(present(server, s));
            s.battle.tally();
            Optional<FieldSide> won = s.battle.won();
            s.defences.settle(server, won.map(w -> s.forces.keySet().stream().filter(o -> o != w).findFirst().orElse(null)).orElse(null));
            for (UUID id : s.arrived) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p == null || s.battle.leads(p)) continue; // theirs is on the battle's own screen
                String how = won.isEmpty() ? "drawn" : won.get() == s.sides.get(id) ? "won"
                        : p.level() == s.spot.level() && p.isAlive() && !p.isSpectator() ? "lost_standing" : "lost"; // somebody still on their feet is told why it is over
                Notify.toast(p, "civ.battlefield." + how);
            }
        }
        return true;
    }

    /** Everyone still on the field. */
    private static Set<UUID> present(MinecraftServer server, Stand s) {
        Set<UUID> out = new HashSet<>();
        for (UUID id : s.arrived) if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer p && p.level() == s.spot.level()) out.add(id);
        return out;
    }

    private static boolean loaded(Stand s) {
        ChunkPos c = s.centre();
        for (int x = -NEEDED; x <= NEEDED; x++) for (int z = -NEEDED; z <= NEEDED; z++)
            if (s.spot.level().getChunkSource().getChunkNow(c.x + x, c.z + z) == null) return false;
        return true;
    }

    private static void end(MinecraftServer server, Stand s) {
        boolean made = s.phase == Phase.FORMING || s.phase == Phase.FOUGHT;
        stands.get().remove(s);
        if (s.defences != null && s.decided == 0) s.defences.settle(server, null);
        for (UUID id : List.copyOf(s.sides.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            gone(s, p);
            if (p.level() instanceof FieldLevel) FieldTrip.back(p);
            else if (!made) Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.failed");
        }
        s.bar.removeAllPlayers();
        unmark(s);
        if (s.battle != null) {
            s.battle.settle(Set.of());
            s.battle.clear();
        }
        if (s.spot == null) return;
        s.spot.level().getChunkSource().removeRegionTicket(TICKET, s.centre(), HELD, s.id);
        FieldWorlds.done(s.spot);
    }

    // ---- arriving and forming up ------------------------------------------------------------------------------

    /** Brings everyone who isn't there yet. */
    private static void arrive(MinecraftServer server, Stand s) {
        if (s.arrived.size() == s.sides.size()) return;
        for (UUID id : List.copyOf(s.sides.keySet())) {
            if (s.arrived.contains(id)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || p.level() instanceof FieldLevel) {
                if (p != null) gone(s, p);
                s.sides.remove(id);
                continue;
            }
            // Someone in mid-air would come back to it, and fall: they get a moment to land, and then come back to the ground below.
            Vec3 from = p.position();
            if (!p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying) {
                from = s.formed < FieldRules.LANDING ? null : FieldTrip.below(p).orElse(null);
                if (from == null) {
                    if (s.formed % 20 == 0) Notify.bar(p, Notify.Tone.HINT, "civ.battlefield.land");
                    continue;
                }
            }
            FieldSide side = s.sides.get(id);
            int n = (int) s.arrived.stream().filter(a -> s.sides.get(a) == side).count();
            // Out of the saddle first, so the way back leads to where they stand and not to a seat.
            if (p.isPassenger()) {
                p.stopRiding();
                from = p.position();
            }
            p.stopFallFlying();
            boolean friend = s.battle != null && !id.equals(s.host);
            FieldForce with = friend ? FieldForce.of(p, s.forces.get(side).body(), s.forces.get(side).colour()).orElse(null) : null; // asked while they are still beside it
            boolean behind = s.battle != null && dev.primordia.neoforge.nest.CreatureMoves.leavesBehind(p);
            FieldTrip.start(p, from);
            moving.get().add(id);
            try {
                place(s, p, FieldRules.arrival(side, s.size, n), FieldRules.facing(side));
            } finally {
                moving.get().remove(id);
            }
            if (!(p.level() instanceof FieldLevel)) { // something else would not let them go
                FieldTrip.forget(p);
                gone(s, p);
                continue;
            }
            s.arrived.add(id);
            s.been.add(id);
            if (friend) joined(server, s, side, with);
            if (s.defences != null) tellLaid(server, s);
            if (behind) Notify.chat(p, Notify.Tone.HINT, "civ.battlefield.companions");
            if (s.battle == null) s.bar.addPlayer(p); // a battle has a screen of its own (client/BattleHud)
            if (s.battle == null) Notify.bar(p, Notify.Tone.HINT, "civ.battlefield.form_up");
            else Notify.bar(p, Notify.Tone.HINT, "civ.battlefield.form_up_lead", net.minecraft.network.chat.Component.keybind("key.primordia.orders"));
        }
    }

    private static void place(Stand s, ServerPlayer p, double[] at, float turn) {
        p.resetFallDistance();
        p.setDeltaMovement(0, 0, 0);
        p.teleportTo(s.spot.level(), s.middle() + at[0], s.top(at[0], at[1]), at[1], turn, 0);
    }

    /** Puts someone back in their own zone, whole. */
    static void toZone(ServerPlayer p) {
        Stand s = stand(p.getUUID());
        if (s == null || !s.arrived.contains(p.getUUID())) return;
        FieldSide side = s.sides.get(p.getUUID());
        place(s, p, FieldRules.arrival(side, s.size, 0), FieldRules.facing(side));
        s.outside.remove(p.getUUID());
    }

    private static void form(MinecraftServer server, Stand s) {
        int left = FieldRules.DEPLOY - s.formed;
        s.bar.setProgress(Math.clamp(left / (float) FieldRules.DEPLOY, 0, 1));
        if (left % 20 == 0) s.bar.setName(Notify.text("civ.battlefield.forming_for", left / 20));
        for (UUID id : s.arrived) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || p.isSpectator()) continue;
            FieldSide side = s.sides.get(id);
            double x = p.getX() - s.middle(), z = p.getZ();
            if (!FieldRules.inZone(side, s.size, x, z, 0.5)) {
                place(s, p, FieldRules.intoZone(side, s.size, x, z), p.getYRot());
                Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.wait");
            }
        }
    }

    /** Stands banners round every zone in its side's colour, until the horn. */
    private static void zones(Stand s) {
        Set<FieldSide> sides = new LinkedHashSet<>(s.sides.values());
        sides.addAll(s.forces.keySet());
        s.spot.level().mark(() -> {
            for (FieldSide side : sides) for (double[] at : FieldRules.rim(side, s.size)) {
                BlockPos pos = new BlockPos(s.middle() + (int) at[0], s.top(at[0], at[1]), (int) at[1]);
                BlockState was = s.spot.level().getBlockState(pos);
                if (!(was.getBlock() instanceof DoublePlantBlock) && banner(s.spot.level(), pos, side)) s.covered.put(pos, was); // half a tall plant can't be put back
            }
        });
    }

    /** Takes the banners round the zones away. */
    private static void unmark(Stand s) {
        if (s.covered.isEmpty()) return;
        s.spot.level().mark(() -> s.covered.forEach((at, was) -> s.spot.level().setBlock(at, was, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)));
        s.covered.clear();
    }

    private static void horn(MinecraftServer server, Stand s) {
        s.phase = Phase.FOUGHT;
        s.open = false;
        s.bar.removeAllPlayers();
        s.sides.keySet().retainAll(s.arrived); // whoever still hasn't come is too late
        unmark(s);
        if (s.battle != null) {
            s.battle.begin(s.defences.all());
            s.battle.tell(0);
        }
        for (UUID id : s.arrived) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            if (s.battle != null && s.battle.leads(p)) s.battle.horns(p);
            else p.playNotifySound(PrimordiaSounds.BATTLE_HORN_OURS.get(), SoundSource.NEUTRAL, 1, 1);
            Notify.bar(p, Notify.Tone.NEWS, "civ.battlefield.horn");
        }
    }

    /** Has the horn sound as soon as everyone stands on the field, for the one who leads and needn't wait. Where friends fight together only the one whose battle it is may. False unless they are forming up. */
    public static boolean soundHorn(ServerPlayer p) {
        Stand s = stand(p.getUUID());
        if (s == null || s.phase != Phase.FORMING) return false;
        if (s.battle != null && !s.battle.says(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.horn_other", s.battle.sayer(p));
            return true;
        }
        s.called.add(p.getUUID());
        return true;
    }

    /** A player's roar carries over their side of a battle. */
    public static void roared(ServerPlayer p) {
        if (p.level() instanceof FieldLevel) battle(p).ifPresent(b -> b.roar(p));
    }

    /** A player tells the groups they lead what to do. */
    public static void order(ServerPlayer p, FieldOrderPayload order) {
        if (!order.sound()) return;
        if (!(p.level() instanceof FieldLevel)) {
            dev.primordia.neoforge.civ.war.Storm.order(p, order);
            return;
        }
        Stand s = stand(p.getUUID());
        if (order.say() == FieldCommand.Say.HORN) soundHorn(p);
        else if (s != null && s.decided > 0) {
            if (s.decided > LULL && (order.say() == FieldCommand.Say.RETREAT || order.say() == FieldCommand.Say.FALL_BACK) && !AfterBattle.show(p)) leave(p);
        } else battle(p).ifPresent(b -> b.order(p, order));
    }

    /** Whether the battle somebody is in has been decided, and they may go home. */
    public static boolean decided(ServerPlayer p) {
        Stand s = stand(p.getUUID());
        return s != null && s.decided > 0;
    }

    /** What a player who leads a side sees of the battle on their map. */
    public static Optional<dev.primordia.neoforge.network.FieldGroupsPayload> forTestsReport(ServerPlayer p) {
        return battle(p).flatMap(b -> b.report(p));
    }

    /** How many chargers the stakes of a player's battle have stopped so far. */
    public static int forTestsStopped(ServerPlayer p) {
        return battle(p).map(FieldBattle::forTestsStopped).orElse(0);
    }

    /** Has a player's battle take them to stand so far in front of a foe, or behind it. False for anyone else. */
    public static boolean forTestsStand(ServerPlayer p, dev.primordia.neoforge.entity.CreatureEntity foe, double ahead) {
        return battle(p).filter(b -> b.forTestsStand(p, foe, ahead)).isPresent();
    }

    // ---- the edges --------------------------------------------------------------------------------------------

    /** Once a second: whoever has been past the banners too long has left. */
    private static void edges(MinecraftServer server, Stand s) {
        for (UUID id : List.copyOf(s.arrived)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            double x = p.getX() - s.middle(), z = p.getZ();
            if (s.size.holds(x, z)) {
                s.outside.remove(id);
                continue;
            }
            int out = s.outside.merge(id, 20, Integer::sum);
            if (out > FieldRules.OUTSIDE || Math.max(Math.abs(x), Math.abs(z)) > FieldRules.FAR) {
                leave(p);
                Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.left");
            } else Notify.bar(p, Notify.Tone.DANGER, "civ.battlefield.edge", (FieldRules.OUTSIDE - out) / 20 + 1);
        }
    }

    /** Stands a row of banners along each edge, in that edge's colour, wherever there is dry ground and room. */
    private static void banners(Stand s) {
        FieldLevel level = s.spot.level();
        int half = s.size.half();
        level.mark(() -> {
            for (FieldSide side : FieldSide.values()) for (int along = -half; along <= half; along += FieldRules.BANNERS) {
                int x = side.x * half + side.z * along, z = side.z * half + side.x * along;
                banner(level, new BlockPos(s.middle() + x, s.top(x, z), z), side);
            }
        });
    }

    /** Stands a side's banner on dry ground with room for it. False if there is none. */
    private static boolean banner(FieldLevel level, BlockPos at, FieldSide side) {
        if (!level.getBlockState(at).canBeReplaced() || !level.getFluidState(at).isEmpty() || !level.getBlockState(at.below()).isSolid()) return false;
        return level.setBlock(at, banner(side).defaultBlockState().setValue(net.minecraft.world.level.block.BannerBlock.ROTATION,
                net.minecraft.world.level.block.state.properties.RotationSegment.convertToSegment(FieldRules.facing(side))), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static Block banner(FieldSide side) {
        return switch (side) {
            case NORTH -> Blocks.BLUE_BANNER;
            case EAST -> Blocks.YELLOW_BANNER;
            case SOUTH -> Blocks.RED_BANNER;
            case WEST -> Blocks.GREEN_BANNER;
        };
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The middle of the battlefield a player is on, along x. */
    public static int forTestsMiddle(ServerPlayer p) {
        return stand(p.getUUID()).middle();
    }
}

package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.GatheringPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.ApexDesigns.Lair;
import dev.primordia.neoforge.progress.ApexKin;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Those who gather at an apex's lair before they go into its arena (docs/crowns.md): who comes, with which companions, to fight
 * or to befriend it. {@code GateScreen} shows it to each of them. Everything it asks for is checked here.
 */
public final class Gates {
    private Gates() {}

    /** How often what they see is brought up to date. */
    private static final int EVERY = 10;
    /** How far from the middle of the lair the fire of the picture is, on the player's side, so that the apex behind it stands in the ring too. */
    private static final double FIRE = 4;

    private static final class Guest {
        boolean ready;
        final List<UUID> pack = new ArrayList<>();
        /** What they were shown last. */
        @Nullable Gathering seen;
    }

    private static final class Gate {
        final CreatureEntity apex;
        final Lair land;
        /** In the order they came: the first chooses for all of them. */
        final Map<UUID, Guest> guests = new LinkedHashMap<>();
        final Set<UUID> asked = new HashSet<>();
        final Map<UUID, Set<UUID>> allied = new HashMap<>();
        boolean befriend;

        Gate(CreatureEntity apex) {
            this.apex = apex;
            this.land = apex.land();
        }

        UUID host() { return guests.keySet().iterator().next(); }

        boolean ready() { return guests.values().stream().allMatch(g -> g.ready); }

        void unready() { guests.values().forEach(g -> g.ready = false); }
    }

    private static final class State {
        final List<Gate> gates = new ArrayList<>();
        /** Those who are ready and wait for an arena to be free, the first first. */
        final List<Gate> line = new ArrayList<>();
    }

    private static final ServerScoped<State> state = ServerScoped.of(State::new); // memory-only: nobody stands before a screen after a restart

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getTarget() instanceof CreatureEntity c) || !(e.getEntity() instanceof ServerPlayer p) || !c.presence()) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() == InteractionHand.MAIN_HAND) use(p, c);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (AttackEntityEvent e) -> {
            if (!(e.getTarget() instanceof CreatureEntity c) || !(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || !c.presence()) return;
            e.setCanceled(true);
            Notify.bar(p, Notify.Tone.HINT, "progress.gate.hint", c.getName());
        });
        // The way in is never built over.
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || !atLair(p, e.getPos())) return;
            e.setCanceled(true);
            Notify.bar(p, Notify.Tone.NOTE, "progress.gate.no_building");
        });
        // Nor is it taken apart. Claimed land in it keeps its owner's rules, as the lair left it alone.
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative()) return;
            BlockPos lair = lairAt(p, e.getPos());
            if (lair == null || shutIn(p, lair) || Claims.ownerAt(p.server, p.level().dimension(), e.getPos()).isPresent()) return;
            e.setCanceled(true);
            Notify.bar(p, Notify.Tone.NOTE, "progress.gate.no_breaking");
        });
    }

    /** Whether a player is under a lair's floor, in a pit or a tunnel: they may dig, as they can't build a way out. In water they swim. */
    private static boolean shutIn(ServerPlayer p, BlockPos lair) { return p.getY() < lair.getY() - 0.75 && !p.isInWater(); }

    /** Whether a block is in the ring of a lair whose apex is there. */
    private static boolean atLair(ServerPlayer p, BlockPos at) { return lairAt(p, at) != null; }

    /** The middle of the lair whose ring a block is in, or null: only while its apex is there. */
    @Nullable
    private static BlockPos lairAt(ServerPlayer p, BlockPos at) {
        int ring = dev.primordia.core.companion.ArenaRules.RADIUS;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(ring * 2), CreatureEntity::presence)) {
            BlockPos lair = c.bossUnstick().lair();
            if (lair != null && Math.abs(lair.getY() - at.getY()) <= ring && Math.hypot(lair.getX() - at.getX(), lair.getZ() - at.getZ()) <= ring + 0.5) return lair;
        }
        return null;
    }

    // ---- coming and going -------------------------------------------------------------------------------------

    /** A player walks up to the apex at a lair and touches it. */
    public static void use(ServerPlayer p, CreatureEntity apex) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.gate.unhatched");
            return;
        }
        if (Arenas.phase(p).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, Arenas.Answer.ALREADY.key());
            return;
        }
        if (p.isSpectator() || Forms.isDowned(p)) return;
        if (friends(p, apex)) {
            apex.getLookControl().setLookAt(p);
            apex.level().broadcastEntityEvent(apex, (byte) 7); // hearts
            Voices.say(apex, Utterance.HAPPY);
            Notify.bar(p, Notify.Tone.NEWS, "progress.gate.greets", apex.getName());
            return;
        }
        Gate at = of(p.getUUID());
        if (at == null || at.apex != apex) {
            if (at != null) leave(p);
            at = state.get().gates.stream().filter(g -> g.apex == apex && g.asked.contains(p.getUUID()) && g.guests.size() < ArenaPlan.PLAYERS
                    && Teams.allied(p.server, g.host(), p.getUUID()) && refused(g, p).isEmpty()).findFirst().orElse(null);
            if (at == null) state.get().gates.add(at = new Gate(apex));
            Guest me = new Guest();
            at.guests.put(p.getUUID(), me);
            int each = ArenaRules.pack(at.guests.size());
            beasts(p, at).stream().filter(b -> b.stop().isEmpty()).limit(each).forEach(b -> me.pack.add(b.id()));
            changed(at);
        }
        at.guests.get(p.getUUID()).seen = null;
        show(at, p, true);
        refresh(p.server, at);
    }

    /** Whether a player has befriended the apex of this lair: now, or before that was kept by land. */
    private static boolean friends(ServerPlayer p, CreatureEntity apex) {
        var h = Crowns.hunts(p);
        String land = apex.land().name();
        return h.befriended().contains(land) || !h.defeated().contains(land) && apex.guards(p);
    }

    @Nullable
    private static Gate of(UUID player) {
        for (Gate g : state.get().gates) if (g.guests.containsKey(player)) return g;
        return null;
    }

    /** They turn away from the gate. */
    private static void leave(ServerPlayer p) {
        Gate g = of(p.getUUID());
        if (g != null) drop(p.server, g, p.getUUID());
    }

    private static void drop(MinecraftServer server, Gate g, UUID who) {
        boolean host = who.equals(g.host());
        g.guests.remove(who);
        g.allied.remove(who);
        if (server.getPlayerList().getPlayer(who) instanceof ServerPlayer p) Net.send(p, GatheringPayload.CLOSED);
        if (g.guests.isEmpty()) {
            state.get().gates.remove(g);
            state.get().line.remove(g);
            return;
        }
        if (host) g.befriend = false; // the next one chooses again
        changed(g);
        refresh(server, g);
    }

    /** Something about the challenge is another than what they said yes to. */
    private static void changed(Gate g) {
        g.unready();
        state.get().line.remove(g);
        int each = ArenaRules.pack(g.guests.size());
        for (Guest q : g.guests.values()) while (q.pack.size() > each) q.pack.removeLast();
    }

    // ---- what they ask for ------------------------------------------------------------------------------------

    /** From the screen. */
    public static void answer(ServerPlayer p, Gathering.Answer a) {
        Gate g = of(p.getUUID());
        if (g == null) return;
        Guest me = g.guests.get(p.getUUID());
        boolean host = p.getUUID().equals(g.host());
        switch (a.act()) {
            case FIGHT, BEFRIEND -> {
                boolean befriend = a.act() == Gathering.Act.BEFRIEND;
                if (befriend == g.befriend || !host || befriend && !noBefriending(g, p).isEmpty()) return;
                g.befriend = befriend;
                changed(g);
            }
            case BRING -> {
                if (me.pack.contains(a.who()) || me.pack.size() >= ArenaRules.pack(g.guests.size())
                        || beasts(p, g).stream().noneMatch(b -> b.id().equals(a.who()) && b.stop().isEmpty())) return;
                me.pack.add(a.who());
                wait(g, me);
            }
            case LEAVE_BEHIND -> {
                if (me.pack.remove(a.who())) wait(g, me);
            }
            case ASK -> {
                if (g.guests.size() >= ArenaPlan.PLAYERS || pals(p, g).stream().noneMatch(f -> f.id().equals(a.who()) && f.stop().isEmpty()) || !g.asked.add(a.who())) return;
                if (p.server.getPlayerList().getPlayer(a.who()) instanceof ServerPlayer pal) Notify.alert(pal, "progress.gate.asked", p.getDisplayName(), g.apex.getName());
            }
            case READY -> {
                if (!unready(g, p).isEmpty()) return;
                me.ready = true;
                go(p.server);
            }
            case WAIT -> wait(g, me);
            case LEAVE -> {
                leave(p);
                return;
            }
        }
        if (state.get().gates.contains(g)) refresh(p.server, g);
    }

    private static void wait(Gate g, Guest who) {
        who.ready = false;
        state.get().line.remove(g);
    }

    /** Whoever is ready goes in, as long as there is room. The rest stand in line. */
    private static void go(MinecraftServer server) {
        State s = state.get();
        for (Gate g : s.gates) if (g.ready() && !s.line.contains(g)) s.line.add(g);
        while (!s.line.isEmpty() && Arenas.hasRoom()) enter(server, s.line.removeFirst());
    }

    private static void enter(MinecraftServer server, Gate g) {
        Map<ServerPlayer, List<UUID>> coming = new LinkedHashMap<>();
        g.guests.forEach((id, q) -> coming.put(server.getPlayerList().getPlayer(id), List.copyOf(q.pack)));
        if (coming.containsKey(null)) return; // the next look drops who is gone
        BlockPos lair = g.apex.bossUnstick().lair();
        var level = server.overworld();
        List<Genome> kin = Goals.kin(level, g.apex);
        Set<UUID> allied = new HashSet<>();
        for (ServerPlayer p : coming.keySet()) if (ApexKin.trusted(p, g.land, kin)) allied.add(p.getUUID());
        Arenas.Answer how = Arenas.begin(coming, new Challenges.Challenge(g.land, g.apex.getUUID(), lair, g.apex.genome().orElseThrow(), kin, allied, g.befriend));
        for (ServerPlayer p : coming.keySet()) Notify.bar(p, how == Arenas.Answer.COMING ? Notify.Tone.HINT : Notify.Tone.NOTE, how.key());
        if (how != Arenas.Answer.COMING) {
            changed(g);
            return;
        }
        state.get().gates.remove(g);
        for (ServerPlayer p : coming.keySet()) Net.send(p, GatheringPayload.CLOSED);
    }

    static void tick(MinecraftServer server) {
        State s = state.get();
        if (s.gates.isEmpty() || server.getTickCount() % EVERY != 0) return;
        for (Gate g : List.copyOf(s.gates)) {
            boolean there = g.apex.isAlive() && !g.apex.isRemoved() && g.apex.presence();
            for (UUID id : List.copyOf(g.guests.keySet())) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (there && p != null && p.isAlive() && !p.isSpectator() && !Forms.isDowned(p) && p.level() == g.apex.level() && p.distanceTo(g.apex) <= ArenaRules.PACK_NEAR + 4
                        && Arenas.phase(p).isEmpty()) {
                    Guest q = g.guests.get(id);
                    List<Gathering.Beast> all = beasts(p, g);
                    if (q.pack.removeIf(c -> all.stream().noneMatch(b -> b.id().equals(c) && b.stop().isEmpty()))) wait(g, q);
                    if (q.ready && !unready(g, p).isEmpty()) wait(g, q);
                } else drop(server, g, id);
            }
        }
        go(server);
        for (Gate g : List.copyOf(s.gates)) refresh(server, g);
    }

    // ---- why not ----------------------------------------------------------------------------------------------
    // Each is a key under primordia.ui.gate.stop, or "" for no reason.

    /** Why this player can't come along at all. */
    private static String refused(Gate g, ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return "stage";
        if (!Crowns.open(p)) return "moved_on";
        if (friends(p, g.apex)) return "friend_of";
        return body(g.land, p);
    }

    /** What a player's body lacks for the arena of this land. */
    private static String body(Lair land, ServerPlayer p) {
        if (land.open(PlayerElements.body(p))) return "";
        return land == Lair.REEF ? "no_gills" : "no_lungs";
    }

    private static String noBefriending(Gate g, ServerPlayer p) {
        if (Crowns.hunts(p).dealt().contains(g.land.name())) return "beaten";
        return ApexKin.trusted(p, g.land, Goals.kin(p.serverLevel(), g.apex)) ? "" : "stranger";
    }

    private static String unready(Gate g, ServerPlayer p) {
        String body = body(g.land, p);
        if (!body.isEmpty()) return body;
        if (Arenas.rest(p) > 0) return "rest";
        if (p.getHealth() < p.getMaxHealth() * ArenaRules.TOO_HURT) return "hurt";
        return "";
    }

    /** What their screen says about being ready. */
    private static String says(Gate g, ServerPlayer p) {
        String why = unready(g, p);
        if (!why.isEmpty()) return why;
        int ahead = state.get().line.indexOf(g);
        return ahead < 0 ? "" : ahead == 0 ? "line.next" : ahead <= 3 ? "line." + ahead : "line.more";
    }

    // ---- what they see ----------------------------------------------------------------------------------------

    private static void refresh(MinecraftServer server, Gate g) {
        for (UUID id : g.guests.keySet()) if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer p) show(g, p, false);
    }

    private static void show(Gate g, ServerPlayer p, boolean open) {
        Guest me = g.guests.get(p.getUUID());
        Gathering now = gathering(g, p);
        if (!open && now.equals(me.seen)) return;
        me.seen = now;
        Vec3 middle = Vec3.atBottomCenterOf(g.apex.bossUnstick().lair()), to = p.position().subtract(middle).multiply(1, 0, 1);
        to = to.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : to.normalize();
        Net.send(p, new GatheringPayload(java.util.Optional.of(now), open, BlockPos.containing(middle.x + to.x * FIRE, g.apex.getY(), middle.z + to.z * FIRE), to.x, to.z));
    }

    /** What one of them is told. */
    private static Gathering gathering(Gate g, ServerPlayer you) {
        boolean host = you.getUUID().equals(g.host());
        int of = g.guests.size();
        List<Gathering.Guest> guests = new ArrayList<>();
        List<Gathering.Beast> yours = List.of();
        for (var e : g.guests.entrySet()) {
            if (!(you.server.getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer p)) continue;
            List<Gathering.Beast> all = beasts(p, g);
            if (p == you) yours = all;
            guests.add(new Gathering.Guest(e.getKey(), p.getGameProfile().getName(), Forms.genome(p).orElse(null), e.getValue().ready, all.stream().filter(Gathering.Beast::coming).toList()));
        }
        List<Genome> kin = Goals.kin(you.serverLevel(), g.apex);
        List<String> friends = ApexKin.allied(you, kin);
        return new Gathering(Challenges.arena(g.land),
                new Gathering.Apex(g.apex.getUUID(), g.apex.getName().getString(), g.apex.genome().orElse(null), g.apex.getScale() * g.apex.getAgeScale()),
                you.getUUID(), g.befriend, new Gathering.Strength(Crown.Land.valueOf(g.land.name()).step.skulls(), (int) Math.round(100 * ArenaRules.health(of)), ArenaRules.pack(of)),
                guests, yours, pals(you, g), Crown.done(Crowns.hunts(you).dealt()), Crown.Land.values().length,
                kin.stream().map(k -> new Gathering.Kin(k.name(), friends.contains(k.id().toString()))).distinct().toList(), ApexKin.needs(g.land, kin), ArenaGear.worth(you),
                new Gathering.Stops(host ? "" : "host", host ? noBefriending(g, you) : "host", says(g, you)));
    }

    /** A player's companions near by, the nearest first, and why some of them can't come. */
    private static List<Gathering.Beast> beasts(ServerPlayer p, Gate g) {
        Guest q = g.guests.get(p.getUUID());
        List<Gathering.Beast> out = new ArrayList<>();
        p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ArenaRules.PACK_NEAR * 2), c -> c.isAlive() && c.isOwnedBy(p) && c.travelsWithOwner())
                .stream().sorted(Comparator.comparingDouble(p::distanceToSqr)).forEach(c -> {
                    String stop = c.isDowned() ? "downed" : c.isBaby() ? "young" : !c.elements().canStay(g.land == Lair.REEF ? Dwelling.WATER : Dwelling.LAND) ? "dry"
                            : c.distanceTo(p) > ArenaRules.PACK_NEAR ? "far" : ArenaPacks.mayCome(p, c) ? "" : "far";
                    out.add(new Gathering.Beast(c.getUUID(), c.getName().getString(), c.genome().orElse(null), stop.isEmpty() && q != null && q.pack.contains(c.getUUID()), stop));
                });
        return out;
    }

    /** Teammates near the lair. */
    private static List<Gathering.Friend> pals(ServerPlayer p, Gate g) {
        List<Gathering.Friend> out = new ArrayList<>();
        for (ServerPlayer o : Teams.onlineTeammates(p)) {
            if (o == p || g.guests.containsKey(o.getUUID()) || o.level() != g.apex.level() || o.distanceTo(g.apex) > ArenaRules.PACK_NEAR) continue;
            boolean alone = Stage.CREATURE.equals(Stages.current(p));
            String stop = !alone ? "alone" : Arenas.phase(o).isPresent() ? "in_fight" : refused(g, o);
            out.add(new Gathering.Friend(o.getUUID(), o.getGameProfile().getName(), g.asked.contains(o.getUUID()), stop));
        }
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** What a player's screen shows now, or null when they stand at no gate. */
    @Nullable
    public static Gathering forTests(ServerPlayer p) {
        Gate g = of(p.getUUID());
        return g == null ? null : gathering(g, p);
    }
}

package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.WalkRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Walk mode on the server (Shipyard step 6c): building a ship in first person over its pad. The server holds the plan, by
 * the ship's owner, in {@link Voyage.Data#plans}, so two people who may rebuild a ship edit one plan, and the Shipyard's
 * Overview opens on it too. Every placing is checked here ({@link WalkRules}); Build hands the plan to the dry dock through
 * {@link Voyage#build}, with its flight check and its price.
 *
 * <p><b>One plan, many hands.</b> The server's plan is the only one there is. A builder in first person sends what they
 * did (this module here, that one off) and the server does it to the plan as it stands then, so two builders never undo each
 * other. The Shipyard's Overview works on a whole layout, so while anyone builds in first person it sends its layout with the
 * number of the plan it started from ({@link #rev}): the server takes it only if nobody changed the plan since, and otherwise
 * sends back the plan as it is. Every change goes out to everyone who sees the ship, with its number. A plan belongs to the
 * ship as built ({@link Voyage.Data#plan}): swap the ship for another and it is gone.
 *
 * <p>While in it a builder hovers within {@link WalkRules#RANGE} of the pad and can't break or place blocks or hurt
 * anything. Their inventory is never touched: the hotbar of modules is drawn by their game over their own. Logging out,
 * dying, changing world, going out of range, or the ship leaving the pad ends it and keeps the plan.
 */
public final class Walks {
    private Walks() {}

    /** Marks a player who is in Walk mode, so a crash or a stop can't leave them able to fly. */
    static final String FLAG = "primordia.walking";

    /** Who is walking, and the ship they are on: its owner, its pad and its body. */
    record Walker(UUID owner, BlockPos pad, UUID body) {}

    private static final ServerScoped<Map<UUID, Walker>> WALKERS = ServerScoped.of(HashMap::new); // memory-only: a restart ends Walk mode, the plan is saved

    /**
     * How many times each ship's plan has changed since the server started, by its owner. Sent with every plan, and sent back
     * by the Overview with its layout, so a layout made from an older plan is never laid over a newer one.
     */
    private static final ServerScoped<Map<UUID, Integer>> REV = ServerScoped.of(HashMap::new); // memory-only: every screen that knew a number closed with the server

    static int rev(UUID owner) {
        return REV.get().getOrDefault(owner, 0);
    }

    /** What each player may still send this second: {@link #BUDGET} messages, so nobody floods the ones who watch. */
    private static final ServerScoped<Map<UUID, int[]>> SENT = ServerScoped.perPlayer(HashMap::new); // memory-only
    static final int BUDGET = 30;

    private static boolean tooMany(ServerPlayer p) {
        int[] n = SENT.get().computeIfAbsent(p.getUUID(), k -> new int[]{0, 0});
        int second = p.server.getTickCount() / 20;
        if (n[0] != second) {
            n[0] = second;
            n[1] = 0;
        }
        return ++n[1] > BUDGET;
    }

    /** Someone hurt by a creature or a player this long ago, in ticks, can't start to build: hovering is no way out of a fight. */
    static final int CALM = 100;

    // ---- messages ---------------------------------------------------------------------------------------------

    /**
     * Client → server. {@code act} is {@code enter} (text: the Overview's layout to start from, or ""), {@code place}
     * (text: the module, at x, y, z; {@code way}: turns, plus 4 flipped, plus 8 with the mirror), {@code take} (at x, y, z;
     * {@code way} 8 with the mirror), {@code build}, {@code leave} (text: {@code keep} or {@code drop}), {@code overview},
     * {@code inside} (through the bay door to the rooms), or from the Overview {@code set} (text: its layout; x: the number
     * of the plan it was made from).
     */
    public record Act(BlockPos pad, UUID owner, String act, String text, int x, int y, int z, int way) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "walk_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.of((buf, a) -> {
            BlockPos.STREAM_CODEC.encode(buf, a.pad);
            net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(buf, a.owner);
            ByteBufCodecs.stringUtf8(16).encode(buf, a.act);
            ByteBufCodecs.stringUtf8(ShipLayout.MAX_CODE * 2).encode(buf, a.text);
            for (int v : new int[]{a.x, a.y, a.z, a.way}) ByteBufCodecs.VAR_INT.encode(buf, v);
        }, buf -> new Act(BlockPos.STREAM_CODEC.decode(buf), net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(buf), ByteBufCodecs.stringUtf8(16).decode(buf),
                ByteBufCodecs.stringUtf8(ShipLayout.MAX_CODE * 2).decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → the builder: in Walk mode or out of it. With it, the ship's owner, its body, its pad, the ship as built and
     * what its owner has found.
     */
    public record State(boolean on, UUID owner, int ship, BlockPos pad, String built, List<String> found) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "walk_state"));
        public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, State::on, net.minecraft.core.UUIDUtil.STREAM_CODEC, State::owner, ByteBufCodecs.VAR_INT, State::ship,
                BlockPos.STREAM_CODEC, State::pad, ByteBufCodecs.stringUtf8(ShipLayout.MAX_CODE * 2), State::built,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(256)), State::found, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → everyone who sees a ship: the plan for it, drawn on it in blue and red, or "" for none; how many are building
     * it in first person; and the plan's number ({@link #rev}). {@code reset} to an Overview whose layout was left out: this is
     * the plan to carry on from.
     */
    public record Plan(int ship, String plan, int walkers, int rev, boolean reset) implements CustomPacketPayload {
        public static final Type<Plan> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "walk_plan"));
        public static final StreamCodec<ByteBuf, Plan> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Plan::ship, ByteBufCodecs.stringUtf8(ShipLayout.MAX_CODE * 2), Plan::plan, ByteBufCodecs.VAR_INT, Plan::walkers, ByteBufCodecs.VAR_INT, Plan::rev, ByteBufCodecs.BOOL, Plan::reset, Plan::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void payloads(PayloadRegistrar r) {
        r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) act(p, msg); }));
        r.playToClient(State.TYPE, State.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.WalkClient.state(msg)));
        r.playToClient(Plan.TYPE, Plan.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.WalkClient.plan(msg)));
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p, true, "");
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.getPersistentData().getBoolean(FLAG)) land(p); // left in it by a crash
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p, true, "voyage.walk.left_world");
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p, true, "");
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getTarget() instanceof ShipEntity s) showTo(p, s);
        });
        // No breaking, placing, using or hurting while building.
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> { if (walking(e.getPlayer())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> { if (walking(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> { if (walking(e.getSource().getEntity())) e.setCanceled(true); });
    }

    /** Whether this is a player in Walk mode, on the server. */
    public static boolean walking(net.minecraft.world.entity.Entity e) {
        return e instanceof ServerPlayer p && WALKERS.get().containsKey(p.getUUID());
    }

    // ---- from the builder ------------------------------------------------------------------------------------

    static void act(ServerPlayer p, Act a) {
        if (tooMany(p)) return;
        switch (a.act()) {
            case "enter" -> enter(p, a.pad(), a.owner(), a.text());
            case "place" -> place(p, a.text(), a.x(), a.y(), a.z(), a.way() & 3, (a.way() & 4) != 0, (a.way() & 8) != 0);
            case "take" -> take(p, a.x(), a.y(), a.z(), (a.way() & 8) != 0);
            case "build" -> build(p);
            case "leave" -> leave(p, !"drop".equals(a.text()), "");
            case "overview" -> overview(p);
            case "inside" -> inside(p);
            case "set" -> set(p, a.pad(), a.owner(), a.text(), a.x());
            default -> { }
        }
    }

    /**
     * Into Walk mode on a ship standing on a pad, for anyone who may rebuild it, with no dry dock job running. The plan is the
     * one there is already, else {@code start} (the Overview's), else the ship as built.
     *
     * @return whether they are in it
     */
    public static boolean enter(ServerPlayer p, BlockPos pad, UUID owner, String start) {
        if (WALKERS.get().containsKey(p.getUUID()) || p.isPassenger() || p.isDeadOrDying() || p.isSpectator()) return false;
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(owner);
        if (rec.isEmpty() || !mayEdit(p, pad, owner)) return false;
        if (d.jobs.containsKey(owner)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.being_built");
            return false;
        }
        Optional<ShipEntity> body = Voyage.findBody(p.server, rec.get());
        if (body.isEmpty() || !Voyage.parkedAt(body.get(), p.level(), pad) || body.get().docked() != 0 || rec.get().crippled()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.editor.not_parked");
            return false;
        }
        if (p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < CALM) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.walk.in_a_fight");
            return false;
        }
        ShipLayout built = rec.get().design();
        // The Overview's layout is the plan to go on with, unless others are building: then theirs stands, and the Overview
        // has been sending its changes to it all along.
        if (!start.isEmpty() && walkers(owner) == 0)
            ShipLayout.decode(start).filter(l -> l.encode().length() <= ShipLayout.MAX_CODE).ifPresent(l -> write(p.server, owner, built, l));
        WALKERS.get().put(p.getUUID(), new Walker(owner, pad.immutable(), body.get().getUUID()));
        hover(p);
        Net.send(p, new State(true, owner, body.get().getId(), pad, built.encode(), List.copyOf(Voyage.found(p.server, owner))));
        show(p.server, owner);
        return true;
    }

    /** Whether a player may change this ship's plan from this pad: its owner at their pad, or one who may rebuild it, near. */
    private static boolean mayEdit(ServerPlayer p, BlockPos pad, UUID owner) {
        return owner.equals(p.getUUID()) ? Voyage.atPad(p, pad) : Hangars.mayRebuild(p, owner) && near(p, pad);
    }

    /**
     * The one way a plan changes: a plan that is the ship as built is no plan, the number goes up, and everyone who sees the
     * ship is told.
     *
     * @return whether it changed
     */
    private static boolean write(MinecraftServer server, UUID owner, ShipLayout built, ShipLayout next) {
        if (!Voyage.Data.get(server).plan(owner, next.equals(built) ? Optional.empty() : Optional.of(next))) return false;
        REV.get().merge(owner, 1, Integer::sum);
        show(server, owner);
        return true;
    }

    /**
     * From the Shipyard's Overview, while others build the ship in first person: its whole layout becomes the plan, if the
     * plan is still the one it was made from. If someone changed it meanwhile the layout is left out and the sender gets the
     * plan as it is now, to carry on from.
     */
    static boolean set(ServerPlayer p, BlockPos pad, UUID owner, String code, int from) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipRecord> rec = d.ship(owner);
        if (rec.isEmpty() || d.jobs.containsKey(owner) || !mayEdit(p, pad, owner)) return false;
        Optional<ShipEntity> body = Voyage.findBody(p.server, rec.get());
        if (body.isEmpty() || !Voyage.parkedAt(body.get(), p.level(), pad)) return false;
        ShipLayout built = rec.get().design();
        Optional<ShipLayout> next = code.isEmpty() ? Optional.of(built) : ShipLayout.decode(code).filter(l -> l.encode().length() <= ShipLayout.MAX_CODE);
        if (next.isEmpty() || from != rev(owner)) {
            Net.send(p, message(d, owner, body.get(), true));
            return false;
        }
        // Taken, so the number goes up even if the plan is the same: the sender counts on it.
        if (!write(p.server, owner, built, next.get().withName(built.name()))) {
            REV.get().merge(owner, 1, Integer::sum);
            show(p.server, owner);
        }
        return true;
    }

    /**
     * Whether a layout the Overview asks to build is behind the plan others are building in first person right now. Then the
     * Build is held back and the sender gets the plan as it is.
     */
    static boolean behind(ServerPlayer p, UUID owner, ShipLayout wanted) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (WALKERS.get().entrySet().stream().noneMatch(e -> e.getValue().owner().equals(owner) && !e.getKey().equals(p.getUUID()))) return false;
        Optional<ShipRecord> rec = d.ship(owner);
        if (rec.isEmpty() || d.plan(owner).orElse(rec.get().design()).withName(wanted.name()).equals(wanted)) return false;
        Voyage.findBody(p.server, rec.get()).ifPresent(b -> Net.send(p, message(d, owner, b, true)));
        Notify.bar(p, Notify.Tone.NOTE, "voyage.walk.plan_moved");
        return true;
    }

    /** A friend who may rebuild stands this near a pad to start. */
    private static boolean near(ServerPlayer p, BlockPos pad) {
        return p.distanceToSqr(pad.getCenter()) <= (Voyage.PARK + Voyage.REACH) * (Voyage.PARK + Voyage.REACH);
    }

    /** The plan the walker works on, and the ship's body: empty, and they are out of Walk mode, when either is gone. */
    private static Optional<ShipEntity> body(ServerPlayer p, Walker w) {
        Optional<ShipEntity> body = Voyage.Data.get(p.server).ship(w.owner()).flatMap(r -> Voyage.findBody(p.server, r)).filter(b -> b.getUUID().equals(w.body()));
        if (body.isEmpty()) leave(p, true, "voyage.editor.not_parked");
        return body;
    }

    /** Puts a module on the plan where the builder points, within reach, as {@link WalkRules#place} allows. */
    static boolean place(ServerPlayer p, String id, int x, int y, int z, int turn, boolean flip, boolean mirror) {
        Walker w = WALKERS.get().get(p.getUUID());
        if (w == null) return false;
        Optional<ShipEntity> body = body(p, w);
        if (body.isEmpty() || !inReach(p, body.get(), x, y, z)) return false;
        Voyage.Data d = Voyage.Data.get(p.server);
        ShipLayout built = body.get().design(), plan = d.plan(w.owner()).orElse(built);
        Optional<ShipLayout> next = WalkRules.place(plan, id, x, y, z, turn, flip, mirror, Voyage.found(p.server, w.owner()), built)
                .filter(l -> l.encode().length() <= ShipLayout.MAX_CODE);
        if (next.isEmpty()) return false;
        write(p.server, w.owner(), built, next.get());
        return true;
    }

    /** Takes the module the builder points at off the plan. */
    static boolean take(ServerPlayer p, int x, int y, int z, boolean mirror) {
        Walker w = WALKERS.get().get(p.getUUID());
        if (w == null) return false;
        Optional<ShipEntity> body = body(p, w);
        if (body.isEmpty() || !inReach(p, body.get(), x, y, z)) return false;
        Voyage.Data d = Voyage.Data.get(p.server);
        ShipLayout built = body.get().design(), plan = d.plan(w.owner()).orElse(built);
        Optional<ShipLayout> next = WalkRules.take(plan, x, y, z, mirror);
        if (next.isEmpty()) return false;
        write(p.server, w.owner(), built, next.get());
        return true;
    }

    /** How far a cell's middle can lie behind the side of it that a builder points at, in blocks. */
    private static final double INTO = Math.sqrt(2 * ShipLayout.ACROSS * ShipLayout.ACROSS + ShipLayout.UP * ShipLayout.UP) / 2;

    /** Whether a cell is within {@link WalkRules#REACH} of the builder's eye. */
    static boolean inReach(ServerPlayer p, ShipEntity ship, int x, int y, int z) {
        return p.getEyePosition().distanceToSqr(cell(ship, x, y, z)) <= (WalkRules.REACH + INTO) * (WalkRules.REACH + INTO);
    }

    /** The middle of a cell of a ship's build space in the world, as its body is drawn (its saved design's model). */
    public static Vec3 cell(ShipEntity ship, double x, double y, double z) {
        float[] o = ShipMesh.model(ship.design()).origin();
        Vec3 rig = new Vec3((x + 0.5) * ShipLayout.ACROSS + o[0] / 16, (y + 0.5) * ShipLayout.UP + o[1] / 16, (z + 0.5) * ShipLayout.ACROSS + o[2] / 16);
        return ship.position().add(rig.yRot(-ship.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
    }

    /** To the Shipyard's Overview on the same plan: out of Walk mode, keeping it, and the Shipyard opens on it. */
    static void overview(ServerPlayer p) {
        Walker w = WALKERS.get().get(p.getUUID());
        if (w == null) return;
        leave(p, true, "");
        Voyage.openEditor(p, w.pad(), w.owner(), Voyage.Data.get(p.server).plan(w.owner()).map(ShipLayout::encode).orElse(""));
    }

    /** Through the bay door: out of Walk mode, the plan kept, and into the ship's rooms. */
    static void inside(ServerPlayer p) {
        Walker w = WALKERS.get().get(p.getUUID());
        if (w == null) return;
        Optional<ShipEntity> body = body(p, w);
        if (body.isEmpty()) return;
        leave(p, true, "");
        Interiors.enter(p, body.get());
    }

    /** Build: the dry dock starts on the plan, as from the Overview. Then everyone on it leaves Walk mode. */
    static boolean build(ServerPlayer p) {
        Walker w = WALKERS.get().get(p.getUUID());
        if (w == null) return false;
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<ShipLayout> plan = d.plan(w.owner());
        if (plan.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.walk.nothing_planned");
            return false;
        }
        if (!Voyage.build(p, w.pad(), w.owner(), plan.get().encode(), false)) return false;
        built(p.server, w.owner());
        return true;
    }

    /** The ship was rebuilt (from here or the Overview): the plan is done, and whoever was on it leaves Walk mode. */
    static void built(MinecraftServer server, UUID owner) {
        if (Voyage.Data.get(server).plan(owner, Optional.empty())) REV.get().merge(owner, 1, Integer::sum);
        for (Map.Entry<UUID, Walker> e : List.copyOf(WALKERS.get().entrySet()))
            if (e.getValue().owner().equals(owner) && server.getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer p) leave(p, true, "voyage.walk.building");
        show(server, owner);
    }

    /**
     * Out of Walk mode. {@code keep} leaves the plan on the ship to come back to (a ghost on the pad); otherwise it goes, unless
     * someone else is still on it.
     */
    public static void leave(ServerPlayer p, boolean keep, String why) {
        Walker w = WALKERS.get().remove(p.getUUID());
        if (w == null) return;
        land(p);
        if (!keep && walkers(w.owner()) == 0 && Voyage.Data.get(p.server).plan(w.owner(), Optional.empty())) REV.get().merge(w.owner(), 1, Integer::sum);
        Net.send(p, new State(false, w.owner(), -1, w.pad(), "", List.of()));
        if (!why.isEmpty()) Notify.bar(p, Notify.Tone.NOTE, why);
        show(p.server, w.owner());
    }

    /** Whether a player flies anyway: by their game mode, which is what gives them flight. */
    private static boolean creative(ServerPlayer p) {
        var mode = p.gameMode.getGameModeForPlayer();
        return mode.isCreative() || mode == net.minecraft.world.level.GameType.SPECTATOR;
    }

    /**
     * Gives the hover to someone who can't fly already, and marks them ({@link #FLAG}) so that it is taken back, and only
     * from them: flight a player has some other way is never ours to take.
     */
    private static void hover(ServerPlayer p) {
        if (creative(p) || p.getAbilities().mayfly) return;
        p.getPersistentData().putBoolean(FLAG, true);
        p.getAbilities().mayfly = true;
        p.onUpdateAbilities();
    }

    /** Takes back the hover it gave: flight off, and a slow fall for one in the air. */
    private static void land(ServerPlayer p) {
        boolean ours = p.getPersistentData().getBoolean(FLAG);
        p.getPersistentData().remove(FLAG);
        if (!ours || creative(p)) return;
        boolean up = p.getAbilities().flying || !p.onGround();
        p.getAbilities().mayfly = false;
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        if (up) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 30, 0, false, false));
    }

    // ---- every few ticks --------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        if (!WALKERS.get().isEmpty() && server.getTickCount() % 5 == 0) check(server);
    }

    private static void check(MinecraftServer server) {
        for (Map.Entry<UUID, Walker> e : List.copyOf(WALKERS.get().entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Walker w = e.getValue();
            if (p == null) {
                WALKERS.get().remove(e.getKey());
                show(server, w.owner());
                continue;
            }
            Voyage.Data d = Voyage.Data.get(server);
            Optional<ShipEntity> body = d.ship(w.owner()).flatMap(r -> Voyage.findBody(server, r)).filter(b -> b.getUUID().equals(w.body()));
            Vec3 at = p.position().subtract(w.pad().getCenter());
            String why = p.isDeadOrDying() || p.isPassenger() ? "" : body.isEmpty() || !Voyage.parkedAt(body.get(), p.level(), w.pad()) ? "voyage.editor.not_parked"
                    : d.jobs.containsKey(w.owner()) ? "voyage.walk.building" : !WalkRules.inRange(at.x, at.y, at.z) ? "voyage.walk.out_of_range"
                    : !w.owner().equals(p.getUUID()) && !Hangars.mayRebuild(p, w.owner()) ? "voyage.walk.no_right" : null;
            if (why != null) {
                leave(p, true, why);
                continue;
            }
            // Something else may have taken the flight away: it stays while building.
            hover(p);
        }
    }

    // ---- what everyone sees ----------------------------------------------------------------------------------

    /** Tells everyone who sees the ship, and everyone on it, what the plan for it is now. */
    static void show(MinecraftServer server, UUID owner) {
        Voyage.Data d = Voyage.Data.get(server);
        d.ship(owner).flatMap(r -> Voyage.findBody(server, r)).ifPresent(s -> {
            Plan msg = message(d, owner, s, false);
            PacketDistributor.sendToPlayersTrackingEntity(s, msg);
            // A builder far round the other side may not have the ship in sight for a moment: they are told all the same.
            for (Map.Entry<UUID, Walker> e : WALKERS.get().entrySet())
                if (e.getValue().owner().equals(owner) && server.getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer p) Net.send(p, msg);
        });
    }

    private static Plan message(Voyage.Data d, UUID owner, ShipEntity s, boolean reset) {
        return new Plan(s.getId(), d.plan(owner).map(ShipLayout::encode).orElse(""), walkers(owner), rev(owner), reset);
    }

    /** A player who comes in sight of a ship is told its plan, also that it has none: its body's number may have been another's. */
    private static void showTo(ServerPlayer p, ShipEntity s) {
        if (s.owner() == null) return;
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.ship(s.owner()).map(ShipRecord::body).filter(s.getUUID()::equals).isPresent()) Net.send(p, message(d, s.owner(), s, false));
    }

    private static int walkers(UUID owner) {
        return (int) WALKERS.get().values().stream().filter(w -> w.owner().equals(owner)).count();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<ShipLayout> forTestsPlan(MinecraftServer server, UUID owner) {
        return Voyage.Data.get(server).plan(owner);
    }

    /** The plan as a restart would read it back. */
    public static Optional<ShipLayout> forTestsReloadedPlan(MinecraftServer server, UUID owner) {
        return Voyage.forTestsReload(server).plan(owner);
    }

    public static boolean forTestsPlace(ServerPlayer p, String id, int x, int y, int z, int turn, boolean flip, boolean mirror) {
        return place(p, id, x, y, z, turn, flip, mirror);
    }

    public static boolean forTestsTake(ServerPlayer p, int x, int y, int z, boolean mirror) {
        return take(p, x, y, z, mirror);
    }

    public static boolean forTestsBuild(ServerPlayer p) {
        return build(p);
    }

    public static boolean forTestsSet(ServerPlayer p, BlockPos pad, UUID owner, String code, int from) {
        return set(p, pad, owner, code, from);
    }

    public static int forTestsRev(UUID owner) {
        return rev(owner);
    }

    public static void forTestsInside(ServerPlayer p) {
        inside(p);
    }

    /** The checks of every few ticks, now. */
    public static void forTestsTick(MinecraftServer server) {
        check(server);
    }
}

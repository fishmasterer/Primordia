package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.SpecimenEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.core.voyage.FirstFlights;
import dev.primordia.core.voyage.FirstFlights.State;
import dev.primordia.core.voyage.FirstFlights.Step;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Each new pilot's first flights ({@link FirstFlights}), in the world. A pilot begins them the first time they fly a
 * ship of their own, if they have never landed on a planet nor charted a star. Their animals, wreck and ruins are
 * tagged with whose they are and which step they are for, and go when that step is over.
 */
public final class StoryFlights {
    private StoryFlights() {}

    /** The start of the tag on everything a flight puts out: then the pilot's id, "|" and the step's id. */
    private static final String TAG = "primordia_flight=";
    /** How near a pilot must be before their things are put out, and before a sick animal's end counts for them. */
    private static final double NEAR = 128;
    /** Seconds before drones that were left behind come again. */
    private static final int AGAIN = 20;

    /** One pilot's fight with their drones: when they last came, the seconds it has gone on, and whether they broke off. */
    private static final class Fight {
        long came = Long.MIN_VALUE / 2;
        int lasted;
        boolean off;
    }

    private static final ServerScoped<Map<UUID, Fight>> fights = ServerScoped.perPlayer(HashMap::new); // memory-only: Corsairs aren't saved either

    static void register() {
        WorldClock.everyPlayer(20, StoryFlights::second);
        WorldClock.everyPlayer(5, StoryFlights::marks);
        NeoForge.EVENT_BUS.addListener((SpecimenEvent.Released e) -> {
            if (e.getPlayer().isPresent() && e.getPlanet().isEmpty()) released(e.getPlayer().get(), e.getCreature());
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> died(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((LivingDropsEvent e) -> { if (tagged(e.getEntity(), Step.SICK)) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((LivingExperienceDropEvent e) -> { if (tagged(e.getEntity(), Step.SICK)) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((DeedEvent e) -> { // a deed done before its step counts when the step comes
            Step s = e.getEntity() instanceof ServerPlayer p ? of(p).flatMap(State::at).orElse(null) : null;
            if (s != null && e.getDeed().equals(deed(s))) count(e.getServerPlayer(), s, 1);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> { // one whose step is over isn't there when its chunk loads again
            if (e.getLevel() instanceof ServerLevel level && e.loadedFromDisk() && over(level.getServer(), e.getEntity())) e.setCanceled(true);
        });
    }

    // ---- where a pilot stands ---------------------------------------------------------------------------------

    static Optional<State> of(ServerPlayer p) {
        return Optional.ofNullable(Voyage.Data.get(p.server).flights.get(p.getUUID()));
    }

    private static void put(ServerPlayer p, State s) {
        Voyage.Data d = Voyage.Data.get(p.server);
        d.flights.put(p.getUUID(), s);
        d.setDirty();
    }

    private static String starName(MinecraftServer server, State s) {
        return Galaxies.galaxy(server).star(s.star()).map(Star::name).orElse("?");
    }

    static Optional<Goal> goal(ServerPlayer p) {
        return of(p).flatMap(s -> FirstFlights.goal(s, starName(p.server, s), Jumps.drive(p)));
    }

    /**
     * Whether a pilot can't warp to another star yet: the wreck holds their ship's drive. Whoever's town has been to
     * another star has one, so a friend who joins later flies along at once.
     */
    public static boolean grounded(ServerPlayer p) {
        return !p.gameMode.isCreative() && of(p).filter(State::grounded).isPresent() && Deeds.teamCount(p, DeedEvent.STAR_CHARTED) == 0;
    }

    /** So much of a step is done, if the pilot is on it. With the last of it the next begins. */
    private static void count(ServerPlayer p, Step s, int n) {
        State was = of(p).orElse(null);
        if (was == null || !was.on(s)) return;
        State now = was.counted(n);
        put(p, now);
        if (now.step() == was.step()) {
            Notify.bar(p, Notify.Tone.NEWS, "voyage.flight.more." + s.id, now.done(), s.need);
            return;
        }
        clear(p, s);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.2f);
        if (s.pay > 0) {
            Money.earn(p, s.pay, MoneyRules.JOB);
            Notify.toast(p, "voyage.toast.flight", Notify.text("voyage.flight.paid." + s.id, Money.text(s.pay)));
        }
        begin(p);
    }

    /** Tells a pilot of the step they are on now, and gives them what it takes. */
    private static void begin(ServerPlayer p) {
        State s = of(p).orElseThrow();
        Step at = s.at().orElse(null);
        if (at == null) {
            Notify.news(p, Notify.Tone.NEWS, "voyage.flight.over");
            return;
        }
        switch (at) {
            case SCAN -> fit(p, ShipPart.SURVEY_SCANNER);
            case LIFT -> fit(p, ShipPart.LIFT_BEAM);
            case SICK -> fit(p, ShipPart.PULSE_CANNON);
            case RUINS -> {
                fit(p, ShipPart.SEEKER);
                drive(p);
                put(p, s.withStar(named(p.server)));
            }
            case COLONY -> { if (Deeds.count(p, DeedEvent.COLONY_FOUNDED) == 0) Empires.give(p, Outposts.KIT.get(), 1); }
            default -> { }
        }
        Notify.news(p, Notify.Tone.NEWS, "voyage.flight." + at.id, starName(p.server, of(p).orElseThrow()));
    }

    /** A tool Spore gives with a mission: its licence for good, and the tool itself on the ship, or its parts if the belt is full. */
    private static void fit(ServerPlayer p, ShipPart tool) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (!ShipRules.available(tool, Voyage.found(p))) d.addDrive(p.getUUID(), ShipRules.licence(tool));
        ShipRecord r = d.ship(p.getUUID()).orElse(null);
        if (r == null || r.design().belt().contains(tool)) return;
        ShipEntity body = Jumps.piloting(p).filter(b -> p.getUUID().equals(b.owner())).orElse(null);
        ShipLayout with = r.design().with(tool);
        if (body != null && with.belt().contains(tool) && with.belt().size() <= r.stats().belt()) {
            d.putShip(r.withDesign(with));
            body.refit(with);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.flight.fitted", tool.title);
            return;
        }
        tool.cost.forEach((id, n) -> Empires.give(p, BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), n));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.flight.parts", tool.title);
    }

    /** The wreck's drive for the stars: how to build a Far drive, and its parts, for a pilot whose ship has none. */
    private static void drive(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (!ShipRules.available(ShipPart.FAR_DRIVE, Voyage.found(p))) d.addDrive(p.getUUID(), ShipPart.FAR_DRIVE.unlock);
        if (Jumps.drive(p) >= ShipPart.FAR_DRIVE.ring) return;
        ShipPart.FAR_DRIVE.cost.forEach((id, n) -> Empires.give(p, BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), n));
        Notify.chat(p, Notify.Tone.NEWS, "voyage.flight.drive");
    }

    /** The star the wreck names: the nearest to home a first drive reaches, with planets and nobody's. */
    private static int named(MinecraftServer server) {
        Galaxy g = Galaxies.galaxy(server);
        Map<Integer, String> held = EmpireRealms.land(server);
        List<Star> all = g.stars().stream().filter(s -> s.role() == Star.Role.NONE && !g.gloam(s) && !s.planets().isEmpty() && !WorldBreaker.gone(server, s.address()).containsAll(s.planets().stream().map(Star.Stub::index).toList()))
                .sorted(Comparator.comparingDouble(g.home()::distance)).toList();
        return all.stream().filter(s -> !held.containsKey(s.address())).findFirst().or(() -> all.stream().findFirst()).map(Star::address).orElse(-1);
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    private static void second(ServerPlayer p) {
        State s = of(p).orElse(null);
        if (s == null) {
            if (SharedTestWorld.is(p.server) || p.gameMode.isCreative() || Jumps.piloting(p).filter(b -> p.getUUID().equals(b.owner())).isEmpty() || pad(p).isEmpty()
                    || Deeds.count(p, DeedEvent.PLANET_LANDED) + Deeds.count(p, DeedEvent.STAR_CHARTED) > 0) return;
            start(p);
            return;
        }
        Step at = s.at().orElse(null);
        if (at == null || p.isSpectator() || !p.isAlive()) return;
        switch (at) {
            case SCAN, SICK -> { if (home(p, NEAR)) herd(p, s, at); }
            case WRECK, RUINS -> { if (right(p, at, s)) site(p, s, at); }
            case DRONES -> { if (right(p, at, s)) Jumps.piloting(p).ifPresent(ship -> drones(p, s, ship)); }
            case HOME, BACK -> { if (home(p, FirstFlights.HOME)) count(p, at, 1); }
            case COLONY, EMPIRE, SELL -> { if (Deeds.count(p, deed(at)) > 0) count(p, at, 1); }
            default -> { }
        }
    }

    private static void start(ServerPlayer p) {
        put(p, State.FIRST);
        Notify.title(p, Notify.text("voyage.flight.title"), Notify.text("voyage.flight.sub"));
        begin(p);
    }

    /** The deed that does a step, or "". */
    private static String deed(Step s) {
        return switch (s) {
            case COLONY -> DeedEvent.COLONY_FOUNDED;
            case EMPIRE -> DeedEvent.EMPIRE_MET;
            case SELL -> DeedEvent.SPICE_SOLD;
            default -> "";
        };
    }

    private static Optional<Voyage.Site> pad(ServerPlayer p) {
        return Voyage.town(p).flatMap(t -> Voyage.Data.get(p.server).pad(t.id()));
    }

    /** Whether a pilot is within so many blocks of their Launch Pad, however high. */
    private static boolean home(ServerPlayer p, double within) {
        return pad(p).filter(s -> s.dim().equals(Voyage.dim(p.level())) && Math.hypot(s.pos().getX() + 0.5 - p.getX(), s.pos().getZ() + 0.5 - p.getZ()) <= within).isPresent();
    }

    /** Whether a pilot is on a planet that has what this step is about: any other of the home star, or any of the star it names. */
    private static boolean right(ServerPlayer p, Step s, State at) {
        if (Planets.entryAt(p.level()).isEmpty()) return false;
        Star star = Sicknesses.star(p.server, Voyage.dim(p.level())).orElse(null);
        return star != null && (s == Step.WRECK ? star.role() == Star.Role.HOME : star.address() == at.star());
    }

    // ---- the marks ---------------------------------------------------------------------------------------------

    /** Rings of light only their pilot sees; the next one shines. */
    private static void marks(ServerPlayer p) {
        State s = of(p).filter(x -> x.on(Step.MARKS)).orElse(null);
        if (s == null || !home(p, 512)) return;
        BlockPos pad = pad(p).orElseThrow().pos();
        for (int n = s.done(); n < Step.MARKS.need; n++) {
            Vec3 m = mark(p.serverLevel(), pad, n);
            if (n == s.done() && Jumps.piloting(p).isPresent() && p.position().distanceTo(m) <= FirstFlights.MARK_REACH) {
                p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.8f + 0.1f * n);
                count(p, Step.MARKS, 1);
                return;
            }
            for (int i = 0; i < (n == s.done() ? 24 : 8); i++) {
                double a = i * Math.PI / (n == s.done() ? 12 : 4), r = FirstFlights.MARK_REACH * 0.7;
                Vec3 along = new Vec3(m.x - pad.getX(), 0, m.z - pad.getZ()).normalize();
                p.serverLevel().sendParticles(p, n == s.done() ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON, true,
                        m.x + along.x * Math.cos(a) * r, m.y + Math.sin(a) * r, m.z + along.z * Math.cos(a) * r, 1, 0, 0, 0, 0);
            }
        }
    }

    private static Vec3 mark(ServerLevel level, BlockPos pad, int n) {
        double[] m = FirstFlights.mark(n);
        int x = (int) (pad.getX() + m[0]), z = (int) (pad.getZ() + m[2]);
        int ground = level.hasChunk(x >> 4, z >> 4) ? Math.max(pad.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) : pad.getY();
        return new Vec3(x + 0.5, ground + m[1], z + 0.5);
    }

    // ---- what a step puts out ---------------------------------------------------------------------------------

    private static String tag(UUID who, Step s) {
        return TAG + who + "|" + s.id;
    }

    private static boolean tagged(Entity e, Step s) {
        return e.getTags().stream().anyMatch(t -> t.startsWith(TAG) && t.endsWith("|" + s.id));
    }

    /** Whether this was put out for a step its pilot has done since. */
    private static boolean over(MinecraftServer server, Entity e) {
        for (String t : e.getTags()) if (t.startsWith(TAG)) {
            String[] f = t.substring(TAG.length()).split("\\|");
            State s = Voyage.Data.get(server).flights.get(UUID.fromString(f[0]));
            return s == null || s.at().filter(a -> a.id.equals(f[1])).isEmpty();
        }
        return false;
    }

    private static List<Entity> out(ServerPlayer p, Step s, double within) {
        String tag = tag(p.getUUID(), s);
        return p.serverLevel().getEntities((Entity) null, new AABB(p.blockPosition()).inflate(within, 512, within), e -> e.isAlive() && e.getTags().contains(tag));
    }

    /** A step is done: what is left of what it put out goes. The animal that was scanned lives on, as any other. */
    private static void clear(ServerPlayer p, Step s) {
        if (s == Step.DRONES) fights.get().remove(p.getUUID());
        for (Entity e : out(p, s, 2 * NEAR)) {
            if (s == Step.SCAN) {
                e.removeTag(tag(p.getUUID(), s));
                e.setGlowingTag(false);
            } else e.discard();
        }
    }

    /** The spot of this step here, chosen the first time and kept: so far from a place, some way round it. */
    private static BlockPos spot(ServerPlayer p, State s, Vec3 from, double away) {
        String dim = Voyage.dim(p.level());
        String[] f = s.place().split("\\|");
        if (f.length == 3 && f[0].equals(dim)) return new BlockPos(Integer.parseInt(f[1]), 0, Integer.parseInt(f[2]));
        double a = p.getRandom().nextDouble() * 2 * Math.PI;
        BlockPos at = BlockPos.containing(from.x + Math.cos(a) * away, 0, from.z + Math.sin(a) * away);
        put(p, s.withPlace(dim + "|" + at.getX() + "|" + at.getZ()));
        return at;
    }

    /** The ground at a spot, if it is loaded. */
    private static Optional<BlockPos> ground(ServerLevel level, BlockPos at) {
        return level.hasChunkAt(at) ? Optional.of(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at)) : Optional.empty();
    }

    /** The animal to scan, or the sick ones: as many as are still to do, unless a friend's herd is there already. */
    private static void herd(ServerPlayer p, State s, Step at) {
        ServerLevel level = p.serverLevel();
        BlockPos ground = ground(level, spot(p, s, Vec3.atCenterOf(pad(p).orElseThrow().pos()), at == Step.SCAN ? 24 : 48)).orElse(null);
        if (ground == null) return;
        List<Entity> have = level.getEntities((Entity) null, new AABB(ground).inflate(NEAR), e -> e.isAlive() && (at == Step.SICK ? tagged(e, at) : e.getTags().contains(tag(p.getUUID(), at))));
        for (int i = have.size(); i < at.need - s.done(); i++) {
            Goat g = EntityType.GOAT.create(level);
            if (g == null) return;
            int x = ground.getX() + p.getRandom().nextInt(7) - 3, z = ground.getZ() + p.getRandom().nextInt(7) - 3;
            g.moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, p.getRandom().nextFloat() * 360, 0);
            g.setPersistenceRequired();
            g.addTag(tag(p.getUUID(), at));
            g.setGlowingTag(true);
            if (at == Step.SICK) g.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, MobEffectInstance.INFINITE_DURATION, 1, true, false));
            level.addFreshEntity(g);
        }
        if (at == Step.SICK) for (Entity e : have) level.sendParticles(ParticleTypes.ITEM_SLIME, e.getX(), e.getY() + 1.2, e.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
    }

    /** The wreck, or the ruins: put out where their pilot comes near, with a light over them to fly to. */
    private static void site(ServerPlayer p, State s, Step at) {
        ServerLevel level = p.serverLevel();
        BlockPos spot = spot(p, s, p.position(), FirstFlights.AWAY), ground = ground(level, spot).orElse(null);
        double dx = spot.getX() + 0.5 - p.getX(), dz = spot.getZ() + 0.5 - p.getZ(), d = Math.hypot(dx, dz);
        if (ground != null) {
            if (d <= NEAR && out(p, at, 2 * NEAR).isEmpty()) build(level, ground, at, tag(p.getUUID(), at));
            for (int y = 0; y < 40; y += 2) level.sendParticles(p, ParticleTypes.END_ROD, true, ground.getX() + 0.5, ground.getY() + 2 + y, ground.getZ() + 0.5, 1, 0.1, 0.5, 0.1, 0);
        }
        if (d > FirstFlights.LENS && p.tickCount / 20 % 5 == 0)
            Notify.bar(p, Notify.Tone.HINT, "voyage.flight.way." + at.id, (int) Math.round(d), Notify.text("voyage.life.compass." + dev.primordia.core.voyage.SurveyRules.compass(dx, dz)));
    }

    /** What each looks like: a block, and where it is from the middle. They are only shown, so nothing in the world is changed. */
    private static final Object[][] WRECK = {{"iron_block", 0, 0, 0}, {"iron_block", 1, 0, 0}, {"iron_block", 0, 1, 0}, {"iron_block", -1, 0, 1}, {"weathered_copper", 1, 0, 1}, {"weathered_copper", 2, 0, 0},
            {"weathered_copper", 0, 0, 1}, {"tinted_glass", 1, 1, 0}, {"redstone_lamp", -2, 0, 0}, {"iron_bars", 2, 1, 0}, {"iron_bars", -1, 1, 1}, {"magma_block", -1, 0, 0}, {"iron_trapdoor", 3, 0, 2}, {"lightning_rod", 0, 2, 0}},
            RUIN = {{"chiseled_stone_bricks", 0, 0, 0}, {"sea_lantern", 0, 1, 0}, {"mossy_stone_bricks", 3, 0, 0}, {"mossy_stone_bricks", 3, 1, 0}, {"cracked_stone_bricks", 3, 2, 0}, {"mossy_stone_bricks", -3, 0, 0},
                    {"cracked_stone_bricks", -3, 1, 0}, {"mossy_stone_bricks", 0, 0, 3}, {"mossy_stone_bricks", 0, 1, 3}, {"cracked_stone_bricks", 0, 2, 3}, {"chiseled_stone_bricks", 0, 3, 3}, {"cracked_stone_bricks", 0, 0, -3}};

    private static void build(ServerLevel level, BlockPos at, Step s, String tag) {
        for (Object[] b : s == Step.WRECK ? WRECK : RUIN) {
            CompoundTag t = new CompoundTag(), state = new CompoundTag();
            t.putString("id", "minecraft:block_display");
            state.putString("Name", "minecraft:" + b[0]);
            t.put("block_state", state);
            ListTag tags = new ListTag();
            tags.add(StringTag.valueOf(tag));
            t.put("Tags", tags);
            EntityType.create(t, level).ifPresent(e -> {
                e.moveTo(at.getX() + (int) b[1], at.getY() + (int) b[2], at.getZ() + (int) b[3], 0, 0);
                level.addFreshEntity(e);
            });
        }
    }

    // ---- what a pilot does ------------------------------------------------------------------------------------

    /** The Survey Lens, or the ship's scanner, near what this pilot is to scan. True if that was it. */
    static boolean scan(ServerPlayer p, double reach) {
        Step at = of(p).flatMap(State::at).orElse(null);
        if (at != Step.SCAN && at != Step.WRECK && at != Step.RUINS) return false;
        if (out(p, at, NEAR).stream().noneMatch(e -> e.distanceTo(p) <= reach)) return false;
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 1f, 1.2f);
        count(p, at, 1);
        return true;
    }

    /** An animal was set down at home: in the pilot's town, it is what the lift step asks for. */
    private static void released(ServerPlayer p, Entity creature) {
        Town.Hall h = Voyage.town(p).map(Town::hall).orElse(null);
        if (h != null && h.dim().equals(Voyage.dim(creature.level())) && Math.hypot(h.x() - creature.getX(), h.z() - creature.getZ()) <= FirstFlights.TOWN) count(p, Step.LIFT, 1);
    }

    /** A sick animal is destroyed: it counts for every pilot near who has that to do. A drone, for the pilot it came for. */
    private static void died(Entity e) {
        if (!(e.level() instanceof ServerLevel level)) return;
        if (e instanceof ServerPlayer p) fights.get().remove(p.getUUID());
        if (tagged(e, Step.SICK)) {
            for (ServerPlayer p : List.copyOf(level.players())) if (Math.hypot(p.getX() - e.getX(), p.getZ() - e.getZ()) <= NEAR) count(p, Step.SICK, 1);
        } else if (e instanceof Voids.CorsairEntity) for (ServerPlayer p : List.copyOf(level.players())) if (e.getTags().contains(tag(p.getUUID(), Step.DRONES))) count(p, Step.DRONES, 1);
    }

    /**
     * The drones come for this pilot and nobody else, as many as are left, and again if they were outrun. They break off
     * from a ship that is nearly beaten; a pilot who lasts long enough is through, however many are left.
     */
    private static void drones(ServerPlayer p, State s, ShipEntity ship) {
        if (ship.crippled()) { // beaten: it begins again when the ship flies
            fights.get().remove(p.getUUID());
            return;
        }
        Fight f = fights.get().computeIfAbsent(p.getUUID(), k -> new Fight());
        List<Entity> here = out(p, Step.DRONES, 2 * NEAR);
        if ((!here.isEmpty() || f.lasted > 0) && ++f.lasted >= FirstFlights.LAST) {
            count(p, Step.DRONES, Step.DRONES.need - s.done());
            return;
        }
        if (!here.isEmpty() && !f.off && ship.getHealth() <= FirstFlights.BREAK_OFF * ship.getMaxHealth()) {
            f.off = true;
            for (Entity e : here) {
                p.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, e.getX(), e.getY() + 1, e.getZ(), 40, 1, 0.6, 1, 0.2);
                e.discard();
            }
            Notify.bar(p, Notify.Tone.NEWS, "voyage.flight.drones_off");
        }
        long now = p.level().getGameTime();
        if (f.off || !here.isEmpty() || now - f.came < AGAIN * 20L) return;
        f.came = now;
        for (Voids.CorsairEntity c : Voids.corsairs(p, Step.DRONES.need - s.done(), false, null)) {
            c.only = true;
            c.addTag(tag(p.getUUID(), Step.DRONES));
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsStart(ServerPlayer p) {
        start(p);
    }

    public static void forTestsAt(ServerPlayer p, Step s, int star) {
        put(p, new State(s.ordinal(), 0, "", star));
    }

    public static Optional<State> forTestsState(ServerPlayer p) {
        return of(p);
    }

    public static void forTestsTick(ServerPlayer p) {
        marks(p);
        second(p);
    }

    public static Vec3 forTestsMark(ServerPlayer p, int n) {
        return mark(p.serverLevel(), pad(p).orElseThrow().pos(), n);
    }

    public static List<Entity> forTestsOut(ServerPlayer p, Step s) {
        return out(p, s, 2 * NEAR);
    }

    /** The step a pilot is on, done. */
    public static void forTestsDone(ServerPlayer p) {
        forTestsState(p).flatMap(State::at).ifPresent(s -> count(p, s, s.need));
    }

    public static boolean forTestsGrounded(ServerPlayer p) {
        return grounded(p);
    }

    public static boolean forTestsScan(ServerPlayer p) {
        return scan(p, FirstFlights.SCANNER);
    }

    public static void forTestsForget(ServerPlayer p) {
        for (Step s : Step.values()) out(p, s, 2 * NEAR).forEach(Entity::discard);
        Voyage.Data.get(p.server).flights.remove(p.getUUID());
        fights.get().remove(p.getUUID());
    }
}

package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.voyage.Enclosure;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The planets (space-stage-plan.md section 5): the datapack catalogue, and what being on one does to you. Gravity is
 * a modifier on everything living in the planet's dimension; hazards fill the exposure meter; a soft edge keeps you
 * on the charted area; and the Landing Beacon set down where you land is your respawn point, your shelter and your
 * way home.
 */
public final class Planets {
    private Planets() {}

    public static final ContentRegistry<Planet> REGISTRY = new ContentRegistry<>("planets");

    static final Codec<Planet.Life> LIFE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("family", "").forGetter(Planet.Life::family),
            Codec.STRING.optionalFieldOf("biome", "").forGetter(Planet.Life::biome),
            Codec.STRING.optionalFieldOf("tag", "").forGetter(Planet.Life::tag),
            Codec.STRING.optionalFieldOf("apex", "").forGetter(Planet.Life::apex),
            Codec.INT.listOf().optionalFieldOf("waymark", List.of()).forGetter(Planet.Life::waymark)
    ).apply(i, Planet.Life::new));

    static final Codec<Planet> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Planet::name),
            Codec.INT.fieldOf("ring").forGetter(Planet::ring),
            Codec.INT.optionalFieldOf("angle", 0).forGetter(Planet::angle),
            Codec.STRING.optionalFieldOf("dimension", "").forGetter(Planet::dimension),
            Codec.BOOL.optionalFieldOf("open", false).forGetter(Planet::open),
            Codec.DOUBLE.optionalFieldOf("gravity", 1.0).forGetter(Planet::gravity),
            Codec.STRING.listOf().optionalFieldOf("hazards", List.of()).forGetter(Planet::hazards),
            Codec.INT.listOf().listOf().optionalFieldOf("zones", List.of()).forGetter(Planet::zones),
            Codec.INT.optionalFieldOf("edge", 0).forGetter(Planet::edge),
            Codec.STRING.optionalFieldOf("blurb", "").forGetter(Planet::blurb),
            LIFE.optionalFieldOf("life", Planet.Life.NONE).forGetter(Planet::life),
            Codec.STRING.optionalFieldOf("star", "").forGetter(Planet::star),
            Codec.INT.optionalFieldOf("orbit", 0).forGetter(Planet::orbit)
    ).apply(i, Planet::new));

    static final ResourceLocation GRAVITY = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_gravity");
    /** Shelter: this close to your ship or a Landing Beacon. */
    static final double SHELTER = 5;

    /** Exposure meters, by player. Not saved: logging out on a planet starts you with clean air. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Double>> meters = dev.primordia.neoforge.util.ServerScoped.perPlayer(HashMap::new); // memory-only
    /** Where each player last died, if it was on a planet, until they respawn. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, String>> diedOn = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: until the respawn

    static void register() {
        REGISTRY.validator((id, p, all, problem) -> {
            if (p.ring() < 0 || p.ring() > 3) problem.accept("ring must be 0 to 3");
            if (!p.star().isEmpty() && !p.starRole().id.equals(p.star())) problem.accept("star is home, near, far or centre, not " + p.star());
            if (p.orbit() < 0 || p.orbit() > 8) problem.accept("orbit must be 0 to 8");
            if (p.gravity() <= 0 || p.gravity() > 3) problem.accept("gravity must be above 0 and at most 3");
            for (String h : p.hazards()) if (Hazard.byId(h).isEmpty()) problem.accept("unknown hazard " + h);
            for (List<Integer> z : p.zones()) if (z.size() != 2) problem.accept("a zone is an [x, z] pair");
            if (p.open() && p.dimension().isEmpty()) problem.accept("an open planet needs a dimension");
            if (!p.life().waymark().isEmpty() && p.life().waymark().size() != 2) problem.accept("life.waymark is an [x, z] pair");
            if (!p.life().apex().isEmpty() && ResourceLocation.tryParse(p.life().apex()) == null) problem.accept("life.apex isn't a file id");
        });
        ContentPipeline.register(ContentType.of("planets", CODEC, REGISTRY));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof LivingEntity le) applyGravity(le, e.getLevel());
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && at(p.level()).isPresent()) diedOn.get().put(p.getUUID(), dim(p.level()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) respawned(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> meters.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> {
            meters.get().clear();
            diedOn.get().clear();
        });
        WorldClock.everyPlayer(20, Planets::second);
    }

    // ---- the catalogue ----------------------------------------------------------------------------------------

    public static Map<String, Planet> all() {
        return REGISTRY.all();
    }

    /** A planet by id: one in the catalogue, or one made while this server runs. */
    public static Optional<Planet> get(String id) {
        Planet planet = REGISTRY.all().get(id);
        return planet != null ? Optional.of(planet) : dev.primordia.neoforge.worldgen.RuntimePlanets.planet(id);
    }

    /** The planet whose dimension this is, with its id. */
    public static Optional<Map.Entry<String, Planet>> entryAt(Level level) {
        if (level instanceof dev.primordia.neoforge.worldgen.PlanetLevel made) return Optional.of(Map.entry(dim(level), made.planet()));
        String d = dim(level);
        for (var e : REGISTRY.all().entrySet()) if (e.getValue().dimension().equals(d)) return Optional.of(e);
        return Optional.empty();
    }

    public static Optional<Planet> at(Level level) {
        return entryAt(level).map(Map.Entry::getValue);
    }

    static String dim(Level level) {
        return level.dimension().location().toString();
    }

    // ---- gravity ----------------------------------------------------------------------------------------------

    /** Sets or clears the planet's gravity on something that just arrived in a level. Falls hurt in step with it. */
    public static void applyGravity(LivingEntity e, Level level) {
        double g = Deep.is(level) ? dev.primordia.neoforge.voyage.headquarters.Stations.air(level, e.position()) ? 1 : 0 : at(level).map(Planet::gravity).orElse(1.0);
        var grav = e.getAttribute(Attributes.GRAVITY);
        var fall = e.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
        if (grav == null) return;
        if (g == 1.0) {
            grav.removeModifier(GRAVITY);
            if (fall != null) fall.removeModifier(GRAVITY);
            return;
        }
        grav.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY, g - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        if (fall != null) fall.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY, g - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    // ---- exposure and the edge --------------------------------------------------------------------------------

    /** What the worn piece covers. Until the Outfit Editor, a turtle shell keeps air in. */
    static Set<Hazard> worn(Player p) {
        Set<Hazard> out = EnumSet.noneOf(Hazard.class);
        if (p.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET)) out.add(Hazard.NO_AIR);
        return out;
    }

    /** How well this player's body and worn piece cover a planet, 0 to 1 (the worst of its hazards). */
    public static double cover(Player p, Planet planet) {
        // A Starseed's hatchling is sheltered by its seed until it crawls ashore: a planet's sea can be a nursery.
        if (dev.primordia.neoforge.tidepool.TidePool.data(p).newGeneration()) return 1.0;
        return PlanetRules.cover(planet.hazardList(), Forms.abilities(p), worn(p));
    }

    /** The planet's hazard this player is worst covered for, if any gets through. */
    static Optional<Hazard> lacks(Player p, Planet planet) {
        if (dev.primordia.neoforge.tidepool.TidePool.data(p).newGeneration()) return Optional.empty();
        return PlanetRules.lacks(planet.hazardList(), Forms.abilities(p), worn(p));
    }

    /** Someone landed where a hazard gets through to them: what would cover it, told once for each kind. */
    static void advise(ServerPlayer p, Planet planet) {
        Hazard h = lacks(p, planet).orElse(null);
        if (h == null || dev.primordia.neoforge.data.Journals.get(p).hasLearned("hazard:" + h.id)) return;
        dev.primordia.neoforge.data.Journals.update(p, j -> j.learn("hazard:" + h.id));
        Notify.chat(p, Notify.Tone.HINT, "voyage.hazard.how." + h.id, planet.name());
    }

    /** Whether a player is out of the hazards: aboard or beside a ship, by a Landing Beacon, or on a Living planet. */
    public static boolean sheltered(ServerPlayer p) {
        if (p.getVehicle() instanceof ShipEntity) return true;
        if (Terraform.living(p) || dev.primordia.neoforge.voyage.headquarters.Stations.air(p.level(), p.position())) return true;
        if (!p.level().getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(SHELTER)).isEmpty()) return true;
        BlockPos at = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-4, -3, -4), at.offset(4, 3, 4)))
            if (p.level().getBlockState(b).is(Voyage.LANDING_BEACON.get()) || p.level().getBlockState(b).is(Outposts.OUTPOST.get())) return true;
        return false;
    }

    /** Whether a player stands in a cave, a hole or a room, which holds a planet off for as long as they stay in. */
    public static boolean enclosed(ServerPlayer p) {
        Level level = p.level();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return Enclosure.shut(new Enclosure.Ground() {
            @Override
            public boolean solid(int x, int y, int z) {
                return level.getBlockState(at.set(x, y, z)).blocksMotion();
            }

            @Override
            public boolean sky(int x, int y, int z) {
                return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) <= y;
            }
        }, p.getX(), p.getEyeY(), p.getZ());
    }

    /** Takes some off a player's meter, as a glow pod does. False if there was nothing to take. */
    static boolean ease(ServerPlayer p, double by) {
        double now = meter(p);
        if (now <= 0.02) return false;
        meters.get().put(p.getUUID(), Math.max(0, now - by));
        return true;
    }

    public static double meter(Player p) {
        return meters.get().getOrDefault(p.getUUID(), 0.0);
    }

    static void second(ServerPlayer p) {
        Optional<Map.Entry<String, Planet>> here = Deep.is(p.level()) ? Optional.of(Map.entry(Deep.ID, Deep.around(p))) : entryAt(p.level());
        Galleys.second(p);
        double before = meter(p);
        if (here.isEmpty() || p.isCreative() || p.isSpectator()) {
            if (meters.get().remove(p.getUUID()) != null) PacketDistributor.sendToPlayer(p, new VoyagePayloads.Exposure(0, ""));
            return;
        }
        Planet planet = here.get().getValue();
        List<Hazard> hz = planet.hazardList();
        double cover = cover(p, planet);
        boolean deep = Deep.is(p.level());
        double after = hz.isEmpty() ? 0 : PlanetRules.expose(before, cover, sheltered(p) && !Deep.scorched(p) ? PlanetRules.Shelter.FULL
                        : !deep && (before > 0 || cover < 1) && (p.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.encloses(p) || enclosed(p)) ? PlanetRules.Shelter.ENCLOSED : PlanetRules.Shelter.NONE,
                Galleys.pace(p, planet) * (deep ? PlanetRules.DEEP_PACE : Climates.stageAt(p.serverLevel()).exposure * dev.primordia.neoforge.worldgen.PlanetWeathers.hazardPace(p)));
        meters.get().put(p.getUUID(), after);
        String worst = "";
        double low = 2;
        for (Hazard h : hz) {
            double r = h.resist(Forms.abilities(p), worn(p));
            if (r < low) { low = r; worst = h.id; }
        }
        // By a sun it is the heat you feel, even with no air outside.
        if (hz.contains(Hazard.HEAT) && Deep.is(p.level()) && Hazard.HEAT.resist(Forms.abilities(p), worn(p)) < 1) worst = Hazard.HEAT.id;
        if (after > 0 || before > 0) PacketDistributor.sendToPlayer(p, new VoyagePayloads.Exposure((float) after, after > 0 ? worst : "")); // nothing reaches them at 0
        if (PlanetRules.hurts(after, p.server.getTickCount() / 20)) p.hurt(p.damageSources().drown(), PlanetRules.HURT);
        if (before < 0.5 && after >= 0.5) {
            if (Deep.is(p.level())) Notify.bar(p, Notify.Tone.DANGER, Deep.scorched(p) ? "voyage.deep.hot" : "voyage.deep.no_air");
            else if (!worst.isEmpty()) Notify.bar(p, Notify.Tone.DANGER, "voyage.hazard.half." + worst, planet.name());
        }
        if (PlanetRules.pastEdge(planet, p.getX(), p.getZ()) && p.server.getTickCount() % 100 < 20)
            Notify.bar(p, Notify.Tone.NOTE, "voyage.planet.past_edge", planet.name());
    }

    // ---- landing beacons, respawn and home --------------------------------------------------------------------

    /** How far from the End's middle its exit portal and the room to walk round it reach. */
    private static final int EXIT_PORTAL = 8;

    /** Sets a player's Landing Beacon on the ground under a landing spot, replacing their last one on this planet. */
    static BlockPos setBeacon(ServerPlayer owner, ServerLevel level, BlockPos ground) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        String dim = dim(level);
        d.beacon(owner.getUUID(), dim).ifPresent(old -> {
            if (level.isLoaded(old) && level.getBlockState(old).is(Voyage.LANDING_BEACON.get()))
                level.setBlockAndUpdate(old, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        });
        // The End's exit portal builds itself round the middle just after the first arrival, over whatever is there.
        if (level.dimension() == Level.END && Math.hypot(ground.getX(), ground.getZ()) < EXIT_PORTAL)
            ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(EXIT_PORTAL, 0, 0));
        level.setBlockAndUpdate(ground, Voyage.LANDING_BEACON.get().defaultBlockState());
        d.setBeacon(owner.getUUID(), dim, ground);
        return ground;
    }

    /** After dying on a planet you come back at your Landing Beacon there, not at a Nest in another world. */
    static void respawned(ServerPlayer p) {
        String dim = diedOn.get().remove(p.getUUID());
        if (dim == null) return;
        Optional<BlockPos> b = Voyage.Data.get(p.server).beacon(p.getUUID(), dim);
        ServerLevel level = Jumps.level(p.server, dim);
        if (b.isEmpty() || level == null) return;
        p.teleportTo(level, b.get().getX() + 0.5, b.get().getY() + 1, b.get().getZ() + 1.5, p.getYRot(), 0);
        Notify.bar(p, Notify.Tone.NOTE, "voyage.beacon.respawned");
    }

    /** Using a Landing Beacon: its owner, or anyone on their team, goes home (rule 4: riders are never stuck). */
    static void useBeacon(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<UUID> owner = d.beaconOwner(dim(level), pos);
        boolean mine = owner.map(o -> o.equals(p.getUUID()) || dev.primordia.neoforge.team.Teams.allied(p.server, o, p.getUUID())
                || Voyage.town(p).map(t -> dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t).contains(o)).orElse(false))
                .orElse(true);
        if (!mine) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.beacon.not_yours");
            return;
        }
        if (p.isPassenger()) p.stopRiding();
        sendHome(p);
        Notify.bar(p, Notify.Tone.NEWS, "voyage.beacon.home");
    }

    /** Home: above your town's Launch Pad if it has one, else your own respawn point. */
    public static void sendHome(ServerPlayer p) {
        MinecraftServer server = p.server;
        Optional<Voyage.Site> pad = Voyage.town(p).flatMap(t -> Voyage.Data.get(server).pad(t.id()));
        if (pad.isPresent()) {
            ServerLevel l = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(pad.get().dim())));
            if (l != null) {
                BlockPos at = pad.get().pos();
                p.teleportTo(l, at.getX() + 1.5, at.getY() + 1, at.getZ() + 0.5, p.getYRot(), 0);
                return;
            }
        }
        ServerLevel l = server.getLevel(p.getRespawnDimension());
        if (l == null) l = server.overworld();
        BlockPos at = p.getRespawnPosition() != null ? p.getRespawnPosition() : l.getSharedSpawnPos();
        p.teleportTo(l, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, p.getYRot(), 0);
    }

    /** The Landing Beacon: set down where you land. Your respawn point there, a shelter, and a way home. */
    public static class LandingBeaconBlock extends Block {
        public static final MapCodec<LandingBeaconBlock> CODEC = simpleCodec(LandingBeaconBlock::new);
        static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 14, 13);

        public LandingBeaconBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) useBeacon(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (r.nextInt(3) == 0)
                level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 0, 0.05, 0);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static void forTestsSetMeter(ServerPlayer p, double m) {
        meters.get().put(p.getUUID(), m);
    }

    @Nullable
    public static String forTestsDiedOn(ServerPlayer p) {
        return diedOn.get().get(p.getUUID());
    }
}

package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ToolBadges;
import dev.primordia.core.voyage.fight.WorldBreaking;
import dev.primordia.core.faction.Side;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The World breaker ({@link WorldBreaking}): fired from orbit at a planet the pilot looks at. A broken planet leaves the
 * map and can't be reached again; its files stay on disk, untouched.
 */
public final class WorldBreaker {
    private WorldBreaker() {}

    /** One shot of it, bought from an empire's Shipyard and carried in the ship's bay. */
    public static final DeferredItem<Item> CHARGE = Voyage.ITEMS.register("breaker_charge", () -> new Item(new Item.Properties().stacksTo(16).fireResistant().rarity(Rarity.EPIC)));

    /**
     * What is saved: the broken planets; and, so that nobody's work can go with one, the planets a player has changed a
     * block on, those watched for that since their first landing, and where ships were left and players logged out.
     */
    static final class Record {
        final Set<String> broken = new TreeSet<>(), built = new TreeSet<>(), watched = new TreeSet<>();
        final Map<UUID, String> ships = new HashMap<>(), asleep = new HashMap<>();

        boolean isEmpty() {
            return broken.isEmpty() && built.isEmpty() && watched.isEmpty() && ships.isEmpty() && asleep.isEmpty();
        }

        CompoundTag write() {
            CompoundTag t = new CompoundTag();
            put(t, "Broken", broken);
            put(t, "Built", built);
            put(t, "Watched", watched);
            put(t, "Ships", ships);
            put(t, "Asleep", asleep);
            return t;
        }

        private static void put(CompoundTag t, String key, Collection<String> ids) {
            if (ids.isEmpty()) return;
            ListTag l = new ListTag();
            ids.forEach(id -> l.add(StringTag.valueOf(id)));
            t.put(key, l);
        }

        private static void put(CompoundTag t, String key, Map<UUID, String> at) {
            if (at.isEmpty()) return;
            CompoundTag c = new CompoundTag();
            at.forEach((id, planet) -> c.putString(id.toString(), planet));
            t.put(key, c);
        }

        void read(CompoundTag t) {
            for (Tag x : t.getList("Broken", Tag.TAG_STRING)) broken.add(x.getAsString());
            for (Tag x : t.getList("Built", Tag.TAG_STRING)) built.add(x.getAsString());
            for (Tag x : t.getList("Watched", Tag.TAG_STRING)) watched.add(x.getAsString());
            for (String k : t.getCompound("Ships").getAllKeys()) ships.put(UUID.fromString(k), t.getCompound("Ships").getString(k));
            for (String k : t.getCompound("Asleep").getAllKeys()) asleep.put(UUID.fromString(k), t.getCompound("Asleep").getString(k));
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> { if (!e.isCanceled() && e.getEntity() instanceof Player) built(e.getLevel()); });
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> { if (!e.isCanceled()) built(e.getLevel()); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (!e.isCanceled() && !e.getItemStack().isEmpty()) built(e.getLevel()); }); // a bucket, a painting, a boat
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent e) -> {
            if (e.getEntity() instanceof ShipEntity s && s.owner() != null && e.getLevel() instanceof PlanetLevel level && s.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK)
                mark(level.getServer(), r -> r.ships.put(s.getUUID(), id(level)));
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getEntity() instanceof ShipEntity s && s.owner() != null && e.getLevel() instanceof ServerLevel level && of(level.getServer()).ships.containsKey(s.getUUID()))
                mark(level.getServer(), r -> r.ships.remove(s.getUUID()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.level() instanceof PlanetLevel level) mark(p.server, r -> r.asleep.put(p.getUUID(), id(level)));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && of(p.server).asleep.containsKey(p.getUUID())) mark(p.server, r -> r.asleep.remove(p.getUUID()));
        });
    }

    private static String id(PlanetLevel level) {
        return level.dimension().location().toString();
    }

    private static Record of(MinecraftServer server) {
        return Voyage.Data.get(server).breaker;
    }

    private static void mark(MinecraftServer server, java.util.function.Consumer<Record> how) {
        Voyage.Data d = Voyage.Data.get(server);
        how.accept(d.breaker);
        d.setDirty();
    }

    /** A player changed something on a planet: it is never broken. */
    public static void built(net.minecraft.world.level.LevelAccessor in) {
        if (in instanceof PlanetLevel level && !of(level.getServer()).built.contains(id(level))) mark(level.getServer(), r -> r.built.add(id(level)));
    }

    /** A planet is landed on for the first time: from here on it is known what players change there. */
    static void watch(MinecraftServer server, String planet) {
        mark(server, r -> r.watched.add(planet));
    }

    // ---- what is gone -----------------------------------------------------------------------------------------

    public static boolean broken(MinecraftServer server, String planet) {
        return of(server).broken.contains(planet);
    }

    /** Which of a star's planets are gone, by their index. */
    public static Set<Integer> gone(MinecraftServer server, int star) {
        Set<Integer> out = new HashSet<>();
        for (String id : of(server).broken) PlanetId.ofDimension(id).filter(x -> StarPlanets.star(x).orElse(-1) == star).ifPresent(x -> out.add(x.index()));
        return out;
    }

    /** Which planets are gone, by star. */
    public static Map<Integer, Set<Integer>> gone(MinecraftServer server) {
        Map<Integer, Set<Integer>> out = new HashMap<>();
        for (String id : of(server).broken) PlanetId.ofDimension(id).ifPresent(x -> StarPlanets.star(x).ifPresent(s -> out.computeIfAbsent(s, k -> new HashSet<>()).add(x.index())));
        return out;
    }

    /** The stars whose world to live on is gone: no empire settles there. */
    static Set<Integer> bare(MinecraftServer server) {
        Set<Integer> out = new TreeSet<>();
        gone(server).forEach((star, planets) -> {
            if (Galaxies.galaxy(server).star(star).filter(x -> planets.contains(EmpireLand.raisedPlanet(x))).isPresent()) out.add(star);
        });
        return out;
    }

    // ---- buying a charge --------------------------------------------------------------------------------------

    static boolean open(ServerPlayer p) {
        return PrimordiaConfig.get(PrimordiaConfig.WORLD_BREAKER) && ToolBadges.open(WorldBreaking.BADGES, b -> Deeds.tier(p.server, p.getUUID(), b));
    }

    /** Why an empire won't sell one now, or empty. */
    static Optional<String> saleRefusal(ServerPlayer p, UUID town, String empire) {
        if (Empires.relation(p.server, town, empire).stance() == dev.primordia.core.faction.Stance.WAR) return Optional.of("not_now");
        return Money.reach(p, town) < WorldBreaking.PRICE ? Optional.of("no_money") : Optional.empty();
    }

    /** Buys one, for a pilot whose badges open the breaker. */
    static boolean buy(ServerPlayer p, UUID town, String empireId, Empire e) {
        if (!open(p) || e.core() || saleRefusal(p, town, empireId).isPresent() || !Money.payForTown(p, town, WorldBreaking.PRICE, MoneyRules.BREAKER)) return false;
        Empires.give(p, CHARGE.get(), 1);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.breaker.bought", e.name());
        return true;
    }

    // ---- aiming and charging ----------------------------------------------------------------------------------

    /** A breaker charging: the planet it is aimed at, where the ship was and how whole, and when it began. */
    record Charge(int star, SystemLayout.Body planet, Vec3 from, float health, long since) {}

    /** The ball a player looks at from their seat, in reach. */
    private static Optional<SystemLayout.Body> aimed(ServerPlayer p, Star star) {
        Vec3 e = p.getEyePosition(), l = p.getViewVector(1f);
        SystemLayout.Body best = null;
        double near = WorldBreaking.RANGE;
        for (SystemLayout.Body b : Deep.bodies(p.server, star)) {
            double at = WorldBreaking.meets(e.x, e.y, e.z, l.x, l.y, l.z, b.x(), b.y(), b.z(), b.radius());
            if (at >= 0 && at < near) {
                near = at;
                best = b;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Why this pilot may not break this planet, as the end of a message's key, or empty. */
    static Optional<String> refusal(ServerPlayer p, int star, SystemLayout.Body b) {
        MinecraftServer server = p.server;
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return Optional.of("no_town");
        String planet = b.id();
        boolean made = b.kind() == SystemLayout.Kind.GENERATED && dev.primordia.core.galaxy.HiddenHome.star(Galaxies.galaxy(server)) != star;
        PlanetId id = PlanetId.ofDimension(planet).orElse(null);
        if (!made || id == null) return Optional.of("story");
        Record r = of(server);
        boolean kept = RuntimePlanets.recipe(server, planet).isPresent();
        ServerLevel level = server.getLevel(RuntimePlanets.key(id));
        boolean someone = r.asleep.containsValue(planet) || r.ships.containsValue(planet) || level != null && (!level.players().isEmpty() || Interiors.shipIn(level)
                || !level.getEntities(Voyage.SHIP.get(), s -> s.owner() != null).isEmpty());
        for (ServerPlayer o : server.getPlayerList().getPlayers()) someone |= o.isDeadOrDying() && o.getRespawnDimension().location().toString().equals(planet);
        String holder = EmpireRealms.land(server).get(star), empire = EmpireRealms.empireAt(server, star, town.id()).orElse(null);
        boolean anothers = holder != null && holder.startsWith(EmpireLand.TOWN) && !holder.equals(EmpireLand.TOWN + town.id());
        Optional<String> barred = empire == null ? Optional.empty() : StarWars.barred(server, planet, town.id(), empire).map(k -> k.substring("voyage.star_war.".length()));
        if (barred.isEmpty() && StarWars.anothersColony(server, planet, town.id())) barred = Optional.of("star_colony");
        if (barred.isEmpty() && Adventures.up(server, planet)) barred = Optional.of("adventure");
        if (barred.isEmpty() && Jobs.wanted(server, town.id(), planet)) barred = Optional.of("job");
        return WorldBreaking.refusal(new WorldBreaking.Target(PrimordiaConfig.get(PrimordiaConfig.WORLD_BREAKER), true, !Climates.colonies(server, planet).isEmpty(),
                !RuntimePlanets.claimed(server, id).isEmpty() || Sanctuaries.is(server, planet), r.built.contains(planet) || kept && !r.watched.contains(planet), someone, anothers,
                empire == null || StarWars.atWar(server, town.id(), empire), barred));
    }

    private static int slot(ShipEntity ship) {
        for (int i = 0; i < ship.bay().getContainerSize(); i++) if (ship.bay().getItem(i).is(CHARGE.get())) return i;
        return -1;
    }

    @Nullable
    private static Charge no(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.breaker." + why, args);
        return null;
    }

    /** The trigger is pulled: it charges at the planet the pilot looks at, or says why not. */
    @Nullable
    static Charge start(ServerPlayer p, ShipEntity ship) {
        if (ship.getControllingPassenger() != p) return no(p, "pilot");
        if (!dev.primordia.core.voyage.ShipMesh.onHardpoint(ship.design(), ShipPart.WORLD_BREAKER)) return no(p, "hardpoint");
        Star star = Deep.is(ship.level()) ? Deep.systemOf(ship.level(), ship.position()).orElse(null) : null;
        if (star == null) return no(p, "orbit");
        SystemLayout.Body b = aimed(p, star).orElse(null);
        if (b == null) return no(p, "aim", (int) WorldBreaking.RANGE);
        Optional<String> why = refusal(p, star.address(), b);
        if (why.isPresent()) return no(p, why.get());
        if (slot(ship) < 0) return no(p, "no_charge");
        String name = name(p.server, b);
        for (ServerPlayer o : here(p.server, star.address())) Notify.chat(o, Notify.Tone.DANGER, "voyage.breaker.charging", p.getGameProfile().getName(), name);
        return new Charge(star.address(), b, ship.position(), ship.getHealth(), ship.level().getGameTime());
    }

    /** One tick of charging. False ends it, whether it fired or not. */
    static boolean work(ServerLevel level, ShipEntity ship, ServerPlayer p, Charge c) {
        long t = level.getGameTime() - c.since();
        if (ship.getHealth() < c.health()) return no(p, "hit") != null;
        if (ship.position().distanceTo(c.from()) > WorldBreaking.DRIFT) return no(p, "moved") != null;
        Star star = Galaxies.galaxy(p.server).star(c.star()).orElseThrow();
        if (t % 10 == 0) {
            if (aimed(p, star).filter(b -> b.id().equals(c.planet().id())).isEmpty()) return no(p, "lost") != null;
            Optional<String> why = refusal(p, c.star(), c.planet());
            if (why.isPresent()) return no(p, why.get()) != null;
        }
        if (t % 2 == 0) {
            Vec3 from = ship.muzzle(ShipPart.WORLD_BREAKER), to = new Vec3(c.planet().x(), c.planet().y(), c.planet().z());
            to = to.add(from.subtract(to).normalize().scale(c.planet().radius()));
            for (int i = 0; i <= 24; i++) show(level, ParticleTypes.SONIC_BOOM, from.lerp(to, i / 24.0), 1, 0);
        }
        if (t % 20 == 0) {
            sound(p.server, c.star(), SoundEvents.WARDEN_SONIC_CHARGE, 0.6f + t / (float) WorldBreaking.CHARGE);
            Notify.bar(p, Notify.Tone.DANGER, "voyage.breaker.count", (WorldBreaking.CHARGE - t) / 20);
        }
        if (t < WorldBreaking.CHARGE) return true;
        int slot = slot(ship);
        if (slot < 0) return no(p, "no_charge") != null;
        ship.bay().removeItem(slot, 1);
        ShipTools.spend(ship, ShipPart.WORLD_BREAKER);
        end(p, star, c.planet());
        return false;
    }

    private static String name(MinecraftServer server, SystemLayout.Body b) {
        return Landings.rolled(server, b.id()).map(PlanetRecipe::name).orElse(b.name());
    }

    private static List<ServerPlayer> here(MinecraftServer server, int star) {
        return server.getPlayerList().getPlayers().stream().filter(o -> Deep.systemOf(o).filter(s -> s.address() == star).isPresent()).toList();
    }

    /** Seen by everyone in the level, however far off. */
    private static void show(ServerLevel level, ParticleOptions what, Vec3 at, int n, double spread) {
        for (ServerPlayer o : level.players()) level.sendParticles(o, what, true, at.x, at.y, at.z, n, spread, spread, spread, 0);
    }

    /** Heard by everyone in the system as if beside them. */
    private static void sound(MinecraftServer server, int star, SoundEvent s, float pitch) {
        for (ServerPlayer o : here(server, star)) o.playNotifySound(s, SoundSource.PLAYERS, 1f, pitch);
    }

    // ---- the end of a planet ----------------------------------------------------------------------------------

    /** The planet is gone: from the map, from its empire, and from everyone's lists of where to go. */
    private static void end(ServerPlayer p, Star star, SystemLayout.Body b) {
        MinecraftServer server = p.server;
        String planet = b.id(), name = name(server, b);
        UUID town = Voyage.town(p).map(Town::id).orElseThrow();
        BlockState rock = Landings.rolled(server, planet).map(r -> ResourceLocation.tryParse(r.palette().rock())).flatMap(BuiltInRegistries.BLOCK::getOptional).orElse(Blocks.STONE).defaultBlockState();
        boolean lived = StarWars.living(server, star).filter(planet::equals).isPresent();
        String empire = EmpireRealms.empireAt(server, star.address(), town).orElse(null);
        mark(server, r -> r.broken.add(planet));
        // An empire that lost the world its people lived on has lost the star.
        if (lived && empire != null) StarWars.lost(server, town, star.address(), planet, empire);
        PlanetPeoples.forget(server, planet);
        Sicknesses.forget(server, planet);
        Voyage.Data d = Voyage.Data.get(server);
        d.climates.remove(planet);
        d.beacons.values().forEach(m -> m.remove(planet));
        d.setDirty();
        Jobs.withdraw(server, planet);
        PlanetId.ofDimension(planet).ifPresent(id -> RuntimePlanets.unload(server, id));
        Deep.changed(server, star);

        ServerLevel level = p.serverLevel();
        Vec3 middle = new Vec3(b.x(), b.y(), b.z());
        show(level, ParticleTypes.EXPLOSION_EMITTER, middle, 60, b.radius() / 2);
        show(level, ParticleTypes.FLASH, middle, 12, b.radius() / 3);
        sound(server, star.address(), SoundEvents.DRAGON_FIREBALL_EXPLODE, 0.5f);
        sound(server, star.address(), SoundEvents.GENERIC_EXPLODE.value(), 0.5f);
        for (WorldBreaking.Lump l : WorldBreaking.rubble(b.radius(), b.seed())) lump(level, BlockPos.containing(middle).offset(l.x(), l.y(), l.z()), l.radius(), rock);
        for (ServerPlayer o : here(server, star.address())) Notify.chat(o, Notify.Tone.DANGER, "voyage.breaker.broken", p.getGameProfile().getName(), name);

        // Every empire near enough that knows the town hears of it; the Gloam are glad.
        Set<String> heard = new TreeSet<>();
        EmpireRealms.land(server).forEach((a, holder) -> {
            if (!holder.startsWith(EmpireLand.TOWN) && Galaxies.galaxy(server).star(a).filter(s -> s.distance(star) <= WorldBreaking.HEARD).isPresent()) heard.add(holder);
        });
        if (empire != null) heard.add(empire);
        Empires.core().ifPresent(c -> heard.add(c.getKey()));
        for (String e : heard) if (Relations.ledger(server).known(Side.town(town), Empire.side(e))) Standing.feel(server, town, e, EmpireDeeds.USED_GREAT_WEAPON, 1, p);
    }

    private static void lump(ServerLevel level, BlockPos at, int radius, BlockState rock) {
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-radius, -radius, -radius), at.offset(radius, radius, radius)))
            if (q.distSqr(at) <= radius * radius + 0.5 && !level.isOutsideBuildHeight(q) && level.isEmptyBlock(q)) level.setBlock(q, rock, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<String> forTestsRefusal(ServerPlayer p, Star star, String planet) {
        return refusal(p, star.address(), Deep.layout(p.server, star).body(planet).orElseThrow());
    }

    /** As if the breaker had charged and fired. */
    public static void forTestsBreak(ServerPlayer p, Star star, String planet) {
        end(p, star, Deep.layout(p.server, star).body(planet).orElseThrow());
    }

    public static void forTestsMend(MinecraftServer server, Star star, String planet) {
        mark(server, r -> { r.broken.remove(planet); r.built.remove(planet); r.watched.remove(planet); });
        Deep.changed(server, star);
    }

    public static void forTestsWatch(MinecraftServer server, String planet) {
        watch(server, planet);
    }

    public static void forTestsAsleep(MinecraftServer server, UUID player, String planet) {
        mark(server, r -> { if (planet.isEmpty()) r.asleep.remove(player); else r.asleep.put(player, planet); });
    }

    /** What is saved, read and written once more. */
    public static CompoundTag forTestsSaved(CompoundTag t) {
        Record r = new Record();
        r.read(t);
        return r.write();
    }

    public static CompoundTag forTestsSave(MinecraftServer server) {
        return of(server).write();
    }
}

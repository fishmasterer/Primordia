package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Cheer;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

/**
 * Robbery on the trade routes (trade-risk-design.md): at dawn a hostile rival may stop one of your Market's caravans
 * and hold its crate at a spot on the road. Clear the robbers there by the next dawn and the crate goes through;
 * otherwise it is lost. Waystations guard a route from robbery altogether.
 */
public final class Robbery {
    private Robbery() {}

    static final String TAG = "PrimordiaRobber";
    static final int SECOND = 20;

    /** A held caravan: the route's city, who robbed it, the crate, where, and the day it was stopped. */
    public record Ambush(UUID city, UUID robber, String robberName, String item, String dim, int x, int z, long day) {}

    public static final class Data extends SavedData {
        static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<UUID, Ambush> ambushes = new LinkedHashMap<>();
        /** Robberies by key "town city robber". */
        final Map<String, Integer> robbed = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_robbery");
        }

        public Optional<Ambush> of(UUID town) {
            return Optional.ofNullable(ambushes.get(town));
        }

        static String key(UUID town, UUID city, UUID robber) {
            return town + " " + city + " " + robber;
        }

        public int robbed(UUID town, UUID city, UUID robber) {
            return robbed.getOrDefault(key(town, city, robber), 0);
        }

        public void forgetTown(UUID town) {
            boolean a = ambushes.remove(town) != null;
            boolean b = robbed.keySet().removeIf(k -> k.startsWith(town + " "));
            if (a || b) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            ambushes.forEach((town, a) -> {
                CompoundTag e = new CompoundTag();
                e.putUUID("Town", town);
                e.putUUID("City", a.city());
                e.putUUID("Robber", a.robber());
                e.putString("RobberName", a.robberName());
                e.putString("Item", a.item());
                e.putString("Dim", a.dim());
                e.putInt("X", a.x());
                e.putInt("Z", a.z());
                e.putLong("Day", a.day());
                list.add(e);
            });
            tag.put("Ambushes", list);
            CompoundTag r = new CompoundTag();
            robbed.forEach(r::putInt);
            tag.put("Robbed", r);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.ROBBERY);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.ROBBERY);
            Data d = new Data();
            for (Tag t : tag.getList("Ambushes", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.ambushes.put(e.getUUID("Town"), new Ambush(e.getUUID("City"), e.getUUID("Robber"), e.getString("RobberName"),
                        e.getString("Item"), e.getString("Dim"), e.getInt("X"), e.getInt("Z"), e.getLong("Day")));
            }
            CompoundTag r = tag.getCompound("Robbed");
            for (String k : r.getAllKeys()) d.robbed.put(k, r.getInt(k));
            return d;
        }
    }

    /** The robbers standing at each town's ambush now (in memory: an unloaded one comes back when a member does). */
    private static final Map<UUID, List<CreatureEntity>> standing = new HashMap<>();
    private static final Set<UUID> ours = new HashSet<>();
    /** Lets a game test rob on a world where hostile events are off, with a fixed roll. */
    public static boolean forTestsForce;

    public static void register() {
        WorldClock.every(SECOND, Robbery::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // A robber saved with its chunk comes back fresh when a member returns, not from the save.
            if (!e.getLevel().isClientSide() && isRobber(e.getEntity()) && !ours.contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> { standing.clear(); ours.clear(); });
    }

    public static boolean isRobber(Entity e) {
        return e.getPersistentData().getBoolean(TAG);
    }

    /** Whether a route's caravan is held today: its crews carry nothing until the ambush is settled. */
    public static boolean holds(MinecraftServer server, UUID town, UUID city) {
        return Data.get(server).of(town).filter(a -> a.city().equals(city)).isPresent();
    }

    // ---- dawn ---------------------------------------------------------------------------------------------------

    /**
     * Before the crews set out: yesterday's unsettled ambush is lost, then a hostile rival may stop one caravan,
     * taking its crate out of the Market's stores.
     */
    static void dawn(MinecraftServer server, Town town, List<Container> stores) {
        Data data = Data.get(server);
        long today = WorldClock.day(server);
        Optional<Ambush> old = data.of(town.id());
        if (old.isPresent() && old.get().day() < today) lost(server, town, old.get());
        clearGuarded(server, town);
        if (data.of(town.id()).isPresent() || stores.isEmpty()) return;
        if (!forTestsForce && !TownRaids.enabled(server)) return;
        Optional<RivalCity> robber = TownRaids.raider(server, town);
        if (robber.isEmpty()) return;
        RivalCityData cities = RivalCityData.get(server);
        List<RivalCity> routes = new ArrayList<>();
        for (UUID id : cities.atlas(town.id())) {
            Optional<RivalCity> c = cities.get(id);
            if (c.isEmpty() || id.equals(robber.get().id()) || !c.get().placed() || !TradeRoutes.isOpen(server, id, town.id())) continue;
            if (Waystations.gap(server, town, c.get()).isEmpty()) continue;
            routes.add(c.get());
        }
        if (routes.isEmpty()) return;
        var rng = server.overworld().getRandom();
        RivalCity c = routes.get(rng.nextInt(routes.size()));
        double roll = forTestsForce ? 0 : rng.nextDouble();
        if (!RobberyRules.robs(TradeRoutes.grade(server, c.id(), town), TradeRoutes.nether(server, c.id(), town.id()), roll)) return;
        if (TradeRoute.left(TradeRoutes.grade(server, c.id(), town), TradeRoutes.doneToday(server, c.id(), town.id())) <= 0) return;
        Optional<String> item = TradeRoutes.pick(stores, c.wants());
        if (item.isEmpty()) return;
        TradeRoutes.take(stores, item.get(), TradeRoute.CRATE);
        mark(server, town, c, robber.get(), item.get(), today, null);
    }

    static Ambush mark(MinecraftServer server, Town town, RivalCity c, RivalCity robber, String item, long today, BlockPos spot) {
        // On a Nether road the ambush is set in the Nether, where the fight is harder.
        boolean nether = spot == null && TradeRoutes.nether(server, c.id(), town.id());
        BlockPos at = spot != null ? spot : Waystations.point(server, town, c,
                Waystations.gap(server, town, c).orElse(Waystations.length(server, town, c) / 2));
        Ambush a = new Ambush(c.id(), robber.id(), robber.name(), item, nether ? Waystations.roadDim(server, town, c) : town.hall().dim(),
                at.getX(), at.getZ(), today);
        Data d = Data.get(server);
        d.ambushes.put(town.id(), a);
        d.setDirty();
        tell(server, town, Component.literal("Robbers from " + robber.name() + " lie in wait on the " + (nether ? "Nether road" : "road")
                + " to " + c.name() + ", near " + at.getX() + ", " + at.getZ() + (nether ? " in the Nether" : "") + ", with your caravan's crate of " + name(item) + ". Clear them by dawn and it goes through.")
                .withStyle(ChatFormatting.RED));
        return a;
    }

    /** Unsettled by dawn: the crate is lost, and the robber's count on this route goes up. */
    static void lost(MinecraftServer server, Town town, Ambush a) {
        Data d = Data.get(server);
        d.ambushes.remove(town.id());
        despawn(town.id());
        String key = Data.key(town.id(), a.city(), a.robber());
        int n = d.robbed.getOrDefault(key, 0) + 1;
        d.robbed.put(key, n);
        d.setDirty();
        String city = RivalCityData.get(server).get(a.city()).map(RivalCity::name).orElse("the city");
        tell(server, town, Component.literal(a.robberName() + "'s robbers carried off the crate of " + name(a.item()) + " bound for " + city
                + (RobberyRules.red(n) ? ". The road to " + city + " is red: they have robbed it " + n + " times. A Waystation near "
                        + a.x() + ", " + a.z() + (a.dim().equals(net.minecraft.world.level.Level.NETHER.location().toString()) ? " in the Nether" : "")
                        + " would guard it." : ".")).withStyle(ChatFormatting.RED));
    }

    /** A route guarded end to end is no longer red. */
    static void clearGuarded(MinecraftServer server, Town town) {
        Data d = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        boolean changed = d.robbed.keySet().removeIf(k -> {
            String[] p = k.split(" ");
            if (!p[0].equals(town.id().toString())) return false;
            Optional<RivalCity> c = cities.get(UUID.fromString(p[1]));
            return c.isEmpty() || Waystations.gap(server, town, c.get()).isEmpty();
        });
        if (changed) d.setDirty();
    }

    // ---- the ambush ---------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        Data d = Data.get(server);
        for (Map.Entry<UUID, Ambush> e : List.copyOf(d.ambushes.entrySet())) {
            Optional<Town> t = TownSavedData.get(server).get(e.getKey());
            if (t.isEmpty()) { d.ambushes.remove(e.getKey()); d.setDirty(); despawn(e.getKey()); continue; }
            step(server, t.get(), e.getValue());
        }
    }

    static void step(MinecraftServer server, Town town, Ambush a) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                ResourceLocation.parse(a.dim())));
        if (level == null) return;
        BlockPos spot = new BlockPos(a.x(), 0, a.z());
        List<CreatureEntity> robbers = standing.get(town.id());
        if (robbers == null) {
            if (near(server, level, town, spot).isEmpty() || !level.isLoaded(spot)) return;
            spawn(level, town, a);
            return;
        }
        boolean gone = false, killed = true;
        List<CreatureEntity> alive = new ArrayList<>();
        for (CreatureEntity c : robbers) {
            if (c.isAlive() && !c.isRemoved()) alive.add(c);
            else if (c.getRemovalReason() != null && c.getRemovalReason() != Entity.RemovalReason.KILLED) gone = true;
        }
        if (alive.isEmpty() && !gone) { cleared(server, level, town, a); return; }
        if (alive.isEmpty()) { despawn(town.id()); return; } // unloaded: they wait for a member to come back
        for (CreatureEntity c : alive) {
            LivingEntity target = c.getTarget();
            if (target == null || !target.isAlive() || !TownRaids.foe(server, town, target)) {
                LivingEntity best = null;
                for (LivingEntity f : level.getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(16), f -> TownRaids.foe(server, town, f)))
                    if (best == null || f.distanceToSqr(c) < best.distanceToSqr(c)) best = f;
                c.setTarget(best);
                if (best == null && c.getNavigation().isDone() && c.blockPosition().distSqr(new BlockPos(a.x(), c.getBlockY(), a.z())) > 64)
                    c.getNavigation().moveTo(a.x() + 0.5, c.getY(), a.z() + 0.5, 1.0);
            }
        }
    }

    static List<ServerPlayer> near(MinecraftServer server, ServerLevel level, Town town, BlockPos spot) {
        List<UUID> members = RivalCities.members(server, town);
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator()
                    && Math.hypot(p.getX() - spot.getX(), p.getZ() - spot.getZ()) <= RobberyRules.SPRING) out.add(p);
        return out;
    }

    static void spawn(ServerLevel level, Town town, Ambush a) {
        Optional<RivalCity> robber = RivalCityData.get(level.getServer()).get(a.robber());
        Optional<Genome> body = robber.flatMap(r -> SpeciesRegistry.get(level.getServer()).find(r.species()).map(s -> s.body()));
        List<CreatureEntity> out = new ArrayList<>();
        standing.put(town.id(), out);
        if (body.isEmpty()) return; // nobody to fight: cleared at the next step
        var rng = level.getRandom();
        int n = RobberyRules.raiders(rng.nextDouble());
        for (int i = 0; i < n; i++) {
            double angle = rng.nextDouble() * Math.PI * 2, dist = 3 + rng.nextDouble() * 4;
            int x = a.x() + (int) Math.round(Math.cos(angle) * dist), z = a.z() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            int y = level.dimensionType().hasCeiling()
                    ? dev.primordia.neoforge.tribe.NetherCamps.floorNear(level, x, z, 64, 40).orElse(-999)
                    : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y == -999) continue;
            CreatureEntity e = Primordia.CREATURE.get().create(level);
            if (e == null) continue;
            e.setGenome(body.get());
            e.moveTo(x + 0.5, y, z + 0.5, rng.nextFloat() * 360, 0);
            e.setGroupOwner(Owner.settlement(a.robber()));
            e.setPersistenceRequired();
            e.getPersistentData().putBoolean(TAG, true);
            e.setCustomName(Component.literal(a.robberName() + " robber").withStyle(ChatFormatting.RED));
            ours.add(e.getUUID());
            if (!level.addFreshEntity(e)) { ours.remove(e.getUUID()); continue; }
            e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
            out.add(e);
        }
        level.playSound(null, new BlockPos(a.x(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.x(), a.z()), a.z()),
                PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 3, 1.3f);
        tell(level.getServer(), town, Component.literal("Ambush! " + out.size() + " robbers from " + a.robberName() + " hold your crate.")
                .withStyle(ChatFormatting.RED));
    }

    /** Every robber is down: the crate goes on to the city, and the members there get cheer. */
    static void cleared(MinecraftServer server, ServerLevel level, Town town, Ambush a) {
        Data d = Data.get(server);
        d.ambushes.remove(town.id());
        d.setDirty();
        despawn(town.id());
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.x(), a.z());
        BlockPos at = new BlockPos(a.x(), y, a.z());
        Optional<RivalCity> c = RivalCityData.get(server).get(a.city());
        String city = c.map(RivalCity::name).orElse("the city");
        Optional<TradeRoutes.Delivered> got = TradeRoutes.deliver(server, a.city(), town, a.item());
        if (got.isPresent()) {
            tell(server, town, Component.literal("The robbers are beaten: the crate of " + name(a.item()) + " reached " + city
                    + ", loyalty +" + got.get().loyaltyGained() + ".").withStyle(ChatFormatting.GOLD));
        } else {
            // The road carried all it could today (or the route closed): the crate is yours to take back.
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(a.item()))
                    .ifPresent(i -> Block.popResource(level, at, new ItemStack(i, TradeRoute.CRATE)));
            tell(server, town, Component.literal("The robbers are beaten. The crate of " + name(a.item()) + " lies on the road near "
                    + a.x() + ", " + a.z() + ": " + city + " can take no more today.").withStyle(ChatFormatting.GOLD));
        }
        Cheer.dropForMembers(level, town, at, RobberyRules.CHEER, RobberyRules.SPRING);
    }

    static void despawn(UUID town) {
        List<CreatureEntity> robbers = standing.remove(town);
        if (robbers == null) return;
        for (CreatureEntity c : robbers) {
            ours.remove(c.getUUID());
            if (c.isAlive() && !c.isRemoved()) c.discard();
        }
    }

    // ---- telling ------------------------------------------------------------------------------------------------

    static void tell(MinecraftServer server, Town town, Component text) {
        for (UUID id : RivalCities.members(server, town)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) p.sendSystemMessage(text);
        }
    }

    static String name(String item) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(item)).map(i -> new ItemStack(i).getHoverName().getString()).orElse(item);
    }

    /** The town ledger's line: the ambush waiting, and any red roads. Empty when the roads are quiet. */
    public static Optional<String> line(MinecraftServer server, Town town) {
        Data d = Data.get(server);
        RivalCityData cities = RivalCityData.get(server);
        List<String> parts = new ArrayList<>();
        d.of(town.id()).ifPresent(a -> parts.add("Robbers from " + a.robberName() + " hold a crate on the road to "
                + cities.get(a.city()).map(RivalCity::name).orElse("a city") + " near " + a.x() + ", " + a.z()
                + (a.dim().equals(net.minecraft.world.level.Level.NETHER.location().toString()) ? " in the Nether" : "")));
        d.robbed.forEach((k, n) -> {
            String[] p = k.split(" ");
            if (!p[0].equals(town.id().toString()) || !RobberyRules.red(n)) return;
            Optional<RivalCity> c = cities.get(UUID.fromString(p[1]));
            OptionalDouble gap = c.map(x -> Waystations.gap(server, town, x)).orElse(OptionalDouble.empty());
            if (c.isEmpty() || gap.isEmpty()) return;
            BlockPos at = Waystations.point(server, town, c.get(), gap.getAsDouble());
            boolean nether = TradeRoutes.nether(server, c.get().id(), town.id());
            parts.add("The " + (nether ? "Nether road" : "road") + " to " + c.get().name() + " is red (robbed " + n + " times): a Waystation near "
                    + at.getX() + ", " + at.getZ() + (nether ? " in the Nether" : "") + " would guard it");
        });
        return parts.isEmpty() ? Optional.empty() : Optional.of(String.join(". ", parts));
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    public static void forTestsDawn(MinecraftServer server, Town town, List<Container> stores) { dawn(server, town, stores); }

    public static Ambush forTestsMark(MinecraftServer server, Town town, RivalCity c, RivalCity robber, String item, BlockPos at) {
        Data.get(server).ambushes.remove(town.id());
        return mark(server, town, c, robber, item, WorldClock.day(server), at);
    }

    public static void forTestsStep(MinecraftServer server, Town town) {
        Data.get(server).of(town.id()).ifPresent(a -> step(server, town, a));
    }

    public static List<CreatureEntity> forTestsRobbers(UUID town) {
        return standing.getOrDefault(town, Collections.emptyList());
    }

    public static void forTestsForget(MinecraftServer server, UUID town) {
        despawn(town);
        Data.get(server).forgetTown(town);
    }
}

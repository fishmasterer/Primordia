package dev.primordia.neoforge.civ.influence;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.ImpressEncounter;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Visitors (win-routes 3.2): each day every rival city in range sends 1 to 3 of its creatures to walk your town. They
 * come only while a member is in town, at most {@link InfluenceRules#MAX_VISITORS_SHOWN} at once, and they are never
 * saved: a visitor left over from a restart is turned away. A visitor that eats at a Granary or Market, sees a Temple
 * and isn't hurt goes home impressed; greeting it with a display it likes doubles what it is worth.
 */
public final class Visitors {
    private Visitors() {}

    public static final String TAG = "primordia_visitor_of";
    /** A member this close to the Hall counts as being in town. */
    public static final int IN_TOWN = 64;
    /** A visitor this close to a building's centre has used it. */
    public static final int NEAR_BUILDING = 5;
    static final int TICK = 20;

    /** One visitor's walk. */
    public static final class Walk {
        public final UUID town, city;
        public final long leaves;
        public boolean ate, saw, hurt, greeted;

        Walk(UUID town, UUID city, long leaves) {
            this.town = town;
            this.city = city;
            this.leaves = leaves;
        }

        public InfluenceRules.Visit visit() {
            return new InfluenceRules.Visit(ate, saw, hurt, greeted);
        }
    }

    /** town → city → visitors still to come today. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<UUID, Integer>>> queue = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: today's visitors still to come; a restart only skips a day's walk-ins
    /** town/city/day keys already told that visitors came. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<String>> told = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashSet<>()); // memory-only: which arrivals were announced, at most one repeat after a restart
    /** visitor entity → its walk. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Walk>> walking = dev.primordia.neoforge.util.ServerScoped.of(() -> new LinkedHashMap<>()); // memory-only: visitor entities walking in now, they don't persist

    static void register() {
        WorldClock.every(TICK, Visitors::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().hasUUID(TAG) && !walking.get().containsKey(e.getEntity().getUUID()))
                e.setCanceled(true);
        });
        // Visitors are protected (research 8 fix 5): nobody may strike them. Anything else that hurts one spoils its visit.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            Walk w = walking.get().get(e.getEntity().getUUID());
            if (w == null) return;
            if (e.getSource().getEntity() instanceof Player) { e.setCanceled(true); return; }
            w.hurt = true;
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            queue.get().clear();
            walking.get().clear();
            told.get().clear();
        });
    }

    public static boolean isVisitor(Entity e) {
        return e.getPersistentData().hasUUID(TAG);
    }

    /** The walk of a visitor entity, for tests. */
    public static Optional<Walk> walk(Entity e) {
        return Optional.ofNullable(walking.get().get(e.getUUID()));
    }

    static void clearQueue(UUID town) {
        queue.get().remove(town);
    }

    static void queue(UUID town, UUID city, int n) {
        if (n > 0) queue.get().computeIfAbsent(town, k -> new LinkedHashMap<>()).merge(city, n, Integer::sum);
    }

    /** Visitors still to come today to a town. */
    public static int queued(UUID town) {
        int n = 0;
        for (int v : queue.get().getOrDefault(town, Map.of()).values()) n += v;
        return n;
    }

    /** Visitors walking a town now. */
    public static List<CreatureEntity> walkingIn(MinecraftServer server, UUID town) {
        List<CreatureEntity> out = new ArrayList<>();
        for (var e : walking.get().entrySet()) {
            if (!e.getValue().town.equals(town)) continue;
            Entity en = find(server, e.getKey());
            if (en instanceof CreatureEntity c) out.add(c);
        }
        return out;
    }

    // ---- the tick ---------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!Influence.enabled()) return;
        long now = server.overworld().getGameTime();
        // Walks under way.
        for (var it = new ArrayList<>(walking.get().entrySet()).iterator(); it.hasNext(); ) {
            var e = it.next();
            Entity en = find(server, e.getKey());
            if (!(en instanceof CreatureEntity c) || !c.isAlive()) { walking.get().remove(e.getKey()); continue; }
            Optional<Town> t = TownSavedData.get(server).get(e.getValue().town);
            if (t.isEmpty()) { c.discard(); walking.get().remove(e.getKey()); continue; }
            step(server, t.get(), c, e.getValue(), now);
        }
        // New arrivals, only while someone is in town.
        for (Town t : TownSavedData.get(server).all()) {
            Map<UUID, Integer> q = queue.get().get(t.id());
            if (q == null || q.isEmpty()) continue;
            Optional<ServerLevel> level = level(server, t);
            if (level.isEmpty() || !memberInTown(server, t)) continue;
            if (walkingIn(server, t.id()).size() >= InfluenceRules.MAX_VISITORS_SHOWN) continue;
            UUID city = q.keySet().iterator().next();
            int left = q.get(city) - 1;
            if (left <= 0) q.remove(city); else q.put(city, left);
            RivalCityData.get(server).get(city).ifPresent(c -> {
                // The first visitor of a city each day says what visitors are for (0.24 playtest: nothing told you).
                if (arrive(level.get(), t, c, now) != null && told.get().add(t.id() + "/" + city + "/" + now / 24000L))
                    Influence.tell(server, t, Notify.text("civ.visitors.arrived", c.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
            });
        }
    }

    static Optional<ServerLevel> level(MinecraftServer server, Town t) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim()))));
    }

    static boolean memberInTown(MinecraftServer server, Town t) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && p.level().dimension().location().toString().equals(t.hall().dim())
                    && Math.hypot(p.getX() - t.hall().x(), p.getZ() - t.hall().z()) <= IN_TOWN) return true;
        }
        return false;
    }

    /** A visitor arrives at the town's edge on the side its city lies. Returns it, or null if it couldn't. */
    @Nullable
    public static CreatureEntity arrive(ServerLevel level, Town t, RivalCity city, long now) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(city.species()).map(s -> s.body());
        if (body.isEmpty()) return null;
        double dx = city.x() - t.hall().x(), dz = city.z() - t.hall().z(), len = Math.max(1, Math.hypot(dx, dz));
        int x = (int) Math.round(t.hall().x() + dx / len * 24), z = (int) Math.round(t.hall().z() + dz / len * 24);
        if (!level.isLoaded(new BlockPos(x, 0, z))) return null;
        BlockPos at = dev.primordia.neoforge.civ.road.Grounds.ground(level, x, z);
        CreatureEntity e = Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        e.setGroupOwner(Owner.settlement(city.id())); // nobody commands a visitor
        e.getPersistentData().putUUID(TAG, city.id());
        e.setCustomName(net.minecraft.network.chat.Component.literal("Visitor from " + city.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
        e.restrictTo(new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()), IN_TOWN);
        walking.get().put(e.getUUID(), new Walk(t.id(), city.id(), now + InfluenceRules.VISIT_TICKS));
        if (!level.addFreshEntity(e)) {
            walking.get().remove(e.getUUID());
            return null;
        }
        // After it joins: a raider tag on a joining entity turns it away (Raids), but this keeps a plant-eater from bolting.
        e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
        return e;
    }

    /** One step of a walk: note what it has seen, head for the next place, and go home when its time is up. */
    static void step(MinecraftServer server, Town t, CreatureEntity c, Walk w, long now) {
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        BlockPos food = null, landmark = null;
        double bestFood = Double.MAX_VALUE, bestLandmark = Double.MAX_VALUE;
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) {
            if (!b.done()) continue;
            BlockPos o = TownBuildings.origin(hall, b, t.hall().y());
            double d = Math.hypot(c.getX() - o.getX() - 0.5, c.getZ() - o.getZ() - 0.5);
            if (b.kind() == TownBuilding.GRANARY || b.kind() == TownBuilding.MARKET) {
                if (d <= NEAR_BUILDING) w.ate = true;
                if (d < bestFood) { bestFood = d; food = o; }
            } else if (b.kind() == TownBuilding.TEMPLE) {
                if (d <= NEAR_BUILDING * 2) w.saw = true;
                if (d < bestLandmark) { bestLandmark = d; landmark = o; }
            }
        }
        for (BlockPos o : dev.primordia.neoforge.civ.WardLife.helping(server, t.id(), dev.primordia.core.civ.WardPlan.Purpose.GREEN).stream().map(k -> dev.primordia.neoforge.civ.WardLife.middle(t, k)).toList()) {
            double d = Math.hypot(c.getX() - o.getX() - 0.5, c.getZ() - o.getZ() - 0.5);
            if (d <= NEAR_BUILDING * 2) w.saw = true;
            if (d < bestLandmark) { bestLandmark = d; landmark = o; }
        }
        if (now >= w.leaves) { leave(server, t, c, w); return; }
        BlockPos target = !w.ate && food != null ? food : !w.saw && landmark != null ? landmark : hall;
        if (c.getNavigation().isDone() || c.tickCount % 100 < TICK)
            c.getNavigation().moveTo(target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5, 0.8);
    }

    /** It goes home: impressed, it carries loyalty home. */
    public static void leave(MinecraftServer server, Town t, CreatureEntity c, Walk w) {
        walking.get().remove(c.getUUID());
        if (c.level() instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
        c.discard();
        Optional<RivalCity> city = RivalCityData.get(server).get(w.city);
        if (city.isEmpty()) return;
        InfluenceRules.Visit v = w.visit();
        if (v.impressed()) {
            int got = Influence.gain(server, t, city.get(), v.value(), LoyaltySource.VISITOR, Influence.renown(server, t).total());
            int n = RivalCities.progress(server, w.city, t.id(), Influence.ROUTE, Influence.IMPRESSED);
            RivalCities.putProgress(server, w.city, t.id(), Influence.ROUTE, Influence.IMPRESSED, n + 1);
            Influence.tell(server, t, Notify.text("civ.visitors.visitor_from_went_home", city.get().name(), (w.greeted ? " by your greeting" : ""), got).withStyle(ChatFormatting.LIGHT_PURPLE));
        } else {
            Influence.tell(server, t, Notify.text("civ.visitors.visitor_from_went_home_2", city.get().name(), v.why())
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    /** A display near visitors greets each one not yet greeted; one whose species likes it is worth double. */
    public static void greet(ServerPlayer p, Display d) {
        if (walking.get().isEmpty()) return;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(SocialRules.RANGE),
                Visitors::isVisitor)) {
            Walk w = walking.get().get(c.getUUID());
            if (w == null || w.greeted || c.genome().isEmpty()) continue;
            if (InfluenceRules.greets(ImpressEncounter.taste(c).likes(), d)) {
                w.greeted = true;
                p.serverLevel().sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 3, 0.2, 0.1, 0.2, 0);
                dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
                Notify.bar(p, Notify.Tone.NEWS, "civ.visitors.loved", c.getName().getString(), d.displayName.toLowerCase());
            } else {
                Notify.bar(p, Notify.Tone.NOTE, "civ.visitors.watches_politely_kind_likes", c.getName().getString());
            }
        }
    }

    @Nullable
    static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) { Entity e = l.getEntity(id); if (e != null) return e; }
        return null;
    }
}

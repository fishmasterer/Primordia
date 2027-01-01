package dev.primordia.neoforge.vanilla;

import dev.primordia.core.people.Villagers;
import dev.primordia.core.people.Villagers.NightWatch;
import dev.primordia.core.progress.MobParts;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.GapAsks;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Minecraft's villagers read the body a player has ({@code docs/villagers.md}): they fear a hunter, run from whoever they are wary of,
 * and come round through gifts, nights watched over and standing your ground against their golem. The rules and numbers are in
 * {@link Villagers}. How they stand with a player is Minecraft's own gossip throughout, and trading is left alone. With the
 * {@code villagersReadBodies} setting off nothing here happens.
 */
public final class VillagerPeople {
    private VillagerPeople() {}

    /** How often a player's surroundings are looked at, in ticks. */
    private static final int LOOK = 20;
    /** Two villagers further apart than this don't belong to one place. */
    private static final double ONE_PLACE = 2 * Villagers.PLACE;
    private static final int PLACES_KEPT = 16;

    /** A place where villagers live, as one player met it. Places have no name or middle of their own in Minecraft, so it goes by where the first of them stood. */
    private static final class Place {
        private final ResourceKey<Level> level;
        private final Vec3 at;
        private long seen, near = Long.MIN_VALUE / 2, alarmed = Long.MIN_VALUE / 2, feared = Long.MIN_VALUE / 2, contested = -1;
        /** Whether the herd has run from them since they came this close. */
        private boolean close;

        private Place(ResourceKey<Level> level, Vec3 at) {
            this.level = level;
            this.at = at;
        }
    }

    /** One player's contest with a golem. */
    private record Trial(UUID golem, ResourceKey<Level> level, Ground ground, long began, Place place) {}

    /** The ground a player gives in a contest: the farthest each shove took them from where it found them, so walking back wins nothing. */
    private static final class Ground {
        private Vec3 at, way;
        private double far, given;

        void shoved(Vec3 at, Vec3 way) {
            given += far;
            far = 0;
            this.at = at;
            this.way = way;
        }

        void moved(Vec3 now) {
            if (at != null) far = Math.max(far, Villagers.given(now.x - at.x, now.z - at.z, way.x, way.z));
        }

        double given() { return given + far; }
    }

    /** A golem that stands in a player's way. */
    private record Guard(UUID player, long until) {}

    private static final ServerScoped<Map<UUID, List<Place>>> PLACES = ServerScoped.of(HashMap::new); // memory-only: when a player was last near, and a day's contest
    private static final ServerScoped<Map<UUID, NightWatch>> NIGHTS = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart forgets one night
    private static final ServerScoped<Map<UUID, Trial>> TRIALS = ServerScoped.of(HashMap::new); // memory-only: a contest lasts seconds
    private static final ServerScoped<Map<UUID, Guard>> GUARDS = ServerScoped.of(HashMap::new); // memory-only: by golem, for seconds

    public static void register() {
        WorldClock.everyPlayer(LOOK, VillagerPeople::look);
        WorldClock.every(1, VillagerPeople::contests);
        NeoForge.EVENT_BUS.addListener(VillagerPeople::use);
        VillagerAsks.register();
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof IronGolem g && g.goalSelector.getAvailableGoals().stream().noneMatch(x -> x.getGoal() instanceof StandBetween))
                g.goalSelector.addGoal(1, new StandBetween(g));
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof Villager v) || !(e.getSource().getEntity() instanceof Enemy) || !(v.level() instanceof ServerLevel level)) return;
            for (ServerPlayer p : level.players())
                if (NIGHTS.get().get(p.getUUID()) instanceof NightWatch w && p.distanceTo(v) <= Villagers.PLACE) w.lost(level.getDayTime());
        });
    }

    // ---- who reads whom --------------------------------------------------------------------------------------------

    public static boolean on() { return PrimordiaConfig.get(PrimordiaConfig.VILLAGERS_READ_BODIES); }

    /** Whether there is a body to read: a grown creature's, up and about. On either side. */
    public static boolean reads(Player p) {
        return on() && Forms.isEvolved(p) && !Stages.isSpawnling(p) && !p.isCreative() && !p.isSpectator() && !Forms.downedHere(p) && p.isAlive();
    }

    /** The villagers of the place a player is at. */
    public static List<Villager> around(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(Villagers.PLACE), v -> v.isAlive() && !GapAsks.isAsked(v) && v.distanceTo(p) <= Villagers.PLACE);
    }

    /** How a place stands with a player: the average of its villagers, 0 where there are none. */
    public static double standing(List<Villager> there, Player p) {
        return there.stream().mapToInt(v -> v.getPlayerReputation(p)).average().orElse(0);
    }

    private static boolean sees(Villager v, ServerPlayer p) {
        return !v.isSleeping() && v.distanceTo(p) <= Villagers.SEES && !p.isInvisible() && !Stealth.isHidden(p) && v.hasLineOfSight(p);
    }

    /** What the villagers here like best. On either side. */
    public static Item food(Villager v) {
        ResourceLocation land = BuiltInRegistries.VILLAGER_TYPE.getKey(VillagerType.byBiome(v.level().getBiome(v.blockPosition())));
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(Villagers.food(land.getPath())));
    }

    /** A band's name, in its colour. */
    public static MutableComponent name(Band band) {
        return Component.translatable("primordia.ui.journal.band." + band.name().toLowerCase(java.util.Locale.ROOT)).withColor(band.colour & 0xFFFFFF);
    }

    // ---- every second ---------------------------------------------------------------------------------------------

    private static void look(ServerPlayer p) {
        if (!reads(p)) {
            NIGHTS.get().remove(p.getUUID());
            return;
        }
        List<Villager> there = around(p);
        watch(p, there, p.level().getDayTime());
        if (there.isEmpty()) return;
        long now = WorldClock.now(p.server);
        Place place = place(p, there, now);
        boolean judged = false;
        for (Villager v : there) judged |= judge(v, p);
        VillagerAsks.heard(p);
        double standing = standing(there, p);
        if (there.stream().anyMatch(v -> v.distanceTo(p) <= Villagers.NEAR)) {
            boolean back = now - place.near >= Villagers.GONE_TICKS, asks = VillagerAsks.tells(p, back);
            if (judged && Villagers.band(standing) == Band.WARY && now - place.feared >= Villagers.GONE_TICKS) {
                Notify.news(p, Notify.Tone.DANGER, "vanilla.villagers.fear");
                place.feared = now;
            } else if (back) tell(p, Villagers.band(standing), asks);
            else if (asks) Notify.bar(p, Notify.Tone.HINT, "vanilla.villager_asks.near");
            place.near = now;
        }
        if (there.stream().noneMatch(v -> v.distanceTo(p) <= Villagers.SEES)) place.close = false;
        else if (!place.close && now - place.alarmed >= Villagers.ALARM_REST && Villagers.runs(standing, p.level().getDayTime()) && there.stream().anyMatch(v -> sees(v, p))) {
            place.close = true;
            place.alarmed = now;
            alarm(p, there, now);
        }
        if (there.size() >= Villagers.A_FEW && Villagers.band(standing) == Band.ALLIED) Progression.allied(p, MobParts.VILLAGER);
    }

    private static Place place(ServerPlayer p, List<Villager> there, long now) {
        List<Place> known = PLACES.get().computeIfAbsent(p.getUUID(), k -> new ArrayList<>());
        known.removeIf(x -> now - x.seen > 2 * 24_000); // longer than a day's contest and a long way past being gone
        Villager nearest = there.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElseThrow();
        Place here = known.stream().filter(x -> x.level.equals(p.level().dimension()) && x.at.distanceTo(nearest.position()) <= ONE_PLACE)
                .min(Comparator.comparingDouble(x -> x.at.distanceToSqr(nearest.position()))).orElse(null);
        if (here == null) {
            if (known.size() >= PLACES_KEPT) known.remove(known.stream().min(Comparator.comparingLong(x -> x.seen)).orElseThrow());
            known.add(here = new Place(p.level().dimension(), nearest.position()));
        }
        here.seen = now;
        return here;
    }

    /** How a place stands, and whether it has something to ask ({@link VillagerAsks}). */
    private static void tell(ServerPlayer p, Band band, boolean asks) {
        Component line = Notify.text("vanilla.villagers.near." + band.name().toLowerCase(java.util.Locale.ROOT));
        if (asks) Notify.bar(p, Notify.Tone.HINT, "vanilla.villager_asks.near.too", line);
        else Notify.bar(p, line.copy().withStyle((band == Band.HOSTILE ? Notify.Tone.DANGER : Notify.Tone.NOTE).colour));
    }

    // ---- fear ------------------------------------------------------------------------------------------------------

    /** What a villager keeps of its own, beside Minecraft's gossip: whom it sized up, and the day's gifts. */
    private static final String DATA = "primordia_villagers", JUDGED = "judged", GIFT_DAY = "gift_day", GIFTS = "gifts";

    /** A villager sizes a hunter's body up, the first time it sees one of this player's. Returns whether it thinks less of them for it. */
    private static boolean judge(Villager v, ServerPlayer p) {
        if (!Villagers.fears(Forms.diet(p), p.getMaxHealth()) || !sees(v, p)) return false;
        CompoundTag data = v.getPersistentData().getCompound(DATA);
        ListTag judged = data.getList(JUDGED, Tag.TAG_INT_ARRAY);
        if (judged.stream().anyMatch(t -> NbtUtils.loadUUID(t).equals(p.getUUID()))) return false;
        judged.add(NbtUtils.createUUID(p.getUUID()));
        while (judged.size() > Villagers.JUDGED) judged.removeFirst();
        data.put(JUDGED, judged);
        v.getPersistentData().put(DATA, data);
        if (!Villagers.judges(Forms.diet(p), p.getMaxHealth(), v.getPlayerReputation(p))) return false;
        v.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, Villagers.FEAR);
        return true;
    }

    /** The herd runs indoors, as it does for its bell, and its golems stand in the way. */
    private static void alarm(ServerPlayer p, List<Villager> there, long now) {
        ServerLevel level = p.serverLevel();
        level.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), p.blockPosition(), (int) Villagers.PLACE, PoiManager.Occupancy.ANY)
                .ifPresent(bell -> level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2, 1));
        for (Villager v : there) {
            // One that knows no bed has nowhere to run to, and Minecraft would leave it standing there for good.
            if (v.isTrading() || v.isSleeping() || !hasHome(level, v)) continue;
            v.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, level.getGameTime());
        }
        for (IronGolem g : golems(p)) if (calm(g)) GUARDS.get().put(g.getUUID(), new Guard(p.getUUID(), now + Villagers.GUARD_TICKS));
    }

    private static boolean hasHome(ServerLevel level, Villager v) {
        return v.getBrain().getMemory(MemoryModuleType.HOME).isPresent()
                || level.getPoiManager().findClosest(t -> t.is(PoiTypes.HOME), v.blockPosition(), 32, PoiManager.Occupancy.ANY).isPresent();
    }

    private static List<IronGolem> golems(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(IronGolem.class, p.getBoundingBox().inflate(Villagers.PLACE), g -> g.isAlive() && g.distanceTo(p) <= Villagers.PLACE);
    }

    private static boolean calm(IronGolem g) { return g.getTarget() == null && !g.isAngry(); }

    // ---- a click ---------------------------------------------------------------------------------------------------

    private static void use(PlayerInteractEvent.EntityInteract e) {
        if (e.getTarget() instanceof Villager v) gift(e, v);
        else if (e.getTarget() instanceof IronGolem g && e.getHand() == InteractionHand.MAIN_HAND && e.getItemStack().isEmpty() && e.getEntity() instanceof ServerPlayer p && ask(p, g)) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    /** Their own food, given sneaking. Any other click on a villager is Minecraft's. */
    private static void gift(PlayerInteractEvent.EntityInteract e, Villager v) {
        Player by = e.getEntity();
        if (!by.isSecondaryUseActive() || e.getItemStack().isEmpty() || !v.isAlive() || v.isSleeping() || v.isTrading() || !reads(by) || !e.getItemStack().is(food(v))) return;
        e.setCanceled(true); // on both sides, or the player would take a bite of it
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (!(by instanceof ServerPlayer p)) return;
        long today = WorldClock.playedDay(p.server);
        CompoundTag data = v.getPersistentData().getCompound(DATA);
        int given = data.contains(GIFT_DAY) && data.getLong(GIFT_DAY) == today ? data.getInt(GIFTS) : 0;
        if (!Villagers.takesGift(given)) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.villagers.enough");
            return;
        }
        data.putLong(GIFT_DAY, today);
        data.putInt(GIFTS, given + 1);
        v.getPersistentData().put(DATA, data);
        e.getItemStack().consume(1, p);
        v.getGossips().add(p.getUUID(), GossipType.MINOR_POSITIVE, Villagers.GIFT);
        v.level().broadcastEntityEvent(v, (byte) 12); // hearts
        v.level().playSound(null, v, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1, v.getVoicePitch());
    }

    // ---- standing your ground -------------------------------------------------------------------------------------

    /** An empty hand held out to a calm golem, by somebody its villagers are wary of. Returns whether it answered. */
    private static boolean ask(ServerPlayer p, IronGolem g) {
        if (!reads(p) || p.isPassenger() || !calm(g) || TRIALS.get().containsKey(p.getUUID()) || TRIALS.get().values().stream().anyMatch(t -> t.golem().equals(g.getUUID()))) return false;
        List<Villager> there = around(p);
        if (there.isEmpty() || !Villagers.offers(standing(there, p))) return false;
        long now = WorldClock.now(p.server), today = WorldClock.playedDay(p.server);
        Place place = place(p, there, now);
        if (place.contested == today) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.villagers.contest.tomorrow");
            return true;
        }
        place.contested = today;
        GUARDS.get().remove(g.getUUID());
        TRIALS.get().put(p.getUUID(), new Trial(g.getUUID(), p.level().dimension(), new Ground(), now, place));
        Notify.bar(p, Notify.Tone.HINT, "vanilla.villagers.contest.begins");
        return true;
    }

    private static void contests(MinecraftServer server) {
        if (TRIALS.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (Iterator<Map.Entry<UUID, Trial>> i = TRIALS.get().entrySet().iterator(); i.hasNext(); ) {
            var one = i.next();
            Trial t = one.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(one.getKey());
            ServerLevel level = server.getLevel(t.level());
            IronGolem g = level != null && level.getEntity(t.golem()) instanceof IronGolem x && x.isAlive() ? x : null;
            if (p == null || g == null || p.level() != level || !reads(p) || p.isPassenger() || !calm(g)) { // something came between them: it doesn't count
                t.place().contested = -1;
                i.remove();
                continue;
            }
            long ticks = now - t.began();
            t.ground().moved(p.position());
            if (Villagers.shoveAt(ticks) >= 0) {
                t.ground().shoved(p.position(), p.position().subtract(g.position()).multiply(1, 0, 1));
                shove(g, p);
            }
            if (ticks < Villagers.DECIDED) continue;
            i.remove();
            if (Villagers.held(t.ground().given())) held(p, g);
            else Notify.bar(p, Notify.Tone.NOTE, "vanilla.villagers.contest.lost");
        }
    }

    private static void shove(IronGolem g, ServerPlayer p) {
        g.level().broadcastEntityEvent(g, (byte) 4); // its arms go up, with the sound of its blow
        p.knockback(Villagers.shove(Evade.isBracing(p)), g.getX() - p.getX(), g.getZ() - p.getZ());
        p.hurtMarked = true;
    }

    private static void held(ServerPlayer p, IronGolem g) {
        List<Villager> there = around(p);
        for (Villager v : there) {
            var gossip = v.getGossips();
            gossip.add(p.getUUID(), GossipType.MINOR_POSITIVE, Villagers.HELD_GOSSIP);
            int forget = Villagers.forgets(v.getPlayerReputation(p));
            if (forget > 0) gossip.remove(p.getUUID(), GossipType.MINOR_NEGATIVE, forget);
            v.level().broadcastEntityEvent(v, (byte) 14);
        }
        Notify.news(p, Notify.Tone.NEWS, "vanilla.villagers.contest.held", name(Villagers.band(standing(there, p))));
        // It steps aside: a few blocks to its left.
        Vec3 way = p.position().subtract(g.position()).multiply(1, 0, 1).normalize();
        g.getNavigation().moveTo(g.getX() + way.z * 4, g.getY(), g.getZ() - way.x * 4, 1);
    }

    /** A golem keeps between a player and the villagers, or faces who asked for its contest. It never strikes: what makes it angry is Minecraft's affair, and ends this. */
    public static final class StandBetween extends Goal {
        /** How far before the villager it stands, and how near it comes to who asked. */
        private static final double BEFORE = 2.5, FACING = 2.5;
        private final IronGolem golem;

        private StandBetween(IronGolem golem) {
            this.golem = golem;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        /** Whom it faces now, or null. */
        @Nullable
        private ServerPlayer faces() {
            if (!on() || !calm(golem)) return null;
            return asked().or(this::guards).filter(p -> p.level() == golem.level() && reads(p)).orElse(null);
        }

        private Optional<ServerPlayer> asked() {
            return TRIALS.get().entrySet().stream().filter(t -> t.getValue().golem().equals(golem.getUUID())).findFirst().map(t -> golem.getServer().getPlayerList().getPlayer(t.getKey()));
        }

        private Optional<ServerPlayer> guards() {
            Guard g = GUARDS.get().get(golem.getUUID());
            if (g == null) return Optional.empty();
            ServerPlayer p = golem.getServer().getPlayerList().getPlayer(g.player());
            if (p != null && WorldClock.now(p.server) < g.until() && golem.distanceTo(p) <= Villagers.PLACE) return Optional.of(p);
            GUARDS.get().remove(golem.getUUID());
            return Optional.empty();
        }

        @Override
        public boolean canUse() { return faces() != null; }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() { golem.getNavigation().stop(); }

        @Override
        public void tick() {
            ServerPlayer p = faces();
            if (p == null) return;
            golem.getLookControl().setLookAt(p, 30, 30);
            if (golem.tickCount % 10 != 0) return;
            Vec3 to = spot(p);
            if (to.distanceTo(golem.position()) > 1.5) golem.getNavigation().moveTo(to.x, to.y, to.z, 1);
            else golem.getNavigation().stop();
        }

        private Vec3 spot(ServerPlayer p) {
            if (asked().isPresent()) return golem.distanceTo(p) <= FACING + 1 ? golem.position() : p.position().add(golem.position().subtract(p.position()).normalize().scale(FACING));
            Villager near = golem.level().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(Villagers.PLACE), EntitySelector.LIVING_ENTITY_STILL_ALIVE).stream()
                    .min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElse(null);
            if (near == null) return golem.position();
            Vec3 way = p.position().subtract(near.position());
            return near.position().add(way.normalize().scale(Math.min(BEFORE, way.length() / 2)));
        }
    }

    // ---- a night watched over ------------------------------------------------------------------------------------

    /** One look at a player's night beside {@code there}. Returns whether it has just ended well. Public for tests, which bring their own time. */
    public static boolean watch(ServerPlayer p, List<Villager> there, long dayTime) {
        if (!NIGHTS.get().computeIfAbsent(p.getUUID(), k -> new NightWatch()).look(dayTime, there.size())) return false;
        if (VillagerAsks.watches(p)) return false; // they asked for it, and pay for it themselves: no night counts twice
        for (Villager v : there) v.getGossips().add(p.getUUID(), GossipType.MINOR_POSITIVE, Villagers.WATCHED);
        Notify.news(p, Notify.Tone.NEWS, "vanilla.villagers.watched", name(Villagers.band(standing(there, p))));
        return true;
    }

    /** This night has been paid for already, as what they asked ({@link VillagerAsks}). */
    static void paid(ServerPlayer p, long dayTime) {
        if (NIGHTS.get().get(p.getUUID()) instanceof NightWatch w) w.lost(dayTime);
    }

    // ---- for tests -----------------------------------------------------------------------------------------------

    /** Forgets where a player has been and the day's contests, for the test tools. */
    public static void forget(ServerPlayer p) {
        VillagerAsks.forget(p);
        PLACES.get().remove(p.getUUID());
        TRIALS.get().remove(p.getUUID());
        NIGHTS.get().remove(p.getUUID());
    }

    public static boolean guardsForTest(IronGolem g) { return GUARDS.get().containsKey(g.getUUID()); }

    public static boolean contestForTest(ServerPlayer p) { return TRIALS.get().containsKey(p.getUUID()); }
}

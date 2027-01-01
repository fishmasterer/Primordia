package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.adventure.Adventure;
import dev.primordia.core.voyage.adventure.Adventure.Act;
import dev.primordia.core.voyage.adventure.Adventure.Goal;
import dev.primordia.core.voyage.adventure.AdventurePath;
import dev.primordia.core.voyage.adventure.AdventureRules;
import dev.primordia.core.voyage.adventure.AdventureRules.State;
import dev.primordia.core.voyage.adventure.SitePieces;
import dev.primordia.core.voyage.adventure.SitePlan;
import dev.primordia.core.voyage.adventure.Way;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.SiteBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Adventures ({@link Adventure}, docs/adventures.md): small missions on foot, taken from an empire's Missions or come upon
 * where a relic lies. One belongs to a party (a town, or a player with none). It is played at a site of its own, put up on
 * the planet as they land and taken away when it ends, clear of anybody's land and of other parties' sites. Whoever of
 * the party is there shares its goals. Nothing of it happens while none of them plays.
 */
public final class Adventures {
    private Adventures() {}

    /** The persistent-data key of a creature an adventure put out, holding its {@link Run#key}. Such a creature is never kept: it is put out again. */
    static final String OF = "primordia_adventure";
    /** How often a party far from where it should be is told the way, in seconds, and how near it need not be. */
    private static final int TELL_EVERY = 10, TELL_FROM = 24;
    /** Seconds an adventure waits with nobody there before its creatures are put away. */
    private static final int PATIENCE = 60;
    /** How near a player keeps a finished site from being taken away under them. */
    private static final int LEAVE = 40;
    private static final float FRIEND_HEALTH = 30;
    /** For how many seconds something that was driven off is seen running. */
    private static final int FLEES = 6;

    // ---- saved -------------------------------------------------------------------------------------------------

    /**
     * An adventure that is on.
     *
     * @param giver the empire that asked for it, or "" for one come upon
     * @param x     the middle of its site, on ground at {@code y}
     * @param ex    where the way ends, for a goal that has one
     * @param raised whether its ruin has been put up
     * @param played whether one of the party has played today
     * @param ways   its {@link SitePlan} as written, or "" for one from before there were ways
     * @param open   which of its ways stand open, a bit for each
     */
    record Run(UUID team, String adventure, String giver, String planet, int serial, int x, int y, int z, int ex, int ez, boolean raised, int goal, int count, int left, int days, long day, boolean played, String ways, int open) {
        String key() {
            return team + "|" + planet;
        }

        /** What its ground is kept under: a new adventure by the same party has a site, and ground, of its own. */
        String site() {
            return key() + "|" + serial;
        }

        State state() {
            return new State(goal, count, left);
        }

        Run with(State s) {
            return s.equals(state()) ? this : new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, raised, s.goal(), s.count(), s.left(), days, day, played, ways, open);
        }

        Run raisedNow() {
            return new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, true, goal, count, left, days, day, played, ways, open);
        }

        Run on(int days, long day, boolean played) {
            return new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, raised, goal, count, left, days, day, played, ways, open);
        }

        Run opened(int arm) {
            return new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, raised, goal, count, left, days, day, played, ways, open | 1 << arm);
        }

        @Nullable
        SitePlan plan() {
            return ways.isEmpty() ? null : SitePlan.read(ways).orElse(null);
        }
    }

    /** How often a player has finished an adventure, and the last day they did. */
    record Finished(int times, long day) {}

    /** What a player has learnt on adventures: how often by each kind of way and each path, and their steps towards parts. */
    record Learned(Map<String, Integer> ways, Map<String, Integer> paths, Map<String, Integer> parts) {
        static final Learned NONE = new Learned(Map.of(), Map.of(), Map.of());

        Learned way(String id) { return new Learned(WorldCodecs.with(ways, id, ways.getOrDefault(id, 0) + 1), paths, parts); }

        Learned path(String id) { return new Learned(ways, WorldCodecs.with(paths, id, paths.getOrDefault(id, 0) + 1), parts); }

        Learned part(String id, int steps) { return new Learned(ways, paths, steps <= 0 ? WorldCodecs.without(parts, id) : WorldCodecs.with(parts, id, steps)); }
    }

    /** @param serial how many adventures there have been, so each has a number of its own */
    record Book(int serial, Map<String, Run> runs, Map<String, SiteBuilder.Undo> ground, Map<UUID, Map<String, Finished>> finished, Map<UUID, Learned> learned) {
        static final Book EMPTY = new Book(0, Map.of(), Map.of(), Map.of(), Map.of());

        Learned learned(UUID player) {
            return learned.getOrDefault(player, Learned.NONE);
        }

        Book learned(UUID player, Learned to) {
            return new Book(serial, runs, ground, finished, WorldCodecs.with(learned, player, to));
        }

        Book run(Run r) {
            return r.equals(runs.get(r.key())) ? this : new Book(Math.max(serial, r.serial()), WorldCodecs.with(runs, r.key(), r), ground, finished, learned);
        }

        Book without(Run r) {
            return new Book(serial, WorldCodecs.without(runs, r.key()), ground, finished, learned);
        }

        Book ground(String site, @Nullable SiteBuilder.Undo u) {
            return new Book(serial, runs, u == null ? WorldCodecs.without(ground, site) : WorldCodecs.with(ground, site, u), finished, learned);
        }

        Finished of(UUID player, String adventure) {
            return finished.getOrDefault(player, Map.of()).getOrDefault(adventure, new Finished(0, -1));
        }

        Book finished(UUID player, String adventure, long day) {
            Finished f = new Finished(of(player, adventure).times() + 1, day);
            return new Book(serial, runs, ground, WorldCodecs.with(finished, player, WorldCodecs.with(finished.getOrDefault(player, Map.of()), adventure, f)), learned);
        }
    }

    /** Whether any town's adventure has its site up on this planet. */
    static boolean up(MinecraftServer server, String planet) {
        return Data.get(server).get().runs().values().stream().anyMatch(r -> r.raised() && r.planet().equals(planet));
    }

    /** World data {@code primordia_adventures}. */
    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_adventures";

        private record Where(int x, int y, int z, int ex, int ez) {
            static final Codec<Where> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("X").forGetter(Where::x), Codec.INT.fieldOf("Y").forGetter(Where::y),
                    Codec.INT.fieldOf("Z").forGetter(Where::z), Codec.INT.fieldOf("EndX").forGetter(Where::ex), Codec.INT.fieldOf("EndZ").forGetter(Where::ez)).apply(i, Where::new));
        }

        private static final Codec<Run> RUN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID_TEXT.fieldOf("Team").forGetter(Run::team),
                Codec.STRING.fieldOf("Adventure").forGetter(Run::adventure),
                WorldCodecs.field(Codec.STRING, "Giver", "").forGetter(Run::giver),
                Codec.STRING.fieldOf("Planet").forGetter(Run::planet),
                WorldCodecs.field(Codec.INT, "Serial", 0).forGetter(Run::serial),
                Where.CODEC.fieldOf("Where").forGetter(r -> new Where(r.x(), r.y(), r.z(), r.ex(), r.ez())),
                WorldCodecs.flag("Raised").forGetter(Run::raised),
                WorldCodecs.field(Codec.INT, "Goal", 0).forGetter(Run::goal),
                WorldCodecs.field(Codec.INT, "Count", 0).forGetter(Run::count),
                WorldCodecs.field(Codec.INT, "Left", 0).forGetter(Run::left),
                WorldCodecs.field(Codec.INT, "Days", 1).forGetter(Run::days),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(Run::day),
                WorldCodecs.flag("Played").forGetter(Run::played),
                WorldCodecs.unless(Codec.STRING, "Ways", "").forGetter(Run::ways),
                WorldCodecs.unless(Codec.INT, "Open", 0).forGetter(Run::open)
        ).apply(i, (team, adventure, giver, planet, serial, at, raised, goal, count, left, days, day, played, ways, open) ->
                new Run(team, adventure, giver, planet, serial, at.x(), at.y(), at.z(), at.ex(), at.ez(), raised, goal, count, left, days, day, played, ways, open)));
        private static final Codec<Finished> FINISHED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Times", 1).forGetter(Finished::times),
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Finished::day)
        ).apply(i, Finished::new));
        private static final Codec<Map<String, Integer>> COUNTS = WorldCodecs.map(Codec.STRING, Codec.INT);
        private static final Codec<Learned> LEARNED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(COUNTS, "Ways", Map.of()).forGetter(Learned::ways),
                WorldCodecs.field(COUNTS, "Paths", Map.of()).forGetter(Learned::paths),
                WorldCodecs.field(COUNTS, "Parts", Map.of()).forGetter(Learned::parts)
        ).apply(i, Learned::new));
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Serial", 0).forGetter(Book::serial),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, RUN), "Runs", Map.of()).forGetter(Book::runs),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, SiteBuilder.Undo.CODEC), "Ground", Map.of()).forGetter(Book::ground),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.map(Codec.STRING, FINISHED)), "Finished", Map.of()).forGetter(Book::finished),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, LEARNED), "Learned", Map.of()).forGetter(Book::learned)
        ).apply(i, Book::new));

        public static final WorldStore.Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.ADVENTURES, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- the moment's state ------------------------------------------------------------------------------------

    /** What is out in the world for an adventure. None of it is saved: a restart puts it out again and the goal goes on. */
    static final class Live {
        final ServerBossEvent bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
        final Set<UUID> foes = new HashSet<>();
        @Nullable UUID wreck, one, carrier;
        /** Whether the beast or the friend of this goal has died, and whether this goal's ambush has come. */
        boolean dead, ambushed;
        int hits, empty, guided;
        /** Who watches the front, whether it has fallen, and whether somebody was winning it, or the beast, over when last seen. */
        @Nullable UUID guard;
        boolean guardFell, guardWooed, wooed;
        /** Who has heard of the ways in, and of each way; which arm a player was last in. */
        final Set<UUID> heard = new HashSet<>();
        final Set<String> told = new HashSet<>();
        final Map<UUID, Integer> last = new HashMap<>();
        /** What is left of each way's weight, and for how many seconds a friend has been at it. */
        final double[] weight = {Way.DOOR_WEIGHT, Way.DOOR_WEIGHT, Way.DOOR_WEIGHT};
        final int[] friend = new int[SitePlan.ARMS];
        /** For how many seconds a player has kept low at something. */
        private final Map<String, Integer> work = new HashMap<>();
        /** What the party has done at this goal, the roars each foe has heard, those that run and for how long yet, and those that came for nothing. */
        AdventurePath.Tally tally = AdventurePath.Tally.NONE;
        final Map<UUID, Integer> heardRoar = new HashMap<>(), flees = new HashMap<>();
        final Set<UUID> fooled = new HashSet<>();
        AdventureRules.Hiding hiding = AdventureRules.Hiding.STAND;
        /** The hollow what is kept was last taken from. */
        int from = -1;

        /** A second of keeping low at something. Whether it is done. */
        boolean work(Player p, String at) {
            return work.merge(p.getUUID() + at, 1, Integer::sum) >= AdventureRules.WORK && work.remove(p.getUUID() + at) != null;
        }

        void rest(Player p, String at) {
            work.remove(p.getUUID() + at);
        }
    }

    private static final ServerScoped<Map<String, Live>> live = ServerScoped.of(HashMap::new); // memory-only: put out again after a restart

    private static Live live(Run r) {
        return live.get().computeIfAbsent(r.site(), k -> new Live());
    }

    static void register() {
        WorldClock.every(20, Adventures::second);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(OF) && !kept(c)) e.setCanceled(true);
        });
        bus.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof CreatureEntity c) || !c.getPersistentData().contains(OF)) return;
            Live l = live.get().get(c.getPersistentData().getString(OF));
            if (l == null) return;
            if (c.getUUID().equals(l.guard)) l.guardFell = true;
            if (c.getUUID().equals(l.one)) l.dead = true;
            boolean friend = c.getPersistentData().getBoolean(FRIEND);
            if (!friend && (c.getUUID().equals(l.one) || l.foes.contains(c.getUUID()) && e.getSource().getEntity() != null)) l.tally = l.tally.kill();
        });
        // Players can't spoil a rescue by hurting who is being rescued.
        bus.addListener((LivingIncomingDamageEvent e) -> {
            if (!(e.getEntity() instanceof CreatureEntity c) || !c.getPersistentData().getBoolean(FRIEND)) return;
            // Nor does a low roof or a flooded way hurt them while they are on somebody's back.
            boolean squeezed = c.isPassenger() && (e.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) || e.getSource().is(net.minecraft.world.damagesource.DamageTypes.DROWN));
            if (squeezed || e.getSource().getEntity() instanceof Player) e.setCanceled(true);
        });
        // Nor win them over: they are on their way home.
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getTarget() instanceof CreatureEntity c && c.getPersistentData().getBoolean(FRIEND)) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.FAIL);
            }
        });
        // What is carried goes from hand to hand: use a friend with it.
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND || !(e.getTarget() instanceof LivingEntity to) || !hand(p, to)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
        // A ruin is only lent: its blocks give nothing, so going again can't be a quarry, and blasts leave it standing.
        bus.addListener((BlockDropsEvent e) -> {
            if (!ofRuin(e.getLevel(), e.getPos(), e.getState())) return;
            e.getDrops().clear();
            e.setDroppedExperience(0);
        });
        bus.addListener((ExplosionEvent.Detonate e) -> {
            if (e.getLevel() instanceof PlanetLevel level) e.getAffectedBlocks().removeIf(pos -> ofRuin(level, pos, level.getBlockState(pos)));
        });
        // What is carried takes every blow its carrier takes.
        bus.addListener((LivingDamageEvent.Post e) -> {
            LivingEntity p = e.getEntity();
            if (e.getNewDamage() <= 0 || p.level().isClientSide) return;
            for (Live l : live.get().values()) if (p.getUUID().equals(l.carrier)) {
                l.hits++;
                p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_HIT, SoundSource.PLAYERS, 1f, 0.7f);
            }
        });
    }

    /** Hands what a player carries to another of the party, or to a creature of theirs. */
    static boolean hand(ServerPlayer p, LivingEntity to) {
        for (var e : live.get().entrySet()) {
            Live l = e.getValue();
            if (!p.getUUID().equals(l.carrier)) continue;
            Run r = Data.get(p.server).get().runs().values().stream().filter(x -> x.site().equals(e.getKey())).findFirst().orElse(null);
            Adventure a = r == null ? null : Adventure.REGISTRY.get(r.adventure()).orElse(null);
            if (a == null) return false;
            Goal g = AdventureRules.goal(a, r.state());
            boolean ours = to instanceof ServerPlayer o ? RelicHunt.team(p.server, o.getUUID()).equals(r.team()) : to instanceof CreatureEntity c && c.isOwnedBy(p) && !c.isDowned();
            if (g.act() != Act.CARRY || !ours || !to.isAlive()) return false;
            l.carrier = to.getUUID();
            l.tally = l.tally.hand();
            p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            p.removeEffect(MobEffects.WEAKNESS);
            if (to instanceof ServerPlayer o) Notify.alert(o, Notify.text("voyage.adventure.taken", g.who()));
            Notify.bar(p, Notify.Tone.NEWS, "voyage.adventure.handed", g.who(), to.getDisplayName());
            p.serverLevel().playSound(null, to.blockPosition(), SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1f, 1.4f);
            return true;
        }
        return false;
    }

    /** A player roared: what comes for an adventure's thing may turn and run. Called with how far the roar reached. */
    public static void roared(ServerPlayer p, double radius) {
        if (live.get().isEmpty()) return;
        for (Live l : live.get().values()) for (CreatureEntity c : out(p.serverLevel(), l)) {
            if (c.distanceTo(p) > radius || l.flees.containsKey(c.getUUID())) continue;
            if (l.heardRoar.merge(c.getUUID(), 1, Integer::sum) < AdventureRules.nerve(c.getMaxHealth(), p.getMaxHealth())) continue;
            l.flees.put(c.getUUID(), FLEES);
            l.tally = l.tally.scare();
            c.setTarget(null);
            p.serverLevel().sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
        }
    }

    /** What was driven off runs for the front and is gone. */
    private static void flee(PlanetLevel planet, Run r, Live l) {
        for (UUID id : List.copyOf(l.flees.keySet())) {
            int left = l.flees.merge(id, -1, Integer::sum);
            for (ServerLevel at : List.of(planet, planet.getServer().getLevel(Interiors.KEY))) {
                if (at == null || !(at.getEntity(id) instanceof CreatureEntity c)) continue;
                c.setTarget(null);
                SitePlan plan = r.plan();
                Vec3 to = plan == null || at != planet ? c.position().add(c.getLookAngle().scale(6)) : AdventureWays.mouth(r, plan, false, null, 0);
                c.getNavigation().moveTo(to.x, to.y, to.z, 1.5);
                if (left > 0) continue;
                at.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 10, 0.4, 0.4, 0.4, 0.02);
                if (!kept(c)) c.discard();
            }
            if (left > 0) continue;
            l.flees.remove(id);
            l.foes.remove(id);
        }
    }

    /** Whether this is a block of a ruin an adventure put up and has yet to take away. */
    private static boolean ofRuin(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level instanceof PlanetLevel made)) return false;
        Book b = Data.get(level.getServer()).get();
        if (b.ground().isEmpty()) return false;
        String on = "|" + Planets.dim(made) + "|";
        for (var e : b.ground().entrySet()) if (e.getKey().contains(on) && SiteBuilder.isPut(e.getValue(), pos, state)) return true;
        return false;
    }

    /** A planet is gone for good: so are the adventures on it, and the ground kept for them. What was finished there stays finished. */
    public static void forget(MinecraftServer server, String planet) {
        for (Run r : List.copyOf(Data.get(server).get().runs().values())) if (r.planet().equals(planet)) end(server, r, null, List.of(), false);
        Data.get(server).update(b -> {
            Map<String, SiteBuilder.Undo> g = new HashMap<>(b.ground());
            return g.keySet().removeIf(k -> k.contains("|" + planet + "|")) ? new Book(b.serial(), b.runs(), Map.copyOf(g), b.finished(), b.learned()) : b;
        });
    }

    private static final String FRIEND = "primordia_adventure_friend";

    // ---- on the Missions board --------------------------------------------------------------------------------

    /** The adventure an empire could ask a town to go on now, on a planet of a star the town knows. */
    static List<EmpireJob> choices(MinecraftServer server, UUID town, String giver, Star from, int serial) {
        if (giver.equals(Jobs.TOWN) || Adventure.REGISTRY.all().isEmpty() || Empires.get(giver).filter(e -> !e.core()).isEmpty()) return List.of();
        Galaxy g = Galaxies.galaxy(server);
        List<Star> stars = Charting.known(g, Galaxies.Data.get(server).charted(town), Charting.sight(2)).keySet().stream().map(a -> g.star(a).orElseThrow())
                .filter(s -> s.role() == Star.Role.NONE && !s.planets().isEmpty() && !g.gloam(s)).sorted(Comparator.comparingDouble((Star s) -> from.distance(s)).thenComparingInt(Star::address)).limit(8).toList();
        if (stars.isEmpty()) return List.of();
        SplittableRandom r = new SplittableRandom(Empires.seed(server) ^ Empires.key(town, giver).hashCode() * 0x9E3779B97F4A7C15L ^ serial * 0x94D049BB133111EBL);
        List<String> ids = Adventure.REGISTRY.ids().stream().sorted().toList();
        String id = ids.get(r.nextInt(ids.size()));
        Star s = stars.get(r.nextInt(stars.size()));
        Adventure a = Adventure.REGISTRY.get(id).orElseThrow();
        String planet = StarPlanets.id(s.address(), r.nextInt(s.planets().size())).dimension();
        if (Sanctuaries.is(server, planet) || WorldBreaker.broken(server, planet)) return List.of();
        return List.of(new EmpireJob(EmpireJob.Kind.ADVENTURE, id + "|" + planet, 1, a.pay() + (int) Math.round(from.distance(s) * 12.5), a.standing()));
    }

    private static String id(EmpireJob j) {
        return j.target().substring(0, Math.max(0, j.target().indexOf('|')));
    }

    private static String planet(EmpireJob j) {
        return j.target().substring(j.target().indexOf('|') + 1);
    }

    static String name(EmpireJob j) {
        return Adventure.REGISTRY.get(id(j)).map(Adventure::name).orElse("?");
    }

    /** Where a job's adventure is: the planet by name once it has been rolled, else its star and which planet of it. */
    static String where(MinecraftServer server, EmpireJob j) {
        return Planets.get(planet(j)).map(Planet::name).orElseGet(() -> Landings.star(server, planet(j)).map(Star::name).orElse("?")
                + PlanetId.ofDimension(planet(j)).map(i -> " " + (i.index() + 1)).orElse(""));
    }

    // ---- starting ----------------------------------------------------------------------------------------------

    /** A party's players stand on a planet: an adventure an empire asked for there begins. */
    private static void arrive(ServerPlayer p, PlanetLevel level, String planet, UUID team, long today) {
        if (Data.get(p.server).get().runs().containsKey(team + "|" + planet) || Voyage.town(p).filter(t -> t.id().equals(team)).isEmpty()) return;
        for (var e : EmpireRealms.Data.get(p.server).boards.entrySet()) {
            if (!e.getKey().startsWith(team.toString())) continue;
            for (EmpireJob j : e.getValue().open) {
                if (j.kind() != EmpireJob.Kind.ADVENTURE || j.done() >= j.need() || j.base() > today || !planet(j).equals(planet)) continue;
                start(p, level, team, id(j), e.getKey().substring(e.getKey().indexOf('|') + 1));
                return;
            }
        }
    }

    /** A party took the relic of a ruin: one ruin in two sets it on an adventure close by, if it is on none here. */
    static void atRelic(ServerPlayer p, String planet, int index) {
        UUID team = RelicHunt.team(p.server, p.getUUID());
        if (!(p.level() instanceof PlanetLevel level) || Data.get(p.server).get().runs().containsKey(team + "|" + planet)) return;
        long seed = Empires.seed(p.server) ^ (planet + "#" + index).hashCode() * 0x9E3779B97F4A7C15L;
        List<String> ids = Adventure.REGISTRY.all().entrySet().stream().filter(e -> e.getValue().relic()).map(Map.Entry::getKey).sorted().toList();
        SplittableRandom r = new SplittableRandom(seed);
        if (!ids.isEmpty() && r.nextInt(AdventureRules.RELIC_ONE_IN) == 0) start(p, level, team, ids.get(r.nextInt(ids.size())), "");
    }

    /** Begins an adventure for a party, at a place of its own on this planet. Whether there was room for it. */
    static boolean start(ServerPlayer p, PlanetLevel level, UUID team, String id, String giver) {
        Adventure a = Adventure.REGISTRY.get(id).orElse(null);
        String planet = Planets.dim(level);
        if (a == null) {
            giveUp(p.server, team, giver, id, planet);
            return false;
        }
        Data d = Data.get(p.server);
        int serial = d.get().serial() + 1;
        int[] at = spot(level, a, planet, Empires.seed(p.server) ^ (team + planet).hashCode() * 0x9E3779B97F4A7C15L ^ serial);
        if (at == null) {
            Notify.chat(p, Notify.Tone.NOTE, "voyage.adventure.no_room", a.name());
            giveUp(p.server, team, giver, id, planet);
            return false;
        }
        State s = AdventureRules.start(a);
        long roll = Empires.seed(p.server) ^ (team + "|" + planet).hashCode() * 0xD6E8FEB86659FD93L ^ serial;
        SitePlan plan = a.aboard() ? SitePlan.ship(Math.floorMod(serial, 4)) : SitePlan.roll(roll);
        d.update(b -> b.run(new Run(team, id, giver, planet, serial, at[0], at[1], at[2], at[3], at[4], false, s.goal(), s.count(), s.left(), a.days(), WorldClock.day(p.server), true, plan.write(), 0)));
        for (ServerPlayer o : party(p.server, team)) {
            Notify.chat(o, Notify.Tone.NEWS, "voyage.adventure.starts", a.name(), a.text());
            Notify.title(o, Component.literal(a.name()), Notify.text("voyage.adventure.sub"));
        }
        return true;
    }

    /** An empire takes back what it asked for, where it can't be done. */
    private static void giveUp(MinecraftServer server, UUID team, String giver, String id, String planet) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.Board b = d.boards.get(Empires.key(team, giver));
        if (b != null && b.open.removeIf(j -> j.kind() == EmpireJob.Kind.ADVENTURE && j.target().equals(id + "|" + planet))) d.setDirty();
    }

    /** Dry, fairly level ground near where ships land, off everybody's land, away from towns, ruins and other parties' sites; with where its way ends. */
    @Nullable
    private static int[] spot(PlanetLevel level, Adventure a, String planet, long seed) {
        MinecraftServer server = level.getServer();
        if (Sanctuaries.is(server, planet)) return null; // what comes for a party would come for the animals kept there
        var pads = level.recipe().script().pads();
        int px = pads.isEmpty() ? 0 : pads.getFirst().x(), pz = pads.isEmpty() ? 0 : pads.getFirst().z();
        List<int[]> taken = new ArrayList<>();
        for (Run r : Data.get(server).get().runs().values()) if (r.planet().equals(planet)) taken.add(new int[]{r.x(), r.z()});
        Data.get(server).get().ground().forEach((k, u) -> { if (k.contains("|" + planet + "|")) taken.add(new int[]{u.x(), u.z()}); });
        int reach = a.aboard() ? 10 : SitePlan.RADIUS, uneven = a.aboard() ? 6 : SitePlan.LEVEL;
        for (int n = 0; n < AdventureRules.TRIES; n++) {
            int[] by = AdventureRules.place(seed, n);
            int x = px + by[0], z = pz + by[1];
            if (!AdventureRules.apart(x, z, taken, AdventureRules.APART)) continue;
            if (level.recipe().sites().stream().anyMatch(s -> s.covers(x, z, reach + 8))) continue;
            if (!free(level, x, z, reach + AdventureRules.CLEAR_OF_LAND) || PlanetPeoples.near(level, new BlockPos(x, 64, z), 64)) continue;
            Integer y = flat(level, x, z, reach, uneven);
            if (y == null || !SiteBuilder.untouched(level, x, z, reach)) continue;
            int far = a.goals().stream().mapToInt(Goal::distance).max().orElse(0);
            int[] end = {x, z};
            if (far > 0) {
                end = end(level, x, z, far, seed + n);
                if (end == null) continue;
            }
            return new int[]{x, y, z, end[0], end[1]};
        }
        return null;
    }

    /** Whether nobody holds land within this of a place: no claim, and no ground an Outpost works. */
    private static boolean free(PlanetLevel level, int x, int z, int reach) {
        for (int dx = -reach; dx <= reach + 15; dx += 16) for (int dz = -reach; dz <= reach + 15; dz += 16)
            if (Claims.ownerAt(level.getServer(), level.dimension(), new BlockPos(x + Math.min(dx, reach), 64, z + Math.min(dz, reach))).isPresent()) return false;
        String dim = Voyage.dim(level);
        double off = TerraRules.REACH + reach;
        return Voyage.Data.get(level.getServer()).allOutposts().stream().noneMatch(o -> o.dim().equals(dim) && o.distanceSq(x, z) < off * off);
    }

    @Nullable
    private static Integer flat(PlanetLevel level, int x, int z, int reach, int uneven) {
        var y = SiteBuilder.ground(level, x, z);
        if (y.isEmpty()) return null;
        for (var r : level.recipe().depth().rises()) if (Math.hypot(r.x() - x, r.z() - z) < r.reach() + reach * 1.5) return null; // nor any corner of it under an isle
        for (int[] o : new int[][]{{reach, 0}, {-reach, 0}, {0, reach}, {0, -reach}}) {
            var h = SiteBuilder.ground(level, x + o[0], z + o[1]);
            if (h.isEmpty() || Math.abs(h.getAsInt() - y.getAsInt()) > uneven) return null;
        }
        return y.getAsInt();
    }

    @Nullable
    private static int[] end(PlanetLevel level, int x, int z, int far, long seed) {
        int turn = Math.floorMod(Long.hashCode(seed * 0xBF58476D1CE4E5B9L), 12);
        for (int i = 0; i < 12; i++) {
            double angle = (turn + i) * Math.PI / 6;
            int ex = x + (int) Math.round(Math.cos(angle) * far), ez = z + (int) Math.round(Math.sin(angle) * far);
            if (SiteBuilder.ground(level, ex, ez).isPresent() && free(level, ex, ez, 8) && !PlanetPeoples.near(level, new BlockPos(ex, 64, ez), 16)) return new int[]{ex, ez};
        }
        return null;
    }

    // ---- once a second -----------------------------------------------------------------------------------------

    private static List<ServerPlayer> party(MinecraftServer server, UUID team) {
        return server.getPlayerList().getPlayers().stream().filter(p -> !p.isSpectator() && RelicHunt.team(server, p.getUUID()).equals(team)).toList();
    }

    private static void second(MinecraftServer server) {
        long today = WorldClock.day(server);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!(p.level() instanceof PlanetLevel)) AdventureWays.stone(p, false);
            if (p.isSpectator() || !(p.level() instanceof PlanetLevel level)) continue;
            String planet = Planets.dim(level);
            AdventureWays.stone(p, Data.get(server).get().runs().values().stream().anyMatch(r -> r.raised() && !r.ways().isEmpty() && r.planet().equals(planet) && flat(p, r.x(), r.z()) < AdventureRules.STONE_RANGE));
            arrive(p, level, planet, RelicHunt.team(server, p.getUUID()), today);
            tidy(p, level, planet);
        }
        for (Run r : List.copyOf(Data.get(server).get().runs().values())) second(server, r, today);
    }

    private static void second(MinecraftServer server, Run r, long today) {
        Adventure a = Adventure.REGISTRY.get(r.adventure()).orElse(null);
        List<ServerPlayer> all = party(server, r.team());
        if (a == null || gone(server, r)) { // its file is gone, or its party
            end(server, r, null, List.of(), false);
            return;
        }
        // Only a day one of them played counts.
        if (today != r.day()) {
            r = r.on(AdventureRules.daysLeft(r.days(), r.played()), today, !all.isEmpty());
            if (r.days() <= 0) {
                end(server, r, a, all, false);
                return;
            }
        } else if (!r.played() && !all.isEmpty()) r = r.on(r.days(), r.day(), true);
        Live l = live(r);
        List<ServerPlayer> here = new ArrayList<>(), aboard = new ArrayList<>();
        PlanetLevel level = null;
        int plot = plot(l);
        for (ServerPlayer p : all) {
            if (plot != 0 && Interiors.plotOf(p) == plot) aboard.add(p);
            else if (p.level() instanceof PlanetLevel made && Planets.dim(made).equals(r.planet())) {
                here.add(p);
                level = made;
            }
        }
        show(l, a, r, here, aboard);
        if (here.isEmpty() && aboard.isEmpty()) {
            if (++l.empty == PATIENCE) putAway(server, r, l);
            save(server, r);
            return;
        }
        l.empty = 0;
        if (level == null && Jumps.level(server, r.planet()) instanceof PlanetLevel open) level = open;
        if (level == null) return;
        r = play(server, level, a, r, l, here, aboard, plot);
        if (r != null) save(server, r);
    }

    /** Whether there is no such party any more: a lone player who joined a town, or a town that is no more. */
    private static boolean gone(MinecraftServer server, Run r) {
        boolean town = dev.primordia.neoforge.civ.TownSavedData.get(server).get(r.team()).isPresent();
        return !town && (!r.giver().isEmpty() || !RelicHunt.team(server, r.team()).equals(r.team()));
    }

    private static void save(MinecraftServer server, Run r) {
        Data.get(server).update(b -> b.runs().containsKey(r.key()) ? b.run(r) : b);
    }

    private static int plot(Live l) {
        var b = l.wreck == null ? null : Boarding.ofPrize(l.wreck);
        return b == null ? 0 : b.plot;
    }

    /** One second with some of the party there. Returns how it stands, or null if it is over. */
    @Nullable
    private static Run play(MinecraftServer server, PlanetLevel level, Adventure a, Run r, Live l, List<ServerPlayer> here, List<ServerPlayer> aboard, int plot) {
        double nearest = here.stream().mapToDouble(p -> flat(p, r.x(), r.z())).min().orElse(0);
        SitePlan plan = r.plan();
        int reach = a.aboard() ? 4 : plan != null ? SitePlan.RADIUS : a.site().radius + 2;
        Run now = r;
        if (nearest < AdventureRules.PARTY_RANGE && SiteBuilder.loaded(level, r.x(), r.z(), reach)) {
            if (a.aboard()) wreck(level, r, l);
            else if (!r.raised()) {
                if (!SiteBuilder.untouched(level, r.x(), r.z(), reach)) { // somebody built here since: another place
                    int[] at = spot(level, a, r.planet(), Empires.seed(server) ^ r.site().hashCode());
                    if (at == null) {
                        end(server, r, a, here, false);
                        return null;
                    }
                    return new Run(r.team(), r.adventure(), r.giver(), r.planet(), r.serial(), at[0], at[1], at[2], at[3], at[4], false, r.goal(), r.count(), r.left(), r.days(), r.day(), r.played(), r.ways(), 0);
                }
                SiteBuilder.Undo u = plan != null ? SiteBuilder.raise(level, SitePieces.build(a.site(), plan, r.site().hashCode()), r.x(), r.y(), r.z()) : SiteBuilder.raise(level, new Site(a.site(), r.x(), r.z(), Math.floorMod(r.serial(), 4), r.site().hashCode()), r.y());
                Data.get(server).update(b -> b.ground(r.site(), u));
                now = r.raisedNow();
            }
        }
        if (plan != null) now = AdventureWays.second(level, now, plan, l, a.aboard(), here);
        flee(level, now, l);
        Goal g = AdventureRules.goal(a, now.state());
        boolean inside = a.aboard();
        boolean entered = plan == null ? nearest <= AdventureRules.REACH : now.raised() && here.stream().anyMatch(p -> plan.at(p.getX() - r.x() - 0.5, p.getY() - r.y(), p.getZ() - r.z() - 0.5) == SitePlan.INSIDE);
        // Where the goal's thing is: in the ruin, or at the helm of the ship.
        ServerLevel at = inside && plot != 0 ? server.getLevel(Interiors.KEY) : level;
        Vec3 thing = inside && plot != 0 ? helm(server, plot) : new Vec3(r.x() + 0.5, r.y(), r.z() + 0.5);
        List<ServerPlayer> by = inside && plot != 0 ? aboard : inside && g.act() != Act.CARRY ? List.of() : here;
        AdventureRules.Seen seen = switch (g.act()) {
            case REACH -> new AdventureRules.Seen(inside ? !aboard.isEmpty() : entered, 0, false, false);
            case DEFEND -> defend(level, at, thing, g, now, l, by, inside);
            case DEFEAT -> defeat(level, thing, g, now, l, here);
            case ESCORT -> escort(level, thing, g, now, l, here);
            case CARRY -> carry(server, level, at, thing, g, now, l, here, aboard, by, inside);
        };
        guide(level, at, thing, g, now, l, here, inside);
        var step = AdventureRules.step(a, now.state(), seen);
        now = now.with(step.state());
        if (step.outcome() == AdventureRules.Outcome.NEXT || step.outcome() == AdventureRules.Outcome.DONE) AdventurePath.of(g.act(), l.tally).ifPresent(how -> {
            List<ServerPlayer> all = new ArrayList<>(here);
            all.addAll(aboard);
            for (ServerPlayer p : all) if (aboard.contains(p) || flat(p, r.x(), r.z()) <= AdventureRules.PARTY_RANGE) {
                AdventureWays.path(p, how);
                Notify.chat(p, Notify.Tone.NEWS, "voyage.adventure.path." + g.act().id + "." + how.id, g.who());
            }
        });
        switch (step.outcome()) {
            case GOES_ON -> {}
            case NEXT -> {
                next(server, l);
                Goal then = AdventureRules.goal(a, now.state());
                for (List<ServerPlayer> some : List.of(here, aboard)) for (ServerPlayer p : some) {
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.adventure.goal." + then.act().id, then.who());
                    p.playNotifySound(PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 1f);
                }
            }
            case DONE, FAILED -> {
                List<ServerPlayer> there = new ArrayList<>(aboard);
                for (ServerPlayer p : here) if (flat(p, r.x(), r.z()) <= AdventureRules.PARTY_RANGE) there.add(p);
                end(server, now, a, there, step.outcome() == AdventureRules.Outcome.DONE);
                return null;
            }
        }
        return now;
    }

    private static double flat(Entity p, double x, double z) {
        return Math.hypot(p.getX() - x - 0.5, p.getZ() - z - 0.5);
    }

    private static int ring(PlanetLevel level) {
        return Planets.entryAt(level).map(e -> e.getValue().ring()).orElse(1);
    }

    // ---- the goals ---------------------------------------------------------------------------------------------

    private static AdventureRules.Seen defend(PlanetLevel planet, ServerLevel at, Vec3 stand, Goal g, Run r, Live l, List<ServerPlayer> by, boolean inside) {
        SitePlan plan = inside ? null : r.plan();
        boolean near = by.stream().anyMatch(p -> p.position().distanceTo(stand) <= AdventureRules.HOLD);
        if (near && AdventureRules.wave(g, r.count())) {
            l.hiding = l.hiding.wave();
            if (l.hiding.hollow() >= 0 && !l.hiding.hidden()) for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.DANGER, "voyage.adventure.found_out", g.who());
            foes(planet, at, stand, g, r, l, by, inside);
        }
        ServerPlayer mover = plan == null ? null : move(at, stand, g, r, plan, l, by);
        Vec3 thing = mover != null ? mover.position() : l.hiding.hollow() >= 0 ? AdventureWays.hollow(r, plan, l.hiding.hollow()) : stand;
        boolean hidden = mover == null && l.hiding.hidden();
        // A foe left alone goes for the thing and gnaws at it. One that is being fought has no time to, and one that can't find it looks about.
        int gnaw = 0, fooled = 0;
        for (CreatureEntity c : out(at, l)) {
            ServerPlayer close = near(by, c.position(), 8);
            c.setTarget(close);
            Vec3 to = hidden ? stand : thing;
            if (close == null) c.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
            boolean fought = c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 60;
            if (!near || fought || c.position().distanceTo(to) > AdventureRules.GNAW + c.getBbWidth() / 2) continue;
            if (!hidden) gnaw += mover == null ? 1 : 0;
            else if (l.fooled.add(c.getUUID())) fooled++;
        }
        if (fooled > 0) l.tally = l.tally.fool(fooled);
        if (gnaw > 0) at.playSound(null, BlockPos.containing(thing), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.4f, 1.2f);
        int hits = l.hits;
        l.hits = 0;
        return new AdventureRules.Seen(near, gnaw + hits, false, false);
    }

    /** What is kept can be taken up by keeping low at it, and put in a hollow of the heart's back wall. Who has it in hand now, if anybody. */
    @Nullable
    private static ServerPlayer move(ServerLevel at, Vec3 stand, Goal g, Run r, SitePlan plan, Live l, List<ServerPlayer> by) {
        if (l.carrier == null) {
            Vec3 thing = l.hiding.hollow() >= 0 ? AdventureWays.hollow(r, plan, l.hiding.hollow()) : stand;
            for (ServerPlayer p : by) {
                if (!p.isShiftKeyDown() || p.position().distanceTo(thing) > AdventureRules.TAKE) l.rest(p, "lift");
                else if (l.work(p, "lift")) {
                    l.carrier = p.getUUID();
                    l.from = l.hiding.hollow();
                    l.hiding = AdventureRules.Hiding.STAND;
                    Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.lifted", g.who());
                    return p;
                }
            }
            return null;
        }
        ServerPlayer p = by.stream().filter(x -> x.getUUID().equals(l.carrier) && x.isAlive()).findFirst().orElse(null);
        if (p == null || plan.at(p.getX() - r.x() - 0.5, p.getY() - r.y(), p.getZ() - r.z() - 0.5) != SitePlan.INSIDE) { // it goes back on its stand
            l.carrier = null;
            l.hiding = AdventureRules.Hiding.STAND;
            return null;
        }
        at.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + p.getBbHeight() + 0.4, p.getZ(), 2, 0.1, 0.1, 0.1, 0);
        for (int n = 0; n < 2; n++) {
            Vec3 hollow = AdventureWays.hollow(r, plan, n);
            if (n == l.from) continue;
            light(at, hollow, ParticleTypes.HAPPY_VILLAGER);
            if (p.position().distanceTo(hollow) > AdventureRules.TUCK) continue;
            l.carrier = null;
            l.hiding = AdventureRules.Hiding.in(n);
            l.fooled.clear();
            at.playSound(null, p.blockPosition(), SoundEvents.DECORATED_POT_INSERT, SoundSource.PLAYERS, 1f, 0.8f);
            Notify.bar(p, Notify.Tone.NEWS, "voyage.adventure.tucked", g.who());
            return null;
        }
        return p;
    }

    private static AdventureRules.Seen defeat(PlanetLevel level, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here) {
        ServerPlayer p = near(here, thing, 48);
        CreatureEntity beast = one(level, l);
        if (!l.dead && beast == null && l.wooed) { // won over, and gone to its new home already
            l.dead = true;
            l.tally = l.tally.calm();
        }
        if (!l.dead && beast == null && p != null) {
            SitePlan plan = r.plan();
            Vec3 den = plan == null ? thing.add(9, 0, 0) : AdventureWays.back(r, plan);
            beast = make(level, level, Finds.guardianDesign(level, r.serial()), den, r);
            beast.setRank(StageGoals.Rank.ALPHA);
            beast.setGivenName(g.who());
            BlockPos at = BlockPos.containing(thing);
            LairSites.settle(level, beast, BlockPos.containing(den), at);
            level.addFreshEntity(beast);
            level.playSound(null, at, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1f, 0.8f);
            l.one = beast.getUUID();
            if (!l.ambushed) foes(level, level, thing, g, r, l, here, false);
            l.ambushed = true;
        }
        if (beast != null && !l.dead) {
            l.wooed = beast.impress().active();
            if (AdventureWays.calm(beast, here)) {
                l.dead = true;
                l.tally = l.tally.calm();
                beast.setTarget(null);
                beast.getPersistentData().remove(OF); // it goes its own way
                l.one = null;
            } else if (beast.isKnockedOut()) { // stunned is beaten, and it may live
                l.dead = true;
                l.tally = l.tally.stun();
            } else if (AdventureWays.courted(beast, here)) beast.setTarget(null);
            else if (beast.getTarget() == null && p != null) beast.setTarget(p);
        }
        hunt(level, l, here);
        return new AdventureRules.Seen(p != null, 0, false, l.dead);
    }

    private static AdventureRules.Seen escort(PlanetLevel level, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here) {
        CreatureEntity friend = one(level, l);
        if (!l.dead && friend == null && near(here, thing, 32) != null) {
            friend = make(level, level, Presets.ALL.get("starter").apply(UUID.randomUUID()), thing.add(2, 0, 2), r);
            friend.getPersistentData().putBoolean(FRIEND, true);
            friend.setGivenName(g.who());
            friend.setCustomNameVisible(true);
            var health = friend.getAttribute(Attributes.MAX_HEALTH);
            if (health != null) health.setBaseValue(FRIEND_HEALTH);
            friend.setHealth(friend.getMaxHealth());
            friend.goalSelector.removeAllGoals(x -> true);
            friend.targetSelector.removeAllGoals(x -> true);
            friend.goalSelector.addGoal(0, new FloatGoal(friend));
            LairSites.settle(level, friend, friend.blockPosition(), friend.blockPosition());
            level.addFreshEntity(friend);
            l.one = friend.getUUID();
        }
        if (friend == null) return new AdventureRules.Seen(false, 0, false, l.dead);
        ServerPlayer p = friend.getVehicle() instanceof ServerPlayer bearer ? bearer : near(here, friend.position(), 24);
        friend.setAirSupply(friend.getMaxAirSupply());
        if (!friend.isPassenger()) for (ServerPlayer o : here) {
            if (!o.isShiftKeyDown() || o.distanceTo(friend) > 3 || o.isVehicle() || o.isPassenger()) l.rest(o, "bear");
            else if (l.work(o, "bear")) {
                Way.Body b = AdventureWays.body(o);
                if (b.height() < AdventureRules.BEARS && !b.strong()) Notify.bar(o, Notify.Tone.NOTE, "voyage.adventure.too_small", g.who());
                else if (friend.startRiding(o, true)) {
                    o.connection.send(new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(o)); // nobody tells a player of their own riders
                    Notify.bar(o, Notify.Tone.NEWS, "voyage.adventure.on_back", g.who());
                    break;
                }
            }
        }
        if (p != null) l.tally = l.tally.went(friend.isPassenger());
        if (friend.isPassenger()) friend.getNavigation().stop();
        else if (p != null && friend.distanceTo(p) > 3) friend.getNavigation().moveTo(p, 1.25);
        else friend.getNavigation().stop();
        double left = flat(friend, r.ex(), r.ez());
        if (!l.ambushed && left < g.distance() * 0.6 && p != null) {
            l.ambushed = true;
            foes(level, level, friend.position(), g, r, l, here, false);
        }
        int n = 0;
        for (CreatureEntity c : out(level, l)) c.setTarget(n++ % 2 == 0 ? friend : Optional.<LivingEntity>ofNullable(near(here, c.position(), 24)).orElse(friend));
        return new AdventureRules.Seen(p != null, 0, left <= AdventureRules.ARRIVE && p != null, l.dead);
    }

    /** Who has what is carried: one of the party, or a creature of theirs it was handed to. */
    @Nullable
    private static LivingEntity carrier(MinecraftServer server, Live l, PlanetLevel level, List<ServerPlayer> here, List<ServerPlayer> aboard) {
        if (l.carrier == null) return null;
        ServerPlayer p = server.getPlayerList().getPlayer(l.carrier);
        if (p != null) return p.isAlive() && (here.contains(p) || aboard.contains(p)) ? p : null;
        for (ServerLevel at : List.of(level, server.getLevel(Interiors.KEY) == null ? level : server.getLevel(Interiors.KEY)))
            if (at.getEntity(l.carrier) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) return c;
        return null;
    }

    private static AdventureRules.Seen carry(MinecraftServer server, PlanetLevel level, ServerLevel at, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here, List<ServerPlayer> aboard, List<ServerPlayer> by, boolean inside) {
        LivingEntity has = carrier(server, l, level, here, aboard);
        if (l.carrier != null && has == null) { // it is back where it was
            l.carrier = null;
            for (ServerPlayer p : here) Notify.bar(p, Notify.Tone.NOTE, "voyage.adventure.left_behind", g.who());
        }
        // Aboard, it can only be taken up inside.
        if (has == null && (!inside || at != level)) {
            ServerPlayer takes = near(by, thing, AdventureRules.TAKE);
            if (takes != null) {
                has = takes;
                l.carrier = has.getUUID();
                Notify.alert(takes, Notify.text("voyage.adventure.taken", g.who()));
                at.playSound(null, has.blockPosition(), SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1f, 1.2f);
                if (!l.ambushed) foes(level, at, thing, g, r, l, by, inside);
                l.ambushed = true;
            }
        }
        int hits = l.hits;
        l.hits = 0;
        if (has == null) return new AdventureRules.Seen(false, 0, false, false);
        if (has instanceof ServerPlayer p) {
            Way.Body b = AdventureWays.body(p);
            if (!b.strong()) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, true, false));
            if (b.arms() < AdventureRules.SPARE_ARMS) p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 0, true, false)); // its hands are full
        }
        ((ServerLevel) has.level()).sendParticles(ParticleTypes.END_ROD, has.getX(), has.getY() + has.getBbHeight() + 0.4, has.getZ(), 2, 0.1, 0.1, 0.1, 0);
        if (inside || r.plan() == null) hunt(at, l, by);
        else for (CreatureEntity c : out(level, l)) { // they come in to look, and go for whoever they see
            if (c.getTarget() != null && c.getTarget().isAlive() && c.distanceTo(c.getTarget()) < 32) continue;
            LivingEntity seen = AdventureWays.sees(c, has) ? has : here.stream().filter(p -> AdventureWays.sees(c, p)).findFirst().orElse(null);
            c.setTarget(seen);
            if (seen == null) c.getNavigation().moveTo(thing.x, thing.y, thing.z, 1);
        }
        LivingEntity who = has;
        if (hits > 0 || out((ServerLevel) has.level(), l).stream().anyMatch(c -> c.getTarget() == who)) l.tally = l.tally.notice();
        return new AdventureRules.Seen(true, hits, has.level() == level && flat(has, r.ex(), r.ez()) <= AdventureRules.ARRIVE, false);
    }

    /** Where a thing or the end of the way is, shown by light and told now and then to who is far from it. */
    private static void guide(PlanetLevel level, ServerLevel at, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here, boolean inside) {
        boolean out = g.act() == Act.ESCORT || g.act() == Act.CARRY && l.carrier != null;
        if (out) light(level, new Vec3(r.ex() + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, r.ex(), r.ez()), r.ez() + 0.5), ParticleTypes.HAPPY_VILLAGER);
        else if (g.act() != Act.DEFEAT) light(at, thing, ParticleTypes.END_ROD);
        if (++l.guided % TELL_EVERY != 1) return;
        for (ServerPlayer p : here) {
            double dx = (out ? r.ex() : r.x()) + 0.5 - p.getX(), dz = (out ? r.ez() : r.z()) + 0.5 - p.getZ(), d = Math.hypot(dx, dz);
            if (d > (out ? AdventureRules.ARRIVE : TELL_FROM)) Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.way", (int) Math.round(d), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
            else if (inside && !out) Notify.bar(p, Notify.Tone.HINT, "voyage.adventure.go_in");
        }
    }

    private static void light(ServerLevel level, Vec3 at, ParticleOptions what) {
        level.sendParticles(what, at.x, at.y + 1.5, at.z, 8, 0.15, 1.5, 0.15, 0.01);
    }

    // ---- creatures ---------------------------------------------------------------------------------------------

    @Nullable
    private static ServerPlayer near(List<ServerPlayer> of, Vec3 at, double range) {
        ServerPlayer best = null;
        for (ServerPlayer p : of) if (p.isAlive() && p.position().distanceTo(at) <= range && (best == null || p.position().distanceTo(at) < best.position().distanceTo(at))) best = p;
        return best;
    }

    private static List<CreatureEntity> out(ServerLevel level, Live l) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : l.foes) if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && !c.isKnockedOut() && !l.flees.containsKey(id)) out.add(c);
        return out;
    }

    @Nullable
    private static CreatureEntity one(ServerLevel level, Live l) {
        return l.one != null && level.getEntity(l.one) instanceof CreatureEntity c && c.isAlive() ? c : null;
    }

    private static void hunt(ServerLevel level, Live l, List<ServerPlayer> of) {
        for (CreatureEntity c : out(level, l)) if (!l.flees.containsKey(c.getUUID()) && (c.getTarget() == null || !c.getTarget().isAlive())) c.setTarget(near(of, c.position(), 32));
    }

    static CreatureEntity make(PlanetLevel planet, ServerLevel level, @Nullable Genome design, Vec3 at, Run r) {
        CreatureEntity c = java.util.Objects.requireNonNull(Primordia.CREATURE.get().create(level));
        c.setGenome(design != null ? design : Presets.ALL.get("starter").apply(UUID.randomUUID()));
        c.moveTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        c.getPersistentData().putString(OF, r.site());
        c.setPersistenceRequired(); // it goes when its goal does, not when they look away
        return c;
    }

    /** A wave of foes: hunters of the planet's own, or in a ship's rooms small ones that got in. */
    private static void foes(PlanetLevel planet, ServerLevel level, Vec3 round, Goal g, Run r, Live l, List<ServerPlayer> by, boolean inside) {
        int n = AdventureRules.foes(g, ring(planet), out(level, l).size());
        for (int i = 0; i < n; i++) {
            Genome design = Finds.guardianDesign(planet, r.serial());
            if (inside && design != null) design = GenomeEdits.reshape(design, 0.8, 0.18);
            Vec3 at;
            SitePlan plan = inside || g.act() == Act.ESCORT ? null : r.plan();
            if (plan != null) at = AdventureWays.front(r, plan, i); // walls all round: they come as anybody may
            else if (inside) at = door(level.getServer(), plot(l)).add((i % 2) * 0.6 - 0.3, 0, (i / 2) * 0.6 - 0.3);
            else {
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                at = round.add(Math.cos(a) * 14, 0, Math.sin(a) * 14);
            }
            CreatureEntity c = make(planet, level, design, at, r);
            if (!inside) LairSites.settle(level, c, BlockPos.containing(at), BlockPos.containing(round));
            level.addFreshEntity(c);
            if (plan == null || g.act() != Act.CARRY) c.setTarget(near(by, c.position(), 32));
            l.foes.add(c.getUUID());
        }
        if (n > 0) level.playSound(null, BlockPos.containing(round), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.6f, 1.6f);
    }

    /** The next goal starts with nothing left of the last but the ruin. */
    private static void next(MinecraftServer server, Live l) {
        discard(server, l);
        l.dead = l.ambushed = l.wooed = false;
        l.tally = AdventurePath.Tally.NONE;
        l.hiding = AdventureRules.Hiding.STAND;
        l.from = -1;
        for (Set<UUID> some : List.of(l.heardRoar.keySet(), l.flees.keySet(), l.fooled)) some.clear();
        l.work.clear();
        l.carrier = null;
        l.hits = 0;
        l.guided = 0;
    }

    /** Whether a creature is no longer the adventure's to put away: somebody won it over, or stunned it and still may. */
    private static boolean kept(CreatureEntity c) {
        return c.isTame() || c.isKnockedOut() && !c.getPersistentData().getBoolean(FRIEND);
    }

    private static void discard(MinecraftServer server, Live l) {
        for (UUID id : l.foes) away(server, id);
        if (l.one != null) away(server, l.one);
        l.foes.clear();
        l.one = null;
    }

    private static void away(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) if (level.getEntity(id) instanceof CreatureEntity c) {
            if (kept(c)) c.getPersistentData().remove(OF);
            else {
                Entity bearer = c.getVehicle();
                c.discard();
                if (bearer instanceof ServerPlayer p) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(p));
            }
        }
    }

    // ---- the ship ----------------------------------------------------------------------------------------------

    /** The ship an adventure is played in, lying at its site: put out when some of the party are near. */
    private static void wreck(PlanetLevel level, Run r, Live l) {
        if (l.wreck != null && level.getEntity(l.wreck) instanceof WreckEntity) return;
        if (plot(l) != 0) return;
        WreckEntity w = new WreckEntity(Hulks.HULK.get(), level);
        w.dress(ShipLayout.starter(Hull.HAULER));
        w.run = r.site();
        w.team = r.team();
        w.moveTo(r.x() + 0.5, r.y() + 0.2, r.z() + 0.5, r.plan() == null ? Math.floorMod(r.serial() * 77, 360) : (90 + 90 * r.plan().quarter(0)) % 360, 0); // its Bay door is the front
        level.addFreshEntity(w);
        l.wreck = w.getUUID();
    }

    /** A place in a wreck's rooms, in the world of rooms. */
    private static Vec3 in(int plot, @Nullable Rooms.Entry e) {
        Rooms.Corner c = Rooms.corner(plot);
        return e == null ? new Vec3(c.x(), c.y(), c.z()) : new Vec3(c.x() + e.x(), c.y() + e.y(), c.z() + e.z());
    }

    private static Vec3 helm(MinecraftServer server, int plot) {
        Rooms.Posts posts = Interiors.posts(server, plot);
        return in(plot, posts.beside().isEmpty() ? posts.helm() : posts.beside().getFirst());
    }

    private static Vec3 door(MinecraftServer server, int plot) {
        String design = Boarding.design(plot);
        return in(plot, design == null ? null : Interiors.shellOf(design).entry());
    }

    /** A ship that came down, for an adventure. Its party goes in by its Bay door; to anyone else it is only a wreck. Never saved. */
    static final class WreckEntity extends Hulks.HulkEntity {
        @Nullable String run;
        @Nullable UUID team;

        WreckEntity(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
        }

        /** Nobody's to claim or strip, not even its party's: it pays only what the adventure pays. */
        @Override
        boolean isFor(ServerPlayer p) {
            return false;
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p && hand == InteractionHand.MAIN_HAND && mayGoIn(p)) goIn(p, this);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        /** Whether the side of it they stand at lets them in. Somebody else's party is told off by {@link #goIn}. */
        private boolean mayGoIn(ServerPlayer p) {
            if (!RelicHunt.team(p.server, p.getUUID()).equals(team)) return true;
            Run r = Data.get(p.server).get().runs().values().stream().filter(x -> x.site().equals(run)).findFirst().orElse(null);
            return r == null || r.plan() == null || AdventureWays.mayBoard(p, r, r.plan(), live(r), this);
        }

        @Override
        protected void onSecond(ServerLevel level) {
            Live l = run == null ? null : live.get().get(run);
            if (l == null || !getUUID().equals(l.wreck)) {
                discard();
                return;
            }
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 1, 0.8, 0.3, 0.8, 0.01);
        }
    }

    private static boolean goIn(ServerPlayer p, WreckEntity w) {
        UUID team = RelicHunt.team(p.server, p.getUUID());
        if (!team.equals(w.team)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.adventure.not_yours");
            return false;
        }
        return Boarding.enterWreck(p, w, team.toString());
    }

    // ---- the end -----------------------------------------------------------------------------------------------

    /** Ends an adventure: everyone of the party there is paid if it went well, and what it put out is put away. */
    private static void end(MinecraftServer server, Run r, @Nullable Adventure a, List<ServerPlayer> there, boolean won) {
        Data d = Data.get(server);
        Live l = live(r);
        putAway(server, r, l);
        l.bar.removeAllPlayers();
        live.get().remove(r.site());
        d.update(b -> b.without(r));
        if (!r.giver().isEmpty()) {
            java.util.function.Predicate<EmpireJob> which = j -> j.kind() == EmpireJob.Kind.ADVENTURE && j.target().equals(r.adventure() + "|" + r.planet());
            long tomorrow = WorldClock.day(server) + 1;
            Jobs.change(server, r.team(), r.giver(), which, won ? j -> j.counted(1) : j -> j.withBase((int) Math.min(Integer.MAX_VALUE, tomorrow)));
        }
        if (a == null) return;
        for (ServerPlayer p : there) if (won) pay(p, r, a);
        else Notify.chat(p, Notify.Tone.DANGER, r.giver().isEmpty() ? "voyage.adventure.lost" : "voyage.adventure.lost_tomorrow", a.name());
    }

    private static void pay(ServerPlayer p, Run r, Adventure a) {
        Data d = Data.get(p.server);
        long today = WorldClock.day(p.server);
        Finished before = d.get().of(p.getUUID(), r.adventure());
        int dna = AdventureRules.dna(a, before.times(), before.day() == today);
        d.update(b -> b.finished(p.getUUID(), r.adventure(), today));
        if (dna > 0) Progression.giveDna(p, dna, "the adventure " + a.name());
        if (dna > 0 && Jumps.level(p.server, r.planet()) instanceof PlanetLevel level) AdventureWays.step(p, level, r.serial());
        if (before.times() == 0) a.gear().ifPresent(k -> reward(p, k));
        Notify.Toast.of("adventures").title("voyage.adventure.done", a.name()).detail(Notify.text(r.giver().isEmpty() ? "voyage.adventure.done_found" : "voyage.adventure.done_job", dna)).send(p);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.8f, 1f);
        NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.ADVENTURE_DONE, r.adventure()));
    }

    /** The tier of a piece after the player's own, as far as an empire would sell it. */
    private static void reward(ServerPlayer p, GearRules.Kind k) {
        int tier = CaptainGear.next(p, k);
        if (tier > 0) CaptainGear.hand(p, k, tier);
    }

    /** Takes in the creatures and the ship, with everybody in it put out first. */
    private static void putAway(MinecraftServer server, Run r, Live l) {
        next(server, l);
        if (l.guard != null) away(server, l.guard);
        l.guard = null;
        l.guardFell = l.guardWooed = false;
        if (l.wreck == null) return;
        var b = Boarding.ofPrize(l.wreck);
        if (b != null) Boarding.end(server, b, false);
        Jumps.find(server, l.wreck).ifPresent(Entity::discard);
        l.wreck = null;
    }

    /** Takes away the ruins of adventures that are over, once nobody stands by them. */
    private static void tidy(ServerPlayer by, PlanetLevel level, String planet) {
        Book b = Data.get(by.server).get();
        if (b.ground().isEmpty()) return;
        Set<String> on = new HashSet<>();
        for (Run r : b.runs().values()) on.add(r.site());
        for (var e : b.ground().entrySet()) {
            if (on.contains(e.getKey()) || !e.getKey().contains("|" + planet + "|")) continue;
            SiteBuilder.Undo u = e.getValue();
            if (level.players().stream().anyMatch(p -> !p.isSpectator() && flat(p, u.x(), u.z()) < LEAVE) || !SiteBuilder.loaded(level, u)) continue;
            SiteBuilder.clear(level, u);
            Data.get(by.server).update(x -> x.ground(e.getKey(), null));
        }
    }

    /** The bar at the top of the screen: what to do, and how far along it is. */
    private static void show(Live l, Adventure a, Run r, List<ServerPlayer> here, List<ServerPlayer> aboard) {
        Goal g = AdventureRules.goal(a, r.state());
        double way = 0;
        if (l.one != null) for (ServerPlayer p : here) if (p.serverLevel().getEntity(l.one) instanceof CreatureEntity c) {
            way = g.act() == Act.DEFEAT ? 1 - c.getHealth() / c.getMaxHealth() : 1 - flat(c, r.ex(), r.ez()) / Math.max(1, g.distance());
            break;
        }
        l.bar.setName(Notify.text("voyage.adventure.bar", a.name(), Notify.text("voyage.adventure.short." + (a.aboard() && g.act() == Act.REACH ? "board" : g.act().id), g.who())));
        l.bar.setProgress(AdventureRules.bar(g, r.state(), way));
        l.bar.setColor(g.act() == Act.DEFEND && r.left() * 3 < g.strength() ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.BLUE);
        Set<ServerPlayer> want = new HashSet<>(here);
        want.addAll(aboard);
        for (ServerPlayer p : List.copyOf(l.bar.getPlayers())) if (!want.contains(p)) l.bar.removePlayer(p);
        for (ServerPlayer p : want) l.bar.addPlayer(p);
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Where an adventure stands, for tests. */
    public record View(String adventure, int goal, int count, int left, BlockPos site, BlockPos end, boolean raised, @Nullable UUID one, @Nullable UUID wreck, @Nullable UUID carrier, Set<UUID> foes) {}

    public static Optional<View> forTestsRun(MinecraftServer server, UUID team, String planet) {
        return Optional.ofNullable(Data.get(server).get().runs().get(team + "|" + planet)).map(r -> {
            Live l = live(r);
            return new View(r.adventure(), r.goal(), r.count(), r.left(), new BlockPos(r.x(), r.y(), r.z()), new BlockPos(r.ex(), r.y(), r.ez()), r.raised(), l.one, l.wreck, l.carrier, Set.copyOf(l.foes));
        });
    }

    public static boolean forTestsStart(ServerPlayer p, UUID team, String adventure, String giver) {
        return start(p, (PlanetLevel) p.level(), team, adventure, giver);
    }

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    public static int forTestsFinished(ServerPlayer p, String adventure) {
        return Data.get(p.server).get().of(p.getUUID(), adventure).times();
    }

    /** Whether any ruin's ground on this planet is still to be put back. */
    public static boolean forTestsGround(MinecraftServer server, String planet) {
        return Data.get(server).get().ground().keySet().stream().anyMatch(k -> k.contains("|" + planet + "|"));
    }

    /** Makes a planet's adventures as if they had never been, but for what was finished. */
    public static void forTestsForget(MinecraftServer server, String planet) {
        forget(server, planet);
    }

    /** How a party's site is laid out, and which of its ways stand open, a bit for each. */
    public static Optional<SitePlan> forTestsPlan(MinecraftServer server, UUID team, String planet) {
        return Optional.ofNullable(Data.get(server).get().runs().get(team + "|" + planet)).map(Run::plan);
    }

    public static int forTestsOpen(MinecraftServer server, UUID team, String planet) {
        return Data.get(server).get().runs().get(team + "|" + planet).open();
    }

    /** Lays a party's site out another way, before it stands. */
    public static void forTestsPlan(MinecraftServer server, UUID team, String planet, SitePlan plan) {
        Data.get(server).update(b -> {
            Run r = b.runs().get(team + "|" + planet);
            return b.run(new Run(r.team(), r.adventure(), r.giver(), r.planet(), r.serial(), r.x(), r.y(), r.z(), r.ex(), r.ez(), r.raised(), r.goal(), r.count(), r.left(), r.days(), r.day(), r.played(), plan.write(), 0));
        });
    }

    public static Optional<UUID> forTestsGuard(MinecraftServer server, UUID team, String planet) {
        return Optional.ofNullable(live(Data.get(server).get().runs().get(team + "|" + planet)).guard);
    }

    public static boolean forTestsHand(ServerPlayer p, LivingEntity to) {
        return hand(p, to);
    }

    /** How often a player has gone by a kind of way or a path, by its id. */
    public static int learned(ServerPlayer p, String id) {
        Learned l = Data.get(p.server).get().learned(p.getUUID());
        return l.ways().getOrDefault(id, l.paths().getOrDefault(id, 0));
    }

    /** A step towards a part that a body wears, as a finished adventure gives one ({@code docs/adventures.md}, "What it pays"). {@code says} is the line that tells of it. */
    public static void step(ServerPlayer p, Genome body, String says) {
        AdventureWays.step(p, body, says);
    }

    /** The same towards one part, for who has a body of their own and lacks it. Returns whether there was a step to take. */
    public static boolean stepTo(ServerPlayer p, String part, String says) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p) || dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(part)) return false;
        AdventureWays.stepTo(p, part, says);
        return true;
    }

    /** What the ways into a ruin go by, of any body ({@link Way.Body}). */
    public static Way.Body body(LivingEntity e) {
        return AdventureWays.body(e);
    }

    /** The part {@link #step} would go towards, if there is one. */
    public static Optional<String> next(ServerPlayer p, Genome body) {
        return Optional.ofNullable(AdventureWays.next(p, body));
    }

    /** Steps towards parts that are begun. */
    public static int forTestsSteps(ServerPlayer p) {
        return Data.get(p.server).get().learned(p.getUUID()).parts().values().stream().mapToInt(Integer::intValue).sum();
    }

    public static boolean forTestsOfRuin(ServerLevel level, BlockPos pos) {
        return ofRuin(level, pos, level.getBlockState(pos));
    }

    /** Where in a wreck's rooms its thing stands, once it is open. */
    public static Optional<Vec3> forTestsHelm(MinecraftServer server, UUID wreck) {
        var b = Boarding.ofPrize(wreck);
        return b == null ? Optional.empty() : Optional.of(helm(server, b.plot));
    }

    public static boolean forTestsBoard(ServerPlayer p, UUID wreck) {
        return p.serverLevel().getEntity(wreck) instanceof WreckEntity w && goIn(p, w);
    }

    public static void forTestsLeave(ServerPlayer p) {
        Boarding.leave(p, Interiors.plotOf(p));
    }
}

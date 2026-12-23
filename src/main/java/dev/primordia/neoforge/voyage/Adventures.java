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
import dev.primordia.core.voyage.adventure.AdventureRules;
import dev.primordia.core.voyage.adventure.AdventureRules.State;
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

    // ---- saved -------------------------------------------------------------------------------------------------

    /**
     * An adventure that is on.
     *
     * @param giver the empire that asked for it, or "" for one come upon
     * @param x     the middle of its site, on ground at {@code y}
     * @param ex    where the way ends, for a goal that has one
     * @param raised whether its ruin has been put up
     * @param played whether one of the party has played today
     */
    record Run(UUID team, String adventure, String giver, String planet, int serial, int x, int y, int z, int ex, int ez, boolean raised, int goal, int count, int left, int days, long day, boolean played) {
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
            return s.equals(state()) ? this : new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, raised, s.goal(), s.count(), s.left(), days, day, played);
        }

        Run raisedNow() {
            return new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, true, goal, count, left, days, day, played);
        }

        Run on(int days, long day, boolean played) {
            return new Run(team, adventure, giver, planet, serial, x, y, z, ex, ez, raised, goal, count, left, days, day, played);
        }
    }

    /** How often a player has finished an adventure, and the last day they did. */
    record Finished(int times, long day) {}

    /** @param serial how many adventures there have been, so each has a number of its own */
    record Book(int serial, Map<String, Run> runs, Map<String, SiteBuilder.Undo> ground, Map<UUID, Map<String, Finished>> finished) {
        static final Book EMPTY = new Book(0, Map.of(), Map.of(), Map.of());

        Book run(Run r) {
            return r.equals(runs.get(r.key())) ? this : new Book(Math.max(serial, r.serial()), WorldCodecs.with(runs, r.key(), r), ground, finished);
        }

        Book without(Run r) {
            return new Book(serial, WorldCodecs.without(runs, r.key()), ground, finished);
        }

        Book ground(String site, @Nullable SiteBuilder.Undo u) {
            return new Book(serial, runs, u == null ? WorldCodecs.without(ground, site) : WorldCodecs.with(ground, site, u), finished);
        }

        Finished of(UUID player, String adventure) {
            return finished.getOrDefault(player, Map.of()).getOrDefault(adventure, new Finished(0, -1));
        }

        Book finished(UUID player, String adventure, long day) {
            Finished f = new Finished(of(player, adventure).times() + 1, day);
            return new Book(serial, runs, ground, WorldCodecs.with(finished, player, WorldCodecs.with(finished.getOrDefault(player, Map.of()), adventure, f)));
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
                WorldCodecs.flag("Played").forGetter(Run::played)
        ).apply(i, (team, adventure, giver, planet, serial, at, raised, goal, count, left, days, day, played) ->
                new Run(team, adventure, giver, planet, serial, at.x(), at.y(), at.z(), at.ex(), at.ez(), raised, goal, count, left, days, day, played)));
        private static final Codec<Finished> FINISHED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Times", 1).forGetter(Finished::times),
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Finished::day)
        ).apply(i, Finished::new));
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Serial", 0).forGetter(Book::serial),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, RUN), "Runs", Map.of()).forGetter(Book::runs),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, SiteBuilder.Undo.CODEC), "Ground", Map.of()).forGetter(Book::ground),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.map(Codec.STRING, FINISHED)), "Finished", Map.of()).forGetter(Book::finished)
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
    private static final class Live {
        final ServerBossEvent bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
        final Set<UUID> foes = new HashSet<>();
        @Nullable UUID wreck, one, carrier;
        /** Whether the beast or the friend of this goal has died, and whether this goal's ambush has come. */
        boolean dead, ambushed;
        int hits, empty, told;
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
            if (l != null && c.getUUID().equals(l.one)) l.dead = true;
        });
        // Players can't spoil a rescue by hurting who is being rescued.
        bus.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() instanceof Player && e.getEntity() instanceof CreatureEntity c && c.getPersistentData().getBoolean(FRIEND)) e.setCanceled(true);
        });
        // Nor win them over: they are on their way home.
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) -> {
            if (e.getTarget() instanceof CreatureEntity c && c.getPersistentData().getBoolean(FRIEND)) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.FAIL);
            }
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
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getNewDamage() <= 0) return;
            for (Live l : live.get().values()) if (p.getUUID().equals(l.carrier)) {
                l.hits++;
                p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.GLASS_HIT, SoundSource.PLAYERS, 1f, 0.7f);
            }
        });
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
            return g.keySet().removeIf(k -> k.contains("|" + planet + "|")) ? new Book(b.serial(), b.runs(), Map.copyOf(g), b.finished()) : b;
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
        d.update(b -> b.run(new Run(team, id, giver, planet, serial, at[0], at[1], at[2], at[3], at[4], false, s.goal(), s.count(), s.left(), a.days(), WorldClock.day(p.server), true)));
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
        int reach = a.aboard() ? 10 : a.site().radius, uneven = a.aboard() ? 6 : a.site().level + 2;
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
            if (p.isSpectator() || !(p.level() instanceof PlanetLevel level)) continue;
            String planet = Planets.dim(level);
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
        int reach = a.aboard() ? 4 : a.site().radius + 2;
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
                    return new Run(r.team(), r.adventure(), r.giver(), r.planet(), r.serial(), at[0], at[1], at[2], at[3], at[4], false, r.goal(), r.count(), r.left(), r.days(), r.day(), r.played());
                }
                SiteBuilder.Undo u = SiteBuilder.raise(level, new Site(a.site(), r.x(), r.z(), Math.floorMod(r.serial(), 4), r.site().hashCode()), r.y());
                Data.get(server).update(b -> b.ground(r.site(), u));
                now = r.raisedNow();
            }
        }
        Goal g = AdventureRules.goal(a, now.state());
        boolean inside = a.aboard();
        // Where the goal's thing is: in the ruin, or at the helm of the ship.
        ServerLevel at = inside && plot != 0 ? server.getLevel(Interiors.KEY) : level;
        Vec3 thing = inside && plot != 0 ? helm(server, plot) : new Vec3(r.x() + 0.5, r.y(), r.z() + 0.5);
        List<ServerPlayer> by = inside && plot != 0 ? aboard : inside && g.act() != Act.CARRY ? List.of() : here;
        AdventureRules.Seen seen = switch (g.act()) {
            case REACH -> new AdventureRules.Seen(inside ? !aboard.isEmpty() : nearest <= AdventureRules.REACH, 0, false, false);
            case DEFEND -> defend(level, at, thing, g, now, l, by, inside);
            case DEFEAT -> defeat(level, thing, g, now, l, here);
            case ESCORT -> escort(level, thing, g, now, l, here);
            case CARRY -> carry(server, level, at, thing, g, now, l, here, aboard, by, inside);
        };
        guide(level, at, thing, g, now, l, here, inside);
        var step = AdventureRules.step(a, now.state(), seen);
        now = now.with(step.state());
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

    private static AdventureRules.Seen defend(PlanetLevel planet, ServerLevel at, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> by, boolean inside) {
        boolean near = by.stream().anyMatch(p -> p.position().distanceTo(thing) <= AdventureRules.HOLD);
        if (near && AdventureRules.wave(g, r.count())) foes(planet, at, thing, g, r, l, by, inside);
        // A foe left alone goes for the thing and gnaws at it. One that is being fought has no time to.
        int gnaw = 0;
        for (CreatureEntity c : out(at, l)) {
            ServerPlayer close = near(by, c.position(), 8);
            c.setTarget(close);
            if (close == null) c.getNavigation().moveTo(thing.x, thing.y, thing.z, 1.1);
            boolean fought = c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 60;
            if (near && !fought && c.position().distanceTo(thing) <= AdventureRules.GNAW + c.getBbWidth() / 2) gnaw++;
        }
        if (gnaw > 0) at.playSound(null, BlockPos.containing(thing), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.4f, 1.2f);
        return new AdventureRules.Seen(near, gnaw, false, false);
    }

    private static AdventureRules.Seen defeat(PlanetLevel level, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here) {
        ServerPlayer p = near(here, thing, 48);
        CreatureEntity beast = one(level, l);
        if (!l.dead && beast == null && p != null) {
            beast = make(level, level, Finds.guardianDesign(level, r.serial()), thing.add(9, 0, 0), r);
            beast.setRank(StageGoals.Rank.ALPHA);
            beast.setGivenName(g.who());
            BlockPos at = BlockPos.containing(thing);
            LairSites.settle(level, beast, at.east(9), at);
            level.addFreshEntity(beast);
            level.playSound(null, at, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1f, 0.8f);
            l.one = beast.getUUID();
            if (!l.ambushed) foes(level, level, thing, g, r, l, here, false);
            l.ambushed = true;
        }
        if (beast != null && beast.isKnockedOut()) l.dead = true; // stunned is beaten, and it may live
        else if (beast != null && beast.getTarget() == null && p != null) beast.setTarget(p);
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
        ServerPlayer p = near(here, friend.position(), 24);
        if (p != null && friend.distanceTo(p) > 3) friend.getNavigation().moveTo(p, 1.25);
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

    private static AdventureRules.Seen carry(MinecraftServer server, PlanetLevel level, ServerLevel at, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here, List<ServerPlayer> aboard, List<ServerPlayer> by, boolean inside) {
        ServerPlayer has = l.carrier == null ? null : server.getPlayerList().getPlayer(l.carrier);
        if (l.carrier != null && (has == null || !has.isAlive() || !here.contains(has) && !aboard.contains(has))) { // it is back where it was
            l.carrier = null;
            has = null;
            for (ServerPlayer p : here) Notify.bar(p, Notify.Tone.NOTE, "voyage.adventure.left_behind", g.who());
        }
        // Aboard, it can only be taken up inside.
        if (has == null && (!inside || at != level)) {
            has = near(by, thing, AdventureRules.TAKE);
            if (has != null) {
                l.carrier = has.getUUID();
                Notify.alert(has, Notify.text("voyage.adventure.taken", g.who()));
                at.playSound(null, has.blockPosition(), SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1f, 1.2f);
                if (!l.ambushed) foes(level, at, thing, g, r, l, by, inside);
                l.ambushed = true;
            }
        }
        int hits = l.hits;
        l.hits = 0;
        if (has == null) return new AdventureRules.Seen(false, 0, false, false);
        has.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, true, false));
        ((ServerLevel) has.level()).sendParticles(ParticleTypes.END_ROD, has.getX(), has.getY() + has.getBbHeight() + 0.4, has.getZ(), 2, 0.1, 0.1, 0.1, 0);
        hunt(at, l, by);
        return new AdventureRules.Seen(true, hits, has.level() == level && flat(has, r.ex(), r.ez()) <= AdventureRules.ARRIVE, false);
    }

    /** Where a thing or the end of the way is, shown by light and told now and then to who is far from it. */
    private static void guide(PlanetLevel level, ServerLevel at, Vec3 thing, Goal g, Run r, Live l, List<ServerPlayer> here, boolean inside) {
        boolean out = g.act() == Act.ESCORT || g.act() == Act.CARRY && l.carrier != null;
        if (out) light(level, new Vec3(r.ex() + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, r.ex(), r.ez()), r.ez() + 0.5), ParticleTypes.HAPPY_VILLAGER);
        else if (g.act() != Act.DEFEAT) light(at, thing, ParticleTypes.END_ROD);
        if (++l.told % TELL_EVERY != 1) return;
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
        for (UUID id : l.foes) if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && !c.isKnockedOut()) out.add(c);
        return out;
    }

    @Nullable
    private static CreatureEntity one(ServerLevel level, Live l) {
        return l.one != null && level.getEntity(l.one) instanceof CreatureEntity c && c.isAlive() ? c : null;
    }

    private static void hunt(ServerLevel level, Live l, List<ServerPlayer> of) {
        for (CreatureEntity c : out(level, l)) if (c.getTarget() == null || !c.getTarget().isAlive()) c.setTarget(near(of, c.position(), 32));
    }

    private static CreatureEntity make(PlanetLevel planet, ServerLevel level, @Nullable Genome design, Vec3 at, Run r) {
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
            if (inside) at = door(level.getServer(), plot(l)).add((i % 2) * 0.6 - 0.3, 0, (i / 2) * 0.6 - 0.3);
            else {
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                at = round.add(Math.cos(a) * 14, 0, Math.sin(a) * 14);
            }
            CreatureEntity c = make(planet, level, design, at, r);
            if (!inside) LairSites.settle(level, c, BlockPos.containing(at), BlockPos.containing(round));
            level.addFreshEntity(c);
            c.setTarget(near(by, c.position(), 32));
            l.foes.add(c.getUUID());
        }
        if (n > 0) level.playSound(null, BlockPos.containing(round), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.6f, 1.6f);
    }

    /** The next goal starts with nothing left of the last but the ruin. */
    private static void next(MinecraftServer server, Live l) {
        discard(server, l);
        l.dead = l.ambushed = false;
        l.carrier = null;
        l.hits = 0;
        l.told = 0;
    }

    /** Whether a creature is no longer the adventure's to put away: somebody won it over, or stunned it and still may. */
    private static boolean kept(CreatureEntity c) {
        return c.isTame() || c.isKnockedOut() && !c.getPersistentData().getBoolean(FRIEND);
    }

    private static void discard(MinecraftServer server, Live l) {
        Set<UUID> all = new HashSet<>(l.foes);
        if (l.one != null) all.add(l.one);
        for (UUID id : all) for (ServerLevel level : server.getAllLevels()) if (level.getEntity(id) instanceof CreatureEntity c) {
            if (kept(c)) c.getPersistentData().remove(OF);
            else c.discard();
        }
        l.foes.clear();
        l.one = null;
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
        w.moveTo(r.x() + 0.5, r.y() + 0.2, r.z() + 0.5, Math.floorMod(r.serial() * 77, 360), 0);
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
            if (player instanceof ServerPlayer p && hand == InteractionHand.MAIN_HAND) goIn(p, this);
            return InteractionResult.sidedSuccess(level().isClientSide);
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

package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.core.util.Ids;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityArmy;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.TownRaidRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTypes;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.clock.WorldCalendar;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rival cities' armies in the world (docs/squads.md, "Rival armies"). On the day of a raid the city sends squads of its garrison
 * to the town it announced it to, and the raid begins at dusk once they are there ({@link TownRaids}). The city keeps the army
 * itself ({@link CityArmy}): while it is out the city has that many fewer to defend it, and whoever falls is missing at
 * home too. In the world there is one banner bearer, as with a player's army ({@link Armies}).
 */
public final class RivalArmies {
    private RivalArmies() {}

    /** Server days until one who was hurt in the field serves again. */
    public static final int HEALED = 2;
    /** It goes for someone from the town it is after within this many blocks, for so many ticks, and then not again for so many. */
    static final int SEES = 48, CHASE = 40 * 20, REST = 120 * 20;
    /** It waits for dusk this far outside the ground its raiders come from. */
    static final int GATHER = 16;
    /** How near a War Banner one that came out of its city has to be to tear it down. */
    static final double AT_BANNER = 3.5;
    /** It sets out with this much more time than the way takes. */
    static final double EARLY = 1.2;

    /** One that is out: whose, against whom, and where. */
    public record Army(UUID id, UUID city, UUID town, String dim, double x, double z) {}

    /** One of its squads with its troop, and how many of it can fight now. */
    public record Unit(Squad squad, int fit) {}

    private static final ServerScoped<Set<UUID>> HELD = ServerScoped.of(HashSet::new); // memory-only: whatever held it ended with the server
    private static final ServerScoped<Map<UUID, Long>> CHASES = ServerScoped.of(HashMap::new); // memory-only: when each began its last chase; it may begin another after a restart
    private static final ServerScoped<Map<UUID, Long>> PEACE = ServerScoped.of(HashMap::new); // memory-only: until when each goes for nobody after a talk or a battle; a restart forgets both
    private static final ServerScoped<Map<UUID, Bearer>> BEARERS = ServerScoped.of(HashMap::new); // memory-only: put back from the army's place
    private static final ServerScoped<Set<UUID>> SENT_BY_TESTS = ServerScoped.of(HashSet::new); // memory-only: these march in a world without raids

    private record Bearer(CreatureEntity creature, ArmyWalk walk) {}

    // ---- looking it up ----------------------------------------------------------------------------------------------

    /** The armies within so many blocks of a place, the nearest first. One whose raid is being fought is no longer out there. */
    public static List<Army> near(ServerLevel level, double x, double z, double within) {
        String dim = level.dimension().location().toString();
        List<Army> out = new ArrayList<>();
        for (RivalCity c : RivalCityData.get(level.getServer()).all())
            c.roster().army().filter(a -> c.dim().equals(dim) && a.from(x, z) <= within && !raiding(c, a)).ifPresent(a -> out.add(army(c, a)));
        out.sort(java.util.Comparator.comparingDouble(a -> Math.hypot(a.x() - x, a.z() - z)));
        return out;
    }

    public static Optional<Army> get(MinecraftServer server, UUID id) {
        return city(server, id).map(c -> army(c, c.roster().army().orElseThrow()));
    }

    /** The army a city has out. */
    public static Optional<Army> of(RivalCity c) {
        return c.roster().army().map(a -> army(c, a));
    }

    private static Army army(RivalCity c, CityArmy a) {
        return new Army(a.id(), c.id(), a.town(), c.dim(), a.x(), a.z());
    }

    private static Optional<RivalCity> city(MinecraftServer server, UUID army) {
        return RivalCityData.get(server).all().stream().filter(c -> c.roster().army().filter(a -> a.id().equals(army)).isPresent()).findFirst();
    }

    /** Its squads and how many of each can fight. */
    public static List<Unit> units(MinecraftServer server, UUID army) {
        return city(server, army).map(c -> units(server, c)).orElse(List.of());
    }

    private static List<Unit> units(MinecraftServer server, RivalCity c) {
        long today = WorldClock.day(server);
        List<Unit> out = new ArrayList<>();
        for (Squad s : c.roster().garrison()) if (c.roster().out(s.id())) out.add(new Unit(trooped(server, c, s), s.fit(today)));
        return out;
    }

    /** How many of it can fight: what its flag shows. */
    public static int number(MinecraftServer server, UUID army) {
        return city(server, army).map(c -> c.roster().away(WorldClock.day(server))).orElse(0);
    }

    /** The body its people have. */
    public static Optional<Genome> body(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> s.body());
    }

    /** A squad with what its members are: one of the lines their body can take, no rarer than its people have them, as far up as its rank. The same every time. */
    static Squad trooped(MinecraftServer server, RivalCity c, Squad s) {
        if (s.troop().isPresent()) return s;
        ServerLevel level = level(server, c);
        Genome body = body(server, c).orElse(null);
        if (level == null || body == null) return s;
        TroopTypes.Fit fit = Garrisons.fit(body, Garrisons.land(level, c.x(), c.placed() ? c.y() : level.getSeaLevel(), c.z()));
        List<Troop> lines = fit.lines().stream().filter(t -> !t.elite()).toList();
        if (lines.isEmpty()) return s;
        int pick = Math.floorMod(s.id().hashCode(), 1 << 16);
        Troop t = lines.get(pick % lines.size());
        while (t.tier() < s.rank().tier()) {
            List<Troop> next = fit.next(t);
            if (next.isEmpty()) return s;
            t = next.get(pick % next.size());
        }
        return s.withTroop(t);
    }

    /** Whether the raid it came for is being fought. */
    private static boolean raiding(RivalCity c, CityArmy a) {
        return TownRaids.raidOn(a.town()).filter(r -> r.city.equals(c.id())).isPresent();
    }

    // ---- setting out ------------------------------------------------------------------------------------------------

    /** Whether this city's raiders walk to a town: they are in one world. */
    static boolean walks(RivalCity c, Town t) {
        return c.dim().equals(t.hall().dim());
    }

    /** Whether it is time to set out, to be there by dusk today. */
    static boolean due(MinecraftServer server, RivalCity c, Town t) {
        int time = WorldCalendar.timeOfDay(WorldClock.dayTime(server));
        return WorldCalendar.NIGHT_START - time <= ticks(c.roster().garrison(), c.distanceTo(t.hall().x(), t.hall().z())) * EARLY;
    }

    private static double ticks(List<Squad> squads, double way) {
        return way / PartyRules.march(squads) * 20;
    }

    /** What came of asking a city to send its army. */
    enum Sent { GONE, BUSY, NOBODY }

    /** Sends an army of about {@code want} against a town, or turns round the one that was on its way home from it. */
    static Sent send(MinecraftServer server, RivalCity c, Town t, int want) {
        Optional<CityArmy> out = c.roster().army();
        if (out.isPresent()) {
            if (!out.get().town().equals(t.id())) return Sent.BUSY;
            if (out.get().home()) RivalCityData.get(server).put(c.withArmy(out.get().homeward(false)));
            return Sent.GONE;
        }
        return muster(server, c, t, want, c.x(), c.z()).isPresent() ? Sent.GONE : Sent.NOBODY;
    }

    /** Part of a besieged garrison comes out against the camp ({@link Blockade}). Returns the army it is. */
    static Optional<UUID> sally(MinecraftServer server, RivalCity c, Town t, int want, double x, double z) {
        return c.roster().army().isPresent() ? Optional.empty() : muster(server, c, t, want, x, z).map(CityArmy::id);
    }

    private static Optional<CityArmy> muster(MinecraftServer server, RivalCity c, Town t, int want, double x, double z) {
        List<Squad> go = PartyRules.sent(c.roster().garrison(), want, WorldClock.day(server));
        if (go.isEmpty()) return Optional.empty();
        CityArmy a = new CityArmy(Ids.next(), t.id(), go.stream().map(Squad::id).toList(), false, x, z);
        // What each squad is stays with it from now on.
        RivalCity now = c.withRoster(c.roster().withGarrison(c.roster().garrison().stream().map(s -> a.squads().contains(s.id()) ? trooped(server, c, s) : s).toList())).withArmy(a);
        RivalCityData.get(server).put(now);
        return Optional.of(a);
    }

    /** Whether the army a city sent against this town stands where its raid begins. */
    static boolean arrived(MinecraftServer server, RivalCity c, Town t) {
        return c.roster().army().filter(a -> !a.home() && a.town().equals(t.id()) && !HELD.get().contains(a.id())
                && a.from(t.hall().x(), t.hall().z()) <= gather(server, t) + PartyRules.CLOSE).isPresent();
    }

    /** How far from the Hall it waits for dusk. */
    private static double gather(MinecraftServer server, Town t) {
        return TownRaidRules.SPAWN_MAX + dev.primordia.core.civ.TownWall.beyond(dev.primordia.neoforge.civ.Towns.size(server, t)) + GATHER;
    }

    /** A raid it came for is over: so many of it fell, dead or hurt, and the rest go home. A town that beat it off takes some of the hurt captive. */
    static void raided(MinecraftServer server, UUID city, int fallen, @Nullable Town won, boolean seen) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElse(null);
        CityArmy a = c == null ? null : c.roster().army().orElse(null);
        if (a == null) return;
        long today = WorldClock.day(server);
        Map<UUID, Integer> fell = new java.util.LinkedHashMap<>();
        for (int i = 0; i < fallen; i++) {
            RivalCity now = c;
            Optional<Squad> s = c.roster().garrison().stream().filter(x -> now.roster().out(x.id()) && x.fit(today) > 0).findFirst();
            if (s.isEmpty()) break;
            boolean dead = server.overworld().getRandom().nextDouble() < dev.primordia.core.civ.war.WoundTuning.now().diesAtHome(s.get().rank().tier(), seen);
            c = c.withRoster(c.roster().fell(s.get().id(), dead, today, today + HEALED));
            if (!dead) fell.merge(s.get().id(), 1, Integer::sum);
        }
        data.put(c);
        if (won != null) Captured.raid(server, won, city, c.roster().garrison().stream().filter(s -> fell.containsKey(s.id())).map(s -> s.withSize(fell.get(s.id()))).toList());
        data.get(city).ifPresent(now -> data.put(now.withArmy(a.homeward(true))));
    }

    /** It turns back: its raid is off, or nobody it came for is there. */
    static void recall(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> c.roster().army().filter(a -> !a.home()).ifPresent(a -> data.put(c.withArmy(a.homeward(true)))));
    }

    // ---- what a meeting and a battle ask for ------------------------------------------------------------------------

    /** While somebody talks to it or fights it, it stays where it is and nothing else becomes of it. */
    public static void hold(MinecraftServer server, UUID army, boolean on) {
        if (on && city(server, army).isPresent()) HELD.get().add(army);
        else letGo(server, army);
    }

    /** It is free to go on, and for a while it goes straight for nobody. */
    private static void letGo(MinecraftServer server, UUID army) {
        if (HELD.get().remove(army)) PEACE.get().put(army, WorldClock.now(server) + MeetingRules.PARTED);
    }

    /** Whether it is on its way back to its city. */
    public static boolean homeward(MinecraftServer server, UUID army) {
        return city(server, army).flatMap(c -> c.roster().army()).filter(CityArmy::home).isPresent();
    }

    public static boolean held(UUID army) {
        return HELD.get().contains(army);
    }

    /** One of a squad has fallen: dead, or hurt. Written down at once. */
    public static void fell(MinecraftServer server, UUID army, UUID squad, boolean killed) {
        long today = WorldClock.day(server);
        city(server, army).filter(c -> c.roster().out(squad)).ifPresent(c ->
                RivalCityData.get(server).put(c.withRoster(c.roster().fell(squad, killed, today, today + HEALED))));
    }

    /** Up to {@code n} of a squad's hurt are captives of whoever beat them, and their city has lost them. */
    public static Optional<Squad> captured(MinecraftServer server, UUID city, UUID squad, int n) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElse(null);
        Squad s = c == null ? null : c.roster().garrison().stream().filter(x -> x.id().equals(squad)).map(x -> trooped(server, c, x)).findFirst().orElse(null);
        Genome body = c == null ? null : body(server, c).orElse(null);
        if (s == null || body == null) return Optional.empty();
        long today = WorldClock.day(server);
        data.put(c.withRoster(c.roster().captured(squad, n, today)));
        Garrisons.look(server, body);
        return Optional.of(new Squad(Ids.next(), s.rank(), s.troop(), n, List.of(), body.id(), new Claimant(Claimant.CITY, city), 0, 0));
    }

    /** A battle with it is over. Beaten, it goes home and its raid is off; if not it goes on. */
    public static void fought(MinecraftServer server, UUID army, Armies.Outcome outcome) {
        letGo(server, army);
        if (outcome != Armies.Outcome.LOST) return;
        city(server, army).ifPresent(c -> goesBack(server, c.beaten(WorldClock.day(server))));
    }

    /** It goes home without a fight, and its raid is off. */
    public static void giveWay(MinecraftServer server, UUID army) {
        letGo(server, army);
        city(server, army).ifPresent(c -> goesBack(server, c));
    }

    private static void goesBack(MinecraftServer server, RivalCity c) {
        CityArmy a = c.roster().army().orElseThrow();
        RivalCityData.get(server).put(c.withArmy(a.homeward(true)));
        if (!a.home()) TownRaids.turnedBack(server, a.town(), c, "army_beaten");
    }

    // ---- while it is out --------------------------------------------------------------------------------------------

    public static void register() {
        WorldClock.every(PartyRules.STEP, RivalArmies::tick);
        WorldClock.every(10, server -> {
            for (var e : List.copyOf(BEARERS.get().entrySet())) walk(server, e.getKey(), e.getValue());
        });
    }

    static void tick(MinecraftServer server) {
        Set<UUID> out = new HashSet<>();
        for (RivalCity c : RivalCityData.get(server).all()) if (c.roster().army().isPresent() && step(server, c)) c.roster().army().ifPresent(a -> out.add(a.id()));
        for (UUID id : List.copyOf(BEARERS.get().keySet())) if (!out.contains(id)) putAway(id);
        HELD.get().retainAll(out);
        CHASES.get().keySet().retainAll(out);
        PEACE.get().keySet().retainAll(out);
    }

    /** One step of an army; false once it is none any more. */
    private static boolean step(MinecraftServer server, RivalCity c) {
        RivalCityData data = RivalCityData.get(server);
        CityArmy a = c.roster().army().orElseThrow();
        ServerLevel level = level(server, c);
        Optional<Town> t = TownSavedData.get(server).get(a.town());
        if (raiding(c, a)) {
            putAway(a.id());
            return true;
        }
        if (level == null) return true;
        if (HELD.get().contains(a.id())) {
            show(server, level, c, a);
            return true;
        }
        int number = c.roster().away(WorldClock.day(server));
        Optional<BlockPos> banner = Sieges.sallied(server, c.id(), a.id());
        if (banner.isPresent()) {
            if (number == 0) a = a.homeward(true);
            else if (!a.home() && a.from(banner.get().getX() + 0.5, banner.get().getZ() + 0.5) <= AT_BANNER) {
                data.put(c.withArmy(a.homeward(true)));
                Sieges.sallyWon(server, c.id());
                return true;
            }
        } else if (!a.home()) {
            boolean raids = TownRaids.enabled(server) || SENT_BY_TESTS.get().contains(a.id());
            if (t.isEmpty() || !raids || number == 0) {
                a = a.homeward(true);
                if (t.isPresent()) TownRaids.turnedBack(server, a.town(), c, "raid_on_called_off");
            } else if (TownRaids.barred(server, c, t.get())) {
                a = a.homeward(true);
                TownRaids.turnedBack(server, a.town(), c, "raid_on_called_off");
            } else if (!RivalMinds.on(server, t.get()) && !SENT_BY_TESTS.get().contains(a.id())) a = a.homeward(true); // it comes again when somebody is on (TownRaids.plan)
        }
        Bearer b = BEARERS.get().get(a.id());
        if (b != null && !b.creature().isRemoved()) a = a.at(b.creature().getX(), b.creature().getZ());
        else {
            Vec3 to = heads(server, level, c, a, t.orElse(null), PartyRules.march(c.roster().garrison().stream().filter(s -> c.roster().out(s.id())).toList()) * PartyRules.STEP / 20);
            if (to != null) a = a.at(to.x, to.z);
        }
        if (a.home() && (number == 0 || a.from(c.x(), c.z()) <= PartyRules.ARRIVED)) {
            data.put(c.withArmy(null)); // they serve at home again
            return false;
        }
        data.put(c.withArmy(a));
        show(server, level, c, a);
        return true;
    }

    /** Where it is {@code go} blocks further on, or null while it stays. */
    @Nullable
    private static Vec3 heads(MinecraftServer server, ServerLevel level, RivalCity c, CityArmy a, @Nullable Town t, double go) {
        double tx = c.x(), tz = c.z(), shortOf = 0;
        if (!a.home()) {
            if (t == null) return null;
            Optional<BlockPos> banner = Sieges.sallied(server, c.id(), a.id());
            Optional<ServerPlayer> prey = banner.isPresent() ? Optional.empty() : prey(server, level, c, a, t);
            tx = banner.map(b -> b.getX() + 0.5).orElseGet(() -> prey.map(ServerPlayer::getX).orElse((double) t.hall().x()));
            tz = banner.map(b -> b.getZ() + 0.5).orElseGet(() -> prey.map(ServerPlayer::getZ).orElse((double) t.hall().z()));
            shortOf = banner.isPresent() ? 1 : prey.isPresent() ? 2 : gather(server, t);
        }
        double far = a.from(tx, tz);
        if (far <= shortOf) return null;
        double[] on = dev.primordia.neoforge.civ.road.Grounds.next(server, a.x(), a.z(), tx, tz, Math.max(go, dev.primordia.core.civ.roam.RoamRules.AHEAD));
        if (on[0] != tx || on[1] != tz) { // by road
            tx = on[0];
            tz = on[1];
            go = Math.min(go, a.from(tx, tz));
        }
        // Round the land of every town but the one it is after, unless it stands on some already.
        boolean inside = foreign(server, level, a, a.x(), a.z());
        double[] at = PartyRules.round(a.x(), a.z(), tx, tz, Math.min(go, far - shortOf), (x, z) -> !inside && foreign(server, level, a, x, z));
        return new Vec3(at[0], 0, at[1]);
    }

    private static boolean foreign(MinecraftServer server, ServerLevel level, CityArmy a, double x, double z) {
        return Claims.ownerAt(server, level.dimension(), BlockPos.containing(x, 0, z)).filter(o -> o.kind().equals(Claimant.SETTLEMENT) && !o.id().equals(a.town())).isPresent();
    }

    /** Someone from the town it is after, out in the open on nobody's land and with no more behind them than it has. */
    private static Optional<ServerPlayer> prey(MinecraftServer server, ServerLevel level, RivalCity c, CityArmy a, Town t) {
        long now = WorldClock.now(server), since = now - CHASES.get().getOrDefault(a.id(), Long.MIN_VALUE / 2);
        if (now < PEACE.get().getOrDefault(a.id(), Long.MIN_VALUE) || since > CHASE && since < CHASE + REST) return Optional.empty();
        List<UUID> members = RivalCities.members(server, t);
        int number = c.roster().away(WorldClock.day(server));
        double sees = SEES * CityPeople.eyes(server, c);
        Optional<ServerPlayer> seen = level.players().stream()
                .filter(p -> members.contains(p.getUUID()) && p.isAlive() && !p.isCreative() && !p.isSpectator() && !Stages.isSpawnling(p) && a.from(p.getX(), p.getZ()) <= sees * Tracks.shown(p)
                        && Claims.ownerAt(server, level.dimension(), p.blockPosition()).isEmpty() && Armies.with(p).map(x -> Armies.number(server, x)).orElse(0) <= number)
                .min(java.util.Comparator.comparingDouble(p -> a.from(p.getX(), p.getZ())));
        if (seen.isPresent() && since > CHASE) CHASES.get().put(a.id(), now);
        return seen;
    }

    // ---- the banner bearer ------------------------------------------------------------------------------------------

    /** Its bearer, if it stands in the world now. */
    public static Optional<CreatureEntity> bearer(UUID army) {
        return Optional.ofNullable(BEARERS.get().get(army)).map(Bearer::creature).filter(c -> !c.isRemoved());
    }

    private static void walk(MinecraftServer server, UUID id, Bearer b) {
        RivalCity c = city(server, id).orElse(null);
        if (c == null || b.creature().isRemoved() || !(b.creature().level() instanceof ServerLevel level)) return;
        CityArmy a = c.roster().army().orElseThrow().at(b.creature().getX(), b.creature().getZ());
        Vec3 to = HELD.get().contains(id) ? null : heads(server, level, c, a, TownSavedData.get(server).get(a.town()).orElse(null), dev.primordia.neoforge.civ.road.Grounds.AHEAD);
        double own = b.creature().getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        b.walk().to(to, false, Math.max(1, dev.primordia.core.companion.CompanionRules.catchUp(own) * 0.8));
    }

    private static void show(MinecraftServer server, ServerLevel level, RivalCity c, CityArmy a) {
        Bearer b = BEARERS.get().get(a.id());
        double near = level.players().stream().filter(x -> !x.isSpectator()).mapToDouble(x -> a.from(x.getX(), x.getZ())).min().orElse(Double.MAX_VALUE);
        if (b != null && (b.creature().isRemoved() || near > Armies.HIDE)) {
            putAway(a.id());
            b = null;
        }
        int number = c.roster().away(WorldClock.day(server));
        if (b != null) {
            b.creature().setArmyFlag(number);
            return;
        }
        BlockPos at = BlockPos.containing(a.x(), 0, a.z());
        if (near > Armies.SHOW || number == 0 || !level.isPositionEntityTicking(at)) return;
        Genome body = body(server, c).orElse(null);
        List<Unit> units = units(server, c).stream().filter(u -> u.fit() > 0).toList();
        if (body == null || units.isEmpty()) return;
        CreatureEntity e = Armies.fighter(level, a.id(), units.get(0).squad(), body, Civilizations.colour(server, c)).orElse(null);
        if (e == null) return;
        e.setInvulnerable(true);
        e.setArmyFlag(number);
        e.setCustomName(Notify.text("civ.army.of_city", c.name()).withStyle(ChatFormatting.RED));
        Vec3 to = heads(server, level, c, a, TownSavedData.get(server).get(a.town()).orElse(null), 48);
        Armies.set(level, e, dev.primordia.neoforge.civ.road.Grounds.stand(level, a.x(), a.z(), to == null ? a.x() : to.x, to == null ? a.z() : to.z).below());
        if (!level.addFreshEntity(e)) return;
        e.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
        BEARERS.get().put(a.id(), new Bearer(e, new ArmyWalk(e, false, List::of)));
    }

    private static void putAway(UUID army) {
        Bearer b = BEARERS.get().remove(army);
        if (b != null) Armies.unmake(b.creature());
    }

    @Nullable
    private static ServerLevel level(MinecraftServer server, RivalCity c) {
        ResourceLocation dim = ResourceLocation.tryParse(c.dim());
        return dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Has a city's army of as many as it can send out at a place, on its way to a town; it marches in a world without raids too. */
    public static UUID forTestsSend(MinecraftServer server, UUID city, UUID town, double x, double z) {
        CityArmy a = muster(server, RivalCityData.get(server).get(city).orElseThrow(), TownSavedData.get(server).get(town).orElseThrow(), Integer.MAX_VALUE, x, z).orElseThrow();
        SENT_BY_TESTS.get().add(a.id());
        return a.id();
    }

    public static void forTestsMove(MinecraftServer server, UUID army, double x, double z) {
        putAway(army);
        city(server, army).ifPresent(c -> RivalCityData.get(server).put(c.withArmy(c.roster().army().orElseThrow().at(x, z))));
    }

    /** A raid by a city's army is over, with so many of it down, and the town beat it off. */
    public static void forTestsRaided(MinecraftServer server, UUID city, int fallen, Town won) {
        raided(server, city, fallen, won, true);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}

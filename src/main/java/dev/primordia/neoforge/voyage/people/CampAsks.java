package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Need;
import dev.primordia.core.galaxy.people.PeopleNeeds;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.civ.rival.GapAsks;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import dev.primordia.neoforge.voyage.Adventures;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a planet's camp asks because its own people's body can't do it (docs/planet-peoples.md, "Needs"): a thing from where they can't go, a lost
 * young one, a beast that hunts them. Who asks for what, whom it suits and how each is found and done are a city's ({@link CityNeeds},
 * {@link GapAsks}), so that there is one system to learn. Who is paid, and when, is the camp's ({@link PeopleNeeds}): the need is the planet's, any
 * team may meet it, and it never runs out.
 */
public final class CampAsks {
    private CampAsks() {}

    /** The tag on what was gathered for a camp: whose need it was for. */
    private static final String FOR = "PrimordiaAskedFor";
    /** In blocks: a thing to fetch is shown this near, and put away past the second. */
    private static final int SHOW = 48, HIDE = 72;
    /** In blocks: no thing lies this near a camp or a city, nor this near the planet's edge. */
    private static final int CLEAR = 32;
    /** In seconds: a crouch that takes a young one up, and how often heat is told. */
    private static final int CROUCH = 2, TELLS = 5;
    /** How many places a camp knows for each ground its people can't take; a need goes by its day. */
    private static final int PLACES = 3;

    /** What stands in the world now for a camp's need, and how far it has come. */
    private static final class Live {
        final Need.Kind kind;
        final long since;
        int steps;
        // fetching
        @Nullable BlockPos spot;
        @Nullable Entity thing;
        boolean settled;
        double work;
        // the lost young one
        @Nullable CreatureEntity young;
        @Nullable BlockPos lostAt;
        @Nullable UUID leader;
        boolean found;
        int guarded;
        final Map<UUID, Integer> crouch = new HashMap<>();
        // the beast
        @Nullable CreatureEntity beast;

        Live(Need n) {
            kind = n.kind();
            since = n.since();
        }
    }

    private static final ServerScoped<Map<String, Live>> live = ServerScoped.of(HashMap::new); // memory-only: what stands in the world, put back from the camp's need
    private static final ServerScoped<Map<String, Optional<BlockPos>>> places = ServerScoped.of(HashMap::new); // memory-only: reading land from noise is slow, and gives the same again

    // ---- what is asked ----------------------------------------------------------------------------------------

    /** What this people's body can't do here, of what the planet has a place for. */
    static List<Ask> gaps(PlanetLevel level, PlanetPeople p, Camp c, boolean hunters) {
        Optional<Genome> body = PeopleMembers.body(level);
        if (body.isEmpty()) return List.of();
        return CityNeeds.asks(CityNeeds.Folk.of(body.get(), PartDataLoader.INSTANCE, Dwelling.LAND), hunters).stream()
                .filter(a -> a.kind() != Kind.FETCH || place(level, p, c, CityNeeds.reach(a.target()), 0).isPresent()).toList();
    }

    private static Optional<BlockPos> place(PlanetLevel level, PlanetPeople p, Camp c, Reach r, int n) {
        if (r == Reach.DEEP && !level.recipe().sea()) return Optional.empty();
        return places.get().computeIfAbsent(PeopleMembers.key(p.planet(), c.index()) + "#" + r.id() + "#" + n,
                k -> GapAsks.far(level, r, c.x(), c.z(), p.seed() * 31 + c.index() * 7919L + r.ordinal() * 104729L + n, (x, z) -> free(level, x, z)));
    }

    private static boolean free(PlanetLevel level, int x, int z) {
        BlockPos at = new BlockPos(x, 0, z);
        int edge = PlanetRecipe.EDGE - CLEAR;
        return Math.abs(x) < edge && Math.abs(z) < edge && level.getWorldBorder().isWithinBounds(at) && !PlanetPeoples.near(level, at, CLEAR)
                && Claims.ownerAt(level.getServer(), level.dimension(), at).isEmpty();
    }

    /** Where what a camp asks to have fetched lies; empty if somebody has claimed every such place. */
    private static Optional<BlockPos> spot(PlanetLevel level, PlanetPeople p, Camp c) {
        Reach r = CityNeeds.reach(c.need().item());
        for (int i = 0; i < PLACES; i++) {
            Optional<BlockPos> at = place(level, p, c, r, (int) Math.floorMod(c.need().since() + i, (long) PLACES)).filter(b -> free(level, b.getX(), b.getZ()));
            if (at.isPresent()) return at;
        }
        return Optional.empty();
    }

    /** The chief's words for a need of this kind, and under them whom it suits and what it teaches. False for any other need. */
    static boolean tell(ServerPlayer pl, PlanetLevel level, PlanetPeople p, Camp c) {
        Need n = c.need();
        Ask ask = PeopleNeeds.ask(n).orElse(null);
        if (ask == null) return false;
        Component what = Component.empty(), where = Component.empty();
        String key = PeopleDeals.needKey(n.kind());
        if (n.kind() == Need.Kind.FETCH) {
            BlockPos at = at(level, p, c);
            if (at == null) return true; // the next second the camp asks for nothing
            key += "." + CityNeeds.reach(n.item()).id();
            what = item(n).getHoverName();
            double dx = at.getX() - c.x(), dz = at.getZ() - c.z();
            where = Notify.text("voyage.people.fetch_where", (int) Math.round(Math.hypot(dx, dz) / 10) * 10, compass(dx, dz));
        } else if (n.kind() == Need.Kind.LOST) {
            int[] out = PeopleMembers.lostOut(c, PeopleDeals.LOST_OUT);
            what = Notify.text("voyage.people.lost_way", compass(out[0], out[1]));
        }
        Notify.news(pl, Notify.Tone.NEWS, key, c.name(), what, where);
        pl.sendSystemMessage(GapAsks.suits(pl, ask));
        if (PeopleNeeds.teaches(c, PlanetPeoples.team(pl.server, pl.getUUID()), n.kind()))
            PeopleMembers.body(level).flatMap(g -> Adventures.next(pl, g)).ifPresent(part -> Notify.chat(pl, Notify.Tone.HINT, "voyage.people.need.part", Progression.prettyPart(part)));
        return true;
    }

    /** The Survey Lens points to what a camp this player has seen asks to have fetched. Whether it did. */
    static boolean point(ServerPlayer pl, PlanetLevel level, PlanetPeople p, String team) {
        record At(Camp camp, BlockPos at) {}
        Optional<At> next = p.camps().stream().filter(c -> c.seen().contains(team) && c.need().kind() == Need.Kind.FETCH && c.need().open() && !holds(pl, p.planet(), c))
                .flatMap(c -> Optional.ofNullable(at(level, p, c)).map(b -> new At(c, b)).stream())
                .min(Comparator.comparingDouble(a -> Math.hypot(a.at.getX() - pl.getX(), a.at.getZ() - pl.getZ())));
        if (next.isEmpty()) return false;
        double dx = next.get().at.getX() + 0.5 - pl.getX(), dz = next.get().at.getZ() + 0.5 - pl.getZ();
        Notify.bar(pl, Notify.Tone.HINT, "voyage.people.lens_fetch", next.get().camp.name(), (int) Math.round(Math.hypot(dx, dz)), compass(dx, dz));
        return true;
    }

    private static Component compass(double dx, double dz) {
        return Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz));
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    private static Live live(PlanetPeople p, Camp c) {
        String key = PeopleMembers.key(p.planet(), c.index());
        Live l = live.get().get(key);
        if (l != null && l.kind == c.need().kind() && l.since == c.need().since()) return l;
        away(key);
        live.get().put(key, l = new Live(c.need()));
        return l;
    }

    private static void away(String key) {
        Live l = live.get().remove(key);
        if (l != null) unshow(l);
    }

    private static void unshow(Live l) {
        if (l.thing != null) GapAsks.unshow(l.thing);
        l.thing = null;
    }

    private static List<ServerPlayer> party(ServerLevel level) {
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
    }

    /** One second of a camp's need, near the camp or far from it. */
    static void tick(PlanetLevel level, PlanetPeople p, Camp c) {
        if (!c.need().open() || !c.need().kind().gap() || !PlanetPeoples.on()) away(PeopleMembers.key(p.planet(), c.index()));
        else if (c.need().kind() == Need.Kind.FETCH && !party(level).isEmpty()) fetch(level, p, c);
    }

    // ---- fetching ---------------------------------------------------------------------------------------------

    @Nullable
    private static BlockPos at(PlanetLevel level, PlanetPeople p, Camp c) {
        Live l = live(p, c);
        if (l.spot == null || l.thing == null && !free(level, l.spot.getX(), l.spot.getZ())) {
            l.spot = spot(level, p, c).orElse(null);
            l.settled = false;
        }
        return l.spot;
    }

    private static void fetch(PlanetLevel level, PlanetPeople p, Camp c) {
        Live l = live(p, c);
        BlockPos at = at(level, p, c);
        if (at == null) { // somebody has claimed the land: it can't be asked any more
            PlanetPeoples.edit(level.getServer(), p.planet(), c.index(), x -> x.withNeed(Need.NONE));
            away(PeopleMembers.key(p.planet(), c.index()));
            return;
        }
        List<ServerPlayer> all = party(level);
        double near = all.stream().mapToDouble(x -> Math.hypot(x.getX() - at.getX(), x.getZ() - at.getZ())).min().orElse(Double.MAX_VALUE);
        if (l.thing != null && (near > HIDE || l.thing.isRemoved())) unshow(l);
        if (near > SHOW || !level.isLoaded(at)) return;
        Reach r = CityNeeds.reach(c.need().item());
        if (!l.settled) {
            l.settled = true;
            l.spot = GapAsks.settle(level, r, at);
        }
        Vec3 middle = Vec3.atBottomCenterOf(l.spot);
        if (l.thing == null) l.thing = GapAsks.show(level, middle, item(c.need()));
        level.sendParticles(ParticleTypes.END_ROD, middle.x, middle.y + 1.5, middle.z, 3, 0.15, 1, 0.15, 0.01);
        // Each takes one load of it: who has theirs is done here, and somebody of another team may still come for one.
        List<ServerPlayer> want = all.stream().filter(x -> !holds(x, p.planet(), c)).toList();
        List<ServerPlayer> by = want.stream().filter(x -> x.position().distanceTo(middle) <= CityNeeds.NEAR).toList();
        List<CreatureEntity> friends = GapAsks.friends(level, want, middle, CityNeeds.NEAR).stream().filter(f -> CityNeeds.suits(r, GapAsks.build(f))).toList();
        if (by.isEmpty() && friends.isEmpty()) return;
        l.work += GapAsks.pace(r, by, !friends.isEmpty());
        for (ServerPlayer x : by) Notify.bar(x, Notify.Tone.HINT, "civ.missions.fetch.work", item(c.need()).getHoverName(), (int) Math.min(100, 100 * l.work / CityNeeds.TAKES));
        if (l.work < CityNeeds.TAKES) return;
        l.work = 0;
        ServerPlayer gets = by.isEmpty() ? want.stream().filter(friends.getFirst()::isOwnedBy).findFirst().orElseThrow() : by.getFirst();
        level.playSound(null, l.spot, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1, 1.2f);
        ItemStack load = load(p.planet(), c);
        Component name = load.getHoverName();
        if (!gets.getInventory().add(load) || !load.isEmpty()) gets.drop(load, false);
        Notify.news(gets, Notify.Tone.NEWS, "voyage.people.fetched", name);
    }

    private static ItemStack item(Need n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(CityNeeds.item(n.item()))));
    }

    /** A load of it, marked for this camp's need: only what was gathered for it will do. */
    private static ItemStack load(String planet, Camp c) {
        ItemStack s = item(c.need());
        Component name = Notify.text("voyage.people.fetch_item", s.getHoverName(), c.name());
        CompoundTag d = new CompoundTag(), t = new CompoundTag();
        d.putString("Planet", planet);
        d.putInt("Camp", c.index());
        d.putLong("Since", c.need().since());
        t.put(FOR, d);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.CUSTOM_NAME, name);
        return s;
    }

    private static boolean loadFor(ItemStack s, String planet, Camp c) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(FOR) || c.need().kind() != Need.Kind.FETCH) return false;
        CompoundTag d = data.copyTag().getCompound(FOR);
        return d.getString("Planet").equals(planet) && d.getInt("Camp") == c.index() && d.getLong("Since") == c.need().since();
    }

    private static boolean holds(ServerPlayer p, String planet, Camp c) {
        return p.getInventory().contains(s -> loadFor(s, planet, c));
    }

    /** What was fetched is handed to the chief, or laid by the fire. Whether it was that. */
    static boolean handed(ServerPlayer pl, ItemStack held, PlanetPeople p, Camp c) {
        if (!loadFor(held, p.planet(), c)) return false;
        held.shrink(1);
        met(pl, p.planet(), c.index());
        return true;
    }

    // ---- the lost young one -----------------------------------------------------------------------------------

    /** It waits out on the land until somebody finds it as they would one of a city's; then it is led or carried home, or guarded until its people come. */
    static void lost(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        if (c.need().kind() != Need.Kind.LOST || !c.need().open()) return;
        CreatureEntity young = PeopleMembers.lostOf(level, p, c, fire, PeopleDeals.LOST_OUT);
        if (young == null) return;
        Live l = live(p, c);
        if (l.young != young) { // let out now, or again after everybody left
            l.young = young;
            l.lostAt = young.blockPosition();
            l.found = false;
            l.guarded = 0;
            l.leader = null;
            young.setInvulnerable(true); // nothing takes it while nobody has found it
        }
        l.steps++;
        List<ServerPlayer> all = party(level);
        if (!l.found) {
            young.getNavigation().stop();
            young.restrictTo(l.lostAt, 2);
            PeopleMembers.body(level).ifPresent(g -> GapAsks.smell(level, all, l.lostAt, scent(p, c), g.id(), c.name()));
            ServerPlayer finds = all.stream().filter(x -> x.distanceTo(young) <= 6 || x.distanceTo(young) <= CityNeeds.SEEN && x.hasLineOfSight(young)).findFirst().orElse(null);
            if (finds == null) GapAsks.sense(level, all, young, l.steps % CityNeeds.CALLS == 0, l.steps % TELLS == 0);
            else found(finds, p, c, l, young);
            return;
        }
        ServerPlayer lead = l.leader == null ? null : level.getServer().getPlayerList().getPlayer(l.leader);
        if (lead == null || lead.level() != level || lead.distanceTo(young) > 48) {
            lead = all.stream().filter(x -> x.distanceTo(young) <= 24).min(Comparator.comparingDouble(x -> x.distanceTo(young))).orElse(null);
            l.leader = lead == null ? null : lead.getUUID();
        }
        if (lead == null) return;
        if (young.distanceToSqr(Vec3.atCenterOf(fire)) <= PeopleDeals.HOME * PeopleDeals.HOME) {
            home(level, p, c, young, lead);
            return;
        }
        if (lead.distanceTo(young) <= CityNeeds.GUARDS && young.blockPosition().closerThan(l.lostAt, CityNeeds.GUARDS)) {
            int left = CityNeeds.GUARD - ++l.guarded;
            if (left <= 0) {
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, young.getX(), young.getY() + 1, young.getZ(), 16, 0.6, 0.6, 0.6, 0);
                home(level, p, c, young, lead);
                return;
            }
            if (left % 60 == 0) Notify.bar(lead, Notify.Tone.HINT, "civ.missions.guarding", left / 60);
        }
        GapAsks.carry(level, all, young, l.crouch, CROUCH);
        if (young.isPassenger()) {
            young.getNavigation().stop();
            if (young.getVehicle() instanceof ServerPlayer bearer) l.leader = bearer.getUUID();
        } else if (young.distanceTo(lead) > 3 && young.getNavigation().isDone()) young.getNavigation().moveTo(lead, 1.2);
    }

    private static List<UUID> scent(PlanetPeople p, Camp c) {
        return GapAsks.scentIds(PeopleMembers.key(p.planet(), c.index()));
    }

    private static void found(ServerPlayer by, PlanetPeople p, Camp c, Live l, CreatureEntity young) {
        l.leader = by.getUUID();
        if (l.found) return;
        l.found = true;
        young.setInvulnerable(false);
        young.clearRestriction();
        Tracks.fade(by.server, scent(p, c));
        Voices.say(young, Voice.Utterance.CALL);
        Notify.news(by, Notify.Tone.NEWS, "voyage.people.lost_follows", c.name(), CityNeeds.GUARD / 60);
    }

    /** Somebody speaks to it: it follows them from now on. */
    static void spokenTo(ServerPlayer by, CreatureEntity young, PlanetPeople p, Camp c) {
        if (c.need().kind() != Need.Kind.LOST || !c.need().open()) return;
        Live l = live(p, c);
        if (l.young == young) found(by, p, c, l, young);
    }

    private static void home(PlanetLevel level, PlanetPeople p, Camp c, CreatureEntity young, ServerPlayer lead) {
        Entity bearer = young.getVehicle();
        PeopleMembers.homeAgain(level, p, c, young);
        if (bearer instanceof ServerPlayer b) b.connection.send(new ClientboundSetPassengersPacket(b)); // nobody tells a player of their own riders
        met(lead, p.planet(), c.index());
    }

    // ---- the beast --------------------------------------------------------------------------------------------

    /** A beast of the planet prowls near a camp that asks to be rid of it, and goes for its members. Won over, it is gone as if it were dead. */
    static void beast(PlanetLevel level, PlanetPeople p, Camp c, BlockPos fire) {
        if (c.need().kind() != Need.Kind.BEAST || !c.need().open()) return;
        Live l = live(p, c);
        List<ServerPlayer> all = party(level);
        CreatureEntity was = l.beast;
        if (was != null && was.getRemovalReason() == Entity.RemovalReason.DISCARDED) { // gone to its new home already, or put away with the camp: only a friend's counts
            l.beast = null;
            Optional<ServerPlayer> friend = friend(all, was);
            if (friend.isPresent()) {
                met(friend.get(), p.planet(), c.index());
                return;
            }
        }
        CreatureEntity beast = l.beast = PeopleMembers.beastOf(level, p, c, fire, PeopleDeals.BEAST_OUT);
        if (beast == null) return;
        Optional<ServerPlayer> friend = friend(all, beast);
        if (friend.isPresent()) {
            PeopleMembers.release(p.planet(), c.index(), beast);
            beast.setTarget(null);
            met(friend.get(), p.planet(), c.index());
            return;
        }
        if (beast.impress().active() || beast.getTarget() != null) return;
        List<CreatureEntity> members = PeopleMembers.shownOf(level, p.planet(), c.index());
        if (!members.isEmpty() && level.getRandom().nextInt(10) == 0) beast.setTarget(members.get(level.getRandom().nextInt(members.size())));
    }

    private static Optional<ServerPlayer> friend(List<ServerPlayer> all, CreatureEntity beast) {
        return all.stream().filter(x -> beast.wasImpressedBy(x.getUUID()) || beast.isOwnedBy(x)).findFirst();
    }

    /** A camp's beast was killed: whoever's team did it, or whose creature, met the need. */
    static void beastKilled(String planet, int camp, @Nullable Entity by) {
        ServerPlayer pl = by instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : by instanceof ServerPlayer x ? x : null;
        if (pl != null) met(pl, planet, camp);
    }

    /** Somebody who intimidates has roared: a camp's beast near them may run for good, as a city's hunter does. */
    public static void roared(ServerLevel level, LivingEntity by) {
        ServerPlayer pl = by instanceof ServerPlayer x ? x : by instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : null;
        if (pl == null || live.get().isEmpty()) return;
        for (var x : Map.copyOf(live.get()).entrySet()) {
            CreatureEntity beast = x.getValue().beast;
            if (beast == null || beast == by || beast.level() != level || beast.isRemoved() || !beast.isAlive() || beast.distanceTo(by) > CityNeeds.FRIGHT) continue;
            Optional<PeopleMembers.Tag> of = PeopleMembers.beastTag(beast);
            if (of.isEmpty() || !GapAsks.build(by).abilities().contains(Abilities.INTIMIDATE)) continue;
            if (!CityNeeds.frightens(beast.getHealth() / beast.getMaxHealth(), GapAsks.size(by), GapAsks.size(beast))) {
                Notify.bar(pl, Notify.Tone.HINT, "civ.missions.stands");
                continue;
            }
            x.getValue().beast = null;
            PeopleMembers.release(of.get().planet(), of.get().camp(), beast);
            GapAsks.runs(level, beast, by);
            met(pl, of.get().planet(), of.get().camp());
        }
    }

    // ---- how it ends ------------------------------------------------------------------------------------------

    /** A player did what a camp asked: their team is remembered for it, and the first time of its kind there, whoever of the team is by learns a step to a part this people wears. */
    private static void met(ServerPlayer by, String planet, int camp) {
        var server = by.server;
        String team = PlanetPeoples.team(server, by.getUUID());
        PlanetPeople after = PlanetPeoples.of(server, planet).flatMap(p -> PeopleNeeds.meet(p, camp, team, WorldClock.day(server))).orElse(null);
        if (after == null) return;
        PeopleDeals.settle(server, after, team);
        Camp c = after.camps().get(camp);
        Need.Kind kind = c.need().kind();
        Notify.news(by, Notify.Tone.NEWS, "voyage.people.need_met", c.name());
        if (!PeopleNeeds.teaches(c, team, kind) || !(by.level() instanceof PlanetLevel level) || !level.dimension().location().toString().equals(planet)) return;
        Genome body = PeopleMembers.body(level).orElse(null);
        if (body == null) return;
        PlanetPeoples.edit(server, planet, camp, x -> PeopleNeeds.taught(x, team, kind));
        List<ServerPlayer> there = new ArrayList<>(PeopleDeals.teamOn(server, planet, team));
        there.removeIf(x -> x.distanceTo(by) > CityNeeds.LEARNS);
        for (ServerPlayer x : there) Adventures.step(x, body, "civ.missions.part");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<Ask> forTestsGaps(PlanetLevel level, PlanetPeople p, int camp) {
        return PeopleDeals.options(level, p).get(camp).gaps();
    }

    /** Where what this camp asks to have fetched lies now. */
    @Nullable
    public static BlockPos forTestsSpot(PlanetLevel level, PlanetPeople p, int camp) {
        return at(level, p, p.camps().get(camp));
    }

    public static Optional<Entity> forTestsThing(String planet, int camp) {
        return Optional.ofNullable(live.get().get(PeopleMembers.key(planet, camp))).map(l -> l.thing);
    }
}

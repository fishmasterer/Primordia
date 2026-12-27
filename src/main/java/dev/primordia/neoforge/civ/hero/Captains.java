package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.CaptainRules;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroGift;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.WoundTuning;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Heroes who lead a party of their own (docs/heroes.md, "Captains"). The party is a {@link Party} like a player's, led by the hero's
 * id; where it goes is the hero's {@link Duty}. Meanwhile the hero's creature is in its player's Storage, so it is in one place only,
 * and whoever takes it out calls the captain back. A fight with no player in it is settled by {@link UnseenFight}.
 */
public final class Captains {
    private Captains() {}

    // ---- who leads --------------------------------------------------------------------------------------------------

    /** The hero who leads a party, while they still do. */
    public static Optional<Hero> of(MinecraftServer server, Party p) {
        return p.leader().kind() != Party.Leader.Kind.COMPANION ? Optional.empty() : Heroes.get(server, p.leader().id()).filter(h -> h.duty().kind().leads());
    }

    /** The party a hero leads, but for one that is on its way home for good. */
    public static Optional<Party> party(MinecraftServer server, UUID hero) {
        return Armies.all(server).stream().filter(p -> p.state() != Party.State.HOME && led(p, hero)).findFirst();
    }

    private static boolean led(Party p, UUID hero) {
        return p.leader().kind() == Party.Leader.Kind.COMPANION && p.leader().id().equals(hero);
    }

    /** The player whose captain leads a party, if they are on. */
    @Nullable
    public static ServerPlayer player(MinecraftServer server, Party p) {
        return Heroes.get(server, p.leader().id()).map(h -> server.getPlayerList().getPlayer(h.owner())).orElse(null);
    }

    /** How many more of a player's heroes may lead a party. */
    public static int room(MinecraftServer server, UUID player) {
        return Math.max(0, CaptainRules.MOST - (int) Heroes.owned(server, player).stream().filter(h -> h.duty().kind().leads()).count());
    }

    /** Why a hero can't be given a party now, a key under {@code civ.heroes.duty.stop}, or "". */
    static String stop(ServerPlayer p, Hero h) {
        if (RivalCities.townOf(p.server, p.getUUID()).isEmpty()) return "no_town";
        if (room(p.server, p.getUUID()) == 0) return "one_captain";
        if (fights(p)) return "fighting";
        return body(p, h) == null ? "not_with_you" : "";
    }

    /** Why a hero can't change troops with their player now, or be given their first ones: a key under {@code civ.heroes.duty.stop}, or "". */
    public static String stopTroops(ServerPlayer p, Hero h) {
        if (!h.duty().kind().leads()) return stop(p, h);
        return fights(p) ? "fighting" : party(p.server, h.id()).filter(x -> PartyOrders.beside(p, x)).isEmpty() ? "too_far" : "";
    }

    @Nullable
    static CreatureEntity body(ServerPlayer p, Hero h) {
        return p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c && c.groupOwner().isEmpty() && Heroes.near(p, c) ? c : null;
    }

    static boolean fights(ServerPlayer p) {
        return Fields.phase(p).isPresent() || Meetings.busy(p.getUUID());
    }

    /** The troops a hero may lead: as many as somebody nobody has heard of, and what their own skill adds. */
    public static int most(MinecraftServer server, UUID town, Hero h) {
        return HeroRules.troops(Armies.most(server, town), List.of(h));
    }

    /** A hero who goes with a player sets out at the head of these, with this much to eat, and follows them until told otherwise. */
    public static boolean lead(ServerPlayer p, UUID hero, Roster troops, int food) {
        Hero h = Heroes.get(p.server, hero).filter(x -> x.owner().equals(p.getUUID())).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (h == null || t == null || troops.isEmpty() || !stop(p, h).isEmpty()) return false;
        CreatureEntity c = body(p, h);
        Vec3 at = c.position();
        if (!CreatureStorage.store(p, c, true)) return false;
        Heroes.duty(p.server, hero, Duty.FOLLOW);
        Armies.start(p.server, new Party(UUID.randomUUID(), t.id(), new Party.Leader(Party.Leader.Kind.COMPANION, hero), troops, Party.State.MARCH, p.level().dimension().location().toString(), at.x, at.z, food, 0, 0, Captives.NONE));
        Notify.event(p, "town", "civ.heroes.captain", h.name(), troops.size());
        return true;
    }

    /** Whether a hero is still where whoever is away on duty is kept. */
    static boolean away(MinecraftServer server, Hero h) {
        return CreatureStorage.get(server).stored(h.owner(), h.id()).isPresent();
    }

    /** A hero's duty is over at a place: they join their player again if that one is near, or wait in Storage. */
    static void back(MinecraftServer server, Hero h, String dim, double x, double z) {
        Heroes.duty(server, h.id(), Duty.NONE);
        ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
        if (p == null || !away(server, h)) return;
        boolean near = p.isAlive() && p.level().dimension().location().toString().equals(dim) && Math.hypot(p.getX() - x, p.getZ() - z) <= PartyRules.WITH
                && CreatureEntity.packSize(p) < CreatureEntity.packLimit(p);
        if (near && CreatureStorage.release(p, h.id(), p.serverLevel(), p.blockPosition().below()) != null) Notify.event(p, "town", "civ.heroes.back", h.name());
        else Notify.event(p, "town", "civ.heroes.back_storage", h.name());
    }

    /** A captain's party is home, and its troops are the garrison's. */
    public static void home(MinecraftServer server, Party p) {
        of(server, p).ifPresent(h -> back(server, h, p.dim(), p.x(), p.z()));
    }

    /** A captain gives up a party that has nobody left in it. */
    public static void disband(ServerPlayer p, Hero h) {
        back(p.server, h, p.level().dimension().location().toString(), p.getX(), p.getZ());
    }

    /** Every few seconds, for a hero whose player is on: a captain with no party left, or one who was taken out of Storage, is none. */
    static void look(MinecraftServer server, Hero h) {
        if (!h.duty().kind().leads()) return;
        Optional<Party> party = Armies.all(server).stream().filter(p -> led(p, h.id())).findFirst();
        if (!away(server, h)) {
            Heroes.duty(server, h.id(), Duty.NONE);
            party.ifPresent(p -> Armies.sendHome(server, p));
        } else if (party.isEmpty()) back(server, h, "", 0, 0);
    }

    // ---- where they go ----------------------------------------------------------------------------------------------

    /** One step of a captain's party before it walks: whether it still is one, and what it packs while it stands by its town's Hall. */
    public static Party step(MinecraftServer server, Party p, Town t) {
        Hero h = of(server, p).orElse(null);
        if (h == null || !away(server, h) || RivalCities.townOf(server, h.owner()).filter(x -> x.id().equals(p.town())).isEmpty()) return p.with(Party.State.HOME);
        int pack = RosterRules.eats(p.roster().size()) * RosterRules.PACK_DAYS;
        if (p.food() >= pack || !p.dim().equals(t.hall().dim()) || p.from(t.hall().x(), t.hall().z()) > PartyRules.GATE) return p;
        return p.withFood(p.food() + Tribes.takeFood(server, t.id(), pack - p.food()), p.hungry());
    }

    /** Where a captain's party is going, or null while it stays. Nobody goes anywhere, or fights, while their player is off. */
    @Nullable
    public static Vec3 heads(MinecraftServer server, Party p, Town t) {
        Hero h = of(server, p).orElse(null);
        if (h == null || player(server, p) == null) return null;
        RivalArmies.Army foe = foe(server, p, h).orElse(null);
        if (foe != null) return new Vec3(foe.x(), 0, foe.z());
        Duty d = h.duty();
        // Somebody who keeps a place walks home for more before the last day's food is gone.
        if ((d.kind() == Duty.Kind.GUARD || d.kind() == Duty.Kind.PATROL) && p.food() < RosterRules.eats(p.roster().size())) return new Vec3(t.hall().x(), 0, t.hall().z());
        return post(server, p, h, t);
    }

    /** Where a captain should be by their duty. */
    @Nullable
    private static Vec3 post(MinecraftServer server, Party p, Hero h, Town t) {
        Duty d = h.duty();
        return switch (d.kind()) {
            case GUARD -> new Vec3(d.x(), 0, d.z());
            case PATROL -> road(server, p, t, d.of());
            case FOLLOW, ESCORT -> {
                ServerPlayer with = goesWith(server, h);
                if (with != null) yield fights(with) || !with.isAlive() || with.isSpectator() || !p.dim().equals(with.level().dimension().location().toString()) ? null : with.position();
                yield trader(server, t, d.of()).map(Vec3::atCenterOf).orElse(null);
            }
            case NONE, GOVERN, CARAVAN -> null;
        };
    }

    /** The player a captain goes along with, if there is one and they are on. */
    @Nullable
    private static ServerPlayer goesWith(MinecraftServer server, Hero h) {
        return switch (h.duty().kind()) {
            case FOLLOW -> server.getPlayerList().getPlayer(h.owner());
            case ESCORT -> server.getPlayerList().getPlayer(h.duty().of());
            default -> null;
        };
    }

    /** Where a city's trader stands whom the town sees home. */
    static Optional<BlockPos> trader(MinecraftServer server, Town t, UUID city) {
        return CityAsks.all(server, t.id()).stream().filter(m -> m.active() && m.kind() == CityMissions.Kind.ESCORT && m.giver().equals(city)).findFirst().map(m -> BlockPos.of(m.at()));
    }

    /** Where on the road to a city or another town a patrol is now. */
    @Nullable
    private static Vec3 road(MinecraftServer server, Party p, Town t, UUID to) {
        Optional<RivalCity> city = RivalCityData.get(server).get(to);
        Optional<Town> town = city.isPresent() ? Optional.empty() : TownSavedData.get(server).get(to);
        if (city.isEmpty() && town.isEmpty()) return null;
        int x = city.map(RivalCity::x).orElseGet(() -> town.get().hall().x()), z = city.map(RivalCity::z).orElseGet(() -> town.get().hall().z());
        double at = CaptainRules.along(Waystations.length(server, t, to, x, z), PartyRules.march(p.roster().stacks()), server.overworld().getGameTime());
        return Vec3.atCenterOf(Waystations.point(server, t, to, x, z, at));
    }

    // ---- what they fight --------------------------------------------------------------------------------------------

    /** A rival city's army that a captain goes for: near what they keep, an enemy of their town, and not too strong for them. */
    private static Optional<RivalArmies.Army> foe(MinecraftServer server, Party p, Hero h) {
        ServerLevel level = level(server, p);
        if (level == null || Armies.number(server, p) == 0) return Optional.empty();
        double x = p.x(), z = p.z(), reach = CaptainRules.KEEPS;
        switch (h.duty().kind()) {
            case GUARD -> {
                x = h.duty().x();
                z = h.duty().z();
            }
            case PATROL -> {}
            default -> {
                ServerPlayer with = goesWith(server, h);
                if (with != null && (fights(with) || with(server, p, with) && Armies.with(with).filter(o -> Armies.number(server, o) > 0).isPresent())) return Optional.empty(); // they fight in that one's battle
                reach = CaptainRules.BESIDE;
            }
        }
        double own = strength(server, p);
        return RivalArmies.near(level, x, z, reach).stream().filter(a -> !RivalArmies.held(a.id()) && !RivalArmies.homeward(server, a.id()) && Meetings.hostile(server, p, a))
                .filter(a -> UnseenFight.dares(own, Meetings.strength(server, a))).min(java.util.Comparator.comparingDouble(a -> p.from(a.x(), a.z())));
    }

    private static double strength(MinecraftServer server, Party p) {
        return UnseenFight.strength(Meetings.strength(server, p), RosterRules.morale(Armies.morale(server, p)));
    }

    /** After a step: a captain who has come up to a foe fights it, with nobody there to see. */
    public static void meets(MinecraftServer server, Party p, Town t) {
        Hero h = of(server, p).orElse(null);
        if (h == null || player(server, p) == null) return;
        foe(server, p, h).filter(a -> p.from(a.x(), a.z()) <= CaptainRules.MEETS).ifPresent(a -> fight(server, p, h, a, server.overworld().getRandom().nextDouble()));
    }

    static void fight(MinecraftServer server, Party p, Hero h, RivalArmies.Army a, double luck) {
        List<UUID> own = new ArrayList<>(), foes = new ArrayList<>();
        for (Armies.Unit u : Armies.units(server, p)) own.addAll(Collections.nCopies(u.fit(), u.squad().id()));
        for (RivalArmies.Unit u : RivalArmies.units(server, a.id())) foes.addAll(Collections.nCopies(u.fit(), u.squad().id()));
        UnseenFight f = UnseenFight.of(strength(server, p), Meetings.strength(server, a), own.size(), foes.size(), luck);
        String city = RivalCityData.get(server).get(a.city()).map(RivalCity::name).orElse("");
        lesson(server, p, foes.size(), 1);
        Random r = new Random(server.overworld().getRandom().nextLong());
        Collections.shuffle(own, r);
        Collections.shuffle(foes, r);
        Map<UUID, Integer> tiers = new HashMap<>();
        for (var s : p.roster().stacks()) tiers.put(s.id(), s.rank().tier());
        for (RivalArmies.Unit u : RivalArmies.units(server, a.id())) tiers.put(u.squad().id(), u.squad().rank().tier());
        WoundTuning wounds = WoundTuning.now();
        boolean healer = Armies.healer(server, p);
        for (UUID id : own.subList(0, f.own())) Armies.fell(server, p, id, r.nextDouble() < wounds.diesUnseen(tiers.get(id), healer));
        for (UUID id : foes.subList(0, f.foes())) RivalArmies.fell(server, a.id(), id, r.nextDouble() < wounds.diesUnseen(tiers.get(id), false));
        Heroes.learn(server, h.id(), HeroSkill.FIGHTING, HeroRules.DAY / 2);
        ServerPlayer owner = player(server, p);
        if (owner != null) Notify.event(owner, "town", f.won() ? "civ.heroes.captain_won" : "civ.heroes.captain_lost", h.name(), city, f.own());
        RivalArmies.fought(server, a.id(), f.won() ? Armies.Outcome.LOST : Armies.Outcome.WON);
        Armies.fought(server, p, f.won() ? Armies.Outcome.WON : Armies.Outcome.LOST, RosterRules.won(power(own, tiers), power(foes, tiers), RosterRules.IN_THE_FIELD));
    }

    private static double power(List<UUID> who, Map<UUID, Integer> tiers) {
        return who.stream().mapToDouble(id -> SquadRules.power(tiers.get(id))).sum();
    }

    /** What a captain's troops learn from so many foes nobody saw them meet, shared as at home ({@link Garrisons}). */
    private static void lesson(MinecraftServer server, Party p, int foes, double share) {
        long day = Garrisons.day(server, p.town());
        double all = SquadRules.strength(p.roster().stacks(), day);
        if (all > 0) for (var s : p.roster().stacks()) Armies.learnt(server, p, s.id(), share * SquadRules.lessonUnseen(s.rank().tier(), all, foes) * SquadRules.strength(s, day) / all);
    }

    /** A captain's party is beaten: it is on its way home, and the hero is hurt for a day, or dead where the server lets heroes die. */
    public static void beaten(MinecraftServer server, Party p) {
        of(server, p).ifPresent(h -> hurt(server, h));
    }

    static void hurt(MinecraftServer server, Hero h) {
        Heroes.duty(server, h.id(), Duty.NONE);
        if (Heroes.dies(server)) {
            CreatureStorage.get(server).take(h.owner(), h.id());
            Heroes.died(server, h.id());
        } else Fainting.hurt(server, h.owner(), h.id());
    }

    /** The parties of captains who go along with a player and fight in their battle: as many as there is room for beside so many of the player's own. */
    public static List<Party> joins(ServerPlayer p, int own) {
        List<Party> out = new ArrayList<>();
        int all = own;
        for (Party x : Armies.all(p.server)) {
            Hero h = of(p.server, x).orElse(null);
            int n = h == null || player(p.server, x) == null || x.state() == Party.State.HOME || goesWith(p.server, h) != p || !with(p.server, x, p) ? 0 : Armies.number(p.server, x);
            if (n == 0 || all + n > CaptainRules.TOGETHER) continue;
            all += n;
            out.add(x);
        }
        return out;
    }

    private static boolean with(MinecraftServer server, Party x, ServerPlayer p) {
        return x.dim().equals(p.level().dimension().location().toString()) && PartyRules.with(x, p.getX(), p.getZ());
    }

    // ---- robbers ----------------------------------------------------------------------------------------------------

    /** Whether a captain who patrols the road between two places beats the robbers who came for a caravan on it. */
    public static boolean drivesOff(MinecraftServer server, Town t, UUID to) {
        return robbers(server, t, d -> d.kind() == Duty.Kind.PATROL && d.of().equals(to), null);
    }

    /** Whether a captain who sees a city's trader home beats the robbers who came for that one here. */
    public static boolean sees(MinecraftServer server, Town t, UUID city, BlockPos trader) {
        return robbers(server, t, d -> d.kind() == Duty.Kind.ESCORT && d.of().equals(city), trader);
    }

    private static boolean robbers(MinecraftServer server, Town t, java.util.function.Predicate<Duty> which, @Nullable BlockPos at) {
        int many = RobberyRules.raiders(server.overworld().getRandom().nextDouble());
        for (Party p : Armies.all(server)) {
            Hero h = p.town().equals(t.id()) && p.state() != Party.State.HOME ? of(server, p).filter(x -> which.test(x.duty())).orElse(null) : null;
            if (h == null || player(server, p) == null || at != null && p.from(at.getX(), at.getZ()) > PartyRules.WITH) continue;
            if (!SquadRules.holdsUnseen(SquadRules.strength(p.roster().stacks(), Garrisons.day(server, t.id())), many)) continue;
            lesson(server, p, many, 1);
            Heroes.learn(server, h.id(), HeroSkill.FIGHTING, HeroRules.DAY / 4);
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.heroes.robbers", h.name());
            return true;
        }
        return false;
    }

    // ---- how they look ----------------------------------------------------------------------------------------------

    /** A captain's own look for the one who carries the banner: a creature made for it, not in the world yet. */
    public static Optional<CreatureEntity> bearer(ServerLevel level, Party p) {
        Hero h = of(level.getServer(), p).orElse(null);
        CompoundTag tag = h == null ? null : CreatureStorage.get(level.getServer()).stored(h.owner(), h.id()).orElse(null);
        return tag == null ? Optional.empty() : Armies.standIn(level, p.id(), tag);
    }

    /** A captain learns to scout by the way they walk at the head of a party. */
    public static void walked(MinecraftServer server, Party p, double blocks) {
        if (blocks <= 0) return;
        Hero h = of(server, p).orElse(null);
        if (h == null) return;
        double all = WALKED.get().merge(h.id(), blocks, Double::sum);
        if (all < 100) return;
        WALKED.get().remove(h.id());
        Heroes.learn(server, h.id(), HeroSkill.SCOUTING, HeroRules.walked(all));
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Double>> WALKED = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: under 100 blocks that aren't counted yet

    @Nullable
    private static ServerLevel level(MinecraftServer server, Party p) {
        ResourceLocation dim = ResourceLocation.tryParse(p.dim());
        return dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Settles a fight between a captain and an army now. */
    public static void forTestsFight(MinecraftServer server, UUID hero, RivalArmies.Army a, double luck) {
        party(server, hero).ifPresent(p -> fight(server, p, Heroes.get(server, hero).orElseThrow(), a, luck));
    }
}

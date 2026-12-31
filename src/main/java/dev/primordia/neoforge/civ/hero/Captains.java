package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.CaptainRules;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.civ.war.WoundTuning;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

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
        Heroes.setOut(p.server, hero, troops.size());
        Armies.start(p.server, new Party(UUID.randomUUID(), t.id(), new Party.Leader(Party.Leader.Kind.COMPANION, hero), troops, Party.State.MARCH, p.level().dimension().location().toString(), at.x, at.z, food, 0, 0, Captives.NONE));
        Notify.event(p, "town", "civ.heroes.captain", h.name(), troops.size());
        return true;
    }

    /** How many soldiers a hero could take along from home now: those who are well there, if the two stand by the Hall and the player may send them. */
    static int home(ServerPlayer p, Town t, Hero h) {
        CreatureEntity c = body(p, h);
        if (c == null || !p.level().dimension().location().toString().equals(t.hall().dim()) || Math.hypot(c.getX() - t.hall().x(), c.getZ() - t.hall().z()) > PartyRules.GATE
                || !Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER) || GuardPosts.alarmed(p.server, t.id())) return 0;
        return Garrisons.of(p.server, t.id()).roster().fit(Garrisons.day(p.server, t.id()));
    }

    /** A hero sets out from home at the head of {@code n} of the garrison, with food from the town for some days, to do a duty of a captain's. */
    static boolean leadOut(ServerPlayer p, Town t, Hero h, int n, Duty d) {
        int go = Math.min(n, Math.min(home(p, t, h), most(p.server, t.id(), h)));
        if (go <= 0 || !d.kind().leads() || !stop(p, h).isEmpty()) return false;
        CreatureEntity c = body(p, h);
        Vec3 at = c.position();
        if (!CreatureStorage.store(p, c, true)) return false;
        Party party = Armies.filled(p.server, new Party(UUID.randomUUID(), t.id(), new Party.Leader(Party.Leader.Kind.COMPANION, h.id()), Roster.NONE, Party.State.MARCH, t.hall().dim(), at.x, at.z, 0, 0, 0, Captives.NONE), go, go);
        Heroes.duty(p.server, h.id(), d);
        Heroes.setOut(p.server, h.id(), party.roster().size());
        Armies.start(p.server, party.withFood(Tribes.takeFood(p.server, t.id(), Armies.eats(p.server, party) * RosterRules.PACK_DAYS), 0));
        Notify.event(p, "town", "civ.heroes.captain", h.name(), party.roster().size());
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
        if (!athome(p, t)) return p;
        ServerPlayer owner = player(server, p);
        Party now = owner != null && keeps(h) ? refit(server, owner, p, h, t) : p;
        int pack = Armies.eats(server, now) * RosterRules.PACK_DAYS;
        return now.food() >= pack ? now : now.withFood(now.food() + Tribes.takeFood(server, t.id(), pack - now.food()), now.hungry());
    }

    /** Whether a party stands by its town's Hall, where it finds food, a Jail and beds: whoever is hurt is well at the next dawn there. */
    public static boolean athome(Party p, Town t) {
        return p.dim().equals(t.hall().dim()) && p.from(t.hall().x(), t.hall().z()) <= PartyRules.GATE;
    }

    /** Whether a captain keeps a place or a road, and goes home by themselves when they have to. */
    private static boolean keeps(Hero h) {
        return h.duty().kind() == Duty.Kind.GUARD || h.duty().kind() == Duty.Kind.PATROL;
    }

    /** At home a captain hands over their captives, as many as the Jail holds, and takes along garrison troops for those they lost, as many as it spares. */
    private static Party refit(MinecraftServer server, ServerPlayer owner, Party p, Hero h, Town t) {
        if (GuardPosts.alarmed(server, t.id())) return p;
        p = Armies.jailed(server, p);
        boolean few = PartyWits.worn(p.roster().size(), p.roster().size(), h.setOut());
        int lost = Math.min(h.setOut(), most(server, t.id(), h)) - p.roster().size();
        if (lost > 0 && Roles.may(server, t, owner.getUUID(), TownRoles.Act.WAR_BANNER)) {
            Party more = Armies.filled(server, p, lost);
            if (more != p) Notify.event(owner, "town", "civ.heroes.captain_filled", h.name(), more.roster().size() - p.roster().size());
            p = more;
        }
        // They make do with those they have, rather than wait at home for good.
        if (few) Heroes.setOut(server, h.id(), Math.max(1, p.roster().size()));
        return p;
    }

    /** Where a captain's party is going, or null while it stays. Nobody goes anywhere, or fights, while their player is off. */
    @Nullable
    public static Vec3 heads(MinecraftServer server, Party p, Town t) {
        Hero h = of(server, p).orElse(null);
        if (h == null || player(server, p) == null) return null;
        Around round = around(server, p, h, t);
        PartyWits.Act act = round.act;
        Map<UUID, UUID> runs = RUNS.get();
        if (act.what() != PartyWits.What.FLEE) runs.remove(p.id());
        else if (!act.foe().orElseThrow().id().equals(runs.put(p.id(), act.foe().get().id())) && TOLD.get().add(act.foe().get().id()))
            Notify.event(player(server, p), "town", "civ.heroes.captain_runs", h.name(), city(server, act.foe().get().id()));
        PartyWits.Other foe = act.foe().orElse(null);
        if (act.what() == PartyWits.What.ATTACK) return new Vec3(foe.x(), 0, foe.z());
        if (act.what() == PartyWits.What.FLEE) {
            double[] to = PartyWits.away(round.own, round.foes, safe(server, p, t, round, foe));
            return new Vec3(to[0], 0, to[1]);
        }
        return keeps(h) && wantsHome(server, p, h, t) ? new Vec3(t.hall().x(), 0, t.hall().z()) : post(server, p, h, t);
    }

    /** Whether a captain walks home, or stays there: for food before the last day's is gone, to mend, for others in place of those who fell, or with as many captives as they can hold. */
    private static boolean wantsHome(MinecraftServer server, Party p, Hero h, Town t) {
        int troops = p.roster().size(), fit = Armies.number(server, p);
        return p.food() < Armies.eats(server, p) || PartyWits.worn(troops, fit, h.setOut()) || athome(p, t) && PartyWits.mending(troops, fit)
                || !p.captives().isEmpty() && p.captives().size() >= CaptiveRules.party(troops) && Garrisons.jailRoom(server, t.id()) > 0;
    }

    /** Whether a captain keeps up with a player, for which they hurry. On their own errands they walk, and catch only who is slower. */
    public static boolean hurries(MinecraftServer server, Party p) {
        return of(server, p).filter(h -> goesWith(server, h) != null).isPresent();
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
            case NONE, GOVERN, CARAVAN, HELP, TRADE, PERFORM, KEEP -> null;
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

    /** Which army each captain runs from now. */
    private static final ServerScoped<Map<UUID, UUID>> RUNS = ServerScoped.of(HashMap::new); // memory-only: they look again at their next step
    /** The armies a captain's player has heard of that their captain runs from. */
    private static final ServerScoped<Set<UUID>> TOLD = ServerScoped.of(HashSet::new); // memory-only: told once more after a restart

    /** What a captain sees around them, and what they make of it. */
    private record Around(PartyWits.Other own, List<PartyWits.Other> with, List<PartyWits.Other> shields, List<PartyWits.Other> foes, PartyWits.Act act) {}

    private static Around around(MinecraftServer server, Party p, Hero h, Town t) {
        PartyWits.Other own = other(server, p);
        ServerLevel level = level(server, p);
        if (level == null || Armies.number(server, p) == 0) return new Around(own, List.of(), List.of(), List.of(), PartyWits.NOTHING);
        ServerPlayer goes = goesWith(server, h);
        // They fight in that one's battle, and stay with them.
        boolean behind = goes != null && (fights(goes) || with(server, p, goes) && Armies.with(goes).filter(o -> Armies.number(server, o) > 0).isPresent());
        boolean guards = h.duty().kind() == Duty.Kind.GUARD;
        double x = guards ? h.duty().x() : p.x(), z = guards ? h.duty().z() : p.z();
        double reach = behind ? 0 : keeps(h) ? CaptainRules.KEEPS : CaptainRules.BESIDE;
        List<PartyWits.Other> with = new ArrayList<>(), shields = new ArrayList<>(), foes = new ArrayList<>();
        UUID side = dev.primordia.neoforge.civ.war.TownSides.id(server, p.town());
        for (Party o : Armies.all(server)) {
            if (o.id().equals(p.id()) || !o.dim().equals(p.dim()) || p.from(o.x(), o.z()) > PartyWits.REFUGE || o.state() == Party.State.HOME || !dev.primordia.neoforge.civ.war.TownSides.id(server, o.town()).equals(side) || player(server, o) == null) continue;
            if (o.town().equals(p.town()) && o.leader().kind() == Party.Leader.Kind.COMPANION) with.add(other(server, o)); // an ally's army is only shelter: nobody spends its troops for it
            shields.add(other(server, o));
        }
        double look = Math.max(reach, PartyWits.SEES) + PartyWits.SEES;
        for (RivalArmies.Army a : RivalArmies.near(level, p.x(), p.z(), guards ? Math.max(look, p.from(x, z) + look) : look)) {
            if (RivalArmies.held(a.id()) || RivalArmies.homeward(server, a.id()) || !Meetings.hostile(server, p, a) || RivalArmies.number(server, a.id()) == 0) continue;
            boolean comes = TownSavedData.get(server).get(a.town()).filter(to -> PartyWits.passes(a.x(), a.z(), to.hall().x(), to.hall().z(), x, z)).isPresent();
            foes.add(new PartyWits.Other(a.id(), a.x(), a.z(), Meetings.strength(server, a), PartyRules.march(RivalArmies.units(server, a.id()).stream().map(RivalArmies.Unit::squad).toList()), comes));
        }
        return new Around(own, with, shields, foes, PartyWits.decide(own, with, shields, foes, x, z, reach, goes == null, RUNS.get().containsKey(p.id())));
    }

    private static PartyWits.Other other(MinecraftServer server, Party p) {
        return new PartyWits.Other(p.id(), p.x(), p.z(), strength(server, p), PartyRules.WALK * Armies.pace(server, p), false);
    }

    /** Where a captain is safe from a foe: their town, the cities it holds, and friends who are the stronger. */
    private static List<double[]> safe(MinecraftServer server, Party p, Town t, Around round, PartyWits.Other foe) {
        List<double[]> out = new ArrayList<>();
        if (t.hall().dim().equals(p.dim())) out.add(new double[] {t.hall().x(), t.hall().z()});
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : data.all()) if (c.dim().equals(p.dim()) && Governance.holds(server, t, c.id())) out.add(new double[] {c.x(), c.z()});
        for (PartyWits.Other o : round.shields) if (o.strength() > foe.strength()) out.add(new double[] {o.x(), o.z()});
        return out;
    }

    private static double strength(MinecraftServer server, Party p) {
        return UnseenFight.strength(Meetings.strength(server, p), RosterRules.morale(Armies.morale(server, p)));
    }

    /** What a party is worth in a fight nobody sees: its strength and morale, with the Tactics and talents of whoever is best at them there. */
    public static double unseen(MinecraftServer server, Party p) {
        return strength(server, p) * (1 + SkillRules.unseen(PartySkills.best(server, p, Skill.TACTICS)) + PartySkills.gift(server, p, Boon.UNSEEN)
                + PartySkills.gift(server, p, Boon.BLOWS) + PartySkills.gift(server, p, Boon.HOLD));
    }

    private static String city(MinecraftServer server, UUID army) {
        return RivalArmies.get(server, army).flatMap(a -> RivalCityData.get(server).get(a.city())).map(RivalCity::name).orElse("");
    }

    /**
     * After a step: a captain who has come up to a foe they go for fights it, with nobody there to see. One who is caught by a stronger
     * foe has to fight as well, but not in the shelter of their town.
     */
    public static void meets(MinecraftServer server, Party p, Town t) {
        Hero h = of(server, p).orElse(null);
        if (h == null || player(server, p) == null) return;
        Around round = around(server, p, h, t);
        PartyWits.Other foe = round.act.foe().orElse(null);
        double far = foe == null ? 0 : p.from(foe.x(), foe.z());
        if (foe == null || far > (round.act.what() == PartyWits.What.ATTACK ? CaptainRules.MEETS : CaptainRules.CAUGHT)) return;
        // Whoever is near enough fights along, and only they count now.
        List<Party> ours = new ArrayList<>(List.of(p));
        for (PartyWits.Other o : round.with) if (p.from(o.x(), o.z()) <= PartyWits.TOGETHER) Armies.get(server, o.id()).ifPresent(ours::add);
        List<RivalArmies.Army> theirs = new ArrayList<>();
        RivalArmies.get(server, foe.id()).ifPresent(theirs::add);
        for (PartyWits.Other o : round.foes) if (o != foe && Math.hypot(o.x() - foe.x(), o.z() - foe.z()) <= PartyWits.TOGETHER) RivalArmies.get(server, o.id()).ifPresent(theirs::add);
        double a = ours.stream().mapToDouble(o -> strength(server, o)).sum(), b = theirs.stream().mapToDouble(o -> Meetings.strength(server, o)).sum();
        boolean attacks = round.act.what() == PartyWits.What.ATTACK;
        if (attacks ? UnseenFight.dares(a, b) : UnseenFight.dares(b, a) && !athome(p, t)) fight(server, ours, theirs, attacks, server.overworld().getRandom().nextDouble());
    }

    /** Settles a fight. {@code begun} is whether the captains began it, whose luck it is then. */
    static void fight(MinecraftServer server, List<Party> ours, List<RivalArmies.Army> theirs, boolean begun, double luck) {
        List<Map.Entry<Party, UUID>> own = new ArrayList<>();
        List<Map.Entry<RivalArmies.Army, RivalArmies.Unit>> foes = new ArrayList<>();
        Map<UUID, Double> share = new HashMap<>();
        for (Party p : ours) {
            for (Armies.Unit u : Armies.units(server, p)) own.addAll(Collections.nCopies(u.fit(), Map.entry(p, u.squad().id())));
            share.put(p.id(), unseen(server, p));
        }
        for (RivalArmies.Army a : theirs) for (RivalArmies.Unit u : RivalArmies.units(server, a.id())) foes.addAll(Collections.nCopies(u.fit(), Map.entry(a, u)));
        double all = share.values().stream().mapToDouble(v -> v).sum(), against = theirs.stream().mapToDouble(a -> Meetings.strength(server, a)).sum();
        UnseenFight f = begun ? UnseenFight.of(all, against, own.size(), foes.size(), luck) : UnseenFight.of(against, all, foes.size(), own.size(), luck).turned();
        String city = city(server, theirs.getFirst().id());
        for (Party p : ours) lesson(server, p, foes.size(), all <= 0 ? 0 : share.get(p.id()) / all);
        Random r = new Random(server.overworld().getRandom().nextLong());
        Collections.shuffle(own, r);
        Collections.shuffle(foes, r);
        Map<UUID, Integer> tiers = new HashMap<>();
        Map<UUID, Boolean> healer = new HashMap<>();
        for (Party p : ours) {
            for (var s : p.roster().stacks()) tiers.put(s.id(), s.rank().tier());
            healer.put(p.id(), Armies.healer(server, p));
        }
        for (var e : foes) tiers.put(e.getValue().squad().id(), e.getValue().squad().rank().tier());
        WoundTuning wounds = WoundTuning.now();
        Map<UUID, Integer> fell = new HashMap<>();
        for (int i = 0; i < f.own(); i++) {
            Party p = own.get(i).getKey();
            UUID stack = own.get(i).getValue();
            Armies.fell(server, p, stack, r.nextDouble() < wounds.diesUnseen(tiers.get(stack), healer.get(p.id())));
            fell.merge(p.id(), 1, Integer::sum);
        }
        List<Captured.Lying> lying = new ArrayList<>();
        for (int i = 0; i < f.foes(); i++) {
            RivalArmies.Army a = foes.get(i).getKey();
            Squad s = foes.get(i).getValue().squad();
            boolean dead = r.nextDouble() < wounds.diesUnseen(s.rank().tier(), false);
            RivalArmies.fell(server, a.id(), s.id(), dead);
            lying.add(new Captured.Lying(a.city(), s, dead));
        }
        for (Party p : ours) {
            Hero h = of(server, p).orElseThrow();
            Heroes.fought(server, h.id(), HeroRules.DAY / 2);
            ServerPlayer owner = player(server, p);
            if (owner != null) Notify.event(owner, "town", f.won() ? "civ.heroes.captain_won" : "civ.heroes.captain_lost", h.name(), city, fell.getOrDefault(p.id(), 0));
        }
        if (f.won()) spoils(server, ours, share, all, lying);
        for (RivalArmies.Army a : theirs) RivalArmies.fought(server, a.id(), f.won() ? Armies.Outcome.LOST : Armies.Outcome.WON);
        double pride = RosterRules.won(power(own.stream().map(Map.Entry::getValue), tiers), power(foes.stream().map(e -> e.getValue().squad().id()), tiers), RosterRules.IN_THE_FIELD);
        for (Party p : ours) Armies.fought(server, p, f.won() ? Armies.Outcome.WON : Armies.Outcome.LOST, pride);
    }

    private static double power(Stream<UUID> who, Map<UUID, Integer> tiers) {
        return who.mapToDouble(id -> SquadRules.power(tiers.get(id))).sum();
    }

    /** What captains who won bring: money for their town, and food and captives shared by how strong each of them came. */
    private static void spoils(MinecraftServer server, List<Party> ours, Map<UUID, Double> share, double all, List<Captured.Lying> lying) {
        int money = Captured.loot(server, ours.getFirst().town(), lying), food = LootRules.food(lying.size());
        List<Captured.Lying> left = new ArrayList<>(lying.stream().filter(l -> !l.dead()).toList());
        Collections.shuffle(left, new Random(server.overworld().getRandom().nextLong()));
        int from = 0, of = left.size();
        double sum = 0;
        for (Party p : ours) {
            sum += all <= 0 ? 0 : share.get(p.id()) / all;
            int to = Math.min(of, (int) Math.round(of * sum)), eats = all <= 0 ? 0 : (int) (food * share.get(p.id()) / all);
            int took = Captured.unseen(server, p.id(), left.subList(from, Math.max(from, to)));
            from = Math.max(from, to);
            Armies.feed(server, p.id(), eats);
            ServerPlayer owner = player(server, p);
            if (owner != null) Notify.event(owner, "town", "civ.heroes.captain_spoils", Money.text(p == ours.getFirst() ? money : 0), eats, took);
        }
    }

    /** What a party's troops learn from so many foes nobody saw them meet, shared as at home ({@link Garrisons}). {@code share} is their part of it, 0 to 1. */
    public static void lesson(MinecraftServer server, Party p, int foes, double share) {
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
            Heroes.fought(server, h.id(), HeroRules.DAY / 4);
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
        return tag == null ? Optional.empty() : Armies.standIn(level, p.id(), tag).map(c -> {
            c.standFor(h.id(), h.owner());
            return c;
        });
    }

    /** A captain learns to scout by the way they walk at the head of a party. */
    public static void walked(MinecraftServer server, Party p, double blocks) {
        if (blocks <= 0) return;
        Hero h = of(server, p).orElse(null);
        if (h == null) return;
        double all = WALKED.get().merge(h.id(), blocks, Double::sum);
        if (all < 100) return;
        WALKED.get().remove(h.id());
        Heroes.learn(server, h.id(), Skill.SCOUTING, HeroRules.walked(all));
    }

    private static final ServerScoped<Map<UUID, Double>> WALKED = ServerScoped.of(HashMap::new); // memory-only: under 100 blocks that aren't counted yet

    @Nullable
    private static ServerLevel level(MinecraftServer server, Party p) {
        ResourceLocation dim = ResourceLocation.tryParse(p.dim());
        return dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Settles a fight between a captain and an army now. */
    public static void forTestsFight(MinecraftServer server, UUID hero, RivalArmies.Army a, double luck) {
        party(server, hero).ifPresent(p -> fight(server, List.of(p), List.of(a), true, luck));
    }
}

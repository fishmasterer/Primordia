package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.RaiseBill;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.hero.HeroDesk;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackCommands;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.PartyActionPayload;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/** What a player decides on the Party screen: it shows them their party and the garrison beside it, and does what they settled on. */
public final class PartyOrders {
    private PartyOrders() {}

    /** The most of a player's companions the screen shows. */
    private static final int HEROES = 8;

    public static void act(ServerPlayer p, PartyActionPayload m) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        switch (m.action()) {
            case ASK -> {
                Ransoms.leave(p);
                if (t.isEmpty() || !HeldCities.ask(p, t.get())) open(p);
                return;
            }
            case DONE -> {
                if (!m.captain().equals(PartyActionPayload.GARRISON)) {
                    t.ifPresent(town -> settle(p, town, m.captain(), m.steps()));
                    return; // the screen is closed, and the captain may be none any more
                }
                t.ifPresent(town -> settle(p, town, m.steps()));
            }
            case CALL_UP -> {
                if (t.isPresent() && dev.primordia.neoforge.civ.Roles.check(p, t.get(), TownRoles.Act.WAR_BANNER)) Garrisons.call(p, t.get(), null);
            }
            case LEADER -> t.ifPresent(town -> nextLeader(p, town));
            case WAGES_MORE, WAGES_LESS -> t.ifPresent(town -> HeldCities.here(p, town).ifPresent(c -> {
                if (dev.primordia.neoforge.civ.Roles.check(p, town, TownRoles.Act.FUND))
                    HeldCities.limit(p.server, c, town.id(), HeldRules.stepped(HeldCities.limit(p.server, c, town.id()), m.action() == PartyActionPayload.Action.WAGES_MORE));
            }));
            case MARCH -> Armies.order(p, Party.State.MARCH);
            case CAMP -> Armies.order(p, Party.State.CAMP);
            case HOME -> Armies.order(p, Party.State.HOME);
        }
        t.ifPresent(town -> Net.send(p, view(p, town, false)));
    }

    /** Shows a player the screen with a city on the other side, which buys captives ({@link Ransoms}). */
    static void openRansom(ServerPlayer p, Town t) {
        Net.send(p, view(p, t, true));
    }

    /** Shows a player their party, if they have a town that pays one. */
    public static void open(ServerPlayer p) {
        RivalCities.townOf(p.server, p.getUUID()).ifPresentOrElse(t -> Net.send(p, view(p, t, true)), () -> Notify.bar(p, Notify.Tone.NOTE, "civ.party.no_town"));
    }

    /** Whether a party is in a battle its leader may have left: nobody comes to it or goes from it. */
    private static boolean fights(@javax.annotation.Nullable Party party) {
        return party != null && dev.primordia.neoforge.civ.field.Fields.fights(party.id());
    }

    /**
     * Does everything a player changed, or nothing: moving to and from the garrison, dismissing, and raising for the town's money.
     * Says what stops it.
     */
    public static boolean settle(ServerPlayer p, Town t, List<PartyDraft.Step> steps) {
        MinecraftServer server = p.server;
        if (steps.isEmpty()) return true;
        if (dev.primordia.neoforge.civ.field.Fields.phase(p).isPresent() || dev.primordia.neoforge.civ.field.Meetings.fightsHere(p.getUUID()) || fights(Armies.of(p).orElse(null))) return no(p, "fighting");
        Roster mine = Armies.of(p).map(Party::roster).orElse(Roster.NONE);
        Captives held = Armies.of(p).map(Party::captives).orElse(Captives.NONE);
        Optional<RivalCity> buyer = Ransoms.buyer(p);
        RivalCity post = buyer.isPresent() ? null : post(p, t).orElse(null);
        // With a city on the other side there is only what is sold to it.
        Roster town = buyer.isPresent() ? Roster.NONE : post != null ? HeldCities.roster(server, post, t.id()) : Garrisons.of(server, t.id()).roster();
        Captives jail = buyer.isPresent() || post != null ? Captives.NONE : Garrisons.of(server, t.id()).jail();
        boolean beaten = post != null && HeldCities.beaten(server, post.id(), t.id());
        if (steps.stream().anyMatch(s -> s.what() == PartyDraft.What.CAPTURE) && !beaten) return no(p, "gone");
        if (buyer.isPresent()) {
            if (steps.stream().anyMatch(s -> s.what() == PartyDraft.What.MOVE || !s.mine() && s.what() != PartyDraft.What.HAND_OVER)) return no(p, "gone");
            if (Armies.with(p).isEmpty()) return no(p, "gone");
        } else if (post != null) {
            if (steps.stream().anyMatch(s -> s.what() == PartyDraft.What.HAND_OVER || !s.mine() && s.what() == PartyDraft.What.RAISE)) return no(p, "gone");
            if (steps.stream().anyMatch(s -> !s.mine() || s.what() == PartyDraft.What.MOVE) && !dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.WAR_BANNER)) return false;
        } else if (steps.stream().anyMatch(s -> !s.mine() || s.what() == PartyDraft.What.MOVE || s.what() == PartyDraft.What.HAND_OVER)) {
            Optional<String> apart = Armies.apart(p, t);
            if (apart.isPresent()) return no(p, "apart." + apart.get());
            if (!dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.WAR_BANNER) || Garrisons.busy(p, t.id())) return false;
        }
        if (steps.stream().anyMatch(s -> s.what() == PartyDraft.What.ARM) && (buyer.isPresent() || post == null && Armies.apart(p, t).isPresent() && !camps(p))) return no(p, "arm_where");
        PartyDraft draft = work(p, t, PartyDraft.of(mine, town, held, jail), steps, (d, s) -> {
            if (s.what() == PartyDraft.What.ARM && weapon(p, s.to()).filter(w -> SquadRules.teaches(w) == s.n()).isEmpty()) return "arm_gone";
            int theirs = d.theirs(town, s.species(), s.kind());
            // The beaten are made captives or let go, but don't march with those who beat them: only what the party left there comes back.
            if (beaten && !s.mine() && s.what() == PartyDraft.What.MOVE && d.stack(false, s.species(), s.kind()).map(Squad::size).orElse(0) - s.n() < theirs) return "beaten";
            return s.what() == PartyDraft.What.CAPTURE && s.n() > theirs ? "beaten" : "";
        }, d -> {
            if (d.other().size() > Math.max(town.size(), post != null ? HeldCities.most(post) : Garrisons.most(server, t.id()))) return "garrison_full";
            if (buyer.isEmpty() && post == null && d.party().size() > mine.size() && Garrisons.of(server, t.id()).hungry() >= RosterRules.STAYS_AFTER) return "garrison_hungry";
            if (buyer.isEmpty() && post == null && d.other().size() > town.size() && HeldTowns.is(server, t.id())) return "garrison_full"; // troops come out of a held town, none go in
            if (buyer.isEmpty() && post == null && d.jail().size() > Math.max(jail.size(), Garrisons.jail(server, t.id()))) return "jail_full";
            if (buyer.isPresent() && Ransoms.price(p, d.jail()) > Markets.purse(server, buyer.get())) return "city_poor";
            return guards(d, held);
        }).orElse(null);
        if (draft == null) return false;
        Roster party = draft.party(), garrison = draft.other();
        Captives kept = draft.held(), jailed = draft.jail();
        Set<UUID> given = new HashSet<>();
        for (PartyDraft.Step s : draft.steps()) if (s.what() == PartyDraft.What.ARM) given.add(UUID.fromString(s.to()));
        if (!given.isEmpty()) Weapons.spent(p, given);
        if (!garrison.equals(town) && post != null) {
            HeldCities.put(server, post.id(), t.id(), garrison);
            // Whoever is left there is paid for: the limit is never below what the player has just settled on.
            int wages = HeldCities.wages(garrison.stacks());
            if (wages > HeldCities.limit(server, post, t.id())) HeldCities.limit(server, post, t.id(), HeldRules.covering(wages));
        } else if (!garrison.equals(town)) Garrisons.change(server, t.id(), r -> RosterRules.beds(garrison, Garrisons.day(server, t.id()), new java.util.Random(server.overworld().getRandom().nextLong())));
        if (!kept.equals(held) || !party.equals(mine)) Armies.put(p, t, party, kept, buyer.isEmpty() && Armies.apart(p, t).isEmpty());
        if (buyer.isPresent()) Ransoms.pay(p, t, buyer.get(), jailed);
        else if (post == null && !jailed.equals(jail)) Garrisons.jail(server, t.id(), j -> jailed);
        return true;
    }

    /** Whether a player stands in their own party's camp. */
    private static boolean camps(ServerPlayer p) {
        return Armies.with(p).filter(x -> x.state() == Party.State.CAMP).isPresent();
    }

    /** A weapon of the player's that nobody wears. */
    private static Optional<Weapon> weapon(ServerPlayer p, String id) {
        try {
            return Weapons.forSale(p, Set.of(UUID.fromString(id))).map(List::getFirst);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** What stops the player's own party from keeping the captives it would have: nobody there, or too few of them. "" if nothing does. */
    private static String guards(PartyDraft d, Captives before) {
        if (d.party().isEmpty() && !d.held().isEmpty()) return "unguarded";
        return d.held().size() > Math.max(before.size(), CaptiveRules.party(d.party().size())) ? "too_few_guards" : "";
    }

    /** The draft with every step done and paid for, or empty after saying what stops it. */
    private static Optional<PartyDraft> work(ServerPlayer p, Town t, PartyDraft draft, List<PartyDraft.Step> steps, BiFunction<PartyDraft, PartyDraft.Step, String> each, Function<PartyDraft, String> stop) {
        MinecraftServer server = p.server;
        long day = Garrisons.day(server, t.id());
        RaiseBill bill = RaiseBill.of(dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), TownRoles.Act.FUND) ? Money.fund(server, t.id()) : 0, Minerals.count(p));
        int raised = 0;
        for (PartyDraft.Step s : steps) {
            if (s.what() == PartyDraft.What.RAISE) {
                Squad from = draft.stack(s.mine(), s.species(), s.kind()).orElse(null);
                Troop to = Troop.byId(s.to()).orElse(null);
                int n = draft.raises(s);
                if (from == null || to == null || n == 0) continue;
                List<String> stops = Garrisons.stops(p, t.id(), from, to);
                if (!stops.isEmpty()) return none(p, "needs_" + stops.getFirst());
                Optional<RaiseBill> more = bill.with(to, Garrisons.price(server, t.id(), from, to), n);
                if (more.isEmpty()) return dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.FUND) ? none(p, "poor") : Optional.empty();
                bill = more.get();
                raised += n;
            }
            String wrong = each.apply(draft, s);
            if (!wrong.isEmpty()) return none(p, wrong);
            draft = draft.with(s, day);
        }
        String no = stop.apply(draft);
        if (!no.isEmpty()) return none(p, no);
        if (bill.cost() > 0 && !Money.charge(server, t.id(), bill.cost(), MoneyRules.WAGES)) return none(p, "poor");
        Minerals.take(p, bill.gear());
        if (raised > 0) {
            Notify.bar(p, Notify.Tone.NEWS, "civ.party.raised", raised);
            Learning.teach(p, Skill.LEADING, raised * (double) SkillRules.UPGRADED, false);
        }
        return Optional.of(draft);
    }

    private static Optional<PartyDraft> none(ServerPlayer p, String why) {
        no(p, why);
        return Optional.empty();
    }

    // ---- a captain's party on the other side ------------------------------------------------------------------------

    /** Whether a captain's party is near enough to a player to change troops with. */
    public static boolean beside(ServerPlayer p, Party x) {
        return x.dim().equals(p.level().dimension().location().toString()) && dev.primordia.core.civ.war.PartyRules.with(x, p.getX(), p.getZ());
    }

    /** Shows a player their party beside that of a hero who leads one near them, or could: an empty one, until they give them troops. */
    public static void openCaptain(ServerPlayer p, UUID hero) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Hero h = t == null ? null : captain(p, hero).orElse(null);
        if (h != null) Net.send(p, view(p, t, h));
    }

    /** One of a player's heroes who could change troops with them now. Says why not. */
    private static Optional<Hero> captain(ServerPlayer p, UUID hero) {
        Hero h = Heroes.get(p.server, hero).filter(x -> x.owner().equals(p.getUUID())).orElse(null);
        if (h == null) return Optional.empty();
        String stop = Captains.stopTroops(p, h);
        if (stop.isEmpty()) return Optional.of(h);
        Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.duty.stop." + stop);
        return Optional.empty();
    }

    /** The same as with the garrison, between a player and a captain: food goes with the troops, by how many eat. */
    public static boolean settle(ServerPlayer p, Town t, UUID hero, List<PartyDraft.Step> steps) {
        MinecraftServer server = p.server;
        Hero h = steps.isEmpty() ? null : captain(p, hero).orElse(null);
        if (h == null) return steps.isEmpty();
        Party own = Armies.of(p).orElse(null), other = Captains.party(server, hero).orElse(null);
        if (fights(own) || fights(other)) return no(p, "fighting");
        if (own != null && !beside(p, own)) return no(p, "apart.army_not_home");
        Roster mine = own == null ? Roster.NONE : own.roster(), theirs = other == null ? Roster.NONE : other.roster();
        // Captives stay with whoever has them.
        Captives held = own == null ? Captives.NONE : own.captives(), taken = other == null ? Captives.NONE : other.captives();
        PartyDraft draft = work(p, t, PartyDraft.road(mine, theirs, held), steps, (d, s) -> s.what().captives() || s.what() == PartyDraft.What.CAPTURE || s.what() == PartyDraft.What.ARM ? "gone" : "", d -> {
            if (d.other().size() > Math.max(theirs.size(), Captains.most(server, t.id(), h))) return "captain_full";
            return d.other().isEmpty() && !taken.isEmpty() ? "unguarded" : guards(d, held);
        }).orElse(null);
        if (draft == null) return false;
        int food = (own == null ? 0 : own.food()) + (other == null ? 0 : other.food()), theirsEat = draft.other().size() + taken.size(), eat = draft.party().size() + held.size() + theirsEat;
        int share = eat == 0 ? 0 : (int) ((long) food * theirsEat / eat);
        if (other == null && !draft.other().isEmpty() && !Captains.lead(p, hero, draft.other(), share)) return false;
        if (own != null) Armies.set(server, own, draft.party(), food - share);
        else if (!draft.party().isEmpty()) {
            Armies.put(p, t, draft.party(), held, false);
            Armies.of(p).ifPresent(x -> Armies.set(server, x, x.roster(), food - share));
        }
        if (other != null) {
            Armies.set(server, other, draft.other(), share);
            Heroes.setOut(server, hero, draft.other().size());
            if (draft.other().isEmpty()) Captains.disband(p, h);
        }
        return true;
    }

    private static PartyPayload view(ServerPlayer p, Town t, Hero h) {
        MinecraftServer server = p.server;
        PartyPayload v = view(p, t, true);
        Roster theirs = Captains.party(server, h.id()).map(Party::roster).orElse(Roster.NONE);
        List<PartyPayload.Up> ups = new ArrayList<>();
        Map<UUID, Genome> bodies = new LinkedHashMap<>();
        ups(p, t, List.of(v.party(), theirs), ups, bodies);
        PartyPayload.Numbers n = v.numbers();
        var now = new PartyPayload.Numbers(n.most(), Captains.most(server, t.id(), h), n.day(), n.food(), n.hungry(), n.spirit(), 0, 0, n.citizens(), n.fund(), 0, n.colour(), n.marshal(), n.barracks(), n.heroTroops(), n.heroMorale(), 0, 0, n.cheaper(), 0, n.fare(), n.before(), n.others());
        List<PartyPayload.Hero> lead = v.heroes().stream().filter(x -> x.id().equals(h.id())).toList(), rest = v.heroes().stream().filter(x -> !x.id().equals(h.id())).toList();
        return new PartyPayload(true, t.name(), "", v.party(), theirs, v.state(), now, true, v.spends(), ups, List.copyOf(bodies.values()), rest, lead, v.held(), Captives.NONE, "", PartyPayload.Post.NONE, h.id(), Optional.empty());
    }

    /** The city a player stands in whose garrison they can order about: one that their town holds, away from their own Hall. */
    private static Optional<RivalCity> post(ServerPlayer p, Town t) {
        return Armies.apart(p, t).isEmpty() ? Optional.empty() : HeldCities.here(p, t);
    }

    private static boolean no(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "civ.party." + why);
        return false;
    }

    /** The next befriended creature in the town who can lead the garrison does, and after the last of them nobody. */
    private static void nextLeader(ServerPlayer p, Town t) {
        List<UUID> can = leaders(p.server, t);
        int at = Garrisons.leader(p.server, t.id()).map(can::indexOf).orElse(-1);
        if (can.isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.no_leader");
        else TribeRoles.setLeader(p, t.id(), Garrisons.group(t.id()), at + 1 < can.size() ? can.get(at + 1) : null);
    }

    private static List<UUID> leaders(MinecraftServer server, Town t) {
        return TribeSavedData.get(server).get(t.id()).map(tribe -> tribe.members().stream().filter(m -> !m.kin()).map(m -> m.id())
                .filter(id -> dev.primordia.neoforge.civ.Crews.mayLead(server, tribe, Roles.GUARD, id)).toList()).orElse(List.of());
    }

    /** What the Party screen shows {@code p}. */
    public static PartyPayload view(ServerPlayer p, Town t, boolean open) {
        MinecraftServer server = p.server;
        Garrisons.Garrison g = Garrisons.of(server, t.id());
        Optional<Party> party = Armies.of(p);
        Roster mine = party.map(Party::roster).orElse(Roster.NONE);
        Optional<RivalCity> buyer = Ransoms.buyer(p);
        RivalCity post = buyer.isPresent() ? null : post(p, t).orElse(null);
        String apart = buyer.isPresent() ? "ransom" : post != null ? "" : Armies.apart(p, t).orElse("");
        Captives held = party.map(Party::captives).orElse(Captives.NONE), jail = apart.isEmpty() && post == null ? g.jail() : Captives.NONE;
        Roster other = post != null ? HeldCities.roster(server, post, t.id()) : apart.isEmpty() ? g.roster() : Roster.NONE;
        Map<UUID, Genome> bodies = new LinkedHashMap<>();
        List<PartyPayload.Up> ups = new ArrayList<>();
        ups(p, t, List.of(mine, other), ups, bodies);
        for (Captives c : List.of(held, jail)) for (Squad s : c.all().stacks()) Garrisons.look(server, s).ifPresent(b -> bodies.putIfAbsent(s.species(), b));
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        List<PartyPayload.Hero> heroes = new ArrayList<>(), leaders = new ArrayList<>();
        dev.primordia.neoforge.form.Forms.get(p).genome().ifPresent(b -> heroes.add(new PartyPayload.Hero(p.getUUID(), p.getGameProfile().getName(), b, 0)));
        Set<CreatureEntity> with = new LinkedHashSet<>(PackCommands.members(p));
        with.addAll(dev.primordia.neoforge.tribe.Party.of(p));
        heroes.addAll(HeroDesk.cards(p));
        with.stream().filter(c -> Heroes.of(c).isEmpty()).limit(Math.max(0, HEROES - heroes.size())).forEach(c -> hero(c).ifPresent(heroes::add));
        if (post == null) Garrisons.leader(server, t.id()).flatMap(id -> Tribes.level(server, t.id()).map(l -> l.getEntity(id))).filter(CreatureEntity.class::isInstance)
                .flatMap(c -> hero((CreatureEntity) c)).ifPresent(leaders::add);
        var n = new PartyPayload.Numbers(Armies.most(p, t.id()), post != null ? HeldCities.most(post) : Garrisons.most(server, t.id()), Garrisons.day(server, t.id()), party.map(x -> PartyGoods.food(server, x)).orElse(0),
                party.map(Party::hungry).orElse(0), party.map(x -> (int) Math.round(x.spirit())).orElse(0), g.hungry(), tribe == null ? 0 : tribe.food(), tribe == null ? 0 : tribe.population(),
                Money.fund(server, t.id()), tribe == null || !apart.isEmpty() || post != null ? 0 : Garrisons.callable(server, tribe), Garrisons.colour(server, t), Armies.marshal(server, t.id()), Garrisons.level(server, t.id()),
                Armies.most(p, t.id()) - Armies.most(server, t.id()), party.map(x -> (int) PartySkills.gift(server, x, Boon.MORALE)).orElse(0), post != null ? 0 : Garrisons.jail(server, t.id()), buyer.map(c -> Markets.purse(server, c)).orElse(0),
                party.map(x -> (int) Math.round(100 * PartySkills.gift(server, x, Boon.WAGES))).orElse(0), Ransoms.more(p), party.map(x -> PartyGoods.fare(server, x).size()).orElse(0),
                party.map(x -> Armies.before(server, x)).orElse(0), Armies.out(server, t.id()) - party.map(x -> x.roster().size()).orElse(0));
        return new PartyPayload(open, t.name(), apart, mine, other, party.map(x -> x.state().name()).orElse(""), n,
                dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), TownRoles.Act.WAR_BANNER), dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), TownRoles.Act.FUND),
                ups, List.copyOf(bodies.values()), heroes, leaders, held, jail, buyer.map(RivalCity::name).orElse(""),
                post == null ? PartyPayload.Post.NONE : new PartyPayload.Post(post.name(), HeldCities.beaten(server, post.id(), t.id()), HeldCities.limit(server, post, t.id()), HeldRules.needs(post.citizens())), PartyActionPayload.GARRISON,
                apart.isEmpty() && post == null ? Optional.of(Muster.yard(server, t)).filter(y -> t.hall().dim().equals(p.level().dimension().location().toString())) : Optional.empty());
    }

    /** The bodies in these rosters, and every step up from a troop that is in them. */
    private static void ups(ServerPlayer p, Town t, List<Roster> of, List<PartyPayload.Up> ups, Map<UUID, Genome> bodies) {
        MinecraftServer server = p.server;
        Set<List<Object>> seen = new HashSet<>();
        for (Roster r : of) for (Squad s : r.stacks()) {
            Garrisons.look(server, s).ifPresent(b -> bodies.put(s.species(), b));
            Set<Troop> line = new LinkedHashSet<>();
            s.troop().ifPresent(x -> line(x, line));
            for (Troop from : line) for (Troop to : from.next()) if (seen.add(List.of(s.species(), from, to))) {
                List<String> stops = new ArrayList<>(Garrisons.stops(p, t.id(), s, to));
                stops.remove("learn");
                ups.add(new PartyPayload.Up(s.species(), from.id(), to.id(), Garrisons.price(server, t.id(), s, to), stops));
            }
        }
    }

    private static void line(Troop from, Set<Troop> out) {
        if (out.add(from)) from.next().forEach(n -> line(n, out));
    }

    private static Optional<PartyPayload.Hero> hero(CreatureEntity c) {
        return c.genome().map(b -> new PartyPayload.Hero(c.getUUID(), c.getName().getString(), b, NestRoles.pips(Roles.GUARD, TribeRoles.skills(c).getOrDefault(Roles.GUARD, 0.0))));
    }
}

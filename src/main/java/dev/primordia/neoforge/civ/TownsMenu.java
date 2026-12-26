package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.PlayerTrade;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.Bars;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityWays;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.war.PactRules;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.CityRequests;
import dev.primordia.neoforge.civ.rival.Governors;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.war.PlayerSieges;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.civ.war.WarPacts;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenTownsPayload;
import dev.primordia.neoforge.network.OpenTownsPayload.Action;
import dev.primordia.neoforge.network.OpenTownsPayload.Entry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The "Other towns" menu (0.26 playtest: "this menu should be more interactive, like about the inviting feast thing
 * too"). One screen for every rival city and player town yours has met, opened from the Town Hall's Towns button,
 * {@code /town towns}, a rival city's Hall or another team's Hall. It replaces the readout list and the "[Invite ...]"
 * chat button: what can be done about a city or town is a button on its card, and a button that can't be used now is
 * sent disabled with the reason.
 */
public final class TownsMenu {
    private TownsMenu() {}

    /** Button ids, as {@link #act} takes them. */
    public static final String INVITE = "invite", UNINVITE = "uninvite", FOCUS = "focus", MODE = "mode", ACTS = "acts", UNITE = "unite",
            WAYS = "ways", WAYS_BACK = "ways_back", KEEP = "keep_look",
            TRADE = "trade", ALLY = "ally", UNALLY = "unally", DENOUNCE = "denounce", WITHDRAW = "withdraw",
            WAR = "war", WAR_CITY = "war_city", SIEGE = "siege", PEACE = "peace",
            PACT = "pact", PACT_YES = "pact_yes", PACT_NO = "pact_no", GIVE = "give", TAKE = "take", CALL = "call", JOIN = "join", STAY_OUT = "stay_out";

    public static void open(ServerPlayer p) {
        open(p, "");
    }

    /** Opens the menu with {@code focus} (a city's or town's id) selected. */
    public static void open(ServerPlayer p, String focus) {
        open(p, focus, false);
    }

    /** {@link #open(ServerPlayer, String)}; with {@code choosing}, the focused city's buttons are the ways it could be given. */
    public static void open(ServerPlayer p, String focus, boolean choosing) {
        open(p, focus, choosing ? WAYS : "");
    }

    /** With a {@code choice} ({@link #WAYS}, {@link #PACT} or {@link #GIVE}), the focused city's buttons are what that button offers. */
    private static void open(ServerPlayer p, String focus, String choosing) {
        Optional<OpenTownsPayload> v = view(p, focus, choosing);
        if (v.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return; }
        Net.send(p, v.get());
    }

    /** What the menu shows this player, or empty without a town. */
    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus) {
        return view(p, focus, false);
    }

    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus, boolean choosing) {
        return view(p, focus, choosing ? WAYS : "");
    }

    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus, String choosing) {
        MinecraftServer server = p.server;
        Optional<Town> mine = RivalCities.townOf(server, p.getUUID());
        if (mine.isEmpty()) return Optional.empty();
        Town t = mine.get();
        boolean leads = Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD);
        TownDiplomacy.Mode mode = Diplomacy.mode(server, t.id());
        Optional<TownDiplomacy.Mode> pending = Diplomacy.Data.get(server).pending(t.id());

        List<Action> header = new ArrayList<>();
        if (leads) {
            TownDiplomacy.Mode other = mode == TownDiplomacy.Mode.PEACEFUL ? TownDiplomacy.Mode.OPEN : TownDiplomacy.Mode.PEACEFUL;
            Optional<String> no = Diplomacy.modeRefusal(server, t.id(), other);
            header.add(new Action(MODE + ":" + other.name().toLowerCase(), "Set the town " + other.displayName, no.orElse(other == TownDiplomacy.Mode.OPEN
                    ? (TownWars.switchOn() ? "Open towns may war with other Open towns." : "Wars between towns are off on this server, so this changes nothing for now.") + " It takes " + TownDiplomacy.MODE_DELAY_DAYS + " online days."
                    : "Peaceful towns cannot be warred on and cannot war. It takes " + TownDiplomacy.MODE_DELAY_DAYS + " online days."), no.isEmpty()));
        }

        if (dev.primordia.neoforge.civ.act.GrandActs.enabled())
            header.add(new Action(ACTS + ":list", "Grand acts", "What your town can call on a rival city, or on itself, at any time. Shown in your chat.", true));

        if (Union.offered(server, t)) {
            boolean lead = t.leader().equals(p.getUUID());
            header.add(new Action(UNITE + ":" + (Union.asked(p) ? "yes" : "offer"), Notify.text(Union.asked(p) ? "civ.union.button_sure" : "civ.union.button").getString(),
                    Notify.text(lead ? "civ.union.button_tip" : "civ.union.no.not_leader").getString(), lead));
        }

        List<Entry> entries = new ArrayList<>();
        List<UUID> guests = Influence.guests(server, t.id());
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        List<String> guestNames = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty()) continue;
            CityStanding s = data.standing(id, t.id(), online);
            if (!s.met() && !s.holds()) continue; // a city that joined unmet is still yours to run
            if (guests.contains(id)) guestNames.add(c.get().name());
            entries.add(city(p, t, c.get(), s, online, guests.contains(id), id.toString().equals(focus) ? choosing : ""));
        }
        Set<UUID> met = new LinkedHashSet<>(data.metTowns(t.id()));
        for (Town o : TownSavedData.get(server).all()) if (Diplomacy.met(server, t.id(), o.id())) met.add(o.id());
        met.remove(t.id());
        for (UUID id : met) TownSavedData.get(server).get(id).ifPresent(o -> entries.add(town(p, t, o, leads)));

        String guestLine = guestNames.isEmpty() ? "No guests of honour for your next festival yet (up to " + InfluenceRules.MAX_GUESTS + ")."
                : "Guests of honour at your next festival: " + String.join(", ", guestNames) + ".";
        return Optional.of(new OpenTownsPayload(t.name(), mode.displayName, pending.map(m -> m.displayName).orElse(""), header, entries,
                focus == null ? "" : focus, guestLine));
    }

    private static Entry city(ServerPlayer p, Town t, RivalCity c, CityStanding s, long online, boolean guest, String choosing) {
        MinecraftServer server = p.server;
        int relation = RivalCities.relation(server, c, t);
        boolean blocked = RivalCities.heldByAnother(server, c.id(), t.id());
        int cap = AtlasView.loyaltyCap(relation, blocked).value();
        List<String> feeling = RivalCities.feeling(server, c, t), progress = AtlasView.progress(s, relation, blocked);
        boolean open = TradeRoutes.isOpen(server, c.id(), t.id());
        boolean free = t.style() == TownStyle.MERCANTILE;
        String held = s.held().map(h -> "Yours (" + h.kind().displayName.toLowerCase() + ")").orElse("");
        String kind = s.held().map(h -> h.kind().name().toLowerCase()).orElse("");
        List<String> lines = new ArrayList<>();
        lines.add(c.trait().description);
        List<String> wants = new ArrayList<>();
        for (String w : c.wants()) wants.add(RivalCityWorld.itemName(w));
        lines.add((wants.isEmpty() ? "" : "Wants " + String.join(", ", wants) + ". ") + "Sells " + RivalCityWorld.itemName(c.speciality()) + ".");
        lines.add(open ? "Trade route: " + TradeRoute.describe(TradeRoutes.grade(server, c.id(), t), TradeRoutes.doneToday(server, c.id(), t.id())) + "."
                : "No trade route yet.");
        if (s.holds()) {
            lines.add("Its ways: " + c.trait().displayName + ". It " + CityWays.gives(c.trait()) + "."
                    + (c.founded() != c.trait() ? " Its streets still stand as its " + c.founded().displayName + " founders built them." : ""));
            lines.add(Governors.line(s, online) + ".");
            CityRequests.line(server, c, t).ifPresent(lines::add);
            int ruins = dev.primordia.neoforge.civ.rival.CityLooks.ruins(server, c.id()).size();
            if (ruins > 0) lines.add("In ruins: " + ruins + (ruins == 1 ? " building" : " buildings") + ". Its people rebuild one a day, and it pays less until they are done.");
        } else if (guest) lines.add("A guest of honour at your next festival.");
        if (!open && !s.holds()) lines.add("Its market keeper opens trade routes" + (relation < c.trait().routeOpensAt()
                ? ", " + AtlasView.opensWhen(c.trait().routeOpensAt()) + "." : ": talk to it in " + c.name() + "."));
        boolean besieged = dev.primordia.neoforge.civ.war.Sieges.on(server, c.id()).isPresent();
        if (besieged) lines.add("Under siege: no invitations or talks until it ends.");
        lines.add("Your Atlas shows its place, its routes and how to win it.");

        List<Action> acts = new ArrayList<>();
        Optional<Town> holder = RivalCities.holder(server, c.id()).filter(h -> !h.equals(t.id())).flatMap(TownSavedData.get(server)::get);
        if (holder.isPresent()) {
            String name = holder.get().name();
            boolean home = TownWars.home(server, c, holder.get());
            lines.add(0, home ? "One of " + name + "'s home cities: it can't be taken." : "Held by " + name + ".");
            if (TownWars.cityWar(server, c.id(), t.id()).isPresent())
                lines.add(1, besieged ? "You besiege it: be there at dusk." : "You are at war for it: plant a War Banner by day within 64 blocks of its gate, from the day after you declared.");
            else if (TownWars.switchOn() && !home && Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD)) {
                Optional<String> no = TownWars.refusal(server, t, holder.get());
                acts.add(new Action(WAR_CITY, "Declare war for " + c.name(), no.orElse("War on " + name + " for this city alone. " + STAKES), no.isEmpty()));
            }
        }
        if (choosing.startsWith(PACT) || choosing.equals(GIVE)) {
            allyChoices(p, t, c, choosing, acts);
            return new Entry(c.id().toString(), true, c.name(), c.size().displayName + " · " + c.trait().displayName, held, relation,
                    s.holds() ? s.loyalty() : -1, kind, s.bars(), cap, feeling, progress, lines, acts);
        }
        if (choosing.equals(WAYS) && s.holds()) {
            // The chooser: one button for each way of life the city could take, and one to leave it be.
            long rested = Governors.waysRested(s, online);
            for (RivalTrait to : CityWays.CHOICES) {
                if (to == c.trait()) continue;
                Optional<CityWays.Refusal> no = Governors.waysRefusal(server, p.getUUID(), t, c, to);
                acts.add(new Action(WAYS + ":" + to.name().toLowerCase(), to.displayName + (CityWays.first(rested) ? " (free)" : " (" + dev.primordia.neoforge.money.Money.number(CityWays.cost(c.level())) + " [money])"),
                        no.map(r -> CityWays.words(r, c.name(), rested, c.level())).orElse("It " + CityWays.gives(to) + ". The change costs "
                                + (CityWays.first(rested) ? "nothing the first time" : CityWays.LOYALTY_DIP + " loyalty at once") + ", and its ways then stay for " + CityWays.REST_DAYS + " days."), no.isEmpty()));
            }
            acts.add(new Action(WAYS_BACK, "Leave its ways", c.name() + " stays " + c.trait().displayName + ".", true));
            return new Entry(c.id().toString(), true, c.name(), c.size().displayName + " · " + c.trait().displayName, held, relation,
                    s.holds() ? s.loyalty() : -1, kind, s.bars(), cap, feeling, progress, lines, acts);
        }
        if (!s.holds() && !besieged) {
            Optional<String> no = Influence.inviteRefusal(server, p.getUUID(), t, c);
            if (guest) acts.add(new Action(UNINVITE, "Withdraw invitation", no.orElse(c.name() + " will no longer be a guest of honour."), no.isEmpty()));
            else acts.add(new Action(INVITE, "Invite to next festival", no.orElse("Guests of honour get a festival's full value. Up to "
                    + InfluenceRules.MAX_GUESTS + "; a newer invitation replaces the oldest."), no.isEmpty()));
        }
        allyActs(p, t, c, s, lines, acts);
        if (s.holds() && Governors.governed(s, online)) {
            var f = Governors.focus(s);
            acts.add(new Action(FOCUS, "Governor: " + f.displayName, "Now it " + f.does + ". Press for the next focus.", true));
        }
        if (s.holds()) acts.add(new Action(WAYS, "Change its ways", "Choose what " + c.name() + " is for. Now it "
                + CityWays.gives(c.trait()) + ".", true));
        if (s.holds() && dev.primordia.neoforge.civ.rival.CityLooks.decides(server, c.id(), t.id())) {
            boolean keeps = dev.primordia.neoforge.civ.rival.CityLooks.keeps(server, c.id()), leader = Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD);
            acts.add(new Action(KEEP, keeps ? "Take our look" : "Keep its look", !leader ? "Only your town's leader decides how it looks."
                    : keeps ? "Its citizens rebuild it in your town's look, a building a day." : c.name() + " stops changing to your town's look. It still flies your colour.", leader));
        }
        return new Entry(c.id().toString(), true, c.name(), c.size().displayName + " · " + c.trait().displayName, !held.isEmpty() ? held
                : guest ? "Guest of honour" : open ? "Trade route" : "", relation, s.holds() ? s.loyalty() : -1, kind, s.bars(), cap, feeling, progress, lines, acts);
    }

    /** How many allies a city's card lists by name; the screen has room for about seven buttons. */
    private static final int ALLIES = 5;

    /** A city's buttons for a war with an ally: pacts for one no town holds, a gift of one that is ours. */
    private static void allyActs(ServerPlayer p, Town t, RivalCity c, CityStanding s, List<String> lines, List<Action> acts) {
        MinecraftServer server = p.server;
        boolean signs = Roles.may(server, t, p.getUUID(), TownRoles.Act.PACT);
        String who = "Only your town's " + TownRoles.who(TownRoles.Act.PACT) + " signs war pacts.";
        Optional<WarPacts.Pact> pact = WarPacts.pact(server, c.id(), t.id());
        pact.ifPresent(x -> lines.add(0, (x.won() ? "Taken with " : "War pact with ") + townName(server, x.other(t.id())) + ": " + WarPacts.terms(server, x, t.id()) + "."));
        if (WarPacts.helped(server, c.id(), t.id())) lines.add("You helped take it: it sells to you at its holder's price.");
        for (WarPacts.Pact o : WarPacts.offered(server, c.id(), t.id())) {
            if (pact.isPresent()) break;
            String from = townName(server, o.by());
            Optional<String> no = signs ? WarPacts.pactRefusal(server, c.id(), t.id(), o.by()) : Optional.of(who);
            acts.add(new Action(PACT_YES + ":" + o.by(), "Sign " + from + "'s pact", no.orElse("Once " + c.name() + " falls, " + WarPacts.terms(server, o, t.id())
                    + ". When either town plants a banner there, both are at war with it."), no.isEmpty()));
            acts.add(new Action(PACT_NO + ":" + o.by(), "Turn " + from + "'s pact down", signs ? "It costs nothing." : who, signs));
        }
        Optional<WarPacts.Pact> ours = pact.filter(x -> !x.won()).or(() -> WarPacts.waiting(server, c.id(), t.id()));
        if (ours.isPresent()) {
            boolean signed = pact.isPresent();
            acts.add(new Action(PACT_NO + ":" + ours.get().other(t.id()), signed ? "End the war pact" : "Take back our offer", !signs ? who
                    : signed ? "Until the siege starts, either town may end it." : townName(server, ours.get().to()) + " hasn't answered yet.", signs));
        } else if (pact.isEmpty() && !s.holds() && !Diplomacy.allies(server, t.id()).isEmpty() && RivalCities.holder(server, c.id()).isEmpty())
            acts.add(new Action(PACT, "War pact with an ally", signs ? "Agree who holds " + c.name() + " and who takes what, before either of you besieges it." : who, signs));
        if (s.holds() && !Diplomacy.allies(server, t.id()).isEmpty() && Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD))
            acts.add(new Action(GIVE, "Give it to an ally", "It would arrive Occupied at " + PactRules.GIFT_LOYALTY + " loyalty, and stay theirs for " + PactRules.GIFT_HOLD_DAYS + " days.", true));
    }

    /** The choosers behind {@link #PACT} (an ally, then the terms) and {@link #GIVE}. */
    private static void allyChoices(ServerPlayer p, Town t, RivalCity c, String choosing, List<Action> acts) {
        MinecraftServer server = p.server;
        acts.clear();
        List<Town> allies = Diplomacy.allies(server, t.id());
        if (choosing.equals(PACT) || choosing.equals(GIVE)) {
            for (Town a : allies.subList(0, Math.min(ALLIES, allies.size()))) {
                Optional<String> no = choosing.equals(GIVE) ? WarPacts.giftRefusal(server, c.id(), t.id(), a.id()) : WarPacts.pactRefusal(server, c.id(), t.id(), a.id());
                acts.add(new Action(choosing + ":" + a.id(), choosing.equals(GIVE) ? "Give it to " + a.name() : a.name(), no.orElse(choosing.equals(GIVE)
                        ? "Their leader takes it on your card. Press twice." : "Choose the terms."), no.isEmpty()));
            }
        } else for (Town a : allies) {
            if (!choosing.equals(PACT + ":" + a.id())) continue;
            for (boolean we : new boolean[]{true, false}) for (int share : PactRules.SHARES) {
                WarPacts.Pact terms = new WarPacts.Pact(t.id(), a.id(), c.id(), we ? t.id() : a.id(), share, false);
                acts.add(new Action(PACT + ":" + a.id() + ":" + (we ? "we" : "they") + ":" + share, (we ? "We hold it, they take " : "They hold it, we take ") + (share == 50 ? "half" : "a quarter"),
                        "Once " + c.name() + " falls, " + WarPacts.terms(server, terms, t.id()) + ": the loot, and its tribute for as long as you are allied.", true));
            }
        }
        acts.add(new Action(WAYS_BACK, "Back", "Nothing is offered.", true));
    }

    private static String townName(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(Town::name).orElse("another town");
    }

    /** What every war between towns risks, for the buttons that declare one. */
    private static final String STAKES = "Sieges start tomorrow, and one siege settles it. Beaten off, or never fought, your town pays a tenth of its money, 3,000 at most.";

    private static Entry town(ServerPlayer p, Town me, Town o, boolean leads) {
        MinecraftServer server = p.server;
        Optional<TownWars.War> war = TownWars.between(server, me.id(), o.id());
        Relation r = Diplomacy.relation(server, me.id(), o.id());
        boolean weDenounced = Diplomacy.denounced(server, me.id(), o.id()), theyDenounced = Diplomacy.denounced(server, o.id(), me.id());
        String label = TownDiplomacy.label(r.stance(), weDenounced, theyDenounced);
        boolean open = TownTrade.isOpen(server, me.id(), o.id());
        List<String> lines = new ArrayList<>();
        boolean teammates = TeamTowns.bonded(server, me.id(), o.id()) && war.isEmpty();
        lines.add(teammates ? "A teammate's town. Your towns are allied for as long as your leaders share a team."
                : "Another team's town. You stand as: " + label + ".");
        war.ifPresent(w -> lines.add((w.attacker().equals(me.id()) ? "You declared this war" : "They declared this war") + " for "
                + (w.city() == null ? "tribute: " + w.aim().description : RivalCityData.get(server).get(w.city()).map(RivalCity::name).orElse("a city")) + "."));
        if (PlayerSieges.pending(server, o.id()).filter(x -> x.attacker().equals(me.id())).isPresent())
            lines.add("Your siege is fought at the first dusk after one of them is online at midday.");
        else if (PlayerSieges.pending(server, me.id()).filter(x -> x.attacker().equals(o.id())).isPresent())
            lines.add("They besiege your town at the first dusk after one of you is online at midday. Hold the square by your Hall until dawn.");
        if (!TownWars.switchOn()) lines.add("Wars between towns are off on this server.");
        lines.add("They want " + TownTrade.wantsLine(server, o.id()) + ".");
        lines.add(open ? "Trade route open: carry crates to their Hall." : "No trade route yet.");

        List<Action> acts = new ArrayList<>();
        WarPacts.notice(server, me.id(), o.id()).ifPresent(n -> lines.add((n.by().equals(me.id()) ? "You are" : "They are") + " leaving the alliance: it ends within a day."));
        boolean fights = Roles.may(server, me, p.getUUID(), TownRoles.Act.WAR_BANNER), leader = Roles.may(server, me, p.getUUID(), TownRoles.Act.LEAD);
        String fighters = "Only your town's " + TownRoles.who(TownRoles.Act.WAR_BANNER) + " answers.";
        for (RivalCity c : WarPacts.calledTo(server, me.id(), o.id())) {
            lines.add(0, "They call you to the siege of " + c.name() + ".");
            acts.add(new Action(JOIN + ":" + c.id(), "Join the siege of " + c.name(), fights ? "You are at war with it too. " + o.name() + " holds it, and the loot is split by the fighters each town brings." : fighters, fights));
        }
        for (RivalCity c : WarPacts.outOf(server, me.id(), o.id()))
            acts.add(new Action(STAY_OUT + ":" + c.id(), "Stay out of the siege of " + c.name(), fights ? "It costs nothing between your towns, and " + c.name() + " takes back what it held against you for being their ally." : fighters, fights));
        List<RivalCity> calls = WarPacts.callable(server, me.id(), o.id());
        if (!calls.isEmpty()) acts.add(new Action(CALL, "Call to arms", fights ? "Asks them to join your siege of " + String.join(" and ", calls.stream().map(RivalCity::name).toList())
                + " before it starts. You hold the city, and the loot is split by the fighters each town brings." : "Only your town's " + TownRoles.who(TownRoles.Act.WAR_BANNER) + " calls allies.", fights));
        for (RivalCity c : WarPacts.gifts(server, o.id(), me.id()))
            acts.add(new Action(TAKE + ":" + c.id(), "Take " + c.name() + " as a gift", leader ? "It arrives Occupied at " + PactRules.GIFT_LOYALTY + " loyalty, counts toward the cities you can run, and can't be given on for "
                    + PactRules.GIFT_HOLD_DAYS + " days." : "Only your town's leader can take a city.", leader));
        if (!open) {
            Optional<PlayerTrade.Refusal> no = PlayerTrade.openRefusal(false, true, r.stance(), false);
            acts.add(new Action(TRADE, "Open trade route", no.isPresent() ? "Not while your towns are at war."
                    : "Crates you bring pay your town, and fill their Market. War closes it.", no.isEmpty()));
        }
        if (war.isPresent() && war.get().aim() == TownDiplomacy.Aim.TRIBUTE && Roles.may(server, me, p.getUUID(), TownRoles.Act.WAR_BANNER)) {
            Optional<String> no = PlayerSieges.refusal(p, me, o, !WorldClock.isNight(server));
            acts.add(new Action(SIEGE, "Lay siege", no.orElse("Your side gathers where you stand now. Hold the square by their Hall until the meter fills. Nobody dies and nothing is dropped."),
                    no.isEmpty()));
        }
        if (leads && war.isPresent()) {
            boolean waits = TownWars.offered(server, me.id(), o.id());
            boolean accept = TownWars.offered(server, o.id(), me.id()), soon = accept && !TownWars.mayEnd(server, me.id(), o.id());
            acts.add(new Action(PEACE, accept ? "Accept peace" : "Offer peace", waits ? "Your offer waits for their leader."
                    : soon ? "Not within a day of the declaration." : "Peace ends the war with nothing taken, once both leaders agree.", !waits && !soon));
        } else if (leads && !teammates) {
            if (r.stance() == Stance.ALLIED) {
                Optional<WarPacts.Notice> leaving = WarPacts.notice(server, me.id(), o.id());
                boolean ours = leaving.filter(n -> n.by().equals(me.id())).isPresent();
                acts.add(new Action(UNALLY, ours ? "Stay in the alliance" : "End alliance", ours ? "Takes your notice back."
                        : leaving.isPresent() ? "They are leaving it already." : "It takes a day's notice. The meter falls by 25 when it ends.", ours || leaving.isEmpty()));
            }
            else {
                boolean offered = Diplomacy.Data.get(server).offers.getOrDefault(o.id(), Set.of()).contains(me.id());
                boolean waiting = Diplomacy.Data.get(server).offers.getOrDefault(me.id(), Set.of()).contains(o.id());
                Optional<String> no = waiting ? Optional.of("Your offer waits for their leader.")
                        : TownDiplomacy.allianceRefusal(true, r.stance(), r.meter(), weDenounced || theyDenounced);
                acts.add(new Action(ALLY, offered ? "Accept alliance" : "Offer alliance", no.orElse(offered
                        ? "Allies may use doors on each other's land and hear of each other's raids."
                        : "Both leaders must agree, with the meter at 70 or more."), no.isEmpty()));
                if (weDenounced) acts.add(new Action(WITHDRAW, "Withdraw rivalry", "You no longer call them your rival.", true));
                else if (r.stance() != Stance.WAR) {
                    Optional<String> why = TownDiplomacy.denounceRefusal(true, false, r.stance(),
                            Diplomacy.inTruce(server, me.id(), o.id()));
                    acts.add(new Action(DENOUNCE, "Name rival", why.orElse("Tells both towns that war may come. War itself needs both towns Open and a full day as rivals."),
                            why.isEmpty()));
                }
                if (weDenounced && TownWars.switchOn()) {
                    Optional<String> why = TownWars.refusal(server, me, o);
                    acts.add(new Action(WAR, "Declare war for tribute", why.orElse("Win, and take a fifth of their goods. " + STAKES), why.isEmpty()));
                }
            }
        }
        return new Entry(o.id().toString(), false, o.name(), "Level " + o.level() + " · " + Diplomacy.mode(server, o.id()).displayName,
                r.stance() == Stance.NEUTRAL && !weDenounced && !theyDenounced ? (open ? "Trade route" : "") : label, r.meter(), -1, "", Bars.NONE, 0,
                List.of("Relation: " + dev.primordia.core.social.Reputation.band(r.meter()).displayName + " (" + (r.meter() > 0 ? "+" : "") + r.meter() + ")"), List.of(), lines, acts);
    }

    /** A button pressed: does it (every rule is checked again by the act itself) and sends the menu back. */
    public static boolean act(ServerPlayer p, String target, String action) {
        MinecraftServer server = p.server;
        Optional<Town> mine = RivalCities.townOf(server, p.getUUID());
        if (mine.isEmpty()) return false;
        boolean done;
        if (action.equals(MODE)) {
            done = switch (target) {
                case "open" -> Diplomacy.setMode(p, TownDiplomacy.Mode.OPEN);
                case "peaceful" -> Diplomacy.setMode(p, TownDiplomacy.Mode.PEACEFUL);
                default -> false;
            };
            open(p, "");
            return done;
        }
        if (action.equals(UNITE)) {
            done = Union.press(p);
            if (!done) open(p, "");
            return done;
        }
        if (action.equals(ACTS)) return dev.primordia.neoforge.civ.act.GrandActs.list(p);
        UUID id;
        try {
            id = UUID.fromString(target);
        } catch (IllegalArgumentException e) {
            return false;
        }
        Optional<RivalCity> city = RivalCityData.get(server).get(id);
        if (action.equals(WAYS)) { open(p, target, true); return city.isPresent(); }
        if (action.startsWith(WAYS + ":")) {
            RivalTrait to = null;
            for (RivalTrait x : CityWays.CHOICES) if (x.name().equalsIgnoreCase(action.substring(WAYS.length() + 1))) to = x;
            done = to != null && city.isPresent() && Governors.changeWays(p, id, to);
            open(p, target, !done && to != null); // a refused change keeps the chooser up, with its reasons
            return done;
        }
        String[] parts = action.split(":");
        if (action.equals(PACT) || action.equals(GIVE) || parts[0].equals(PACT) && parts.length == 2) { open(p, target, action); return city.isPresent(); }
        if (parts.length > 1 && List.of(PACT, PACT_YES, PACT_NO, GIVE, TAKE, JOIN, STAY_OUT).contains(parts[0])) {
            UUID other;
            int share;
            try {
                other = UUID.fromString(parts[1]);
                share = parts.length == 4 ? Integer.parseInt(parts[3]) : 0;
            } catch (IllegalArgumentException e) {
                return false;
            }
            done = switch (parts[0]) { // on a city's card the other id is the ally's; on an ally's card, the city's
                case PACT -> parts.length == 4 && WarPacts.offer(p, id, other, parts[2].equals("we"), share);
                case PACT_YES -> WarPacts.accept(p, id, other);
                case PACT_NO -> WarPacts.drop(p, id, other);
                case GIVE -> WarPacts.give(p, id, other);
                case TAKE -> WarPacts.take(p, id, other);
                case JOIN -> WarPacts.answer(p, id, other, true);
                default -> WarPacts.answer(p, id, other, false);
            };
            open(p, target, parts[0].equals(GIVE) && !done ? GIVE : ""); // the second press of a gift is on the same buttons
            return done;
        }
        boolean metCity = city.isPresent() && RivalCityData.get(server).existing(id, mine.get().id()).filter(CityStanding::met).isPresent();
        done = switch (action) {
            case INVITE -> metCity && dev.primordia.neoforge.civ.war.Sieges.on(server, id).isEmpty() && Influence.invite(p, city.get());
            case UNINVITE -> metCity && Influence.uninvite(p, id);
            case FOCUS -> metCity && Governors.cycleFocus(server, id, mine.get());
            case KEEP -> dev.primordia.neoforge.civ.rival.CityLooks.toggleKeep(p, id);
            case TRADE -> TownTrade.open(p, id);
            case ALLY -> Diplomacy.ally(p, id);
            case UNALLY -> Diplomacy.endAlliance(p, id);
            case DENOUNCE -> Diplomacy.denounce(p, id);
            case WITHDRAW -> Diplomacy.withdraw(p, id);
            case WAR -> TownWars.declareTribute(p, id);
            case WAR_CITY -> TownWars.declareForCity(p, id);
            case SIEGE -> PlayerSieges.declare(p, id);
            case PEACE -> TownWars.peace(p, id);
            case CALL -> WarPacts.call(p, id);
            default -> false;
        };
        open(p, target);
        return done;
    }
}

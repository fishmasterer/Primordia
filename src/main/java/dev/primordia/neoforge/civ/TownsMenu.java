package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.PlayerTrade;
import dev.primordia.core.civ.Town;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.war.Garrisons;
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
    public static final String INVITE = "invite", UNINVITE = "uninvite", FOCUS = "focus", MODE = "mode", ACTS = "acts", UNITE = "unite", ENDING = "ending", CONQUEST = "conquest",
            WAYS = "ways", WAYS_BACK = "ways_back", KEEP = "keep_look", SHEET = "sheet",
            TRADE = "trade", ALLY = "ally", UNALLY = "unally", DENOUNCE = "denounce", WITHDRAW = "withdraw",
            WAR = "war", WAR_CITY = "war_city", SIEGE = "siege", PEACE = "peace";

    public static void open(ServerPlayer p) {
        open(p, "");
    }

    /** Opens the menu with {@code focus} (a city's or town's id) selected. */
    public static void open(ServerPlayer p, String focus) {
        open(p, focus, false);
    }

    /** {@link #open(ServerPlayer, String)}; with {@code choosing}, the focused city's buttons are the ways it could be given. */
    public static void open(ServerPlayer p, String focus, boolean choosing) {
        Optional<OpenTownsPayload> v = view(p, focus, choosing);
        if (v.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return; }
        Net.send(p, v.get());
    }

    /** What the menu shows this player, or empty without a town. */
    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus) {
        return view(p, focus, false);
    }

    public static Optional<OpenTownsPayload> view(ServerPlayer p, String focus, boolean choosing) {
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

        if (EndingChoice.open(server, t)) header.add(new Action(ENDING + ":show", Notify.text("civ.ending.button").getString(), Notify.text("civ.ending.button_tip").getString(), true));

        if (Union.offered(server, t)) {
            boolean lead = t.leader().equals(p.getUUID());
            header.add(new Action(UNITE + ":" + (Union.asked(p) ? "yes" : "offer"), Notify.text(Union.asked(p) ? "civ.union.button_sure" : "civ.union.button").getString(),
                    Notify.text(lead ? "civ.union.button_tip" : "civ.union.no.not_leader").getString(), lead));
        }

        dev.primordia.neoforge.civ.rival.ConquestTowns.choice(p, t).ifPresent(c -> header.add(new Action(CONQUEST + ":" + c.what(), c.label().getString(), c.hint().getString(), c.enabled())));

        List<Entry> entries = new ArrayList<>();
        List<Genome> bodies = new ArrayList<>();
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
            entries.add(city(p, t, c.get(), s, online, guests.contains(id), choosing && id.toString().equals(focus), bodies));
        }
        Set<UUID> met = new LinkedHashSet<>(data.metTowns(t.id()));
        for (Town o : TownSavedData.get(server).all()) if (Diplomacy.met(server, t.id(), o.id())) met.add(o.id());
        met.remove(t.id());
        for (UUID id : met) TownSavedData.get(server).get(id).ifPresent(o -> entries.add(town(p, t, o, leads, bodies)));

        String guestLine = guestNames.isEmpty() ? "No guests of honour for your next festival yet (up to " + InfluenceRules.MAX_GUESTS + ")."
                : "Guests of honour at your next festival: " + String.join(", ", guestNames) + ".";
        return Optional.of(new OpenTownsPayload(t.name(), mode.displayName, pending.map(m -> m.displayName).orElse(""), header, entries,
                focus == null ? "" : focus, guestLine, bodies, dev.primordia.neoforge.civ.war.HeldCities.before(p, t, t.id())));
    }

    /** Which of the bodies this is, put with them if it is new; -1 for none. */
    private static int body(List<Genome> bodies, @org.jetbrains.annotations.Nullable Genome body) {
        if (body == null) return -1;
        if (!bodies.contains(body)) bodies.add(body);
        return bodies.indexOf(body);
    }

    private static Optional<Town> holderOf(MinecraftServer server, RivalCity c) { return RivalCities.holder(server, c.id()).flatMap(TownSavedData.get(server)::get); }

    private static Entry city(ServerPlayer p, Town t, RivalCity c, CityStanding s, long online, boolean guest, boolean choosing, List<Genome> bodies) {
        MinecraftServer server = p.server;
        int body = body(bodies, dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(c.species()).map(x -> x.body()).orElse(null)),
                colour = holderOf(server, c).map(h -> Garrisons.colour(server, h)).orElseGet(() -> dev.primordia.neoforge.civ.rival.Civilizations.colour(server, c));
        int relation = RivalCities.relation(server, c, t);
        boolean blocked = RivalCities.heldByAnother(server, c.id(), t.id());
        int cap = AtlasView.loyaltyCap(relation, blocked).value();
        List<String> feeling = RivalCities.feeling(server, c, t), progress = AtlasView.progress(s, relation, blocked, dev.primordia.neoforge.civ.rival.Races.others(server, c.id(), t.id()));
        boolean open = TradeRoutes.isOpen(server, c.id(), t.id());
        boolean free = t.style() == TownStyle.MERCANTILE;
        String held = s.held().map(h -> "Yours (" + h.kind().displayName.toLowerCase() + ")").orElse("");
        String kind = s.held().map(h -> h.kind().name().toLowerCase()).orElse("");
        List<String> lines = new ArrayList<>();
        lines.add(c.trait().description);
        List<String> wants = new ArrayList<>();
        for (String w : c.wants()) wants.add(RivalCityWorld.itemName(w));
        lines.add((wants.isEmpty() ? "" : "Wants " + String.join(", ", wants) + ". ") + "Sells " + RivalCityWorld.itemName(c.speciality()) + ".");
        lines.add(open ? "Trade route: " + TradeRoutes.describe(server, c, t) + "."
                : "No trade route yet.");
        if (s.holds()) {
            lines.add("Its ways: " + c.trait().displayName + ". It " + CityWays.gives(c.trait()) + "."
                    + (c.founded() != c.trait() ? " Its streets still stand as its " + c.founded().displayName + " founders built them." : ""));
            lines.add(Governors.line(s, online) + ".");
            CityRequests.line(server, c, t).ifPresent(lines::add);
            int ruins = dev.primordia.neoforge.civ.rival.CityLooks.ruins(server, c.id()).size();
            if (ruins > 0) lines.add("In ruins: " + ruins + (ruins == 1 ? " building" : " buildings") + ". Its people rebuild one a day, and it pays less until they are done.");
        } else if (guest) lines.add("A guest of honour at your next festival.");
        if (!open && !s.holds()) lines.add("Its market keeper opens trade routes" + (relation < dev.primordia.core.civ.rival.TradeRoute.OPENS
                ? ", " + AtlasView.opensWhen(dev.primordia.core.civ.rival.TradeRoute.OPENS) + "." : ": talk to it in " + c.name() + "."));
        boolean besieged = dev.primordia.neoforge.civ.war.Sieges.on(server, c.id()).isPresent();
        if (besieged) lines.add("Under siege: no invitations or talks until it ends.");
        lines.add("Your Atlas shows its place, its routes and how to win it.");

        List<Action> acts = new ArrayList<>();
        acts.add(new Action(SHEET, Notify.text("civ.sheet.button").getString(), Notify.text("civ.sheet.button.tip").getString(), true));
        Optional<Town> holder = RivalCities.holder(server, c.id()).filter(h -> !h.equals(t.id())).flatMap(TownSavedData.get(server)::get);
        if (holder.isPresent()) {
            String name = holder.get().name();
            boolean home = TownWars.home(server, c, holder.get());
            lines.add(0, home ? "One of " + name + "'s home cities: it can't be taken." : "Held by " + name + ".");
            if (TownWars.cityWar(server, c.id(), t.id()).isPresent())
                lines.add(1, besieged ? "You besiege it: be there at dusk." : "You are at war for it: plant a War Banner by day within 64 blocks of its gate, from the day after you declared.");
            else if (TownWars.switchOn() && !home && Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD)) {
                Optional<String> no = TownWars.refusal(server, t, holder.get(), c.id());
                acts.add(new Action(WAR_CITY, "Declare war for " + c.name(), no.orElse("War on " + name + " for this city alone. " + STAKES), no.isEmpty()));
            }
        }
        if (choosing && s.holds()) {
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
                    s.holds() ? s.loyalty() : -1, kind, s.bars(), cap, feeling, progress, lines, acts, body, colour);
        }
        if (!s.holds() && !besieged) {
            Optional<String> no = Influence.inviteRefusal(server, p.getUUID(), t, c);
            if (guest) acts.add(new Action(UNINVITE, "Withdraw invitation", no.orElse(c.name() + " will no longer be a guest of honour."), no.isEmpty()));
            else acts.add(new Action(INVITE, "Invite to next festival", no.orElse("Guests of honour get a festival's full value. Up to "
                    + InfluenceRules.MAX_GUESTS + "; a newer invitation replaces the oldest."), no.isEmpty()));
        }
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
                : guest ? "Guest of honour" : open ? "Trade route" : "", relation, s.holds() ? s.loyalty() : -1, kind, s.bars(), cap, feeling, progress, lines, acts, body, colour);
    }

    /** What every war between towns risks, for the buttons that declare one. */
    private static final String STAKES = "Sieges start tomorrow, and one siege settles it. Beaten off, or never fought, your town pays a tenth of its money, 3,000 at most.";

    private static Entry town(ServerPlayer p, Town me, Town o, boolean leads, List<Genome> bodies) {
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
            if (r.stance() == Stance.ALLIED) acts.add(new Action(UNALLY, "End alliance", "Ends the alliance at once. The meter falls by 25.", true));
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
                    Optional<String> why = TownWars.refusal(server, me, o, null);
                    acts.add(new Action(WAR, "Declare war for tribute", why.orElse("Win, and take a fifth of their goods. " + STAKES), why.isEmpty()));
                }
            }
        }
        return new Entry(o.id().toString(), false, o.name(), "Level " + o.level() + " · " + Diplomacy.mode(server, o.id()).displayName,
                r.stance() == Stance.NEUTRAL && !weDenounced && !theyDenounced ? (open ? "Trade route" : "") : label, r.meter(), -1, "", Bars.NONE, 0,
                List.of("Standing: " + dev.primordia.core.social.Reputation.band(r.meter()).displayName + " (" + (r.meter() > 0 ? "+" : "") + r.meter() + ")"), List.of(), lines, acts,
                body(bodies, dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(o.id()).map(x -> x.copy().body()).orElse(null)), Garrisons.colour(server, o));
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
        if (action.equals(ENDING)) return EndingChoice.open(p);
        if (action.equals(UNITE)) {
            done = Union.press(p);
            if (!done) open(p, "");
            return done;
        }
        if (action.equals(CONQUEST)) {
            done = dev.primordia.neoforge.civ.rival.ConquestTowns.press(p, target);
            open(p, "");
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
        if (action.equals(SHEET)) return TownSheets.openCity(p, mine.get(), target);
        if (action.equals(WAYS)) { open(p, target, true); return city.isPresent(); }
        if (action.startsWith(WAYS + ":")) {
            RivalTrait to = null;
            for (RivalTrait x : CityWays.CHOICES) if (x.name().equalsIgnoreCase(action.substring(WAYS.length() + 1))) to = x;
            done = to != null && city.isPresent() && Governors.changeWays(p, id, to);
            open(p, target, !done && to != null); // a refused change keeps the chooser up, with its reasons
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
            default -> false;
        };
        open(p, target);
        return done;
    }
}

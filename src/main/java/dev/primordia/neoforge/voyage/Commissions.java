package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.JobChain;
import dev.primordia.core.voyage.headquarters.CommissionRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Commissions ({@link CommissionRules}): an empire whose headquarters one can walk into starts and pays its chains of jobs there, from
 * its leader. The steps between are ordinary jobs on its board ({@link Jobs}). An empire without one offers them as it always did.
 */
public final class Commissions {
    private Commissions() {}

    private static final String TAKE = "commission_take", DEAL = "commission_deal" + CityTalkPayload.CLOSES, BYE = "commission_bye" + CityTalkPayload.CLOSES;
    private static final String TABLE = "headquarters_table", BACK = "headquarters_back";
    /** Freighters shown on the war table at most. */
    private static final int ON_TABLE = 5;

    public static void register() {
        WorldClock.every(1200, Commissions::late);
    }

    /** What is owed by an empire that has lost its headquarters since is paid where the town is. */
    private static void late(MinecraftServer server) {
        for (String k : HeadquartersData.get(server).owed()) {
            UUID town = UUID.fromString(k.substring(0, k.indexOf('|')));
            String empire = k.substring(k.indexOf('|') + 1);
            if (!inPerson(server, town, empire)) server.getPlayerList().getPlayers().stream().filter(p -> Voyage.town(p).map(Town::id).filter(town::equals).isPresent()).findFirst().ifPresent(p -> pay(p, town, empire));
        }
    }

    /** Whether an empire gives its commissions in person: it has a headquarters, or will when somebody comes. */
    static boolean inPerson(MinecraftServer server, UUID town, String empire) {
        var realm = EmpireRealms.realms(server).get(empire);
        return realm != null && EmpireRealms.empireAt(server, realm.home(), town).filter(empire::equals).isPresent() && HqVisits.has(server, realm.home(), empire);
    }

    // ---- on the board -----------------------------------------------------------------------------------------

    /** A step of a commission was handed in, not the last: the next takes its place at once, if it can be asked now. */
    static void next(MinecraftServer server, UUID town, String giver, EmpireRealms.Board b, String id) {
        JobChain c = JobChain.REGISTRY.get(id).orElse(null);
        int step = b.chains.getOrDefault(id, JobChain.State.NEW).step();
        if (c == null || step >= c.steps().size() || b.open.size() >= EmpireJob.OPEN || !inPerson(server, town, giver)) return;
        JobDeeds.step(id, step, b, Jobs.choices(server, town, giver, null, b.serial), seed(server, town, giver)).ifPresent(j -> add(server, town, giver, b, j));
    }

    private static void add(MinecraftServer server, UUID town, String giver, EmpireRealms.Board b, EmpireJob j) {
        b.serial++;
        b.open.add(Jobs.started(server, town, giver, j).offered().withChain(j.chain(), j.text()));
        EmpireRealms.Data.get(server).setDirty();
    }

    private static long seed(MinecraftServer server, UUID town, String giver) {
        return Empires.seed(server) ^ Empires.key(town, giver).hashCode() * 0x9E3779B97F4A7C15L;
    }

    /** The last step was handed in: its leader owes the town, and pays it at the headquarters. False if this empire pays where it is. */
    static boolean finished(ServerPlayer p, UUID town, String giver, String id) {
        if (!inPerson(p.server, town, giver)) return false;
        HeadquartersData.get(p.server).owe(town, giver, id);
        Notify.news(p, Notify.Tone.NEWS, "voyage.commission.owed", name(giver));
        return true;
    }

    /** The commission a town is on, as its open job; empty between two steps, or without one. */
    private static Optional<EmpireJob> open(EmpireRealms.Board b) {
        return b.open.stream().filter(j -> !j.chain().isEmpty() && JobDeeds.ways(j).isEmpty()).findFirst();
    }

    /** Whether an empire's leader has something to pay a player's town. */
    public static boolean owed(ServerPlayer p, String empire) {
        return Voyage.town(p).flatMap(t -> HeadquartersData.get(p.server).owed(t.id(), empire)).isPresent();
    }

    // ---- with the leader --------------------------------------------------------------------------------------

    /** Why the leader has none for a town just now, as a message; empty if they have. */
    private static Optional<Component> refusal(ServerPlayer p, UUID town, String empire, EmpireRealms.Board b) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empire);
        if (r.meter() < CommissionRules.STANDING && !EmpireRealms.Data.get(server).pacts.containsKey(Empires.key(town, empire)))
            return Optional.of(Notify.text("voyage.commission.standing", CommissionRules.STANDING));
        if (b.done < Empires.get(empire).map(Empire::favours).orElse(List.of()).size()) return Optional.of(Notify.text("voyage.commission.favours"));
        long rest = CommissionRules.rest(b.chains, JobChain.REGISTRY.all(), trait(empire), WorldClock.day(server));
        if (rest > 0) return Optional.of(Notify.text("voyage.commission.rest", rest));
        return offer(server, town, empire, b).isEmpty() ? Optional.of(Notify.text("voyage.commission.none")) : Optional.empty();
    }

    /** The first step of the commission a leader would give now. */
    private static Optional<EmpireJob> offer(MinecraftServer server, UUID town, String empire, EmpireRealms.Board b) {
        List<EmpireJob> choices = Jobs.choices(server, town, empire, null, b.serial);
        for (String id : CommissionRules.next(JobChain.REGISTRY.all(), trait(empire), b.chains, HeadquartersData.get(server).commissions(town, empire))) {
            Optional<EmpireJob> j = JobDeeds.step(id, 0, b, choices, seed(server, town, empire));
            if (j.isPresent()) return j;
        }
        return Optional.empty();
    }

    private static String trait(String empire) {
        return Empires.get(empire).map(Empire::trait).orElse("");
    }

    private static String name(String empire) {
        return Empires.get(empire).map(Empire::name).orElse("?");
    }

    /** The leader pays what is owed. True if anything was. */
    private static boolean pay(ServerPlayer p, UUID town, String empire) {
        HeadquartersData d = HeadquartersData.get(p.server);
        String id = d.owed(town, empire).orElse(null);
        if (id == null) return false;
        JobChain c = JobChain.REGISTRY.get(id).orElse(null); // gone with its data pack: the leader still thanks them
        d.paid(town, empire, c == null ? null : CommissionRules.bar(c));
        if (c == null) return true;
        Money.earn(p, c.money(), MoneyRules.JOB);
        for (ServerPlayer o : Crews.with(p, town)) Money.earn(o, c.money(), MoneyRules.JOB);
        Standing.feel(p.server, town, empire, EmpireDeeds.JOB_DONE, c.standing(), p);
        Notify.title(p, Component.literal(c.title()), Notify.text("voyage.commission.paid_sub", name(empire)));
        Notify.news(p, Notify.Tone.NEWS, "voyage.job.chain_done", c.title(), name(empire), Money.text(c.money()));
        return true;
    }

    /** What the leader says to a town they receive: pays what is owed, tells how its commission stands, or has one to give. */
    public static void talk(ServerPlayer p, Town town, HqVisits.Here h, Entity leader) {
        String empire = h.empire();
        EmpireHails.meet(p, town.id(), empire, Empires.get(empire).orElseThrow(), EmpireDeeds.SPOKE);
        boolean paid = pay(p, town.id(), empire);
        Jobs.open(p.server, town.id(), empire); // the next step may have come up since
        EmpireRealms.Board b = EmpireRealms.Data.get(p.server).boards.get(Empires.key(town.id(), empire));
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Component said;
        EmpireJob now = open(b).orElse(null);
        if (now != null || under(b)) {
            said = now == null || now.text().isEmpty() ? Notify.text("voyage.commission.said_wait") : Component.literal(now.text());
            JobDeeds.chain(now == null ? "" : JobChain.idOf(now.chain())).ifPresent(c -> notes.add(Notify.text("voyage.commission.step", c.title(), JobChain.stepOf(now.chain()) + 1, c.steps().size())));
        } else {
            Component no = refusal(p, town.id(), empire, b).orElse(null);
            EmpireJob first = no == null ? offer(p.server, town.id(), empire, b).orElse(null) : null;
            JobChain c = first == null ? null : JobDeeds.chain(JobChain.idOf(first.chain())).orElse(null);
            said = Notify.text(paid ? "voyage.commission.said_paid" : c != null ? "voyage.commission.said_offer" : "voyage.commission.said_hello", name(empire));
            if (c != null) {
                notes.add(Notify.text("voyage.commission.offer", c.title(), c.steps().size(), Money.text(c.money())));
                notes.add(Component.literal(c.steps().get(0).text()));
                boolean room = room(p, town.id(), empire, b) >= -1;
                acts.add(new CityTalkPayload.Action(TAKE, Notify.text("voyage.commission.take").getString(), Notify.text(room ? "voyage.commission.take_hint" : "voyage.commission.full").getString(), room));
            } else if (no != null) notes.add(no);
        }
        if (Empires.relation(p.server, town.id(), empire).stance() == Stance.ALLIED)
            acts.add(new CityTalkPayload.Action(TABLE, Notify.text("voyage.table.see").getString(), Notify.text("voyage.table.see_hint").getString(), true));
        acts.add(Harbour.see());
        acts.add(Homes.button(p.server, town.id(), empire));
        acts.add(new CityTalkPayload.Action(DEAL, Notify.text("voyage.commission.deal").getString(), Notify.text("voyage.commission.deal_hint").getString(), true));
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = leader.getCustomName() == null ? Component.literal(name(empire)) : leader.getCustomName();
        if (Net.send(p, new CityTalkPayload(leader.getId(), "headquarters:" + h.star(), title, said, notes, acts))) return;
        p.sendSystemMessage(said);
    }

    /** The war table, shown to an ally: who the empire is at war with, and where its freighters are. */
    private static void table(ServerPlayer p, HqVisits.Here h, Entity leader) {
        List<Component> notes = lines(p.server, h.empire());
        Component title = leader.getCustomName() == null ? Component.literal(name(h.empire())) : leader.getCustomName();
        List<CityTalkPayload.Action> acts = List.of(new CityTalkPayload.Action(BACK, Notify.text("voyage.table.back").getString(), "", true), new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component said = Notify.text("voyage.table.said");
        if (!Net.send(p, new CityTalkPayload(leader.getId(), "headquarters:" + h.star(), title, said, notes, acts))) p.sendSystemMessage(said);
    }

    /** What lies on it, one line for each. */
    private static List<Component> lines(MinecraftServer server, String empire) {
        List<Component> out = new ArrayList<>();
        List<String> foes = EmpireRealms.realms(server).keySet().stream().filter(id -> !id.equals(empire) && Empires.between(server, empire, id) == Stance.WAR).map(Commissions::name).sorted().toList();
        out.add(foes.isEmpty() ? Notify.text("voyage.table.peace") : Notify.text("voyage.table.war", String.join(", ", foes)));
        var book = Errands.book(server);
        for (var e : book.out()) {
            if (!e.empire().equals(empire) || out.size() > ON_TABLE) continue;
            var leg = dev.primordia.core.voyage.errand.ErrandRules.leg(e, book.clock()).orElse(null);
            out.add(Notify.text(leg == null ? "voyage.table.between" : leg.leaving() ? "voyage.table.leaves" : "voyage.table.comes", Errands.spice(e), Errands.star(server, e.from()), Errands.star(server, e.to())));
        }
        if (out.size() == 1) out.add(Notify.text("voyage.table.none"));
        return out;
    }

    /** Whether a commission is under way though none of its steps can be asked now. */
    private static boolean under(EmpireRealms.Board b) {
        return b.chains.entrySet().stream().anyMatch(e -> e.getValue().step() > 0 && !e.getValue().finished()
                && JobChain.REGISTRY.get(e.getKey()).filter(c -> e.getValue().step() < c.steps().size()).isPresent());
    }

    /** Where a commission goes on a board: -1 for a free place, the place of a job that makes room for it, or -2 if none does. */
    private static int room(ServerPlayer p, UUID town, String empire, EmpireRealms.Board b) {
        if (b.open.size() < EmpireJob.OPEN) return -1;
        var helps = SpaceGoals.helps(p.server, town, empire);
        int best = -2;
        for (int i = b.open.size() - 1; i >= 0; i--) {
            EmpireJob j = b.open.get(i);
            if (!CommissionRules.yields(j) || Jobs.progress(p, town, empire, j) > 0) continue;
            if (!helps.test(j)) return i; // one that helps the town's goal goes last
            if (best < 0) best = i;
        }
        return best;
    }

    /** A button on a leader's talk was pressed: checked again here. Whether it was one. */
    public static boolean act(ServerPlayer p, Entity e, String action) {
        if (!action.equals(TAKE) && !action.equals(DEAL) && !action.equals(BYE) && !action.equals(TABLE) && !action.equals(BACK) && !Homes.ours(action)) return false;
        HqVisits.Here h = HqVisits.leads(p, e).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (h == null || town == null || action.equals(BYE)) return true;
        if (action.equals(DEAL)) {
            Empires.open(p, Galaxies.STAR + h.star());
            return true;
        }
        if (action.equals(TABLE) && Empires.relation(p.server, town.id(), h.empire()).stance() == Stance.ALLIED) {
            table(p, h, e);
            return true;
        }
        if (Homes.act(p, town, h, e, action)) return true;
        if (action.equals(TAKE)) take(p, town, h.empire());
        talk(p, town, h, e);
        return true;
    }

    private static void take(ServerPlayer p, Town town, String empire) {
        EmpireRealms.Board b = EmpireRealms.Data.get(p.server).boards.get(Empires.key(town.id(), empire));
        if (b == null || open(b).isPresent() || under(b) || HeadquartersData.get(p.server).owed(town.id(), empire).isPresent() || refusal(p, town.id(), empire, b).isPresent()) return;
        int at = room(p, town.id(), empire, b);
        EmpireJob first = offer(p.server, town.id(), empire, b).orElse(null);
        if (first == null || at < -1) return;
        if (at >= 0) Empires.dismissJob(JobDeeds.key(empire, b.open.remove(at)));
        String id = JobChain.idOf(first.chain());
        b.chains.put(id, JobChain.State.NEW);
        add(p.server, town.id(), empire, b, first);
        JobDeeds.chain(id).ifPresent(c -> Notify.newsAll(p.server, dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, town), Notify.Tone.NEWS, "voyage.commission.taken", p.getGameProfile().getName(), c.title(), name(empire)));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<Component> forTestsTable(MinecraftServer server, String empire) {
        return lines(server, empire);
    }

    /** Presses the leader's button, as the screen would. */
    public static void forTestsTake(ServerPlayer p, Entity leader) {
        act(p, leader, TAKE);
    }

    public static boolean forTestsInPerson(MinecraftServer server, UUID town, String empire) {
        return inPerson(server, town, empire);
    }

    /** The chain and step of a town's open commission, or "". */
    public static String forTestsOn(MinecraftServer server, UUID town, String empire) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(town, empire));
        return b == null ? "" : open(b).map(EmpireJob::chain).orElse("");
    }

    /** Hands in a town's open commission as if done; false without one. */
    public static boolean forTestsHandIn(ServerPlayer p, UUID town, String empire) {
        EmpireRealms.Board b = EmpireRealms.Data.get(p.server).boards.get(Empires.key(town, empire));
        EmpireJob j = b == null ? null : open(b).orElse(null);
        return j != null && Jobs.pay(p, town, empire, b.open.indexOf(j));
    }
}

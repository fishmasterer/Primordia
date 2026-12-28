package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Piece;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.AfterBattlePayload;
import dev.primordia.neoforge.network.AfterBattleTakePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * What a won fight brings (docs/loot.md). The money is the town's and the best of the caught are the party's as the fight ends. Then whoever led
 * it looks over the field and chooses among all who were caught and all that lies there. Who never gets to that has the best their troops can carry.
 */
public final class AfterBattle {
    private AfterBattle() {}

    /** Ticks after a small fight that its field is shown, and how long asking again while it opens does nothing. */
    private static final int WAIT = 40, OPENS = 40;

    /** A won field whose leader has yet to choose. */
    private static final class Won {
        final UUID leader, party;
        final ResourceKey<Level> level;
        final String from;
        final FieldSpoils spoils;
        final int carried;
        final AfterBattlePayload shown;
        Captured.Caught caught;
        /** Those the beaten held, and how many of each stack come along to serve. */
        List<Squad> freed = List.of();
        List<Integer> come = List.of();
        /** Ticks since it was won, and since it was shown; -1 before. */
        int age, open = -1;

        Won(UUID leader, UUID party, ResourceKey<Level> level, String from, FieldSpoils spoils, int carried, AfterBattlePayload shown, Captured.Caught caught) {
            this.leader = leader;
            this.party = party;
            this.level = level;
            this.from = from;
            this.spoils = spoils;
            this.carried = carried;
            this.shown = shown;
            this.caught = caught;
        }
    }

    private static final ServerScoped<Map<UUID, Won>> WON = ServerScoped.perPlayer(HashMap::new); // memory-only: settled when its leader or the server goes

    /**
     * A fight is won, and what its squads learnt is written down.
     *
     * @param down   the foes who lie knocked out
     * @param fallen all foes who fell, those too
     */
    static void won(MinecraftServer server, FieldForce won, Collection<Captured.Down> down, Collection<Captured.Down> fallen) {
        if (!(won.ledger() instanceof FieldLedger.Own own)) return;
        Party had = Armies.get(server, own.party().id()).orElse(null);
        if (had == null) return;
        Captured.Caught caught = Captured.won(server, won, down);
        // An army made up for a try has nothing, and between players there is only what was theirs: captives.
        Map<Integer, Integer> tiers = new HashMap<>();
        List<Integer> each = new ArrayList<>();
        String good = "", from = "";
        for (Captured.Down d : fallen) if (d.force().ledger() != null && !(d.force().ledger() instanceof FieldLedger.Own)) {
            tiers.merge(d.unit().troop().tier(), d.n(), Integer::sum);
            each.addAll(Collections.nCopies(d.n(), d.unit().troop().tier()));
            if (good.isEmpty()) good = d.force().ledger().goods(server);
            if (from.isEmpty()) from = d.force().ledger().from(server);
        }
        double foes = 0;
        for (Captured.Down d : fallen) if (d.force().ledger() != null && !(d.force().ledger() instanceof FieldLedger.Own)) foes += d.n() * Squad.Rank.at(d.unit().troop().tier()).strength();
        double ours = own.party().roster().strength(Garrisons.day(server, had.town()));
        if (ours > 0 && foes >= ours * dev.primordia.core.civ.rival.TownName.ODDS) dev.primordia.neoforge.civ.rival.TownNames.did(server, had.town(), dev.primordia.core.civ.rival.TownName.Deed.BEAT_THE_ODDS);
        // What the beaten carried besides (a lord's pack): their money with the rest, their goods on the field with the others, and those they held are free.
        boolean leads = had.leader().kind() == Party.Leader.Kind.PLAYER;
        int purse = 0;
        Map<String, Integer> packed = new java.util.TreeMap<>();
        List<Squad> freed = new ArrayList<>();
        Set<FieldLedger> asked = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Captured.Down d : fallen) if (d.force().ledger() != null && !(d.force().ledger() instanceof FieldLedger.Own) && asked.add(d.force().ledger())) {
            FieldLedger.Carried c = d.force().ledger().carried(server, leads);
            purse += c.money();
            c.goods().forEach((k, n) -> packed.merge(k, n, Integer::sum));
            freed.addAll(c.freed());
        }
        int money = PartySkills.loot(server, had, CivTuning.money(LootRules.money(tiers))) + purse;
        if (money > 0) Money.earnFund(server, had.town(), money, MoneyRules.LOOT);
        Party p = Armies.get(server, had.id()).orElse(had);
        UUID leader = p.leader().id();
        boolean player = p.leader().kind() == Party.Leader.Kind.PLAYER;
        if (good.isEmpty() && !packed.isEmpty()) good = packed.keySet().iterator().next();
        int theirs = packed.containsKey(good) ? packed.remove(good) : 0;
        FieldSpoils spoils = new FieldSpoils(player ? CarvingRules.spoils(each, fits(server, leader), Weapons.book(server, leader).known(), RandomGenerator.of("L64X128MixRandom")) : List.of(),
                player ? good : "", PartySkills.loot(server, had, LootRules.goods(each.size())) + theirs, PartySkills.loot(server, had, LootRules.food(each.size())),
                player ? packed.entrySet().stream().map(e -> new FieldSpoils.Pile(e.getKey(), e.getValue())).toList() : List.of());
        PartySkills.looted(server, had, LootRules.money(tiers), caught.held().stream().mapToInt(n -> n).sum());
        if (spoils.isEmpty() && caught.isEmpty() && freed.isEmpty()) return;
        Won before = WON.get().remove(leader);
        if (before != null) settle(server, before);
        ServerPlayer here = server.getPlayerList().getPlayer(leader);
        // A player's party takes all that its goods have room for, and a hero's what its healthy troops hold.
        int carried = (here == null ? Optional.<Integer>empty() : PartyGoods.loads(here, p.id())).orElse(FieldSpoils.carried(p.roster().fit(Garrisons.day(server, p.town()))));
        int fell = fallen.stream().mapToInt(Captured.Down::n).sum();
        // Of the freed, as many come along as there is room for beside the foes that are held, the best first; the leader may choose otherwise.
        int room = caught.isEmpty() ? Math.max(0, CaptiveRules.party(p.roster().size()) - p.captives().size()) : caught.room();
        List<Integer> come = CaptiveRules.best(freed.stream().map(Squad::size).toList(), freed.stream().map(q -> q.rank().tier()).toList(), Math.max(0, room - caught.held().stream().mapToInt(i -> i).sum()));
        Won w = new Won(leader, p.id(), here == null ? Level.OVERWORLD : here.level().dimension(), from, spoils, carried, report(server, own.party(), had, p, caught, spoils, fell, money, carried, freed, come, room), caught);
        w.freed = List.copyOf(freed);
        w.come = come;
        if (!freed.isEmpty() && here != null) Notify.news(here, Notify.Tone.NEWS, "civ.loot.freed", freed.stream().mapToInt(Squad::size).sum());
        if (here == null) settle(server, w);
        else WON.get().put(leader, w);
    }

    /** The families of weapon a player's body can wear. Nobody can say of someone who has left. */
    private static Set<Piece.Family> fits(MinecraftServer server, UUID player) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        return p == null ? Set.of() : Weapons.fits(Forms.genome(p));
    }

    private static AfterBattlePayload report(MinecraftServer server, Party before, Party had, Party now, Captured.Caught caught, FieldSpoils spoils, int fell, int money, int carried,
                                             List<Squad> freed, List<Integer> come, int room) {
        long day = Garrisons.day(server, now.town());
        List<AfterBattlePayload.Line> lines = new ArrayList<>();
        Map<UUID, Genome> bodies = new LinkedHashMap<>();
        for (Squad was : before.roster().stacks()) {
            Optional<Squad> is = now.roster().stack(was.id());
            int left = is.map(Squad::size).orElse(0), hurt = is.map(s -> s.size() - s.fit(day)).orElse(0) - (was.size() - was.fit(day));
            lines.add(new AfterBattlePayload.Line(was, Math.max(0, was.size() - left), Math.max(0, hurt), Math.max(0, is.map(SquadRules::raises).orElse(0) - SquadRules.raises(was))));
            Garrisons.look(server, was).ifPresent(b -> bodies.put(was.species(), b));
        }
        List<Squad> foes = new ArrayList<>();
        for (int i = 0; i < caught.who().size(); i++) {
            Squad s = caught.like().get(i);
            foes.add(new Squad(s.id(), s.rank(), s.troop(), caught.who().get(i).n(), List.of(), s.species(), s.home(), 0, 0));
            bodies.putIfAbsent(s.species(), Garrisons.look(server, s).orElse(caught.who().get(i).force().body()));
        }
        List<Integer> held = new ArrayList<>(caught.held());
        for (int i = 0; i < freed.size(); i++) {
            Squad s = CaptiveRules.captive(freed.get(i));
            foes.add(s);
            held.add(come.get(i));
            Garrisons.look(server, s).ifPresent(b -> bodies.putIfAbsent(s.species(), b));
        }
        var town = TownSavedData.get(server).get(now.town());
        var n = new AfterBattlePayload.Numbers(fell, money, caught.isEmpty() ? room : caught.room(), had.captives().size(), CaptiveRules.party(now.roster().size()), carried, had.mouths(), now.food(),
                town.map(t -> Garrisons.colour(server, t)).orElse(0x3F6FD8), caught.isEmpty() ? 0x8A8274 : caught.who().getFirst().force().colour(),
                now.leader().kind() == Party.Leader.Kind.PLAYER && server.getPlayerList().getPlayer(now.leader().id()) instanceof ServerPlayer p ? Ransoms.more(p) : 0);
        return new AfterBattlePayload(town.map(t -> t.name()).orElse(""), lines, n, foes, held, spoils, List.copyOf(bodies.values()), freed.size());
    }

    // ---- showing it ---------------------------------------------------------------------------------------------------

    /** Whoever led a won battle asks to go home. True if they are shown the field first, or are just being shown it. */
    static boolean show(ServerPlayer p) {
        Won w = WON.get().get(p.getUUID());
        if (w == null || w.level != p.level().dimension() || w.open > OPENS) return false;
        if (w.open < 0) {
            w.open = 0;
            Net.send(p, w.shown);
        }
        return true;
    }

    /** Every tick. A field nobody chooses from any more is settled: its leader is gone from it. */
    static void tick(MinecraftServer server) {
        if (WON.get().isEmpty()) return;
        for (Won w : List.copyOf(WON.get().values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(w.leader);
            w.age++;
            if (w.open >= 0) w.open++;
            if (p == null || !p.isAlive() || p.level().dimension() != w.level) {
                WON.get().remove(w.leader);
                settle(server, w);
            } else if (w.open < 0 && w.age >= WAIT && !(p.level() instanceof FieldLevel)) show(p);
        }
    }

    /** They leave the game. */
    static void left(ServerPlayer p) {
        Won w = WON.get().remove(p.getUUID());
        if (w != null) settle(p.server, w);
    }

    /** The server stops. */
    static void stopping(MinecraftServer server) {
        for (Won w : List.copyOf(WON.get().values())) settle(server, w);
        WON.get().clear();
    }

    // ---- choosing -----------------------------------------------------------------------------------------------------

    /** A leader has chosen, and goes home. What can't be is not taken, and then they have the best that can. */
    public static void take(ServerPlayer p, AfterBattleTakePayload m) {
        Won w = WON.get().get(p.getUUID());
        if (w == null || w.open < 0 || w.level != p.level().dimension()) return;
        WON.get().remove(p.getUUID());
        FieldSpoils.Take t = new FieldSpoils.Take(m.weapons(), m.goods(), m.food(), m.more());
        // The foes first, then those who were freed, in one list as they were shown. Together never more than there is room for.
        int foes = w.caught.who().size();
        if (m.captives().size() == foes + w.freed.size() && m.captives().stream().allMatch(i -> i >= 0) && m.captives().stream().mapToInt(i -> i).sum() <= Math.max(w.caught.room(), w.shown.numbers().room())) {
            w.caught = Captured.choose(p.server, w.caught, m.captives().subList(0, foes));
            w.come = List.copyOf(m.captives().subList(foes, m.captives().size()));
        }
        if (p.level() instanceof FieldLevel) Fields.leave(p);
        if (w.spoils.allows(t, w.carried)) give(p.server, w, t);
        else settle(p.server, w);
    }

    /** Nobody chooses: the best that can be carried. */
    private static void settle(MinecraftServer server, Won w) {
        give(server, w, w.spoils.best(w.carried));
        ServerPlayer p = Armies.get(server, w.party).map(x -> Armies.player(server, x)).orElse(null); // a captain's player hears of it
        if (p != null && w.shown.numbers().money() > 0) Notify.event(p, "town", "civ.loot.found", Money.text(w.shown.numbers().money()), w.spoils.food(w.spoils.best(w.carried).food()));
        int held = w.caught.held().stream().mapToInt(i -> i).sum();
        if (p != null && held > 0) Notify.event(p, "town", "civ.captives.taken", held);
    }

    private static void give(MinecraftServer server, Won w, FieldSpoils.Take t) {
        ServerPlayer leader = server.getPlayerList().getPlayer(w.leader);
        Captured.serve(server, w.party, w.freed, w.come);
        if (leader != null) for (int i = 0; i < t.more().size() && i < w.spoils.more().size(); i++) {
            Item more = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(w.spoils.more().get(i).item())).orElse(null);
            if (more != null) found(leader, w, more, t.more().get(i));
        }
        if (t.food() > 0) Armies.feed(server, w.party, w.spoils.food(t.food()));
        for (int i : t.weapons()) Weapons.take(server, w.leader, w.spoils.weapons().get(i), w.from);
        Item good = t.goods() == 0 || leader == null ? null : BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(w.spoils.good())).orElse(null);
        if (good != null) found(leader, w, good, t.goods());
    }

    /** Goods go with the party that won them, and to its leader's pockets where it has no room. */
    private static void found(ServerPlayer leader, Won w, Item what, int n) {
        for (int left = n; left > 0; left -= what.getDefaultMaxStackSize()) {
            ItemStack s = new ItemStack(what, Math.min(left, what.getDefaultMaxStackSize()));
            PartyGoods.found(leader, w.party, s);
            if (!s.isEmpty()) leader.getInventory().placeItemBackInInventory(s);
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------------

    public static void forTestsWon(MinecraftServer server, FieldForce won, Collection<Captured.Down> down) {
        won(server, won, down, down);
    }

    /** What a leader has yet to choose from. */
    public static Optional<AfterBattlePayload> forTestsField(UUID leader) {
        return Optional.ofNullable(WON.get().get(leader)).map(w -> w.shown);
    }

    public static void forTestsShow(ServerPlayer p) {
        show(p);
    }

    public static void forTestsLeft(ServerPlayer p) {
        left(p);
    }
}

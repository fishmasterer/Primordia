package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.LootRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.AfterBattlePayload;
import dev.primordia.neoforge.network.AfterBattleTakePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
        int money = CivTuning.money(LootRules.money(tiers));
        if (money > 0) Money.earnFund(server, had.town(), money, MoneyRules.LOOT);
        Party p = Armies.get(server, had.id()).orElse(had);
        UUID leader = p.leader().id();
        boolean player = p.leader().kind() == Party.Leader.Kind.PLAYER;
        FieldSpoils spoils = new FieldSpoils(player ? CarvingRules.spoils(each, Weapons.book(server, leader).known(), RandomGenerator.of("L64X128MixRandom")) : List.of(),
                player ? good : "", LootRules.goods(each.size()), LootRules.food(each.size()));
        if (spoils.isEmpty() && caught.isEmpty()) return;
        Won before = WON.get().remove(leader);
        if (before != null) settle(server, before);
        ServerPlayer here = server.getPlayerList().getPlayer(leader);
        int carried = FieldSpoils.carried(p.roster().fit(Garrisons.day(server, p.town())));
        int fell = fallen.stream().mapToInt(Captured.Down::n).sum();
        Won w = new Won(leader, p.id(), here == null ? Level.OVERWORLD : here.level().dimension(), from, spoils, carried, report(server, own.party(), had, p, caught, spoils, fell, money, carried), caught);
        if (here == null) settle(server, w);
        else WON.get().put(leader, w);
    }

    private static AfterBattlePayload report(MinecraftServer server, Party before, Party had, Party now, Captured.Caught caught, FieldSpoils spoils, int fell, int money, int carried) {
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
        var town = TownSavedData.get(server).get(now.town());
        var n = new AfterBattlePayload.Numbers(fell, money, caught.room(), had.captives().size(), CaptiveRules.party(now.roster().size()), carried, had.mouths(), now.food(),
                town.map(t -> Garrisons.colour(server, t)).orElse(0x3F6FD8), caught.isEmpty() ? 0x8A8274 : caught.who().getFirst().force().colour());
        return new AfterBattlePayload(town.map(t -> t.name()).orElse(""), lines, n, foes, caught.held(), spoils, friends(server, now), List.copyOf(bodies.values()));
    }

    /** Companions and kin of a party's leader who are with it, wherever its leader fights meanwhile. */
    private static List<AfterBattlePayload.Friend> friends(MinecraftServer server, Party party) {
        List<AfterBattlePayload.Friend> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) if (level.dimension().location().toString().equals(party.dim()))
            for (var h : Heroes.owned(server, party.leader().id()))
                if (level.getEntity(h.id()) instanceof CreatureEntity c && c.isAlive() && c.ownCompanion() && party.leader().id().equals(c.getOwnerUUID()) && party.from(c.getX(), c.getZ()) <= PartyRules.WITH)
                    c.genome().ifPresent(b -> out.add(new AfterBattlePayload.Friend(h.id(), h.name(), b)));
        return out;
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
        FieldSpoils.Take t = new FieldSpoils.Take(m.weapons().keySet(), m.goods(), m.food());
        w.caught = Captured.choose(p.server, w.caught, m.captives());
        if (p.level() instanceof FieldLevel) Fields.leave(p);
        if (w.spoils.allows(t, w.carried)) give(p.server, w, t, m.weapons());
        else settle(p.server, w);
    }

    /** Nobody chooses: the best that can be carried. */
    private static void settle(MinecraftServer server, Won w) {
        give(server, w, w.spoils.best(w.carried), Map.of());
        ServerPlayer p = server.getPlayerList().getPlayer(w.leader);
        if (p != null && w.shown.numbers().money() > 0) Notify.event(p, "town", "civ.loot.found", Money.text(w.shown.numbers().money()), w.spoils.food(w.spoils.best(w.carried).food()));
        int held = w.caught.held().stream().mapToInt(i -> i).sum();
        if (p != null && held > 0) Notify.event(p, "town", "civ.captives.taken", held);
    }

    private static void give(MinecraftServer server, Won w, FieldSpoils.Take t, Map<Integer, Optional<UUID>> wear) {
        ServerPlayer leader = server.getPlayerList().getPlayer(w.leader);
        if (t.food() > 0) Armies.feed(server, w.party, w.spoils.food(t.food()));
        for (int i : t.weapons()) {
            Optional<UUID> who = wear.getOrDefault(i, Optional.empty()).filter(id -> id.equals(w.leader) ? leader != null && Weapons.hasArms(Forms.genome(leader))
                    : w.shown.friends().stream().anyMatch(f -> f.id().equals(id) && Weapons.hasArms(Optional.of(f.body()))));
            Weapons.take(server, w.leader, w.spoils.weapons().get(i), w.from, who);
        }
        Item good = t.goods() == 0 || leader == null ? null : BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(w.spoils.good())).orElse(null);
        if (good != null) for (int left = t.goods(); left > 0; left -= good.getDefaultMaxStackSize()) leader.getInventory().placeItemBackInInventory(new ItemStack(good, Math.min(left, good.getDefaultMaxStackSize())));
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

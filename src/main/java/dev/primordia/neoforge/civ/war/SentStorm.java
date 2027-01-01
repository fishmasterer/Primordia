package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.LordSiegeRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.WoundTuning;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.field.SentTroops;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * A player's troops storm a city without them (docs/sieges.md, "Sending your troops in"): settled at once by the rule that rival lords storm by
 * ({@link LordSiegeRules#sent}), with the walls and what the camp has built.
 */
public final class SentStorm {
    private SentStorm() {}

    /** Both sides as they would meet: how many, what each is worth, and how much the walls help the city. */
    private record Sides(FieldForce own, List<Squad> home, int many, double each, int defend, double theirs, double advantage) {}

    private static Optional<Sides> sides(ServerPlayer p, Sieges.Siege s, RivalCity c) {
        MinecraftServer server = p.server;
        if (Armies.with(p).filter(a -> a.town().equals(s.town)).isEmpty()) return Optional.empty();
        var body = RivalArmies.body(server, c).orElse(null);
        FieldForce own = FieldForce.of(p, body, 0).orElse(null);
        if (own == null) return Optional.empty();
        List<Squad> home = CityTroops.defenders(server, c, Integer.MAX_VALUE);
        int militia = GuardRules.militia(home.size()), defend = home.size() + militia;
        double inside = (home.stream().mapToDouble(x -> x.rank().strength()).sum() + 0.5 * militia) * Meetings.worth(body);
        return Optional.of(new Sides(own, home, own.count(), SentTroops.strength(server, own) / own.count(), defend, inside / Math.max(1, defend), advantage(p.serverLevel(), s, c, SentTroops.parties(own))));
    }

    private static double advantage(ServerLevel level, Sieges.Siege s, RivalCity c, List<Party> parties) {
        Sieges.Geo g = Sieges.Geo.of(level.getServer(), c);
        if (!g.walled()) return LordSiegeRules.OPEN;
        boolean broken = s.walls >= 1;
        for (SiegeRules.Gate gate : g.gates()) broken |= s.gates[gate.ordinal()] >= 1;
        int towers = 0, catapults = 0;
        for (UUID id : s.party) if (level.getEntity(id) instanceof VehicleEntity v && !v.knockedOut()) {
            if (v.stats().siegeTower()) towers++;
            else if (v.stats().catapult()) catapults++;
        }
        return LordSiegeRules.advantage(g.wall() == RivalCityLayout.Wall.STONE ? 2 : 1, broken, Limbs.of(level.getServer(), parties), towers, catapults);
    }

    /** How it would go for a player's party, or empty if they have nobody to send. */
    static Optional<LordSiegeRules.Forecast> forecast(ServerPlayer p, Sieges.Siege s, RivalCity c) {
        return sides(p, s, c).map(x -> LordSiegeRules.forecast(x.many, x.each, x.defend, x.theirs, x.advantage));
    }

    /** The leader or a steward sends their party in. Returns why not, if not. */
    static Optional<MutableComponent> send(ServerPlayer p, BlockPos banner) {
        return send(p, banner, new Random(p.serverLevel().getRandom().nextLong()));
    }

    private static Optional<MutableComponent> send(ServerPlayer p, BlockPos banner, Random luck) {
        Optional<MutableComponent> no = Storm.may(p, banner);
        if (no.isPresent()) return no;
        MinecraftServer server = p.server;
        ServerLevel level = p.serverLevel();
        Sieges.Siege s = SiegeCamp.at(p, banner).orElseThrow();
        RivalCity c = RivalCityData.get(server).get(s.city).orElseThrow();
        if (c.roster().army().filter(a -> a.id().equals(s.sally) && !a.home()).isPresent()) return Optional.of(Notify.text("civ.storm.sallied", c.name()));
        Sides x = sides(p, s, c).orElse(null);
        if (x == null) return Optional.of(Notify.text("civ.storm.nobody"));
        LordSiegeRules.Assault a = LordSiegeRules.sent(x.many, x.each, x.defend, x.theirs, x.advantage, luck);

        // The militia go home when it is over: only the city's troops are lost, by their share of those who fell.
        int lost = (int) Math.round((double) a.defenders() * x.home.size() / Math.max(1, x.defend));
        List<Party> parties = SentTroops.parties(x.own);
        double all = parties.stream().mapToDouble(o -> Captains.unseen(server, o)).sum();
        for (Party o : parties) Captains.lesson(server, o, lost, all <= 0 ? 0 : Captains.unseen(server, o) / all);
        SentTroops.fall(server, x.own, a.attackers(), luck);
        List<Squad> fallen = new ArrayList<>(x.home);
        Collections.shuffle(fallen, luck);
        long back = WorldClock.day(server) + (a.taken() ? 1 : RivalArmies.HEALED);
        for (Squad f : fallen.subList(0, Math.min(lost, fallen.size())))
            CityTroops.fell(server, c.id(), f.id(), luck.nextDouble() < WoundTuning.now().diesAtHome(f.rank().tier(), false), back);
        for (Party o : parties) PartySkills.fought(server, o, a.taken());

        s.led = p.getUUID();
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(s.town).orElseThrow();
        RivalCity now = RivalCityData.get(server).get(c.id()).orElse(c);
        Sieges.tell(server, t, (a.taken() ? Notify.text("civ.storm.sent_won", c.name(), a.attackers(), x.many)
                : Notify.text("civ.storm.sent_lost", c.name(), a.attackers(), x.many, lost, now.guards(WorldClock.day(server)))).withStyle(a.taken() ? ChatFormatting.GOLD : ChatFormatting.RED));
        if (a.taken()) Sieges.win(server, level, s, now, t, Sieges.Geo.of(server, now));
        else {
            s.camp = 0; // as after an assault that failed
            Sieges.after(server, s);
            Sieges.Data.get(server).setDirty();
        }
        return Optional.empty();
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Sends a player's party in. Returns whether it went. */
    public static boolean forTestsSend(ServerPlayer p, BlockPos banner, long luck) {
        return send(p, banner, new Random(luck)).isEmpty();
    }
}

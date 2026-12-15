package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.faction.RelationsData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.UUID;

/** The world relations ledger: saving, old reputation moving in, and the creature stage reading it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RelationGameTests {
    private RelationGameTests() {}

    /** A 0.12 save from before the ledger: reputation inside stages.creature. */
    @GameTest(template = "floor", batch = "relations")
    public static void oldReputationMovesIntoTheLedger(GameTestHelper helper) {
        String species = UUID.randomUUID().toString();
        CompoundTag old = new CompoundTag();
        old.putInt(Versioned.FIELD, 1);
        old.putInt("dna", 50);
        CompoundTag rep = new CompoundTag();
        rep.putInt(species, 72);
        CompoundTag creature = new CompoundTag();
        creature.put("reputation", rep);
        creature.putInt("social_acts", 4);
        CompoundTag stages = new CompoundTag();
        stages.put("creature", creature);
        old.put("stages", stages);

        EvolutionData d = EvolutionData.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow();
        helper.assertTrue(d.legacyReputation().equals(Map.of(species, 72)) && d.socialActs() == 4, "Parked for the ledger: " + d);

        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setData(Primordia.EVOLUTION, d);
        helper.assertTrue(Relations.standing(p, species) == 72, "Standing read from the ledger after adopting");
        helper.assertTrue(Relations.hasMet(p, species), "An adopted species counts as met");
        helper.assertTrue(Evolution.get(p).legacyReputation().isEmpty(), "Parked map cleared once adopted");
        helper.assertTrue(Relations.band(p, species) == Reputation.Band.ALLIED, "Band follows the meter");

        // Adopting again (a stale copy) never overwrites what play has changed since.
        Relations.changeStanding(p, species, -30);
        p.setData(Primordia.EVOLUTION, d);
        helper.assertTrue(Relations.standing(p, species) == 42, "Ledger wins over an old copy: " + Relations.standing(p, species));
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "relations")
    public static void ledgerRoundTripsThroughWorldData(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        RelationsData d = Relations.data(server);
        Side team = Side.team(UUID.randomUUID()), tribe = Side.tribe(UUID.randomUUID()), member = Side.player(UUID.randomUUID());
        Relations.change(server, team, tribe, 80);
        helper.assertTrue(Relations.setStance(server, team, tribe, Stance.ALLIED) == RelationLedger.StanceResult.CHANGED, "Alliance formed");
        Relations.gift(server, tribe, team, 4);
        Relations.joinTeam(server, UUID.fromString(team.id()), UUID.fromString(member.id()));
        Relations.changeLoyalty(server, UUID.fromString(team.id()), UUID.fromString(member.id()), 20);

        CompoundTag saved = d.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.RELATIONS.current(), "Version stamped: " + saved);
        RelationsData loaded = RelationsData.FACTORY.deserializer().apply(saved, server.registryAccess());
        helper.assertTrue(loaded.save(new CompoundTag(), server.registryAccess()).equals(saved), "Saving what was loaded gives the same data");
        Relation now = Relations.get(server, team, tribe);
        helper.assertTrue(now.stance() == Stance.ALLIED && now.meter() == 80 + RelationRules.FORM_ALLIANCE + 4 && now.giftsToday() == 1,
                "Meter, stance and gifts: " + now);
        helper.assertTrue(Relations.loyalty(server, UUID.fromString(team.id()), UUID.fromString(member.id())) == RelationRules.LOYALTY_START + 20,
                "Loyalty kept");

        Relations.forget(server, team);
        helper.assertTrue(!Relations.ledger(server).known(team, tribe) && Relations.ledger(server).loyaltyOf(team).isEmpty(), "Forgotten team is gone");
        helper.succeed();
    }

    /** Bad entries in a hand-edited or damaged file are skipped, not fatal. */
    @GameTest(template = "floor", batch = "relations")
    public static void damagedEntriesAreSkipped(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        CompoundTag tag = new CompoundTag();
        var list = new net.minecraft.nbt.ListTag();
        CompoundTag bad = new CompoundTag();
        bad.put("A", StringTag.valueOf("nonsense"));
        bad.put("B", StringTag.valueOf("species:x"));
        list.add(bad);
        CompoundTag good = new CompoundTag();
        good.putString("A", "player:a");
        good.putString("B", "species:x");
        good.putInt("Meter", 500);
        good.putString("Stance", "WAR");
        list.add(good);
        tag.put("Relations", list);
        RelationsData d = RelationsData.FACTORY.deserializer().apply(tag, server.registryAccess());
        CompoundTag again = d.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(again.getList("Relations", 10).size() == 1, "One good entry kept: " + again);
        CompoundTag e = again.getList("Relations", 10).getCompound(0);
        helper.assertTrue(e.getInt("Meter") == RelationRules.MAX && e.getString("Stance").equals("WAR"), "Clamped and read: " + e);
        helper.succeed();
    }
}

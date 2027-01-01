package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.MoveKeys;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.moves.PlayerMoves;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** Which moves a player has and the keys they are on ({@link PlayerMoves}): what an old save begins with, and what the server lets them change. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlayerMovesGameTests {
    private PlayerMovesGameTests() {}

    private static final ApexMove[] WON = {ApexMove.values()[0], ApexMove.values()[2]};

    private static ServerPlayer with(GameTestHelper helper, MobPower... powers) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        NestBlock.hatch(p);
        p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
        Hunts h = Hunts.NONE;
        for (ApexMove m : WON) h = h.withDealt(m.land, m.helpful);
        var d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withApexDealt().withHunts(h)));
        var g = Forms.genome(p).orElseThrow();
        for (MobPower m : powers) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(m.part).orElseThrow());
        Forms.set(p, Optional.of(g));
        ApexPowers.forTestsReset(p);
        return p;
    }

    /** Somebody who never had keys to choose finds their moves on some, and the save keeps them. */
    @GameTest(template = "floor", batch = "player_moves_old_save")
    public static void anOldSaveHasItsMovesOnKeys(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.FUSE);
        p.setData(Primordia.MOVE_KEYS, MoveKeys.NONE);
        PlayerMoves.settle(p);
        MoveKeys keys = PlayerMoves.keys(p);
        helper.assertTrue(keys.fight().get(0).equals(PlayerMoves.word(ApexPowers.ready(p))), "The apex move that was ready has its old key: " + keys);
        for (String m : PlayerMoves.has(p)) helper.assertTrue(keys.keyOf(MoveKeys.FIGHT, m) >= 0 || keys.off().contains(m), m + " is somewhere: " + keys);
        helper.assertTrue(keys.keyOf(MoveKeys.FIGHT, PlayerMoves.word(MobPower.FUSE)) >= 0, "So has the power: " + keys);
        var tag = PlayerMoves.CODEC.encodeStart(NbtOps.INSTANCE, keys).getOrThrow();
        helper.assertTrue(PlayerMoves.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().equals(keys), "Saved and read: " + tag);
        // The part goes: its move keeps its key, and is there again with the part.
        int at = keys.keyOf(MoveKeys.FIGHT, PlayerMoves.word(MobPower.FUSE));
        Forms.set(p, Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        PlayerMoves.settle(p);
        helper.assertTrue(PlayerMoves.keys(p).keyOf(MoveKeys.FIGHT, PlayerMoves.word(MobPower.FUSE)) == at, "It waits on its key: " + PlayerMoves.keys(p));
        helper.succeed();
    }

    /** The server asks whether they have the move, whether there is such a key, and whether they are in a fight. */
    @GameTest(template = "floor", batch = "player_moves_put")
    public static void theServerChecksWhatGoesOnAKey(GameTestHelper helper) {
        ServerPlayer p = with(helper, MobPower.FUSE);
        PlayerMoves.settle(p);
        String fuse = PlayerMoves.word(MobPower.FUSE);
        helper.assertTrue(PlayerMoves.put(p, MoveKeys.EXPLORE, 4, fuse) && PlayerMoves.keys(p).explore().get(4).equals(fuse), "On a key of the other set");
        MoveKeys was = PlayerMoves.keys(p);
        for (String bad : new String[]{PlayerMoves.word(MobPower.SWAP), "apex:NOTHING", "nonsense"}) helper.assertTrue(!PlayerMoves.put(p, 0, 0, bad), "Not theirs: " + bad);
        helper.assertTrue(!PlayerMoves.put(p, 2, 0, fuse) && !PlayerMoves.put(p, 0, 6, fuse) && !PlayerMoves.put(p, 0, -1, fuse), "No such key");
        var foe = helper.spawn(net.minecraft.world.entity.EntityType.HUSK, 1, 2, 1);
        foe.setNoAi(true);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().mobAttack(foe), 1);
        helper.assertTrue(!PlayerMoves.put(p, 0, 0, fuse) && PlayerMoves.keys(p).equals(was), "Not in a fight");
        foe.discard();
        ApexPowers.forTestsReset(p);
        helper.succeed();
    }
}

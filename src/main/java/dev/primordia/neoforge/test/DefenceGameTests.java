package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.MoveRules.Tempo;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.function.Consumer;

/** The player's side of a fight: wind-ups you can read, the glint before a strike, and Evade. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DefenceGameTests {
    private DefenceGameTests() {}

    private static CreatureEntity creature(GameTestHelper helper, String preset, double z) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 0));
        c.setGenome(Presets.ALL.get(preset).apply(UUID.randomUUID()));
        c.moveTo(helper.absoluteVec(new Vec3(3.5, 1, z)));
        return c;
    }

    /** A pack creature that stands still to be struck at. */
    private static CreatureEntity bait(GameTestHelper helper, double z) {
        CreatureEntity c = creature(helper, "starter", z);
        c.tame(TestPlayers.mock(helper));
        c.setNoAi(true);
        return c;
    }

    /**
     * Follows {@code c} from its first tell until that tell ends, then checks when its head glinted, the colour, and how
     * long the tell was.
     */
    private static void followTell(GameTestHelper helper, CreatureEntity c, Kind expected, Tempo tempo) {
        int[] told = {-1}, struck = {-1}, glint = {-1};
        SoundEvent[] heard = new SoundEvent[1];
        Consumer<PlayLevelSoundEvent.AtPosition> ear = e -> {
            SoundEvent s = e.getSound() == null ? null : e.getSound().value();
            if ((s != PrimordiaSounds.GLINT.get() && s != PrimordiaSounds.GLINT_RED.get()) || e.getLevel() != c.level()
                    || e.getPosition().distanceToSqr(c.position()) > 1) return;
            if (glint[0] < 0) {
                glint[0] = (int) helper.getTick();
                heard[0] = s;
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, ear);
        helper.onEachTick(() -> {
            if (told[0] < 0 && c.combatPhase() == Phase.TELL) told[0] = (int) helper.getTick();
            else if (told[0] >= 0 && struck[0] < 0 && c.combatPhase() != Phase.TELL) struck[0] = (int) helper.getTick();
            if (struck[0] < 0) return;
            NeoForge.EVENT_BUS.unregister(ear);
            Kind k = c.combatKind();
            c.discard();
            helper.assertTrue(expected == null || k == expected, "It made a " + k);
            int tell = MoveRules.duration(k, Phase.TELL, tempo, false), lock = MoveRules.aimLock(k.weight, tempo);
            helper.assertTrue(Math.abs(struck[0] - told[0] - tell) <= 1, "Its " + k + " wound up for " + (struck[0] - told[0]) + " ticks, not " + tell);
            helper.assertTrue(glint[0] >= 0, "Its head never glinted");
            helper.assertTrue(Math.abs(struck[0] - glint[0] - lock) <= 1, "It glinted " + (struck[0] - glint[0]) + " ticks before the strike, not " + lock);
            helper.assertTrue(heard[0] == (MoveRules.shape(k).blockable() ? PrimordiaSounds.GLINT : PrimordiaSounds.GLINT_RED).get(), "The wrong glint for a " + k);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "glints", timeoutTicks = 300)
    public static void aWildBiteGlintsWhite(GameTestHelper helper) {
        CreatureEntity c = creature(helper, "hexapod", 5.5);
        c.setTarget(bait(helper, 4));
        followTell(helper, c, null, Tempo.WILD);
    }

    @GameTest(template = "floor", batch = "glintsred", timeoutTicks = 400)
    public static void anApexChargeWindsUpLongerAndGlintsRed(GameTestHelper helper) {
        CreatureEntity apex = creature(helper, "hexapod", 0.5);
        apex.setGenome(ApexDesigns.badlands(helper.getLevel()));
        apex.setRank(Rank.APEX);
        apex.setNoAi(true); // no walking up to bite while the charge recharges
        apex.setTarget(bait(helper, 6.5));
        followTell(helper, apex, Kind.CHARGE, Tempo.BOSS);
    }
}

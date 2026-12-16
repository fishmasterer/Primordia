package dev.primordia.neoforge.test;

import dev.primordia.core.part.PartSlot;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Creature voices in a real game: every sound they use exists, and a wild creature speaks with its own mouth. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VoiceGameTests {
    private VoiceGameTests() {}

    @GameTest(template = "floor", batch = "voice")
    public static void everyVoiceSoundExists(GameTestHelper helper) {
        for (String id : Voice.allSounds()) helper.assertTrue(Voices.sound(id) != null, "Missing vanilla sound " + id);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "voice")
    public static void wildCreatureSpeaksWithItsMouth(GameTestHelper helper) {
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        wild.setNoAi(true);
        helper.assertTrue(wild.genome().isPresent(), "A wild creature has a body");
        var mouth = wild.genome().get().parts().stream()
                .filter(p -> PartDataLoader.INSTANCE.get(p.partId()).map(d -> d.slot().kind() == PartSlot.Kind.MOUTH).orElse(false))
                .findFirst();
        Voice.Profile v = Voices.profile(wild);
        helper.assertTrue(mouth.isPresent() ? v.timbre() != Voice.CHITTER : v.timbre() == Voice.CHITTER,
                "A creature with a mouth speaks with it; one without chitters");
        helper.assertTrue(Math.abs(v.pitch() - Voice.sizePitch(wild.getScale())) < 1e-6, "Pitch follows the creature's size");
        // Speaking must not throw, with or without delayed layers.
        for (Voice.Utterance u : Voice.Utterance.values()) Voices.say(wild, u);
        helper.runAfterDelay(20, () -> { Voices.reset(); helper.succeed(); });
    }
}

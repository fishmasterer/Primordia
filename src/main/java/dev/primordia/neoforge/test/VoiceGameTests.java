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

import java.util.Optional;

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

    @GameTest(template = "floor", batch = "voice")
    public static void creatureBodyReplacesHumanSounds(GameTestHelper helper) {
        var p = helper.makeMockServerPlayerInLevel();
        // Mock players all join at world spawn, and the position-sound check takes the first player standing
        // exactly there, so another test's mock player could answer for this one. Stand somewhere of our own.
        var spot = helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5));
        p.moveTo(spot.x, spot.y, spot.z, 0, 0);
        var hurt = new net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity(p, net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.PLAYER_HURT),
                net.minecraft.sounds.SoundSource.PLAYERS, 1, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(hurt);
        helper.assertFalse(hurt.isCanceled(), "A human still says oof");

        dev.primordia.neoforge.form.Forms.set(p, Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        hurt = new net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity(p, net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.PLAYER_HURT),
                net.minecraft.sounds.SoundSource.PLAYERS, 1, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(hurt);
        helper.assertTrue(hurt.isCanceled(), "A creature body doesn't play the human hurt sound");

        var at = new net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition(p.level(), p.position(),
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.PLAYER_DEATH), net.minecraft.sounds.SoundSource.PLAYERS, 1, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(at);
        helper.assertTrue(at.isCanceled(), "Others don't hear the human death sound either");

        var step = new net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity(p, net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.GRASS_STEP),
                net.minecraft.sounds.SoundSource.PLAYERS, 1, 1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(step);
        helper.assertFalse(step.isCanceled(), "Steps still play");
        helper.assertTrue(Math.abs(step.getNewPitch() - Voices.footfall(p).pitch()) < 1e-5, "Steps follow the body's feet");
        dev.primordia.neoforge.form.Forms.set(p, Optional.empty());
        helper.succeed();
    }
}

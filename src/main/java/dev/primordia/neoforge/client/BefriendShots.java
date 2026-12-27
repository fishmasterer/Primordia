package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.social.Display;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.social.Social;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=befriend}: a wild creature from first sight to the touch of heads (docs/befriending.md): it watches, each of its
 * moods, your answers, all through your own eyes, one mood with a bank of earth between you, and its name.
 */
final class BefriendShots {
    private BefriendShots() {}

    private static final int Y = -60, EACH = 90;
    private static final BodyTalk[] MOODS = {BodyTalk.PLAYFUL, BodyTalk.PROUD, BodyTalk.SINGING, BodyTalk.GLOWING, BodyTalk.HUNGRY, BodyTalk.SHY};
    private static CreatureEntity wild;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(TutorialSteps.NONE);
        mc.getToasts().clear();
        var me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Shots: befriending at tick {}", tick, e);
            }
        });
        switch (tick) {
            case 40 -> onServer.accept(BefriendShots::build);
            case 80 -> onServer.accept(p -> Social.setStance(p, true));
            case 104 -> DevShots.shot(mc, "befriend-1-it-sees-you");
            default -> { }
        }
        int n = tick < 140 ? -1 : (tick - 140) / EACH, t = (tick - 140) % EACH;
        if (n >= 0 && n < MOODS.length) {
            BodyTalk mood = MOODS[n];
            String name = "befriend-" + (n + 2) + "-" + mood.name().toLowerCase(java.util.Locale.ROOT);
            if (t == 0) onServer.accept(p -> {
                if (mood == BodyTalk.GLOWING) p.serverLevel().setDayTime(16000);
                if (mood == BodyTalk.HUNGRY) bank(p.serverLevel(), true);
                wild.impress().forTestsMood(wild, mood);
            });
            if (t == 32) DevShots.shot(mc, name);
            if (t == 34 && mood.answer().isPresent()) onServer.accept(p -> Social.useDisplay(p, mood.answer().get()));
            if (t == 58 && mood.answer().isPresent()) DevShots.shot(mc, name + "-answered");
            if (t == EACH - 1) onServer.accept(p -> {
                if (mood == BodyTalk.GLOWING) p.serverLevel().setDayTime(6000);
                if (mood == BodyTalk.HUNGRY) bank(p.serverLevel(), false);
            });
            return;
        }
        switch (tick - 140 - MOODS.length * EACH) {
            case 0 -> onServer.accept(p -> {
                for (int i = 0; i < 8 && wild.impress().active(); i++) {
                    wild.impress().forTestsMood(wild, BodyTalk.PLAYFUL);
                    wild.impress().answer(wild, p, Display.DANCE, 6);
                }
            });
            case 25 -> DevShots.shot(mc, "befriend-8-it-comes");
            case 60 -> DevShots.shot(mc, "befriend-9-it-trusts-you");
            case 110 -> DevShots.shot(mc, "befriend-10-name-it");
            case 114 -> mc.setScreen(null);
            case 150 -> DevShots.shot(mc, "befriend-11-your-own-eyes-again");
            case 160 -> mc.stop();
            default -> { }
        }
    }

    private static Genome body(String preset, long id) {
        Genome g = Presets.ALL.get(preset).apply(new UUID(id, id));
        return GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:lure_light").orElseThrow());
    }

    private static void build(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        p.setGameMode(GameType.ADVENTURE);
        level.setDayTime(6000);
        Forms.set(p, Optional.of(body("starter", 7)));
        p.teleportTo(level, 0.5, Y, 0.5, Set.of(), 0, 8);
        wild = Primordia.CREATURE.get().create(level);
        wild.setGenome(body("hexapod", 11));
        wild.moveTo(0.5, Y, 6.5, 180, 0);
        level.addFreshEntity(wild);
        for (double x : new double[]{-3.5, 4}) { // two more of its kind, which should hang back without a line round them
            CreatureEntity other = Primordia.CREATURE.get().create(level);
            other.setGenome(wild.genome().orElseThrow());
            other.moveTo(x, Y, 7.5, 180, 0);
            level.addFreshEntity(other);
        }
        Minecraft.getInstance().execute(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
    }

    private static void bank(ServerLevel level, boolean there) {
        for (BlockPos b : BlockPos.betweenClosed(-3, Y, 2, 4, Y + 1, 2)) level.setBlock(b, (there ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
    }
}

package dev.primordia.neoforge.client;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.SongPayloads;
import dev.primordia.neoforge.test.JobBodyScene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The song match ({@code -Pshots=song}): a tribe of its own, a second player who is only there on this client, and every screen of a
 * match as the server would open it, at a computer's size and at a phone's.
 */
final class SongShots {
    private SongShots() {}

    static boolean done;
    private static final int START = 280, STEP = 90;
    private static final String[] NAMES = {"1-challenge", "2-timing", "3-wager", "4-match", "5-won", "6-lost"};
    private static final UUID ROWAN = UUID.fromString("5e3f7c1a-0000-4000-8000-000000000001");
    private static volatile BlockPos totem;

    /** {@code t}: ticks since this scene began. True once it is over. */
    static boolean run(Minecraft mc, int t) {
        if (t == 20) {
            mc.setScreen(null);
            server(mc, JobBodyScene::leave);
        }
        if (t == 80) server(mc, p -> totem = JobBodyScene.found(p).orElse(null));
        if (t == 200) server(mc, p -> {
            Forms.set(p, Optional.of(EditorShots.sample()));
            Evolution.set(p, Evolution.get(p).withDna(4000));
            var pack = p.getInventory();
            pack.clearContent();
            ItemStack[] some = {new ItemStack(Items.DIAMOND, 12), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BREAD, 20), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.TORCH, 33), new ItemStack(Items.BONE, 9)};
            for (int i = 0; i < some.length; i++) pack.setItem(i * 5 % 36, some[i]);
        });
        if (t < START) return false;
        if (totem == null || mc.level == null) {
            LogUtils.getLogger().error("Song shots: no tribe to play at");
            return done = true;
        }
        if (t == START) rowan(mc);
        int n = (t - START) / STEP, at = (t - START) % STEP;
        if (n >= NAMES.length * 2) {
            size(mc, 1708, 960, 4);
            mc.setScreen(null);
            PrimordiaClientConfig.SONG_DELAY.set(PrimordiaClientConfig.SONG_DELAY_UNSET);
            return done = true;
        }
        boolean phone = n >= NAMES.length;
        int what = n % NAMES.length;
        if (at == 0) {
            mc.setScreen(null);
            size(mc, phone ? 1708 : 1920, phone ? 960 : 1080, phone ? 4 : 2);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getToasts().clear();
            PrimordiaClientConfig.SONG_DELAY.set(180);
        }
        if (at == 5) show(mc, what);
        if (what == 3 && at == 55) RhythmClient.press(0, 0);
        if (at == STEP - 5) DevShots.shot(mc, "song-" + NAMES[what] + (phone ? "-phone" : ""));
        if (at == STEP - 1) {
            RhythmClient.end(0);
            SongClient.reset();
        }
        return false;
    }

    private static void show(Minecraft mc, int what) {
        List<ItemStack> mine = List.of(new ItemStack(Items.DIAMOND, 6), new ItemStack(Items.BREAD, 5)), theirs = List.of(new ItemStack(Items.GOLDEN_AXE), new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.BONE, 9));
        Score a = new Score(8450, 58, 9, 3, 2, 23, 31), b = new Score(7225, 49, 14, 7, 0, 4, 19), full = new Score(9600, 66, 4, 0, 0, 70, 70);
        int tune = SongMatchRules.Tune.LIVELY.ordinal();
        var calls = SongMatchRules.calls(SongMatchRules.Tune.LIVELY, 7);
        switch (what) {
            case 0 -> SongClient.ask(new SongPayloads.Ask(totem, List.of(new SongPayloads.Near(ROWAN, "Rowan", true, "Reed Tribe"), new SongPayloads.Near(UUID.randomUUID(), "Ash", true, "")), true));
            case 1 -> SongClient.test();
            case 2 -> SongClient.table(new SongPayloads.Table(totem, ROWAN, 3, true, tune, true, new SongPayloads.Side("You", 120, mine, false), new SongPayloads.Side("Rowan", 100, theirs, true)));
            case 3 -> {
                SongClient.scores(new SongPayloads.Scores(true, "You", "Rowan", a, b, 5, calls.size(), tune));
                var x = calls.get(4);
                // The answer is on when the picture is taken.
                RhythmClient.call(new RhythmCallPayload(RhythmCallPayload.MATCH, "Rowan", x, x.level().step, mc.level.getGameTime() + 60 - RhythmRules.answerStart(x, x.level().step), 0, 5, calls.size(), 0, 0, 0, 0, 0, 0, 0));
            }
            case 4 -> SongClient.over(new SongPayloads.Over(totem, 1, ROWAN, "Rowan", full, b, 220, java.util.stream.Stream.concat(mine.stream(), theirs.stream()).toList(), true));
            default -> SongClient.over(new SongPayloads.Over(totem, -1, ROWAN, "Rowan", b, a, 0, List.of(), true));
        }
    }

    /** The other player, on this client only. */
    private static void rowan(Minecraft mc) {
        RemotePlayer r = new RemotePlayer(mc.level, new GameProfile(ROWAN, "Rowan"));
        r.setId(-7001);
        r.moveTo(totem.getX() + 4.5, totem.getY(), totem.getZ() + 0.5);
        mc.level.addEntity(r);
        ClientForms.set(r.getId(), Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(ROWAN)), false, "");
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            try {
                if (p != null) job.accept(p);
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Song shots: a server job failed", e);
            }
        });
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }
}

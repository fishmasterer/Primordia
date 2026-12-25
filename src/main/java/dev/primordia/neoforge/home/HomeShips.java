package dev.primordia.neoforge.home;

import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.voyage.FindTasks;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The crashed ship: three hull plates lie 12 to 30 blocks out, and each one come upon counts for every player within
 * 64 blocks, as a planet wreck's pieces do. With all three found its hatch opens on a chest-only part. Its dead
 * console writes a line about the sky in the journal, and does nothing more until Space.
 */
final class HomeShips {
    private HomeShips() {}

    static void use(ServerPlayer p, HomeFindsWorld.At a) {
        switch (a.work().look()) {
            case PLATE -> plate(p, a);
            case HATCH -> hatch(p, a);
            case CONSOLE -> console(p, a);
            default -> {}
        }
    }

    /** A plate counts for every player near it who hasn't found it, and three pay the task. */
    static void plate(ServerPlayer finder, HomeFindsWorld.At a) {
        ServerLevel level = finder.serverLevel();
        BlockPos pos = a.pos();
        String key = a.find().key();
        int bit = HomeFinds.spotBit(a.work().spot());
        if (HomeFinds.has(HomeFindWork.bits(finder, key), bit)) {
            Notify.bar(finder, Notify.Tone.NOTE, "home_finds.plate.had", HomeFinds.spots(HomeFindWork.bits(finder, key)), HomeFinds.PLATES);
            return;
        }
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !Forms.isEvolved(p) || p.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) > FindTasks.WITH * FindTasks.WITH) continue;
            int bits = HomeFindWork.bits(p, key);
            if (HomeFinds.has(bits, bit)) continue;
            HomeFindWork.mark(p, key, bit);
            int found = HomeFinds.spots(bits | bit);
            if (found >= HomeFinds.PLATES && !HomeFinds.has(bits, HomeFinds.TASK_BIT)) {
                HomeFindWork.mark(p, key, HomeFinds.TASK_BIT);
                Progression.giveDna(p, HomeFinds.SHIP_TASK, "found a crashed ship's plates");
                Notify.bar(p, Notify.Tone.NEWS, "home_finds.plate.all");
            } else Notify.bar(p, Notify.Tone.HINT, "home_finds.plate.found", found, HomeFinds.PLATES);
            HomeFindsWorld.showSoon(p, a);
        }
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.7f);
    }

    static void hatch(ServerPlayer p, HomeFindsWorld.At a) {
        String key = a.find().key();
        int bits = HomeFindWork.bits(p, key);
        if (!HomeFinds.has(bits, HomeFinds.TASK_BIT)) {
            Notify.bar(p, Notify.Tone.HINT, "home_finds.hatch.shut", HomeFinds.spots(bits), HomeFinds.PLATES);
            return;
        }
        if (HomeFinds.has(bits, HomeFinds.SHARE_BIT)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.hatch.empty");
            return;
        }
        HomeFindWork.mark(p, key, HomeFinds.SHARE_BIT);
        HomeFindWork.givePart(p, p.serverLevel(), a.pos(), key, true);
        p.serverLevel().playSound(null, a.pos(), SoundEvents.VAULT_OPEN_SHUTTER, SoundSource.BLOCKS, 1f, 0.9f);
        p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, a.pos().getX() + 0.5, a.pos().getY() + 1, a.pos().getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.05);
    }

    /** One of three lines about the sky, the same for the same player at the same wreck. */
    static void console(ServerPlayer p, HomeFindsWorld.At a) {
        String key = a.find().key();
        int line = HomeFinds.consoleLine(HomeFinds.shareSeed(p.serverLevel().getSeed(), key + "#console", p.getUUID()));
        if (!HomeFinds.has(HomeFindWork.bits(p, key), HomeFinds.CONSOLE_BIT)) {
            HomeFindWork.mark(p, key, HomeFinds.CONSOLE_BIT);
            Notify.news(p, Notify.Tone.NEWS, "home_finds.console." + line);
            p.serverLevel().playSound(null, a.pos(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.BLOCKS, 0.5f, 0.6f);
        } else Notify.bar(p, Notify.Tone.NOTE, "home_finds.console." + line);
        star(p, key);
    }

    /**
     * Once the team flies, the console charts the nearest star the team hasn't, once a team for each wreck, with no
     * first-charter credit and no credits (Galaxies.revealNearest, as the Ender Dragon's star).
     */
    static void star(ServerPlayer p, String key) {
        if (!dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.stage.Stages.current(p))) return;
        java.util.UUID team = dev.primordia.neoforge.voyage.Voyage.town(p).map(dev.primordia.core.civ.Town::id).orElse(p.getUUID());
        var data = HomeFindWork.data(p.server);
        if (HomeFinds.has(data.get().find(key).tribe(team), HomeFinds.STAR_BIT)) return;
        data.update(b -> b.markTribe(key, team, HomeFinds.STAR_BIT));
        dev.primordia.neoforge.voyage.Galaxies.revealNearest(p).ifPresentOrElse(
                s -> Notify.news(p, Notify.Tone.NEWS, "home_finds.console.star", s.name()),
                () -> Notify.bar(p, Notify.Tone.NOTE, "home_finds.console.no_star"));
    }
}

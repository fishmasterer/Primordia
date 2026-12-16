package dev.primordia.neoforge.progress;

import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.Instincts;
import dev.primordia.core.progress.Instincts.Kind;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Daily Instincts on the server (0.14.0): today's three tasks, their progress and rewards. Kept in the player's
 * persisted data, so they survive relogs and deaths; a new world day brings three new ones. Rules live in
 * {@link Instincts}.
 */
public final class DailyInstincts {
    private DailyInstincts() {}

    static final String TAG = "primordia_instincts";

    /** One instinct today: its kind, progress and whether it has paid out. */
    public record Today(Kind kind, int have, boolean done) {}

    private static CompoundTag root(Player p) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!p.getPersistentData().contains(Player.PERSISTED_NBT_TAG)) p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        return persisted;
    }

    /** Today's instincts, rolling new ones on a new day. */
    public static List<Today> today(ServerPlayer p) {
        long day = WorldClock.day(p.server);
        CompoundTag t = root(p).getCompound(TAG);
        if (!t.contains("day") || t.getLong("day") != day) {
            t = new CompoundTag();
            t.putLong("day", day);
            ListTag kinds = new ListTag();
            for (Kind k : Instincts.pick(day, p.getUUID().getMostSignificantBits(), Evolution.get(p).level(),
                    dev.primordia.neoforge.form.Forms.diet(p))) kinds.add(StringTag.valueOf(k.name()));
            t.put("kinds", kinds);
            t.putIntArray("have", new int[kinds.size()]);
            root(p).put(TAG, t);
        }
        List<Today> out = new ArrayList<>();
        ListTag kinds = t.getList("kinds", Tag.TAG_STRING);
        int[] have = t.getIntArray("have");
        for (int i = 0; i < kinds.size(); i++) {
            Kind k = Kind.parse(kinds.getString(i));
            if (k == null) continue;
            int h = i < have.length ? have[i] : 0;
            out.add(new Today(k, Math.min(h, k.target), h >= k.target));
        }
        return out;
    }

    /** Counts one step toward today's instinct of this kind, paying out when it is reached. */
    public static void record(ServerPlayer p, Kind kind) {
        if (!LoopGoals.inCreatureStage(p)) return;
        List<Today> list = today(p);
        CompoundTag t = root(p).getCompound(TAG);
        int[] have = t.getIntArray("have");
        boolean changed = false;
        for (int i = 0; i < list.size() && i < have.length; i++) {
            if (list.get(i).kind() != kind || have[i] >= kind.target) continue;
            have[i]++;
            changed = true;
            if (have[i] >= kind.target) {
                int bonded = LoopGoals.bondedCount(p);
                p.displayClientMessage(Component.literal("Instinct done: " + kind.text()).withStyle(ChatFormatting.GREEN), false);
                Progression.giveDna(p, Instincts.instinctDna(bonded), "instinct");
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.6f);
            }
        }
        if (!changed) return;
        t.putIntArray("have", have);
        boolean all = true;
        for (int i = 0; i < list.size(); i++) if (have[i] < list.get(i).kind().target) all = false;
        if (all && !t.getBoolean("rewarded")) {
            t.putBoolean("rewarded", true);
            allDone(p);
        }
        root(p).put(TAG, t);
    }

    /** All three done: a Genetic Sample of a part you can't get otherwise today, or DNA if you have them all. */
    static void allDone(ServerPlayer p) {
        var unlocked = Evolution.get(p).unlockedParts();
        List<String> locked = new ArrayList<>();
        for (PartDefinition d : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule.Type ty = d.unlock().type();
            if ((ty == UnlockRule.Type.FOSSIL || ty == UnlockRule.Type.LOOT) && !unlocked.contains(d.id())) locked.add(d.id());
        }
        locked.sort(null);
        if (locked.isEmpty()) {
            Progression.giveDna(p, Instincts.ALL_DONE_DNA, "all instincts");
        } else {
            ItemStack sample = GeneticSampleItem.of(locked.get(p.getRandom().nextInt(locked.size())));
            if (!p.getInventory().add(sample)) p.drop(sample, false);
        }
        p.sendSystemMessage(Component.literal("All of today's instincts done! ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(locked.isEmpty() ? "+" + Instincts.ALL_DONE_DNA + " DNA." : "You found a Genetic Sample.")
                        .withStyle(ChatFormatting.GRAY)));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.2f);
    }

    /** Today's instincts as tracker lines (done ones included, so you see your progress). */
    public static List<CreatureGoals.Goal> lines(ServerPlayer p) {
        if (!LoopGoals.inCreatureStage(p)) return List.of();
        List<CreatureGoals.Goal> out = new ArrayList<>();
        for (Today t : today(p)) out.add(new CreatureGoals.Goal(t.kind().text(), t.have(), t.kind().target));
        return out;
    }

    /** True at night in a world with a day cycle (hunting and impressing pay more). */
    public static boolean night(ServerPlayer p) {
        return p.serverLevel().dimensionType().hasSkyLight() && p.serverLevel().isNight();
    }

    /** Test hook: forget today's instincts so the next call rolls them again. */
    public static void clear(ServerPlayer p) {
        root(p).remove(TAG);
    }
}

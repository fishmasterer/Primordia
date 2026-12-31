package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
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
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Daily Instincts on the server (0.14.0): today's three tasks, their progress and rewards. Kept in the player's
 * persisted data, so they survive relogs and deaths; a new world day brings three new ones. Rules live in
 * {@link Instincts}. Since 0.18 they pay real DNA, one can be rerolled a day (the swap link on the journal's You page, the
 * chat button or {@code /instinct reroll <n>}), and they keep running in the Tribe stage with tribe tasks.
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

    /** True while instincts run: the Creature stage, and the Tribe stage since 0.18. */
    public static boolean active(ServerPlayer p) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p) || dev.primordia.neoforge.stage.Stages.isSpawnling(p)) return false;
        return LoopGoals.inCreatureStage(p) || tribeStage(p);
    }

    static boolean tribeStage(ServerPlayer p) {
        return dev.primordia.core.stage.Stage.TRIBE.equals(dev.primordia.neoforge.stage.Stages.current(p));
    }

    private static dev.primordia.core.dwell.Dwelling born(ServerPlayer p) {
        return dev.primordia.neoforge.dwell.PlayerElements.body(p).born();
    }

    /** Every two seconds: whether they have gone far enough from every Nest of theirs, when today asks for it. */
    public static void roam(ServerPlayer p) {
        if (!active(p) || today(p).stream().noneMatch(t -> t.kind() == Kind.ROAM && !t.done())) return;
        var nest = dev.primordia.neoforge.nest.NestLedger.nearest(p);
        if (nest.isEmpty() || !nest.get().dimension().equals(p.level().dimension())) return;
        double dx = nest.get().pos().getX() + 0.5 - p.getX(), dz = nest.get().pos().getZ() + 0.5 - p.getZ();
        if (dx * dx + dz * dz >= (double) Instincts.ROAM_BLOCKS * Instincts.ROAM_BLOCKS) record(p, Kind.ROAM);
    }

    private static List<Kind> roll(ServerPlayer p, long day, boolean tribe) {
        var diet = dev.primordia.neoforge.form.Forms.diet(p);
        long seed = p.getUUID().getMostSignificantBits();
        return tribe ? Instincts.pickTribe(day, seed, diet, dev.primordia.neoforge.tribe.Tribes.leadsTribe(p), born(p))
                : Instincts.pick(day, seed, Evolution.get(p).level(), diet, born(p));
    }

    /** Today's instincts, rolling new ones on a new day (or when the player moves into the Tribe stage). */
    public static List<Today> today(ServerPlayer p) {
        long day = WorldClock.day(p.server);
        boolean tribe = tribeStage(p);
        CompoundTag t = root(p).getCompound(TAG);
        if (!t.contains("day") || t.getLong("day") != day || t.getBoolean("tribe") != tribe) {
            t = new CompoundTag();
            t.putLong("day", day);
            t.putBoolean("tribe", tribe);
            ListTag kinds = new ListTag();
            for (Kind k : roll(p, day, tribe)) kinds.add(StringTag.valueOf(k.name()));
            t.put("kinds", kinds);
            t.putIntArray("have", new int[kinds.size()]);
            root(p).put(TAG, t);
            if (active(p)) Notify.news(p, morningLine(t));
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

    /** A new day's instincts in one line above the hotbar: the tracker and the Journal hold the list itself. */
    static net.minecraft.network.chat.MutableComponent morningLine(CompoundTag t) {
        return Notify.text("progress.daily_instincts.new_today", t.getList("kinds", Tag.TAG_STRING).size(), Instincts.INSTINCT_DNA)
                .withStyle(ChatFormatting.GOLD);
    }

    /** Today's list, one line each, with a button to reroll each unfinished one while a reroll is left. */
    static List<Component> listLines(CompoundTag t) {
        ListTag kinds = t.getList("kinds", Tag.TAG_STRING);
        int[] have = t.getIntArray("have");
        boolean canReroll = t.getInt("rerolls") < Instincts.REROLLS_PER_DAY;
        List<Component> out = new ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) {
            Kind k = Kind.parse(kinds.getString(i));
            if (k == null) continue;
            boolean done = i < have.length && have[i] >= k.target;
            var line = Notify.text("progress.daily_instincts.msg", (done ? "\u2714 " : "\u2022 "), k.text())
                    .withStyle(done ? ChatFormatting.GREEN : ChatFormatting.WHITE);
            if (canReroll && !done) {
                int n = i + 1;
                line.append(Notify.text("progress.daily_instincts.reroll").withStyle(st -> st.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/instinct reroll " + n))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                Notify.text("progress.daily_instincts.swap_this_one_for")))));
            }
            out.add(line);
        }
        return out;
    }

    /** Why a reroll was refused, or empty if it went through. {@code index} counts from 0. */
    public static java.util.Optional<String> reroll(ServerPlayer p, int index) {
        if (!active(p)) return java.util.Optional.of("You have no instincts right now.");
        List<Today> list = today(p);
        CompoundTag t = root(p).getCompound(TAG);
        if (t.getInt("rerolls") >= Instincts.REROLLS_PER_DAY) return java.util.Optional.of("You've used today's reroll.");
        if (index < 0 || index >= list.size()) return java.util.Optional.of("Pick an instinct from 1 to " + list.size() + ".");
        Today old = list.get(index);
        if (old.done()) return java.util.Optional.of("That instinct is already done.");
        long day = WorldClock.day(p.server);
        boolean tribe = t.getBoolean("tribe");
        Kind next = Instincts.reroll(list.stream().map(Today::kind).toList(), old.kind(), day, p.getUUID().getMostSignificantBits(),
                Evolution.get(p).level(), dev.primordia.neoforge.form.Forms.diet(p), tribe, dev.primordia.neoforge.tribe.Tribes.leadsTribe(p), born(p));
        if (next == null) return java.util.Optional.of("There's nothing else to swap it for.");
        ListTag kinds = t.getList("kinds", Tag.TAG_STRING);
        kinds.set(index, StringTag.valueOf(next.name()));
        int[] have = t.getIntArray("have");
        if (index < have.length) have[index] = 0;
        t.putIntArray("have", have);
        t.putInt("rerolls", t.getInt("rerolls") + 1);
        root(p).put(TAG, t);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("progress.daily_instincts.instinct_swapped").withStyle(ChatFormatting.GOLD)
                .append(Notify.text("progress.daily_instincts.msg_2", old.kind().text(), next.text()).withStyle(ChatFormatting.GRAY)));
        return java.util.Optional.empty();
    }

    /** Registers {@code /instinct} (anyone): lists today's instincts, or rerolls one. */
    public static void registerCommand(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("instinct")
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!active(p)) {
                        c.getSource().sendFailure(Notify.text("progress.daily_instincts.have_no_instincts_right"));
                        return 0;
                    }
                    today(p);
                    Notify.Readout card = Notify.readout("journal", Notify.text("progress.daily_instincts.today_instincts_dna_each", Instincts.INSTINCT_DNA));
                    listLines(root(p).getCompound(TAG)).forEach(card::line);
                    card.send(p);
                    return 1;
                })
                .then(net.minecraft.commands.Commands.literal("reroll")
                        .then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, Instincts.PER_DAY))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    var no = reroll(p, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n") - 1);
                                    no.ifPresent(m -> c.getSource().sendFailure(Component.literal(m)));
                                    return no.isEmpty() ? 1 : 0;
                                }))));
    }

    /** Counts one step toward today's instinct of this kind, paying out when it is reached. */
    public static void record(ServerPlayer p, Kind kind) {
        if (!active(p) || dev.primordia.neoforge.arena.TestFights.in(p)) return;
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
                Notify.news(p, Notify.Tone.NEWS, "progress.daily_instincts.instinct_done", kind.text());
                Progression.giveDna(p, Instincts.instinctDna(bonded), "instinct");
                p.playNotifySound(PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 1.6f);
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
            if ((ty == UnlockRule.Type.FOSSIL || ty == UnlockRule.Type.LOOT || ty == UnlockRule.Type.REFINE) && !unlocked.contains(d.id())
                    && dev.primordia.core.part.PartTiers.onFind(dev.primordia.core.part.PartTiers.baseOf(d.id()), unlocked, PartDataLoader.INSTANCE).filter(d.id()::equals).isPresent()) locked.add(d.id());
        }
        locked.sort(null);
        if (locked.isEmpty()) {
            Progression.giveDna(p, Instincts.ALL_DONE_DNA, "all instincts");
        } else {
            Samples.give(p, locked.get(p.getRandom().nextInt(locked.size())), null);
        }
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("progress.daily_instincts.all_today_instincts_done").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(locked.isEmpty() ? "+" + Instincts.ALL_DONE_DNA + " DNA." : "A new part is in your editor.")
                        .withStyle(ChatFormatting.GRAY)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 0.7f, 1.2f);
    }

    /** Today's instincts as tracker lines (done ones included, so you see your progress). */
    public static List<CreatureGoals.Goal> lines(ServerPlayer p) {
        if (!active(p)) return List.of();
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

    /** For game tests: puts this kind first among today's, not yet done. */
    public static void forTestsGive(ServerPlayer p, Kind kind) {
        today(p);
        CompoundTag t = root(p).getCompound(TAG);
        t.getList("kinds", Tag.TAG_STRING).set(0, StringTag.valueOf(kind.name()));
        int[] have = t.getIntArray("have");
        have[0] = 0;
        t.putIntArray("have", have);
    }
}

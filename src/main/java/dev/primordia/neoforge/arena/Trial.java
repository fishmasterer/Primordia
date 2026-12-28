package dev.primordia.neoforge.arena;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.crown.TrialRules;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.core.social.Taste;
import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.BefriendPayload;
import dev.primordia.neoforge.network.BodyTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.social.ImpressEncounter;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An apex being befriended in its arena ({@link TrialRules} has the numbers). It tests one player at a time with its own attacks, turns to
 * them and shows a row of moods. Every row answered without a slip wins trust, every blow that lands costs some.
 */
public final class Trial {
    private enum Part { BOUT, TURN, ASK }

    private final Arena arena;
    private final TrialRules.Trial rules;
    private Part part = Part.BOUT;
    /** Ticks since that began, or since it showed the mood it shows now. Below 0 between two moods. */
    private int ticks;
    @Nullable private UUID tested;
    /** The rows each has answered without a slip. */
    private final Map<UUID, Integer> rows = new HashMap<>();
    private double trust;
    private int failed, gifts;

    /** The attacks of this bout, and the count of its moves when they were last looked at. */
    private int attacks, seen;
    /** The move that landed last, so that one counts once, and when somebody last held one off. */
    private int landed = -1;
    private final Map<UUID, Integer> bracedAt = new HashMap<>();

    @Nullable private Display asked;
    private int answered;
    private double qualities;

    Trial(Arena arena, TrialRules.Trial rules) {
        this.arena = arena;
        this.rules = rules;
        for (ServerPlayer p : arena.players()) if (!Social.inStance(p)) Social.setStance(p, true); // the keys that answer it work at once
    }

    /** The one a player stands in now, or null. */
    @Nullable
    public static Trial of(ServerPlayer p) {
        if (!ArenaLevel.is(p.level())) return null;
        Arena a = Arenas.of(p);
        return a == null || a.phase != Arena.Phase.FIGHT ? null : a.trial();
    }

    @Nullable
    public CreatureEntity apex() { return arena.apex(); }

    /** How much it trusts them, from 0 to 1. */
    public double trust() { return Math.min(1, trust / rules.goal(arena.group)); }

    /** The same as the screen shows it. */
    public int shown() { return (int) Math.round(trust() * SocialRules.RAPPORT_GOAL); }

    /** The rows failed running, as the screen counts them: with none of its marks left, the next one is the last. */
    public int misses() { return Math.max(0, failed - (rules.patience() - SocialRules.MAX_MISSES)); }

    /** What it wishes to see now, or null. */
    @Nullable
    public Display asks() { return part == Part.ASK && ticks >= 0 ? asked : null; }

    /** Whether it is attacking now, and not waiting for an answer. */
    public boolean fights() { return part == Part.BOUT; }

    /** Whether it may attack somebody: only the one it tests, and only during a bout. */
    public boolean tests(LivingEntity e) { return part == Part.BOUT && e.getUUID().equals(tested); }

    /** Whether a player had a real part in it. */
    boolean hadPart(ServerPlayer p) {
        return ArenaRules.shared(rows.getOrDefault(p.getUUID(), 0), rows.values().stream().mapToInt(i -> i).sum(), arena.group);
    }

    // ---- its course -------------------------------------------------------------------------------------------

    /** Every tick of the challenge. */
    void tick() {
        CreatureEntity apex = apex();
        if (apex == null) return;
        ServerPlayer p = tested();
        if (p == null || Forms.isDowned(p)) {
            if (p != null) lose(TrialRules.DOWN);
            tested = null;
            if (!next()) {
                quiet(apex);
                return;
            }
            bout(apex);
            p = tested();
        }
        ticks++;
        switch (part) {
            case BOUT -> attacks(apex, p);
            case TURN -> turns(apex, p);
            case ASK -> asks(apex, p);
        }
        if (arena.ticks % 10 == 0) sync(apex);
    }

    @Nullable
    private ServerPlayer tested() {
        for (ServerPlayer p : arena.players()) if (p.getUUID().equals(tested)) return p;
        return null;
    }

    /** Chooses who comes next: each in turn, of those on their feet. False if there is nobody. */
    private boolean next() {
        List<ServerPlayer> up = arena.players().stream().filter(p -> !Forms.isDowned(p) && !p.isSpectator()).toList();
        if (up.isEmpty()) return false;
        int last = -1;
        for (int i = 0; i < up.size(); i++) if (up.get(i).getUUID().equals(tested)) last = i;
        tested = up.get((last + 1) % up.size()).getUUID();
        return true;
    }

    private void to(Part next) {
        part = next;
        ticks = 0;
    }

    private void bout(CreatureEntity apex) {
        to(Part.BOUT);
        attacks = 0;
        seen = apex.brain().made();
        show(apex, null);
        apex.calm(0);
        ServerPlayer p = tested();
        if (arena.group > 1 && p != null) for (ServerPlayer o : arena.players()) Notify.bar(o, Notify.Tone.HINT, "progress.arena.trial.tests", p.getDisplayName());
    }

    private void attacks(CreatureEntity apex, ServerPlayer p) {
        var brain = apex.brain();
        if (brain.made() != seen) {
            seen = brain.made();
            if (brain.lastWhy() != BossMoves.Why.PHASE) attacks++;
        }
        boolean over = TrialRules.over(ticks, attacks, rules.attacks());
        if (attacks == 0 && ticks % TrialRules.HIDDEN == 0) Notify.bar(p, Notify.Tone.HINT, "progress.arena.trial.hidden");
        if (over && !apex.midMove()) {
            to(Part.TURN);
            quiet(apex);
        } else if (!over && ticks % 10 == 0 && arena.apexSees() && apex.getTarget() != p && apex.canAttack(p)) apex.setTarget(p);
    }

    /** It lets them be, for as long as this is called. */
    private void quiet(CreatureEntity apex) {
        if (!apex.isCalm()) apex.calm(20 * 60);
    }

    private static double gap(CreatureEntity apex, ServerPlayer p) { return apex.distanceTo(p) - (apex.getBbWidth() + p.getBbWidth()) / 2; }

    private static boolean sees(CreatureEntity apex, ServerPlayer p) {
        return gap(apex, p) <= TrialRules.SEES && apex.getSensing().hasLineOfSight(p);
    }

    private void turns(CreatureEntity apex, ServerPlayer p) {
        quiet(apex);
        apex.getLookControl().setLookAt(p);
        if (ticks < TrialRules.TURN_MOST && !(sees(apex, p) && gap(apex, p) <= TrialRules.NEARS)) {
            if (ticks % 10 == 1) apex.getNavigation().moveTo(p, 0.8);
            return;
        }
        apex.getNavigation().stop();
        if (ticks < TrialRules.TURN) return;
        to(Part.ASK);
        answered = 0;
        qualities = 0;
        ask(apex, p);
    }

    private void ask(CreatureEntity apex, ServerPlayer p) {
        Map<Display, Integer> can = new EnumMap<>(Display.class);
        for (Display d : Display.values()) can.put(d, Social.power(p, d));
        asked = TrialRules.asks(can, asked, new java.util.Random(apex.getRandom().nextLong()));
        ticks = 0;
        Voices.ask(apex, Optional.of(asked));
        show(apex, asked);
    }

    private void asks(CreatureEntity apex, ServerPlayer p) {
        quiet(apex);
        apex.getNavigation().stop();
        apex.getLookControl().setLookAt(p);
        if (ticks == 0) ask(apex, p); // the pause is over
        else if (ticks >= rules.ticks()) slip(apex, p);
    }

    /** A display key of somebody who stands in it. */
    public void answer(ServerPlayer p, Display d, int power) {
        CreatureEntity apex = apex();
        if (apex == null || asks() == null) return;
        if (!p.getUUID().equals(tested)) {
            ServerPlayer it = tested();
            if (it != null) Notify.bar(p, Notify.Tone.NOTE, "progress.arena.trial.other", it.getDisplayName());
            return;
        }
        if (!sees(apex, p)) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.arena.trial.unseen");
            return;
        }
        if (d != asked) {
            slip(apex, p);
            return;
        }
        qualities += TrialRules.quality(power, ImpressEncounter.taste(apex).power());
        answered++;
        Net.send(p, new BefriendPayload(apex.getId(), BefriendPayload.RIGHT));
        arena.level().playSound(null, apex.blockPosition(), PrimordiaSounds.IMPRESSED.get(), apex.getSoundSource(), 0.6f, 1 + (float) trust() / 2);
        arena.level().sendParticles(Motes.BOND.type(), apex.getX(), apex.getY() + apex.getBbHeight() + 0.3, apex.getZ(), 2, 0.2, 0.1, 0.2, 0);
        if (answered < rules.moods()) {
            show(apex, null);
            ticks = -TrialRules.PAUSE;
            return;
        }
        failed = 0;
        rows.merge(p.getUUID(), 1, Integer::sum);
        Voices.say(apex, Utterance.HAPPY);
        gain(apex, p, TrialRules.row(qualities, rules.moods(), attacks, rules.attacks()));
        if (arena.phase == Arena.Phase.FIGHT) after(apex);
    }

    /** A wrong answer, or none in time: the row is lost. */
    private void slip(CreatureEntity apex, ServerPlayer p) {
        failed++;
        lose(TrialRules.SLIP);
        Net.send(p, new BefriendPayload(apex.getId(), BefriendPayload.WRONG));
        Voices.say(apex, Utterance.ANNOYED);
        if (failed >= rules.patience()) {
            end();
            Challenges.bored(arena);
        } else after(apex);
    }

    private void after(CreatureEntity apex) {
        next();
        bout(apex);
        sync(apex);
    }

    /** Its favourite food, between two bouts. True if it was taken. */
    public boolean fed(ServerPlayer p, ItemStack stack) {
        CreatureEntity apex = apex();
        if (apex == null || part == Part.BOUT || gifts >= SocialRules.MAX_FOOD_GIFTS) return false;
        Taste taste = ImpressEncounter.taste(apex);
        if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(taste.food())) return false;
        stack.consume(1, p);
        gifts++;
        Voices.say(apex, Utterance.EAT);
        gain(apex, p, TrialRules.FOOD);
        return true;
    }

    private void gain(CreatureEntity apex, ServerPlayer p, double more) {
        trust += more;
        if (trust < rules.goal(arena.group)) {
            sync(apex);
            return;
        }
        end();
        Social.impressed(p, apex);
        Challenges.befriended(arena);
        apex.talk(BodyTalk.TOUCH, BodyTalk.TOUCH_TICKS);
        Net.near(p, new BodyTalkPayload(p.getId(), BodyTalk.TOUCH.ordinal(), BodyTalk.TOUCH_TICKS));
        Net.send(p, new BefriendPayload(apex.getId(), BefriendPayload.TRUST, apex.speciesName(), "", ""));
    }

    private void lose(double less) { trust = Math.max(0, trust - less); }

    // ---- its blows --------------------------------------------------------------------------------------------

    /** Somebody held its blow off with a brace or a shield. What still came through costs no trust. */
    public void braced(LivingEntity by) { bracedAt.put(by.getUUID(), arena.time()); }

    /** A blow of its landed on a player. One move costs trust once, however often it strikes. */
    void hit(ServerPlayer p) {
        CreatureEntity apex = apex();
        if (apex == null || landed == apex.brain().made() || bracedAt.getOrDefault(p.getUUID(), -9) >= arena.time() - 1) return;
        landed = apex.brain().made();
        var move = apex.brain().lastMove();
        lose(move != null && move.weight != MoveRules.Weight.LIGHT ? TrialRules.HEAVY : TrialRules.LIGHT);
        Notify.bar(p, Notify.Tone.NOTE, "progress.arena.trial.hit");
        sync(apex);
    }

    // ---- what they see ----------------------------------------------------------------------------------------

    /** Its body shows a mood, or none. */
    private void show(CreatureEntity apex, @Nullable Display d) {
        apex.talk(d == null ? BodyTalk.NONE : BodyTalk.mood(d), 0);
        sync(apex);
    }

    private void sync(CreatureEntity apex) {
        Display d = asks();
        apex.setImpressDisplay(d == null ? ItemStack.EMPTY : ImpressEncounter.icon(new Taste.Wish(Optional.of(d)), ImpressEncounter.taste(apex)), shown());
    }

    /** It is over, however it went. */
    void end() {
        CreatureEntity apex = apex();
        if (apex == null) return;
        apex.setImpressDisplay(ItemStack.EMPTY, -1);
        apex.talk(BodyTalk.NONE, 0);
        apex.calm(0);
    }

    /** For tests: straight on to the row of moods, as after a bout with every attack. */
    public void forTestsAsk() {
        attacks = rules.attacks();
        to(Part.ASK);
        answered = 0;
        qualities = 0;
        ask(apex(), tested());
    }

    /** For tests: the pause between two moods is over. */
    public void forTestsNext() { ask(apex(), tested()); }

    /** For tests: this bout has gone on for so long. */
    public void forTestsBout(int ticks) {
        this.ticks = ticks;
        tick();
    }
}

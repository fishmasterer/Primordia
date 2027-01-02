package dev.primordia.neoforge.client;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.EarthThrow;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.MoveKeys;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.MovePower;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.MoveKeysPayload;
import dev.primordia.neoforge.network.PutMovePayload;
import dev.primordia.neoforge.network.SetStancePayload;
import dev.primordia.neoforge.network.UseAbilityPayload;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The player's moves and the six keys they are on ({@link MoveKeys}): which set is out, what each key does now, and what a move is called,
 * looks like and says of itself. A tap of the stance key takes out the next set that has something in it, and holding it opens the
 * {@link MovesScreen}. The third set is the social stance, whose displays have their own keys.
 */
public final class Moves {
    private Moves() {}

    /** By {@link MoveKeys}' numbers: ` R G over Z X C. */
    static final KeyMapping[] KEYS = {PlayerFormClient.APEX_MOVE, PlayerFormClient.STYLE_ABILITY, PlayerFormClient.GLOW,
            PlayerFormClient.ABILITY[0], PlayerFormClient.ABILITY[1], PlayerFormClient.ABILITY[2]};
    /** The number the social stance has among the sets. */
    static final int SOCIAL = MoveKeys.SETS;
    /** Ticks the stance key is held for the page to open. */
    private static final int HOLD = 7;
    private static final String[] SLOTS = {MoveKeys.LUNGE, MoveKeys.ROAR, MoveKeys.THIRD, MoveKeys.SHOT};

    static MoveKeys keys = MoveKeys.NONE;
    private static int out;
    private static int held = -1;
    /** Client guess of when the play-style ability may be used again. */
    private static long styleUntil;

    public static void told(MoveKeysPayload msg) {
        MoveKeys is = new MoveKeys(msg.fight(), msg.explore(), Set.of());
        boolean same = is.equals(keys);
        keys = is;
        if (!filled(out)) out = MoveKeys.FIGHT;
        if (Minecraft.getInstance().screen instanceof MovesScreen s) s.told(same);
    }

    static void clear() {
        keys = MoveKeys.NONE;
        out = MoveKeys.FIGHT;
        held = -1;
        styleUntil = 0;
        onBlock = null;
    }

    static void styleRests(long until) { styleUntil = until; }

    // ---- the sets ---------------------------------------------------------------------------------------------------

    /** The set that is out. */
    static int set() { return ClientState.socialStance ? SOCIAL : out; }

    /** Whether a set has a move in it that works now. */
    private static boolean filled(int set) { return set == MoveKeys.FIGHT || set == SOCIAL || keys.set(set).stream().anyMatch(Moves::has); }

    private static int after(int set) {
        do set = (set + 1) % (SOCIAL + 1); while (!filled(set));
        return set;
    }

    static String setName(int set) { return Tidepool.tr("moves.set." + (set == SOCIAL ? "social" : set == MoveKeys.EXPLORE ? "explore" : "fight")); }

    static String nextName() { return setName(after(set())); }

    static String glyphOf(int set) { return set == SOCIAL ? "stance_social" : set == MoveKeys.EXPLORE ? "stance_explore" : "stance_combat"; }

    static String nextGlyph() { return glyphOf(after(set())); }

    static void next() {
        if (ClientForms.self().isEmpty()) return;
        boolean was = ClientState.socialStance;
        int to = after(set());
        ClientState.socialStance = to == SOCIAL;
        if (to != SOCIAL) {
            out = to;
            // What is fired is on no key of this set, so nothing here would say that it is on.
            if (ShotClient.on() && keys.keyOf(to, MoveKeys.SHOT) < 0) ShotClient.toggle(Minecraft.getInstance());
        }
        if (was != ClientState.socialStance) PacketDistributor.sendToServer(new SetStancePayload(ClientState.socialStance));
    }

    /** The stance key, once a tick with no screen open. */
    static void stance(Minecraft mc) {
        var key = PlayerFormClient.STANCE;
        boolean fresh = false;
        while (key.consumeClick()) {
            if (fresh) PlayerFormClient.toggleStance(); // two taps in a tick
            fresh = true;
        }
        if (Stages.isSpawnling(mc.player) || ClientForms.self().isEmpty()) {
            held = -1;
            if (fresh) PlayerFormClient.toggleStance();
            return;
        }
        if (fresh && held < 0) held = 0;
        if (held < 0) return;
        if (key.isDown()) {
            if (++held < HOLD) return;
            held = -1;
            open();
            return;
        }
        held = -1;
        PlayerFormClient.toggleStance();
    }

    static void open() {
        if (ClientForms.self().isPresent() && !Stages.isSpawnling(Minecraft.getInstance().player)) Minecraft.getInstance().setScreen(new MovesScreen());
    }

    static void put(int set, int key, String move) { PacketDistributor.sendToServer(new PutMovePayload(set, key, move)); }

    // ---- the keys ---------------------------------------------------------------------------------------------------

    /** The move a key has in the set that is out, or "" (also in the social stance, and for one the body has lost). */
    static String on(int key) {
        if (ClientState.socialStance) return "";
        String m = keys.set(out).get(key);
        return has(m) ? m : "";
    }

    /** The button a move is on now, or on in the other set; null with none. */
    @Nullable
    static KeyMapping keyOf(String move) {
        int k = keys.keyOf(out, move);
        if (k < 0) k = keys.keyOf(1 - out, move);
        return k < 0 ? null : KEYS[k];
    }

    /** Presses of the six keys, once a tick with no screen open, outside songs and the social stance. */
    static void keys(Minecraft mc) {
        for (int i = 0; i < KEYS.length; i++) while (KEYS[i].consumeClick()) press(mc, i, false);
    }

    /** {@code wheel}: from the action wheel, where nothing can be held. */
    static void press(Minecraft mc, int key, boolean wheel) {
        String m = on(key);
        if (m.isEmpty() || mc.level == null || ShipPowerClient.aboard() && (apex(m) != null || mob(m) != null)) return;
        long now = mc.level.getGameTime();
        KeyLearning.pressed(lesson(m), now);
        ApexMove a = apex(m);
        MobPower b = mob(m);
        if (a != null) ApexMoveClient.use(a);
        else if (b != null) MobPowerClient.use(b, wheel ? null : KEYS[key]);
        else if (m.equals(MoveKeys.HEAVY)) PlayerFormClient.useHeavy();
        else if (m.equals(MoveKeys.STYLE)) PlayerFormClient.useStyleAbility();
        else if (m.equals(MoveKeys.HELPER)) GearClient.useHelper();
        else {
            int i = slot(m);
            ActiveAbility ability = ActiveAbility.slot(i, PlayerFormClient.selfAbilities()).orElse(null);
            if (ability == null || i == ShotClient.KEY && ShotClient.toggle(mc)) return; // ranged mode: attack fires and use aims
            if (ability.cooldownLeft(PlayerFormClient.lastUsed[i], now) == 0) PlayerFormClient.lastUsed[i] = now;
            PacketDistributor.sendToServer(new UseAbilityPayload(i));
        }
    }

    /** Which of the names {@link KeyLearning} teaches is this move's. */
    private static int lesson(String m) {
        int i = slot(m);
        return i >= 0 ? i : apex(m) != null ? 10 : mob(m) != null ? 11 : m.equals(MoveKeys.HEAVY) ? 8 : 9;
    }

    // ---- what a move is ---------------------------------------------------------------------------------------------

    /** The ability's number, or -1 for a move that isn't one. */
    private static int slot(String m) {
        for (int i = 0; i < SLOTS.length; i++) if (SLOTS[i].equals(m)) return i;
        return -1;
    }

    @Nullable
    private static ActiveAbility ability(String m) {
        int i = slot(m);
        return i < 0 ? null : ActiveAbility.slot(i, PlayerFormClient.selfAbilities()).orElse(null);
    }

    @Nullable
    static ApexMove apex(String m) {
        if (m.startsWith(MoveKeys.APEX)) for (ApexMove a : ApexMove.values()) if (a.name().equals(m.substring(MoveKeys.APEX.length()))) return a;
        return null;
    }

    @Nullable
    static MobPower mob(String m) {
        if (m.startsWith(MoveKeys.MOB)) for (MobPower b : MobPower.values()) if (b.name().equals(m.substring(MoveKeys.MOB.length()))) return b;
        return null;
    }

    /** The Heavy move while nothing is behind them, as the server picks it ({@code PlayerHeavy.moveFor}). */
    @Nullable
    private static MoveRules.Kind heavy() {
        return ClientForms.self().map(f -> HeavyMoves.of(MoveRules.Body.of(f.genome, PartDataLoader.INSTANCE), false, false, ClientSkills.sheet().talents().contains(Talent.SKID_SLAM))).orElse(null);
    }

    /** The move the Heavy key makes at the block they look at, as the server told it; null while it works on none. */
    @Nullable
    static MoveRules.Kind onBlock;

    /** Whether the player can do it with the body and the gear they have now. */
    static boolean has(String m) {
        if (m.isEmpty()) return false;
        ApexMove a = apex(m);
        if (a != null) return ApexMoveClient.mine.unlocked() && ApexMoveClient.earned().contains(a);
        MobPower b = mob(m);
        if (b != null) return MobPowerClient.has().contains(b);
        ActiveAbility x = ability(m);
        if (x != null) return x.availableWith(PlayerFormClient.selfAbilities()) && !x.effect.equals(ActiveAbility.DASH.effect);
        return switch (m) {
            case MoveKeys.HEAVY -> heavy() != null;
            case MoveKeys.STYLE -> ClientState.style() != StageGoals.Style.NONE;
            case MoveKeys.HELPER -> GearClient.helperWorn() != null;
            default -> false;
        };
    }

    /** What a part of the body does, in the order of the keys they began on. */
    static List<String> body() {
        List<String> out = new ArrayList<>();
        for (String m : List.of(MoveKeys.LUNGE, MoveKeys.ROAR, MoveKeys.THIRD, MoveKeys.SHOT, MoveKeys.HEAVY)) if (has(m)) out.add(m);
        return out;
    }

    /** What was learnt from others: the play-style, the apexes', the mobs' and the gear's. */
    static List<String> learnt() {
        List<String> out = new ArrayList<>();
        if (has(MoveKeys.STYLE)) out.add(MoveKeys.STYLE);
        if (ApexMoveClient.mine.unlocked()) for (ApexMove a : ApexMoveClient.earned()) out.add(MoveKeys.APEX + a.name());
        for (MobPower b : MobPowerClient.has()) out.add(MoveKeys.MOB + b.name());
        if (has(MoveKeys.HELPER)) out.add(MoveKeys.HELPER);
        return out;
    }

    /** Whether this part is what makes a move of the body's. */
    static boolean makes(PartDefinition part, String m) {
        ActiveAbility x = ability(m);
        if (x != null) return m.equals(MoveKeys.SHOT) ? Shot.isRanged(part.abilities()) || part.abilities().contains(x.requires) : part.abilities().contains(x.requires);
        return m.equals(MoveKeys.HEAVY) && MoveRules.movesFor(part.abilities(), part.moves()).contains(heavy());
    }

    static String name(String m) {
        ApexMove a = apex(m);
        MobPower b = mob(m);
        ActiveAbility x = ability(m);
        return a != null ? ApexMoveClient.name(a) : b != null ? MobPowerClient.name(b) : x != null ? x.displayName : switch (m) {
            case MoveKeys.HEAVY -> heavy() == null ? Tidepool.tr("actions.heavy") : Tidepool.tr("moves.heavy." + id(heavy()));
            case MoveKeys.STYLE -> ClientState.style() == StageGoals.Style.NONE ? Tidepool.tr("actions.style") : ClientState.style().ability;
            case MoveKeys.HELPER -> GearClient.helperWorn() == null ? "" : GearClient.helperName().getString();
            default -> "";
        };
    }

    private static String id(MoveRules.Kind k) { return k.name().toLowerCase(Locale.ROOT); }

    static String does(String m) {
        ApexMove a = apex(m);
        MobPower b = mob(m);
        if (a != null) return ApexMoveClient.does(a);
        if (b != null) return MobPowerClient.does(b);
        Set<String> has = PlayerFormClient.selfAbilities();
        return switch (m) {
            case MoveKeys.LUNGE, MoveKeys.ROAR -> Tidepool.tr("moves." + m + ".does");
            case MoveKeys.SHOT -> EarthThrow.live(has) ? Tidepool.tr("moves.shot.earth.does") : Tidepool.tr("moves.shot." + Shot.of(has).orElse(Shot.SPIT).name().toLowerCase(Locale.ROOT) + ".does");
            case MoveKeys.HEAVY -> heavy() == null ? "" : Tidepool.tr("moves.heavy." + id(heavy()) + ".does");
            case MoveKeys.STYLE -> Tidepool.tr("moves.style." + ClientState.style().name().toLowerCase(Locale.ROOT) + ".does");
            case MoveKeys.HELPER -> GearClient.helperWorn() == null ? "" : Tidepool.tr("moves.helper." + GearClient.helperWorn().id + ".does");
            default -> "";
        };
    }

    static String glyph(String m) {
        ApexMove a = apex(m);
        MobPower b = mob(m);
        int i = slot(m);
        return a != null ? ApexMoveClient.glyph(a) : b != null ? MobPowerClient.glyph(b) : i >= 0 ? StatusScreen.glyph(i, PlayerFormClient.selfAbilities())
                : m.equals(MoveKeys.HEAVY) ? "ability_heavy" : m.equals(MoveKeys.STYLE) ? "ability_style" : GearClient.helperWorn() == GearRules.Kind.PACK_CALLER ? "pack" : "rapport";
    }

    /** Ticks it rests after use; 0 for a shot, which heats up instead. */
    static int rests(String m) {
        ApexMove a = apex(m);
        MobPower b = mob(m);
        ActiveAbility x = ability(m);
        if (a != null) return a.rests();
        if (b != null) return MovePower.mobRest(b, grade(b).tier());
        if (x != null) return m.equals(MoveKeys.SHOT) ? 0 : x.cooldownTicks;
        return switch (m) {
            case MoveKeys.HEAVY -> PlayerFormClient.heavyTicks;
            case MoveKeys.STYLE -> StageGoals.ABILITY_COOLDOWN_TICKS;
            default -> GearClient.helperRests();
        };
    }

    private static MovePower.Grade grade(MobPower b) {
        return ClientForms.self().map(f -> MovePower.grade(f.genome, PartDataLoader.INSTANCE, b)).orElse(MovePower.Grade.ONE);
    }

    /**
     * What the parts that make a move make of it ({@link MovePower}).
     *
     * @param tier   theirs, or 0 for a move that no part's tier counts for
     * @param rests  ticks
     * @param better what would make it stronger, in words, or ""
     */
    record Worth(int tier, int rests, String better) {}

    static Worth worth(String m) {
        Genome g = ClientForms.self().map(f -> f.genome).orElse(null);
        MobPower b = mob(m);
        MoveRules.Kind k = m.equals(MoveKeys.HEAVY) ? heavy() : null;
        if (g == null || b == null && k == null) return new Worth(0, rests(m), "");
        var parts = PartDataLoader.INSTANCE;
        if (b != null) {
            var now = MovePower.mobSheet(b, grade(b));
            var next = MovePower.mobNext(g, parts, b);
            if (next.isEmpty()) return new Worth(now.tier() > 1 ? now.tier() : 0, now.restTicks(), ""); // a power whose part has no tiers says nothing of them
            boolean whirl = b == MobPower.WHIRL; // it hurts nobody
            return new Worth(now.tier(), now.restTicks(), Tidepool.tr(whirl ? "moves.better.longer" : "moves.better.tier",
                    whirl ? percent(next.get().lasts() / now.lasts()) : percent(next.get().damage() / now.damage())));
        }
        var grade = MovePower.grade(g, parts, k);
        var now = MovePower.sheet(k, grade);
        String better = now.pairMissing() ? Tidepool.tr("moves.better.arm", percent(MovePower.sheet(k, new MovePower.Grade(now.tier(), now.tier(), 2)).damage() / now.damage()))
                : MovePower.next(g, parts, k).map(n -> Tidepool.tr("moves.better.tier", percent(n.damage() / now.damage()))).orElse("");
        return new Worth(now.tier(), now.restTicks(), better);
    }

    private static int percent(double times) { return (int) Math.round((times - 1) * 100); }

    /** What the HUD and the phone show for a move on this button. */
    static Hud.Power power(String m, KeyMapping key, long now) {
        ApexMove a = apex(m);
        MobPower b = mob(m);
        int i = slot(m), left, all = rests(m);
        boolean lit = false;
        if (a != null) {
            lit = (ApexMoveClient.mine.at() & 1 << a.ordinal()) != 0;
            left = lit ? 0 : ApexMoveClient.restLeft(now); // it is hauled in or set down again at any time
        } else if (b != null) {
            lit = MobPowerClient.mine.at() == b.ordinal();
            left = lit ? 0 : MobPowerClient.restLeft(b, now);
        } else if (i == ShotClient.KEY && ShotClient.mine() != null) {
            lit = ShotClient.on();
            left = ShotClient.strain.left(now);
            all = ShotClient.strain.coolTicks();
        } else if (i >= 0) left = ability(m).cooldownLeft(PlayerFormClient.lastUsed[i], now);
        else left = switch (m) {
            case MoveKeys.HEAVY -> (int) Math.max(0, PlayerFormClient.heavyUsed + PlayerFormClient.heavyTicks - now);
            case MoveKeys.STYLE -> (int) Math.max(0, styleUntil - now);
            default -> GearClient.helperLeft();
        };
        boolean block = m.equals(MoveKeys.HEAVY) && onBlock != null; // named while it isn't the usual one, learnt or not
        String name = block ? Tidepool.tr("moves.heavy." + id(onBlock)) : name(m);
        return new Hud.Power(glyph(m), key, Math.min(1, left / (double) Math.max(1, all)), (left + 19) / 20, true, lit, -1, block && onBlock != heavy() || KeyLearning.showing(lesson(m), now) ? name : "", name);
    }

    /** What is on the keys of the set that is out, for a fight or for everything else. */
    static List<Hud.Power> powers(long now) {
        List<Hud.Power> all = new ArrayList<>();
        for (int i = 0; i < KEYS.length; i++) if (!on(i).isEmpty()) all.add(power(on(i), KEYS[i], now));
        return all;
    }
}

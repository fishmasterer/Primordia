package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.journal.InstinctPrompts;
import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.journal.SpacePrompts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.InstinctPromptPayload;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.DriftFood;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.SeaDefence;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server side of the instinct prompts (onboarding step 3, rules in {@link InstinctPrompts}). Each prompt watches
 * for its stuck pattern, shows once the pattern holds, and retires for good (a journal mark) the first time the
 * player does the thing. One prompt at a time; a client setting hides them all.
 */
public final class Prompts {
    private Prompts() {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> showingUntil = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a prompt on screen now
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<Prompt, Long>>> lastShown = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: prompt cooldowns
    /** Per player: seconds near a calm wild creature (greet), ticks crouched near prey (stealth), ticks ashore, seconds at a helm. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, int[]>> counters = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: seconds toward a prompt
    /** Per player and big-creature move: hits taken, for "step aside". */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<String, Integer>>> moveHits = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: hits toward a prompt

    /** Per player: what they seem stuck on in space, and for how many seconds. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map.Entry<Prompt, Integer>>> stuckInSpace = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: seconds toward a prompt

    private static final Pattern TOKEN = Pattern.compile("\\[key:([a-z0-9]+)]");

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Prompts::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> forget(e.getEntity().getUUID()));
    }

    private static void forget(UUID id) {
        showingUntil.get().remove(id);
        lastShown.get().remove(id);
        counters.get().remove(id);
        moveHits.get().remove(id);
        stuckInSpace.get().remove(id);
    }

    /** Cleared between game tests. */
    public static void reset() {
        showingUntil.get().clear();
        lastShown.get().clear();
        counters.get().clear();
        moveHits.get().clear();
        stuckInSpace.get().clear();
    }

    /** Whether a prompt has shown to this player this session (game tests). */
    public static boolean wasShown(ServerPlayer p, Prompt prompt) {
        return lastShown.get().getOrDefault(p.getUUID(), Map.of()).containsKey(prompt);
    }

    /** A prompt's words, for game tests. */
    public static Component textForTest(Prompt prompt, Object... args) {
        return text(prompt, args);
    }

    public static boolean retired(ServerPlayer p, Prompt prompt) {
        return Journals.get(p).hasLearned(prompt.mark());
    }

    /**
     * Shows a prompt if it may show now. {@code args} fill a "%s" in its text. Returns whether it showed. A prompt
     * with no words (the Nest) only counts as shown here; its caller does the showing.
     */
    public static boolean show(ServerPlayer p, Prompt prompt, Object... args) {
        if (p.isSpectator() || retired(p, prompt) || inBattle(p)) return false;
        long now = p.level().getGameTime();
        UUID id = p.getUUID();
        long last = lastShown.get().getOrDefault(id, Map.of()).getOrDefault(prompt, Long.MIN_VALUE / 2);
        boolean wordless = prompt.text == null;
        if (!InstinctPrompts.mayShow(false, now, wordless ? now : showingUntil.get().getOrDefault(id, 0L), last)) return false;
        lastShown.get().computeIfAbsent(id, k -> new EnumMap<>(Prompt.class)).put(prompt, now);
        if (wordless) return true;
        showingUntil.get().put(id, now + InstinctPrompts.SHOW_TICKS);
        dev.primordia.neoforge.network.Net.send(p, new InstinctPromptPayload(prompt.id, text(prompt, args)));
        return true;
    }

    /** Tips wait while a battle is on. */
    private static boolean inBattle(ServerPlayer p) {
        return p.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel || dev.primordia.neoforge.arena.ArenaLevel.borrowed(p.level());
    }

    /** The player did the thing: the prompt retires for good, and comes off the screen if it is up. */
    public static void done(ServerPlayer p, Prompt prompt) {
        if (retired(p, prompt)) return;
        Journals.update(p, j -> j.learn(prompt.mark()));
        Long last = lastShown.get().getOrDefault(p.getUUID(), Map.of()).get(prompt);
        if (last != null && showingUntil.get().getOrDefault(p.getUUID(), 0L) > p.level().getGameTime()) {
            showingUntil.get().remove(p.getUUID());
            dev.primordia.neoforge.network.Net.send(p, new InstinctPromptPayload(prompt.id, Component.empty()));
        }
    }

    /** Retires a prompt only if it has shown before (for ones whose "thing" also happens by chance early on). */
    public static void doneIfShown(ServerPlayer p, Prompt prompt) {
        if (lastShown.get().getOrDefault(p.getUUID(), Map.of()).containsKey(prompt)) done(p, prompt);
    }

    /** A prompt's words with each key token as the bound key. */
    static Component text(Prompt prompt, Object... args) {
        String t = args.length == 0 ? prompt.text : String.format(prompt.text, args);
        MutableComponent out = Component.empty();
        Matcher m = TOKEN.matcher(t);
        int at = 0;
        while (m.find()) {
            if (m.start() > at) out.append(t.substring(at, m.start()));
            out.append(key(m.group(1)));
            at = m.end();
        }
        if (at < t.length()) out.append(t.substring(at));
        return out;
    }

    private static Component key(String token) {
        return switch (token) {
            case "stance" -> Keys.stance();
            case "evade" -> Keys.evade();
            case "sneak" -> Keys.sneak();
            case "style" -> Keys.style();
            case "orders" -> Keys.orders();
            case "jump" -> Component.keybind("key.jump");
            case "map" -> Component.keybind("key.primordia.galaxy_map");
            default -> Component.literal(token);
        };
    }

    // ---- field notes (onboarding step 5) -----------------------------------------------------------------------

    /**
     * The player has met a system: its Guide page is written, with a small note on the action bar ("Field note:
     * Stealth (J)"). Nothing happens if it was already met.
     */
    public static void meet(ServerPlayer p, String page) {
        if (dev.primordia.core.journal.JournalGuide.FIELD_NOTES.contains(page)) note(p, page);
    }

    /** The same for a page that is no field note, for a system that brings its own pages in ({@code civ.CivLessons}). */
    public static void note(ServerPlayer p, String page) {
        if (inBattle(p)) return;
        String mark = "page:" + page;
        if (Journals.get(p).hasLearned(mark)) return;
        Journals.update(p, j -> j.learn(mark));
        String title = dev.primordia.core.journal.JournalGuide.page(page).title();
        p.displayClientMessage(Notify.text("progress.prompts.field_note", title).append(Component.keybind("key.primordia.journal")).append(")")
                .withStyle(net.minecraft.ChatFormatting.GOLD), true);
        p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.INSTINCT_CHIME.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 0.8f);
    }

    /** Whether a field note has been met. */
    public static boolean met(ServerPlayer p, String page) {
        return Journals.get(p).hasLearned("page:" + page);
    }

    // ---- hooks from the systems -------------------------------------------------------------------------------

    /** A big creature's move (a lunge or roar) knocked this player back. The second time: "step aside". */
    public static void hitByBigMove(ServerPlayer p, String move) {
        meet(p, "fighting");
        if (retired(p, Prompt.DODGE)) return;
        int hits = moveHits.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>()).merge(move, 1, Integer::sum);
        if (hits >= InstinctPrompts.DODGE_HITS) show(p, Prompt.DODGE);
    }

    /**
     * A wild creature winds up at this player: how to answer it, one lesson at a time. Each comes back with a later
     * wind-up until they have done it.
     */
    public static void windUp(ServerPlayer p, boolean white) {
        if (!dev.primordia.neoforge.form.Evade.allowed(p)) return;
        if (!retired(p, Prompt.SIDESTEP)) show(p, Prompt.SIDESTEP);
        else if (white) show(p, retired(p, Prompt.BRACE) ? Prompt.PARRY : Prompt.BRACE);
    }

    /** A big creature's told move missed this player: they stepped aside. */
    public static void dodgedBigMove(ServerPlayer p) {
        done(p, Prompt.DODGE);
    }

    // ---- stuck patterns checked on the player's tick -----------------------------------------------------------

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()) return;
        if (p.tickCount % 10 != 0) return;
        check(p, p.tickCount % 20 == 0);
    }

    /** The stuck-pattern checks, every half second; {@code slow} adds the once-a-second ones. Public for game tests. */
    public static void check(ServerPlayer p, boolean slow) {
        if (Stages.isSpawnling(p)) {
            spawnling(p);
            return;
        }
        if (!Forms.isEvolved(p)) return;
        int[] c = counters.get().computeIfAbsent(p.getUUID(), k -> new int[4]);
        stealth(p, c);
        if (!slow) return;
        greet(p, c);
        nest(p);
        orders(p);
        space(p);
        helm(p, c);
        if (!met(p, "giants") && !p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(48),
                CreatureEntity::isGiant).isEmpty()) meet(p, "giants");
    }

    private static void spawnling(ServerPlayer p) {
        boolean chased = !p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(16),
                m -> m.getTarget() == p).isEmpty();
        if (chased) meet(p, "tidepool_dangers");
        if (!chased || retired(p, Prompt.HIDE)) return;
        if (SeaDefence.inCover(p)) { done(p, Prompt.HIDE); return; }
        if (weedsNear(p, InstinctPrompts.HIDE_WEED_RANGE)) show(p, Prompt.HIDE);
    }

    static boolean weedsNear(ServerPlayer p, int r) {
        BlockPos at = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-r, -r / 2, -r), at.offset(r, r / 2, r)))
            if (DriftFood.isFoodPlant(p.level().getBlockState(b))) return true;
        return false;
    }

    /** Each Spawnling tick: whether it is full grown and out on land where it could crawl ashore. */
    public static void ashore(ServerPlayer p, boolean fullGrownOnLand) {
        int[] c = counters.get().computeIfAbsent(p.getUUID(), k -> new int[4]);
        c[2] = fullGrownOnLand && !p.isShiftKeyDown() ? c[2] + 1 : 0;
        if (InstinctPrompts.ashoreStuck(fullGrownOnLand, c[2], p.isShiftKeyDown())) show(p, Prompt.ASHORE);
    }

    private static void greet(ServerPlayer p, int[] c) {
        if (retired(p, Prompt.GREET)) return;
        boolean near = !p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(InstinctPrompts.GREET_RANGE),
                w -> !dev.primordia.neoforge.social.Belongs.toSomebody(w) && w.genome().isPresent() && w.getTarget() != p && !w.isApex() && !w.isDowned()).isEmpty();
        c[0] = near ? c[0] + 1 : 0;
        if (InstinctPrompts.greetStuck(c[0], Social.inStance(p), everBefriended(p))) show(p, Prompt.GREET);
    }

    private static boolean everBefriended(ServerPlayer p) {
        return Journals.get(p).species().values().stream().anyMatch(r -> r.befriended() > 0);
    }

    private static void stealth(ServerPlayer p, int[] c) {
        boolean can = dev.primordia.neoforge.form.Stealth.canHideNow(p);
        if (can) meet(p, "stealth");
        if (retired(p, Prompt.STEALTH) || !can) { c[1] = 0; return; }
        boolean prey = p.isShiftKeyDown() && !dev.primordia.neoforge.form.Stealth.isHidden(p)
                && !p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(InstinctPrompts.STEALTH_PREY_RANGE),
                w -> !w.isTame() && w.aboard() == null && w.genome().isPresent()).isEmpty();
        c[1] = prey ? c[1] + 10 : 0;
        if (c[1] >= InstinctPrompts.STEALTH_TICKS) show(p, Prompt.STEALTH);
    }

    /** Parts affordable, close to the Nest, never evolved on land: the Nest sparkles, with no words. */
    private static void nest(ServerPlayer p) {
        if (retired(p, Prompt.NEST) || !Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.LAND_EDITOR)) return;
        var homes = p.getData(Primordia.HOME);
        if (homes.isEmpty()) return;
        var home = homes.get(0);
        if (home.dimension() != p.level().dimension() || !home.pos().closerThan(p.blockPosition(), InstinctPrompts.NEST_RANGE)) return;
        if (LoopGoals.affordableParts(p, Evolution.get(p)) <= 0) return;
        BlockPos n = home.pos();
        p.serverLevel().sendParticles(p, ParticleTypes.HAPPY_VILLAGER, false, n.getX() + 0.5, n.getY() + 0.9, n.getZ() + 0.5, 6, 0.35, 0.3, 0.35, 0);
        p.serverLevel().sendParticles(p, ParticleTypes.END_ROD, false, n.getX() + 0.5, n.getY() + 1.1, n.getZ() + 0.5, 2, 0.2, 0.3, 0.2, 0.01);
        show(p, Prompt.NEST);
    }

    /** A pilot who sits still, circles below space, or drifts there with nowhere to go. */
    private static void space(ServerPlayer p) {
        var now = dev.primordia.neoforge.voyage.Voyage.promptMoment(p).orElse(null);
        if (now == null) { stuckInSpace.get().remove(p.getUUID()); return; }
        if (now.helm() && !now.grounded()) done(p, Prompt.TAKE_OFF);
        if (now.space()) done(p, Prompt.CLIMB);
        if (now.course()) done(p, Prompt.PICK);
        if (now.charted()) done(p, Prompt.WARP);
        Prompt stuck = SpacePrompts.stuck(now, x -> retired(p, x)).orElse(null);
        if (stuck == null) { stuckInSpace.get().remove(p.getUUID()); return; }
        int s = stuckInSpace.get().merge(p.getUUID(), Map.entry(stuck, 1),
                (was, one) -> was.getKey() == stuck ? Map.entry(stuck, was.getValue() + 1) : one).getValue();
        if (s >= SpacePrompts.seconds(stuck)) show(p, stuck);
    }

    /** At the helm of a vehicle that could dig here, or of a rail car with no rails under it. */
    public static void helm(ServerPlayer p, int[] c) {
        Prompt stuck = null;
        if (p.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.getControllingPassenger() == p) {
            if (v.railed()) done(p, Prompt.RAILS);
            stuck = v.railCar() && !v.railed() && !retired(p, Prompt.RAILS) ? Prompt.RAILS
                    : !retired(p, Prompt.DIG) && dev.primordia.neoforge.civ.vehicle.Boring.could(p.serverLevel(), v, p) ? Prompt.DIG : null;
        }
        c[3] = stuck == null ? 0 : c[3] + 1;
        if (c[3] >= InstinctPrompts.HELM_SECONDS) show(p, stuck);
    }

    private static void orders(ServerPlayer p) {
        if (retired(p, Prompt.ORDERS)) return;
        if (!(p.getMainHandItem().getItem() instanceof BoneWhistleItem) && !(p.getOffhandItem().getItem() instanceof BoneWhistleItem)) return;
        if (dev.primordia.neoforge.civ.war.WhistleOrders.hasGuardsNear(p)) {
            meet(p, "orders");
            show(p, Prompt.ORDERS);
        }
    }
}

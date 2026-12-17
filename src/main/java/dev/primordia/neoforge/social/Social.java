package dev.primordia.neoforge.social;

import dev.primordia.neoforge.clock.WorldClock;

import dev.primordia.core.social.Display;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server side of the social path: who is in social stance, display cooldowns, species reputation changes and
 * the daily anti-farming counters. The encounter itself lives on each wild creature ({@link ImpressEncounter}).
 */
public final class Social {
    private Social() {}

    private static final Set<UUID> stance = new HashSet<>();
    /** player → species → [day, impresses, kills] */
    private static final Map<UUID, Map<String, long[]>> daily = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            stance.remove(e.getEntity().getUUID());
        });
    }

    public static boolean inStance(Player p) {
        return stance.contains(p.getUUID());
    }

    public static void setStance(ServerPlayer p, boolean on) {
        if (on && !dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.SOCIAL)) {
            p.displayClientMessage(Component.literal(dev.primordia.neoforge.stage.Stages.isSpawnling(p) ? "Spawnlings are too small to show off. Grow up first."
                    : "Hatch at a Nest first to use displays."), true);
            on = false;
        }
        if (on) stance.add(p.getUUID()); else stance.remove(p.getUUID());
        // The server can change the stance too (a greeting, or a refusal above), so the HUD medallion follows it.
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.StanceSyncPayload(on));
        p.displayClientMessage(Component.literal(on ? "Social stance: show off with your display keys" : "Social stance off")
                .withStyle(on ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), true);
    }

    /**
     * Right-click with an empty hand on a calm wild creature (onboarding step 2): switches to social stance and
     * opens the Impress, so the Spore habit of walking up and clicking does what the player meant. The stance key
     * stays the shortcut, and the HUD medallion flipping shows it. False if nothing was opened.
     */
    public static boolean greet(ServerPlayer p, CreatureEntity c) {
        if (c.isTame() || c.isDowned() || p.isSpectator() || Forms.isDowned(p)) return false;
        if (c.getTarget() == p) {
            p.displayClientMessage(Component.literal(c.getName().getString() + " is in no mood to be greeted."), true);
            return false;
        }
        if (!inStance(p)) {
            setStance(p, true);
            if (!inStance(p)) return false; // refused, with its reason (a Spawnling, or not hatched)
        }
        return c.impress().greet(c, p) != ImpressEncounter.Opening.REFUSED;
    }

    public static int power(Player p, Display d) {
        int base = Forms.genome(p).map(g -> SocialRules.powers(g, PartDataLoader.INSTANCE).get(d)).orElse(0);
        return base;
    }

    /** A display key: checks stance, the body's power and the key's cooldown, then answers the nearest encounter. */
    public static boolean useDisplay(ServerPlayer p, Display d) {
        if (!inStance(p) || Forms.isDowned(p)) return false;
        int power = power(p, d);
        if (power <= 0) {
            p.displayClientMessage(Component.literal("Your body can't " + d.displayName.toLowerCase() + " yet. Add parts for it at your Nest."), true);
            return false;
        }
        if (!WorldClock.tryCooldown(p.server, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), p.getUUID(),
                SocialRules.DISPLAY_COOLDOWN_TICKS)) return false;
        Effects.display(p, d);
        if (d == Display.CALL) packAnswers(p);
        dev.primordia.neoforge.civ.influence.Visitors.greet(p, d);
        dev.primordia.neoforge.civ.influence.Festivals.answer(p, d, power);
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(SocialRules.RANGE),
                c -> c.impress().includes(p))) {
            c.impress().answer(c, p, d, power);
        }
        return true;
    }

    /** Your pack answers your call in their own voices, one after another, so you can hear who is near. */
    private static void packAnswers(ServerPlayer p) {
        int i = 0;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SocialRules.RANGE * 4),
                c -> c.isTame() && c.isOwnedBy(p) && !c.isDowned())) {
            int delay = 12 + 8 * i++;
            p.server.tell(new net.minecraft.server.TickTask(p.server.getTickCount() + delay,
                    () -> { if (c.isAlive()) dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CALL); }));
        }
    }

    // ---- reputation and rewards ---------------------------------------------------------------------------

    public static String species(CreatureEntity c) {
        return c.genome().map(g -> g.id().toString()).orElse("");
    }

    public static Reputation.Band band(Player p, CreatureEntity c) {
        if (!(p instanceof ServerPlayer sp)) return Reputation.Band.NEUTRAL;
        return Relations.band(sp, species(c));
    }

    public static void changeReputation(ServerPlayer p, CreatureEntity c, int delta) {
        String s = species(c);
        if (s.isEmpty()) return;
        var change = Relations.changeStanding(p, s, delta);
        Reputation.Band before = change.before().band(), after = change.after().band();
        if (after != before) {
            // The species' name, not this creature's: a named one ("Brakin raid leader") read as "Brakin raid leaders".
            String name = c.genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse(c.getType().getDescription().getString());
            p.displayClientMessage(Component.literal("The " + name + " now see you as " + after.displayName.toLowerCase())
                    .withStyle(after.ordinal() > before.ordinal() ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        }
    }

    private static long[] counter(ServerPlayer p, String species) {
        long day = WorldClock.day(p.server);
        long[] c = daily.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).computeIfAbsent(species, k -> new long[]{day, 0, 0});
        if (c[0] != day) { c[0] = day; c[1] = 0; c[2] = 0; }
        return c;
    }

    /** First meeting bonus, shared by both routes. */
    private static void firstMeeting(ServerPlayer p, CreatureEntity c) {
        if (!Relations.hasMet(p, species(c))) {
            int start = dev.primordia.neoforge.stage.Lineage.firstMeetingStanding(p, c.diet());
            if (start > 0) Relations.changeStanding(p, species(c), start); // a Grazer is welcome among plant-eaters
        }
        // Journals the species and pays the study ladder's Meet rung the first time (0.18).
        dev.primordia.neoforge.progress.StudyLadders.met(p, species(c), c.getName().getString());
    }

    /** Called when an Impress encounter succeeds. */
    public static void impressed(ServerPlayer p, CreatureEntity c) {
        // Once per creature and player (0.18): a creature left wild by a full pack can't be impressed again for DNA.
        if (!c.markImpressedBy(p.getUUID())) return;
        firstMeeting(p, c);
        long[] count = counter(p, species(c));
        Progression.giveDna(p, dev.primordia.core.progress.Instincts.atNight(SocialRules.impressDna(c.getMaxHealth(), (int) count[1]),
                dev.primordia.neoforge.progress.DailyInstincts.night(p)), "impressed " + c.getName().getString());
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.IMPRESS);
        count[1]++;
        changeReputation(p, c, Reputation.BEFRIEND);
        Evolution.set(p, Evolution.get(p).addActs(3, 0));
        dev.primordia.neoforge.progress.Goals.followLean(p);
        dev.primordia.neoforge.data.Journals.befriended(p, species(c), c.getName().getString());
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.getName().getString(), dev.primordia.core.progress.StudyLadder.Rung.IMPRESS);
        dev.primordia.neoforge.progress.LoopGoals.checkMilestone(p, c);
    }

    /**
     * A herd took a grazing herbivore in (0.17.2): the same rewards as an Impress (DNA, standing, a befriend toward
     * Allied), and the Graze instinct instead of the Impress one.
     */
    public static void grazed(ServerPlayer p, CreatureEntity c) {
        firstMeeting(p, c);
        long[] count = counter(p, species(c));
        Progression.giveDna(p, SocialRules.impressDna(c.getMaxHealth(), (int) count[1]), "grazed with the " + c.getName().getString());
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.GRAZE);
        count[1]++;
        changeReputation(p, c, Reputation.BEFRIEND);
        Evolution.set(p, Evolution.get(p).addActs(3, 0));
        dev.primordia.neoforge.progress.Goals.followLean(p);
        dev.primordia.neoforge.data.Journals.befriended(p, species(c), c.getName().getString());
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.getName().getString(), dev.primordia.core.progress.StudyLadder.Rung.IMPRESS);
        dev.primordia.neoforge.progress.LoopGoals.checkMilestone(p, c);
    }

    /**
     * A wild creature killed: first-meeting bonus, lower reputation and a predator act. Kill farming is already
     * handled by the recent-kill falloff in DnaRewards, so the DNA passes through unchanged.
     */
    public static int killed(ServerPlayer p, CreatureEntity c, int dna) {
        firstMeeting(p, c);
        changeReputation(p, c, c.isAlpha() || c.isApex() || c.isGiant() ? Reputation.KILL_ALPHA : Reputation.KILL);
        Evolution.set(p, Evolution.get(p).addActs(0, 1));
        dev.primordia.neoforge.progress.Goals.followLean(p);
        dev.primordia.neoforge.data.Journals.hunted(p, species(c), c.getName().getString());
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.getName().getString(), dev.primordia.core.progress.StudyLadder.Rung.DEFEAT);
        dev.primordia.neoforge.progress.LoopGoals.checkMilestone(p, c);
        return dna;
    }

    /** Cleared between game tests. */
    public static void reset() {
        stance.clear();
        for (Display d : Display.values()) WorldClock.cooldowns().clearKind("display_" + d.name().toLowerCase(java.util.Locale.ROOT));
        daily.clear();
    }
}

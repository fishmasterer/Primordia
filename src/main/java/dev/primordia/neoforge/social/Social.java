package dev.primordia.neoforge.social;

import dev.primordia.core.social.Display;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.data.EvolutionData;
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
    private static final Map<UUID, long[]> displayUsed = new HashMap<>();
    /** player → species → [day, impresses, kills] */
    private static final Map<UUID, Map<String, long[]>> daily = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            stance.remove(e.getEntity().getUUID());
            displayUsed.remove(e.getEntity().getUUID());
        });
    }

    public static boolean inStance(Player p) {
        return stance.contains(p.getUUID());
    }

    public static void setStance(ServerPlayer p, boolean on) {
        if (on && !Forms.isEvolved(p)) {
            p.displayClientMessage(Component.literal("Hatch at a Nest first to use displays."), true);
            on = false;
        }
        if (on) stance.add(p.getUUID()); else stance.remove(p.getUUID());
        p.displayClientMessage(Component.literal(on ? "Social stance: show off with your display keys" : "Social stance off")
                .withStyle(on ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), true);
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
        long now = p.serverLevel().getGameTime();
        long[] used = displayUsed.computeIfAbsent(p.getUUID(), k -> new long[Display.values().length]);
        if (now - used[d.ordinal()] < SocialRules.DISPLAY_COOLDOWN_TICKS) return false;
        used[d.ordinal()] = now;
        Effects.display(p, d);
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(SocialRules.RANGE),
                c -> c.impress().includes(p))) {
            c.impress().answer(c, p, d, power);
        }
        return true;
    }

    // ---- reputation and rewards ---------------------------------------------------------------------------

    public static String species(CreatureEntity c) {
        return c.genome().map(g -> g.id().toString()).orElse("");
    }

    public static Reputation.Band band(Player p, CreatureEntity c) {
        if (!(p instanceof ServerPlayer sp)) return Reputation.Band.NEUTRAL;
        return Reputation.band(Evolution.get(sp).reputationWith(species(c)));
    }

    public static void changeReputation(ServerPlayer p, CreatureEntity c, int delta) {
        String s = species(c);
        if (s.isEmpty()) return;
        EvolutionData d = Evolution.get(p);
        Reputation.Band before = Reputation.band(d.reputationWith(s));
        Evolution.set(p, d.changeReputation(s, delta));
        Reputation.Band after = Reputation.band(Evolution.get(p).reputationWith(s));
        if (after != before) {
            p.displayClientMessage(Component.literal(c.getName().getString() + "s now see you as " + after.displayName.toLowerCase())
                    .withStyle(after.ordinal() > before.ordinal() ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        }
    }

    private static long[] counter(ServerPlayer p, String species) {
        long day = p.serverLevel().getDayTime() / 24000;
        long[] c = daily.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).computeIfAbsent(species, k -> new long[]{day, 0, 0});
        if (c[0] != day) { c[0] = day; c[1] = 0; c[2] = 0; }
        return c;
    }

    /** First meeting bonus, shared by both routes. */
    private static void firstMeeting(ServerPlayer p, CreatureEntity c) {
        if (!Evolution.get(p).hasMet(species(c))) {
            Progression.giveDna(p, SocialRules.NEW_SPECIES_DNA, "new species: " + c.getName().getString());
        }
        dev.primordia.neoforge.data.Journals.met(p, species(c), c.getName().getString());
    }

    /** Called when an Impress encounter succeeds. */
    public static void impressed(ServerPlayer p, CreatureEntity c) {
        firstMeeting(p, c);
        long[] count = counter(p, species(c));
        Progression.giveDna(p, SocialRules.impressDna(c.getMaxHealth(), (int) count[1]), "impressed " + c.getName().getString());
        count[1]++;
        changeReputation(p, c, Reputation.BEFRIEND);
        Evolution.set(p, Evolution.get(p).addActs(3, 0));
        dev.primordia.neoforge.data.Journals.befriended(p, species(c), c.getName().getString());
    }

    /**
     * A wild creature killed: first-meeting bonus, lower reputation and a predator act. Kill farming is already
     * handled by the recent-kill falloff in DnaRewards, so the DNA passes through unchanged.
     */
    public static int killed(ServerPlayer p, CreatureEntity c, int dna) {
        firstMeeting(p, c);
        changeReputation(p, c, c.isAlpha() || c.isApex() ? Reputation.KILL_ALPHA : Reputation.KILL);
        Evolution.set(p, Evolution.get(p).addActs(0, 1));
        dev.primordia.neoforge.data.Journals.hunted(p, species(c), c.getName().getString());
        return dna;
    }

    /** Cleared between game tests. */
    public static void reset() {
        stance.clear();
        displayUsed.clear();
        daily.clear();
    }
}

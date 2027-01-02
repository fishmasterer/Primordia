package dev.primordia.neoforge.social;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;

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

    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> stance = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashSet<>()); // memory-only: social stance, off after relog or restart
    /** player → species → [day, impresses, kills] */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<String, long[]>>> daily = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: today's impress and kill counts; a restart may allow a few more that day

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            stance.get().remove(e.getEntity().getUUID());
            rests.get().remove(e.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % 1200 == 0) forgive(p);
        });
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> rests = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: until when no creature takes an interest by itself

    static void rest(UUID player, long until) { rests.get().merge(player, until, Math::max); }

    static boolean restsFrom(ServerPlayer p, long now) { return rests.get().getOrDefault(p.getUUID(), 0L) > now; }

    /**
     * The one creature this player is befriending: their own, or else the one a teammate close by began with first. It stays the same one
     * until that encounter ends or they greet another.
     */
    public static java.util.Optional<CreatureEntity> wooed(ServerPlayer p) {
        CreatureEntity best = null;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SocialRules.RANGE * 1.5), c -> c.impress().includes(p))) {
            if (c.impress().isWith(p)) return java.util.Optional.of(c);
            if (best == null || c.impress().startedAt() < best.impress().startedAt()) best = c;
        }
        return java.util.Optional.ofNullable(best);
    }

    public static boolean inStance(Player p) {
        return stance.get().contains(p.getUUID());
    }

    public static void setStance(ServerPlayer p, boolean on) {
        if (on && !dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.SOCIAL)) {
            p.displayClientMessage(Component.literal(dev.primordia.neoforge.stage.Stages.isSpawnling(p) ? "Spawnlings are too small to show off. Grow up first."
                    : "Hatch at a Nest first to use displays."), true);
            on = false;
        }
        if (on) stance.get().add(p.getUUID()); else stance.get().remove(p.getUUID());
        // The server can change the stance too (a greeting, or a refusal above), so the HUD medallion follows it.
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.StanceSyncPayload(on));
        if (!on) {
            p.displayClientMessage(Component.literal("Social stance off").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // Say which displays this body has and which it lacks (playtest 0.25.8: "it's unclear how to unlock the next
        // social stance actions"): each display comes from body parts added at the Nest.
        java.util.List<String> can = new java.util.ArrayList<>(), cannot = new java.util.ArrayList<>();
        for (Display d : Display.values()) (power(p, d) > 0 ? can : cannot).add(d.displayName);
        p.displayClientMessage((cannot.isEmpty() ? Notify.text("social.social.stance_all", String.join(", ", can))
                : Notify.text("social.social.stance_some", String.join(", ", can), String.join(", ", cannot)))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /**
     * Right-click with an empty hand on a calm wild creature (onboarding step 2): switches to social stance and
     * opens the Impress, so the Spore habit of walking up and clicking does what the player meant. The stance key
     * stays the shortcut, and the HUD medallion flipping shows it. False if nothing was opened.
     */
    public static boolean greet(ServerPlayer p, CreatureEntity c) {
        if (c.isTame() || c.isDowned() && !c.isKnockedOut() || p.isSpectator() || Forms.isDowned(p)) return false;
        if (c.getTarget() == p) {
            p.displayClientMessage(Notify.text("social.social.in_no_mood_be", c.getName().getString()), true);
            return false;
        }
        // One of somebody's people says so, or its chief speaks, and you don't take up the social stance for it.
        if (Belongs.barred(p, c)) {
            if (c.aboard() == null) Belongs.refuse(p, c, true);
            return false;
        }
        if (!inStance(p)) {
            setStance(p, true);
            if (!inStance(p)) return false; // refused, with its reason (a Spawnling, or not hatched)
        }
        return c.impress().greet(c, p) != ImpressEncounter.Opening.REFUSED;
    }

    /** A player's body makes a display outside an encounter, for everyone near to see and hear. */
    public static void show(ServerPlayer p, Display d) {
        Effects.display(p, d);
    }

    public static int power(Player p, Display d) {
        int base = Forms.genome(p).map(g -> SocialRules.powers(g, PartDataLoader.INSTANCE).get(d)).orElse(0);
        return base;
    }

    /**
     * Tells a player whose body lacks a display how to get it: a part they already know that gives it, to add at
     * the Nest, or else a part to go and find.
     */
    static void lacks(ServerPlayer p, Display d) {
        var known = dev.primordia.neoforge.data.Evolution.get(p).unlockedParts();
        java.util.Set<String> have = new java.util.TreeSet<>(), other = new java.util.TreeSet<>();
        for (var def : PartDataLoader.INSTANCE.all().values()) {
            if (def.display().isNone() || Display.of(def.display().type()).orElse(null) != d) continue;
            if (dev.primordia.core.voyage.SurveyRules.apexOnly(def)) continue;
            (known.contains(def.id()) ? have : other).add(dev.primordia.neoforge.progress.Progression.prettyPart(dev.primordia.core.part.PartTiers.baseOf(def.id())));
        }
        other.removeAll(have);
        String name = d.displayName.toLowerCase();
        if (!have.isEmpty()) p.displayClientMessage(Notify.text("social.social.lacks_known", name, words(have)), true);
        else if (!other.isEmpty()) p.displayClientMessage(Notify.text("social.social.lacks_unknown", name, words(other)), true);
        else p.displayClientMessage(Notify.text("social.social.body_can_t_yet", name), true);
    }

    /** Up to three names: "Frill, Crest or Fan". */
    private static String words(java.util.Collection<String> names) {
        java.util.List<String> l = names.stream().limit(3).toList();
        if (l.size() == 1) return l.get(0);
        return String.join(", ", l.subList(0, l.size() - 1)) + " or " + l.get(l.size() - 1);
    }

    /** A display key: checks stance, the body's power and the key's cooldown, then answers the nearest encounter. */
    public static boolean useDisplay(ServerPlayer p, Display d) {
        if (!inStance(p) || Forms.isDowned(p)) return false;
        if (d == Display.CALL && dev.primordia.neoforge.voyage.PlanetLife.silent(p.level())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.no_sound");
            return false;
        }
        int power = power(p, d);
        if (power <= 0) {
            lacks(p, d);
            return false;
        }
        if (!WorldClock.tryCooldown(p.server, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), p.getUUID(),
                SocialRules.DISPLAY_COOLDOWN_TICKS)) return false;
        Effects.display(p, d);
        if (d == Display.FLARE) {
            dev.primordia.neoforge.vanilla.MonsterReads.flared(p);
            dev.primordia.neoforge.vanilla.PillagerPeople.frighten(p, dev.primordia.core.wild.MonsterSight.FLARE_RANGE);
        }
        power = SocialRules.withPack(power, packJoins(p, d));
        if (d == Display.CALL) {
            packAnswers(p);
            callForHelp(p);
            dev.primordia.neoforge.home.HomeFindWork.called(p);
        }
        dev.primordia.neoforge.civ.influence.Visitors.greet(p, d);
        dev.primordia.neoforge.civ.influence.Festivals.answer(p, d, power);
        int with = power;
        var trial = dev.primordia.neoforge.arena.Trial.of(p);
        if (trial != null) trial.answer(p, d, with);
        else wooed(p).ifPresent(c -> c.impress().answer(c, p, d, with));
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

    /**
     * Pack creatures close by that can make the same display join in (plan A5): each adds a quarter of your power,
     * up to two. Returns how many joined.
     */
    static int packJoins(ServerPlayer p, Display d) {
        int n = 0;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SocialRules.PACK_DISPLAY_RANGE),
                c -> c.isTame() && c.isOwnedBy(p) && !c.isDowned() && c.distanceTo(p) <= SocialRules.PACK_DISPLAY_RANGE)) {
            if (n >= SocialRules.PACK_DISPLAY_HELPERS) break;
            int theirs = c.genome().map(g -> SocialRules.powers(g, PartDataLoader.INSTANCE).getOrDefault(d, 0)).orElse(0);
            if (theirs <= 0) continue;
            n++;
            c.talk(dev.primordia.core.anim.BodyTalk.doing(d), dev.primordia.core.anim.BodyTalk.DISPLAY_TICKS);
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
            p.serverLevel().sendParticles(Motes.NOTE.type(), c.getX(), c.getY() + c.getBbHeight() + 0.4, c.getZ(),
                    3, 0.3, 0.1, 0.3, 1);
        }
        return n;
    }

    /**
     * Allied species answer your Call (plan R1): up to two of each Allied species close by come and fight beside
     * you for a minute, once per in-game day per species.
     */
    public static void callForHelp(ServerPlayer p) {
        Map<String, java.util.List<CreatureEntity>> bySpecies = new HashMap<>();
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(Reputation.CALL_HELP_RANGE),
                c -> c.isAlive() && !c.isTame() && c.aboard() == null && c.groupOwner().isEmpty() && !c.isApex() && !c.isGiant() && !c.isBaby()
                        && !dev.primordia.neoforge.tidepool.TidePool.isMicroSwimmer(c))) {
            String sp = species(c);
            if (!sp.isEmpty() && Reputation.answersCall(Relations.band(p, sp))) bySpecies.computeIfAbsent(sp, k -> new java.util.ArrayList<>()).add(c);
        }
        bySpecies.forEach((sp, list) -> {
            long[] count = counter(p, sp);
            if (count[3] > 0) return; // already came today
            count[3]++;
            list.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(p)));
            for (CreatureEntity c : list.subList(0, Math.min(Reputation.CALL_HELPERS, list.size()))) {
                c.helpFight(p, Reputation.CALL_HELP_TICKS);
            }
            String name = list.get(0).genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse("Your allies");
            Notify.bar(p, Notify.Tone.NEWS, "social.social.answer_call", name);
        });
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
        if (delta < 0) grudges(p).putLong("h:" + s, WorldClock.day(p.server)); // forgiveness starts over
        var change = Relations.changeStanding(p, s, PartySkills.warmth(p, delta));
        Reputation.Band before = change.before().band(), after = change.after().band();
        if (after != before) {
            // The species' name, not this creature's: a named one ("Brakin raid leader") read as "Brakin raid leaders".
            String name = c.genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse(c.getType().getDescription().getString());
            p.displayClientMessage(Notify.text("social.social.now_see_as", name, after.displayName.toLowerCase())
                    .withStyle(after.ordinal() > before.ordinal() ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        }
    }

    private static long[] counter(ServerPlayer p, String species) {
        long day = WorldClock.day(p.server);
        long[] c = daily.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>()).computeIfAbsent(species, k -> new long[]{day, 0, 0, 0, 0});
        if (c[0] != day) { c[0] = day; c[1] = 0; c[2] = 0; c[3] = 0; c[4] = 0; }
        return c;
    }

    /**
     * You (or your pack) killed something that was attacking a wild creature (plan R1): its species likes you
     * {@link Reputation#DEFEND} more, at most {@link Reputation#DEFENDS_PER_DAY} times a day.
     */
    public static void defended(ServerPlayer p, net.minecraft.world.entity.LivingEntity killed) {
        if (!(killed instanceof net.minecraft.world.entity.Mob m) || !(m.getTarget() instanceof CreatureEntity w) || w.isTame()
                || !w.isAlive() || w.groupOwner().isPresent()) return;
        String sp = species(w);
        if (sp.isEmpty() || (killed instanceof CreatureEntity k && species(k).equals(sp))) return;
        long[] count = counter(p, sp);
        if (!Reputation.defendPays((int) count[4])) return;
        count[4]++;
        changeReputation(p, w, Reputation.DEFEND);
        String name = w.genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse(w.getName().getString());
        Notify.bar(p, Notify.Tone.NEWS, "social.social.saw_defend_one_their", name);
    }

    // ---- forgiveness (plan R2) ---------------------------------------------------------------------------

    static final String GRUDGES = "PrimordiaGrudges";

    private static net.minecraft.nbt.CompoundTag grudges(ServerPlayer p) {
        var data = p.getPersistentData();
        if (!data.contains(GRUDGES)) data.put(GRUDGES, new net.minecraft.nbt.CompoundTag());
        return data.getCompound(GRUDGES);
    }

    /** Bad standing climbs back {@link Reputation#FORGIVE_PER_DAY} a day while you leave the species alone. */
    public static void forgive(ServerPlayer p) {
        long today = WorldClock.day(p.server);
        var g = grudges(p);
        Relations.speciesStandings(p).forEach((sp, standing) -> {
            if (standing >= Reputation.FORGIVE_FLOOR) return;
            // A grudge from before this version counts from today.
            if (!g.contains("h:" + sp)) g.putLong("h:" + sp, today);
            long since = Math.max(g.getLong("h:" + sp), g.contains("f:" + sp) ? g.getLong("f:" + sp) : 0);
            int after = Reputation.forgiven(standing, today - since);
            if (after == standing) return;
            g.putLong("f:" + sp, today);
            Relations.changeStanding(p, sp, after - standing);
        });
    }

    /** First meeting bonus, shared by both routes. */
    private static void firstMeeting(ServerPlayer p, CreatureEntity c) {
        if (!Relations.hasMet(p, species(c))) {
            int start = dev.primordia.neoforge.stage.Lineage.firstMeetingStanding(p, c.diet());
            if (start > 0) Relations.changeStanding(p, species(c), start); // a Grazer is welcome among plant-eaters
        }
        // Journals the species and pays the study ladder's Meet rung the first time (0.18).
        dev.primordia.neoforge.progress.StudyLadders.met(p, species(c), c.speciesName());
    }

    /** Called when an Impress encounter succeeds. */
    public static void impressed(ServerPlayer p, CreatureEntity c) {
        // Once per creature and player (0.18): a creature left wild by a full pack can't be impressed again for DNA.
        if (!c.markImpressedBy(p.getUUID())) return;
        dev.primordia.neoforge.home.HomeFindWork.impressed(p, c); // a find's guard settles it
        firstMeeting(p, c);
        long[] count = counter(p, species(c));
        Progression.giveDna(p, dev.primordia.core.progress.Instincts.atNight(SocialRules.impressDna(c.getMaxHealth(), (int) count[1]),
                dev.primordia.neoforge.progress.DailyInstincts.night(p)), "impressed " + c.getName().getString());
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.IMPRESS);
        count[1]++;
        changeReputation(p, c, Reputation.BEFRIEND);
        Evolution.set(p, Evolution.get(p).addActs(3, 0));
        dev.primordia.neoforge.progress.Goals.followLean(p);
        dev.primordia.neoforge.data.Journals.befriended(p, species(c), c.speciesName());
        dev.primordia.neoforge.nest.NestUpgrades.befriended(p, c);
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.speciesName(), dev.primordia.core.progress.StudyLadder.Rung.IMPRESS);
        Progression.learnPattern(p, c.genome());
        dev.primordia.neoforge.progress.LoopGoals.checkMilestone(p, c);
        // Impressed, it may shed a piece for you on the spot (creature loot, step 2).
        if (c.getRandom().nextDouble() < dev.primordia.core.remains.BodyPieces.IMPRESS_SHED_CHANCE)
            dev.primordia.neoforge.remains.BodyStudy.shed(p, c);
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
        dev.primordia.neoforge.data.Journals.befriended(p, species(c), c.speciesName());
        dev.primordia.neoforge.nest.NestUpgrades.befriended(p, c);
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.speciesName(), dev.primordia.core.progress.StudyLadder.Rung.IMPRESS);
        Progression.learnPattern(p, c.genome());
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
        dev.primordia.neoforge.data.Journals.hunted(p, species(c), c.speciesName());
        dev.primordia.neoforge.progress.StudyLadders.reach(p, species(c), c.speciesName(), dev.primordia.core.progress.StudyLadder.Rung.DEFEAT);
        dev.primordia.neoforge.progress.LoopGoals.checkMilestone(p, c);
        return dna;
    }

    /** Cleared between game tests. */
    public static void reset() {
        stance.get().clear();
        for (Display d : Display.values()) WorldClock.cooldowns().clearKind("display_" + d.name().toLowerCase(java.util.Locale.ROOT));
        daily.get().clear();
    }
}

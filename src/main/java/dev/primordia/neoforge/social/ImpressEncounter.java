package dev.primordia.neoforge.social;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.network.BefriendPayload;
import dev.primordia.neoforge.network.BodyTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.core.social.Taste;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One wild creature's side of the Impress encounter: who it is watching, its rapport, its current wish and the
 * players who have bored it today. It shows its wish as a mood, with its whole body ({@link BodyTalk}), and comes a step closer
 * for each right answer and backs off from each wrong one ({@code docs/befriending.md}).
 */
public final class ImpressEncounter {
    private UUID player;
    private int rapport;
    /** The rapport it takes: more for an alpha, or a knocked-out creature of a kind that hates you. */
    private int goal = SocialRules.RAPPORT_GOAL;
    private Taste.Wish wish;
    private long wishEnds;
    private boolean answered, foodGiven;
    /** Who has answered the wish shown now: as Spore's charm adds up from everyone on a side, each teammate may answer it once. */
    private final java.util.Set<UUID> answeredBy = new java.util.HashSet<>();
    private int misses, foodGifts;
    /** An alpha isn't won before it has eaten something its kind eats, given to it or taken from what its side carries (Sky, 30 Dec 2026). */
    private boolean hungry;
    /** Its side has been told that they carry nothing it eats. */
    private boolean foundNothing;
    /** It is making up its mind about you, and hasn't shown what it wishes for yet. */
    private boolean watching;
    /** It hides its wish: only keeping low and still helps. */
    private boolean shy;
    /** Since when it has shown its mood, and since when it has watched. */
    private long shownAt, watchedAt;
    /** Until when it backs off, and whether it is on its way somewhere of its own accord. */
    private long backsUntil;
    private boolean stepping;
    /** Where each of the side stood at the last look, and for how many seconds they have kept low and still. */
    private final Map<UUID, Vec3> stood = new HashMap<>();
    private int calmFor;
    /** Who it touches heads with, and until when. */
    private UUID touches;
    private long touchesUntil;
    private final Map<UUID, Long> snubbedUntil = new HashMap<>();

    private long startedAt;

    public boolean active() { return player != null; }

    /** When it began. */
    public long startedAt() { return startedAt; }

    public boolean isWith(Player p) { return p.getUUID().equals(player); }

    /**
     * True for the player who started the encounter and for their teammates: a teammate's matching display or
     * food adds to the same encounter, and the creature still joins the player who started it.
     */
    public boolean includes(Player p) {
        if (isWith(p)) return true;
        return player != null && p.getServer() != null && dev.primordia.neoforge.team.Teams.allied(p.getServer(), player, p.getUUID());
    }

    /** The player who started the encounter, if online; otherwise the one who just helped. */
    private ServerPlayer starter(ServerPlayer helper) {
        ServerPlayer s = player == null ? null : helper.server.getPlayerList().getPlayer(player);
        return s != null ? s : helper;
    }

    public int rapport() { return rapport; }

    /** Displays that missed the wish this encounter; it ends at SocialRules.MAX_MISSES. */
    public int misses() { return misses; }

    /** What it wishes for; empty while it is shy, and wishes only for quiet. */
    public Optional<Taste.Wish> wish() { return shy ? Optional.empty() : Optional.ofNullable(wish); }

    /** What its body shows. */
    public BodyTalk mood() {
        if (!active() || wish == null) return BodyTalk.NONE;
        if (watching) return BodyTalk.WATCH;
        if (shy) return BodyTalk.SHY;
        if (answered) return BodyTalk.NONE;
        return wish.isFood() ? BodyTalk.HUNGRY : BodyTalk.mood(wish.display().get());
    }

    public static Taste taste(CreatureEntity c) {
        var g = c.genome().orElseThrow();
        Taste t = Taste.generate(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(),
                SocialRules.powers(g, PartDataLoader.INSTANCE), c.diet());
        // Where sound doesn't carry (an airless planet), life speaks in light: it likes and asks for Glow alone.
        if (dev.primordia.neoforge.voyage.PlanetLife.silent(c.level())) return t.lightOnly();
        // A planet's apex answers its own world's voice (Selke: Dance, Scald: Flare, Brumal: Call) and nothing else.
        var planet = dev.primordia.neoforge.voyage.PlanetLife.apexOf(c);
        // The Keeper of the Kiln asks for every world's voice in turn.
        if (planet.isPresent() && planet.get().getValue().ring() == 0) return t.every();
        var voices = planet.map(e -> dev.primordia.neoforge.voyage.PlanetLife.voices(e.getValue())).orElse(java.util.List.of());
        return voices.isEmpty() ? t : t.only(voices);
    }

    /** The item shown in the wish bubble. */
    public static ItemStack icon(Taste.Wish wish, Taste taste) {
        if (wish.isFood()) {
            Item food = BuiltInRegistries.ITEM.get(ResourceLocation.parse(taste.food()));
            return new ItemStack(food == Items.AIR ? Items.APPLE : food);
        }
        return new ItemStack(switch (wish.display().get()) {
            case CALL -> dev.primordia.neoforge.Primordia.WISH_CALL.get();
            case DANCE -> dev.primordia.neoforge.Primordia.WISH_DANCE.get();
            case FLARE -> dev.primordia.neoforge.Primordia.WISH_FLARE.get();
            case GLOW -> dev.primordia.neoforge.Primordia.WISH_GLOW.get();
        });
    }

    /** The display a wish bubble's item stands for ({@link #icon}), or empty for a food wish. */
    public static Optional<Display> displayOf(ItemStack icon) {
        if (icon.is(dev.primordia.neoforge.Primordia.WISH_CALL.get())) return Optional.of(Display.CALL);
        if (icon.is(dev.primordia.neoforge.Primordia.WISH_DANCE.get())) return Optional.of(Display.DANCE);
        if (icon.is(dev.primordia.neoforge.Primordia.WISH_FLARE.get())) return Optional.of(Display.FLARE);
        if (icon.is(dev.primordia.neoforge.Primordia.WISH_GLOW.get())) return Optional.of(Display.GLOW);
        return Optional.empty();
    }

    /**
     * Creatures that are spoken to, not befriended: a rival city's visitors, an empire's envoy and its war parties.
     * No encounter starts with them, so no display or gift can win them over.
     */
    public static boolean spokenTo(net.minecraft.world.entity.Entity c) {
        return dev.primordia.neoforge.civ.influence.Visitors.isVisitor(c) || dev.primordia.neoforge.voyage.Empires.envoy(c)
                || dev.primordia.neoforge.voyage.Empires.warParty(c);
    }

    /** Server tick from the creature: start, run and end encounters. */
    public void tick(CreatureEntity c) {
        if (!(c.level() instanceof ServerLevel level) || c.isTame() || c.genome().isEmpty()
                || spokenTo(c)) { end(c); return; }
        long now = level.getGameTime();
        if (!active()) {
            if (c.tickCount % 10 != 0) return;
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, c.getBoundingBox().inflate(SocialRules.RANGE))) {
                if (!Social.inStance(p) || p.isSpectator() || p.distanceTo(c) > SocialRules.RANGE) continue;
                // One at a time: whoever is befriending one, or helping with it, is left alone by the others.
                if (Social.wooed(p).isPresent() || Social.restsFrom(p, now)) continue;
                if (mayStart(c, p, now) && !chosen(c, p, now)) continue;
                if (tryStart(c, p, now, c.tickCount % 100 == 0, false) != Opening.REFUSED) return;
            }
            return;
        }
        // Everyone of the starter's side who is in stance close by takes part, as Spore's charm adds up from a whole side.
        // It goes on while any of them stays; it watches the starter while they are there.
        java.util.List<ServerPlayer> side = level.getEntitiesOfClass(ServerPlayer.class, c.getBoundingBox().inflate(SocialRules.RANGE * 2),
                o -> includes(o) && Social.inStance(o) && !o.isSpectator() && o.distanceTo(c) <= SocialRules.RANGE * 1.5);
        if (side.isEmpty()) { end(c); return; }
        ServerPlayer p = side.stream().filter(this::isWith).findFirst().orElse(side.get(0));
        stand(c, p, now);
        c.getLookControl().setLookAt(p);
        boolean still = true;
        if (c.tickCount % 10 == 0) for (ServerPlayer o : side) {
            Vec3 was = stood.put(o.getUUID(), o.position());
            if (was != null && was.distanceTo(o.position()) > SocialRules.STILL) still = false;
        }
        if (watching) {
            if (!still && shownAt < watchedAt + SocialRules.WATCH_MOST) shownAt += 10; // it can't make up its mind about someone who won't stand still
            if (now >= shownAt) show(c, now);
        } else if (shy && !answered && c.tickCount % 10 == 0) {
            calmFor = still && side.stream().anyMatch(ServerPlayer::isShiftKeyDown) ? calmFor + 1 : 0;
            if (calmFor >= SocialRules.SHY_SECONDS * 2) settle(c, side, now);
            if (!active()) return;
        }
        if (asksToEat() && c.tickCount % 10 == 0 && now >= shownAt + SocialRules.ALPHA_SNIFFS && !sniffOut(c, side)) {
            if (!foundNothing) for (ServerPlayer o : side) Net.send(o, new BefriendPayload(c.getId(), BefriendPayload.NO_FOOD));
            foundNothing = true;
        }
        if (!active()) return;
        if (c.tickCount % 20 == 0) {
            boolean calm = false;
            for (ServerPlayer o : side) {
                if (o.isSprinting()) { // rushing at it spooks it
                    lose(SocialRules.SPRINT_SPOOK);
                    misses++;
                    if (failed(c, o, now)) return;
                } else if (o.isShiftKeyDown()) { // the calm way: it warms to each of you while you keep still
                    rapport += (int) Math.max(1, Math.round(SocialRules.CALM_PER_SECOND * c.rank().impressGain));
                    calm = true;
                }
            }
            if (calm && c.tickCount % 60 == 0) level.sendParticles(Motes.KIN.type(), c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
            rapport = SocialRules.held(rapport, goal, hungry);
            if (rapport >= goal) { succeed(c, starter(p)); return; }
            sync(c, taste(c));
        }
        if (asksToEat()) return; // it waits for as long as you stay, and holds nothing against you
        if (!watching && now >= wishEnds) {
            if (!answered && !shy && side.stream().noneMatch(ServerPlayer::isShiftKeyDown)) {
                lose(SocialRules.NO_ANSWER);
                misses++;
                if (failed(c, p, now)) return;
            }
            nextWish(c, now);
        }
    }

    /** Whether it would take an interest in this player by itself, as far as can be told without asking it ({@link #tryStart}). */
    private static boolean mayStart(CreatureEntity c, ServerPlayer p, long now) {
        return !Belongs.toSomebody(c) && c.genome().isPresent() && c.isAlive() && !c.impress().active() && !c.isBattling()
                && !(c.isKnockedOut() && c.outForOthers(p)) && !dev.primordia.neoforge.home.HomeFindWork.refusesImpress(p, c)
                && (c.isKnockedOut() || c.impress().snubbedUntil.getOrDefault(p.getUUID(), 0L) <= now)
                && (c.isKnockedOut() || Social.band(p, c) != dev.primordia.core.social.Reputation.Band.HOSTILE)
                && !c.wasImpressedBy(p.getUUID()) && !(c.isApex() && (c.guards(p) || !dev.primordia.neoforge.progress.Goals.mayCalm(p, c)));
    }

    /** Whether it is this one, of all that would, that takes an interest: the one the player looks at, or else the nearest. */
    private static boolean chosen(CreatureEntity c, ServerPlayer p, long now) {
        double mine = notice(c, p);
        for (CreatureEntity o : c.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SocialRules.RANGE), o -> o != c && o.distanceTo(p) <= SocialRules.RANGE)) {
            double its = notice(o, p);
            if ((its < mine || its == mine && o.getId() < c.getId()) && mayStart(o, p, now)) return false;
        }
        return true;
    }

    private static double notice(CreatureEntity c, ServerPlayer p) {
        Vec3 to = c.getBoundingBox().getCenter().subtract(p.getEyePosition());
        return SocialRules.notice(c.distanceTo(p), to.normalize().dot(p.getLookAngle()));
    }

    /** What came of a player's approach: an encounter started, the creature joined at once, or it turned them away. */
    public enum Opening { STARTED, JOINED, REFUSED }

    /**
     * Opens an encounter with {@code p} if the creature will have one. {@code tell} says why not, when it won't (the
     * tick tells every five seconds, a greeting always); a snub or a hostile species is only explained to a greeting,
     * since a player merely walking past in stance didn't ask.
     */
    private Opening tryStart(CreatureEntity c, ServerPlayer p, long now, boolean tell, boolean greeting) {
        if (Belongs.barred(p, c)) {
            if (greeting) Belongs.refuse(p, c, true);
            return Opening.REFUSED;
        }
        if (c.isBattling()) return Opening.REFUSED; // nobody is befriended in a battle (Sky, 26 Dec 2026)
        boolean out = c.isKnockedOut();
        if (out && c.outForOthers(p)) {
            if (greeting) Notify.bar(p, Notify.Tone.NOTE, "entity.stuns.claimed", c.getName().getString());
            return Opening.REFUSED;
        }
        // A find's guard that anyone has struck since it woke can't be won over: the first act decides.
        if (dev.primordia.neoforge.home.HomeFindWork.refusesImpress(p, c)) return Opening.REFUSED;
        // Fists up in social stance (a held-back fight): it isn't charmed by whoever is hitting it.
        if (!out && dev.primordia.neoforge.entity.Stuns.holdsBack(p) && c.getLastHurtByMob() == p && c.tickCount - c.getLastHurtByMobTimestamp() < 200) return Opening.REFUSED;
        if (!out && snubbedUntil.getOrDefault(p.getUUID(), 0L) > now) {
            if (greeting) say(p, c.getName().getString() + " is bored of you today. Try another creature.");
            return Opening.REFUSED;
        }
        if (c.isApex() && c.guards(p)) return Opening.REFUSED; // already calmed: nothing left to win, and no repeat toast
        if (c.wasImpressedBy(p.getUUID())) {
            // Already won over (its pack was full then): it joins once there is room, and pays nothing again.
            if (CreatureEntity.hasRoomFor(p)) {
                c.befriendBy(p);
                return Opening.JOINED;
            }
            if (tell) say(p, c.getName().getString() + " already likes you. Make room in your pack or a Nest to take it in.");
            return Opening.REFUSED;
        }
        if (!out && Social.band(p, c) == dev.primordia.core.social.Reputation.Band.HOSTILE) {
            if (greeting) say(p, c.getName().getString() + "'s kind hates you. It won't be greeted.");
            return Opening.REFUSED;
        }
        if (c.isApex() && !dev.primordia.neoforge.progress.Goals.mayCalm(p, c)) {
            if (tell && dev.primordia.neoforge.voyage.PlanetLife.isApex(c)) Notify.bar(p, Notify.Tone.NOTE, "voyage.life.apex_ignores");
            else if (tell) say(p, "The apex ignores you. Only a creature Allied with a species of its biome can calm it.");
            return Opening.REFUSED;
        }
        if (out && c.isAlpha() && !c.takeAlphaTry(p)) {
            if (tell || greeting) Notify.bar(p, Notify.Tone.NOTE, "entity.stuns.alpha_tried", c.getName().getString());
            return Opening.REFUSED;
        }
        start(c, p, now);
        return Opening.STARTED;
    }

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true);
    }

    /**
     * A greeting (onboarding step 2): the player right-clicked this creature with an empty hand, which is how a Spore
     * player says hello. Opens the encounter at once instead of waiting for the next scan. The caller has already
     * put the player in social stance.
     */
    public Opening greet(CreatureEntity c, ServerPlayer p) {
        if (!(c.level() instanceof ServerLevel level) || c.isTame() || c.genome().isEmpty()
                || spokenTo(c) || c.arena() != null) return Opening.REFUSED; // an arena's apex has a trial of its own
        if (isWith(p)) return Opening.STARTED;
        if (active() && includes(p)) {
            say(p, "You join in with " + c.getName().getString() + ". Answer its wishes too: your displays add up.");
            return Opening.STARTED;
        }
        if (active()) {
            say(p, c.getName().getString() + " is busy with someone else.");
            return Opening.REFUSED;
        }
        Opening o = tryStart(c, p, level.getGameTime(), true, true);
        // You turned to this one yourself: the one before it is left in peace.
        if (o == Opening.STARTED) for (CreatureEntity other : level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SocialRules.RANGE * 2), x -> x != c && x.impress().isWith(p)))
            other.impress().end(other);
        return o;
    }

    private void start(CreatureEntity c, ServerPlayer p, long now) {
        player = p.getUUID();
        startedAt = now;
        rapport = Social.band(p, c).startingRapport();
        dev.primordia.neoforge.data.Journals.met(p, Social.species(c), c.speciesName());
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.GREET);
        goal = SocialRules.goal(c.isAlpha());
        hungry = c.isAlpha() && c.diet() != dev.primordia.core.progress.Diet.NONE;
        foundNothing = false;
        if (c.isKnockedOut()) {
            goal = dev.primordia.core.companion.WeaponRules.goal(Social.band(p, c), c.isAlpha());
            rapport = 0;
        }
        misses = 0;
        foodGifts = 0;
        foodGiven = false;
        shy = false;
        stood.clear();
        backsUntil = 0;
        c.setTarget(null);
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CURIOUS);
        pick(c, false);
        // First it looks you over; one that lies knocked out has no such choice.
        watching = !c.isKnockedOut();
        watchedAt = now;
        shownAt = now + SocialRules.WATCH_TICKS;
        if (watching) tell(c);
        else show(c, now);
    }

    private void nextWish(CreatureEntity c, long now) {
        pick(c, true);
        show(c, now);
    }

    /** Decides what it wishes for next, or that it is shy, which one that was just answered wrongly always is. */
    private void pick(CreatureEntity c, boolean mayBeShy) {
        Taste taste = taste(c);
        boolean eats = hungry && rapport >= (int) (goal * SocialRules.ALPHA_HUNGERS); // the only time an alpha asks for food
        wish = eats ? new Taste.Wish(Optional.empty()) : taste.nextWish(new java.util.Random(c.getRandom().nextLong()), foodGiven || c.isAlpha());
        shy = !eats && mayBeShy && !taste.strict() && !c.isKnockedOut() && !shy && (hurt || c.getRandom().nextDouble() < SocialRules.SHY_CHANCE);
        hurt = false;
        answered = false;
        answeredBy.clear();
        calmFor = 0;
    }

    /** Whether the last answer was a wrong one. */
    private boolean hurt;

    /** Shows it, and from now on it can be answered. */
    private void show(CreatureEntity c, long now) {
        watching = false;
        shownAt = now;
        wishEnds = now + SocialRules.WISH_TICKS;
        if (player != null && !shy) dev.primordia.neoforge.voice.Voices.ask(c, wish.display());
        tell(c);
    }

    /** For pictures and tests: it shows this mood now, whatever it was about to do. */
    public void forTestsMood(CreatureEntity c, BodyTalk mood) {
        if (!active()) return;
        shy = mood == BodyTalk.SHY;
        wish = new Taste.Wish(shy ? Optional.of(Display.CALL) : mood.answer());
        answered = hurt = false;
        answeredBy.clear();
        calmFor = 0;
        show(c, c.level().getGameTime());
    }

    /** Shows its mood to everyone. */
    private void tell(CreatureEntity c) {
        c.talk(mood(), 0);
        sync(c, taste(c));
    }

    /** A shy one has had its quiet: it forgives you a slip, and comes out of itself. */
    private void settle(CreatureEntity c, java.util.List<ServerPlayer> side, long now) {
        rapport = SocialRules.held(rapport + SocialRules.SETTLED, goal, hungry);
        misses = Math.max(0, misses - 1);
        answered = true;
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CURIOUS);
        for (ServerPlayer o : side) Net.send(o, new BefriendPayload(c.getId(), BefriendPayload.SETTLED));
        if (rapport >= goal) { succeed(c, side.stream().filter(this::isWith).findFirst().orElse(side.get(0))); return; }
        wishEnds = Math.min(wishEnds, now + SocialRules.TEAM_PAUSE_TICKS);
        sync(c, taste(c));
    }

    /**
     * Where it stands: far off at first, a step closer with everything that wins it, and back again from a wrong answer. It never
     * comes nearer than you have earned, but it doesn't run from you if you walk up to it.
     */
    private void stand(CreatureEntity c, ServerPlayer p, long now) {
        if (c.isKnockedOut() || c.isApex() || c.isPassenger() || c.isNoAi() || c.isInWater() && !c.onGround()) {
            c.getNavigation().stop();
            return;
        }
        double gap = c.distanceTo(p) - (c.getBbWidth() + p.getBbWidth()) / 2, wants = SocialRules.stands(rapport / (double) goal);
        boolean back = now < backsUntil && gap < wants + 1;
        if (!back && gap <= wants + (stepping ? 0 : 0.4)) {
            stepping = false;
            c.getNavigation().stop();
            return;
        }
        if (stepping && c.tickCount % 10 != 0) return;
        stepping = true;
        if (back) {
            Vec3 away = c.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(2.5).add(c.position());
            c.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
        } else c.getNavigation().moveTo(p, 0.8);
    }

    private void sync(CreatureEntity c, Taste taste) {
        c.setImpressDisplay(active() && wish != null && !watching && !shy && !answered && !asksToEat() ? icon(wish, taste) : ItemStack.EMPTY, active() ? Math.max(0, rapport * SocialRules.RAPPORT_GOAL / goal) : -1);
    }

    /** A display key pressed by the player this creature is watching. */
    public void answer(CreatureEntity c, ServerPlayer p, Display d, int power) {
        if (!includes(p) || wish == null || asksToEat()) return;
        boolean right = !shy && wish.display().isPresent() && wish.display().get() == d;
        if (watching && !right) return; // it hasn't asked for anything yet
        if (!answeredBy.add(p.getUUID())) return;
        Taste taste = taste(c);
        ServerLevel level = (ServerLevel) c.level();
        if (right) {
            boolean inTime = watching || BodyTalk.mood(d).inTime(level.getGameTime() - shownAt);
            if (watching) wishEnds = level.getGameTime() + SocialRules.WISH_TICKS;
            watching = false;
            rapport += (int) Math.round(SocialRules.match(SocialRules.quality(power, taste.power()), taste.likes(d), c.rank().impressGain) * (inTime ? 1 : SocialRules.OUT_OF_TIME));
            rapport = SocialRules.held(rapport, goal, hungry);
            Net.send(p, new BefriendPayload(c.getId(), inTime ? BefriendPayload.RIGHT : BefriendPayload.EARLY));
            misses = 0;
            boolean first = !answered;
            answered = true;
            level.playSound(null, c.blockPosition(), PrimordiaSounds.IMPRESSED.get(), c.getSoundSource(), 0.6f, 1.0f + rapport / 200f);
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
            level.sendParticles(Motes.BOND.type(), c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
            if (rapport >= goal) { succeed(c, starter(p)); return; }
            // A short pause, then the next wish: long enough for a teammate to answer the same one.
            if (first) {
                wishEnds = Math.min(wishEnds, level.getGameTime() + SocialRules.TEAM_PAUSE_TICKS);
                c.talk(BodyTalk.NONE, 0);
            }
        } else {
            lose(SocialRules.wrong(taste.dislike() == d));
            misses++;
            answered = hurt = true;
            shy = false; // startled out of it, and back into it next
            Net.send(p, new BefriendPayload(c.getId(), BefriendPayload.WRONG));
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ANNOYED);
            if (failed(c, p, level.getGameTime())) return;
            backsUntil = level.getGameTime() + SocialRules.HURT_PAUSE_TICKS;
            wishEnds = Math.min(wishEnds, backsUntil);
            c.talk(BodyTalk.NONE, 0);
        }
        sync(c, taste);
    }

    /** Whether it is an alpha that waits to be fed. What it eats it never says: its kind has shown that to whoever befriended one. */
    public boolean asksToEat() { return active() && hungry && !watching && !shy && !answered && wish != null && wish.isFood(); }

    /** Takes one thing its kind eats from what any of its side carries: the plainest, so that it leaves the golden apples alone. */
    private boolean sniffOut(CreatureEntity c, java.util.List<ServerPlayer> side) {
        for (ServerPlayer o : side) {
            var pack = o.getInventory();
            ItemStack best = ItemStack.EMPTY;
            for (int i = 0; i < pack.getContainerSize(); i++) {
                ItemStack s = pack.getItem(i);
                if (!s.isEmpty() && c.isFood(s) && (best.isEmpty() || worth(s) < worth(best))) best = s;
            }
            if (!best.isEmpty() && giveFood(c, o, best)) return true;
        }
        return false;
    }

    private static int worth(ItemStack s) {
        var food = s.get(net.minecraft.core.component.DataComponents.FOOD);
        return s.getRarity().ordinal() * 1000 + (food == null ? 0 : food.nutrition());
    }

    /** Its favourite food, given at any point in the encounter (twice at most), and for a hungry alpha anything its kind eats. Returns true if the food was taken. */
    public boolean giveFood(CreatureEntity c, ServerPlayer p, ItemStack stack) {
        if (c.arena() != null) return c.arena().trial() != null && c.arena().trial().fed(p, stack);
        if (!includes(p) || wish == null || foodGifts >= SocialRules.MAX_FOOD_GIFTS) return false;
        Taste taste = taste(c);
        boolean loved = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(taste.food());
        if (!loved && !(hungry && c.isFood(stack))) return false;
        hungry = false;
        stack.consume(1, p);
        boolean asked = wish.isFood() && !answered && !shy && !watching;
        rapport += asked && loved ? SocialRules.FOOD_WISHED : SocialRules.FOOD_ANSWER;
        foodGifts++;
        foodGiven = true;
        if (asked) {
            answered = true;
            wishEnds = Math.min(wishEnds, c.level().getGameTime() + SocialRules.TEAM_PAUSE_TICKS);
            c.talk(BodyTalk.NONE, 0);
        }
        Net.send(p, new BefriendPayload(c.getId(), BefriendPayload.RIGHT));
        misses = 0;
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
        if (rapport >= goal) { succeed(c, starter(p)); return true; }
        sync(c, taste);
        return true;
    }

    /** Takes rapport away, but never below none at all: with nothing to lose yet, a first slip is one of three and not the end. */
    private void lose(int less) { rapport = Math.max(Math.min(rapport, 0), rapport + less); }

    private boolean failed(CreatureEntity c, ServerPlayer p, long now) {
        if (misses < SocialRules.MAX_MISSES) return false;
        snubbedUntil.put(p.getUUID(), now + SocialRules.SNUB_TICKS);
        if (player != null) snubbedUntil.put(player, now + SocialRules.SNUB_TICKS); // a teammate's slip bores it of the starter too
        p.displayClientMessage(Notify.text("social.impress_encounter.wasn_t_impressed_walks", c.getName().getString()), true);
        ((ServerLevel) c.level()).sendParticles(ParticleTypes.SMOKE, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 6, 0.2, 0.2, 0.2, 0.01);
        end(c);
        if (c.isKnockedOut()) c.wakeShy();
        return true;
    }

    private void succeed(CreatureEntity c, ServerPlayer p) {
        boolean out = c.isKnockedOut();
        end(c);
        Social.rest(p.getUUID(), c.level().getGameTime() + SocialRules.NEXT_AFTER_WON);
        Social.impressed(p, c);
        if (dev.primordia.neoforge.tribe.EarlyDeeds.befriended(p, c)) return; // it stays with its tribe
        c.befriendBy(p);
        if (c.isKnockedOut()) c.comeRound(dev.primordia.core.companion.WeaponRules.JOINS_AT);
        if (c.isRemoved() || !c.isAlive()) return; // it went straight to your Nest
        c.talk(BodyTalk.TOUCH, BodyTalk.TOUCH_TICKS);
        Net.near(p, new BodyTalkPayload(p.getId(), BodyTalk.TOUCH.ordinal(), BodyTalk.TOUCH_TICKS));
        if (!out && !c.isApex()) {
            touches = p.getUUID();
            touchesUntil = c.level().getGameTime() + BodyTalk.TOUCH_TICKS + BACK_TICKS;
        }
        String land = c.level().getBiome(c.blockPosition()).unwrapKey().map(k -> k.location().toLanguageKey("biome")).orElse("");
        boolean yours = c.isTame() && c.isOwnedBy(p);
        if (yours) {
            c.nameIfKept();
            namedBy = p.getUUID();
            nameUntil = c.level().getGameTime() + NAME_TICKS;
        }
        Net.send(p, new BefriendPayload(c.getId(), BefriendPayload.TRUST, c.speciesName(), land,
                yours ? c.givenName() : ""));
    }

    /** A new friend can be named by whoever won it for this long; after that it takes a Name Tag. */
    private static final int NAME_TICKS = 20 * 60 * 5;

    /** Whether it came to trust someone in the last fifteen seconds. */
    public boolean justWon(long now) { return nameUntil - now > NAME_TICKS - 20 * 15; }
    private UUID namedBy;
    private long nameUntil;

    public boolean mayName(CreatureEntity c, Player p) {
        return p.getUUID().equals(namedBy) && c.isTame() && c.isOwnedBy(p) && c.level().getGameTime() < nameUntil;
    }

    /** After the touch it steps back for at most this long, to this far from edge to edge: head against head you can't see it to name it. */
    private static final int BACK_TICKS = 40;
    private static final double BACK_TO = 2;

    /** Whether it is still at that. */
    boolean touching(CreatureEntity c) { return touches != null && c.level().getGameTime() <= touchesUntil && c.getTarget() == null; }

    /** It comes up to whoever it has just come to trust, touches heads and steps back ({@link TouchGoal}). */
    public void touch(CreatureEntity c) {
        if (touches == null) return;
        Player p = c.level().getPlayerByUUID(touches);
        if (p == null || c.level().getGameTime() >= touchesUntil || c.getTarget() != null || c.isPassenger() || p.isPassenger() || p.distanceTo(c) > SocialRules.RANGE * 1.5) {
            touches = null;
            if (c.talk() == BodyTalk.TOUCH) c.talk(BodyTalk.NONE, 0);
            return;
        }
        c.getLookControl().setLookAt(p);
        double gap = c.distanceTo(p) - (c.getBbWidth() + p.getBbWidth()) / 2;
        if (c.level().getGameTime() >= touchesUntil - BACK_TICKS) {
            if (c.talk() == BodyTalk.TOUCH) c.talk(BodyTalk.NONE, 0);
            c.getNavigation().stop();
            if (gap < BACK_TO) c.getMoveControl().strafe(-0.6f, 0); // facing you all the while
            else touches = null;
            return;
        }
        if (gap > 0.35) c.getMoveControl().setWantedPosition(p.getX(), p.getY(), p.getZ(), 0.8);
        else c.getNavigation().stop();
    }

    /** Ends the encounter (also when the creature is attacked). */
    public void end(CreatureEntity c) {
        boolean was = active();
        if (was) Social.rest(player, c.level().getGameTime() + SocialRules.NEXT_AFTER_LOST);
        player = null;
        wish = null;
        watching = shy = stepping = hurt = false;
        if (was) {
            c.setImpressDisplay(ItemStack.EMPTY, -1);
            c.talk(BodyTalk.NONE, 0);
        }
    }
}

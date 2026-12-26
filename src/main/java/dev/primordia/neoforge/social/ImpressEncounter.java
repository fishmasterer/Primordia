package dev.primordia.neoforge.social;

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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One wild creature's side of the Impress encounter: who it is watching, its rapport, its current wish and the
 * players who have bored it today. The wish and rapport are synced to clients for the bubble over its head.
 */
public final class ImpressEncounter {
    private UUID player;
    private int rapport;
    /** The rapport it takes: more for a knocked-out creature of a kind that hates you, or an alpha. */
    private int goal = SocialRules.RAPPORT_GOAL;
    private Taste.Wish wish;
    private long wishEnds;
    private boolean answered, foodGiven;
    /** Who has answered the wish shown now: as Spore's charm adds up from everyone on a side, each teammate may answer it once. */
    private final java.util.Set<UUID> answeredBy = new java.util.HashSet<>();
    private int misses, foodGifts;
    private final Map<UUID, Long> snubbedUntil = new HashMap<>();

    public boolean active() { return player != null; }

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

    public Optional<Taste.Wish> wish() { return Optional.ofNullable(wish); }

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
        if (icon.is(Items.NOTE_BLOCK)) return Optional.of(Display.CALL);
        if (icon.is(Items.RABBIT_FOOT)) return Optional.of(Display.DANCE);
        if (icon.is(Items.BLAZE_POWDER)) return Optional.of(Display.FLARE);
        if (icon.is(Items.GLOWSTONE_DUST)) return Optional.of(Display.GLOW);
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
        c.getNavigation().stop();
        c.getLookControl().setLookAt(p);
        if (c.tickCount % 20 == 0) {
            boolean calm = false;
            for (ServerPlayer o : side) {
                if (o.isSprinting()) { // rushing at it spooks it
                    rapport += SocialRules.SPRINT_SPOOK;
                    misses++;
                    if (failed(c, o, now)) return;
                } else if (o.isShiftKeyDown()) { // the calm way: it warms to each of you while you keep still
                    rapport += (int) Math.max(1, Math.round(SocialRules.CALM_PER_SECOND * c.rank().impressGain));
                    calm = true;
                }
            }
            if (calm && c.tickCount % 60 == 0) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
            if (rapport >= goal) { succeed(c, starter(p)); return; }
            sync(c, taste(c));
        }
        if (now >= wishEnds) {
            if (!answered && side.stream().noneMatch(ServerPlayer::isShiftKeyDown)) {
                rapport += SocialRules.NO_ANSWER;
                misses++;
                if (failed(c, p, now)) return;
            }
            nextWish(c, now);
        }
    }

    /** What came of a player's approach: an encounter started, the creature joined at once, or it turned them away. */
    public enum Opening { STARTED, JOINED, REFUSED }

    /**
     * Opens an encounter with {@code p} if the creature will have one. {@code tell} says why not, when it won't (the
     * tick tells every five seconds, a greeting always); a snub or a hostile species is only explained to a greeting,
     * since a player merely walking past in stance didn't ask.
     */
    private Opening tryStart(CreatureEntity c, ServerPlayer p, long now, boolean tell, boolean greeting) {
        if (dev.primordia.neoforge.tribe.RivalCamps.unwonMember(c) && !dev.primordia.neoforge.tribe.EarlyDeeds.mayBefriend(p, c)) {
            if (greeting && dev.primordia.neoforge.tribe.EarlyDeeds.refuses(p, c)) return Opening.REFUSED;
            if (greeting && dev.primordia.neoforge.tribe.RivalCamps.isChief(c)) dev.primordia.neoforge.tribe.RivalCamps.chiefTalk(p, c);
            else if (greeting) dev.primordia.neoforge.tribe.RivalCamps.refuseBefriend(p, c);
            return Opening.REFUSED;
        }
        if (dev.primordia.neoforge.civ.CityFolk.is(c)) {
            if (greeting) dev.primordia.neoforge.civ.CityFolk.refuseBefriend(p, c);
            return Opening.REFUSED;
        }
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
                || spokenTo(c)) return Opening.REFUSED;
        if (isWith(p)) return Opening.STARTED;
        if (active() && includes(p)) {
            say(p, "You join in with " + c.getName().getString() + ". Answer its wishes too: your displays add up.");
            return Opening.STARTED;
        }
        if (active()) {
            say(p, c.getName().getString() + " is busy with someone else.");
            return Opening.REFUSED;
        }
        return tryStart(c, p, level.getGameTime(), true, true);
    }

    private void start(CreatureEntity c, ServerPlayer p, long now) {
        player = p.getUUID();
        rapport = Social.band(p, c).startingRapport();
        dev.primordia.neoforge.data.Journals.met(p, Social.species(c), c.getName().getString());
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.GREET);
        goal = SocialRules.RAPPORT_GOAL;
        if (c.isKnockedOut()) {
            goal = dev.primordia.core.companion.WeaponRules.goal(Social.band(p, c), c.isAlpha());
            rapport = 0;
        }
        misses = 0;
        foodGifts = 0;
        foodGiven = false;
        p.displayClientMessage(Notify.text("social.impress_encounter.copy_display_offer_favourite"), true);
        c.setTarget(null);
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CURIOUS);
        nextWish(c, now);
    }

    private void nextWish(CreatureEntity c, long now) {
        Taste taste = taste(c);
        wish = taste.nextWish(new java.util.Random(c.getRandom().nextLong()), foodGiven);
        wishEnds = now + SocialRules.WISH_TICKS;
        answered = false;
        answeredBy.clear();
        if (player != null) dev.primordia.neoforge.voice.Voices.ask(c, wish.display());
        sync(c, taste);
    }

    private void sync(CreatureEntity c, Taste taste) {
        c.setImpressDisplay(active() && wish != null ? icon(wish, taste) : ItemStack.EMPTY, active() ? Math.max(0, rapport * SocialRules.RAPPORT_GOAL / goal) : -1);
    }

    /** A display key pressed by the player this creature is watching. */
    public void answer(CreatureEntity c, ServerPlayer p, Display d, int power) {
        if (!includes(p) || wish == null || !answeredBy.add(p.getUUID())) return;
        Taste taste = taste(c);
        ServerLevel level = (ServerLevel) c.level();
        if (wish.display().isPresent() && wish.display().get() == d) {
            rapport += SocialRules.match(SocialRules.quality(power, taste.power()), taste.likes(d), c.rank().impressGain);
            misses = 0;
            boolean first = !answered;
            answered = true;
            level.playSound(null, c.blockPosition(), PrimordiaSounds.IMPRESSED.get(), c.getSoundSource(), 0.6f, 1.0f + rapport / 200f);
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
            level.sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
            if (rapport >= goal) { succeed(c, starter(p)); return; }
            // A short pause, then the next wish: long enough for a teammate to answer the same one.
            if (first) wishEnds = Math.min(wishEnds, level.getGameTime() + SocialRules.TEAM_PAUSE_TICKS);
        } else {
            rapport += SocialRules.wrong(taste.dislike() == d);
            misses++;
            answered = true;
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ANNOYED);
            if (failed(c, p, level.getGameTime())) return;
        }
        sync(c, taste);
    }

    /** Its favourite food, given at any point in the encounter (twice at most). Returns true if the food was taken. */
    public boolean giveFood(CreatureEntity c, ServerPlayer p, ItemStack stack) {
        if (!includes(p) || wish == null || foodGifts >= SocialRules.MAX_FOOD_GIFTS) return false;
        Taste taste = taste(c);
        if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(taste.food())) return false;
        stack.consume(1, p);
        boolean asked = wish.isFood() && !answered;
        rapport += asked ? SocialRules.FOOD_WISHED : SocialRules.FOOD_ANSWER;
        foodGifts++;
        foodGiven = true;
        if (asked) answered = true;
        misses = 0;
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
        if (rapport >= goal) { succeed(c, starter(p)); return true; }
        sync(c, taste);
        return true;
    }

    private boolean failed(CreatureEntity c, ServerPlayer p, long now) {
        // 0.15.3: only a negative meter or three misses end it; a neutral start at 0 no longer fails on its first slip.
        if (rapport >= 0 && misses < SocialRules.MAX_MISSES) return false;
        snubbedUntil.put(p.getUUID(), now + SocialRules.SNUB_TICKS);
        if (player != null) snubbedUntil.put(player, now + SocialRules.SNUB_TICKS); // a teammate's slip bores it of the starter too
        p.displayClientMessage(Notify.text("social.impress_encounter.wasn_t_impressed_walks", c.getName().getString()), true);
        ((ServerLevel) c.level()).sendParticles(ParticleTypes.SMOKE, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 6, 0.2, 0.2, 0.2, 0.01);
        end(c);
        if (c.isKnockedOut()) c.wakeShy();
        return true;
    }

    private void succeed(CreatureEntity c, ServerPlayer p) {
        end(c);
        Social.impressed(p, c);
        if (dev.primordia.neoforge.tribe.EarlyDeeds.befriended(p, c)) return; // it stays with its tribe
        c.befriendBy(p);
        if (c.isKnockedOut()) c.comeRound(dev.primordia.core.companion.WeaponRules.JOINS_AT);
    }

    /** Ends the encounter (also when the creature is attacked). */
    public void end(CreatureEntity c) {
        boolean was = active();
        player = null;
        wish = null;
        if (was) c.setImpressDisplay(ItemStack.EMPTY, -1);
    }
}

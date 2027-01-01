package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.people.Greeting;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Taste;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * A talk with a ruler, a governor or a lord opens with body language ({@link Greeting}, docs/city-dealings.md, "Before a talk"): they show their mood, and
 * the player answers with a display of their own body or with nothing. Once for each town and city, or lord met on the road, every few days; else the talk
 * begins at once. What is kept is the day of the last one, among the town's progress with the city.
 */
public final class Greetings {
    private Greetings() {}

    private static final String ROUTE = "greeting", ACT = "greet:", NONE = "none";
    /** Who speaks for a city, at its bell or in its Hall. */
    public static final String CITY = "city";
    /** How long a mood is held if nobody answers it, in ticks. */
    private static final int WAITS = 30 * 20;

    /** What a lord met on the road is kept under. */
    public static String lord(UUID lord) {
        return "lord:" + lord;
    }

    private static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    /** Whether they wait to be greeted by this player's town. A city the town holds knows it well enough. */
    public static boolean due(ServerPlayer p, RivalCity c, String who) {
        Town t = town(p).orElse(null);
        return t != null && CityChain.counts(p.server, c.id()) && CityPeople.of(p.server, c).isPresent()
                && RivalCityData.get(p.server).existing(c.id(), t.id()).filter(CityStanding::holds).isEmpty()
                && Greeting.due(RivalCities.progress(p.server, c.id(), t.id(), ROUTE, who), Dealings.online(p.server, t.id()));
    }

    /** The page before the talk. False if there is none now, or this player has no screen for it: the talk begins at once. */
    public static boolean first(ServerPlayer p, RivalCity c, String who, Entity speaker, Component name) {
        if (!due(p, c, who) || !Net.send(p, page(p, c, speaker.getId(), name))) return false;
        if (speaker instanceof CreatureEntity body) body.talk(BodyTalk.mood(Greeting.mood(taste(p, c))), WAITS);
        return true;
    }

    private static Taste taste(ServerPlayer p, RivalCity c) {
        return CityPeople.of(p.server, c).orElseThrow().taste();
    }

    /** The mood of who the player faces, and every display their own body has. */
    public static CityTalkPayload page(ServerPlayer p, RivalCity c, int speaker, Component name) {
        Town t = town(p).orElseThrow();
        Taste taste = taste(p, c);
        int relation = RivalCities.relation(p.server, c, t);
        boolean known = RivalCityData.get(p.server).existing(c.id(), t.id()).filter(s -> CitySheet.known(s, relation, TownSavedData.get(p.server).onlineDays(t.id()))).isPresent();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        for (Display d : Display.values()) {
            int power = Social.power(p, d);
            if (power <= 0) continue;
            String hint = Notify.text("civ.greet.strength", power).getString();
            if (known) hint += " " + (taste.likes(d) ? Notify.text("civ.greet.like", taste.power()) : Notify.text(taste.dislike() == d ? "civ.greet.dislike" : "civ.greet.neither")).getString();
            acts.add(new CityTalkPayload.Action(ACT + id(d), word(d).getString(), hint, true));
        }
        acts.add(new CityTalkPayload.Action(ACT + NONE, Notify.text("civ.greet.none").getString(), Notify.text("civ.greet.none.does").getString(), true));
        return new CityTalkPayload(speaker, c.id().toString(), name, Notify.text("civ.greet.said"), List.of(Notify.text("civ.greet.mood." + id(Greeting.mood(taste)), name)), acts, relation, RivalCities.feeling(p.server, c, t));
    }

    private static String id(Display d) {
        return d.name().toLowerCase(Locale.ROOT);
    }

    private static Component word(Display d) {
        return Notify.text("civ.greet.display." + id(d));
    }

    public static boolean is(String action) {
        return action.startsWith(ACT);
    }

    /**
     * What the player answers on that page. The body is seen to do it, the city makes of it what its people would, and the day is kept. Returns what came of
     * it, for the talk that now begins; empty if nobody waited for it.
     */
    public static Optional<Component> answer(ServerPlayer p, RivalCity c, String who, Entity speaker, String action) {
        if (!is(action) || !due(p, c, who)) return Optional.empty();
        Town t = town(p).orElseThrow();
        String what = action.substring(ACT.length());
        Display shown = null;
        for (Display d : Display.values()) if (id(d).equals(what)) shown = d;
        int power = shown == null ? 0 : Social.power(p, shown);
        if (!what.equals(NONE) && power <= 0) return Optional.empty(); // not a display this body has
        RivalCities.putProgress(p.server, c.id(), t.id(), ROUTE, who, Greeting.kept(Dealings.online(p.server, t.id())));
        Greeting.How how = Greeting.judge(taste(p, c), shown, power);
        if (shown != null) Social.show(p, shown);
        if (speaker instanceof CreatureEntity body) switch (how) {
            case LIKED -> body.talk(BodyTalk.doing(shown), BodyTalk.DISPLAY_TICKS); // and does it back
            case DISLIKED -> body.talk(BodyTalk.SHY, 2 * BodyTalk.DISPLAY_TICKS);
            case WEAK, PLAIN, SILENT -> body.talk(BodyTalk.NONE, 0);
        }
        int by = Greeting.worth(how);
        if (by != 0) by = RivalCities.warm(p.server, c.id(), t.id(), by, "a " + word(shown).getString() + (how == Greeting.How.LIKED ? " they liked" : how == Greeting.How.WEAK ? " they liked, but a weak one" : " they can't stand") + ", before a talk");
        return Optional.of(shown == null ? Notify.text("civ.greet.how.silent") : Notify.text("civ.greet.how." + how.id(), word(shown), by > 0 ? "+" + by : "" + by));
    }
}

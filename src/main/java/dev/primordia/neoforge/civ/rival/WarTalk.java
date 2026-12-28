package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TownWarRules;
import dev.primordia.core.civ.rival.WarPayRules;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.civ.rival.OathRules;
import dev.primordia.neoforge.civ.war.HeldTowns;
import dev.primordia.neoforge.civ.war.Oaths;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.civ.war.WarPayments;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a town says about war and peace to whoever speaks for a rival side (docs/town-wars.md): its chief at the bell ({@link CityTalk}), or its ruler met
 * on the road ({@link dev.primordia.neoforge.civ.field.LordMeetings}). Both show the same words and do the same things; only the page around them differs.
 */
public final class WarTalk {
    private WarTalk() {}

    private static final String WAR = "war", WAR_YES = "war:yes", PEACE = "peace", PEACE_YES = "peace:yes", PEACE_NO = "peace:no", PEACE_PAY = "peace:pay", PEACE_PAY_YES = "peace:pay:yes:",
            PAY_OFF = "peace:payoff", TOWN_BACK = "town:back", TAKE_IN = "city:back", RANSOM = "captive:ransom:", FREE = "captive:free:",
            OATH = "oath", OATH_YES = "oath:yes", OATH_LEAVE = "oath:leave", OATH_LEAVE_YES = "oath:leave:yes";

    /** What is said back. With {@code more} it is a page of its own that asks once again, under {@code note}; without, the first page again. */
    public record Answer(String said, String note, List<CityTalkPayload.Action> more) {
        Answer(String said) { this(said, "", List.of()); }
    }

    public static boolean is(String action) {
        return action.equals(WAR) || action.equals(WAR_YES) || action.equals(PEACE) || action.equals(PEACE_YES) || action.equals(PEACE_NO) || action.equals(PEACE_PAY) || action.startsWith(PEACE_PAY_YES)
                || action.equals(PAY_OFF) || action.equals(TOWN_BACK) || action.equals(TAKE_IN) || action.startsWith(RANSOM) || action.startsWith(FREE)
                || action.equals(OATH) || action.equals(OATH_YES) || action.equals(OATH_LEAVE) || action.equals(OATH_LEAVE_YES);
    }

    private static CityTalkPayload.Action action(String id, String label, String hint, Optional<Component> no) {
        return new CityTalkPayload.Action(id, label, no.map(Component::getString).orElse(hint), no.isEmpty());
    }

    private static String sum(int n) {
        return Money.number(n) + " [money]";
    }

    /** What can be said about a war that is on, or a peace that is paid for, the most pressing first. */
    public static List<CityTalkPayload.Action> peace(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (TownSides.enabled() && TownSides.war(server, c, t).isPresent()) {
            Optional<Component> leader = t.leader().equals(p.getUUID()) ? Optional.empty() : Optional.of(Notify.text("civ.town_war.leader", t.name()));
            if (TownSides.offered(server, c, t)) acts.addAll(List.of(action(PEACE_YES, "Accept the peace", "The war with " + Civilizations.label(server, c) + " is over, and neither begins another for " + WarRules.REST + " days." + theyPay(server, c, t), leader),
                    action(PEACE_NO, "Refuse the peace", "The war goes on.", leader)));
            else acts.add(action(PEACE, "Ask for peace", "It says yes if the war goes badly enough for it. If it says no, you can't ask again for " + TownWarRules.ASK_AGAIN + " days.", TownSides.askRefusal(p, c, t)));
            int pay = TownSides.price(server, c, t);
            if (pay > 0) acts.add(1, action(PEACE_PAY, "Buy peace (" + sum(pay) + " a day)", "It would not give you peace for nothing, the war goes its way. For " + sum(pay) + " a day from your town's fund, for "
                    + WarPayRules.DAYS + " days played, it will.", leader));
        }
        Unrest.asks(server, c, t).ifPresent(r -> acts.add(action(TAKE_IN, "Take " + c.name() + " in again", "It was yours before lords took it, and is yours again if you say so."
                + Unrest.against(server, r).map(by -> " That is war with " + by + " at once.").orElse(""), Unrest.refusal(p, t, r))));
        if (HeldTowns.sells(server, c, t)) acts.add(action(TOWN_BACK, "Buy your town back (" + sum(HeldTowns.price(server, t)) + ")",
                Civilizations.label(server, c) + " holds " + t.name() + ". For this its troops march home and the town is yours as it was. Any peace does the same.", HeldTowns.buyRefusal(p, t)));
        // Leaders of this side whom the town holds: their side pays for them, or the town lets them go.
        acts.addAll(captives(p, t, theirs(server, c, t)));
        WarPayments.between(server, t.id(), RealmWars.side(server, c.id())).filter(x -> x.from().equals(t.id())).ifPresent(x ->
                acts.add(action(PAY_OFF, "Pay off the peace (" + sum(x.rest()) + ")", "Your town pays " + sum(x.daily()) + " a day for " + x.left() + " more days. This pays all of it now.", WarPayments.payOffRefusal(p, t, x))));
        return acts;
    }

    /** What a town can do with leaders it holds ({@link dev.primordia.neoforge.civ.war.LordCaptives}). */
    static List<CityTalkPayload.Action> captives(ServerPlayer p, Town t, List<dev.primordia.core.civ.roam.CaptiveLord> all) {
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Optional<Component> leader = t.leader().equals(p.getUUID()) ? Optional.empty() : Optional.of(Notify.text("civ.town_war.leader", t.name()));
        for (dev.primordia.core.civ.roam.CaptiveLord held : all) {
            String who = dev.primordia.neoforge.civ.war.LordCaptives.name(p.server, held), of = dev.primordia.neoforge.civ.war.Clans.home(p.server, held.city()).map(RivalCity::name).orElse("?");
            acts.add(action(RANSOM + held.city(), "Take ransom for " + who + " (" + sum(dev.primordia.neoforge.civ.war.LordCaptives.price(p.server, held)) + ")",
                    who + " of " + of + " is your town's captive. Their side pays this into your town's fund, and they go home. The longer you hold them, the more it pays.", leader));
            acts.add(action(FREE + held.city(), "Let " + who + " go", "For nothing. " + of + " thinks better of your town for it (+" + dev.primordia.core.civ.roam.CaptiveLord.GOODWILL + ").", leader));
        }
        return acts;
    }

    /** One of those is done, by the town's leader. Empty if it isn't one of those, or can't be done. */
    static Optional<Answer> settle(ServerPlayer p, Town t, String action, List<dev.primordia.core.civ.roam.CaptiveLord> all) {
        boolean ransom = action.startsWith(RANSOM);
        if (!ransom && !action.startsWith(FREE)) return Optional.empty();
        String id = action.substring((ransom ? RANSOM : FREE).length());
        dev.primordia.core.civ.roam.CaptiveLord held = all.stream().filter(h -> h.city().toString().equals(id)).findFirst().orElse(null);
        if (held == null || !t.leader().equals(p.getUUID())) return Optional.empty();
        String who = dev.primordia.neoforge.civ.war.LordCaptives.name(p.server, held);
        if (ransom) {
            int paid = dev.primordia.neoforge.civ.war.LordCaptives.ransom(p.server, held.city());
            return paid <= 0 ? Optional.empty() : Optional.of(new Answer("Here is your " + sum(paid) + ". Send " + who + " home to us."));
        }
        return dev.primordia.neoforge.civ.war.LordCaptives.release(p.server, held.city(), true) ? Optional.of(new Answer("You let " + who + " go for nothing? We will remember that, " + t.name() + ".")) : Optional.empty();
    }

    /** The leaders of a city's side whom a town holds. */
    static List<dev.primordia.core.civ.roam.CaptiveLord> theirs(MinecraftServer server, RivalCity c, Town t) {
        java.util.UUID side = RealmWars.side(server, c.id());
        return dev.primordia.neoforge.civ.war.LordCaptives.held(server, t.id()).stream().filter(h -> side.equals(RealmWars.side(server, h.city()))).toList();
    }

    /** The war a town could declare on this side. */
    public static Optional<CityTalkPayload.Action> war(ServerPlayer p, RivalCity c, Town t) {
        if (!TownSides.mayDeclare(p.server, c, t)) return Optional.empty();
        return Optional.of(action(WAR, "Declare war", "On " + Civilizations.label(p.server, c) + ". Only your town's leader can.", TownSides.declareRefusal(p, c, t)));
    }

    /** The oath a town could swear to this ruler, or the one it could break (docs/serving-a-ruler.md). Nothing with one who rules no side, or while it serves another. */
    public static Optional<CityTalkPayload.Action> oath(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!Oaths.offers(server, c, t)) return Optional.empty();
        if (Oaths.serves(server, t.id(), c.id()))
            return Optional.of(action(OATH_LEAVE, "Leave their service", "Your town serves " + Civilizations.label(server, c) + " and is paid " + sum(Oaths.pay(server, t)) + " at dawn. Only your town's leader can end that.", Oaths.leaveRefusal(p, t)));
        if (Oaths.of(server, t.id()).isPresent()) return Optional.empty();
        return Optional.of(action(OATH, "Swear to serve them", "Your town fights the wars of " + Civilizations.label(server, c) + " and is paid for it. Only your town's leader can.", Oaths.swearRefusal(p, c, t)));
    }

    private static String theyPay(MinecraftServer server, RivalCity c, Town t) {
        int pay = WarPayments.owes(server, RealmWars.side(server, c.id()), TownSides.id(server, t.id()));
        return pay <= 0 ? "" : " It pays your town " + sum(pay) + " a day for " + WarPayRules.DAYS + " days played, as far as its markets hold that much.";
    }

    /** One of these said. Empty when it could not be done: it is refused, or no longer so. */
    public static Optional<Answer> act(ServerPlayer p, RivalCity c, Town t, String action) {
        if (action.startsWith(PEACE_PAY_YES)) {
            int pay;
            try {
                pay = Integer.parseInt(action.substring(PEACE_PAY_YES.length()));
            } catch (NumberFormatException x) {
                return Optional.empty();
            }
            return Optional.of(new Answer(TownSides.buy(p, c, t, pay) ? "Then it is peace, as long as " + t.name() + " pays what it said." : "That is no longer the price. Ask me again."));
        }
        if (action.startsWith(RANSOM) || action.startsWith(FREE)) return settle(p, t, action, theirs(p.server, c, t));
        switch (action) {
            case OATH -> {
                if (Oaths.offers(p.server, c, t) && Oaths.swearRefusal(p, c, t).isEmpty())
                    return Optional.of(new Answer("You would put " + t.name() + " under our banner? Say it once more and we take your word.", "Your town keeps its land, its fund and the cities it holds. From now on the wars of "
                            + Civilizations.label(p.server, c) + " are yours and so is its peace: you declare no war and make no peace yourselves. At every dawn one of you is here for, it pays your town half your troops' wages, now "
                            + sum(Oaths.pay(p.server, t)) + ", and " + sum(OathRules.HEAD) + " for each of its enemies your troops strike down, up to " + sum(OathRules.HEADS_A_DAY) + " a day. Leaving costs you its good opinion (-"
                            + OathRules.BROKEN + "), and nobody takes your oath for " + OathRules.WAIT + " days.", List.of(new CityTalkPayload.Action(OATH_YES, "Swear the oath", "Its wars begin for you at once.", true))));
            }
            case OATH_YES -> {
                if (Oaths.swear(p, c, t)) return Optional.of(new Answer("Then " + t.name() + " rides with " + c.name() + ". Our enemies are yours. Do not make us regret it."));
            }
            case OATH_LEAVE -> {
                if (Oaths.serves(p.server, t.id(), c.id()) && Oaths.leaveRefusal(p, t).isEmpty())
                    return Optional.of(new Answer("You would take back your word, " + t.name() + "?", "You are at peace with its enemies at once, and there is a truce of " + OathRules.TRUCE + " days between you and "
                            + Civilizations.label(p.server, c) + ". It thinks less of your town (-" + OathRules.BROKEN + "), your pay ends, and nobody takes your oath for " + OathRules.WAIT + " days.",
                            List.of(new CityTalkPayload.Action(OATH_LEAVE_YES, "Break the oath", "There is no taking this back.", true))));
            }
            case OATH_LEAVE_YES -> {
                if (Oaths.serves(p.server, t.id(), c.id()) && Oaths.leave(p, t)) return Optional.of(new Answer("Go, then. " + c.name() + " will remember what your word was worth."));
            }
            case WAR -> {
                if (TownSides.mayDeclare(p.server, c, t) && TownSides.declareRefusal(p, c, t).isEmpty())
                    return Optional.of(new Answer("War, " + t.name() + "? Say it once more and it is done.", "It begins at once, and goes on for a day whether you stay or not. The lords of " + Civilizations.label(p.server, c)
                            + " may besiege the cities you hold and come to your town. Only peace ends it."
                            + dev.primordia.neoforge.civ.war.RealmPacts.warns(p.server, c.id()).map(x -> " " + x.getString()).orElse(""), List.of(new CityTalkPayload.Action(WAR_YES, "Declare war", "There is no taking this back.", true))));
            }
            case WAR_YES -> {
                if (TownSides.declare(p, c, t)) return Optional.of(new Answer("Then it is war between us. You will not find " + c.name() + " asleep."));
            }
            case PEACE -> {
                Optional<Boolean> yes = TownSides.ask(p, c, t);
                if (yes.isPresent()) return Optional.of(new Answer(yes.get() ? "Enough blood. Let there be peace between " + c.name() + " and " + t.name() + "." : "Peace? Not while we are winning. Ask again when you have less to lose."));
            }
            case PEACE_PAY -> {
                int pay = TownSides.price(p.server, c, t);
                if (pay > 0 && t.leader().equals(p.getUUID()))
                    return Optional.of(new Answer("Peace has a price, " + t.name() + ". " + sum(pay) + " a day, and we lay down our arms.", "Your town's fund pays " + sum(pay) + " at every dawn one of you is here, for "
                            + WarPayRules.DAYS + " such days: " + sum(pay * WarPayRules.DAYS) + " in all. The sum never changes, and you can pay the rest off at once at any time. Miss "
                            + WarPayRules.MISSES + " payments and the truce is over.", List.of(new CityTalkPayload.Action(PEACE_PAY_YES + pay, "Agree to pay", sum(pay) + " a day for " + WarPayRules.DAYS + " days.", true))));
            }
            case TOWN_BACK -> {
                if (HeldTowns.buyBack(p, c, t)) return Optional.of(new Answer("A town for a purse. Our troops will be gone by morning, and " + t.name() + " is yours again."));
            }
            case TAKE_IN -> {
                if (Unrest.takeIn(p, c, t)) return Optional.of(new Answer("We hoped you would come. " + c.name() + " is with " + t.name() + " again."));
            }
            case PAY_OFF -> {
                if (WarPayments.payOff(p, t, RealmWars.side(p.server, c.id()))) return Optional.of(new Answer("Paid in full. We are even, " + t.name() + "."));
            }
            case PEACE_YES, PEACE_NO -> {
                if (TownSides.answer(p, c, t, action.equals(PEACE_YES))) return Optional.of(new Answer(action.equals(PEACE_YES) ? "Then it is over. Go in peace, " + t.name() + "." : "As you wish. Then we go on."));
            }
            default -> {}
        }
        return Optional.empty();
    }
}

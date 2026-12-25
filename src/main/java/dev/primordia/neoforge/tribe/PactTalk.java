package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.PactRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The trade pact on a rival chief's talk screen ({@link RivalChiefScreen}; rules in {@link PactRules},
 * {@code docs/trade-deals.md}): once the trade route is full, the chief can be offered a load or two under its price,
 * and the pact paid from the inventory.
 */
final class PactTalk implements RivalChiefScreen.Choice {
    private PactTalk() {}

    static final String PAY = "rc:pact_pay", ONE_LESS = "rc:pact_less1", TWO_LESS = "rc:pact_less2";

    static void register() {
        RivalChiefScreen.add(new PactTalk());
    }

    @Override
    public List<CityTalkPayload.Action> actions(ServerPlayer p, RivalTribe r) {
        Optional<Rivals.PactView> terms = terms(p, r);
        if (terms.isEmpty()) return List.of();
        Rivals.PactView v = terms.get();
        List<CityTalkPayload.Action> out = new ArrayList<>();
        int have = Rivals.askCount(p, r.askToday(dev.primordia.neoforge.clock.WorldClock.day(p.server)));
        out.add(new CityTalkPayload.Action(PAY, text("pay", v.asking(), v.goods()), have >= v.items()
                ? text("pay_hint", v.items(), v.goods()) : text("pay_short", v.items(), v.goods(), have), have >= v.items()));
        boolean haggles = !v.agreed() && v.triesLeft() > 0;
        String no = v.agreed() ? text("agreed") : text("no_more_today");
        for (int less = 1; less <= 2 && v.asking() - less >= 1; less++)
            out.add(new CityTalkPayload.Action(less == 1 ? ONE_LESS : TWO_LESS, text("offer", v.asking() - less),
                    haggles ? text("offer_hint", v.triesLeft()) : no, haggles));
        return out;
    }

    @Override
    public Optional<String> act(ServerPlayer p, RivalTribe r, String action) {
        if (!action.equals(PAY) && !action.equals(ONE_LESS) && !action.equals(TWO_LESS)) return Optional.empty();
        Optional<Rivals.PactView> terms = terms(p, r);
        if (terms.isEmpty()) return Optional.of(text("closed"));
        Rivals.PactView v = terms.get();
        if (action.equals(PAY))
            return Optional.of(Rivals.payPact(p, r.id(), p.getMainHandItem()) ? text("sealed") : text("short", v.asking(), v.goods()));
        int offer = v.asking() - (action.equals(ONE_LESS) ? 1 : 2);
        Optional<PactRules.Reply> reply = Rivals.haggle(p, r.id(), offer);
        if (reply.isEmpty()) return Optional.of(v.agreed() ? text("agreed_line", v.asking(), v.goods()) : text("closed"));
        PactRules.Reply re = reply.get();
        return Optional.of(switch (re.answer()) {
            case AGREED -> text("agreed_line", re.counter(), v.goods());
            case COUNTER -> text("counter", re.counter(), v.goods());
            case ENDS_TALK -> text("ends");
        });
    }

    private static Optional<Rivals.PactView> terms(ServerPlayer p, RivalTribe r) {
        if (!r.pactReady() || !Rivals.mayDeal(p, r)) return Optional.empty();
        return Rivals.pactTerms(p.server, r.id());
    }

    private static String text(String key, Object... args) {
        return Notify.text("tribe.pact." + key, args).getString();
    }
}

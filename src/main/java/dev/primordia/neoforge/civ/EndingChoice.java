package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.EndingSteps;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.UnionRules;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.EndingChoicePayload;
import dev.primordia.neoforge.network.EndingChoicePayload.Press;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The three ways a town's Civilization stage can end, side by side, from {@link Ending#CHOICE} cities on (docs/city-moments.md). Nothing is
 * decided there for good: the first ending that is finished is the one. The town's leader may say which the town works toward, which only
 * sets its goal line.
 */
public final class EndingChoice {
    private EndingChoice() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("ending").executes(c -> open(c.getSource().getPlayerOrException()) ? 1 : 0))));
    }

    /** Whether the town is far enough to be shown them, and its stage goes on. */
    public static boolean open(MinecraftServer server, Town t) {
        return RivalCities.enabled() && !Spire.raised(server, t.id()) && GrandActs.held(server, t).all() + 1 >= Ending.CHOICE;
    }

    /** The last act of the way that won the town most cities; where two won as many, one that can be called. */
    public static GrandAct act(MinecraftServer server, Town t) {
        GrandActRules.Held held = GrandActs.held(server, t);
        List<GrandAct> last = java.util.Arrays.stream(GrandAct.values()).filter(GrandAct::last).toList();
        return last.stream().filter(a -> held.most(a.route)).min(Comparator.comparing(a -> GrandActs.lastRefusal(server, t, a).isPresent())).orElse(last.get(0));
    }

    /** Shows them to a member. */
    public static boolean open(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || !open(p.server, t.get())) {
            Notify.bar(p, Notify.Tone.NOTE, t.isEmpty() ? "civ.diplomacy.found_first" : Spire.raised(p.server, t.get().id()) ? "civ.acts.raised" : "civ.ending.few", Ending.CHOICE);
            return false;
        }
        Net.send(p, view(p, t.get()));
        Journals.update(p, j -> j.learn(CivLesson.ENDINGS.walk()));
        return true;
    }

    /** The screen for a town of any size, for pictures of it. */
    public static void forShots(ServerPlayer p, Town t) { Net.send(p, view(p, t)); }

    public static EndingChoicePayload forTestsView(ServerPlayer p, Town t) { return view(p, t); }

    private static EndingChoicePayload view(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        BlockPos foot = Spire.foot(server, t);
        List<Spire.Banner> banners = Spire.banners(server, t);
        int own = (int) banners.stream().filter(b -> b.hook() == SpireRules.Hook.OWN).count(), taken = (int) banners.stream().filter(b -> b.hook() == SpireRules.Hook.TAKEN).count();
        UnionRules.Count union = Union.count(server, t);
        GrandAct act = act(server, t);
        List<RivalCity> left = GrandActs.targets(server, t, act).stream().sorted(Comparator.comparingDouble(c -> Math.hypot(c.x() - foot.getX(), c.z() - foot.getZ()))).toList();
        return new EndingChoicePayload(foot, t.name(), own + 1, banners.size() + 1 - taken, left.stream().map(RivalCity::name).toList(), Money.fund(server, t.id()), t.leader().equals(p.getUUID()),
                aim(server, t).map(e -> e.id).orElse(""), act.id, LightRing.Light.of(act.route).ordinal(), GrandActRules.lastPrice(act, left.size()), act.price(), GrandActs.lastRefusal(server, t, act).map(c -> c),
                union.allied(), Union.offered(server, t), Union.asked(p), TownLooks.now(server, t).colour(), Endings.rulers(server, t, Union.allies(server, t)));
    }

    /** What a press on the screen asks for. Every rule is asked again here. */
    public static void press(ServerPlayer p, String what) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || !open(p.server, t.get())) return;
        switch (what) {
            case Press.SHOW -> {}
            case Press.CALL -> GrandActs.callLast(p, t.get(), act(p.server, t.get()));
            case Press.UNITE -> Union.press(p);
            default -> { if (what.startsWith(Press.AIM)) Ending.byId(what.substring(Press.AIM.length())).ifPresent(e -> aim(p, t.get(), e)); }
        }
        if (open(p.server, t.get())) Net.send(p, view(p, t.get()));
    }

    /** What the town works toward, if its leader has said. */
    public static Optional<Ending> aim(MinecraftServer server, Town t) { return Optional.ofNullable(Spire.Data.get(server).aims.get(t.id())); }

    private static void aim(ServerPlayer p, Town t, Ending e) {
        if (!t.leader().equals(p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.ending.leader");
            return;
        }
        Spire.Data d = Spire.Data.get(p.server);
        if (d.aims.put(t.id(), e) != e) d.setDirty();
    }

    /** The last act that could be called this moment, with the fund's money and no vote going on. */
    static Optional<GrandAct> ready(MinecraftServer server, Town t) {
        if (!open(server, t)) return Optional.empty();
        GrandAct act = act(server, t);
        int cities = GrandActs.targets(server, t, act).size();
        return cities > 0 && Money.fund(server, t.id()) >= GrandActRules.lastPrice(act, cities) && GrandActs.lastRefusal(server, t, act).isEmpty() ? Optional.of(act) : Optional.empty();
    }

    /** The lines for the end of the stage: the goal of what the town works toward and the next step to it, and a last act that can be called whatever it works toward. */
    static List<Goal> goals(MinecraftServer server, Town t) {
        Optional<Goal> goal = goal(server, t), ready = ready(server, t).map(a -> EndingSteps.ready(GrandActs.name(a).getString()));
        Ending aim = aim(server, t).orElse(null);
        List<Goal> out = new java.util.ArrayList<>();
        if (aim != Ending.LAST_ACT || ready.isEmpty()) goal.ifPresent(out::add); // no saving for what is paid for
        if (goal.isPresent() && aim == Ending.UNION) EndingSteps.ally(Union.left(server, t)).ifPresent(out::add);
        ready.ifPresent(out::add);
        return out;
    }

    /** The goal line of what the town works toward, with how far it is; empty while its leader has not said, and once every banner is in. */
    static Optional<Goal> goal(MinecraftServer server, Town t) {
        Ending aim = aim(server, t).orElse(null);
        if (aim == null || !open(server, t) || Spire.count(server, t).full()) return Optional.empty();
        UnionRules.Count union = Union.count(server, t);
        int left = union.allied() + union.out();
        return Optional.of(switch (aim) {
            case EVERY_CITY -> new Goal(Notify.text("civ.ending.goal.every_city", left).getString(), union.cities(), union.cities() + left);
            case UNION -> new Goal(Notify.text("civ.ending.goal.union", union.allied(), left).getString(), union.allied(), Math.max(1, left));
            case LAST_ACT -> {
                GrandAct act = act(server, t);
                int price = GrandActRules.lastPrice(act, Math.max(1, GrandActs.targets(server, t, act).size()));
                yield new Goal(Notify.text("civ.ending.goal.last_act", Notify.text("civ.acts.name." + act.id), Money.text(price)).getString(), Math.min(price, Money.fund(server, t.id())), price);
            }
        });
    }
}

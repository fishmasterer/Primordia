package dev.primordia.neoforge.client;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestShots;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.NestWorkPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenWorkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The Nest's Work page: the Nest and its ground from above, with what everybody is doing over them (docs/nest.md, "The Nest screen"). The seven
 * roles are on a shelf at the foot. Those who could do the picked one have their name and pips over them, and a click gives it to them,
 * or lets them choose again. Those who aren't in sight, in the pack or in storage are offered with a button.
 */
public class NestWorkScreen extends NestSceneScreen {
    private OpenWorkPayload view;
    /** The role that is picked; kept while the game runs. */
    private static String picked = Roles.GUARD;
    /** Which of those who aren't in sight is offered. */
    private int offered;
    private final Map<UUID, Map<String, NestRoles.Rating>> rated = new HashMap<>();
    @Nullable private NestView.Look look;

    public NestWorkScreen(OpenWorkPayload view) {
        super(Component.literal("Work"), NestFrame.TAB_WORK);
        this.view = view;
    }

    static void open(OpenWorkPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestWorkScreen s && s.view.pos().equals(msg.pos())) {
            s.view = msg;
            s.rated.clear();
            s.refresh();
        } else mc.setScreen(new NestWorkScreen(msg));
    }

    @Override
    BlockPos place() { return view.pos(); }

    @Override
    boolean camp() { return view.shell().camp(); }

    private List<Row> residents() { return view.rows().stream().filter(r -> r.place() == OpenCreaturesPayload.NEST).toList(); }

    @Override
    Set<UUID> people() { return residents().stream().map(Row::id).collect(Collectors.toSet()); }

    // ---- who does what ---------------------------------------------------------------------------------------------------

    private int pips(Row r, String role) {
        NestRoles.Rating x = rated.computeIfAbsent(r.id(), id -> r.ratings()).get(role);
        return x == null ? 0 : x.pips();
    }

    private boolean open(String role) { return NestWork.open(view.shell().level()).contains(role); }

    private List<Row> doing(String role) { return residents().stream().filter(r -> r.role().equals(role)).toList(); }

    private boolean pinned(Row r) { return view.worker(r.id()).map(OpenWorkPayload.Worker::pinned).orElse(false); }

    /** Those who could do the picked role and don't, best first. */
    private List<Row> could() {
        return NestRoles.bestAt(view.rows().stream().filter(r -> !(r.place() == OpenCreaturesPayload.NEST && r.role().equals(picked)) && pips(r, picked) > 0).toList(),
                r -> rated.computeIfAbsent(r.id(), id -> r.ratings()), picked);
    }

    private boolean inSight(Row r) { return r.place() == OpenCreaturesPayload.NEST && bodies().containsKey(r.id()); }

    /** What a resident is doing, or why it waits ({@code waits[0]}). */
    private String note(Row r, boolean[] waits) {
        var k = view.worker(r.id()).orElse(null);
        if (k == null || k.role().isEmpty()) return Tidepool.tr("nest.work.no_role");
        if (!k.reason().isEmpty()) {
            waits[0] = true;
            return TotemScreen.reasonText(k.reason());
        }
        return !k.task().isEmpty() ? Tidepool.tr("jobs.task." + k.task()) : r.here() ? WorkPips.name(k.role()) : Tidepool.tr("creatures.away");
    }

    /** Gives a creature the picked role, or lets it choose again when that is what it was given. */
    private void give(Row r) {
        boolean back = r.place() == OpenCreaturesPayload.NEST && r.role().equals(picked) && pinned(r);
        PacketDistributor.sendToServer(new NestWorkPayload(place(), r.id(), r.place(), back ? "" : picked));
    }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    @Override
    void gather() {
        double[] foot = foot();
        if (look == null) {
            double reach = bodies().values().stream().mapToDouble(c -> Math.sqrt(c.distanceToSqr(Vec3.atBottomCenterOf(place())))).filter(d -> d < 18).max().orElse(6);
            List<Vec3> who = bodies().values().stream().map(c -> c.position().add(0, c.getBbHeight() * 0.8, 0)).toList();
            // In a cave there is no room overhead: then from as low as at home.
            look = NestView.look(place(), dir -> List.of(new NestView.Try(NestShots.work(foot, dir, reach + 1), 0), new NestView.Try(NestShots.home(foot, dir, 1.6), 0.3)), dir -> {
                List<Vec3> out = new ArrayList<>(List.of(Vec3.atBottomCenterOf(place()).add(0, 1.1, 0)));
                out.addAll(who);
                return out;
            });
        }
        CampView.to(look.shot());
        nobody(look.shot().eye());
    }

    // ---- the shelf -------------------------------------------------------------------------------------------------------

    @Override
    int tiles() { return NestRoles.ALL.size(); }

    /** With names beside the pictures where there is room for them. */
    @Override
    double tileStep() {
        double all = Math.min(112, (w - 2 * EDGE + 5) / tiles());
        return all >= 78 ? all : STEP;
    }

    @Override
    List<String> ids() { return NestRoles.ALL; }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (NestRoles.ALL.contains(id)) {
            Tidepool.click();
            picked = id;
            offered = 0;
            rebuildWidgets();
            return;
        }
        Row r = residents().stream().filter(q -> q.id().toString().equals(id)).findFirst().orElse(null);
        if (r == null || !view.owner() || !open(picked) || pips(r, picked) <= 0) return;
        Tidepool.click();
        give(r);
    }

    @Override
    void step(int by) {
        picked = NestRoles.ALL.get(Math.floorMod(NestRoles.ALL.indexOf(picked) + by, NestRoles.ALL.size()));
        offered = 0;
        rebuildWidgets();
    }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    @Override
    void buttons() {
        makeHome(view.owner(), view.shell().home());
        if (!view.owner()) return;
        boolean auto = view.auto();
        end(1, tip(FinePress.word(tr(auto ? "auto_on" : "auto_off"), () -> PacketDistributor.sendToServer(NestWorkPayload.auto(place(), !auto))), Component.literal(tr(auto ? "auto_on_tip" : "auto_off_tip"))));
        List<Row> away = could().stream().filter(r -> !inSight(r)).toList();
        if (!open(picked) || away.isEmpty()) return;
        Row r = away.get(Math.floorMod(offered, away.size()));
        boolean lives = r.place() == OpenCreaturesPayload.NEST, room = lives || residents().size() < NestLevels.residents(view.shell().level());
        FinePress bring = FinePress.gold(tr(lives ? "give" : "bring", Tidepool.fit(font, r.name(), 70)), () -> give(r));
        bring.active = room;
        tip(bring, Component.literal(!room ? tr("full") : tr(lives ? "away_now" : r.place() == OpenCreaturesPayload.PACK ? "from_pack" : "from_storage", r.name())));
        if (away.size() > 1) end(0, FinePress.word(tr("another"), () -> {
            offered++;
            rebuildWidgets();
        }), bring);
        else end(0, bring);
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    /** The role the Nest misses most that somebody could take up, or "". */
    private String missing() {
        for (String role : List.of(Roles.GATHERER, Roles.GUARD, JobCatalogue.HAULER))
            if (open(role) && doing(role).isEmpty() && view.rows().stream().anyMatch(r -> pips(r, role) > 0)) return role;
        return "";
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        double y = head(f, Tidepool.tr("nest.tab.work"));
        String missing = missing();
        line(f, residents().isEmpty() ? tr("nobody_lives") : missing.isEmpty() ? tr("all_done") : tr("missing." + missing), EDGE, y, headRoom(), missing.isEmpty() ? SOFT : GOLD);
        for (Row r : residents()) {
            CreatureEntity c = bodies().get(r.id());
            if (c == null) continue;
            String id = r.id().toString();
            boolean does = r.role().equals(picked), can = pips(r, picked) > 0 && open(picked), over = id.equals(hot);
            boolean[] waits = {false};
            String note = note(r, waits);
            Vec3 at = c.getPosition(pt).add(0, c.getBbHeight() + 0.5, 0);
            if (can || over) tag(at, r.name() + (does && pinned(r) ? " \u2691" : ""), does ? GOLD : WHITE, note, waits[0] ? BAD : SOFT, does, id, can ? pips(r, picked) : 0);
            else tag(at, note, waits[0] ? BAD : SOFT, "", 0, false, id);
            body(new Standing(id, c.getPosition(pt), c.getBbHeight()), id);
            if (over) tip = List.of(!open(picked) ? Tidepool.tr("nest.work.locked", NestRoles.opensAt(picked)) : !can ? tr("cant", r.name(), WorkPips.name(picked))
                    : !view.owner() ? r.name() : tr(does && pinned(r) ? "click_free" : does ? "click_keep" : "click_give", r.name(), WorkPips.name(picked)));
        }
        for (int i = 0; i < tiles(); i++) role(f, i);
        List<String> gives = view.ground().gives().get(picked);
        String name = WorkPips.name(picked);
        if (!open(picked)) {
            facts(f, name, GOLD, Tidepool.tr("nest.work.locked", NestRoles.opensAt(picked)) + ". " + does(), SOFT);
            return;
        }
        facts(f, name, GOLD, does() + " " + who(), SOFT);
        double x = factsX() + font.width(name) + 8;
        if (gives == null) return;
        String land = Tidepool.tr(gives.isEmpty() ? "nest.work.land_none" : "nest.work.land");
        if (x + font.width(land) + gives.size() * 13 > room[0]) return;
        f.say(Component.literal(land), x, factsY(), gives.isEmpty() ? BAD : SOFT, 0);
        x += font.width(land) + 5;
        for (String id : gives) {
            f.g.pose().pushPose();
            f.g.pose().translate(x, factsY() - 2, 0);
            f.g.pose().scale(0.75f, 0.75f, 1);
            f.g.renderFakeItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), 0, 0);
            f.g.pose().popPose();
            x += 14;
        }
    }

    private String does() { return tr("does." + picked); }

    /** Who could take up the picked role. */
    private String who() {
        List<Row> could = could();
        List<String> here = could.stream().filter(this::inSight).map(Row::name).toList();
        if (here.isEmpty()) return !could.isEmpty() || !doing(picked).isEmpty() ? "" : tr(picked.equals(Roles.HUNTER) ? "none_meat" : picked.equals(Roles.BUILDER) ? "none_arms" : "none_can");
        if (!view.owner()) return "";
        return here.size() == 1 ? tr("could_one", here.get(0)) : here.size() == 2 ? tr("could_two", here.get(0), here.get(1)) : tr("could_more", here.size());
    }

    private void role(Fine f, int i) {
        String role = NestRoles.ALL.get(i);
        boolean open = open(role);
        if (!tile(f, i, role.equals(picked), role)) return;
        double x = tileX(i), y = h - 38;
        f.g.pose().pushPose();
        f.g.pose().translate(x + 3, y + 3, 0);
        NestFrame.medal(f.g, role, 0, 0, !open);
        f.g.pose().popPose();
        List<Row> doing = doing(role);
        boolean waits = doing.stream().anyMatch(r -> view.worker(r.id()).map(k -> !k.reason().isEmpty()).orElse(false));
        String who = !open ? tr("at_level", NestRoles.opensAt(role)) : doing.isEmpty() ? Tidepool.tr("nest.work.nobody") : doing.size() == 1 ? doing.get(0).name() : tr("and_more", doing.get(0).name(), doing.size() - 1);
        double room = tileStep() - Fine.FRAME - 8;
        if (tileStep() > STEP) {
            f.say(Component.literal(Tidepool.fit(font, WorkPips.name(role), (int) room)), x + Fine.FRAME + 4, y + 2, !open ? 0xFF8A7258 : role.equals(picked) ? GOLD : WHITE, 0);
            f.say(Component.literal(Tidepool.fit(font, who, (int) room)), x + Fine.FRAME + 4, y + 12, !open ? 0xFF8A7258 : waits ? BAD : SOFT, 0);
        } else if (!open) f.icon("lock", x + 13, y + 13);
        else if (!doing.isEmpty()) f.say(Component.literal(String.valueOf(doing.size())), x + 20, y + 13, waits ? BAD : WHITE, 1);
        if (mx >= x && mx < x + Fine.FRAME && my >= y && my < y + Fine.FRAME) tip = List.of(WorkPips.name(role), who);
    }
}

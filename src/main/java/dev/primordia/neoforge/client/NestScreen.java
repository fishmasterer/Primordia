package dev.primordia.neoforge.client;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestNeeds;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestScouting;
import dev.primordia.core.nest.NestShots;
import dev.primordia.core.nest.NestWork;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.NestYard;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.OpenNestPayload;
import dev.primordia.neoforge.util.Where;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The Nest page: the real Nest with everybody who lives there round it and you before it, and what this morning brought on the ground
 * (docs/nest.md, "The Nest screen"). A click on a resident opens it on the Creatures page. Top left is how the Nest is doing, down the
 * right side Evolve and what else you can do, and at the foot what growing it takes. New Generation asks twice, on a phone on a page of its own.
 */
public class NestScreen extends NestSceneScreen {
    private OpenNestPayload nest;
    /** When New Generation was first pressed; a second press within {@link #CONFIRM_MS} starts it. */
    private long armedAt;
    private static final int CONFIRM_MS = 4000;
    @Nullable private NestView.Look look;
    @Nullable private FinePress sea;

    public NestScreen(OpenNestPayload nest) {
        super(Component.literal("Nest"), NestFrame.TAB_NEST);
        this.nest = nest;
    }

    static void open(OpenNestPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestScreen s && s.nest.pos().equals(msg.pos())) {
            if (s.nest.living().size() != msg.living().size()) s.look = null;
            s.nest = msg;
            s.refresh();
        } else mc.setScreen(new NestScreen(msg));
    }

    @Override
    BlockPos place() { return nest.pos(); }

    @Override
    boolean camp() { return nest.camp(); }

    @Override
    Set<UUID> people() { return nest.living().stream().map(Row::id).collect(Collectors.toSet()); }

    private int level() { return NestLevels.clamp(nest.level()); }

    /** Whether its needs are told: a camp's are its tribe's, and another's Nest is theirs. */
    private boolean told() { return nest.mine() && !nest.camp(); }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    private List<Row> shown() { return nest.living().subList(0, Math.min(NestShots.RESIDENTS, nest.living().size())); }

    /** Their bodies: the real ones where this game can see them, else ones made like them. */
    @Nullable
    private CreatureEntity body(Row r) {
        CreatureEntity c = bodies().get(r.id());
        return c != null ? c : made("resident " + r.id(), r.genome().orElse(null));
    }

    private double size() { return nest.living().stream().map(this::body).filter(java.util.Objects::nonNull).mapToDouble(PlaceScreen::size).average().orElse(1.2); }

    @Override
    void gather() {
        double[] foot = foot();
        double size = size();
        List<Row> who = shown();
        if (look == null) look = NestView.look(place(), dir -> List.of(new NestView.Try(NestShots.home(foot, dir, size), 0)), dir -> {
            List<Vec3> out = new ArrayList<>(List.of(Vec3.atBottomCenterOf(place()).add(0, 1.1, 0), CampView.free(NestShots.you(foot, dir, size), dir).add(0, 0.7, 0)));
            for (double[] a : NestShots.residents(foot, dir, Math.max(2, who.size()), size)) for (double up : new double[]{0.4, 0.9}) out.add(CampView.free(a, dir).add(0, up * Math.min(size, 2), 0));
            return out;
        });
        double[] dir = look.dir(), eye = look.shot().eye();
        CampView.to(look.shot());
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> without = new HashSet<>();
        bodies().values().forEach(c -> without.add(c.getId()));
        List<double[]> at = NestShots.residents(foot, dir, who.size(), size);
        for (int i = 0; i < who.size(); i++) {
            CreatureEntity c = body(who.get(i));
            if (c != null) stand(cast, now, who.get(i).id().toString(), c, CampView.free(at.get(i), dir), eye, c.getScale() * c.getAgeScale());
        }
        ClientForms.self().ifPresent(form -> {
            CreatureEntity c = made("you", form.genome);
            if (c != null) stand(cast, now, "you", c, CampView.free(NestShots.you(foot, dir, size), dir), eye, form.drawScale(minecraft.player));
        });
        cast(cast, now, without, eye);
        CampView.more(NestView.goods(place(), dir, morning().stream().map(Brought::what).toList()));
    }

    /** Something that came in at the last dawn. Food of every kind is counted together, and an apple stands for it. */
    private record Brought(int count, boolean food, ItemStack what) {
        String says() { return count + " " + (food ? tr("food") : what.getHoverName().getString().toLowerCase(Locale.ROOT)); }
    }

    private List<Brought> morning() {
        List<Brought> out = new ArrayList<>();
        for (String line : nest.morning()) {
            String[] p = line.split(" ", 2);
            boolean food = p[1].equals("food");
            out.add(new Brought(Integer.parseInt(p[0]), food, new ItemStack(food ? Items.APPLE : BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[1])))));
        }
        return out;
    }

    // ---- what is chosen --------------------------------------------------------------------------------------------------

    @Override
    int tiles() { return 0; }

    @Override
    List<String> ids() { return List.of(); }

    @Override
    String chosen() { return ""; }

    /** A resident opens on the Creatures page. */
    @Override
    void press(String id) {
        if (!nest.mine()) return;
        Tidepool.click();
        CreaturesScreen.meet(UUID.fromString(id));
        send(NestActionPayload.CREATURES);
    }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    private boolean armed() { return armedAt != 0 && System.currentTimeMillis() - armedAt < CONFIRM_MS; }

    @Override
    void buttons() {
        down(FinePress.gold(Tidepool.tr("nest.evolve"), () -> send(NestActionPayload.EVOLVE)));
        down(FinePress.word(Tidepool.tr("nest.sleep"), () -> {
            send(NestActionPayload.SLEEP);
            onClose();
        }));
        makeHome(nest.mine(), nest.home());
        // The maps to the other apexes, from the first one dealt with until the Creature stage is left.
        if (nest.mine() && !nest.camp() && ClientState.apexDealt() && dev.primordia.core.stage.Stage.CREATURE.equals(dev.primordia.neoforge.form.Forms.get(minecraft.player).stage()))
            down(tip(FinePress.word(Tidepool.tr("nest.crown"), () -> JournalScreen.request(JournalScreen.Tab.CROWN)), Component.literal(Tidepool.tr("nest.crown.tip"))));
        // A new generation can't be undone until it grows up: the first press only arms it, and a finger, which taps twice by accident, is asked on a page of its own.
        boolean free = nest.seaBlocked().isEmpty();
        sea = down(tip(FinePress.word(Tidepool.tr(armed() ? "nest.sea.confirm" : "nest.sea"), () -> {
            if (Touch.on()) {
                ask();
                return;
            }
            if (!armed()) {
                armedAt = System.currentTimeMillis();
                rebuildWidgets();
                return;
            }
            armedAt = 0;
            send(NestActionPayload.NEW_GENERATION);
            onClose();
        }), Component.literal((free ? "" : Tidepool.tr(nest.seaBlocked()) + "\n") + Tidepool.tr("nest.sea.tip") + (free ? "\n" + Tidepool.tr("nest.sea.tip2") + "\n" + Tidepool.tr("nest.sea.tip3") : ""))));
        sea.active = free;
        FinePress grow = null;
        if (level() < NestLevels.MAX && nest.mine()) {
            grow = tip(FinePress.plaque(Tidepool.tr("nest.level.grow"), () -> send(NestActionPayload.UPGRADE)), Component.literal(String.join("\n", growTip())));
            grow.active = nest.upgradeRefusal().isEmpty();
            addRenderableWidget(grow).at(w - EDGE - grow.wide(), h - 8 - Fine.PLAQUE_H);
        }
        // What it costs is beside the button, or over it in a narrow window.
        costEnd = grow == null ? w - EDGE : beside() ? w - EDGE - grow.wide() - 10 : w - EDGE;
        double left = grow == null ? w - EDGE : Math.min(w - EDGE - grow.wide(), costEnd - costWide()) - 12;
        rows = goalRows(left - EDGE);
        room[0] = room[1] = left;
    }

    /** Its buttons wait a second, and Yes is not where the finger was. */
    private void ask() {
        Minecraft mc = Minecraft.getInstance();
        var sure = new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
            mc.setScreen(yes ? null : new NestScreen(nest));
            if (yes) send(NestActionPayload.NEW_GENERATION);
        }, Component.literal(Tidepool.tr("nest.sea.ask")), Component.literal(Tidepool.tr("nest.sea.ask.text")), Component.literal(Tidepool.tr("nest.sea.ask.yes")), Component.literal(Tidepool.tr("nest.sea.ask.no")));
        mc.setScreen(sure);
        sure.setDelay(20);
    }

    @Override
    public void tick() {
        super.tick();
        if (armedAt != 0 && !armed()) { // it was left at one press
            armedAt = 0;
            if (minecraft.screen == this) rebuildWidgets();
        }
    }

    private boolean beside() { return w >= 600; }

    // ---- growing ---------------------------------------------------------------------------------------------------------

    private double costEnd;

    /** One part of what the next level costs: how many, of what, and how many the player holds. */
    private record Cost(int count, ItemStack stack, int held) {}

    private List<Cost> costs() {
        List<Cost> out = new ArrayList<>();
        for (String line : nest.upgradeItems()) {
            String[] p = line.split(" ");
            if (p.length > 1) out.add(new Cost(Integer.parseInt(p[0]), new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[1]))), p.length > 2 ? Integer.parseInt(p[2]) : 0));
        }
        return out;
    }

    private double costWide() {
        double x = 12 + font.width(String.valueOf(nest.upgradeDna()));
        for (Cost c : costs()) x += 22 + font.width(String.valueOf(c.count()));
        return x;
    }

    private void drawCost(Fine f) {
        double x = costEnd - costWide(), y = beside() ? h - 18 : h - 36;
        for (Cost c : costs()) {
            f.g.pose().pushPose();
            f.g.pose().translate(x, y - 2, 0);
            f.g.pose().scale(0.75f, 0.75f, 1);
            f.g.renderFakeItem(c.stack(), 0, 0);
            f.g.pose().popPose();
            f.say(Component.literal(String.valueOf(c.count())), x += 14, y, c.held() >= c.count() ? GOOD : BAD, 0);
            x += font.width(String.valueOf(c.count())) + 8;
        }
        f.icon("dna", x, y);
        f.say(Component.literal(String.valueOf(nest.upgradeDna())), x + 12, y, nest.dna() >= nest.upgradeDna() ? GOOD : BAD, 0);
    }

    /** Why the Nest can't grow now, and what growing it takes. */
    private List<String> growTip() {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr(nest.upgradeRefusal().isEmpty() ? "nest.level.ready" : nest.upgradeRefusal()));
        for (Cost c : costs()) out.add(tr("have", c.held(), c.count(), c.stack().getHoverName().getString()));
        out.add(tr("have", nest.dna(), nest.upgradeDna(), "DNA"));
        return out;
    }

    /** One thing the next level asks for. */
    private record Goal(String says, boolean met) {}

    private List<List<Goal>> rows = List.of();

    /** The goals before the next level, as many to a line as fit. */
    private List<List<Goal>> goalRows(double room) {
        List<List<Goal>> out = new ArrayList<>();
        if (level() >= NestLevels.MAX || !nest.mine()) return out;
        double x = room;
        for (String line : nest.how().goals()) {
            String[] p = line.split(" ");
            int have = Integer.parseInt(p[1]), need = Integer.parseInt(p[2]);
            Goal g = new Goal(Tidepool.tr("nest.goal." + p[0], need) + (need > 1 && have < need ? "  " + Tidepool.tr("nest.goal.count", have, need) : ""), have >= need);
            double wide = goalWide(g);
            if (x + wide > room) {
                out.add(new ArrayList<>());
                x = 0;
            }
            out.getLast().add(g);
            x += wide + 14;
        }
        return out;
    }

    private double goalWide(Goal g) { return 9 + font.width(g.says()); }

    @Override
    double factsY() { return h - 31 - 12 * rows.size(); }

    private void drawGrow(Fine f) {
        double y = factsY();
        int level = level();
        if (!nest.mine() || level >= NestLevels.MAX) {
            facts(f, Tidepool.tr("nest.level.heading", level), GOLD, Tidepool.tr("nest.level.now", NestLevels.residents(level), NestLevels.radius(level)), SOFT);
            return;
        }
        List<String> roles = NestWork.WORKING.stream().filter(r -> NestRoles.opensAt(r) == level + 1).map(WorkPips::name).toList();
        String opens = !roles.isEmpty() ? Tidepool.tr("nest.level.opens", String.join(", ", roles))
                : Tidepool.tr(NestLevels.storeSlots(level + 1) > NestLevels.storeSlots(level) ? "nest.level.opens_store" : "nest.level.opens_room");
        facts(f, Tidepool.tr("nest.level.grow_to", level + 1), GOLD, opens + ", " + Tidepool.tr("nest.level.next", NestLevels.residents(level + 1), NestLevels.radius(level + 1)), WHITE);
        y += 26;
        for (List<Goal> row : rows) {
            double x = EDGE;
            for (Goal g : row) {
                f.box(x, y + 1, 5, 5, g.met() ? GOOD : SOFT);
                if (!g.met()) f.box(x + 0.5, y + 1.5, 4, 4, 0xFF1C120C);
                f.say(Component.literal(g.says()), x + 9, y, g.met() ? GOOD : SOFT, 0);
                x += goalWide(g) + 14;
            }
            y += 12;
        }
        drawCost(f);
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    private Optional<NestScouting.Sight> lead() { return NestScouting.Sight.parse(nest.how().lead()); }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        double y = head(f, NestFrame.title(nest.owner()));
        int living = nest.mine() ? nest.living().size() : nest.residents(), room = nest.residentCapacity() - living;
        line(f, tr(nest.home() ? "home_level" : "level", level()) + ". " + (room > 0 ? tr("living_room", living, room) : tr("living_full", living)), EDGE, y, headRoom(), SOFT);
        y = needs(f, y + 14);
        linesEnd = y;
        var lead = lead();
        String told = lead.map(s -> tr("lead." + s.kind().name().toLowerCase(Locale.ROOT), s.what(), Where.compass(s.x() - place().getX(), s.z() - place().getZ()))).orElse("");
        boolean scout = false;
        for (Standing s : standing) {
            Vec3 at = s.feet().add(0, s.tall() + 0.4, 0);
            if (s.id().equals("you")) {
                tag(at, ClientForms.self().map(q -> q.genome.name()).orElse(""), WHITE, tr("you"), SOFT, false, "");
                continue;
            }
            Row r = nest.living().stream().filter(q -> q.id().toString().equals(s.id())).findFirst().orElse(null);
            if (r == null) continue;
            boolean over = s.id().equals(hot), tells = !told.isEmpty() && !scout && r.role().equals(JobCatalogue.SCOUT);
            scout |= tells;
            tag(at, r.name(), tells ? GOLD : WHITE, tells ? told : over ? doing(r) : "", SOFT, tells, s.id());
            body(s, s.id());
            if (over && tells) tip = List.of(told, where(lead.get()));
        }
        if (!told.isEmpty() && !scout) {
            double ly = y;
            linesEnd = fact(f, "role_scout", told, y, GOLD);
            if (mx >= EDGE && mx < w * 0.5 && my >= ly - 1 && my < ly + 10) tip = List.of(told, where(lead.get()));
        }
        var brought = morning();
        if (nest.mine() && look != null) {
            double[] at = before();
            String says = brought.isEmpty() ? tr("morning_none") : tr("morning", brought.stream().map(Brought::says).collect(Collectors.joining(", ")));
            if (!brought.isEmpty()) tag(new Vec3(at[0], at[1], at[2]), Tidepool.fit(font, says, (int) (w - 2 * EDGE - 10)), SOFT, "", 0, false, "");
            else if (h > 300) tag(new Vec3(at[0], at[1], at[2]), says, SOFT, "", 0, false, "");
        }
        drawGrow(f);
    }

    /** Just before what lies on the ground. */
    private double[] before() {
        double[] d = look.dir(), at = foot();
        Vec3 v = CampView.floor(new double[]{at[0] + d[0] * 2.3, at[1], at[2] + d[1] * 2.3});
        return new double[]{v.x, v.y, v.z};
    }

    private String where(NestScouting.Sight s) { return Where.describe(minecraft.player, minecraft.level.dimension().location().toString(), s.x(), s.y(), s.z()); }

    private static String doing(Row r) { return !r.here() ? Tidepool.tr("creatures.away") : r.role().isEmpty() ? Tidepool.tr("nest.work.no_role") : WorkPips.name(r.role()); }

    /** Food, safety and beds in a line each, red with its fix where one is short, and how the night went. */
    private double needs(Fine f, double y) {
        NestNeeds.Look n = nest.how().look();
        if (!told()) return fact(f, "food", tr("food_of", nest.food(), nest.foodCapacity()), y, nest.food() <= 0 ? BAD : WHITE);
        boolean fed = n.met(NestNeeds.Need.FOOD) && nest.food() > 0;
        String food = nest.food() <= 0 ? tr("food_none") : n.working() == 0 ? tr("food_of", nest.food(), nest.foodCapacity()) : !fed ? tr("food_short") : tr(n.days() == 1 ? "food_day" : "food_days", n.days());
        y = fact(f, "food", food, y, fed ? WHITE : BAD);
        y = fact(f, "role_guard", n.raiders() <= 0 ? tr("safe") : n.met(NestNeeds.Need.SAFETY) ? tr("guarded") : Tidepool.tr("nest.need.safety.short", n.raiders()), y, n.met(NestNeeds.Need.SAFETY) ? WHITE : BAD);
        if (n.residents() > 0) {
            boolean beds = n.met(NestNeeds.Need.BEDS);
            y = fact(f, "role_idle", beds ? tr("beds") : Tidepool.tr("nest.need.beds.short", nest.living().size() > n.beds() ? nest.living().get(n.beds()).name() : tr("somebody")), y, beds ? WHITE : BAD);
        }
        if (nest.how().thriving()) y = fact(f, "heart_social", Tidepool.tr("nest.need.thriving"), y, GOOD);
        String raid = nest.how().raid();
        if (!raid.isEmpty()) y = fact(f, "attack", raid.equals(NestYard.HELD) ? tr("raid_held") : tr("raid_took", raid), y, raid.equals(NestYard.HELD) ? GOOD : BAD);
        return y;
    }
}

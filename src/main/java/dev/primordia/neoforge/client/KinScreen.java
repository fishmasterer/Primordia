package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.KinActionPayload;
import dev.primordia.neoforge.network.KinPagePayload;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Role;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One kin close to, in the camp (docs/kin-look.md): the view stands before it ({@link CampView}), with who it is, how good it is, its knack
 * and its story in small words at the left, and what can be decided about it along the bottom. Opened from the camp's Kin page
 * ({@link CampScreen#meet}) or a town's People page, and goes back there. The server tells everything and checks what is asked for ({@code KinPage}).
 */
public class KinScreen extends Screen implements CampView.Shown, Busy {
    private static final int EDGE = 9, STEP = Fine.FRAME + 5, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, BAD = 0xFFF09A7C;
    /** How often the page asks how its kin is, in ticks. */
    private static final int ASK = 30;
    /** How far its body is turned from the viewer, in degrees. */
    private static final float TURN = 28;

    private final OpenTotemPayload totem;
    private UUID id;
    @Nullable private KinPagePayload page;
    private int age;
    private double w, h;

    /** Where it stands in the picture, for as long as its page is open. */
    private record Place(Vec3 feet, float yaw, CampShots.Shot shot) {}

    @Nullable private Place place;

    KinScreen(OpenTotemPayload totem, UUID id) {
        super(Component.translatable("primordia.ui.kin_page.title"));
        this.totem = totem;
        this.id = id;
        send(KinActionPayload.Action.ASK, "");
    }

    /** What the server says of a kin. An answer about somebody else came too late. */
    static void got(KinPagePayload msg) {
        if (!(Minecraft.getInstance().screen instanceof KinScreen s) || !msg.id().equals(s.id) || msg.equals(s.page)) return;
        s.page = msg;
        s.rebuildWidgets();
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("kin_page." + key, args); }

    private void send(KinActionPayload.Action what, String job) { PacketDistributor.sendToServer(new KinActionPayload(what, id, job)); }

    /** On to the one before or after it on the tribe's list. */
    void step(int by) {
        if (page == null || page.after().equals(id)) return;
        id = by > 0 ? page.after() : page.before();
        page = null;
        place = null;
        send(KinActionPayload.Action.ASK, "");
        rebuildWidgets();
    }

    /** As the camp's own screen knows it, until the server has answered. */
    @Nullable
    private Worker worker() {
        for (Worker k : TotemScreen.tabs.workers()) if (k.id().equals(id)) return k;
        return null;
    }

    private String name() {
        if (page != null && !page.name().isEmpty()) return page.name();
        return worker() == null ? "" : worker().name();
    }

    // ---- the picture -----------------------------------------------------------------------------------------------------

    @Nullable
    private CreatureEntity body() {
        if (minecraft == null || minecraft.level == null) return null;
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity c && c.getUUID().equals(id) && c.genome().isPresent()) return c;
        return null;
    }

    private static double size(CreatureEntity c) {
        return Math.max(c.getBbHeight(), c.genome().map(g -> g.spineLength() * c.getScale() * c.getAgeScale()).orElse(0.0));
    }

    private void gather() {
        CreatureEntity c = body();
        if (c == null) { // away: the camp without it
            CampView.cast(List.of(), Set.of());
            if (!CampView.on()) CampView.to(CampShots.shot(CampShots.Page.CAMP, foot(), foot(), way(foot()), 1, 9));
            return;
        }
        if (place == null) place = find(c);
        CampView.to(place.shot());
        Set<Integer> out = new HashSet<>();
        out.add(c.getId());
        // Nobody walks through the picture right before the viewer, or stands in the one it is of.
        Vec3 eye = vec(place.shot().eye()), feet = place.feet();
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e instanceof CreatureEntity && (e.getBoundingBox().inflate(1.2).clip(eye, feet.add(0, 0.5, 0)).isPresent() || e.getBoundingBox().inflate(1.5).contains(eye))) out.add(e.getId());
        CampView.cast(List.of(new CampView.Stands(c, feet, place.yaw(), c.getScale() * c.getAgeScale())), out);
    }

    private double[] foot() {
        BlockPos p = totem.pos();
        return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5};
    }

    /** The way from the Totem to a spot, so that the camp lies behind whoever stands there. */
    private double[] way(double[] to) {
        double[] t = foot();
        return CampShots.dir(t[0], t[2], to[0], to[2], minecraft.player.getYRot());
    }

    /** The best view of it where it stands, or by the fire if it is shut in or in the dark behind something. */
    private Place find(CreatureEntity c) {
        double tall = size(c), best = Double.NEGATIVE_INFINITY;
        Place found = null;
        BlockPos lit = CampScreen.scene.fire(), t = totem.pos();
        Vec3 fire = Vec3.atBottomCenterOf(lit.closerThan(t, 24) ? lit : t);
        double[] open = way(new double[]{fire.x, fire.y, fire.z});
        Vec3[] spots = {c.position(), floor(fire.add(open[0] * (1.6 + tall * 0.5), 0, open[1] * (1.6 + tall * 0.5)))};
        for (int at = 0; at < spots.length; at++) {
            Vec3 feet = spots[at];
            double[] f = {feet.x, feet.y, feet.z}, first = way(f);
            List<Vec3> see = new ArrayList<>();
            for (double up : new double[]{0.3, 0.6, 0.9}) for (double side : new double[]{-0.3, 0.3}) see.add(feet.add(first[1] * side * tall, up * Math.max(0.8, c.getBbHeight()), -first[0] * side * tall));
            for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
                double[] dir = CampShots.turned(first, eighths);
                CampShots.Shot low = CampShots.close(f, dir, tall);
                for (double lift : new double[]{0, 0.7, 1.6}) {
                    CampShots.Shot s = CampShots.lifted(low, lift);
                    double good = CampView.shows(s, see) - CampShots.trouble(eighths, lift, 0) - at * 0.35
                            - (lit.closerThan(t, 24) && !lit.equals(t) ? 0.7 * CampShots.smoke(s.eye(), f, new double[]{fire.x, fire.y, fire.z}) : 0);
                    if (good > best) {
                        best = good;
                        found = new Place(feet, (float) CampShots.facing(f, s.eye()) + TURN, s);
                    }
                }
            }
        }
        return found;
    }

    private static Vec3 floor(Vec3 at) { return CampView.floor(new double[]{at.x, at.y, at.z}); }

    private static Vec3 vec(double[] v) { return new Vec3(v[0], v[1], v[2]); }

    // ---- the buttons -----------------------------------------------------------------------------------------------------

    private double shelfY() { return h - 38; }

    /** Whether the job is described beside the shelf, or there is only room for the shelf and the buttons. */
    private double shelfEnd() { return EDGE + (page == null ? 0 : page.jobs().size()) * STEP + 8; }

    private double buttonsAt;

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        double x = EDGE;
        boolean town = TownTabs.on();
        List<FinePress> row = new ArrayList<>();
        if (town) for (String to : List.of(HallDoors.CITIZENS, HallDoors.JOBS, HallDoors.TRIBE)) row.add(addRenderableWidget(FinePress.word(TownTabs.pageLabel(to), () -> town(to))
                .on(() -> to.equals(HallDoors.CITIZENS))));
        else for (CampShots.Page to : CampShots.Page.values()) row.add(addRenderableWidget(FinePress.word(Tidepool.tr("tribe_camp.page." + to.name().toLowerCase(java.util.Locale.ROOT)), () -> back(to))
                .on(() -> to == CampShots.Page.KIN)));
        double gap = Math.min(13, (w - 2 * EDGE - row.stream().mapToInt(FinePress::wide).sum()) / (row.size() - 1));
        for (FinePress b : row) x += b.at(x, h - 57).wide() + gap;
        FinePress after = FinePress.word(">", () -> step(1)), before = FinePress.word("<", () -> step(-1));
        after.setTooltip(Tooltip.create(Component.literal(tr("after"))));
        before.setTooltip(Tooltip.create(Component.literal(tr("before"))));
        addRenderableWidget(after).at(w - EDGE - after.wide(), 9);
        addRenderableWidget(before).at(w - EDGE - after.wide() - 14 - before.wide(), 9);
        buttonsAt = w - EDGE;
        if (page != null && totem.chief()) {
            // In a town the hero's page says what is missing, and is where one who is a hero already is looked at.
            boolean see = town && !page.canHero();
            FinePress hero = see ? FinePress.gold(Tidepool.tr("hero.page"), () -> HeroScreen.ask(id)) : FinePress.gold(tr("hero"), () -> send(KinActionPayload.Action.HERO, ""));
            hero.active = see || page.canHero();
            if (!hero.active) hero.setTooltip(Tooltip.create(Component.literal(tr("hero_town"))));
            buttonsAt -= hero.wide();
            // In a narrow window the buttons stand over the shelf's end.
            double y = shelfEnd() + hero.wide() + 90 > w - EDGE ? h - 76 : shelfY() + 4;
            addRenderableWidget(hero).at(buttonsAt, y);
            if (page.canPack()) {
                FinePress pack = FinePress.plaque(tr("pack"), () -> {
                    send(KinActionPayload.Action.PACK, "");
                    onClose();
                });
                buttonsAt -= pack.wide() + 8;
                addRenderableWidget(pack).at(buttonsAt, y);
            }
            if (y < shelfY()) buttonsAt = w - EDGE;
        }
        if (page != null && page.canGrow()) {
            FinePress grow = FinePress.gold(tr("grow"), () -> send(KinActionPayload.Action.GROW, ""));
            // Over the others, where it can't be missed.
            addRenderableWidget(grow).at(w - EDGE - grow.wide(), h - 98);
        }
        gather();
    }

    private void back(CampShots.Page to) {
        minecraft.setScreen(new CampScreen(totem, to));
        send(KinActionPayload.Action.BACK, ""); // the camp's screen is brought up to date
    }

    private void town(String to) {
        TownLifeScreen.turn(totem, to);
        send(KinActionPayload.Action.BACK, "");
    }

    @Override
    public void onClose() {
        if (TownTabs.on()) town(HallDoors.CITIZENS);
        else back(CampShots.Page.KIN);
    }

    // ---- the mouse and the keys ------------------------------------------------------------------------------------------

    private double mx, my;

    /** The place on the shelf under the mouse, or -1. */
    private int under() {
        if (page == null || my < shelfY() - 1 || my >= shelfY() + Fine.FRAME + 2 || mx < EDGE) return -1;
        int i = (int) ((mx - EDGE) / STEP);
        return i < page.jobs().size() && mx - EDGE - i * STEP < Fine.FRAME ? i : -1;
    }

    @Override
    public void busy(Places to) {
        if (page != null) for (int i = 0; i < page.jobs().size(); i++) to.fine(EDGE + i * STEP, shelfY() - 1, Fine.FRAME, Fine.FRAME + 3);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        int i = button == 0 && TotemScreen.tabs.command() ? under() : -1;
        if (i < 0) return false;
        String job = page.jobs().get(i);
        Tidepool.click();
        send(KinActionPayload.Action.JOB, page.pinned() && page.job().equals(job) ? "" : job);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return false;
        step(dy < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        if (!minecraft.options.keyInventory.matches(key, scan)) return false;
        minecraft.setScreen(null);
        return true;
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() { if (!(minecraft.screen instanceof CampView.Shown)) CampView.end(); }

    /** Struck while they look round the camp, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) {
            minecraft.setScreen(null);
            return;
        }
        if (++age % ASK == 0) send(KinActionPayload.Action.ASK, "");
        gather();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Nullable private List<String> tip;

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        tip = null;
        try (Fine f = Fine.open(g)) {
            f.shade(0, 0, w * 0.5, h, 0xB0120B08, false);
            f.shade(0, h - 74, w, 74, 0xC8120B08, true);
            f.say(Tidepool.title(Tidepool.fitTitle(font, name(), (int) room())), EDGE, 9, WHITE, 0);
            Worker k = worker();
            if (page != null) {
                draw(f);
                shelf(f);
            } else if (k != null) line(f, TotemScreen.activityText(k), EDGE, 24, SOFT, room());
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        if (tip != null) Theme.TRIBE.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    /** How wide the words at the left may be. */
    private double room() { return Math.max(150, w * 0.46) - EDGE; }

    /** A line that is cut off where it has no more room; the mouse over it says all of it. */
    private void line(Fine f, String text, double x, double y, int colour, double room) {
        String fit = Tidepool.fit(font, text, (int) Math.max(20, room));
        f.say(Component.literal(fit), x, y, colour, 0);
        if (fit.equals(text) || mx < x || mx > x + room || my < y - 1 || my > y + 10) return;
        tip = font.getSplitter().splitLines(text, 200, Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    private void draw(Fine f) {
        boolean idle = page.job().isEmpty() || page.job().equals(Roles.IDLE);
        String job = TotemScreen.jobName(idle ? Roles.IDLE : page.job());
        String does = page.entity() < 0 && page.maxHealth() <= 0 ? Tidepool.tr("jobs.away") : !page.reason().isEmpty() ? Tidepool.tr("jobs.waiting", TotemScreen.reasonText(page.reason()))
                : !page.task().isEmpty() ? Tidepool.tr("jobs.task." + page.task()) : Tidepool.tr(idle ? "jobs.free" : "jobs.between");
        line(f, (page.kin() ? "" : Tidepool.tr("tribe.companion") + ". ") + job + ". " + does, EDGE, 24, page.reason().isEmpty() ? SOFT : BAD, room());
        double y = 36;
        if (page.health() < page.maxHealth() - 0.5f) {
            line(f, Tidepool.tr("tribe_camp.hurt", Math.round(page.health()), Math.round(page.maxHealth())), EDGE, y, BAD, room());
            y += 12;
        }
        y += 6;
        if (!idle) {
            for (int i = 0; i < 3; i++) f.sprite(i < page.marks() ? "feather" : "feather_off", EDGE + i * 9, y - 1, 16, 20);
            line(f, page.marks() == 0 ? tr("learning") : tr("mark" + Math.min(3, page.marks()), job), EDGE + 32, y, GOLD, room() - 32);
            line(f, page.days() == 0 ? tr("all_marks") : page.days() == 1 ? tr("next_day") : tr("next_days", page.days()), EDGE, y + 12, SOFT, room());
            y += 30;
        }
        String knack = "primordia.kin.knack." + page.knack();
        if (I18n.exists(knack)) {
            line(f, I18n.get(knack), EDGE, y, WHITE, room());
            String says = I18n.get(knack + ".does");
            line(f, Character.toUpperCase(says.charAt(0)) + says.substring(1), EDGE, y + 12, SOFT, room());
        } else line(f, I18n.get("primordia.look.gift", TotemScreen.jobName(page.knack())), EDGE, y, WHITE, room());
        y += 30;
        String story = tr("story");
        f.say(Component.literal(story), EDGE, y, WHITE, 0);
        f.rule(EDGE, y + 9, font.width(story));
        y += 15;
        int days = 0;
        for (KinStory.Deed d : page.story()) days = Math.max(days, font.width(tr("day", d.day())) + 7);
        for (KinStory.Deed d : page.story()) {
            f.say(Component.literal(tr("day", d.day())), EDGE, y, SOFT, 0);
            line(f, told(d), EDGE + days, y, WHITE, room() - days);
            y += 12;
        }
        int left = KinStory.KEPT - page.story().size();
        if (left > 0) line(f, left == KinStory.KEPT ? tr("room_all") : tr("room", left), EDGE, y, SOFT, room());
    }

    /** A deed in words. */
    static String told(KinStory.Deed d) {
        return I18n.get("primordia.kin.deed." + d.kind().id(), d.kind() == KinStory.Kind.MASTER ? TotemScreen.jobName(d.about()).toLowerCase(java.util.Locale.ROOT) : d.about());
    }

    private void shelf(Fine f) {
        int hot = under();
        for (int i = 0; i < page.jobs().size(); i++) {
            String job = page.jobs().get(i);
            double x = EDGE + i * STEP, y = shelfY();
            f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xC02F231C);
            f.frame(job.equals(page.job()) ? "on" : i == hot ? "hot" : "", x, y);
            for (Role r : TotemScreen.tabs.roles()) if (r.role().equals(job)) {
                f.g.pose().pushPose();
                f.g.pose().translate(x + 2.5, y + 2.5, 0);
                f.g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(r.icon()))), 0, 0);
                f.g.pose().popPose();
            }
        }
        String shown = hot >= 0 ? page.jobs().get(hot) : page.job();
        String title = shown.isEmpty() || shown.equals(Roles.IDLE) ? tr("none") : TotemScreen.jobName(shown), does = TotemScreen.does(shown);
        String under = hot >= 0 && !does.isEmpty() ? Character.toUpperCase(does.charAt(0)) + does.substring(1) : tr(page.jobs().isEmpty() ? "own" : page.pinned() ? "given" : "give", name());
        double room = buttonsAt - 8 - shelfEnd();
        if (room >= 90) {
            line(f, title, shelfEnd(), shelfY() + 1, GOLD, room);
            if (TotemScreen.tabs.command()) line(f, under, shelfEnd(), shelfY() + 13, SOFT, room);
        } else if (hot >= 0) tip = List.of(title);
    }
}

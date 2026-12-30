package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.voyage.ship.CrewShots;
import dev.primordia.core.voyage.ship.CrewWork.Job;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Berths;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The creatures that crew the ship, at the Ship's Nest: the ship's own rooms, seen from another spot for each page ({@link CampView}), with
 * small words over them and no panel. Crew has everyone gathered at the table. Each job is a page that looks at whoever does it, where it is
 * done; there the best of your other creatures step up to be chosen from. The server checks everything asked for and sends the facts again.
 */
public class ShipmatesScreen extends Screen implements CampView.Shown, Busy {
    private static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, BAD = 0xFFF09A7C;
    private static final UUID NONE = new UUID(0, 0);

    private record Row(UUID id, String name, Optional<Genome> body, String job, int pips, boolean hungry, boolean relieved, boolean mine, String owner, String how) {
        static Row of(CompoundTag t) {
            return new Row(t.getUUID("Id"), t.getString("Name"), GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.getCompound("Body")).result(), t.getString("Job"), t.getInt("Pips"),
                    t.getBoolean("Hungry"), t.getBoolean("Relieved"), t.getBoolean("Mine"), t.getString("Owner"), t.getString("How"));
        }
    }

    private List<Row> crew = List.of(), could = List.of();
    private String ship = "", list = "";
    private int places, food, open, listPage, listPages;
    private boolean may;

    /** The floors of the rooms and where things are in them, sent as the screen opens. */
    private List<Rooms.Spot> floor = List.of();
    @Nullable private Rooms.Spot gather;
    private final Map<Job, Rooms.Spot[]> stations = new HashMap<>();
    /** The views worked out so far, by page and how many stand in it. */
    private final Map<String, Optional<CrewShots.Look>> looks = new HashMap<>();
    /** Bodies made only for the picture. They are in no world's list and have ids no other has. */
    private final Map<UUID, CreatureEntity> bodies = new HashMap<>();

    /** The job whose page is open, or null for the whole crew. */
    @Nullable private Job job;
    /** Whether others step up to be chosen: for the job, or on the crew's page to come aboard. */
    private boolean choosing;
    @Nullable private UUID chosen;
    private double w, h, mx, my, room;

    public ShipmatesScreen(CompoundTag t) {
        super(Component.literal(Tidepool.tr("voyage.mates.title")));
        read(t);
    }

    /** What the server said last. */
    @Nullable private CompoundTag last;

    private void read(CompoundTag t) {
        last = t;
        crew = rows(t, "Crew");
        could = rows(t, "Could");
        ship = t.getString("Ship");
        places = t.getInt("Places");
        food = t.getInt("Food");
        open = t.getInt("Open");
        list = t.getString("List");
        listPage = t.getInt("Page");
        listPages = Math.max(1, t.getInt("Pages"));
        may = t.getBoolean("May");
        if (!t.contains("Rooms")) return;
        CompoundTag r = t.getCompound("Rooms");
        floor = Arrays.stream(r.getLongArray("Floor")).mapToObj(ShipmatesScreen::spot).toList();
        gather = r.contains("Gather") ? spot(r.getLong("Gather")) : null;
        stations.clear();
        looks.clear();
        for (Job j : Job.values()) {
            long[] at = r.getLongArray(j.id());
            if (at.length == 2) stations.put(j, new Rooms.Spot[]{spot(at[0]), spot(at[1])});
        }
    }

    private static Rooms.Spot spot(long at) {
        return new Rooms.Spot(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
    }

    private static List<Row> rows(CompoundTag t, String key) {
        List<Row> out = new ArrayList<>();
        for (Tag x : t.getList(key, Tag.TAG_COMPOUND)) out.add(Row.of((CompoundTag) x));
        return out;
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.mates." + key, args);
    }

    /** The server took a change, or says who could step up. */
    void refresh(CompoundTag t) {
        if (choosing && t.getString("List").isEmpty() || t.equals(last)) return; // nothing new, or an answer from before they stepped up
        read(t);
        rebuildWidgets();
    }

    private void send(String act, UUID who, String of, int page) {
        PacketDistributor.sendToServer(new VoyagePayloads.MateAct(act, who, of, page));
    }

    /** Turns to a job's page, or with null to the crew's. */
    void show(@Nullable Job to) {
        job = to;
        choosing = false;
        rebuildWidgets();
    }

    /** Has the best of the player's other creatures step up. */
    void choose(int page) {
        choosing = true;
        chosen = null;
        send("list", NONE, wanted(), page);
        rebuildWidgets();
    }

    private String wanted() {
        return job == null ? Berths.ANYONE : job.id();
    }

    private boolean open(Job j) {
        return (open >> j.ordinal() & 1) != 0;
    }

    @Nullable
    private Row doing(Job j) {
        return crew.stream().filter(r -> r.job.equals(j.id())).findFirst().orElse(null);
    }

    /** Who can be picked on this page: the crew, or those who stepped up. */
    private List<Row> pick() {
        return choosing ? list.equals(wanted()) ? could : List.of() : job == null ? crew : List.of();
    }

    @Nullable
    private Row chosen() {
        List<Row> all = pick();
        return all.stream().filter(r -> r.id.equals(chosen)).findFirst().orElse(all.isEmpty() ? null : all.get(0));
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    private record Standing(Row row, Vec3 feet, double tall, boolean picks) {}

    private List<Standing> standing = List.of();

    private boolean sight(double[] a, double[] b) {
        return minecraft.level.clip(new ClipContext(new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, minecraft.player)).getType() == HitResult.Type.MISS;
    }

    private Optional<CrewShots.Look> look() {
        Rooms.Spot[] at = job == null || !open(job) ? null : stations.get(job);
        Rooms.Spot middle = at == null ? gather : at[1];
        if (middle == null || minecraft.level == null || minecraft.player == null) return Optional.empty();
        if (!choosing && at != null) return looks.computeIfAbsent(job.id(), k -> CrewShots.work(floor, at[1], at[0], this::sight));
        int n = Math.max(1, pick().size());
        double side = CrewShots.side((double) width / height);
        Optional<CrewShots.Look> all = gather == null ? Optional.empty() : looks.computeIfAbsent("crew#" + n, k -> CrewShots.group(floor, gather, n, null, side, this::sight));
        if (at == null) return all;
        // Nobody is asked to stand where the one at work does. With too little room by the station they step up where the crew gathers.
        Optional<CrewShots.Look> here = looks.computeIfAbsent(job.id() + "#" + n + (doing(job) != null), k -> CrewShots.group(floor.stream().filter(s -> !s.equals(at[1])).toList(), at[1], n, doing(job) == null ? null : at[1], side, this::sight));
        return here.isPresent() && (here.get().stands().size() >= n || all.isEmpty() || all.get().stands().size() <= here.get().stands().size()) ? here : all;
    }

    private void compose() {
        List<Standing> now = new ArrayList<>();
        Optional<CrewShots.Look> found = look();
        if (found.isEmpty()) {
            standing = now;
            CampView.end();
            return;
        }
        CrewShots.Look look = found.get();
        double[] eye = look.eye();
        CampView.to(new CampShots.Shot(eye, look.at(), CrewShots.FOV));
        List<CampView.Stands> cast = new ArrayList<>();
        List<Row> pick = pick();
        for (int i = 0; i < Math.min(pick.size(), look.stands().size()); i++) stand(cast, now, pick.get(i), look.stands().get(i), eye, true);
        Row at = job == null ? null : doing(job);
        Rooms.Spot[] station = job == null ? null : stations.get(job);
        if (at != null && station != null && (!choosing || sight(eye, new double[]{station[1].x() + 0.5, station[1].y() + CrewShots.MIDDLE, station[1].z() + 0.5}) && look != looks.getOrDefault("crew#" + Math.max(1, pick.size()), Optional.empty()).orElse(null))) {
            // It half turns from its work to whoever looks in.
            double[] to = {eye[0] * 0.7 + (station[0].x() + 0.5) * 0.3, 0, eye[2] * 0.7 + (station[0].z() + 0.5) * 0.3};
            stand(cast, now, at, station[1], to, false);
        }
        // The likenesses that walk the rooms, and the player's pack, are left out: each would be there twice, or in the way.
        Set<Integer> out = new HashSet<>();
        Vec3 from = new Vec3(eye[0], eye[1], eye[2]);
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && e.position().distanceToSqr(from) < 64 * 64) out.add(e.getId());
        standing = now;
        CampView.cast(cast, out);
    }

    private void stand(List<CampView.Stands> cast, List<Standing> now, Row r, Rooms.Spot at, double[] to, boolean picks) {
        CreatureEntity c = body(r);
        if (c == null) return;
        Vec3 feet = new Vec3(at.x() + 0.5, at.y(), at.z() + 0.5);
        double tall = Math.max(0.4, c.getBbHeight()), wide = c.genome().map(g -> g.spineLength() * c.getScale()).orElse(1.0);
        float fit = (float) Math.min(1, Math.min(1.9 / tall, 2.2 / Math.max(0.1, wide))); // one too large for the rooms is shown as large as they take
        cast.add(new CampView.Stands(c, feet, (float) CampShots.facing(new double[]{feet.x, feet.y, feet.z}, to), c.getScale() * c.getAgeScale() * fit));
        now.add(new Standing(r, feet, Math.max(0.5, tall * fit), picks));
    }

    @Nullable
    private CreatureEntity body(Row r) {
        CreatureEntity was = bodies.get(r.id);
        if (was != null || r.body.isEmpty()) return was;
        CreatureEntity c = Primordia.CREATURE.get().create(minecraft.level);
        if (c == null) return null;
        c.setGenome(r.body.get());
        c.setId(-7300 - bodies.size());
        c.setPos(minecraft.player.position());
        bodies.put(r.id, c);
        return c;
    }

    // ---- the buttons ------------------------------------------------------------------------------------------------------

    private double factsY() {
        return h - 40;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        if (w != Fine.from(width) || h != Fine.from(height)) looks.clear();
        w = Fine.from(width);
        h = Fine.from(height);
        room = w - EDGE;
        List<FinePress> row = new ArrayList<>();
        row.add(addRenderableWidget(FinePress.word(tr("crew"), () -> show(null)).on(() -> job == null)));
        for (Job j : Job.values()) row.add(addRenderableWidget(FinePress.word(tr("job." + j.id()), () -> show(j)).on(() -> job == j)));
        double x = EDGE, gap = Math.min(13, (w - 2 * EDGE - row.stream().mapToInt(FinePress::wide).sum()) / (row.size() - 1));
        for (FinePress b : row) x += b.at(x, h - 57).wide() + gap;
        if (choosing) chooseButtons();
        else if (job == null) crewButtons();
        else if (may && open(job)) end(FinePress.gold(tr(doing(job) == null ? "find" : "change"), () -> choose(0)));
        compose();
    }

    private void crewButtons() {
        Row r = chosen();
        List<FinePress> all = new ArrayList<>();
        if (r != null && r.mine) all.add(FinePress.word(tr("home"), () -> send("home", r.id, "", 0)));
        if (may && crew.size() < places) all.add(crew.isEmpty() ? FinePress.gold(tr("add"), () -> choose(0)) : FinePress.word(tr("add"), () -> choose(0)));
        if (r != null) Job.byId(r.job).ifPresent(j -> all.add(FinePress.gold(tr("see"), () -> show(j))));
        end(all.toArray(FinePress[]::new));
    }

    private void chooseButtons() {
        Row r = chosen();
        List<FinePress> all = new ArrayList<>();
        all.add(FinePress.word(tr("back"), () -> show(job)));
        if (list.equals(wanted()) && listPages > 1) all.add(FinePress.word(tr("more"), () -> choose(listPage + 1)));
        if (r != null) {
            FinePress take = FinePress.gold(tr("take", r.name), () -> {
                send(job == null ? "add" : "give", r.id, job == null ? "" : job.id(), 0);
                choosing = false;
                rebuildWidgets();
            });
            take.active = !r.how.equals("full");
            all.add(take);
        }
        end(all.toArray(FinePress[]::new));
    }

    /** Puts buttons at the end of the facts, the last one furthest right. In a narrow window they go under them. */
    private void end(FinePress... all) {
        double x = w - EDGE;
        for (int i = all.length - 1; i >= 0; i--) {
            x -= all[i].wide();
            addRenderableWidget(all[i]).at(x, factsY() + (w < 380 ? 26 : 8) - (all[i].bone() ? 3 : 0));
            x -= 11;
        }
        if (w >= 380) room = x;
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    private record Tag2(double x, double y, String line, String under, int pips, boolean on, UUID id) {
        int high() { return 12 + (under.isEmpty() ? 0 : 10) + (pips > 0 ? 8 : 0); }
    }

    private record Spot(double x, double y, double w, double h, UUID id) {
        boolean has(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private final List<Spot> pressable = new ArrayList<>();

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        pressable.clear();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 34, w, h - factsY() + 34, 0xC8120B08, true);
            String title = choosing ? tr("who." + wanted()) : job == null ? ship.isEmpty() ? tr("title") : ship : tr("job." + job.id());
            f.say(Tidepool.title(Tidepool.fitTitle(font, title, (int) (w * 0.7))), EDGE, 9, WHITE, 0);
            line(f, under(), EDGE, 24, w - 2 * EDGE, SOFT);
            facts(f);
            tags(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    /** The line under the page's name. */
    private String under() {
        if (choosing) return tr("step_up");
        if (job != null) return tr("about." + job.id());
        if (places == 0) return tr("no_bunks");
        String aboard = tr("aboard", crew.size(), places);
        return crew.isEmpty() ? aboard : aboard + " " + (food < crew.size() ? tr("food.none") : food < 2 * crew.size() ? tr("food.day") : tr("food", food / crew.size()));
    }

    private void line(Fine f, String text, double x, double y, double room, int colour) {
        f.say(Component.literal(Tidepool.fit(font, text, (int) Math.max(20, room))), x, y, colour, 0);
    }

    /** The two lines about who is chosen, or about the job. */
    private void facts(Fine f) {
        Row r = choosing || job == null ? chosen() : doing(job);
        String first, second;
        int colour = SOFT;
        if (choosing) {
            boolean here = list.equals(wanted());
            first = r != null ? r.name : here ? tr("nobody") : "";
            second = r == null ? here ? tr(job == null ? "none" : "none_can") : "" : job == null ? tr(r.job.isEmpty() ? "no_job" : "good_as." + r.job)
                    : tr("how." + r.how, doing(job) == null ? "" : doing(job).name);
        } else if (job != null && !open(job)) {
            first = tr("closed");
            second = tr("needs." + job.id());
        } else if (r == null) {
            first = tr(job == null ? "empty" : "nobody_does");
            second = may ? tr(job == null ? "empty.how" : "nobody_does.how") : tr("not_yours");
        } else {
            String name = r.owner.isEmpty() ? r.name : tr("of", r.name, r.owner);
            first = job != null ? name : tr("is", name, tr("job." + (r.job.isEmpty() ? "off" : r.job)));
            second = r.relieved ? tr("relieved") : r.hungry ? tr("hungry") : job != null ? tr("fed") : tr("does." + (r.job.isEmpty() ? "off" : r.job));
            if (r.hungry && !r.relieved) colour = BAD;
        }
        line(f, first, EDGE, factsY(), room - EDGE - 24, r == null ? WHITE : GOLD);
        if (r != null && r.pips > 0) f.pips(r.pips, NestRoles.MAX_PIPS, Fine.GOLD, EDGE + 6 + Math.min(font.width(first), room - EDGE - 24), factsY() + 2);
        line(f, second, EDGE, factsY() + 13, room - EDGE, colour);
    }

    private void tags(Fine f) {
        Row now = chosen();
        List<Tag2> all = new ArrayList<>();
        for (Standing s : standing) {
            double[] at = CampView.on(s.feet.add(0, s.tall + 0.15, 0));
            if (at == null || at[0] < -0.02 || at[0] > 1.02 || at[1] > 1) continue;
            boolean on = s.picks && now != null && now.id.equals(s.row.id);
            String under = !s.picks ? choosing ? tr("now") : "" : choosing ? "" : tr("job." + (s.row.job.isEmpty() ? "off" : s.row.job));
            all.add(new Tag2(at[0] * w, at[1] * h, s.row.name, under, choosing || !s.picks ? s.row.pips : 0, on, s.picks ? s.row.id : NONE));
        }
        all.sort(Comparator.comparing((Tag2 t) -> !t.on).thenComparing(Comparator.comparingDouble((Tag2 t) -> t.y).reversed())); // the chosen one stays put and others make way upward
        List<Spot> laid = new ArrayList<>();
        for (Tag2 t : all) {
            double tw = Math.max(Math.max(font.width(t.line), font.width(t.under)), t.pips > 0 ? 15 : 0) + 8, x = Math.clamp(t.x - tw / 2, EDGE, Math.max(EDGE, w - EDGE - tw));
            double y = Math.clamp(t.y - t.high(), 38, Math.max(38, factsY() - 22 - t.high()));
            for (int tries = 0; tries < 8; tries++) {
                Spot over = null;
                for (Spot s : laid) if (x < s.x + s.w + 2 && s.x < x + tw + 2 && y < s.y + s.h + 1 && s.y < y + t.high() + 1) over = s;
                if (over == null) break;
                y = over.y - t.high() - 2;
            }
            if (y < 36) continue; // it would lie on the page's own lines
            Spot s = new Spot(x, y, tw, t.high(), t.id);
            laid.add(s);
            boolean picks = !t.id.equals(NONE), hot = picks && s.has(mx, my);
            f.box(x, y, tw, t.high(), hot ? 0xC0281A12 : 0x96160F0B);
            if (t.on) f.box(x, y + t.high(), tw, 1, GOLD);
            f.say(Component.literal(t.line), x + tw / 2, y + 2, hot || t.on ? GOLD : WHITE, 0.5);
            if (!t.under.isEmpty()) f.say(Component.literal(t.under), x + tw / 2, y + 12, SOFT, 0.5);
            if (t.pips > 0) f.pips(t.pips, NestRoles.MAX_PIPS, Fine.GOLD, x + tw / 2 - 7, y + t.high() - 8);
            if (picks) pressable.add(s);
        }
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    /** Who is under the mouse, by name or by body. */
    @Nullable
    private UUID hit() {
        for (Spot s : pressable) if (s.has(mx, my)) return s.id;
        UUID best = null;
        double near = Double.MAX_VALUE;
        for (Standing s : standing) {
            double[] low = CampView.on(s.feet), high = CampView.on(s.feet.add(0, s.tall, 0));
            if (!s.picks || low == null || high == null) continue;
            double tall = Math.abs(low[1] - high[1]) * h, dx = Math.abs(mx - low[0] * w);
            if (my < high[1] * h - 2 || my > low[1] * h + 4 || dx > Math.max(8, tall * 0.55) || dx >= near) continue;
            near = dx;
            best = s.row.id;
        }
        return best;
    }

    private void pick(UUID id) {
        Tidepool.click();
        chosen = id;
        rebuildWidgets();
    }

    @Override
    public void busy(Places to) {
        for (Spot s : pressable) to.fine(s.x(), s.y(), s.w(), s.h());
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        UUID id = button == 0 && my < h - 60 ? hit() : null;
        if (id == null) return false;
        pick(id);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        List<Row> all = pick();
        if (dy == 0 || all.size() < 2) return false;
        pick(all.get(Math.floorMod(all.indexOf(chosen()) + (dy < 0 ? 1 : -1), all.size())).id);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (minecraft.options.keyInventory.matches(key, scan)) {
            super.onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** One step back at a time: from choosing to the page, and from there out. */
    @Override
    public void onClose() {
        if (choosing) show(job);
        else super.onClose();
    }

    @Override
    public void removed() {
        if (!(minecraft.screen instanceof CampView.Shown)) CampView.end();
    }

    /** Hurt, or no longer inside, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) super.onClose();
        else {
            if (++ticks % 40 == 0 && !choosing) send("list", NONE, Berths.NOBODY, 0); // they eat, and others aboard change things too
            compose();
        }
    }

    private int ticks;

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

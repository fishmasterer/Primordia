package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.YardRanks;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.voyage.PostRules;
import dev.primordia.neoforge.civ.war.ColonyPosts;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The soldiers posted to a colony (docs/colonies.md, "Soldiers"): they stand before its Outpost block, each kind together, with the food they
 * eat beside them. A box for each kind has - and +, which send one home or post one; held down, they do so with all of that kind.
 */
public final class ColonySoldiersScreen extends ColonyPlaceScreen {
    private static final String FOOD = "food", LESS = "less:", MORE = "more:";
    private static final int BOX_H = 18;
    /** Ticks - or + is held before all of that kind go. */
    private static final int HOLD = 12;

    /** One kind of troop: how many are here, on the way and at home, how many of those here are hurt, and the stacks to take them from. */
    private static final class Kind {
        final String troop;
        int here, coming, home, hurt, tier;
        @Nullable Genome body;
        /** Each {id, how many}: those who can be sent home, the ones on the way first, and those who can be posted. */
        final List<Map.Entry<String, Integer>> back = new ArrayList<>(), out = new ArrayList<>();

        Kind(String troop) { this.troop = troop; }

        String name() { return Tidepool.tr("troop." + troop); }

        int posted() { return here + coming; }
    }

    private Map<String, Kind> kinds = Map.of();
    @Nullable private CompoundTag read;
    private String picked = "";
    /** What is held down, and for how many ticks yet. */
    private String held = "";
    private int holding;

    private ColonySoldiersScreen(CompoundTag data) { super(Component.literal(tr("tab_soldiers")), data); }

    static void open(CompoundTag data) { Minecraft.getInstance().setScreen(new ColonySoldiersScreen(data)); }

    private CompoundTag men() { return data.getCompound("Soldiers"); }

    private void read() {
        if (read == data) return;
        read = data;
        Map<String, Kind> all = new LinkedHashMap<>();
        for (String of : List.of("Coming", "Here", "Garrison")) for (Tag x : men().getList(of, Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Kind k = all.computeIfAbsent(t.getString("Troop"), Kind::new);
            int n = t.getInt("N");
            k.tier = Math.max(k.tier, t.getInt("Tier"));
            if (k.body == null && t.contains("Body")) k.body = GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.get("Body")).result().orElse(null);
            var stack = Map.entry(t.getUUID("Id").toString(), n);
            if (of.equals("Garrison")) {
                k.home += n;
                k.out.add(stack);
            } else {
                k.back.add(stack);
                if (of.equals("Coming")) k.coming += n;
                else {
                    k.here += n;
                    k.hurt += t.getInt("Hurt");
                }
            }
        }
        // Those who are here come first, then the best.
        Map<String, Kind> sorted = new LinkedHashMap<>();
        all.values().stream().sorted(java.util.Comparator.comparing((Kind k) -> k.posted() == 0).thenComparing(k -> -k.tier).thenComparing(Kind::name)).forEach(k -> sorted.put(k.troop, k));
        kinds = sorted;
        if (!kinds.containsKey(picked) && !picked.equals(FOOD)) picked = kinds.isEmpty() ? FOOD : kinds.keySet().iterator().next();
    }

    private int posted() { return kinds.values().stream().mapToInt(Kind::posted).sum(); }

    // ---- what can be done -------------------------------------------------------------------------------------------------

    private boolean may() { return men().getBoolean("May"); }

    private boolean canPost(@Nullable Kind k) { return k != null && may() && k.home > 0 && posted() < PostRules.MOST; }

    private boolean canCall(@Nullable Kind k) { return k != null && may() && k.posted() > 0; }

    /** Sends one of a kind there or home, or as many as go. */
    private void send(Kind k, boolean out, boolean all) {
        if (!(out ? canPost(k) : canCall(k))) return;
        int left = !all ? 1 : out ? Math.min(k.home, PostRules.MOST - posted()) : k.posted();
        for (var stack : out ? k.out : k.back) {
            int n = Math.min(left, stack.getValue());
            if (n <= 0) break;
            send(out ? "post" : "recall", stack.getKey() + ":" + n);
            left -= n;
        }
    }

    private boolean canFeed() {
        return posted() > 0 && men().getInt("Food") < men().getInt("Room") && minecraft.player.getInventory().items.stream().anyMatch(ColonyPosts::handsIn);
    }

    // ---- the page ---------------------------------------------------------------------------------------------------------

    @Override
    List<String> ids() {
        read();
        List<String> out = new ArrayList<>(kinds.keySet());
        out.add(FOOD);
        return out;
    }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (id.startsWith(LESS) || id.startsWith(MORE)) {
            picked = id.substring(LESS.length());
            held = id;
            holding = HOLD;
            Tidepool.click();
            send(kinds.get(picked), id.startsWith(MORE), false);
        } else if (!id.equals(picked)) {
            picked = id;
            Tidepool.click();
        } else if (id.equals(FOOD)) {
            if (canFeed()) send("food", "");
        } else send(kinds.get(id), true, false); // a second click does what the gold button does
        rebuildWidgets();
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        picked = all.get(Math.floorMod(all.indexOf(picked) + by, all.size()));
        rebuildWidgets();
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        held = "";
        return super.mouseReleased(x, y, button);
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.screen != this || held.isEmpty() || --holding > 0) return;
        Kind k = kinds.get(held.substring(LESS.length()));
        if (k != null) send(k, held.startsWith(MORE), true);
        held = "";
    }

    @Override
    void buttons() {
        read();
        FinePress leave = leaves();
        addRenderableWidget(leave).at(w - EDGE - leave.wide(), wordsY());
        Kind k = kinds.get(picked);
        FinePress food = tip(FinePress.plaque(tr("soldiers_feed"), () -> send("food", "")), Component.literal(tr("soldiers_feed_tip")));
        food.active = canFeed();
        FinePress post = FinePress.gold(k == null ? tr("soldiers_post_none") : Tidepool.fit(font, tr("soldiers_post", k.name()), narrow() ? 90 : 150), () -> send(kinds.get(picked), true, false));
        post.active = canPost(k);
        end(1, food, tip(post, Component.literal(!may() ? tr("soldiers_may") : k == null || k.home == 0 ? tr(kinds.values().stream().allMatch(x -> x.home == 0) ? "soldiers_home_none" : "soldiers_home_kind")
                : posted() >= PostRules.MOST ? tr("soldiers_full", PostRules.MOST) : tr("soldiers_send_tip"))));
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    /** How far to the right of the middle the food stands. */
    private double crates;

    @Override
    void gather() {
        read();
        Map<String, CreatureEntity> bodies = new HashMap<>();
        List<YardRanks.Kind> who = new ArrayList<>();
        List<Kind> shown = kinds.values().stream().filter(k -> k.posted() > 0).toList();
        // As many kinds as there is room for, with the chosen one among them.
        int at = Math.max(0, shown.indexOf(kinds.get(picked))), from = at / YardRanks.KINDS * YardRanks.KINDS;
        for (Kind k : shown.subList(from, Math.min(shown.size(), from + YardRanks.KINDS))) {
            CreatureEntity c = made("post:" + k.troop, k.body != null ? k.body : standIn(List.of()));
            if (c == null) continue;
            c.setSquadMarks(SquadMarks.of(men().getInt("Colour"), false, Troop.byId(k.troop).orElse(null)));
            bodies.put(k.troop, c);
            who.add(new YardRanks.Kind(k.troop, k.posted(), tall(c)));
        }
        YardRanks.Side side = YardRanks.side(List.of(), who);
        double half = Math.ceil(Math.max(5, side.end() / 2 + 1)), by = -(side.end() + 1.5) / 2;
        ground(half);
        CampShots.Shot shot = yard.shot(half, aspect());
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        side.at().forEach((id, spots) -> {
            CreatureEntity c = bodies.get(id);
            float scale = whole(c) * (float) Math.min(1, YardRanks.LARGEST / tall(c));
            for (double[] s : spots) stand(cast, now, id, c, floor(YardRanks.spot(yard.middle(), yard.dir(), s, true, by)), shot.eye(), scale);
        });
        cast(cast, now, others(), shot.eye());
        crates = half * 0.3;
        CampView.more(this::food);
    }

    private Vec3 larder() { return floor(CampShots.spot(yard.middle(), yard.dir(), 4.3, crates)); }

    /** Three barrels, with hay on as many as the food fills. */
    private void food(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (minecraft == null || minecraft.level == null || yard == null || posted() == 0) return;
        int light = begin(pose, cam, larder()), room = Math.max(1, men().getInt("Room")), full = Math.ceilDiv(3 * men().getInt("Food"), room);
        for (int i = 0; i < 3; i++) {
            double x = (i - 1) * 0.8 - 0.35;
            block(pose, buffers, light, Blocks.BARREL.defaultBlockState(), x, 0, -0.35, 0.7, 0.7, 0.7);
            if (i < full) block(pose, buffers, light, Blocks.HAY_BLOCK.defaultBlockState(), x + 0.05, 0.7, -0.3, 0.6, 0.25, 0.6);
        }
        pose.popPose();
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    @Override
    double low() { return Math.min(super.low(), wordsY() - 6); }

    private double boxWide() { return Math.clamp((w - 2 * EDGE - 40) / 3 - 5, 66, 112); }

    private int boxes() { return Math.max(1, (int) ((w - 2 * EDGE - 36) / (boxWide() + 5))); }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, tr("soldiers_title", planet()), false);
        int here = kinds.values().stream().mapToInt(k -> k.here).sum(), coming = posted() - here, home = kinds.values().stream().mapToInt(k -> k.home).sum(), leaving = men().getInt("Leaving");
        String count = tr("soldiers_count", here, PostRules.MOST);
        if (!narrow()) count += (coming > 0 ? tr("soldiers_count_coming", coming) : "") + tr("soldiers_count_home", home) + (leaving > 0 ? tr("soldiers_count_leaving", leaving) : "");
        line(f, count, EDGE, titleY() + 15, half(), SOFT);
        defence(f);
        tags();
        boxes(f);
        int eats = men().getInt("Eats"), grows = men().getInt("Grows"), food = men().getInt("Food"), lacks = Math.max(0, eats - grows), spice = (lacks + PostRules.SPICE_FEEDS - 1) / PostRules.SPICE_FEEDS;
        boolean none = posted() == 0, hungry = men().getInt("Hungry") > 0, out = !none && lacks > food;
        facts(f, none ? tr("soldiers_none") : hungry ? tr("soldiers_hungry") : out ? tr("soldiers_spice", spice) : tr(narrow() ? "soldiers_food_short" : "soldiers_food", eats, planet(), grows), hungry || out ? BAD : WHITE,
                !may() ? tr("soldiers_may") : tr(narrow() ? "soldiers_about_short" : "soldiers_about"), SOFT);
    }

    private void tags() {
        for (Kind k : kinds.values()) if (k.posted() > 0)
            tag(k.troop, k.posted() + " " + k.name(), k.hurt > 0 ? tr("soldiers_some_hurt", k.hurt) : k.coming > 0 ? k.here == 0 ? tr("soldiers_at_dawn") : tr("soldiers_some_coming", k.coming) : tr("soldiers_well"),
                    k.hurt > 0 ? BAD : k.coming > 0 ? SOFT : GOOD);
        for (Standing s : standing) body(s, s.id());
        if (posted() > 0) {
            int food = men().getInt("Food"), lacks = Math.max(0, men().getInt("Eats") - men().getInt("Grows"));
            tag(larder().add(0, 1.1, 0), tr("soldiers_larder", food), WHITE, lacks == 0 ? tr("soldiers_fed") : food < lacks ? tr("soldiers_out") : tr("soldiers_lasts", food / lacks), lacks > 0 && food < lacks ? BAD : GOOD,
                    picked.equals(FOOD), FOOD);
            thing(larder().add(0, 0.4, 0), 2.4, FOOD);
        }
        // Over the nearest Watchtower that is in sight.
        List<Vec3> towers = new ArrayList<>();
        for (Tag x : data.getList("Plots", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            if (t.getBoolean("Done") && t.getString("Kind").equals(TownBuilding.WATCHTOWER.id))
                towers.add(new Vec3(place().getX() + t.getInt("X") + CityPlan.PLOT / 2.0, place().getY() + 8, place().getZ() + t.getInt("Z") + CityPlan.PLOT / 2.0));
        }
        towers.stream().filter(t -> on(t) != null).min(java.util.Comparator.comparingDouble(t -> t.distanceToSqr(new Vec3(yard.middle()[0], yard.middle()[1], yard.middle()[2]))))
                .ifPresent(t -> tag(t, tr(towers.size() == 1 ? "soldiers_tower" : "soldiers_towers", towers.size()), WHITE, tr("defence", towers.size()), SOFT, false, ""));
    }

    /** A box for each kind, as many as there is room for with the chosen one among them. */
    private void boxes(Fine f) {
        List<Kind> all = List.copyOf(kinds.values());
        double wide = boxWide(), y = wordsY() - 5;
        int fits = boxes(), from = Math.max(0, Math.min(all.size() - fits, all.indexOf(kinds.get(picked)) - fits / 2));
        for (int i = from; i < Math.min(all.size(), from + fits); i++) {
            Kind k = all.get(i);
            double x = EDGE + (i - from) * (wide + 5);
            boolean on = picked.equals(k.troop), less = spot(x + wide - 40, y, 14, BOX_H, LESS + k.troop), more = spot(x + wide - 14, y, 14, BOX_H, MORE + k.troop), over = spot(x, y, wide - 40, BOX_H, k.troop);
            f.box(x, y, wide, BOX_H, on ? GOLD : over ? 0xFF9A7A50 : 0xFF6A5238);
            f.box(x + 1, y + 1, wide - 2, BOX_H - 2, 0xF02F231C);
            line(f, k.name(), x + 6, y + 5, wide - 48, on ? GOLD : WHITE);
            f.say(Component.literal("-"), x + wide - 33, y + 5, !canCall(k) ? 0xFF6A5238 : less ? WHITE : GOLD, 0.5);
            f.say(Component.literal(String.valueOf(k.posted())), x + wide - 20, y + 5, WHITE, 0.5);
            f.say(Component.literal("+"), x + wide - 7, y + 5, !canPost(k) ? 0xFF6A5238 : more ? WHITE : GOLD, 0.5);
            if (less || more) tip = List.of(tr(less ? k.coming > 0 ? "soldiers_stay_tip" : "soldiers_recall_tip" : "soldiers_send_tip"), tr("soldiers_hold_tip"), tr("soldiers_garrison", k.home));
            else if (over) tip = List.of(tr("soldiers_stack", k.name(), Tidepool.tr("army.tier." + k.tier)), tr("soldiers_garrison", k.home));
        }
        String worth = tr("soldiers_worth");
        double until = w - EDGE - 40, starts = EDGE + Math.min(fits, all.size()) * (wide + 5) + 10;
        if (until - font.width(worth) >= starts) f.say(Component.literal(worth), until, wordsY(), SOFT, 1);
    }
}

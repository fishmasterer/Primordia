package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.act.ActRow;
import dev.primordia.core.civ.act.ActRow.Piece;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.ActRowPayload;
import dev.primordia.neoforge.network.ActRowPayload.Change;
import dev.primordia.neoforge.network.ActRowPayload.Place;
import dev.primordia.neoforge.network.ActRowPayload.Row;
import dev.primordia.neoforge.network.ActRowPayload.Side;
import dev.primordia.neoforge.network.ActRowPayload.State;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The grand acts of the player's town, each on a stone before its Hall ({@link ActRow}; docs/grand-acts.md, "Picking one"). A click on one picks
 * it, a word picks the city, a strip shows what would be different there, and the gold button calls it.
 */
public final class ActRowScreen extends WordsScreen {
    /** In a narrower window the words are fewer. */
    private static final int NARROW = TroopYardScreen.NARROW, STRIP = 18;
    private static final String[] FACES = {"face_furious", "face_upset", "face_calm", "face_pleased", "face_delighted"};

    private ActRowPayload acts;
    private int picked, city, firstCity;
    @Nullable private MusterYard.Yard yard;
    private List<Change> strip = List.of();
    private String named = "";
    private static final Map<GrandAct, List<Piece>> MODELS = new EnumMap<>(GrandAct.class);

    private ActRowScreen(ActRowPayload acts) {
        super(Component.translatable("primordia.ui.acts.title"));
        this.acts = acts;
        for (int i = acts.rows().size() - 1; i >= 0; i--) if (acts.rows().get(i).state() == State.READY) picked = i;
    }

    static void open(ActRowPayload acts) {
        if (!acts.rows().isEmpty()) Minecraft.getInstance().setScreen(new ActRowScreen(acts));
    }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    private Row row() { return acts.rows().get(picked); }

    @Nullable
    private Place on() { return row().on().isEmpty() ? null : row().on().get(Math.min(city, row().on().size() - 1)); }

    /** The acts whose stones are here now. */
    private List<Row> here() {
        int from = ActRow.first(picked, acts.rows().size());
        return acts.rows().subList(from, Math.min(from + ActRow.SHOWN, acts.rows().size()));
    }

    @Override
    List<String> ids() { return acts.rows().stream().map(r -> r.act().id).toList(); }

    @Override
    String chosen() { return row().act().id; }

    @Override
    void press(String id) { pick(ids().indexOf(id)); }

    @Override
    void step(int by) { pick(picked + by); }

    private void pick(int to) {
        picked = Math.floorMod(to, acts.rows().size());
        city = firstCity = 0;
        rebuildWidgets();
    }

    private void turn(int by) {
        int pages = Math.ceilDiv(acts.rows().size(), ActRow.SHOWN);
        pick(Math.floorMod(picked / ActRow.SHOWN + by, pages) * ActRow.SHOWN);
    }

    // ---- its words ---------------------------------------------------------------------------------------------------

    private static String text(Component c) { return Tidepool.named(c.getString()); }

    private static String name(Row r) { return r.any() ? Tidepool.tr("acts.last") : Component.translatable("primordia.msg.civ.acts.name." + r.act().id).getString(); }

    private String state(Row r) {
        return switch (r.state()) {
            case READY -> Tidepool.tr("acts.ready");
            case RESTS -> Tidepool.tr((w < NARROW ? "acts.in" : "acts.ready_in") + (r.n() == 1 ? ".one" : ""), r.n());
            case CITIES -> Tidepool.tr("acts.at_cities", r.n());
            case WAITS -> Tidepool.tr("acts.waits");
            case NO -> Tidepool.tr("acts.not_now");
        };
    }

    /** Whether the town has what the act needs, so that its stone has its colour. */
    private static boolean open(Row r) { return r.state() != State.CITIES; }

    private static int colour(Row r) {
        if (!open(r)) return SOFT;
        if (r.act().last()) return GOLD;
        return switch (r.act().route) {
            case FORCE -> 0xFFFF9A7C;
            case SWAY -> 0xFF8CE07A;
            case TRADE -> 0xFF7DBEFF;
        };
    }

    @Override
    void buttons() {
        Row r = row();
        Place at = on();
        strip = at == null ? List.of() : at.changes();
        List<FinePress> words = new ArrayList<>(), right = new ArrayList<>();
        if (acts.rows().size() > ActRow.SHOWN) {
            right.add(FinePress.word("<", () -> turn(-1)));
            right.add(FinePress.word(">", () -> turn(1)));
        }
        if (acts.voting()) right.add(FinePress.word(Component.translatable("primordia.msg.civ.acts.see_vote").getString(), () -> ask("town vote")));
        right.add(FinePress.word(Tidepool.tr("talk.leave"), this::onClose));
        if (at != null && !at.name().isEmpty()) cities(words, w - 2 * EDGE - right.stream().mapToInt(b -> b.wide() + 13).sum());

        FinePress gold = FinePress.gold(r.act().last() ? Component.translatable("primordia.msg.civ.acts.call_vote").getString() : Tidepool.tr("acts.call", Tidepool.number(r.price())),
                () -> ask("town act " + r.act().id + " " + (at == null || at.name().isEmpty() ? "go" : at.city())));
        gold.active = at != null && r.pays() && acts.may();
        lay(words, right, gold, says(r, at));
    }

    /** The cities it can be used on, as many as there is room for in one row, with a way to the rest. */
    private void cities(List<FinePress> words, double room) {
        List<Place> all = row().on();
        FinePress label = FinePress.word(Tidepool.tr("acts.on"), () -> {}).colour(SOFT);
        label.active = false;
        words.add(label);
        FinePress more = FinePress.word(">", () -> {});
        double left = room - label.wide() - 13 - more.wide();
        int i = firstCity;
        for (; i < all.size(); i++) {
            int n = i;
            FinePress b = FinePress.word(all.get(i).name(), () -> {
                city = n;
                rebuildWidgets();
            }).on(() -> city == n);
            if (i > firstCity && left < b.wide() + 13) break;
            left -= b.wide() + 13;
            words.add(b);
        }
        if (i >= all.size() && firstCity == 0) return;
        int next = i >= all.size() ? 0 : i;
        words.add(FinePress.word(">", () -> {
            city = firstCity = next;
            rebuildWidgets();
        }));
    }

    /** Does what the server is asked in words for, and makes room for what is seen of it. */
    private void ask(String command) {
        if (minecraft.player != null) minecraft.player.connection.sendCommand(command);
        onClose();
    }

    private List<Said> says(Row r, @Nullable Place at) {
        List<Said> out = new ArrayList<>();
        boolean narrow = w < NARROW;
        String does = text(at == null ? r.about() : at.does());
        named = name(r);
        out.add(new Said(named + "  " + (at == null || narrow && !r.act().last() ? does : Tidepool.tr("acts.costs", Tidepool.money(r.price())) + " " + does), WHITE));
        String why = text(r.why());
        if (!why.isEmpty()) out.add(new Said(why.endsWith(".") ? why : Tidepool.tr("acts.why", why), BAD));
        else if (!acts.may()) out.add(new Said(Tidepool.tr("acts.may_not"), BAD));
        else if (!r.pays()) out.add(new Said(Component.translatable("primordia.msg.civ.acts.no_money", Tidepool.money(r.price())).getString(), BAD));
        String from = r.from().map(m -> Tidepool.tr("acts.from." + m.name().toLowerCase(java.util.Locale.ROOT))).orElse(Tidepool.tr("acts.from.last"));
        out.add(new Said(r.rest() > 0 ? from + " " + Tidepool.tr("acts.rests", r.rest()) : from, SOFT));
        return out;
    }

    /** Room for the strip between the words and what is said. */
    @Override
    double wordsY() { return super.wordsY() - (strip.isEmpty() ? 0 : STRIP + 5); }

    // ---- before the Hall ---------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return minecraft.player.blockPosition(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    /** The ground at a place of the row. A stone stays in its place whatever is there, as its foot goes into the ground. */
    private Vec3 floor(double[] at) { return CampView.floor(CampShots.spot(yard.middle(), yard.dir(), at[0], at[1])); }

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height);
        if (yard == null) yard = MusterYard.find(acts.yard().orElse(null), ActRow.HALF, aspect);
        CampShots.Shot shot = yard.shot(ActRow.HALF, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        CreatureEntity you = made("acts:you", ClientForms.self().map(f -> f.genome).orElse(null));
        if (you != null) {
            double[] at = CampShots.spot(yard.middle(), yard.dir(), ActRow.you(here().size())[0], ActRow.you(here().size())[1]);
            stand(cast, now, "", you, CampView.free(at, yard.dir()), yard.middle(), TroopYardScreen.whole(you) * (float) Math.min(1, ActRow.LARGEST / TroopYardScreen.tall(you)));
        }
        cast(cast, now, others(), shot.eye());
        CampView.ghost(List.of());
        CampView.more(this::stones);
    }

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    private void stones(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard == null || minecraft == null || minecraft.level == null) return;
        List<Row> here = here();
        List<double[]> spots = ActRow.spots(here.size());
        for (int i = 0; i < here.size(); i++) {
            Row r = here.get(i);
            boolean on = r == row();
            int light = begin(pose, cam, floor(spots.get(i)), yard.dir());
            float unit = 1f / ActRow.UNITS;
            pose.scale(unit, unit, unit);
            for (Piece q : ActRow.stone()) piece(pose, buffers, light, q, r, on);
            for (Piece q : MODELS.computeIfAbsent(r.act(), ActRow::model)) piece(pose, buffers, light, q, r, on);
            if (on && r.state() == State.READY) for (double[] s : ActRow.sparks(Util.getMillis() / 1000.0))
                block(pose, buffers, LightTexture.FULL_BRIGHT, way(r).defaultBlockState(), s[0], s[1], s[2], 1.6, 1.6, 1.6);
            pose.popPose();
        }
        for (double[] at : ActRow.lamps(here.size())) {
            int light = begin(pose, cam, floor(at), yard.dir());
            block(pose, buffers, light, Blocks.DARK_OAK_LOG.defaultBlockState(), -0.08, -0.3, -0.08, 0.16, 1.9, 0.16);
            block(pose, buffers, LightTexture.FULL_BRIGHT, Blocks.SHROOMLIGHT.defaultBlockState(), -0.17, 1.6, -0.17, 0.34, 0.34, 0.34);
            block(pose, buffers, light, Blocks.DARK_OAK_PLANKS.defaultBlockState(), -0.22, 1.94, -0.22, 0.44, 0.08, 0.44);
            pose.popPose();
        }
    }

    private void piece(PoseStack pose, MultiBufferSource buffers, int light, Piece q, Row r, boolean on) {
        boolean lit = on && open(r) && (q.of() == ActRow.Stuff.WAY || q.of() == ActRow.Stuff.BAND);
        pose.pushPose();
        pose.translate(q.x(), q.y(), q.z());
        if (q.yaw() != 0) pose.mulPose(Axis.YP.rotationDegrees((float) q.yaw()));
        if (q.pitch() != 0) pose.mulPose(Axis.XP.rotationDegrees((float) q.pitch()));
        if (q.roll() != 0) pose.mulPose(Axis.ZP.rotationDegrees((float) q.roll()));
        Block of = switch (q.of()) {
            case STONE -> Blocks.STONE_BRICKS;
            case PLANKS -> Blocks.DARK_OAK_PLANKS;
            case LOG -> Blocks.DARK_OAK_LOG;
            case IRON -> Blocks.IRON_BLOCK;
            case CLOTH -> Blocks.WHITE_WOOL;
            case CLOUD -> Blocks.BLACK_WOOL;
            case SACK -> Blocks.BROWN_WOOL;
            case GOLD -> Blocks.GOLD_BLOCK;
            case WAY -> way(r);
            case BAND -> open(r) ? way(r) : Blocks.GRAY_CONCRETE;
        };
        block(pose, buffers, lit ? LightTexture.FULL_BRIGHT : light, of.defaultBlockState(), -q.wide() / 2, -q.high() / 2, -q.deep() / 2, q.wide(), q.high(), q.deep());
        pose.popPose();
    }

    private static Block way(Row r) {
        if (r.act().last()) return open(r) ? Blocks.GOLD_BLOCK : Blocks.YELLOW_TERRACOTTA;
        if (!open(r)) return Blocks.GRAY_CONCRETE;
        return switch (r.act().route) {
            case FORCE -> Blocks.RED_CONCRETE;
            case SWAY -> Blocks.LIME_CONCRETE;
            case TRADE -> Blocks.LIGHT_BLUE_CONCRETE;
        };
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        boolean narrow = w < NARROW;
        title(f, getTitle().getString(), false);
        f.say(Component.literal(narrow ? Tidepool.tr("acts.hold" + (acts.cities() == 1 ? ".one" : ""), acts.cities()) : Tidepool.tr("acts.why_these")), EDGE, titleY() + 15, SOFT, 0);
        title(f, narrow ? Tidepool.number(acts.fund()) : Tidepool.money(acts.fund()), true);
        f.say(Component.literal(Tidepool.tr(narrow ? "acts.fund.short" : "acts.fund")), w - EDGE, titleY() + 15, SOFT, 1);
        does(f);
        if (!named.isEmpty()) f.say(Component.literal(named), EDGE, factsY(), open(row()) ? colour(row()) : GOLD, 0); // over the same words of the first line
        if (!strip.isEmpty()) strip(f);
        if (yard == null) return;
        List<Row> here = here();
        List<double[]> spots = ActRow.spots(here.size());
        double front = 31.0 / ActRow.UNITS;
        for (int i = 0; i < here.size(); i++) {
            Row r = here.get(i);
            Vec3 at = floor(spots.get(i));
            thing(at.add(0, 1.6, 0), 2.6, r.act().id);
            tag(at.add(yard.dir()[0] * front, 0, yard.dir()[1] * front), name(r), colour(r), state(r), r.state() == State.READY ? GOOD : SOFT, r == row(), r.act().id);
        }
    }

    /** What would be different, before and after, as many of them as there is room for. */
    private void strip(Fine f) {
        double y = factsY() - STRIP - 6, x = EDGE + 6, end = w - EDGE;
        double[] wide = strip.stream().mapToDouble(this::wide).toArray();
        double all = 0;
        int n = 0;
        while (n < wide.length && (n == 0 || EDGE + 12 + all + wide[n] <= end)) all += wide[n++];
        double bar = Math.min(end - EDGE, Math.max(all + 6, Math.min(420, end - EDGE)));
        f.box(EDGE, y, bar, STRIP, 0xBE160F0B);
        f.box(EDGE, y + STRIP, bar, 1, colour(row()));
        for (int i = 0; i < n; i++) {
            Change c = strip.get(i);
            x = word(f, text(c.what()), x, y + 5, SOFT) + 8;
            x = side(f, c.before(), x, y + 5, GOLD) + 6;
            x = word(f, "\u2192", x, y + 5, GOLD) + 6;
            x = side(f, c.after(), x, y + 5, c.bad() ? BAD : GOOD) + 16;
        }
    }

    private double wide(Change c) { return font.width(text(c.what())) + 8 + wide(c.before()) + 6 + font.width("\u2192") + 6 + wide(c.after()) + 16; }

    private double wide(Side s) { return font.width(text(s.text())) + (s.band() < 0 ? 0 : 12); }

    private double word(Fine f, String text, double x, double y, int colour) {
        f.say(Component.literal(text), x, y, colour, 0);
        return x + font.width(text);
    }

    private double side(Fine f, Side s, double x, double y, int colour) {
        if (s.band() < 0) return word(f, text(s.text()), x, y, colour);
        f.icon(FACES[s.band()], x, y - 1);
        return word(f, text(s.text()), x + 12, y, Reputation.Band.values()[s.band()].colour);
    }
}

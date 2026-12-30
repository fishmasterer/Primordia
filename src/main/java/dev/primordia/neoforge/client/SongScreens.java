package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.phone.Finger;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.SongPayloads;
import dev.primordia.neoforge.network.SongPayloads.Act;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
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
 * The song match's screens (approved by Sky, 30 Dec 2026), each the Totem with both players before it: what to play with whom
 * ({@link Choose}), what both put in ({@link Agree}) and how it ended ({@link Results}).
 */
final class SongScreens {
    private SongScreens() {}

    private static String tr(String key, Object... args) { return SongClient.tr(key, args); }

    /** The two by the Totem. */
    abstract static class By extends PlaceScreen {
        final BlockPos at;
        /** The way from the Totem to the viewer, chosen once: the one with the clearest view. */
        @Nullable private double[] way;

        By(Component title, BlockPos at) {
            super(title);
            this.at = at;
        }

        /** The other player, or null for nobody yet. */
        @Nullable abstract UUID other();

        @Override
        int tiles() { return 0; }

        @Override
        List<String> ids() { return List.of(); }

        @Override
        String chosen() { return ""; }

        @Override
        void press(String id) {}

        @Override
        void step(int by) {}

        @Override
        BlockPos place() { return at; }

        @Override
        Set<UUID> people() { return Set.of(); }

        private Vec3 spot(double[] d, double out, double side) {
            return CampView.floor(new double[]{at.getX() + 0.5 + d[0] * out - d[1] * side, at.getY(), at.getZ() + 0.5 + d[1] * out + d[0] * side});
        }

        private CampShots.Shot shot(double[] d) {
            double x = at.getX() + 0.5, z = at.getZ() + 0.5;
            return new CampShots.Shot(new double[]{x + d[0] * 13, at.getY() + 3.4, z + d[1] * 13}, new double[]{x + d[0] * 3.5, at.getY() + 1.2, z + d[1] * 3.5}, 44);
        }

        @Override
        void gather() {
            if (way == null) {
                double best = -9;
                Vec3 from = minecraft.player.position().subtract(at.getCenter());
                double yaw = Math.atan2(from.z, from.x);
                for (int i = 0; i < 8; i++) {
                    double a = yaw + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 4;
                    double[] d = {Math.cos(a), Math.sin(a)};
                    double sees = CampView.shows(shot(d), List.of(spot(d, 4, -2.3).add(0, 1, 0), spot(d, 4, 2.3).add(0, 1, 0), at.getCenter().add(0, 1.5, 0))) - 0.04 * i;
                    if (sees > best) {
                        best = sees;
                        way = d;
                    }
                }
            }
            CampShots.Shot s = CampView.fit(shot(way));
            CampView.to(s);
            List<CampView.Stands> cast = new ArrayList<>();
            List<Standing> now = new ArrayList<>();
            Set<Integer> out = new HashSet<>();
            // The one on the left of the picture is the player, as their side of the screen is.
            here(cast, now, out, "you", minecraft.player, spot(way, 4, 2.3), s.eye());
            Player o = other() == null ? null : minecraft.level.getPlayerByUUID(other());
            if (o != null) here(cast, now, out, "them", o, spot(way, 4, -2.3), s.eye());
            cast(cast, now, out, s.eye());
        }

        private void here(List<CampView.Stands> cast, List<Standing> now, Set<Integer> out, String who, Player p, Vec3 feet, double[] eye) {
            Genome design = ClientForms.get(p).map(f -> f.genome).orElse(null);
            CreatureEntity c = made("song:" + who, design);
            if (c == null) return;
            stand(cast, now, who, c, feet, eye, (float) Math.min(1.2, 2.2 / Math.max(0.6, size(c))));
            out.add(p.getId());
        }

        @Override
        double shadeY() { return h - 96; }

        void head(Fine f, Component title, String under) {
            f.say(title, EDGE, 9, WHITE, 0);
            line(f, under, EDGE, 23, w - 2 * EDGE, SOFT);
        }

        /** A side's plate: its name in its colour over a thin line. */
        void plate(Fine f, double x, double y, double wide, double high, String name, int colour) {
            f.box(x, y, wide, high, 0xAA160F0B);
            f.box(x, y, wide, 1, colour);
            f.say(Component.literal(Tidepool.fit(font, name, (int) wide / 2 + 4)), x + 5, y + 5, colour, 0);
        }

        /** What the mouse is on, whose own words show over everything. */
        @Nullable private ItemStack told;

        /** One thing in its slot, and whether the mouse is on it. */
        void slot(Fine f, double x, double y, ItemStack s, int n, String id) {
            boolean hot = !s.isEmpty() && (id.isEmpty() ? mx >= x && mx < x + 18 && my >= y && my < y + 18 : spot(x, y, 18, 18, id));
            f.box(x, y, 18, 18, hot ? 0xFFF0C766 : 0xFF6B5A48);
            f.box(x + 1, y + 1, 16, 16, 0xFF241A13);
            if (s.isEmpty()) return;
            item(f, s, x - 1.5, y - 1.5);
            f.g.pose().pushPose();
            f.g.pose().translate(x + 1, y + 1, 0);
            f.g.renderItemDecorations(font, s, 0, 0, n > 1 ? String.valueOf(n) : "");
            f.g.pose().popPose();
            if (n <= 0) {
                f.g.pose().pushPose();
                f.g.pose().translate(0, 0, 250);
                f.box(x + 1, y + 1, 16, 16, 0xB0160F0B);
                f.g.pose().popPose();
            }
            if (hot) told = s;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
            told = null;
            super.render(g, mouseX, mouseY, pt);
            if (told != null) g.renderTooltip(font, told, mouseX, mouseY);
        }
    }

    /** Which of those who are near, and a song or a bout. */
    static final class Choose extends By {
        private final SongPayloads.Ask is;
        private int who;

        Choose(SongPayloads.Ask is) {
            super(Component.translatable("primordia.ui.song.choose"), is.at());
            this.is = is;
        }

        private SongPayloads.Near near() { return is.near().get(who); }

        @Override
        UUID other() { return near().id(); }

        @Override
        void buttons() {
            double x = EDGE;
            if (is.near().size() > 1) for (int i = 0; i < is.near().size() && x < w - 60; i++) {
                int n = i;
                x += addRenderableWidget(FinePress.word(is.near().get(i).name(), () -> { who = n; rebuildWidgets(); }).on(() -> who == n)).at(x, h - 88).wide() + 13;
            }
            FinePress song = FinePress.gold(tr("match"), () -> { PacketDistributor.sendToServer(new SongPayloads.Invite(near().id())); onClose(); });
            song.active = near().song();
            FinePress bout = FinePress.plaque(tr("bout"), () -> { minecraft.player.connection.sendCommand("tribe challenge " + near().tribe()); onClose(); });
            bout.active = !near().tribe().isEmpty();
            double mid = w / 2, half = half();
            addRenderableWidget(song).at(mid - half / 2 - 2 - song.wide() / 2.0, h - 32);
            addRenderableWidget(bout).at(mid + half / 2 + 2 - bout.wide() / 2.0, h - 32);
            FinePress leave = addRenderableWidget(FinePress.word(tr("leave"), this::onClose));
            leave.at(w - EDGE - leave.wide(), h - 12);
            if (is.practice()) addRenderableWidget(FinePress.word(tr("practise"), () -> { PacketDistributor.sendToServer(new SongPayloads.Practise()); onClose(); })).at(EDGE, h - 12);
        }

        @Override
        double half() { return Math.min(164, w / 2 - EDGE - 2); }

        @Override
        void draw(Fine f, float pt, @Nullable String hot) {
            head(f, Tidepool.title(Tidepool.fitTitle(font, tr("challenge", near().name()), (int) w - 2 * EDGE)), tr("friendly"));
            double half = half();
            for (int i = 0; i < 2; i++) {
                double x = w / 2 + (i == 0 ? -half - 2 : 2);
                f.box(x, h - 72, half, 34, 0xAA160F0B);
                var lines = font.getSplitter().splitLines(tr(i == 0 ? "match.how" : "bout.how"), (int) half - 8, net.minecraft.network.chat.Style.EMPTY);
                for (int k = 0; k < Math.min(3, lines.size()); k++) f.say(Component.literal(lines.get(k).getString().strip()), x + 4, h - 69 + k * 10, k == 0 ? WHITE : SOFT, 0);
            }
        }
    }

    /** What both put in, until both accept the same. */
    static final class Agree extends By implements Slides {
        private static final int WIDE = 106, HIGH = 86, SLOTS = 5;
        private static final String PACK = "pack:", MINE = "mine:";

        Agree() { super(Component.translatable("primordia.ui.song.match"), SongClient.table.at()); }

        private static SongPayloads.Table is() { return SongClient.table; }

        void told() { rebuildWidgets(); }

        private static void act(int what, int a, int b) { PacketDistributor.sendToServer(new Act(what, a, b)); }

        @Override
        UUID other() { return is() == null ? null : is().other(); }

        private double plateY() { return h < 300 ? 38 : h * 0.27; }

        private double leftX() { return h < 300 ? EDGE : Math.max(EDGE, w * 0.14); }

        private double packX() { return w / 2 - 9 * 19 / 2.0; }

        private double packY() { return h - 78; }

        @Override
        void buttons() {
            if (is() == null) return;
            double x = leftX(), y = plateY();
            int dna = is().you().dna();
            FinePress less = FinePress.word("-", () -> act(Act.DNA, dna - by(), 0)), more = FinePress.word("+", () -> act(Act.DNA, dna + by(), 0));
            less.active = dna > 0;
            more.active = is().mayStake() && dna < ClientState.dna();
            addRenderableWidget(less).at(x + WIDE - 28, y + 20);
            addRenderableWidget(more).at(x + WIDE - 13, y + 20);
            addRenderableWidget(FinePress.word(tr("change"), () -> act(Act.TUNE, is().tune() + 1, 0))).at(EDGE, h - 40);
            addRenderableWidget(FinePress.word(tr(SongClient.timed() ? "timing.redo" : "timing.set"), SongClient::test)).at(EDGE, h - 14);
            FinePress yes = !SongClient.timed() ? FinePress.gold(tr("timing.first"), SongClient::test)
                    : FinePress.gold(tr(is().you().yes() ? "take_back" : "accept"), () -> act(Act.YES, is().revision(), 0));
            yes.active = is().joined() || !SongClient.timed();
            addRenderableWidget(yes).at(w - EDGE - yes.wide(), h - 36);
            FinePress leave = addRenderableWidget(FinePress.word(tr("leave"), this::onClose));
            leave.at(w - EDGE - leave.wide(), h - 14);
        }

        /** DNA goes by tens, and by hundreds with Shift or a held finger. */
        private int by() { return hasShiftDown() || Touch.shift() ? 100 : 10; }

        /** How many of a pack slot are not on the table yet. */
        private int left(int slot) {
            var inv = minecraft.player.getInventory();
            ItemStack s = inv.getItem(slot);
            int on = is().you().items().stream().filter(x -> ItemStack.isSameItemSameComponents(x, s)).mapToInt(ItemStack::getCount).sum();
            for (int i = 0; i <= slot; i++) {
                ItemStack q = inv.getItem(i);
                if (!ItemStack.isSameItemSameComponents(q, s)) continue;
                int n = Math.min(on, q.getCount());
                if (i == slot) return q.getCount() - n;
                on -= n;
            }
            return 0;
        }

        private boolean one;

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            one = button == 1 || hasShiftDown() || Touch.shift();
            return super.mouseClicked(x, y, button == 1 ? 0 : button);
        }

        @Override
        public Finger.Slide slide(double x, double y, double dx, double dy) { return Finger.Slide.WHEEL; }

        /** A held finger is one of a stack, and DNA by the hundred. */
        @Override
        public boolean holdIsShift() { return true; }

        @Override
        void press(String id) {
            if (is() == null) return;
            Tidepool.click();
            if (id.startsWith(PACK)) {
                int slot = Integer.parseInt(id.substring(PACK.length())), n = left(slot);
                if (n > 0 && is().mayStake()) act(Act.PUT, slot, one ? 1 : n);
            } else if (id.startsWith(MINE)) act(Act.BACK, Integer.parseInt(id.substring(MINE.length())), one ? 1 : 99);
        }

        /** Closing it is leaving: nothing has left the pack yet. */
        @Override
        public void onClose() {
            act(Act.LEAVE, 0, 0);
            SongClient.table = null;
            super.onClose();
        }

        @Override
        void draw(Fine f, float pt, @Nullable String hot) {
            var t = is();
            if (t == null) return;
            head(f, Tidepool.title(Tidepool.fitTitle(font, tr("with", t.them().name()), (int) w - 2 * EDGE)), tr(t.mayStake() ? "rules" : "owed"));
            side(f, leftX(), t.you(), tr("you"), SongClient.YOU, true);
            side(f, w - leftX() - WIDE, t.them(), t.them().name(), SongClient.THEM, false);
            f.say(Component.literal(tr(Touch.on() ? "tap" : "click")), packX(), packY() - 11, SOFT, 0);
            for (int i = 0; i < SongMatchRules.PACK_SLOTS; i++) {
                ItemStack s = minecraft.player.getInventory().getItem(i);
                // As the pack itself lies: the hotbar last.
                int row = i < 9 ? 3 : i / 9 - 1;
                slot(f, packX() + i % 9 * 19, packY() + row * 19, s, s.isEmpty() ? 0 : left(i), PACK + i);
            }
            double room = packX() - EDGE - 6;
            line(f, tr("song"), EDGE, h - 64, room, SOFT);
            line(f, SongClient.tune(t.tune()), EDGE, h - 53, room, WHITE);
            line(f, tr(!SongClient.timed() ? "timing.none" : PhoneBridge.connected() ? "timing.phone" : "timing.done"), EDGE, h - 27, room, SongClient.timed() ? GOOD : BAD);
            f.say(Component.literal(Tidepool.fit(font, tr("changes.1"), (int) room)), w - EDGE, h - 64, SOFT, 1);
            f.say(Component.literal(Tidepool.fit(font, tr("changes.2"), (int) room)), w - EDGE, h - 53, SOFT, 1);
        }

        private void side(Fine f, double x, SongPayloads.Side s, String name, int colour, boolean mine) {
            double y = plateY();
            plate(f, x, y, WIDE, HIGH, name, colour);
            f.say(Component.literal(tr(!is().joined() && !mine ? "asked" : s.yes() ? "accepted" : "choosing")), x + WIDE - 5, y + 5, s.yes() ? GOOD : SOFT, 1);
            f.icon("dna", x + 5, y + 20);
            f.say(Component.literal(Tidepool.tr("song.dna", Tidepool.number(s.dna()))), x + 17, y + 20, WHITE, 0);
            for (int i = 0; i < SongMatchRules.MOST_STACKS; i++) {
                ItemStack it = i < s.items().size() ? s.items().get(i) : ItemStack.EMPTY;
                slot(f, x + 6 + i % SLOTS * 19, y + 38 + i / SLOTS * 20, it, it.getCount(), mine && !it.isEmpty() ? MINE + i : "");
            }
        }

        @Override
        public void busy(Places to) { to.fine(packX(), packY(), 9 * 19, 4 * 19); super.busy(to); }
    }

    /** Who won, how both played, and what is the player's now. */
    static final class Results extends By {
        private static final int WIDE = 106, HIGH = 98;
        private final SongPayloads.Over is;

        Results(SongPayloads.Over is) {
            super(Component.translatable("primordia.ui.song.over"), is.at());
            this.is = is;
        }

        @Override
        UUID other() { return is.other(); }

        @Override
        void buttons() {
            FinePress again = FinePress.gold(tr("again"), () -> { onClose(); PacketDistributor.sendToServer(new SongPayloads.Invite(is.other())); });
            addRenderableWidget(again).at(w / 2 - again.wide() / 2.0, h - 20);
            FinePress leave = addRenderableWidget(FinePress.word(tr("leave"), this::onClose));
            leave.at(w / 2 - again.wide() / 2.0 - 16 - leave.wide(), h - 17);
        }

        @Override
        void draw(Fine f, float pt, @Nullable String hot) {
            String how = is.outcome() > 0 ? "won" : is.outcome() < 0 ? "lost" : "tie";
            f.say(Tidepool.title(Tidepool.fitTitle(font, tr(how, is.name()), (int) w - 2 * EDGE)), w / 2, 9, is.outcome() >= 0 ? GOLD : WHITE, 0.5);
            f.say(Component.literal(Tidepool.fit(font, tr(is.staked() ? how + ".staked" : "for_fun", is.name()), (int) w - 2 * EDGE)), w / 2, 23, SOFT, 0.5);
            double x = h < 300 ? EDGE : Math.max(EDGE, w * 0.14);
            side(f, x, tr("you"), SongClient.YOU, is.you());
            side(f, w - x - WIDE, is.name(), SongClient.THEM, is.them());
            if (is.dna() <= 0 && is.items().isEmpty()) return;
            f.say(Component.literal(tr(is.outcome() > 0 ? "yours" : "back")), w / 2, h - 64, SOFT, 0.5);
            // Up to twenty stacks: in one row, closer together when they are many.
            int n = is.items().size();
            String dna = is.dna() > 0 ? Tidepool.tr("song.dna", Tidepool.number(is.dna())) : "";
            double wide = dna.isEmpty() ? 0 : font.width(dna) + 22, step = n == 0 ? 0 : Math.min(20, (w - 2 * EDGE - wide) / n), at = w / 2 - (wide + n * step) / 2;
            if (!dna.isEmpty()) {
                f.icon("dna", at, h - 46);
                f.say(Component.literal(dna), at + 12, h - 46, WHITE, 0);
            }
            for (int i = 0; i < n; i++) slot(f, at + wide + i * step, h - 51, is.items().get(i), is.items().get(i).getCount(), "");
        }

        private void side(Fine f, double x, String name, int colour, Score s) {
            double y = h < 300 ? 42 : h * 0.27;
            plate(f, x, y, WIDE, HIGH, name, colour);
            f.say(Tidepool.title(Tidepool.number(s.total())), x + 5, y + 18, WHITE, 0);
            f.g.pose().pushPose();
            f.g.pose().translate(x + WIDE - 20, y + 7, 0);
            f.g.pose().scale(2, 2, 1);
            f.g.drawString(font, Tidepool.title(String.valueOf(s.grade())), 0, 0, s.grade() == 'S' || s.grade() == 'A' ? GOLD : SOFT, true);
            f.g.pose().popPose();
            row(f, x, y + 36, "perfect", s.perfect(), 0xFFFFF0A0);
            row(f, x, y + 47, "good", s.good(), GOLD);
            row(f, x, y + 58, "miss", s.missed(), BAD);
            row(f, x, y + 69, "run", s.best(), SOFT);
            if (s.fullCombo()) f.say(Component.literal(tr("full", Tidepool.number(SongMatchRules.FULL_COMBO))), x + 5, y + 84, GOLD, 0);
            else if (s.strays() > 0) row(f, x, y + 84, "strays", s.strays(), SOFT);
        }

        private void row(Fine f, double x, double y, String what, int n, int colour) {
            f.say(Component.literal(tr(what)), x + 5, y, colour, 0);
            f.say(Component.literal(String.valueOf(n)), x + WIDE - 5, y, WHITE, 1);
        }
    }
}

package dev.primordia.neoforge.client;

import dev.primordia.core.debug.TestGuides;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.List;

/**
 * The op debug overlay ({@code /primordia debug}): plain lines from the server, drawn top right over a dark panel.
 * Lines starting with "#" are headings. A first line "@guide" with a test's id is drawn as a card instead: the step to do now
 * and what should happen ({@link TestMarks} knows which step that is). Hidden while F3 or the Test menu is open.
 */
public final class DebugOverlay {
    private DebugOverlay() {}

    private static volatile List<String> lines = List.of();

    public static void set(List<String> next) {
        lines = List.copyOf(next);
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        /** Nothing of the game's own shows through the Test menu: its words would run into the menu's. */
        @SubscribeEvent
        public static void behindTheMenu(RenderGuiEvent.Pre e) {
            if (Minecraft.getInstance().screen instanceof TestMenuScreen) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void render(RenderGuiEvent.Post e) {
            List<String> now = lines;
            Minecraft mc = Minecraft.getInstance();
            if (now.isEmpty() || mc.player == null || mc.getDebugOverlay().showDebugScreen() || mc.options.hideGui || mc.screen instanceof TestMenuScreen) return;
            int top = 0;
            if (now.get(0).startsWith(GUIDE)) {
                top = TestGuides.byId(now.get(0).substring(GUIDE.length())).map(g -> card(e.getGuiGraphics(), g)).orElse(0);
                now = now.subList(1, now.size());
            }
            if (!now.isEmpty()) draw(e.getGuiGraphics(), mc.font, now, top);
        }
    }

    private static final String GUIDE = "@guide ";
    private static final int CARD = 150;

    /** Where the potion effects at the top right end: helpful ones in a row, harmful ones in one below. */
    private static int icons() {
        var shown = Minecraft.getInstance().player.getActiveEffects().stream().filter(net.minecraft.world.effect.MobEffectInstance::showIcon).toList();
        return shown.isEmpty() ? 0 : shown.stream().allMatch(e -> e.getEffect().value().isBeneficial()) ? 28 : 54;
    }

    /** The step to do now of the test that is tried, top right, under the goals and any message that slides in there. How far down it reaches. */
    private static int card(GuiGraphics g, TestGuides.Guide q) {
        Font font = Tidepool.font();
        int now = TestMarks.now(q), all = q.steps().size(), w = CARD - 12;
        boolean done = now == all;
        long broken = java.util.stream.IntStream.range(0, all).filter(i -> TestMarks.broken(q, i)).count();
        List<String> action = TestMenuScreen.lines(font, done ? broken == 0 ? "All of it works." : broken + " of " + all + " steps broken." : q.steps().get(now).action(), w);
        List<String> expect = done ? List.of() : TestMenuScreen.lines(font, q.steps().get(now).expect(), w);
        String count = done ? "done" : now + 1 + " of " + all, key = PlayerFormClient.TEST_MENU.getTranslatedKeyMessage().getString();
        int x = g.guiWidth() - CARD - 8, y = Math.max(Math.max(6 + 32 * Minecraft.getInstance().getToasts().occupiedSlots.length(), dev.primordia.neoforge.client.ui.Toasts.sideBottom()), Math.max(icons(), Hud.popUpTop())), h = (action.size() + expect.size()) * 10 + 31;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x, y, x + CARD, y + h, 0x9E100A07);
        g.fill(x, y, x + 1, y + h, TestMenuScreen.GOLD);
        int bottom = y + h;
        y += 4;
        TestMenuScreen.say(g, font, Tidepool.fit(font, q.title(), w - font.width(count) - 6), x + 7, y, TestMenuScreen.GOLD);
        TestMenuScreen.say(g, font, count, x + CARD - 6 - font.width(count), y, TestMenuScreen.SOFT);
        y += 13;
        for (String l : action) {
            TestMenuScreen.say(g, font, l, x + 7, y, TestMenuScreen.WHITE);
            y += 10;
        }
        y++;
        for (String l : expect) {
            TestMenuScreen.say(g, font, l, x + 7, y, TestMenuScreen.EXPECT);
            y += 10;
        }
        TestMenuScreen.say(g, font, Tidepool.fit(font, key + (done ? broken == 0 ? ": pick the next test" : ": write a bug report" : ": works, broken, more"), w), x + 7, y + 1, 0xFFB7A888);
        g.pose().popPose();
        return bottom;
    }

    static void draw(GuiGraphics g, Font font, List<String> now, int top) {
        int width = 0;
        for (String l : now) width = Math.max(width, font.width(text(l)));
        // One step smaller than the game's own size where that still reads well, so it covers less of the play.
        double gui = Minecraft.getInstance().getWindow().getGuiScale();
        float scale = gui >= 3 ? (float) ((gui - 1) / gui) : 1;
        int right = (int) (g.guiWidth() / scale), x = right - width - 6, y = (int) (top / scale) + 4, h = now.size() * 10 + 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.pose().scale(scale, scale, 1);
        g.fill(x - 4, y - 2, right - 2, y + h, 0xB0000000);
        for (String l : now) {
            boolean head = l.startsWith("#");
            g.drawString(font, text(l), x, y, head ? 0xFFFFD24A : 0xFFE0E0E0, false);
            y += 10;
        }
        g.pose().popPose();
    }

    private static String text(String l) {
        return l.startsWith("#") ? l.substring(1).trim() : l;
    }
}

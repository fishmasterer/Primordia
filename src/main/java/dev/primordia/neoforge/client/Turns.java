package dev.primordia.neoforge.client;

import dev.primordia.core.moment.Turn;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.FoundingCard;
import dev.primordia.neoforge.client.moment.MomentCard;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Whose turn it is on the screen ({@link Turn}), and the talks that somebody else begins: those wait until the player has closed what they
 * have open, with a line that says who waits.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Turns {
    private Turns() {}

    /** Below this many GUI pixels across, a card in the middle leaves no room at the sides for the pack and the goals. */
    static final int NARROW = 640;

    private static Set<Turn> wanting() {
        Minecraft mc = Minecraft.getInstance();
        Set<Turn> out = EnumSet.noneOf(Turn.class);
        if (MomentPlayer.holding()) out.add(Turn.SCENE);
        if (Hud.covered(mc)) out.add(Turn.SCREEN);
        if (RhythmClient.active()) out.add(Turn.SONG);
        if (ClientState.hud.impressId() >= 0 || Befriending.shows()) out.add(Turn.BEFRIENDING);
        if (mc.gui.titleTime > 0) out.add(Turn.TITLE);
        if (RecapCard.showing()) out.add(Turn.RECAP);
        if (MomentCard.up()) out.add(Turn.MOMENT);
        if (FoundingCard.wants()) out.add(Turn.FOUNDING);
        if (ShipPowerClient.showsKeys()) out.add(Turn.SHIP_KEYS);
        if (fights(mc)) out.add(Turn.FIGHT);
        if (!ShipClient.callers().isEmpty()) out.add(Turn.CALL);
        return out;
    }

    /** Whether nothing goes before it now. */
    public static boolean may(Turn t) { return t.may(wanting()); }

    public static boolean has(Turn t) { return t.has(wanting()); }

    /** A siege, a raid, a lord's camp and an apex all have a red bar. */
    private static boolean fights(Minecraft mc) {
        for (var b : mc.gui.getBossOverlay().events.values()) if (b.getColor() == net.minecraft.world.BossEvent.BossBarColor.RED) return true;
        return false;
    }

    /** Whether the goals of the space stage step aside: they have nothing to do with a scene or a fight on the ground. */
    static boolean spaceGoalsWait() {
        var player = Minecraft.getInstance().player;
        if (player == null || !dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.form.Forms.get(player).stage())) return false;
        var now = wanting();
        return now.contains(Turn.SCENE) || now.contains(Turn.FIGHT);
    }

    /** Whether there is a card or a line of keys to read now: news and new friends wait. */
    public static boolean reading() { return Turn.reading(wanting()); }

    /** Whether a card in the middle needs the sides too. */
    static boolean wholeWidth(int w) { return w < NARROW && (has(Turn.FOUNDING) || has(Turn.MOMENT)); }

    // ---- who waits to talk -------------------------------------------------------------------------------------

    /** How long after a press in a talk or on the map what comes back is the answer to it, how long somebody waits, and how long the line stays. */
    private static final long ANSWER_MS = 3000, WAITS_MS = 300_000, LINE_MS = 6000;

    private record Waiting(Runnable open, String line, long since) {}

    private static final Map<String, Waiting> waiting = new LinkedHashMap<>();
    private static long pressedAt = -ANSWER_MS;

    /** Opens a talk now if the player is free or has just asked for it, and else once they are. {@code key}: a later one of the same takes its place. {@code goesOn}: it is the talk on the screen. */
    static void talk(String key, String line, boolean goesOn, Runnable open) {
        Minecraft mc = Minecraft.getInstance();
        boolean answer = goesOn || asks(mc.screen) && Util.getMillis() - pressedAt < ANSWER_MS;
        if (!MomentPlayer.holding() && (mc.screen == null || answer)) {
            waiting.remove(key);
            open.run();
            return;
        }
        if (waiting.put(key, new Waiting(open, line, Util.getMillis())) == null && mc.player != null)
            mc.player.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.INSTINCT_CHIME.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1);
    }

    /** The screens that ask the server for a talk. */
    private static boolean asks(Screen s) {
        return s instanceof CityTalkScreen || s instanceof CityOfferScreen || s instanceof BargainScreen || s instanceof CityTakenScreen || s instanceof AtlasScreen
                || s instanceof TownsScreen || s instanceof PartyScreen || s instanceof TownHallScreen;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (waiting.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            waiting.clear();
            return;
        }
        waiting.values().removeIf(w -> Util.getMillis() - w.since > WAITS_MS);
        if (waiting.isEmpty() || mc.screen != null || MomentPlayer.holding()) return;
        var first = waiting.entrySet().iterator();
        Waiting w = first.next().getValue();
        first.remove();
        w.open.run();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void pressed(ScreenEvent.MouseButtonPressed.Pre e) { pressedAt = Util.getMillis(); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void pressed(ScreenEvent.KeyPressed.Pre e) { pressedAt = Util.getMillis(); }

    /** For a few seconds, over the open screen: who waits. */
    @SubscribeEvent
    public static void line(ScreenEvent.Render.Post e) {
        long now = Util.getMillis();
        for (Waiting w : waiting.values()) {
            if (now - w.since > LINE_MS) continue;
            GuiGraphics g = e.getGuiGraphics();
            var font = Tidepool.font();
            String says = Tidepool.fit(font, w.line, g.guiWidth() - 24);
            int wide = font.width(says) + 12, x = (g.guiWidth() - wide) / 2, y = Math.max(2, dev.primordia.neoforge.client.ui.Toasts.dangerBottom() + 2);
            g.pose().pushPose();
            g.pose().translate(0, 0, 610);
            Tidepool.hudPanel(g, x, y, wide, 16);
            g.drawString(font, says, x + 6, y + 4, Tidepool.GILT, true);
            g.pose().popPose();
            return;
        }
    }
}

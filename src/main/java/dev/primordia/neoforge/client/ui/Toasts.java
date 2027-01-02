package dev.primordia.neoforge.client.ui;

import dev.primordia.core.text.Narration;
import dev.primordia.core.text.Notice;
import dev.primordia.core.text.PopUps;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.Befriending;
import dev.primordia.neoforge.client.ClientNews;
import dev.primordia.neoforge.client.ClientState;
import dev.primordia.neoforge.client.Hud;
import dev.primordia.neoforge.client.RhythmClient;
import dev.primordia.neoforge.client.TidePoolHud;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.network.NotifyToastPayload;
import net.minecraft.Util;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;

/**
 * Primordia's pop-ups ({@code util.Notify.Toast}), each a {@link PopUp}. News and finds stand down the right edge under the goals, at
 * most three at once, and the rest are counted and wait in the Journal; danger comes in at the top, over any battle or befriending; a
 * new level stands over the DNA strand. One of a group that still shows is replaced in place, with a count. What is covered (an
 * open screen, a battle, a staged scene) doesn't run out meanwhile. Minecraft's own recipe pop-ups stand here too, and its advancements
 * as entries in the Journal's hand ({@link PopUp#ENTRY}).
 */
public final class Toasts {
    private Toasts() {}

    private static final PopUps<NotifyToastPayload> UPS = new PopUps<>();
    /** Drawn once with what they say now, and laid out again when that changes. */
    private static final java.util.Map<PopUps.Item<NotifyToastPayload>, Laid> LAID = new java.util.WeakHashMap<>();

    private record Laid(NotifyToastPayload msg, int count, int room, boolean small, PopUp up) {}

    /** New ones are read aloud when the narrator is on; what merges into one that shows is not, to keep it quiet. */
    private static final Narration narration = new Narration();
    private static final int GAP = 2;
    private static long last;
    /** How far down the screen the ones on the side may reach together. One that has no room waits until another has gone. */
    private static final double SIDE = 0.6;
    private static int dangerBottom, dangerLeft, sideBottom, sideLeft;
    /** Where the danger at the top ends on the right, in {@link Fine} pixels. */
    private static double dangerRight;
    /** Where each on the side is now, on its way to where it belongs. */
    private static final java.util.Map<PopUps.Item<NotifyToastPayload>, double[]> PLACE = new java.util.WeakHashMap<>();

    public static void handle(NotifyToastPayload msg) {
        ClientNews.add(msg.title(), msg.detail(), msg.alert());
        show(msg);
    }

    /** One the client makes itself. It isn't news for the Journal. */
    public static void say(String group, Component title, Component detail, ItemStack icon) {
        show(new NotifyToastPayload(group, title, detail, icon, false, NotifyToastPayload.Scene.NONE));
    }

    private static void show(NotifyToastPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        Notice.Rank rank = Notice.rank(msg.group(), msg.alert());
        boolean words = rank == Notice.Rank.NEWS || msg.group().equals("alert"); // each message of these is its own
        String key = words ? msg.group() + "\n" + msg.detail().getString() : msg.group();
        boolean fresh = UPS.add(key, rank, msg, Notice.showMs(msg.title().getString().length() + msg.detail().getString().length(), rank));
        if (!fresh) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(rank == Notice.Rank.DANGER ? SoundEvents.ROOTED_DIRT_PLACE : SoundEvents.GRASS_PLACE, rank == Notice.Rank.DANGER ? 0.7f : 1.1f, 0.3f));
        String said = msg.title().getString() + ". " + msg.detail().getString();
        if (mc.getNarrator().isActive() && narration.shouldSay(said, Util.getMillis())) mc.getNarrator().sayNow(Component.literal(said));
    }

    public static void clear() {
        UPS.clear();
        LAID.clear();
        PLACE.clear();
        dangerBottom = sideBottom = 0;
    }

    /** How far down a danger at the top reaches in GUI pixels, 0 while there is none. */
    public static int dangerBottom() { return dangerBottom; }

    /** Where the words of that danger begin. */
    public static int dangerLeft() { return dangerLeft; }

    /** How far down the ones on the right reach in GUI pixels, 0 while there are none. */
    public static int sideBottom() { return sideBottom; }

    /** Where the words of the widest of them begin. */
    public static int sideLeft() { return sideLeft; }

    /** Whether a new level stands over the hotbar now. */
    public static boolean levelShows() { return UPS.level() != null && !held(Minecraft.getInstance()); }

    /** What has the screen to itself: everything but danger waits. */
    private static boolean held(Minecraft mc) {
        return mc.level == null || Hud.covered(mc) || FieldLevel.is(mc.level.dimension()) || ClientState.hud.impressId() >= 0 || Befriending.shows()
                || MomentPlayer.holding() || RhythmClient.active() || dev.primordia.neoforge.client.Turns.reading();
    }

    private static PopUp popUp(PopUps.Item<NotifyToastPayload> i, int room, boolean small) {
        Laid l = LAID.get(i);
        if (l == null || l.msg != i.what || l.count != i.count || l.room != room || l.small != small)
            LAID.put(i, l = new Laid(i.what, i.count, room, small, new PopUp(i.what, i.rank, i.count, room, small)));
        return l.up;
    }

    /** Everything, once a frame. {@code over}: on top of an open screen, where only danger shows. */
    private static void draw(GuiGraphics g, Minecraft mc, boolean over) {
        long now = Util.getMillis(), gone = Math.clamp(now - last, 0, 100);
        last = now;
        boolean held = over || held(mc), scene = MomentPlayer.holding();
        UPS.pass(gone, held, scene);
        dangerBottom = sideBottom = 0;
        g.pose().pushPose();
        g.pose().translate(0, 0, over ? 600 : 250);
        try (Fine f = Fine.open(g)) {
            var danger = UPS.danger();
            if (danger != null && !scene) {
                double from = over ? 0 : Hud.packRight(f); // beside your companions where the screen is too narrow for its middle
                PopUp l = popUp(danger, (int) Math.min(220, f.w - Math.max(60, from + 40)), over);
                double y = Math.max(2, Hud.bossBottom() / f.unit + 2);
                double left = Math.max((f.w - l.wide()) / 2, from + 8);
                l.draw(f, danger, left, y);
                if (danger.stays()) {
                    dangerBottom = (int) Math.ceil((y + l.high()) * f.unit);
                    dangerLeft = (int) (left * f.unit);
                    dangerRight = left + l.wide();
                }
            }
            if (!held) {
                level(f, mc);
                side(f, g, gone);
            }
        }
        g.pose().popPose();
    }

    private static void level(Fine f, Minecraft mc) {
        var level = UPS.level();
        if (level == null) return;
        PopUp l = popUp(level, (int) Math.min(200, f.w - 60), false);
        double bottom = f.h - (Math.max(mc.gui.leftHeight, mc.gui.rightHeight) + 1) / f.unit; // over the hearts and whatever is above them
        l.draw(f, level, bottom - l.high() - 4);
    }

    private static void side(Fine f, GuiGraphics g, long gone) {
        int room = (int) Math.clamp(f.w * 0.36, 90, 160);
        double under = dangerRight > f.w - 10 - room ? dangerBottom / f.unit : 0; // under a danger so wide that it reaches these
        double y = dev.primordia.neoforge.client.FriendPopUp.draw(f, g, Math.max(under, Math.max(Hud.popUpTop() / f.unit, TidePoolHud.tilesBottom(f))) + 3, gone), floor = TidePoolHud.choosing() ? TidePoolHud.cardTop(f) - 4 : f.h - 34; // a Spawnling's card of parts keeps its place
        UPS.room((int) Math.max(1, (floor - y) / 34));
        double step = 1 - Math.exp(-gone / 90.0), end = Math.min(f.h * SIDE, Hud.chatRows().top((f.w - room) * f.unit, f.h * f.unit) / f.unit), left = f.w;
        boolean any = false, full = false;
        for (var i : UPS.side()) {
            PopUp l = popUp(i, room, false);
            if (!PLACE.containsKey(i)) { // it isn't on the screen yet
                if (!i.stays()) continue;
                full |= any && y + l.high() > end;
                i.waits = full;
                if (full) continue;
            }
            any |= i.stays();
            left = Math.min(left, f.w - 6 - l.wide());
            double[] at = PLACE.computeIfAbsent(i, k -> new double[1]);
            at[0] = at[0] == 0 ? y : at[0] + (y - at[0]) * step;
            l.draw(f, i, at[0]);
            if (i.stays()) y += l.high() + GAP;
        }
        if (UPS.more() > 0) {
            f.say(Component.literal(Tidepool.tr("hud.more_news", UPS.more())), f.w - 6, y + 2, 0xFFD5DDD3, 1);
            y += 14;
        }
        if (!UPS.side().isEmpty()) sideBottom = (int) Math.ceil(y * f.unit);
        sideLeft = (int) (left * f.unit);
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        /** After the rest of the HUD, so that they know where this frame's goals, pack and compass end. */
        @SubscribeEvent(priority = EventPriority.LOW)
        public static void afterHud(RenderGuiEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null && !mc.options.hideGui && !Hud.covered(mc)) draw(e.getGuiGraphics(), mc, false);
        }

        /** Danger shows over an open screen as well. */
        @SubscribeEvent
        public static void over(ScreenEvent.Render.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null && Hud.covered(mc) && e.getScreen() == mc.screen) draw(e.getGuiGraphics(), mc, true);
        }

        /** Minecraft's own for recipes and advancements become ours. */
        @SubscribeEvent(priority = EventPriority.HIGH)
        public static void vanilla(ToastAddEvent e) {
            if (e.getToast() instanceof RecipeToast t) {
                e.setCanceled(true);
                Minecraft mc = Minecraft.getInstance();
                ItemStack made = t.recipes.isEmpty() || mc.level == null ? ItemStack.EMPTY : t.recipes.getFirst().value().getResultItem(mc.level.registryAccess());
                say("recipes", Component.translatable("primordia.ui.hud.new_recipe"), made.isEmpty() ? Component.empty() : made.getHoverName(), made.isEmpty() ? new ItemStack(Items.CRAFTING_TABLE) : made);
            } else if (e.getToast() instanceof AdvancementToast t) {
                var shown = t.advancement.value().display().orElse(null);
                if (shown == null) return;
                e.setCanceled(true);
                say(PopUp.ENTRY + shown.getType().getSerializedName() + ":" + t.advancement.id(), shown.getTitle(), shown.getDescription(), shown.getIcon());
                if (shown.getType() == AdvancementType.CHALLENGE)
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1, 1));
            }
        }
    }
}

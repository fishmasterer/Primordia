package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The action wheel: the keys a controller has no button left for (journal, stance, play-style ability, heavy move, apex move,
 * team menu, camera) on one held button, drawn as the order wheel is. Point with the stick or mouse and let go; letting
 * go in the middle does nothing. The game doesn't pause. The keyboard keeps a key for each, so this is unbound there.
 */
public class ActionWheelScreen extends Screen implements PadWheel {
    static final int RING = 72, DEAD = 18, DISC = RING + 17;

    enum Action { JOURNAL, STANCE, STYLE, HEAVY, APEX_MOVE, CHANGE_MOVE, MOB_POWER, CHANGE_POWER, EVADE, SHIP_POWER, PARTY, TEAM, ORDERS, CAMERA, MAP, CUT, AUTO, SEAT, INSIDE, DOCK, HAIL, BELT, DARK, SLEEP, COOK, CRAFT }

    private final List<Action> entries = new ArrayList<>();
    private final PadWheel.Aim aim = new PadWheel.Aim();
    private int hovered = -1;
    /** The key that is held for it. */
    private final net.minecraft.client.KeyMapping held;

    public ActionWheelScreen() {
        super(Component.translatable("key.primordia.actions"));
        held = PlayerFormClient.ACTIONS;
        var mc = Minecraft.getInstance();
        // In a ship's seat the wheel has the ship's own keys instead of what a body does on foot.
        boolean aboard = ShipPowerClient.aboard(), formed = ClientForms.self().isPresent() && !aboard;
        entries.add(Action.JOURNAL);
        if (formed || !aboard && mc.player != null && dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) entries.add(Action.STANCE);
        if (formed) entries.add(Action.STYLE);
        if (formed && !ClientState.socialStance && PlayerFormClient.hasHeavy(ClientForms.self().get().genome)) entries.add(Action.HEAVY);
        if (formed && ApexMoveClient.mine.unlocked() && ApexMoveClient.ready() != null) entries.add(Action.APEX_MOVE);
        if (formed && ApexMoveClient.changes()) entries.add(Action.CHANGE_MOVE);
        if (formed && MobPowerClient.ready() != null) entries.add(Action.MOB_POWER);
        if (formed && MobPowerClient.has().size() > 1) entries.add(Action.CHANGE_POWER);
        if (mc.player != null && EvadeClient.usable(mc.player)) entries.add(Action.EVADE);
        if (mc.player != null && mc.player.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity s && s.getControllingPassenger() == mc.player
                && (s.crippled() || !ShipClient.deeds().philosophy().isEmpty())
                || mc.player != null && !mc.player.isPassenger() && GearClient.helper()
                || mc.player != null && mc.player.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.stats().voice() > 0) entries.add(Action.SHIP_POWER);
        if (mc.player != null && dev.primordia.core.stage.Stage.CIVILIZATION.equals(dev.primordia.neoforge.form.Forms.get(mc.player).stage())) entries.add(Action.PARTY);
        entries.add(Action.TEAM);
        if (Touch.on() && !BattleOrdersClient.on() && PlayerFormClient.orders()) entries.add(Action.ORDERS); // a controller has a button for it, a phone hasn't
        entries.add(Action.CAMERA);
        if (DeepClient.atHelm() || BattleOrdersClient.on() && !BattleHud.siege()) entries.add(Action.MAP);
        if (WalkClient.on()) entries.add(Action.DARK);
        if (mc.player != null && mc.player.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v) entries.addAll(comforts(v));
        if (aboard || mc.level != null && dev.primordia.neoforge.voyage.Interiors.is(mc.level)) entries.add(Action.AUTO); // from the rooms too: that is where one is while it flies
        if (!aboard) return;
        if (ShipPowerClient.pilot()) entries.add(Action.CUT);
        else entries.add(Action.SEAT); // the owner has the helm and stays there
        entries.add(Action.INSIDE);
        if (ShipPowerClient.pilot()) entries.add(Action.DOCK);
        if (ShipPowerClient.pilot() && DeepClient.freighterNear()) entries.add(Action.HAIL);
        if (BeltClient.crewing()) entries.add(Action.BELT);
    }

    /** The small wheel of what a rider can do aboard a vehicle, on its own key. */
    private ActionWheelScreen(List<Action> only) {
        super(Component.translatable("key.primordia.ship_power"));
        held = PlayerFormClient.SHIP_POWER;
        entries.addAll(only);
    }

    private static List<Action> comforts(dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        List<Action> out = new ArrayList<>();
        for (var ask : dev.primordia.neoforge.civ.vehicle.Aboard.Ask.values()) if (v.comforts().contains(ask.by)) out.add(Action.valueOf(ask.name()));
        return out;
    }

    /** The power key aboard a vehicle with a bunk or a galley: does the one thing there is to do, or opens the wheel. False with neither. */
    static boolean aboard(dev.primordia.neoforge.civ.vehicle.VehicleEntity v) {
        List<Action> all = comforts(v);
        if (all.isEmpty()) return false;
        if (v.stats().voice() > 0) all.add(0, Action.SHIP_POWER);
        if (all.size() == 1) run(all.get(0));
        else Minecraft.getInstance().setScreen(new ActionWheelScreen(all));
        return true;
    }

    private static void ask(dev.primordia.neoforge.civ.vehicle.Aboard.Ask what) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.civ.vehicle.Aboard.Asked(what.ordinal()));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // No dimming, as on the order wheel.
    }

    @Override
    protected void init() {
        font = Tidepool.font();
    }

    private String label(Action a) {
        var mc = Minecraft.getInstance();
        return switch (a) {
            case STANCE -> mc.player != null && dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)
                    ? Tidepool.tr("actions.call_mate")
                    : Tidepool.tr(ClientState.socialStance ? "actions.stance_combat" : "actions.stance_social");
            case MAP -> Tidepool.tr(BattleOrdersClient.on() ? "actions.battle_map" : "actions.map");
            case AUTO -> Tidepool.tr(DeepClient.auto() ? "actions.auto_off" : "actions.auto_on");
            case MOB_POWER -> MobPowerClient.name(MobPowerClient.ready());
            default -> Tidepool.tr("actions." + a.name().toLowerCase(java.util.Locale.ROOT));
        };
    }

    private static void icon(GuiGraphics g, Action a, int x, int y) {
        switch (a) {
            case JOURNAL -> g.renderItem(new ItemStack(Items.WRITABLE_BOOK), x, y);
            case ORDERS -> g.renderItem(new ItemStack(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get()), x, y);
            case CAMERA -> g.renderItem(new ItemStack(Items.SPYGLASS), x, y);
            case MAP -> g.renderItem(new ItemStack(Items.FILLED_MAP), x, y);
            case CUT -> g.renderItem(new ItemStack(Items.BARRIER), x, y);
            case AUTO -> g.renderItem(new ItemStack(Items.COMPASS), x, y);
            case SEAT -> g.renderItem(new ItemStack(Items.SADDLE), x, y);
            case INSIDE -> g.renderItem(new ItemStack(Items.IRON_DOOR), x, y);
            case DOCK -> g.renderItem(new ItemStack(Items.LEAD), x, y);
            case HAIL -> g.renderItem(new ItemStack(Items.BELL), x, y);
            case DARK -> g.renderItem(new ItemStack(Items.LANTERN), x, y);
            case BELT -> g.renderItem(new ItemStack(Items.IRON_PICKAXE), x, y);
            case STANCE -> Tidepool.glyph(g, ClientState.socialStance ? "stance_combat" : "stance_social", x, y);
            case STYLE -> Tidepool.glyph(g, "ability_style", x, y);
            case HEAVY -> Tidepool.glyph(g, "ability_heavy", x, y);
            case APEX_MOVE -> Tidepool.glyph(g, ApexMoveClient.glyph(ApexMoveClient.ready()), x, y);
            case CHANGE_MOVE -> Tidepool.glyph(g, "trophy_skull", x, y);
            case MOB_POWER, CHANGE_POWER -> Tidepool.glyph(g, MobPowerClient.glyph(MobPowerClient.ready()), x, y);
            case EVADE -> Tidepool.glyph(g, "ability_dash", x, y);
            case SHIP_POWER -> Tidepool.glyph(g, "display_glow", x, y);
            case PARTY -> g.renderItem(new ItemStack(Items.WHITE_BANNER), x, y);
            case SLEEP -> g.renderItem(new ItemStack(Items.RED_BED), x, y);
            case COOK -> g.renderItem(new ItemStack(Items.FURNACE), x, y);
            case CRAFT -> g.renderItem(new ItemStack(Items.CRAFTING_TABLE), x, y);
            case TEAM -> Tidepool.glyph(g, "team", x, y);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        hovered = aim.wedge(mouseX, mouseY, width / 2, height / 2, entries.size(), DEAD);
        ring(g, font, width, height, entries.size(), hovered, i -> label(entries.get(i)), (i, x, y) -> icon(g, entries.get(i), x, y), i -> false, Tidepool.tr("actions.hint"));
    }

    /** Draws the picture of one place on a ring. */
    interface Icon { void at(int i, int x, int y); }

    /** A ring of so many places round the middle of the screen, the one pointed at named in the middle; {@code lit} are those that glow by themselves. */
    static void ring(GuiGraphics g, net.minecraft.client.gui.Font font, int width, int height, int n, int hovered, java.util.function.IntFunction<String> label, Icon icon, java.util.function.IntPredicate lit, String hint) {
        int cx = width / 2, cy = height / 2;
        for (int dy = -DISC; dy <= DISC; dy++) {
            int half = (int) Math.sqrt(DISC * DISC - dy * dy);
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0x58070D10);
        }
        for (int i = 0; i < n; i++) {
            double sin = Math.sin(Math.toRadians(i * 360.0 / n)), cos = Math.cos(Math.toRadians(i * 360.0 / n));
            int x = cx + (int) Math.round(sin * RING), y = cy - (int) Math.round(cos * RING);
            boolean on = i == hovered;
            if (on || lit.test(i)) g.blitSprite(Tidepool.sprite("slot_glow"), x - 17, y - 17, 34, 34);
            Tidepool.medallion(g, x - 12, y - 12, false);
            icon.at(i, x - 8, y - 8);
            Tidepool.medallionRim(g, x - 12, y - 12, false);
            String text = label.apply(i);
            int w = font.width(text);
            int lx = Math.abs(sin) < 0.3 ? x - w / 2 : sin > 0 ? x + 17 : x - 17 - w;
            int ly = Math.abs(sin) < 0.3 ? (cos > 0 ? y - 25 : y + 17) : y - 4;
            lx = Math.max(4, Math.min(width - w - 4, lx));
            g.fill(lx - 3, ly - 2, lx + w + 3, ly + 10, on ? 0xD0070D10 : 0x90070D10);
            if (on) g.renderOutline(lx - 4, ly - 3, w + 8, 14, Tidepool.SAND);
            g.drawString(font, text, lx, ly, on || lit.test(i) ? Tidepool.GILT : Tidepool.TEXT, false);
        }
        if (hovered >= 0 && hovered < n) {
            String name = Tidepool.fit(font, label.apply(hovered), 2 * (RING - 16));
            Tidepool.glowText(g, font, name, cx - font.width(name) / 2, cy - 4, Tidepool.GILT, Tidepool.GILT_SHADOW);
        } else {
            g.fill(cx - 2, cy - 2, cx + 2, cy + 2, Tidepool.MUTED);
        }
        Tidepool.centred(g, font, hint, cx, Math.min(height - 12, cy + DISC + 14), Tidepool.TEXT, true);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (held.matches(keyCode, scanCode)) {
            padConfirm();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = dev.primordia.core.civ.war.WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, entries.size(), DEAD);
        padConfirm();
        return true;
    }

    @Override
    public void padAim(float x, float y) {
        aim.stick(x, y);
    }

    @Override
    public boolean touchPoints() { return hovered >= 0; }

    @Override
    public void padConfirm() {
        Action a = hovered >= 0 && hovered < entries.size() ? entries.get(hovered) : null;
        onClose();
        if (a != null) run(a);
    }

    static void run(Action a) {
        switch (a) {
            case JOURNAL -> PlayerFormClient.openJournal();
            case STANCE -> PlayerFormClient.toggleStance();
            case STYLE -> PlayerFormClient.useStyleAbility();
            case HEAVY -> PlayerFormClient.useHeavy();
            case APEX_MOVE -> ApexMoveClient.use();
            case CHANGE_MOVE -> Minecraft.getInstance().setScreen(new ApexMoveScreen(false));
            case MOB_POWER -> MobPowerClient.use();
            case CHANGE_POWER -> Minecraft.getInstance().setScreen(new MobPowerScreen(false));
            case EVADE -> { if (Minecraft.getInstance().player != null) EvadeClient.step(Minecraft.getInstance().player); }
            case SHIP_POWER -> {
                var me = Minecraft.getInstance().player;
                if (me != null && me.isPassenger()) PlayerFormClient.useVoice();
                else PlayerFormClient.useShipPower();
            }
            case SLEEP -> ask(dev.primordia.neoforge.civ.vehicle.Aboard.Ask.SLEEP);
            case COOK -> ask(dev.primordia.neoforge.civ.vehicle.Aboard.Ask.COOK);
            case CRAFT -> ask(dev.primordia.neoforge.civ.vehicle.Aboard.Ask.CRAFT);
            case PARTY -> PartyScreen.ask();
            case TEAM -> PlayerFormClient.openTeam();
            case ORDERS -> PlayerFormClient.openOrders();
            case CAMERA -> cycleCamera();
            case MAP -> {
                if (BattleOrdersClient.on()) Minecraft.getInstance().setScreen(new BattleMapScreen());
                else DeepClient.openMap();
            }
            case CUT -> HelmClient.cut();
            case AUTO -> HelmClient.auto(!DeepClient.auto());
            case SEAT -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.NextSeat());
            case INSIDE -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.GoInside());
            case DOCK -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.AskDock(false));
            case HAIL -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.ShipHails.Ask());
            case BELT -> BeltClient.swap();
            case DARK -> WalkClient.darken();
        }
    }

    /** As vanilla's perspective key (F5). */
    static void cycleCamera() {
        var mc = Minecraft.getInstance();
        CameraType old = mc.options.getCameraType();
        mc.options.setCameraType(old.cycle());
        if (old.isFirstPerson() != mc.options.getCameraType().isFirstPerson())
            mc.gameRenderer.checkEntityPostEffect(mc.options.getCameraType().isFirstPerson() ? mc.getCameraEntity() : null);
        mc.levelRenderer.needsUpdate();
    }
}

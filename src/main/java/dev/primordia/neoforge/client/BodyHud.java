package dev.primordia.neoforge.client;

import dev.primordia.core.anim.Eased;
import dev.primordia.core.body.BodyBar;
import dev.primordia.core.body.BodyBar.Ail;
import dev.primordia.core.body.BodyBar.Food;
import dev.primordia.core.body.BodyBar.Plate;
import dev.primordia.core.body.Meals;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Barding;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.BodyPicture;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Your own body over the hotbar in place of Minecraft's hearts, hunger and armour (docs/body-bar.md): {@link BodyBar} paints it and this
 * tells it how you are. Minecraft's numbers stay as they are, so food, potions and other mods go on working. Somebody who has not
 * hatched has no such body and keeps the hearts.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BodyHud {
    private BodyHud() {}

    /** The layer's name, for whoever hides the bars ({@link BattleHud}, {@link RhythmClient}). */
    static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "body");
    private static final Set<ResourceLocation> ITS_PLACE = Set.of(VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL);
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** How far over the screen's lower edge the bar starts, and the first row that is free over it, in GUI pixels. */
    public static final int OVER = 51;
    private static final int FREE = 53;
    private static final long CHEWS = 900, WINCES = 260;

    private static final BodyPicture.Painted TRUNK = new BodyPicture.Painted(), BREATH = new BodyPicture.Painted();
    private static final BodyPicture.End HEAD = new BodyPicture.End(), TAIL = new BodyPicture.End();
    private static final Meals MEALS = new Meals();
    /** What is or was last in the mouth, and when the last bite and the last wound were. */
    private static Food biting;
    private static long bitAt, chewed, hurtAt;
    private static float had;

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) { e.registerBelow(VanillaGuiLayers.PLAYER_HEALTH, LAYER, BodyHud::render); }
    }

    /** Whether the player is a body that shows how it is itself. */
    static boolean on() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && ClientForms.self().isPresent() && PrimordiaConfig.get(PrimordiaClientConfig.BODY_BAR);
    }

    @SubscribeEvent
    public static void instead(RenderGuiLayerEvent.Pre e) {
        if (ITS_PLACE.contains(e.getName()) && on()) e.setCanceled(true);
        if (e.getName().equals(VanillaGuiLayers.AIR_LEVEL) && on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !on()) return;
        long now = Util.getMillis();
        ItemStack held = p.isUsingItem() ? p.getUseItem() : ItemStack.EMPTY;
        if (held.has(DataComponents.FOOD)) {
            biting = kind(held, diet());
            bitAt = chewed = now;
        }
        int food = p.getFoodData().getFoodLevel();
        if (MEALS.level(food, now - bitAt < 1500 && biting != null ? biting : own(diet()))) chewed = now;
        if (p.getHealth() < had - 0.01f) hurtAt = now;
        had = p.getHealth();
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        MEALS.clear();
        biting = null;
        had = 0;
        clear();
    }

    /** Lets go of the pictures: the parts or the textures they were made from have changed. */
    public static void clear() {
        TRUNK.clear();
        BREATH.clear();
        HEAD.clear();
        TAIL.clear();
    }

    private static Diet diet() {
        return ClientForms.self().map(f -> Diet.of(f.genome, PartDataLoader.INSTANCE)).orElse(Diet.NONE);
    }

    /** What a body eats when nobody saw what it was. */
    private static Food own(Diet d) { return d == Diet.CARNIVORE ? Food.MEAT : Food.PLANT; }

    private static Food kind(ItemStack of, Diet d) {
        boolean meat = CreatureEntity.isMeat(of);
        return !d.accepts(meat) ? Food.ODD : meat ? Food.MEAT : Food.PLANT;
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (!on() || mc.options.hideGui || mc.gameMode == null || !mc.gameMode.canHurtPlayer() || mc.getCameraEntity() != p) return;
        draw(g, p, ClientForms.self().orElseThrow(), g.guiWidth() / 2.0 - BodyBar.W / 4.0, g.guiHeight() - OVER);
        int free = FREE;
        int air = p.getAirSupply(), lungs = Math.max(1, p.getMaxAirSupply());
        if (air < lungs && !dev.primordia.neoforge.stage.Stages.isSpawnling(p)) { // a Spawnling's moisture has that place (HazardHud)
            double breath = Math.clamp(Math.ceil(air * 30.0 / lungs) / 30, 0, 1);
            int tick = (int) (Util.getMillis() / 100 % 100000);
            BREATH.draw(g, List.of(breath, tick), () -> BodyBar.breath(breath, tick), g.guiWidth() / 2.0 - BodyBar.W / 4.0 + BodyBar.FROM / 2.0 + 8, g.guiHeight() - OVER - BodyBar.BREATH_H / 2.0 + 1);
            free += BodyBar.BREATH_H / 2;
        }
        mc.gui.leftHeight = Math.max(mc.gui.leftHeight, free);
        mc.gui.rightHeight = Math.max(mc.gui.rightHeight, free);
    }

    /** Draws the player's body as they are now with the bar's upper left corner at (left, above): over the hotbar, or in its last scene. */
    public static void draw(GuiGraphics g, LocalPlayer p, ClientForms.Form form, double left, double above) {
        long now = Util.getMillis();
        float most = Math.max(1, p.getMaxHealth());
        Eased health = HudAnim.of("body:health", form.downed ? 0 : p.getHealth() / most);
        int food = p.getFoodData().getFoodLevel();
        double fed = HudAnim.of("body:food", food / 20.0).shown() * 20;
        Diet diet = Diet.of(form.genome, PartDataLoader.INSTANCE);

        // What eating the thing in hand would do, as the server will have it (Forms.finishEating).
        ItemStack bite = offered(p);
        int would = food;
        Food offer = null;
        if (!bite.isEmpty()) {
            offer = kind(bite, diet);
            would = Math.min(20, food + Meals.worth(diet, offer != Food.ODD, bite.get(DataComponents.FOOD).nutrition()));
        }

        Ail ail = p.isOnFire() && !p.hasEffect(MobEffects.FIRE_RESISTANCE) ? Ail.FIRE : p.hasEffect(MobEffects.WITHER) ? Ail.WITHER
                : p.hasEffect(MobEffects.POISON) ? Ail.POISON : p.getTicksFrozen() > 20 ? Ail.FROST : Ail.NONE;
        boolean mends = p.hasEffect(MobEffects.REGENERATION), low = p.getHealth() / most <= 0.25f && p.isAlive();
        // A heart that beats: two knocks and a rest, faster the less there is.
        double turn = now % 1000 / 1000.0, beat = !low ? 0 : Math.round(4 * Math.max(Math.exp(-Math.pow((turn - 0.1) * 14, 2)), 0.7 * Math.exp(-Math.pow((turn - 0.34) * 14, 2)))) / 4.0;
        double raw = Math.max(health.trail(), health.shown());
        boolean moves = ail != Ail.NONE || mends || would > food || BodyBar.at(raw) > BodyBar.at(health.shown()) || p.getAbsorptionAmount() > 0;

        List<Plate> plates = plates(p);
        int armour = Math.min(20, p.getArmorValue());
        var coat = new BodyBar.Coat(form.genome.paint(), form.genome.id().getLeastSignificantBits());
        var state = new BodyBar.State(round(health.shown()), round(raw), BodyBar.bones(most), round(Math.min(1, p.getAbsorptionAmount() / most)), Math.round(fed * 2) / 2.0, would,
                p.getFoodData().getSaturationLevel() > 0, MEALS.held(food, own(diet)), offer, plates, armour % 2 == 1 && armour < 20, ail, mends, beat, moves ? (int) (now / 100 % 100000) : 0);

        // A blow jolts it, and a body about to starve shivers as Minecraft's empty bar does.
        double jolt = now - hurtAt < WINCES && PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE) ? Math.sin((now - hurtAt) / 18.0) * (1 - (now - hurtAt) / (double) WINCES) : 0;
        double top = above + jolt;
        if (health.shown() >= 0.9995) TAIL.draw(g, form.genome, form.rig(), true, FaceInput.NONE, left + BodyBar.TIP_X / 2.0, top + BodyBar.TIP_Y / 2.0, 1, 1, 1);
        TRUNK.draw(g, List.of(coat, state), () -> BodyBar.paint(coat, state), left, top);
        float warm = low ? (float) (1 - 0.35 * beat) : 1;
        HEAD.draw(g, form.genome, form.rig(), false, face(form.genome, form.downed || !p.isAlive(), low, now), left + BodyBar.NECK_X / 2.0,
                top + BodyBar.NECK_Y / 2.0 + (now - chewed < CHEWS ? 0.5 * Math.round(Math.abs(Math.sin((now - chewed) / 95.0))) : 0), 1, warm, warm);
    }

    /** Shares as fine as the picture can show, so that it isn't painted again for less. */
    private static double round(double share) { return share >= 0.9995 ? 1 : Math.floor(share * 290) / 290; }

    private static ItemStack offered(LocalPlayer p) {
        for (ItemStack s : new ItemStack[]{p.getMainHandItem(), p.getOffhandItem()}) {
            var food = s.get(DataComponents.FOOD);
            if (food != null && p.canEat(food.canAlwaysEat())) return s;
        }
        return ItemStack.EMPTY;
    }

    /** What its face does: shut when it is down, narrowed by a blow, glad of food and heavy-lidded when there is little left of it. */
    private static FaceInput face(Genome g, boolean down, boolean low, long now) {
        long seed = g.id().getLeastSignificantBits();
        Quirks.Eye eyes = down ? Quirks.Eye.CLOSED : now - hurtAt < 450 ? Quirks.Eye.ANGRY : now - chewed < CHEWS ? Quirks.Eye.HAPPY
                : Quirks.blinking(seed, now % 3_600_000 / 1000.0) ? Quirks.Eye.CLOSED : low ? Quirks.Eye.HALF : Quirks.Eye.OPEN;
        return FaceInput.NONE.withEyes(eyes);
    }

    /** What lies along its back, a plate for two points: the worn pieces from the head on, then what its own hide gives. */
    private static List<Plate> plates(LocalPlayer p) {
        int all = Math.min(20, p.getArmorValue()), n = (all + 1) / 2;
        List<Plate> by = new ArrayList<>(); // one for each point
        for (EquipmentSlot slot : WORN) {
            ItemStack s = p.getItemBySlot(slot);
            if (!(s.getItem() instanceof ArmorItem a)) continue;
            Plate made = ArmourRenderer.plate(s, s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= s.getMaxDamage() * 0.12);
            for (int i = 0; i < a.getDefense(); i++) by.add(made);
        }
        List<Plate> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(2 * i < by.size() ? by.get(2 * i) : own());
        return out;
    }

    /** Plates of its own hide, in the colour of its markings. */
    private static Plate own() {
        int colour = ClientForms.self().map(f -> f.genome.paint().detail()).orElse(0x6E6256);
        if (own == null || ownOf != colour) own = new Plate(Barding.Style.SHELL, BodyBar.tones(ownOf = colour), false);
        return own;
    }

    private static Plate own;
    private static int ownOf;
}

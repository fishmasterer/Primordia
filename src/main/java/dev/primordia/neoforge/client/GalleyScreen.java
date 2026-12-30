package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Meal;
import dev.primordia.core.voyage.ship.MealShots;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Cooking at a ship's stove: the Galley itself, seen from before it ({@link CampView}), with the five dishes ({@link Meal}) on the stove and the
 * Larder beside it, small words over them and no panel. The server checks what is asked for and says how things stand.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public class GalleyScreen extends Screen implements CampView.Shown, Busy {
    private static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;
    /** Below this width the button stands beside the dish's name, clear of what the dish needs. */
    private static final int NARROW = 420;
    private static final Meal[] ALL = Meal.values();

    private String eaten = "", second = "", world = "";
    /** What the ship has of the Galley's add-ons, and whether what was eaten is good for two landings. */
    private boolean rack, box, pot, again;
    @Nullable private Hazard hazard;
    private int[] has = {};
    private List<Rooms.Spot> floor = List.of();
    @Nullable private Rooms.Spot stove, larder;
    private Optional<MealShots.Look> look = Optional.empty();

    private Meal chosen;
    private double w, h, mx, my;

    public GalleyScreen(CompoundTag t) {
        super(Component.literal(tr("title")));
        read(t);
        chosen = hazard != null ? Meal.against(hazard) : Meal.byId(eaten).orElse(ALL[0]);
        floor = Arrays.stream(t.getLongArray("Floor")).mapToObj(GalleyScreen::spot).toList();
        stove = t.contains("Stove") ? spot(t.getLong("Stove")) : null;
        larder = t.contains("Larder") ? spot(t.getLong("Larder")) : null;
    }

    private void read(CompoundTag t) {
        eaten = t.getString("Eaten");
        second = t.getString("Second");
        again = t.getBoolean("Again");
        rack = t.getBoolean("Rack");
        box = t.getBoolean("Box");
        pot = t.getBoolean("Pot");
        world = t.getString("World");
        hazard = Hazard.byId(t.getString("Hazard")).orElse(null);
        has = t.getIntArray("Has");
    }

    private static Rooms.Spot spot(long at) {
        return new Rooms.Spot(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.meal." + key, args);
    }

    /** The server cooked, or says what is left in the hold. */
    void refresh(CompoundTag t) {
        read(t);
        rebuildWidgets();
    }

    void choose(Meal m) {
        chosen = m;
        rebuildWidgets();
    }

    private void step(int by) {
        Tidepool.click();
        choose(ALL[Math.floorMod(chosen.ordinal() + by, ALL.length)]);
    }

    /** How many the hold has of one of a meal's needs. */
    private int has(Meal m, int need) {
        int i = need;
        for (Meal o : ALL) {
            if (o == m) break;
            i += o.needs.size();
        }
        return i < has.length ? has[i] : 0;
    }

    private boolean had(Meal m) {
        return m.id.equals(eaten) || m.id.equals(second);
    }

    /** The first thing a meal wants that the hold is short of. */
    @Nullable
    private Meal.Need missing(Meal m) {
        for (int i = 0; i < m.needs.size(); i++) if (has(m, i) < m.needs.get(i).count(pot)) return m.needs.get(i);
        return null;
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    private boolean sight(double[] a, double[] b) {
        return minecraft.level.clip(new ClipContext(new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, minecraft.player)).getType() == HitResult.Type.MISS;
    }

    private void compose() {
        if (look.isEmpty()) return;
        double[] eye = look.get().eye();
        CampView.to(new CampShots.Shot(eye, look.get().at(), look.get().fov()));
        CampView.more(this::dishes);
        // Whoever walks right before the viewer is left out.
        Set<Integer> out = new HashSet<>();
        Vec3 from = new Vec3(eye[0], eye[1], eye[2]), to = new Vec3(look.get().at()[0], look.get().at()[1], look.get().at()[2]);
        for (Entity e : minecraft.level.entitiesForRendering())
            if (e instanceof CreatureEntity && (e.getBoundingBox().inflate(1.2).contains(from) || e.getBoundingBox().inflate(0.4).clip(from, to).isPresent())) out.add(e.getId());
        CampView.cast(List.of(), out);
    }

    private static ModelResourceLocation model(Meal m) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "block/meal_" + m.id));
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        for (Meal m : ALL) e.register(model(m));
    }

    private void dishes(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        MealShots.Look l = look.orElse(null);
        if (l == null || minecraft == null || minecraft.level == null) return;
        float to = (float) Math.toDegrees(Math.atan2(l.toward()[0], l.toward()[1]));
        for (Meal m : ALL) {
            double[] at = l.dishes().get(m.ordinal());
            boolean on = m == chosen;
            int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at[0], at[1] + 0.2, at[2]));
            // What can't be cooked stands in the shade.
            float k = missing(m) != null && !had(m) ? 0.45f : 1;
            float size = (float) (l.size() * (on ? 1.12 : 0.98));
            pose.pushPose();
            pose.translate(at[0] - cam.x, at[1] - cam.y + (on ? 0.03 : 0), at[2] - cam.z);
            pose.mulPose(Axis.YP.rotationDegrees(to + 180 + (on ? (float) (Util.getMillis() / 40 % 360) : 20)));
            pose.scale(size, size, size);
            pose.translate(-0.5, 0, -0.5);
            minecraft.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, minecraft.getModelManager().getModel(model(m)), k, k, k,
                    LightTexture.pack(Math.max(11, LightTexture.block(light)), LightTexture.sky(light)), OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
    }

    // ---- the buttons ------------------------------------------------------------------------------------------------------

    private double factsY() {
        return h - 52;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        if (look.isEmpty() && stove != null && minecraft.level != null && minecraft.player != null) look = MealShots.look(new HashSet<>(floor), stove, larder, ALL.length, this::sight);
        FinePress cook = addRenderableWidget(FinePress.gold(tr("cook"), () -> PacketDistributor.sendToServer(new VoyagePayloads.CookMeal(chosen.id))));
        cook.active = missing(chosen) == null && !had(chosen);
        cook.at(w - EDGE - cook.wide(), w < NARROW ? factsY() - 4 : factsY() + 18);
        compose();
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    private record Spot(double x, double y, double w, double h, Meal of) {
        boolean has(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private final List<Spot> laid = new ArrayList<>();

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            f.shade(0, factsY() - 30, w, h - factsY() + 30, 0xC8120B08, true);
            f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
            String how = tr(rack && box ? "how.both" : rack ? "how.rack" : box ? "how.box" : "how");
            if (hazard != null) {
                String outside = tr("outside." + hazard.id, world.isEmpty() ? tr("space") : world);
                how = font.width(outside + " " + how) <= w - 2 * EDGE ? outside + " " + how : outside;
            }
            line(f, how, 24, SOFT);
            tags(f);
            facts(f, g);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
    }

    private void line(Fine f, String text, double y, int colour) {
        f.say(Component.literal(Tidepool.fit(font, text, (int) Math.max(20, w - 2 * EDGE))), EDGE, y, colour, 0);
    }

    /** The name and the hazard of each dish, over it. */
    private void tags(Fine f) {
        laid.clear();
        double tallest = look.map(l -> l.dishes().stream().mapToDouble(d -> d[1]).max().orElse(0) + l.size() * 0.95).orElse(0.0); // all in one line
        for (Meal m : ALL) {
            double[] at = look.isEmpty() ? null : CampView.on(new Vec3(dish(m).x, tallest, dish(m).z));
            double x = at == null ? w * (m.ordinal() + 1) / (ALL.length + 1.0) : at[0] * w, y = at == null ? h * 0.45 : at[1] * h;
            Meal.Need no = missing(m);
            boolean on = m == chosen, had = had(m);
            String name = tr(m.id), under = had ? tr("eaten") : no != null ? tr("no." + no.id()) : Tidepool.tr("voyage.hazard." + m.hazard.id);
            double wide = Math.max(font.width(name), font.width(under)) + 8, left = Math.clamp(x - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide)), top = y - 24;
            for (Spot s : laid) if (left < s.x + s.w + 2 && s.x < left + wide + 2 && top < s.y + s.h + 1 && s.y < top + 23) top = s.y - 25; // two close together: one over the other
            top = Math.max(38, top);
            Spot s = new Spot(left, top, wide, 22, m);
            laid.add(s);
            boolean hot = s.has(mx, my);
            f.box(left, top, wide, 22, hot ? 0xC0281A12 : 0x96160F0B);
            if (on) f.box(left, top + 22, wide, 1, GOLD);
            f.say(Component.literal(name), left + wide / 2, top + 2, on || hot ? GOLD : no != null && !had ? SOFT : WHITE, 0.5);
            f.say(Component.literal(under), left + wide / 2, top + 12, had ? GOOD : no != null ? BAD : SOFT, 0.5);
        }
    }

    /** What the chosen dish does, and what it takes out of the hold. */
    private void facts(Fine f, GuiGraphics g) {
        double y = factsY();
        boolean had = had(chosen);
        f.say(Component.literal(tr(chosen.id)), EDGE, y, GOLD, 0);
        line(f, had ? tr(again ? "had_twice" : "had") : tr("does." + chosen.hazard.id), y + 13, had ? GOOD : WHITE);
        double x = EDGE;
        for (int i = 0; i < chosen.needs.size(); i++) {
            Meal.Need n = chosen.needs.get(i);
            int got = has(chosen, i);
            g.pose().pushPose();
            g.pose().translate(x, y + 26, 0);
            g.pose().scale(0.875f, 0.875f, 1);
            g.renderItem(shown(n), 0, 0);
            g.pose().popPose();
            String what = tr("need." + n.id(), n.count(pot));
            f.say(Component.literal(what), x + 17, y + 29, got < n.count(pot) ? BAD : SOFT, 0);
            x += font.width(what) + 32;
        }
        String where = tr(missing(chosen) == null ? "in_hold" : "short");
        if (x + font.width(where) < w - EDGE - (w < NARROW ? 0 : 100)) f.say(Component.literal(where), x, y + 29, missing(chosen) == null ? GOOD : BAD, 0);
    }

    /** One of the things that count as what a meal needs. */
    private static ItemStack shown(Meal.Need n) {
        return BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "meal/" + n.id())))
                .flatMap(all -> all.stream().findFirst()).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private Vec3 dish(Meal m) {
        double[] at = look.orElseThrow().dishes().get(m.ordinal());
        return new Vec3(at[0], at[1], at[2]);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    /** The dish under the mouse, by its name or itself. */
    @Nullable
    private Meal hit() {
        for (Spot s : laid) if (s.has(mx, my)) return s.of;
        if (look.isEmpty()) return null;
        for (Meal m : ALL) {
            double[] low = CampView.on(dish(m)), high = CampView.on(dish(m).add(0, look.get().size(), 0));
            if (low == null || high == null) continue;
            double tall = Math.abs(low[1] - high[1]) * h;
            if (my > high[1] * h && my < low[1] * h + 4 && Math.abs(mx - low[0] * w) < tall / 2) return m;
        }
        return null;
    }

    @Override
    public void busy(Places to) {
        for (Spot s : laid) to.fine(s.x(), s.y(), s.w(), s.h());
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        mx = Fine.from(x);
        my = Fine.from(y);
        Meal m = button == 0 ? hit() : null;
        if (m == null) return false;
        Tidepool.click();
        choose(m);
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
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        int by = key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -1 : 0;
        if (by != 0) {
            step(by);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        if (!(minecraft.screen instanceof CampView.Shown)) CampView.end();
    }

    /** Hurt, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) onClose();
        else compose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

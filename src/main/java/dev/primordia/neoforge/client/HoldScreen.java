package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ship.Racks;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.HoldMenu;
import dev.primordia.neoforge.voyage.Holds;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The ship's hold as an open locker before the eye ({@link Racks}): each kind of thing stands on its boards once with how many there are, and the
 * drawer under them is what the player carries. Typing leaves only what is called that. The same at the hold, at any locker and from
 * outside; a room's locker opens on what that room uses (docs/ship-interiors.md).
 */
public class HoldScreen extends Screen implements MenuAccess<HoldMenu> {
    private static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, BAD = 0xFFF09A7C;
    /** How wide the box to search in is. */
    private static final int BOX = 150;
    /** From this many on, more of a thing stand behind it. */
    private static final int HEAP = 64;
    private static final List<Racks.Quad> BUILT = Racks.built();
    /** Kept for as long as the game runs: how whoever plays likes it. */
    private static boolean byName;

    /** One kind aboard: how many, in how many of the hold's slots, and one of those. */
    private record Kind(ItemStack one, int n, int places, int slot) {}

    private final HoldMenu menu;
    /** What stands on the boards, in order. One that is all taken leaves its place empty until the boards are laid out afresh. */
    private final List<ItemStack> laid = new ArrayList<>();
    private List<Kind> kinds = List.of();
    private String words = "";
    /** Which group is shown: 0 for everything, else a room's ({@link Holds#ROOMS}). */
    private int group;
    /** Which is chosen, and the first row shown. */
    private int chosen, top;
    /** Whether anything has come from the server yet: it tells what is aboard, and which room this is, after the screen is open. */
    private boolean told;
    private long opened;
    private EditBox box;
    private FinePress all, one;
    private Racks.View view = Racks.View.of(16, 9);
    private double w, h, mx, my;

    public HoldScreen(HoldMenu menu, Inventory inv, Component title) {
        super(title);
        this.menu = menu;
    }

    @Override
    public HoldMenu getMenu() {
        return menu;
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.hold." + key, args);
    }

    // ---- what is aboard ---------------------------------------------------------------------------------------------------

    /** Counts what is aboard, and keeps every kind where it stands. */
    private void look() {
        List<Kind> now = new ArrayList<>();
        for (int i = 0; i < menu.open(); i++) {
            ItemStack st = menu.slots.get(i).getItem();
            if (st.isEmpty()) continue;
            int at = 0;
            while (at < now.size() && !ItemStack.isSameItemSameComponents(now.get(at).one, st)) at++;
            if (at == now.size()) now.add(new Kind(st, st.getCount(), 1, i));
            else {
                Kind k = now.get(at);
                now.set(at, new Kind(k.one, k.n + st.getCount(), k.places + 1, k.slot));
            }
        }
        kinds = now;
        if (!told && !now.isEmpty()) {
            told = true;
            group = menu.room() == null ? 0 : Holds.ROOMS.indexOf(menu.room()) + 1;
            if (now.stream().noneMatch(this::shown)) group = 0; // nothing for this room: all of it, then
            lay();
        }
        for (Kind k : now) if (shown(k) && laid.stream().noneMatch(l -> ItemStack.isSameItemSameComponents(l, k.one))) {
            int gap = 0;
            while (gap < laid.size() && at(gap) != null) gap++;
            if (gap == laid.size()) laid.add(k.one.copy());
            else laid.set(gap, k.one.copy());
        }
    }

    private boolean shown(Kind k) {
        if (group > 0 && !Holds.uses(Holds.ROOMS.get(group - 1), k.one)) return false;
        String name = k.one.getHoverName().getString().toLowerCase(Locale.ROOT);
        for (String word : words.toLowerCase(Locale.ROOT).strip().split("\\s+")) if (!name.contains(word)) return false;
        return true;
    }

    /** Lays the boards out afresh, with the first thing chosen. */
    private void lay() {
        Comparator<Kind> name = Comparator.comparing(k -> k.one.getHoverName().getString().toLowerCase(Locale.ROOT));
        laid.clear();
        kinds.stream().filter(this::shown).sorted(byName ? name : Comparator.<Kind>comparingInt(k -> -k.n).thenComparing(name)).forEach(k -> laid.add(k.one.copy()));
        chosen = top = 0;
    }

    /** What stands at a place, or null for nothing. */
    @Nullable
    private Kind at(int i) {
        if (i < 0 || i >= laid.size()) return null;
        for (Kind k : kinds) if (ItemStack.isSameItemSameComponents(k.one, laid.get(i))) return k;
        return null;
    }

    private int rows() {
        return (laid.size() + Racks.ACROSS - 1) / Racks.ACROSS;
    }

    /** Whether the pack has room for one more of a thing. */
    private boolean fits(ItemStack st) {
        for (int i = HoldMenu.MOST; i < menu.slots.size(); i++) {
            ItemStack there = menu.slots.get(i).getItem();
            if (there.isEmpty() || ItemStack.isSameItemSameComponents(there, st) && there.getCount() < there.getMaxStackSize()) return true;
        }
        return false;
    }

    // ---- laying it out ----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        if (opened == 0) {
            opened = Util.getMillis();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BARREL_OPEN, 0.8f, 0.5f));
        }
        w = Fine.from(width);
        h = Fine.from(height);
        view = Racks.View.of(w, h);
        look();
        double unit = 1 / Fine.from(1), across = boxWide();
        box = new EditBox(Tidepool.font(), (int) Math.round(boxLeft() * unit), (int) Math.round(8 * unit), (int) Math.round(across * unit), (int) Math.round(14 * unit), Component.literal(tr("search"))) {
            @Override
            public void renderWidget(GuiGraphics g, int x, int y, float pt) {
                try (Fine f = Fine.open(g)) {
                    boolean on = isFocused() || !getValue().isEmpty();
                    f.box(boxLeft(), 8, across, 14, 0xBE160F0B);
                    f.box(boxLeft(), 22, across, 1, on ? GOLD : SOFT);
                    boolean blink = isFocused() && Util.getMillis() / 400 % 2 == 0;
                    String typed = getValue();
                    while (Tidepool.font().width(typed) > across - 14) typed = typed.substring(1);
                    f.say(Component.literal(on ? typed + (blink ? "_" : "") : tr("search")), boxLeft() + 6, 11, on ? WHITE : SOFT, 0);
                }
            }
        };
        box.setMaxLength(40);
        box.setValue(words);
        box.setResponder(v -> {
            if (v.equals(words)) return;
            words = v;
            lay();
        });
        addRenderableWidget(box);
        FinePress most = FinePress.word(tr("most"), () -> sort(false)).on(() -> !byName), name = FinePress.word(tr("name"), () -> sort(true)).on(() -> byName);
        double x = view.cramped() ? w - EDGE - most.wide() - 10 - name.wide() : boxLeft() + across + 10;
        addRenderableWidget(most.at(x, 11));
        addRenderableWidget(name.at(x + most.wide() + 10, 11));
        double gx = EDGE, gy = view.cramped() ? 28 : 52;
        for (int i = 0; i <= Holds.ROOMS.size(); i++) {
            int to = i;
            FinePress p = FinePress.word(tr(i == 0 ? "all" : Holds.ROOMS.get(i - 1).name().toLowerCase(Locale.ROOT)), () -> show(to)).on(() -> group == to);
            addRenderableWidget(p.at(gx, gy));
            if (view.cramped()) gx += p.wide() + 9;
            else gy += 16;
        }
        all = addRenderableWidget(FinePress.gold(tr("take", 64), () -> take(chosen, HoldMenu.STACK)));
        one = addRenderableWidget(FinePress.word(tr("take_one"), () -> take(chosen, HoldMenu.ONE)));
        buttons();
    }

    private double boxWide() {
        return view.cramped() ? Math.min(BOX, w * 0.36) : BOX;
    }

    private double boxLeft() {
        return view.cramped() ? EDGE : w / 2 - 127;
    }

    private void sort(boolean name) {
        byName = name;
        lay();
    }

    private void show(int to) {
        group = to;
        lay();
    }

    /** What the two buttons say, and whether they do anything. */
    private void buttons() {
        Kind k = at(chosen);
        all.visible = one.visible = k != null;
        if (k == null) return;
        all.setMessage(Component.literal(tr("take", Math.min(k.n, k.one.getMaxStackSize()))));
        all.active = one.active = fits(k.one);
        all.at(w - EDGE - all.wide(), h - 34);
        if (view.cramped()) one.at(w - EDGE - one.wide(), h - 48);
        else one.at(all.left() - 12 - one.wide(), h - 31);
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        look();
        if (at(chosen) == null) nearest();
        buttons();
        double k = Math.min(1, (Util.getMillis() - opened) / 350.0);
        k = k * k * (3 - 2 * k);
        g.fill(0, 0, width, height, (int) (0xB4 * k) << 24 | 0x120B08);
        int under = under();
        rack(g, k, under);
        try (Fine f = Fine.open(g)) {
            numbers(g, f);
            g.fillGradient(0, 0, (int) Math.ceil(w), 40, 0x8A120B08, 0x00120B08);
            said(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        ItemStack held = menu.getCarried(), over = thing(under);
        if (!held.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 232);
            g.renderItem(held, mouseX - 8, mouseY - 8);
            g.renderItemDecorations(minecraft.font, held, mouseX - 8, mouseY - 8);
            g.pose().popPose();
        } else if (!over.isEmpty()) g.renderTooltip(minecraft.font, over, mouseX, mouseY);
    }

    /** What the pointer is on ({@link Racks#under}), with nothing where a widget is. */
    private int under() {
        for (var c : children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget a && a.visible && a.isMouseOver(mx / Fine.from(1), my / Fine.from(1))) return -1;
        return Racks.under(view, mx / w, my / h);
    }

    private ItemStack thing(int under) {
        if (under >= Racks.PLACES) return menu.slots.get(HoldMenu.MOST + under - Racks.PLACES).getItem();
        Kind k = under < 0 ? null : at(under + top * Racks.ACROSS);
        return k == null ? ItemStack.EMPTY : k.one;
    }

    private void rack(GuiGraphics g, double open, int under) {
        g.flush();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setPerspective((float) (2 * Math.atan(view.tan())), (float) view.aspect(), 0.05f, 30), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.XP.rotationDegrees((float) Racks.dip()));
        try {
            List<Racks.Quad> all = new ArrayList<>(BUILT);
            all.addAll(Racks.doors(open));
            if (chosen >= top * Racks.ACROSS && chosen < top * Racks.ACROSS + Racks.PLACES && at(chosen) != null) all.addAll(Racks.chosen(chosen - top * Racks.ACROSS));
            if (under >= Racks.PLACES) all.add(Racks.lit(under - Racks.PLACES));
            for (Racks.Paint p : Racks.Paint.values()) paint(pose.last().pose(), all, p);
            RenderSystem.enableCull();
            things(pose, false);
            things(pose, true);
        } finally {
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the words go over all of it
            RenderSystem.enableCull();
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            Lighting.setupFor3DItems();
        }
    }

    private void paint(Matrix4f pose, List<Racks.Quad> all, Racks.Paint paint) {
        boolean plain = paint == Racks.Paint.PLAIN;
        TextureAtlasSprite of = plain ? null : minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.withDefaultNamespace(paint == Racks.Paint.WOOD ? "block/stripped_spruce_log" : "block/iron_block"));
        if (plain) RenderSystem.setShader(GameRenderer::getPositionColorShader);
        else {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        }
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, plain ? DefaultVertexFormat.POSITION_COLOR : DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Racks.Quad q : all) if (q.paint() == paint) for (int i = 0; i < 4; i++) {
            var v = b.addVertex(pose, (float) q.at()[i * 3], (float) q.at()[i * 3 + 1], (float) -q.at()[i * 3 + 2]);
            if (of != null) v.setUv(of.getU(0.002f + 0.996f * q.uv()[i * 2]), of.getV(0.002f + 0.996f * q.uv()[i * 2 + 1]));
            v.setColor(0xFF000000 | q.rgb());
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** Everything on the boards and in the drawer, first what is flat and then what has a shape, for the two are lit differently, as in any chest. */
    private void things(PoseStack pose, boolean shaped) {
        if (shaped) {
            // The game's own light for things in a chest, the other way up: there down the screen is up.
            Matrix4f to = new Matrix4f().rotateYXZ(1.0821041f, 3.2375858f, 0).rotateYXZ((float) (-Math.PI / 8), (float) (Math.PI * 3 / 4), 0);
            RenderSystem.setShaderLights(to.transformDirection(new Vector3f(0.2f, 1, -0.7f).normalize()), to.transformDirection(new Vector3f(-0.2f, 1, 0.7f).normalize()));
        } else Lighting.setupForFlatItems();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (int i = 0; i < Racks.PLACES; i++) {
            int n = i + top * Racks.ACROSS;
            Kind k = at(n);
            if (k == null) continue;
            boolean on = n == chosen;
            double[] at = Racks.thing(i, on);
            double size = Racks.THING * (on ? 1.1 : 1);
            stand(pose, buffers, k.one, shaped, at[0], at[1] + size / 2, at[2], size, 0);
            if (k.n >= HEAP && !on) for (int side = -1; side <= 1; side += 2)
                stand(pose, buffers, k.one, shaped, at[0] + side * 0.05, at[1] + size * 0.46, at[2] + 0.085 + side * 0.02, size * 0.92, 0);
        }
        for (int i = 0; i < Racks.DRAWER; i++) {
            ItemStack st = menu.slots.get(HoldMenu.MOST + i).getItem();
            double[] at = Racks.carried(i);
            if (!st.isEmpty()) stand(pose, buffers, st, shaped, at[0], at[1], at[2], Racks.CARRIED, Racks.LEANS);
        }
        buffers.endBatch();
    }

    private void stand(PoseStack pose, MultiBufferSource buffers, ItemStack st, boolean shaped, double x, double y, double on, double size, double leans) {
        var items = minecraft.getItemRenderer();
        var model = items.getModel(st, minecraft.level, minecraft.player, 0);
        if (model.usesBlockLight() != shaped) return;
        pose.pushPose();
        pose.translate(x, y, -on);
        pose.mulPose(Axis.XP.rotationDegrees((float) -leans));
        pose.scale((float) size, (float) size, (float) (size * (shaped ? 0.6 : 1))); // a block turned to its corner would stand out of the drawer
        items.render(st, ItemDisplayContext.GUI, false, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
        pose.popPose();
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    private void numbers(GuiGraphics g, Fine f) {
        for (int i = 0; i < Racks.PLACES; i++) {
            int n = i + top * Racks.ACROSS;
            Kind k = at(n);
            if (k == null) continue;
            double[] at = Racks.number(view, i, n == chosen);
            Component text = Component.literal(String.valueOf(k.n));
            double wide = Tidepool.font().width(text) + 4, x = at[0] * w, y = at[1] * h - 5;
            f.box(x - wide / 2, y, wide, 10, 0xD7160F0B);
            f.say(text, x, y + 1, n == chosen ? GOLD : WHITE, 0.5);
        }
        for (int i = 0; i < Racks.DRAWER; i++) {
            ItemStack st = menu.slots.get(HoldMenu.MOST + i).getItem();
            if (st.isEmpty()) continue;
            double[] at = Racks.count(view, i);
            if (st.getCount() > 1) {
                // In a small window at half the size, so that the thing itself is still seen.
                double size = h < 340 ? 0.5 : 1;
                g.pose().pushPose();
                g.pose().translate(at[0] * w, at[1] * h - 8 * size, 0);
                g.pose().scale((float) size, (float) size, 1);
                f.say(Component.literal(String.valueOf(st.getCount())), 0, 0, WHITE, 1);
                g.pose().popPose();
            }
            if (st.isBarVisible()) {
                f.box(at[0] * w - 14, at[1] * h - 3, 13, 2, 0xFF000000);
                f.box(at[0] * w - 14, at[1] * h - 3, st.getBarWidth(), 1, 0xFF000000 | st.getBarColor());
            }
        }
    }

    private void line(Fine f, String text, double y, int colour) {
        // Beside the drawer, or clear of it where there is little room.
        double room = view.cramped() ? w * 0.5 - h * 0.31 - EDGE : w * 0.5 - h * 0.36 - EDGE;
        f.say(Component.literal(Tidepool.fit(Tidepool.font(), text, (int) Math.max(40, room))), EDGE, y, colour, 0);
    }

    private void said(Fine f) {
        int taken = 0;
        for (int i = 0; i < menu.open(); i++) if (menu.slots.get(i).hasItem()) taken++;
        String places = tr("places", taken, menu.open());
        int colour = taken == menu.open() ? BAD : SOFT;
        if (!view.cramped()) {
            f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
            f.say(Component.literal(places), EDGE, 24, colour, 0);
            if (menu.creatures() > 0) f.say(Component.literal(tr("creatures", menu.creatures())), EDGE, 35, SOFT, 0);
        }
        int more = rows() - top - Racks.ROWS;
        if (more > 0 || top > 0) {
            double[] at = view.on(new double[]{0, Racks.thing(Racks.PLACES - 1, false)[1] - 0.055, Racks.thing(0, false)[2]});
            f.say(Component.literal(tr(more > 0 ? "more" : "back")), at[0] * w, at[1] * h, SOFT, 0.5);
        }
        double y = h - 52;
        Kind k = at(chosen);
        if (k == null) {
            line(f, tr(kinds.isEmpty() ? "empty" : "none"), y, GOLD);
            line(f, tr(kinds.isEmpty() ? "put_in" : "none_here"), y + 13, WHITE);
        } else {
            line(f, k.one.getHoverName().getString(), y, GOLD);
            line(f, k.places == 1 ? tr("aboard", k.n) : tr("aboard_in", k.n, k.places), y + 13, WHITE);
            int mine = 0;
            for (int i = HoldMenu.MOST; i < menu.slots.size(); i++) if (ItemStack.isSameItemSameComponents(menu.slots.get(i).getItem(), k.one)) mine += menu.slots.get(i).getItem().getCount();
            if (!fits(k.one)) line(f, tr("no_room"), y + 26, BAD);
            else if (!view.cramped()) line(f, mine == 0 ? tr("none_carried") : tr("carried", mine), y + 26, SOFT);
        }
        if (view.cramped() && (k == null || fits(k.one))) line(f, places, y + 26, colour);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    /** The chosen one is gone: whatever stands nearest. */
    private void nearest() {
        for (int far = 1; far < Math.max(2, laid.size()); far++) for (int i : new int[]{chosen + far, chosen - far}) if (at(i) != null) {
            choose(i);
            return;
        }
    }

    private void choose(int i) {
        chosen = i;
        int row = i / Racks.ACROSS;
        top = Math.clamp(top, Math.max(0, row - Racks.ROWS + 1), row);
    }

    private void take(int i, int how) {
        Kind k = at(i);
        if (k != null && fits(k.one)) press(k.slot * 2 + how);
    }

    private void press(int id) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        Tidepool.click();
    }

    /** The next that stands so many places on. */
    private void step(int by) {
        for (int i = chosen + by; i >= 0 && i < laid.size(); i += by) if (at(i) != null) {
            choose(i);
            return;
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        setFocused(null);
        mx = Fine.from(x);
        my = Fine.from(y);
        int under = under();
        if (under < 0 || button > 1) return false;
        if (under >= Racks.PLACES) {
            Slot s = menu.slots.get(HoldMenu.MOST + under - Racks.PLACES);
            minecraft.gameMode.handleInventoryMouseClick(menu.containerId, s.index, button, hasShiftDown() || Touch.on() && menu.getCarried().isEmpty() ? ClickType.QUICK_MOVE : ClickType.PICKUP, minecraft.player);
            return true;
        }
        if (!menu.getCarried().isEmpty()) {
            press(button == 0 ? HoldMenu.PUT : HoldMenu.PUT_ONE);
            return true;
        }
        int i = under + top * Racks.ACROSS;
        if (at(i) == null) return false;
        boolean again = i == chosen;
        choose(i);
        if (button == 1) take(i, HoldMenu.ONE);
        else if (again || hasShiftDown()) take(i, HoldMenu.STACK);
        else Tidepool.click();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        top = Math.clamp(top + (dy < 0 ? 1 : dy > 0 ? -1 : 0), 0, Math.max(0, rows() - Racks.ROWS));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!box.isFocused() && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        int by = switch (key) {
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_LEFT -> -1;
            case GLFW.GLFW_KEY_DOWN -> Racks.ACROSS;
            case GLFW.GLFW_KEY_UP -> -Racks.ACROSS;
            default -> 0;
        };
        if (by != 0) {
            step(by);
            return true;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !(getFocused() instanceof FinePress)) {
            take(chosen, hasShiftDown() ? HoldMenu.ONE : HoldMenu.STACK);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Typing anywhere is searching. */
    @Override
    public boolean charTyped(char c, int mods) {
        if (!box.isFocused() && c > ' ') setFocused(box);
        return super.charTyped(c, mods);
    }

    /** The game shuts it as it does a chest: what the pointer carried goes back to the pack. */
    @Override
    public void onClose() {
        minecraft.player.closeContainer();
        super.onClose();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive() || minecraft.player.isRemoved()) minecraft.setScreen(null);
        else if (minecraft.player.containerMenu != menu) minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Pictures for {@link MatesShots}: these words typed. */
    void forShots(String typed) {
        box.setValue(typed);
    }

    /** The belt and the hearts would lie over the drawer. */
    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    static final class Clear {
        private Clear() {}

        @SubscribeEvent
        public static void hud(RenderGuiEvent.Pre e) {
            if (Minecraft.getInstance().screen instanceof HoldScreen) e.setCanceled(true);
        }
    }
}

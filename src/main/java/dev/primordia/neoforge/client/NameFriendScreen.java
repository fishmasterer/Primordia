package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.NameFriendPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** One line to name the creature that has just come to trust you. It has a name already, so closing this keeps that. The game goes on behind it. */
final class NameFriendScreen extends Screen {
    private final CreatureEntity friend;
    private final String had;
    private EditBox box;

    NameFriendScreen(CreatureEntity friend, String name) {
        super(Component.translatable("primordia.ui.befriend.name", friend.speciesName()));
        this.friend = friend;
        this.had = name;
    }

    @Override
    protected void init() {
        String typed = box == null ? had : box.getValue();
        box = new EditBox(font, width / 2 - 70, (int) (height * 0.7), 140, 20, title);
        box.setMaxLength(CreatureEntity.MAX_GIVEN_NAME);
        box.setValue(typed);
        box.setHighlightPos(0);
        addRenderableWidget(box);
        setInitialFocus(box);
    }

    @Override
    public void tick() {
        if (friend.isRemoved() || minecraft.player == null || minecraft.player.hurtTime > 0) onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            String name = box.getValue().strip();
            if (!name.isEmpty() && !name.equals(had)) PacketDistributor.sendToServer(new NameFriendPayload(friend.getId(), name));
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        Tidepool.centred(g, Tidepool.font(), title.getString(), width / 2, box.getY() - 13, Tidepool.GILT, true);
        Tidepool.centred(g, Tidepool.font(), Tidepool.tr("befriend.name.how"), width / 2, box.getY() + 25, Tidepool.TEXT, true);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

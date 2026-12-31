package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.GloamRules;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.voyage.ColonyDesk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the pages of a colony that are a line-up before its Outpost block share (docs/colonies.md): the ground they stand on, the colony's
 * data as {@link ColonyDesk} sent it, and the way back to {@link ColonySceneScreen}. Every button sends one act, and the colony comes back anew.
 */
abstract class ColonyPlaceScreen extends TroopYardScreen {
    CompoundTag data;

    ColonyPlaceScreen(Component title, CompoundTag data) {
        super(title);
        this.data = data;
    }

    /** Gives what the server sent to the page that is open. False if none of these is. */
    static boolean take(CompoundTag data) {
        if (!(Minecraft.getInstance().screen instanceof ColonyPlaceScreen open)) return false;
        open.data = data;
        open.rebuildWidgets();
        return true;
    }

    static String tr(String key, Object... args) { return Tidepool.tr("voyage.colony." + key, args); }

    String planet() { return data.getString("Planet"); }

    void send(String act, String arg) { PacketDistributor.sendToServer(new ColonyDesk.Act(place(), act, arg)); }

    @Override
    BlockPos place() { return BlockPos.of(data.getLong("Pos")); }

    @Override
    Set<UUID> people() { return Set.of(); }

    /** The two lines are at the bottom in a narrow window as well: the row above them is this page's own. */
    @Override
    double textY() { return factsY(); }

    double aspect() { return (double) width / Math.max(1, height); }

    /** Finds the ground once: on the player's side of the Outpost block, so that the colony is behind those who stand there. */
    void ground(double half) {
        if (yard != null) return;
        BlockPos at = place();
        Vec3 way = minecraft.player.position().subtract(at.getCenter());
        Direction to = Direction.getNearest(way.x, 0, way.z);
        yard = MusterYard.find(new PartyPayload.Yard(at.relative(to.getAxis().isHorizontal() ? to.getOpposite() : Direction.NORTH, 3), at), half, aspect());
    }

    /** From here on x is to the right and z to the viewer, from that spot. The light there. */
    int begin(PoseStack pose, Vec3 cam, Vec3 at) {
        double[] dir = yard.dir();
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir[0], dir[1]))));
        return LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at.x, at.y + 1.2, at.z));
    }

    FinePress leaves() { return FinePress.word(Tidepool.tr("talk.leave"), this::back).colour(WHITE); }

    private void back() { minecraft.setScreen(new ColonySceneScreen(data)); }

    /** The key to leave goes back to the colony; a blow puts the player back in their own eyes. */
    @Override
    public void onClose() {
        if (minecraft.player != null && minecraft.player.isAlive() && minecraft.player.hurtTime <= 0) back();
        else super.onClose();
    }

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    /** How well the colony holds with nobody there, in the upper right corner. */
    void defence(Fine f) {
        int n = data.getInt("Defence");
        boolean all = data.getInt("Turret") == 0; // an Uber Turret stands
        title(f, tr("defence", n), true);
        boolean gloam = data.getBoolean("Gloam") && !all && n >= Threats.HOLDS, held = gloam && GloamRules.holds(n, data.getInt("Manned"));
        String says = tr(gloam ? held ? "defence_gloam_all" : "defence_gloam" : all ? "defence_all" : n >= Threats.HOLDS ? "defence_holds" : n == 1 ? "defence_half" : "defence_none");
        say(f, says, w - EDGE, titleY() + 15, true, gloam && !held ? SOFT : all || n >= Threats.HOLDS ? GOOD : n == 1 ? SOFT : BAD, () -> data.getBoolean("Gloam") ? List.of(tr("defence_tip"), tr("defence_gloam_tip")) : List.of(tr("defence_tip")));
    }
}

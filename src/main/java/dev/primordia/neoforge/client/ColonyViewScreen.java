package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ColonyDesk;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the two pages that are the colony itself share: the colony seen from a little above, over its Outpost block, and what the server said of it. */
abstract class ColonyViewScreen extends PlaceScreen {
    CompoundTag data;
    @Nullable private CampShots.Shot shot;

    ColonyViewScreen(CompoundTag data, String title) {
        super(Component.literal(title));
        this.data = data;
    }

    void told(CompoundTag now) {
        data = now;
        rebuildWidgets();
    }

    static String tr(String key, Object... args) { return Tidepool.tr("colony_place." + key, args); }

    void send(String act, String arg) { PacketDistributor.sendToServer(new ColonyDesk.Act(place(), act, arg)); }

    TerraRules.Stage stage() { return TerraRules.Stage.of(data.getInt("Level")); }

    /** How many more buildings the planet's level has room for. */
    int free() { return Math.max(0, stage().buildings - data.getList("Plots", Tag.TAG_COMPOUND).size()); }

    /** One building: its kind, whether it is finished, the corner of its plot as the server names it, and its middle in the world. */
    record Built(String kind, boolean done, String plot, BlockPos at) {}

    List<Built> built() {
        List<Built> out = new ArrayList<>();
        for (Tag t : data.getList("Plots", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            int x = b.getInt("X"), z = b.getInt("Z");
            out.add(new Built(b.getString("Kind"), b.getBoolean("Done"), x + "," + z, place().offset(x + CityPlan.PLOT / 2, 0, z + CityPlan.PLOT / 2)));
        }
        return out;
    }

    // ---- the view ----------------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return BlockPos.of(data.getLong("Pos")); }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    Theme theme() { return Theme.VOYAGE; }

    @Override
    int tiles() { return 0; }

    /** What the view has to show beside the Outpost block. */
    abstract List<BlockPos> seen();

    @Override
    void gather() {
        if (shot == null) shot = look();
        CampView.to(shot);
        cast(new ArrayList<>(), new ArrayList<>(), new HashSet<>(), shot.eye());
    }

    /** The view again from the start, when there is something else to show. */
    void again() { shot = null; }

    /** From the player's own side if that shows it, else from the side that shows the most. */
    private CampShots.Shot look() {
        double[] middle = foot(), first = CampShots.dir(0, 0, 0, 0, minecraft.player.getYRot());
        double reach = 11;
        List<Vec3> see = new ArrayList<>(List.of(new Vec3(middle[0], middle[1] + 1, middle[2])));
        for (BlockPos p : seen()) if (CampView.here(p)) {
            reach = Math.max(reach, Math.hypot(p.getX() + 0.5 - middle[0], p.getZ() + 0.5 - middle[2]) + 5);
            see.add(TownLook.over(p));
        }
        reach = Math.min(reach, 34);
        CampShots.Shot best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) for (double high : new double[]{0.62, 0.95}) {
            double[] dir = CampShots.turned(first, eighths), eye = CampShots.spot(middle, dir, 4 + reach * 1.15, 0), at = CampShots.spot(middle, dir, reach * 0.1, 0);
            CampShots.Shot s = new CampShots.Shot(new double[]{eye[0], middle[1] + 2 + reach * high, eye[2]}, new double[]{at[0], middle[1] + 1, at[2]}, 55);
            double good = CampView.shows(s, see) - CampShots.trouble(eighths, high > 0.7 ? 2 : 0, 0);
            if (good > most) {
                most = good;
                best = s;
            }
        }
        return best;
    }

    // ---- the lines ---------------------------------------------------------------------------------------------------

    /** Names keep off the lines at the top on both sides. */
    @Override
    boolean words(double x, double y, double wide) { return corners(x, y, wide); }

    /** The page's name, a line under it, and what is at the other side. */
    void top(Fine f, String title, String under, String right, String rightUnder, int colour) {
        title(f, title, false);
        line(f, under, EDGE, titleY() + 15, half(), SOFT);
        title(f, right, true);
        String fit = Tidepool.fit(font, rightUnder, (int) half());
        f.say(Component.literal(fit), w - EDGE, titleY() + 15, colour, 1);
    }
}

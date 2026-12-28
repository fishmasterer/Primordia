package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.HeldRules.Spoils;
import dev.primordia.core.civ.war.TakenSquare;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTakenActionPayload;
import dev.primordia.neoforge.network.CityTakenPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A city was just taken (docs/sieges.md, "When you win"): the player faces its governor in the square ({@link TakenSquare}) and says what
 * becomes of it: mercy, pillage or devastate. What each would take stands there in crates. The Party screen comes next.
 */
public final class CityTakenScreen extends WordsScreen {
    private final CityTakenPayload msg;
    private final BlockPos feet;
    private Spoils picked = Spoils.MERCY;
    @Nullable private MusterYard.Yard yard;
    private final Map<Long, Vec3> floors = new HashMap<>();

    private CityTakenScreen(CityTakenPayload msg) {
        super(Component.translatable("primordia.ui.taken.title", msg.name()));
        this.msg = msg;
        feet = Minecraft.getInstance().player.blockPosition();
    }

    static void open(CityTakenPayload msg) { Minecraft.getInstance().setScreen(new CityTakenScreen(msg)); }

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return java.util.Arrays.stream(Spoils.values()).map(Spoils::key).toList(); }

    @Override
    String chosen() { return picked.key(); }

    @Override
    void press(String id) {
        for (Spoils s : Spoils.values()) if (s.key().equals(id)) picked = s;
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ids().get(Math.floorMod(picked.ordinal() + by, Spoils.values().length))); }

    /** The money the town would get, and how much of anything else. */
    private int money(Spoils s) { return RivalCityRules.worth(s.of(msg.stock().get(Resource.WEALTH.ordinal()))) + (s.purse ? msg.purse() : 0); }

    private long goods(Spoils s) {
        long n = 0;
        for (Resource r : Resource.values()) if (r != Resource.WEALTH) n += s.of(msg.stock().get(r.ordinal()));
        return n;
    }

    private String loot(Spoils s) {
        List<String> out = new ArrayList<>();
        if (money(s) > 0) out.add(Tidepool.money(money(s)));
        for (Resource r : Resource.values()) {
            long n = s.of(msg.stock().get(r.ordinal()));
            if (n > 0 && r != Resource.WEALTH) out.add(n + " " + r.name().toLowerCase(java.util.Locale.ROOT));
        }
        return out.isEmpty() ? Tidepool.tr("taken.nothing") : Tidepool.tr("taken.take", String.join(", ", out));
    }

    private String cost(Spoils s) {
        if (s == Spoils.MERCY) return Tidepool.tr("taken.free");
        return Tidepool.tr("taken.cost", s.loyalty, s.relation) + (s.levels > 0 && msg.level() > 1 ? " " + Tidepool.tr("taken.level", msg.level() - s.levels) : "");
    }

    @Override
    void buttons() {
        List<FinePress> words = new ArrayList<>();
        for (Spoils s : Spoils.values()) words.add(FinePress.word(Tidepool.tr("taken." + s.key()), () -> press(s.key())).on(() -> picked == s));
        FinePress gold = FinePress.gold(Tidepool.tr("taken." + picked.key()), () -> {
            PacketDistributor.sendToServer(new CityTakenActionPayload(msg.city(), picked));
            onClose();
        });
        List<Said> says = new ArrayList<>(List.of(new Said(loot(picked), WHITE), new Said(cost(picked), picked == Spoils.MERCY ? GOOD : BAD)));
        CityTakenPayload.Minds minds = msg.minds().get(picked.ordinal());
        if (!minds.bear().isEmpty()) says.add(new Said(Tidepool.tr("taken.bear", String.join(", ", minds.bear())), BAD));
        if (!minds.enough().isEmpty()) says.add(new Said(Tidepool.tr("taken.enough", String.join(", ", minds.enough())), BAD));
        says.add(new Said(Tidepool.tr("taken.next"), SOFT));
        lay(words, List.of(), gold, says);
    }

    // ---- the square --------------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return feet; }

    @Override
    Set<UUID> people() { return Set.copyOf(msg.party()); }

    private double[] spot(double[] at) { return CampShots.spot(yard.middle(), yard.dir(), at[0], at[1]); }

    private Vec3 floor(double[] at) {
        double[] s = spot(at);
        return floors.computeIfAbsent(Math.round(s[0] * 20) * 31_000_003L ^ Math.round(s[2] * 20), z -> CampView.free(s, yard.dir()));
    }

    private void put(List<CampView.Stands> cast, List<Standing> now, String id, @Nullable CreatureEntity c, double[] at, double[] to) {
        if (c != null) stand(cast, now, id, c, floor(at), to, TroopYardScreen.whole(c) * (float) Math.min(1, TakenSquare.LARGEST / TroopYardScreen.tall(c)));
    }

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height);
        if (yard == null) yard = MusterYard.find(msg.hall().orElse(null), TakenSquare.HALF, aspect);
        CampShots.Shot shot = yard.shot(TakenSquare.HALF, aspect);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        double[] governor = spot(TakenSquare.GOVERNOR), you = spot(TakenSquare.YOU);
        put(cast, now, "governor", made("taken:governor", msg.people().orElse(null)), TakenSquare.GOVERNOR, new double[]{(shot.eye()[0] + you[0]) / 2, 0, (shot.eye()[2] + you[2]) / 2});
        put(cast, now, "", made("taken:you", ClientForms.self().map(f -> f.genome).orElse(null)), TakenSquare.YOU, governor);
        for (int i = 0; i < TakenSquare.PEOPLE.size(); i++) put(cast, now, "", made("taken:" + i, msg.people().orElse(null)), TakenSquare.PEOPLE.get(i), governor);
        List<CreatureEntity> troops = msg.party().stream().map(bodies()::get).filter(Objects::nonNull).limit(TakenSquare.TROOPS.size()).toList();
        for (int i = 0; i < troops.size(); i++) {
            put(cast, now, "", troops.get(i), TakenSquare.TROOPS.get(i), governor);
            out.add(troops.get(i).getId());
        }
        // Whoever walks about there would stand in the middle of them.
        out.addAll(others());
        cast(cast, now, out, shot.eye());
        CampView.ghost(List.of());
        CampView.more(this::things);
    }

    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    /** The player's banners, and the crates of what would be taken. */
    private void things(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard == null || minecraft == null || minecraft.level == null) return;
        BlockState crate = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        for (double[] at : TakenSquare.BANNERS) banner(pose, cam, buffers, floor(at), yard.dir(), msg.colour());
        if (goods(picked) <= 0 && money(picked) <= 0) return;
        int light = begin(pose, cam, floor(TakenSquare.GOODS), yard.dir());
        double size = TakenSquare.CRATE;
        for (double[] c : TakenSquare.crates(picked.share)) block(pose, buffers, light, crate, c[0] - size / 2, c[1] * size, c[2] - size / 2, size, size, size);
        pose.popPose();
    }

    // ---- what is seen ------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, getTitle().getString(), false);
        f.say(Component.literal(Tidepool.tr("taken.what")), EDGE, titleY() + 15, SOFT, 0);
        does(f);
        for (Standing s : standing) if (s.id().equals("governor")) tag(s.feet().add(0, s.tall() + 0.3, 0), msg.chief(), WHITE, "", SOFT, false, "");
        int money = money(picked);
        long goods = goods(picked);
        if (yard != null && (money > 0 || goods > 0))
            tag(floor(TakenSquare.GOODS).add(0, 2 * TakenSquare.CRATE + 0.2, 0), goods <= 0 ? Tidepool.money(money) : (money > 0 ? Tidepool.money(money) + ", " : "") + Tidepool.tr("taken.goods", Tidepool.number((int) goods)), GOLD, Tidepool.tr("taken.would"), SOFT, false, "");
        List<Said> says = lines("\u201C" + Tidepool.tr("taken.says") + "\u201D", w - 2 * EDGE - 12).stream().map(s -> new Said(s, WHITE)).toList();
        aloud(f, says, 0, says.size());
    }

    /** Names keep off what the governor says. */
    @Override
    double low() { return wordsY() - 26; }
}

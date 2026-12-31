package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What a colony builds next (picture 5, docs/colonies.md): the chosen building stands see-through on the plot where it does the most, with what each kind
 * is for, only the numbers that change, and the price. The gold button has the colonists raise it there.
 */
public final class ColonyBuildScreen extends ColonyViewScreen {
    private static String last = TownBuilding.WORKSHOP.id;

    private String picked;
    private List<GhostBlocks.Ghost> ghost = List.of();

    ColonyBuildScreen(CompoundTag data) {
        super(data, tr("build.title"));
        picked = last;
    }

    private List<CompoundTag> choices() { return data.getList("Choices", Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag) t).toList(); }

    private CompoundTag choice() { return choices().stream().filter(c -> c.getString("Kind").equals(picked)).findFirst().orElseGet(CompoundTag::new); }

    private static BlockPos origin(CompoundTag c) { return BlockPos.of(c.getLong("Origin")); }

    @Override
    void told(CompoundTag now) {
        ghost = List.of();
        super.told(now);
    }

    // ---- what can be chosen ------------------------------------------------------------------------------------------

    @Override
    List<String> ids() { return choices().stream().map(c -> c.getString("Kind")).toList(); }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (id.equals(picked)) return;
        last = picked = id;
        ghost = List.of();
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ids().get(Math.floorMod(ids().indexOf(picked) + by, ids().size()))); }

    @Override
    List<BlockPos> seen() {
        List<BlockPos> out = new ArrayList<>(built().stream().map(Built::at).toList());
        for (CompoundTag c : choices()) if (c.contains("Origin")) out.add(origin(c));
        return out;
    }

    @Override
    void gather() {
        super.gather();
        CompoundTag c = choice();
        if (ghost.isEmpty() && c.contains("Blueprint")) ghost = Blueprints.get(c.getString("Blueprint")).map(bp -> HutStakePreview.ghosts(bp, origin(c), c.getInt("Turns"), minecraft, false)).orElse(List.of());
        CampView.ghost(ghost);
    }

    @Override
    public void removed() {
        CampView.ghost(List.of());
        super.removed();
    }

    // ---- the buttons -------------------------------------------------------------------------------------------------

    @Override
    double wordsY() { return h - 66; }

    @Override
    double factsY() { return h - 33; }

    @Override
    double shadeY() { return wordsY() - 26; }

    @Override
    void buttons() {
        CompoundTag c = choice();
        FinePress leave = addRenderableWidget(FinePress.word(tr("back"), this::onClose).colour(WHITE));
        leave.at(w - EDGE - leave.wide(), wordsY());
        List<FinePress> row = new ArrayList<>();
        for (String id : ids()) row.add(FinePress.word(tr("name." + id), () -> press(id)).on(() -> picked.equals(id)));
        words(row, w - EDGE - leave.wide() - 13);
        FinePress build = FinePress.gold(tr("build.go", tr("name." + picked)), () -> send("build", picked));
        build.active = c.contains("Origin") && c.getBoolean("Affords") && free() > 0;
        addRenderableWidget(build).at(w - EDGE - build.wide(), factsY() + 7);
        room[0] = room[1] = w - EDGE - build.wide() - 12;
    }

    /** Back to the colony, not out of it. */
    @Override
    public void onClose() {
        data.remove("Choices");
        minecraft.setScreen(new ColonySceneScreen(data));
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        String planet = data.getString("Planet");
        int next = Math.min(TerraRules.Stage.LIVING.ordinal(), stage().ordinal() + 1);
        top(f, free() == 1 ? tr("build.last", planet) : tr("build.places", free(), planet),
                next == stage().ordinal() ? tr("build.most", stage().buildings) : tr("build.level", stage().buildings, stage().title, TerraRules.Stage.of(next).buildings, TerraRules.Stage.of(next).title),
                Tidepool.money(data.getInt("Fund")), tr("build.fund", Tidepool.number((int) Math.min(Integer.MAX_VALUE, data.getLong("Materials")))), SOFT);
        CompoundTag c = choice();
        if (c.contains("Origin") && CampView.here(origin(c))) tag(origin(c).getCenter().add(0, 6.5, 0), tr("name." + picked), GOLD, tr("for." + picked), GOOD, true, "");
        changes(f, c);
        String price = c.getInt("Money") > 0 ? tr("build.costs_money", Tidepool.money(c.getInt("Money")), c.getInt("Materials")) : tr("build.costs", c.getInt("Materials"));
        boolean stands = c.contains("Origin");
        facts(f, Tidepool.tr("voyage.colony.does." + picked), WHITE, !stands ? tr("build.no_ground") : price + (c.getBoolean("Affords") ? "" : " " + tr("build.short")), !stands || !c.getBoolean("Affords") ? BAD : SOFT);
    }

    /** The numbers that change, as they are and as they would be. */
    private void changes(Fine f, CompoundTag c) {
        if (!c.contains("Origin")) return;
        double x = EDGE + 5, y = wordsY() + 17;
        List<Runnable> say = new ArrayList<>();
        double[] at = {x};
        for (String k : new String[]{"ADawn", "Heads", "Defence", "Room", "Carries", "Store"}) {
            int was = k.equals("Room") ? data.getInt("Holds") : data.getInt(k), then = c.getInt(k);
            if (was == then) continue;
            String name = tr("change." + k.toLowerCase(java.util.Locale.ROOT)), from = String.valueOf(was), to = String.valueOf(then);
            double wide = font.width(name) + 5 + font.width(from) + 13 + font.width(to);
            if (at[0] + wide > w - EDGE) break;
            double left = at[0];
            say.add(() -> {
                f.say(Component.literal(name), left, y, SOFT, 0);
                double n = left + font.width(name) + 5;
                f.say(Component.literal(from), n, y, WHITE, 0);
                f.tip(n + font.width(from) + 6.5, y + 4, 0, 2.5, GOLD);
                f.say(Component.literal(to), n + font.width(from) + 13, y, then > was ? GOOD : BAD, 0);
            });
            at[0] += wide + 13;
        }
        if (say.isEmpty()) {
            f.say(Component.literal(tr("change.none")), x, y, SOFT, 0);
            return;
        }
        f.box(EDGE, y - 4, at[0] - 13 + 5 - EDGE, 16, 0x96160F0B);
        say.forEach(Runnable::run);
    }

    void show(String kind) { press(kind); }
}

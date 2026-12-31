package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.KilnPoses;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.KilnBeats;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.View;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.GalaxyLitView;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A town lights the Kiln ({@link KilnBeats}). Its fires burn for good from the moment the server says so, so until each one's second this
 * player's game alone shows it cold.
 */
final class KilnScene implements VoyageScene {
    private final VoyageMoment in;
    /** Whether the fires burnt before, and the colours of the column: gold, or the town's own for one that comes after another. */
    private final boolean burnt, few = VoyageMoment.few();
    private final int hot, mid, turns;
    private final GalaxyLitView above;
    private final List<CreatureEntity> own = new ArrayList<>(), allies = new ArrayList<>();
    private final List<ShipLayout> ships = new ArrayList<>(), gloam = new ArrayList<>();
    /** Which pillars' tops are shown as coal. */
    private final Set<Integer> cold = new HashSet<>();
    private final Vec3 stood;

    private KilnScene(VoyageMoment in) {
        this.in = in;
        CompoundTag extra = in.m.extra();
        burnt = in.m.level() == 1;
        int dye = DyeColor.byName(extra.getString("Dye"), DyeColor.CYAN).getTextureDiffuseColor() & 0xFFFFFF;
        mid = burnt ? dye : Light.GOLD.mid;
        hot = burnt ? GrantLight.mix(dye, 0xFFFFFF, 0.6) : Light.GOLD.hot;
        turns = Math.floorMod(Math.round(-extra.getFloat("Side") / 90), 4);
        above = new GalaxyLitView(extra, dye, few);
        stood = Minecraft.getInstance().player.getEyePosition();
        if (!in.whole) return;
        List<Genome> heroes = genomes(extra, "Heroes"), friends = genomes(extra, "Allies");
        for (int i = 0; i < heroes.size() && i <= KilnBeats.OURS.size(); i++) own.add(stand(heroes.get(i), i == 0 ? KilnBeats.HERO : KilnBeats.OURS.get(i - 1)));
        for (int i = 0; i < friends.size() && i < KilnBeats.ALLIES.size(); i++) allies.add(stand(friends.get(i), KilnBeats.ALLIES.get(i)));
        for (Tag t : extra.getList("Ships", Tag.TAG_STRING)) StarWonView.ship(t.getAsString()).ifPresent(ships::add);
        for (Tag t : extra.getList("Gloam", Tag.TAG_STRING)) StarWonView.ship(t.getAsString()).ifPresent(gloam::add);
    }

    static VoyageScene make(VoyageMoment in) { return new KilnScene(in); }

    private static List<Genome> genomes(CompoundTag t, String key) {
        return t.getList(key, Tag.TAG_COMPOUND).stream().map(x -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, x).result()).flatMap(Optional::stream).toList();
    }

    /** A place of the picture, which has as many quarter turns as bring the viewer to the side the hand is on. */
    private Vec3 turned(double x, double y, double z) {
        for (int i = 0; i < turns; i++) {
            double was = x;
            x = -z;
            z = was;
        }
        return new Vec3(x, y, z);
    }

    private CreatureEntity stand(Genome g, KilnBeats.Spot s) {
        Vec3 p = turned(s.x(), KilnBeats.FLOOR, s.z());
        return in.body(g, in.at[0] + p.x, in.at[1] + p.y, in.at[2] + p.z, s.yaw() + 90 * turns, 1);
    }

    // ---- as it plays ------------------------------------------------------------------------------------------------

    private boolean ground(double t) { return in.whole && t < KilnBeats.ABOVE; }

    @Override
    public View view(double t, float partial) {
        if (!ground(t)) return View.at(new double[]{stood.x, stood.y, stood.z}, new double[]{stood.x, stood.y, stood.z + 1}, 60); // all of it is drawn over
        double[][] e = KilnBeats.eye(t);
        Vec3 hearth = new Vec3(in.at[0], in.at[1] + 1.6, in.at[2]), from = clear(hearth, turned(e[0][0], e[0][1], e[0][2]).add(in.at[0], in.at[1], in.at[2])), to = turned(e[1][0], e[1][1], e[1][2]);
        double cut = 1 - Ease.soft(0, 0.15, Math.abs(t - (KilnBeats.FIRES - 0.2)));
        return View.at(new double[]{from.x, from.y, from.z}, new double[]{in.at[0] + to.x, in.at[1] + to.y, in.at[2] + to.z}, 60)
                .faded(Math.max(cut, Ease.soft(KilnBeats.ABOVE - 0.3, KilnBeats.ABOVE - 0.02, t)), 0);
    }

    /** The view comes in to where nothing stands between it and the hearth: hills may come close to the forge. */
    private Vec3 clear(Vec3 hearth, Vec3 eye) {
        Vec3 out = eye.subtract(hearth).normalize(), past = hearth.add(out.scale(3)); // over the hearth and whoever stands at it
        var hit = in.level.clip(new ClipContext(past, eye, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? eye : hit.getLocation().subtract(out.scale(0.6));
    }

    @Override
    public void tick(double t) {
        for (int i = 0; i < own.size(); i++) own.get(i).staged(i == 0 ? KilnPoses.hero(t) : KilnPoses.stands(i, t));
        for (int i = 0; i < allies.size(); i++) allies.get(i).staged(KilnPoses.stands(i + 3, t));
        above.prepare();
        if (in.whole) {
            for (int i = 0; i < KilnBeats.CAPS.size(); i++) show(i, KilnBeats.cold(i, burnt, t));
            if (in.comes(0.15) || in.comes(1.6)) VoyageMoment.sound(SoundEvents.CAMPFIRE_CRACKLE, 0.7f);
            if (in.comes(KilnBeats.FLAME)) VoyageMoment.sound(SoundEvents.FIRECHARGE_USE, 0.25f);
            if (in.comes(KilnBeats.FIRES - 0.1)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_KILN_PILLARS.get(), 1);
            if (in.comes(KilnBeats.LEANS)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_KILN_COLUMN.get(), 1);
        }
        if (in.comes(KilnBeats.OUT - 0.2)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_GALAXY_LIGHT.get(), 1);
        if (in.comes(in.kind.card)) VoyageMoment.anthem(in.m);
    }

    /** Only on this player's screen: the world itself is left as the server has it. */
    private void show(int cap, boolean coal) {
        int[] c = KilnBeats.CAPS.get(cap);
        BlockPos at = in.m.at().offset(c[0], c[1], c[2]);
        if (coal) {
            if (!in.level.getBlockState(at).is(Voyage.KILN_FIRE.get())) return;
            in.level.setBlock(at, Blocks.COAL_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            cold.add(cap);
        } else if (cold.remove(cap) && in.level.getBlockState(at).is(Blocks.COAL_BLOCK)) in.level.setBlock(at, Voyage.KILN_FIRE.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override
    public double alone() { return in.whole ? 40 : 0; }

    @Override
    public void night() { GrantLight.night(Minecraft.getInstance().renderBuffers().bufferSource(), 0x080410, in.whole ? 0.3 : 0); }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        if (!ground(t)) return;
        double small = Ease.soft(KilnBeats.FLAME, KilnBeats.FLAME + 0.8, t), column = KilnBeats.column(t);
        Vec3 hearth = o.add(0, 1, 0);
        GrantLight.glow(hearth.add(0, 0.3, 0), 1.6 + 1.2 * small + 4 * column, 0xFFB050, (0.5 + 0.04 * Math.sin(t * 11)) * small);
        flame(hearth, 0.3, 1.9, 0xFFE0A0, 0xFF9A30, small, few ? 12 : 34, t, 0);
        // The gold lines of its floor take the light outward.
        for (int d = 0; d < 4; d++) for (int i = 0; i < (few ? 4 : 9); i++) {
            double far = 2 + i * (few ? 1 : 0.45), k = Ease.soft(KilnBeats.FLAME + 0.3 + far * 0.25, KilnBeats.FLAME + 0.9 + far * 0.25, t);
            GrantLight.spark(o.add(d == 0 ? far : d == 1 ? -far : 0, KilnBeats.FLOOR + 0.08, d == 2 ? far : d == 3 ? -far : 0), 0.09, 0xFFE0A0, 0xFFC060, 0.85 * k * (1 - far / 8));
        }
        Vec3 meet = o.add(0, KilnBeats.MEET, 0);
        for (int i = 0; i < KilnBeats.CAPS.size(); i++) {
            int[] c = KilnBeats.CAPS.get(i);
            Vec3 cap = o.add(c[0], c[1] + 1, c[2]);
            double high = KilnBeats.fire(i, burnt, t), since = Ease.soft(KilnBeats.lights(i), KilnBeats.lights(i) + 0.4, t);
            int core = GrantLight.mix(0xFFE0A0, hot, burnt ? since : 0), edge = GrantLight.mix(0xFF9A30, mid, burnt ? since : 0);
            flame(cap, 0.55, 2.4 * high, core, edge, Math.min(1, high * 1.4), few ? 5 : 16, t, i + 1);
            GrantLight.glow(cap.add(0, 0.5, 0), 3.2 * high, edge, 0.5 * Math.min(1, high));
            if (column < 0.01) continue;
            Vec3 to = cap.lerp(meet, column); // it leans in
            GrantLight.line(cap, to, 0.5, mid, 0.22);
            GrantLight.line(cap, to, 0.14, hot, 0.6);
        }
        if (column < 0.01) return;
        Vec3 top = hearth.add(0, 230 * column, 0);
        GrantLight.line(hearth, top, 2.6, mid, 0.3 * column);
        GrantLight.line(hearth, top, 0.95, hot, 0.95 * column);
        GrantLight.glow(meet, 11 * column, mid, 0.5 * column);
        GrantLight.glow(hearth.add(0, 3, 0), 9, mid, 0.35 * column);
        for (int i = 0; i < (few ? 14 : 60); i++) { // sparks go up with it
            double u = (i * 0.618 + t * 0.45) % 1, a = i * 2.4 + t, r = 0.8 + 2.6 * ((i * 0.37) % 1);
            GrantLight.spark(o.add(Math.cos(a) * r, 1 + 34 * u, Math.sin(a) * r), 0.16, hot, mid, 0.85 * column * (1 - u));
        }
    }

    /** Tongues of fire: squares of light that rise, close in and go out. */
    private static void flame(Vec3 at, double wide, double high, int core, int edge, double k, int n, double t, int seed) {
        for (int i = 0; i < n; i++) {
            double u = (i * 0.618 + seed * 0.31 + t * 0.9) % 1, a = i * 2.4 + seed, r = wide * (1 - u) * (0.4 + 0.6 * ((i * 0.37) % 1));
            GrantLight.spark(at.add(Math.cos(a) * r + 0.08 * Math.sin(t * 5 + i), high * u, Math.sin(a) * r), wide * 0.5 * (1 - 0.6 * u), i % 2 == 0 ? core : edge, edge, 0.9 * k * (1 - u * u));
        }
    }

    /** The ships of whoever came along, and the Gloam's far off, with their eyes closed: nothing on them is lit. */
    @Override
    public void solids(Vec3 o, double t) {
        if (!ground(t)) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (int i = 0; i < ships.size() && i < (few ? 2 : KilnBeats.SHIPS.length); i++) hang(ships.get(i), KilnBeats.SHIPS[i], o, t + i, VoyageMoment.light(), buffers);
        if (!gloam.isEmpty()) for (int i = 0; i < (few ? 1 : KilnBeats.GLOAM.length); i++) hang(gloam.get(0), KilnBeats.GLOAM[i], o, 0.4 * t + i, net.minecraft.client.renderer.LightTexture.pack(0, 3), buffers);
    }

    private void hang(ShipLayout ship, double[] at, Vec3 o, double t, int light, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers) {
        Vec3 p = o.add(turned(at[0], at[1] + 0.4 * Math.sin(t * 1.1), at[2]));
        StarWonView.hover(ship, p.x, p.y, p.z, at[3] + 90 * turns, 0, -1, buffers, light);
    }

    @Override
    public void overlay(GuiGraphics g, double t) { if (!ground(t)) above.draw(g, t); }

    @Override
    public void ended() {
        for (int i : List.copyOf(cold)) show(i, false);
        above.close();
    }
}

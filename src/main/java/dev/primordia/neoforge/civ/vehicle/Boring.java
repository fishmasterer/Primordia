package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.SpiceRoot;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.vehicle.BoreRules;
import dev.primordia.core.civ.vehicle.BoreRules.Cell;
import dev.primordia.core.civ.vehicle.BoreRules.Slice;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.home.SpiceRoots;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A boring wagon at work: while its driver holds the jump key it digs the tunnel ahead of it, a slice at a time ({@link BoreRules}).
 * Only a player digs, never a crew, and only natural ground and ore, where they could dig by hand. Every slice asks all of
 * {@link No} first, and nothing is touched when one of them says no.
 */
public final class Boring {
    private Boring() {}

    /** Why it doesn't dig on, in the order asked. The words are {@code civ.bore.<name>}. */
    public enum No {
        OFF, STRANGER, LAND, SIEGE, REFUSED, FLUID, BUILT, DROP, NOTHING, FUEL;

        String key() {
            return "civ.bore." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A no, and what it is about for the message. */
    public record Stop(No no, Object[] about) {
        static Stop of(No no, Object... about) {
            return new Stop(no, about);
        }
    }

    /** A tick with a player at the helm. */
    static void tick(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        if (!p.jumping || v.knockedOut() || v.refitting() || v.aloft()) {
            v.bored = 0;
            return;
        }
        Slice s = next(v, p);
        if (s == null) return; // it drives up first
        boolean looks = v.bored % 10 == 0 && (v.bored > 0 || level.getGameTime() % 10 == 0);
        if (!looks && v.bored == 0) return;
        Optional<Stop> no = looks ? refusal(level, v, p, s, false) : Optional.empty();
        if (no.isEmpty() && open(level, s)) { // through a cave, or out over the ground
            v.slice = s;
            v.bored = 0;
            return;
        }
        if (no.isPresent()) {
            v.bored = 0;
            if (level.getGameTime() % 20 < 10) Notify.bar(p, Notify.Tone.DANGER, no.get().no().key(), no.get().about());
            return;
        }
        if (++v.bored % 10 == 0) {
            Cell c = s.across(s.air() + 1).get(0);
            BlockPos at = new BlockPos(c.x(), c.y(), c.z());
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, solid(level, s)), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 12, 0.9, 0.9, 0.9, 0.05);
            level.playSound(null, at, dev.primordia.neoforge.sound.PrimordiaSounds.BORE_GRIND.get(), SoundSource.BLOCKS, 0.8f, 1f);
        }
        if (v.bored < BoreRules.SLICE_TICKS) return;
        v.bored = 0;
        no = refusal(level, v, p, s, true);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, no.get().no().key(), no.get().about());
            return;
        }
        dig(level, v, p, s);
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.DIG);
        progress(level, v, p, s);
    }

    /** Whether a driver could dig here if they knew how. */
    public static boolean could(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        if (!v.digger() || v.knockedOut() || v.refitting() || v.aloft()) return false;
        Slice s = next(v, p);
        return s != null && !open(level, s) && refusal(level, v, p, s, false).isEmpty();
    }

    private static Slice next(VehicleEntity v, ServerPlayer p) {
        return BoreRules.next(v.slice, v.getX(), v.getZ(), (int) Math.round(v.getY() * 2), BoreRules.Way.of(v.getYRot()), BoreRules.grade(p.getXRot()), v.getBbWidth() / 2, Math.max(v.length()[1], v.getBbWidth() / 2 + 1));
    }

    private static BlockState solid(ServerLevel level, Slice s) {
        for (Cell c : s.open()) {
            BlockState b = level.getBlockState(at(c));
            if (!b.isAir()) return b;
        }
        return Blocks.STONE.defaultBlockState();
    }

    /** Whether there is nothing in it to dig. */
    private static boolean open(ServerLevel level, Slice s) {
        return s.open().stream().allMatch(c -> level.getBlockState(at(c)).isAir());
    }

    private static BlockPos at(Cell c) {
        return new BlockPos(c.x(), c.y(), c.z());
    }

    // ---- the limits -------------------------------------------------------------------------------------------------

    /** Why this slice can't be dug now, or empty. {@code now} asks other mods too, just before it is. */
    static Optional<Stop> refusal(ServerLevel level, VehicleEntity v, ServerPlayer p, Slice s, boolean now) {
        if (!PrimordiaConfig.get(PrimordiaConfig.TUNNEL_BORING)) return Optional.of(Stop.of(No.OFF));
        if (v.keeper() == null || !Owners.uses(p.server, p.getUUID(), v.keeper()) || p.isSpectator() || !p.mayBuild()) return Optional.of(Stop.of(No.STRANGER));
        List<Wellsprings.Site> held = held(level, p);
        // Whoever's the land is, at any depth, whether or not the server guards claims.
        int r = BoreRules.CLEAR_OF_LAND + 1;
        for (int dx = -r; dx <= r; dx += r)
            for (int dz = -r; dz <= r; dz += r) {
                Optional<Claimant> owner = Claims.ownerAt(p.server, level.dimension(), new BlockPos(s.x() + dx, s.air(), s.z() + dz));
                if (owner.isPresent() && !Owners.land(p.server, v.keeper(), owner.get())) return Optional.of(Stop.of(No.LAND, Claims.describe(p.server, owner.get()), BoreRules.CLEAR_OF_LAND));
            }
        if (s.open().stream().anyMatch(c -> !Claims.may(p, level.dimension(), at(c), ClaimAction.BREAK))) return Optional.of(Stop.of(No.REFUSED));
        if (s.open().stream().anyMatch(c -> dev.primordia.neoforge.civ.war.SiegeGround.locked(level, at(c)))) return Optional.of(Stop.of(No.SIEGE));
        if (s.floor() - 2 < level.getMinBuildHeight() || s.top() + 2 >= level.getMaxBuildHeight()) return Optional.of(Stop.of(No.DROP));
        for (Cell c : s.open())
            for (Direction d : Direction.values())
                if (!level.getFluidState(at(c)).isEmpty() || !level.getFluidState(at(c).relative(d)).isEmpty()) return Optional.of(Stop.of(No.FLUID));
        for (Cell c : s.round(BoreRules.CLEAR_OF_BUILT)) {
            BlockPos at = at(c);
            BlockState b = level.getBlockState(at);
            if (!natural(level, at, b) && !caves(held, at, b, SpiceRoot.RAMP_REACH + 2, true)) return Optional.of(Stop.of(No.BUILT, b.getBlock().getName()));
        }
        // Around the slice is all natural by now, so what it cuts is ground, ore or a cave's own wall.
        for (Cell c : s.open()) {
            BlockState b = level.getBlockState(at(c));
            if (!natural(level, at(c), b) && !caves(held, at(c), b, SpiceRoot.SHELL, false)) return Optional.of(Stop.of(No.BUILT, b.getBlock().getName()));
        }
        for (Cell c : s.under()) {
            BlockPos at = at(c);
            if (!level.getBlockState(at).isFaceSturdy(level, at, Direction.UP) && !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return Optional.of(Stop.of(No.DROP));
        }
        // Nothing is built in the open: with nothing to dig it only drives on, over ground as high as it stands on.
        if (s.grade() != 0 && open(level, s)) return Optional.of(Stop.of(No.NOTHING));
        if (v.coal <= 0 && !p.hasInfiniteMaterials() && find(v, x -> x.is(ItemTags.COALS)) < 0) return Optional.of(Stop.of(No.FUEL));
        if (now) for (Cell c : s.open()) {
            BlockPos at = at(c);
            BlockState b = level.getBlockState(at);
            if (b.isAir()) continue;
            if (!level.mayInteract(p, at) || CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, at, b).isCanceled()) return Optional.of(Stop.of(No.REFUSED));
        }
        return Optional.empty();
    }

    /** The wellsprings the driver's town holds in this world. */
    private static List<Wellsprings.Site> held(ServerLevel level, ServerPlayer p) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null) return List.of();
        String dim = level.dimension().location().toString();
        return WellspringWorld.Data.get(level.getServer()).all().stream().filter(s -> s.state() == Wellsprings.State.TOWN && t.id().equals(s.who()) && s.dim().equals(dim)).toList();
    }

    /** Ground no spice cave is dug in, but a bore gets through: of other worlds, and ice. */
    private static final TagKey<Block> DIGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "bore_digs"));

    /** Ground, ore, air and wild plants. Terracotta is ground only in the badlands: anywhere else somebody laid it. */
    private static boolean natural(ServerLevel level, BlockPos at, BlockState b) {
        return SpiceRoots.gives(b) || b.is(Tags.Blocks.ORES) || b.is(DIGS) || b.is(BlockTags.TERRACOTTA) && level.getBiome(at).is(BiomeTags.IS_BADLANDS);
    }

    /** Whether a block is part of the cave under one of the town's own wellsprings, or with {@code ramp} of the ramp round it, so that a tunnel can get in. */
    private static boolean caves(List<Wellsprings.Site> held, BlockPos at, BlockState b, int reach, boolean ramp) {
        if (!(b.is(Blocks.SHROOMLIGHT) || b.is(Blocks.ORANGE_TERRACOTTA) || b.is(Blocks.YELLOW_TERRACOTTA) || ramp && (b.is(Blocks.SPRUCE_PLANKS) || b.is(Blocks.SPRUCE_SLAB)))) return false;
        for (Wellsprings.Site s : held) {
            int off = Math.max(Math.abs(at.getX() - s.x()), Math.abs(at.getZ() - s.z()));
            boolean spruce = b.is(Blocks.SPRUCE_PLANKS) || b.is(Blocks.SPRUCE_SLAB);
            if (spruce && (s.root().cut() <= 0 || off < SpiceRoot.RING - 2 || off > SpiceRoot.RAMP_REACH + 1)) continue; // not of its ramp
            if (s.root().open() && Math.abs(at.getX() - s.x()) <= reach && Math.abs(at.getZ() - s.z()) <= reach && at.getY() >= s.root().y() - 1
                    && (ramp || at.getY() <= s.root().y() + SpiceRoot.TALL)) return true;
        }
        return false;
    }

    // ---- the digging ------------------------------------------------------------------------------------------------

    private static void dig(ServerLevel level, VehicleEntity v, ServerPlayer p, Slice s) {
        boolean cut = false;
        List<ItemStack> ore = new ArrayList<>();
        for (Cell c : s.open()) {
            BlockPos at = at(c);
            BlockState b = level.getBlockState(at);
            if (b.isAir()) continue;
            if (b.is(Tags.Blocks.ORES) || b.is(Blocks.RAW_IRON_BLOCK) || b.is(Blocks.RAW_COPPER_BLOCK)) ore.addAll(Block.getDrops(b, level, at, level.getBlockEntity(at), p, new ItemStack(Items.IRON_PICKAXE)));
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            cut = true;
        }
        Cell mid = s.across(s.air() + 1).get(0);
        if (cut) level.playSound(null, at(mid), dev.primordia.neoforge.sound.PrimordiaSounds.BORE_FALL.get(), SoundSource.BLOCKS, 1f, 1f);
        for (ItemStack i : ore) {
            ItemStack left = put(v, i);
            if (!left.isEmpty()) Block.popResource(level, at(mid), left);
        }
        // What would fall in from over it is held up.
        for (Cell c : s.across(s.top() + 1)) if (level.getBlockState(at(c)).getBlock() instanceof FallingBlock) level.setBlock(at(c), Blocks.TUFF.defaultBlockState(), 3);
        for (Cell c : s.under()) if (!level.getBlockState(at(c)).isFaceSturdy(level, at(c), Direction.UP)) level.setBlock(at(c), Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
        boolean rail = find(v, x -> x.is(Items.RAIL)) >= 0;
        if (s.slab()) for (Cell c : s.across(s.floor())) if (!(rail && c.x() == s.x() && c.z() == s.z())) level.setBlock(at(c), Blocks.SPRUCE_SLAB.defaultBlockState(), 3);
        if (rail) lay(level, v, s);
        if (cut && BoreRules.lit(s)) light(level, v, s);
        if (cut) {
            if (v.coal <= 0) {
                int slot = find(v, x -> x.is(ItemTags.COALS));
                if (slot >= 0) v.hold().removeItem(slot, 1);
                v.coal = slot >= 0 ? BoreRules.A_COAL : 1; // a creative driver needs none
            }
            v.coal--;
        }
        v.slice = s;
    }

    /** A torch from the hold on one of its walls. */
    private static void light(ServerLevel level, VehicleEntity v, Slice s) {
        int slot = find(v, x -> x.is(Items.TORCH) || x.is(Items.SOUL_TORCH));
        if (slot < 0) return;
        Block torch = v.hold().getItem(slot).is(Items.TORCH) ? Blocks.WALL_TORCH : Blocks.SOUL_WALL_TORCH;
        List<Cell> row = s.across(s.air() + 1);
        for (int i = 1; i < row.size(); i++) {
            BlockPos at = at(row.get(i));
            Direction in = Direction.getNearest(row.get(0).x() - at.getX(), 0, row.get(0).z() - at.getZ());
            BlockState b = torch.defaultBlockState().setValue(WallTorchBlock.FACING, in);
            if (!level.getBlockState(at).isAir() || !b.canSurvive(level, at)) continue;
            level.setBlock(at, b, 3);
            v.hold().removeItem(slot, 1);
            return;
        }
    }

    /** A rail down the middle. Its shape is set after the game has joined it to its neighbours, and so is the one's before it. */
    private static void lay(ServerLevel level, VehicleEntity v, Slice s) {
        BlockPos at = new BlockPos(s.x(), BoreRules.railY(s), s.z());
        v.hold().removeItem(find(v, x -> x.is(Items.RAIL)), 1);
        level.setBlock(at, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape(s)), 3);
        shaped(level, at, shape(s));
        Slice was = v.slice;
        if (was != null && was.next(s.grade()).equals(s)) shaped(level, new BlockPos(was.x(), BoreRules.railY(was), was.z()), shape(was));
    }

    private static void shaped(ServerLevel level, BlockPos at, RailShape shape) {
        BlockState b = level.getBlockState(at);
        if (b.is(Blocks.RAIL) && b.getValue(RailBlock.SHAPE) != shape) level.setBlock(at, b.setValue(RailBlock.SHAPE, shape), 2);
    }

    private static RailShape shape(Slice s) {
        int up = BoreRules.climbs(s);
        if (up == 0) return s.way().dx != 0 ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        int x = s.way().dx * up, z = s.way().dz * up;
        return x > 0 ? RailShape.ASCENDING_EAST : x < 0 ? RailShape.ASCENDING_WEST : z > 0 ? RailShape.ASCENDING_SOUTH : RailShape.ASCENDING_NORTH;
    }

    static int find(VehicleEntity v, java.util.function.Predicate<ItemStack> is) {
        for (int i = 0; i < v.holdSlots(); i++) if (is.test(v.hold().getItem(i))) return i;
        return -1;
    }

    /** Puts a stack in the hold, and returns what has no room. */
    static ItemStack put(VehicleEntity v, ItemStack in) {
        ItemStack left = in.copy();
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < v.holdSlots() && !left.isEmpty(); i++) {
                ItemStack has = v.hold().getItem(i);
                if (pass == 0 && ItemStack.isSameItemSameComponents(has, left)) {
                    int n = Math.min(left.getCount(), has.getMaxStackSize() - has.getCount());
                    has.grow(n);
                    left.shrink(n);
                } else if (pass == 1 && has.isEmpty()) {
                    v.hold().setItem(i, left.copy());
                    left = ItemStack.EMPTY;
                }
            }
        v.hold().setChanged();
        return left;
    }

    /** Where the nearest cave is from here, above the hotbar. */
    private static void progress(ServerLevel level, VehicleEntity v, ServerPlayer p, Slice s) {
        Wellsprings.Site w = held(level, p).stream().filter(x -> x.root().open() && x.distanceTo(s.x(), s.z()) <= BoreRules.TELLS_OF_WELL).min(java.util.Comparator.comparingDouble(x -> x.distanceTo(s.x(), s.z()))).orElse(null);
        int coal = v.coal;
        for (int i = 0; i < v.holdSlots(); i++) if (v.hold().getItem(i).is(ItemTags.COALS)) coal += v.hold().getItem(i).getCount() * BoreRules.A_COAL;
        if (w == null) Notify.bar(p, Notify.Tone.HINT, "civ.bore.going", coal);
        else {
            int down = s.air() - w.root().y();
            Component side = Notify.text("civ.bore.side." + Direction.getNearest(w.x() - s.x(), 0, w.z() - s.z()).getName());
            Notify.bar(p, Notify.Tone.HINT, down > 0 ? "civ.bore.cave_below" : down < 0 ? "civ.bore.cave_above" : "civ.bore.cave_level", (int) w.distanceTo(s.x(), s.z()), side, Math.abs(down), coal);
        }
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** Digs the slice ahead at once, or says why not. */
    public static Optional<No> forTestsDig(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        Slice s = next(v, p);
        if (s == null) return Optional.empty();
        Optional<Stop> no = refusal(level, v, p, s, true);
        if (no.isEmpty() && open(level, s)) v.slice = s;
        else if (no.isEmpty()) dig(level, v, p, s);
        return no.map(Stop::no);
    }
}

package dev.primordia.neoforge.tribe;

import dev.primordia.core.companion.Order;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.DwellSearch;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.SkipToTribe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.Optional;
import java.util.Set;

/**
 * A player's tribe on the sea floor (docs/low-tribes.md). Its camp is one like any other, with water where a land camp has
 * air ({@link CampGround#wet}): its people swim, a warm vent stands in for the campfire and its huts are of coral and shell
 * ({@link dev.primordia.core.tribe.ReefHut}).
 */
public final class SeaCamp {
    private SeaCamp() {}

    static void register() { WorldClock.every(20, SeaCamp::tick); }

    /** Whether this tribe's Totem stands in the sea. */
    public static boolean at(ServerLevel level, Tribe t) { return CampGround.wet(level, Tribes.totemPos(t)); }

    /** Whether {@code c} can breathe at this tribe's camp. */
    static boolean lives(ServerLevel level, Tribe t, CreatureEntity c) { return !at(level, t) || c.elements().canLiveAt(Dwelling.WATER); }

    /** Whether this player's tribe, or the one they would found, can live there: kin hatch with the chief's body, and are born to the sea if the chief was. */
    static boolean may(ServerPlayer p) {
        Optional<Tribe> led = Tribes.ledBy(p);
        Set<String> body = led.map(t -> t.copy().abilityTags()).orElseGet(() -> Forms.abilities(p));
        if (!(PlayerElements.on() ? new Elements.Body(Forms.get(p).born(), body).canStay(Dwelling.WATER) : body.contains(Abilities.SWIM))) return false;
        boolean[] all = {true};
        led.ifPresent(t -> Tribes.members(p.serverLevel(), t, c -> all[0] &= c.elements().canLiveAt(Dwelling.WATER)));
        return all[0];
    }

    public static final String NO_SEA = "No sea floor with room for a camp near here";

    /** For trying it (op command): the player founds a tribe on the nearest sea floor with room for one. Why not, or "" once it stands. */
    public static String foundFor(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Optional<BlockPos> bed = DwellSearch.nearest(level, Dwelling.WATER, DwellSites.Need.CAMP, p.getBlockX(), p.getBlockZ());
        if (bed.isEmpty()) return NO_SEA;
        if (SkipToTribe.prepare(p) == 0) return "You lead a tribe already";
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(bed.get().getX(), level.getSeaLevel(), bed.get().getZ());
        level.getChunk(at);
        while (at.getY() > level.getMinBuildHeight() && CampGround.clear(level, at, true)) at.move(0, -1, 0);
        BlockPos nest = at.above().immutable();
        if (!level.getFluidState(nest.above(4)).is(FluidTags.WATER)) return "The sea is too shallow at " + nest.toShortString();
        Forms.get(p).genome().filter(g -> !Forms.abilities(p).contains(Abilities.GILLS))
                .ifPresent(g -> Forms.set(p, PartDataLoader.INSTANCE.get("primordia:gill_slits").map(part -> GenomeEdits.addPart(g, part))));
        p.teleportTo(level, nest.getX() + 0.5, nest.getY() + 1, nest.getZ() + 3.5, 180, 0);
        level.setBlockAndUpdate(nest, Primordia.NEST.get().defaultBlockState().setValue(NestBlock.WATERLOGGED, true));
        if (level.getBlockEntity(nest) instanceof NestBlockEntity n) {
            n.claim(p);
            Nests.setHome(p, n);
            n.lookRound();
        }
        level.setBlockAndUpdate(nest.above(), Primordia.TOTEM.get().defaultBlockState());
        level.setBlockAndUpdate(nest.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        if (!(level.getBlockEntity(nest.above()) instanceof TotemBlockEntity totem)) return "The Totem doesn't stand";
        totem.setPlacer(p.getUUID());
        Optional<String> no = Tribes.foundingRefusal(p, totem).map(r -> Tribes.refusal(r, dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(p.server)).getString());
        if (no.isPresent()) return no.get();
        return Tribes.found(p, totem, "").isPresent() ? "" : "It could not be founded";
    }

    /** Its people swim like ones born to the water for as long as their camp is there. */
    static void tick(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            if (level == null || !level.isLoaded(Tribes.totemPos(t))) continue;
            boolean sea = at(level, t);
            Tribes.members(level, t, c -> { if (c.order() != Order.NEST) c.setReefHome(sea); });
        }
    }

    // ---- the hearth ---------------------------------------------------------------------------------------------

    /** Whether water that rises warm from the ground under {@code p} makes it a hearth. */
    static boolean hearth(ServerLevel level, BlockPos p) { return level.getBlockState(p.below()).is(Blocks.MAGMA_BLOCK); }

    /** Opens a vent in the seabed under {@code p}, if there is natural ground there and room to gather round. */
    static boolean open(ServerLevel level, BlockPos p) {
        BlockState bed = level.getBlockState(p.below());
        if (!CampGround.clear(level, p, true) || !CampGround.clear(level, p.above(), true) || !bed.isFaceSturdy(level, p.below(), Direction.UP)
                || !(bed.is(BlockTags.SAND) || bed.is(BlockTags.DIRT) || bed.is(BlockTags.BASE_STONE_OVERWORLD) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.CLAY) || bed.is(Blocks.SANDSTONE))) return false;
        level.setBlock(p.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        return true;
    }
}

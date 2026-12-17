package dev.primordia.neoforge.remains;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.remains.Keepsakes;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.StudyLadders;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

/** Hands out Keepsakes and records them in the journal's body outline (creature loot, step 2). */
public final class KeepsakeGrants {
    private KeepsakeGrants() {}

    /** The pieces this player holds for a species, by base part id. */
    public static Map<String, String> pieces(ServerPlayer p, String species) {
        var r = Journals.get(p).species().get(species);
        return r == null ? Map.of() : r.pieces();
    }

    /** Gives {@code p} a Keepsake of {@code partId} from a body of design {@code g}, into the inventory or at their feet. */
    public static ItemStack give(ServerPlayer p, Genome g, String partId, Keepsakes.Stamp stamp) {
        return give(p, g, partId, stamp, dev.primordia.core.remains.RemainsRules.Rank.ORDINARY);
    }

    /** As {@link #give(ServerPlayer, Genome, String, Keepsakes.Stamp)}, from a creature of this rank. */
    public static ItemStack give(ServerPlayer p, Genome g, String partId, Keepsakes.Stamp stamp, dev.primordia.core.remains.RemainsRules.Rank rank) {
        // No day on the item (-1), so pieces of the same kind stack; the journal keeps the day it was first held.
        var data = new KeepsakeItem.Data(PartTiers.baseOf(partId), g.id().toString(), g.name(),
                -1, stamp.id(), rank.name().toLowerCase(java.util.Locale.ROOT));
        boolean held = pieces(p, data.species()).containsKey(data.part());
        if (!Keepsakes.givesItem(held, rank)) return ItemStack.EMPTY;
        ItemStack stack = KeepsakeItem.of(data);
        record(p, data, g);
        p.displayClientMessage(Notify.text("remains.keepsake.got",
                Keepsakes.title(Progression.prettyPart(data.part()), data.speciesName()), stamp.title).withStyle(ChatFormatting.GOLD), false);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.2f);
        ItemStack copy = stack.copy();
        if (!p.getInventory().add(stack)) p.drop(stack, false);
        return copy;
    }

    /** A befriended creature sheds a piece for {@code p}: one they lack if it has one. Empty if its body is unknown. */
    public static Optional<ItemStack> shed(ServerPlayer p, CreatureEntity c) {
        Genome g = c.genome().orElse(null);
        if (g == null || !dev.primordia.neoforge.form.Forms.isEvolved(p)) return Optional.empty();
        var part = Keepsakes.pickShed(g, pieces(p, g.id().toString()), new java.util.Random(c.getRandom().nextLong()));
        return part.map(id -> giveGiven(p, g, id));
    }

    /**
     * Gives a Given piece (shed, moult or nest gift) and the vanilla items that come with it, so befriending keeps up
     * with hunting ({@link Keepsakes#GIVEN_ITEM_ROLLS}).
     */
    public static ItemStack giveGiven(ServerPlayer p, Genome g, String partId) {
        ItemStack out = give(p, g, partId, Keepsakes.Stamp.GIVEN);
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(partId).orElse(null);
        if (def == null) return out;
        for (var d : Keepsakes.givenDrops(def, new java.util.Random(p.getRandom().nextLong()))) {
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.tryParse(d.item()));
            item.ifPresent(i -> {
                ItemStack s = new ItemStack(i, d.count());
                if (!p.getInventory().add(s)) p.drop(s, false);
            });
        }
        return out;
    }

    /**
     * Records a piece in the journal and pays "Know its body" once the outline is complete. {@code body} is the
     * species' design if at hand, else it is looked up. Returns true if the piece was new to the outline.
     */
    public static boolean record(ServerPlayer p, KeepsakeItem.Data d, Genome body) {
        boolean fresh = !pieces(p, d.species()).containsKey(d.part());
        if (fresh) Journals.update(p, j -> j.keepsake(d.species(), d.speciesName(), dev.primordia.neoforge.clock.WorldClock.day(p.server), d.part(), d.stamp()));
        Genome g = body != null ? body : dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).find(d.species())
                .map(dev.primordia.core.species.Species::body).orElse(null);
        if (g != null && Keepsakes.complete(Keepsakes.outline(g), pieces(p, d.species())))
            StudyLadders.reach(p, d.species(), d.speciesName(), StudyLadder.Rung.KNOW_BODY);
        return fresh;
    }
}

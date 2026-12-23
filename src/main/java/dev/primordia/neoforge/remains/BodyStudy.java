package dev.primordia.neoforge.remains;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.remains.BodyPieces;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.StudyLadders;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Random;

/**
 * Fills the journal's body outline for each species (creature loot, step 2). A piece you take or are given goes straight
 * into the journal. It is never an item: Sky asked for creature-part items to be removed, so don't add one back.
 */
public final class BodyStudy {
    private BodyStudy() {}

    /** The pieces this player knows of a species, by base part id. */
    public static Map<String, String> pieces(ServerPlayer p, String species) {
        var r = Journals.get(p).species().get(species);
        return r == null ? Map.of() : r.pieces();
    }

    /**
     * Records {@code partId} of a body of design {@code g} in the journal, and pays "Know its body" once every part is
     * known. Returns true if the piece was new.
     */
    public static boolean learn(ServerPlayer p, Genome g, String partId, BodyPieces.Stamp stamp) {
        String species = g.id().toString(), part = PartTiers.baseOf(partId);
        boolean fresh = !pieces(p, species).containsKey(part);
        if (fresh) {
            Journals.update(p, j -> j.piece(species, g.name(), WorldClock.day(p.server), part, stamp.id()));
            p.displayClientMessage(Notify.text("remains.piece.learned",
                    BodyPieces.title(Progression.prettyPart(part), g.name()), stamp.title).withStyle(ChatFormatting.GOLD), false);
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        if (BodyPieces.complete(BodyPieces.outline(g), pieces(p, species)))
            StudyLadders.reach(p, species, g.name(), StudyLadder.Rung.KNOW_BODY);
        return fresh;
    }

    /** A befriended creature lets {@code p} learn a part of it: one they don't know if it has one. */
    public static void shed(ServerPlayer p, CreatureEntity c) {
        Genome g = c.genome().orElse(null);
        if (g == null || !Forms.isEvolved(p)) return;
        BodyPieces.pickShed(g, pieces(p, g.id().toString()), new Random(c.getRandom().nextLong())).ifPresent(id -> given(p, g, id));
    }

    /**
     * A Given piece (shed, moult or nest gift): recorded in the journal, with the vanilla items that come with it, so
     * befriending keeps up with hunting ({@link BodyPieces#GIVEN_ITEM_ROLLS}).
     */
    public static void given(ServerPlayer p, Genome g, String partId) {
        learn(p, g, partId, BodyPieces.Stamp.GIVEN);
        var def = PartDataLoader.INSTANCE.get(partId).orElse(null);
        if (def == null) return;
        for (RemainsRules.Drop d : BodyPieces.givenDrops(def, new Random(p.getRandom().nextLong()))) {
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(d.item())).ifPresent(i -> {
                ItemStack s = new ItemStack(i, d.count());
                if (!p.getInventory().add(s)) p.drop(s, false);
            });
        }
    }
}

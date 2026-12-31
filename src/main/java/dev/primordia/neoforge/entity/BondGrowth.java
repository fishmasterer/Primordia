package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BondParts;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.GrowPartPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The parts a companion grows from its bond ({@link BondParts}). It keeps count of them in its persistent data, so that one with a high
 * bond from before this has all its picks waiting, and nobody can pick twice for one tier.
 */
public final class BondGrowth {
    private BondGrowth() {}

    private static final String KEY = "PrimordiaGrown";

    public static List<String> grown(CompoundTag data) {
        List<String> out = new ArrayList<>();
        for (Tag t : data.getList(KEY, Tag.TAG_STRING)) out.add(t.getAsString());
        return out;
    }

    /** The parts it can choose from now; empty when it has no pick, or nothing more to grow. */
    public static List<String> offer(CreatureEntity c) {
        List<String> grown = grown(c.getPersistentData());
        if (!c.isTame() || c.groupOwner().isPresent() && !companionOfTribe(c) || c.genome().isEmpty() || c.isBaby() || BondParts.owed(c.bond.tier(), grown.size()) == 0) return List.of();
        return BondParts.offer(c.genome().get(), grown, PartDataLoader.INSTANCE, c.getUUID().getLeastSignificantBits());
    }

    /** One of its owner's friends who joined their tribe grows on with its bond. Kin have the bodies designed for them. */
    private static boolean companionOfTribe(CreatureEntity c) {
        return dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).flatMap(t -> t.find(c.getUUID())).filter(m -> !m.kin()).isPresent();
    }

    /** Shows its owner the choice. False if there is none. */
    public static boolean show(ServerPlayer p, CreatureEntity c) {
        if (!mayPick(p, c)) return false;
        List<String> offer = offer(c);
        String land = c.level().getBiome(c.blockPosition()).unwrapKey().map(k -> dev.primordia.core.nest.Box.land(k.location().getPath())).orElse("");
        return !offer.isEmpty() && Net.send(p, new GrowPartPayload.Offer(c.getUUID(), c.getName().getString(), grown(c.getPersistentData()).size() + 1, land, c.genome().get(), offer));
    }

    /** Whether {@link #show} has something to show. */
    public static boolean mayShow(ServerPlayer p, CreatureEntity c) { return mayPick(p, c) && !offer(c).isEmpty(); }

    private static boolean mayPick(ServerPlayer p, CreatureEntity c) {
        return c.isAlive() && c.isTame() && c.isOwnedBy(p) && !c.isDowned() && !c.arenaCopy() && c.distanceToSqr(p) < 48 * 48;
    }

    /** Its owner's pick. */
    public static boolean pick(ServerPlayer p, UUID id, String part) {
        if (!(p.serverLevel().getEntity(id) instanceof CreatureEntity c) || !mayPick(p, c)) return false;
        if (part.isEmpty()) return show(p, c);
        if (!offer(c).contains(part)) return false;
        Genome body = c.genome().orElseThrow();
        var def = PartDataLoader.INSTANCE.get(part).orElseThrow();
        ListTag all = c.getPersistentData().getList(KEY, Tag.TAG_STRING);
        all.add(StringTag.valueOf(part));
        c.getPersistentData().put(KEY, all);
        float share = c.getHealth() / Math.max(1, c.getMaxHealth());
        c.setGenome(GenomeEdits.addPart(body, def));
        c.setHealth(share * c.getMaxHealth());
        c.playSound(PrimordiaSounds.MILESTONE.get(), 0.8f, 1.1f);
        if (c.level() instanceof ServerLevel sl) sl.sendParticles(dev.primordia.neoforge.Motes.BOND.type(), c.getX(), c.getY() + c.getBbHeight() * 0.7, c.getZ(), 10, 0.5, 0.4, 0.5, 0);
        Notify.event(p, "pack", c.genome(), "entity.bonds.grew", c.getName().getString(), dev.primordia.neoforge.progress.Progression.prettyPart(part));
        show(p, c); // an old friend may have more to choose
        return true;
    }

    /** What its young take after: neither what its bond gave it, nor what the land gave its egg, nor an alpha's coat. */
    public static Optional<Genome> born(CreatureEntity c) {
        return c.genome().map(g -> dev.primordia.neoforge.breeding.LandGifts.born(c.getPersistentData(), BondParts.without(c.uncoated(g), grown(c.getPersistentData()))));
    }

    /** Tells its owner once that it has something to choose. */
    static void remind(CreatureEntity c, ServerPlayer owner) {
        if (c.bond.toldToGrow || offer(c).isEmpty()) return;
        c.bond.toldToGrow = true;
        Notify.news(owner, Notify.Tone.NEWS, "entity.bonds.choose_part", c.getName().getString());
    }
}

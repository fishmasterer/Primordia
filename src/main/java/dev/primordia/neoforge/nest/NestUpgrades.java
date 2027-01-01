package dev.primordia.neoforge.nest;

import dev.primordia.core.journal.Chronicle;
import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.journal.PartFind;
import dev.primordia.core.nest.NestGrowth;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Buying Nest levels and choosing the home Nest (Nest levels design, step 2). The rules are in {@link NestLevels};
 * this checks the player's inventory and DNA and pays. Creative mode pays the same, as with DNA.
 */
public final class NestUpgrades {
    private NestUpgrades() {}

    /** Why {@code nest} can't go up a level for {@code p} now (a {@code primordia.ui.} key), or "". */
    public static String refusal(ServerPlayer p, NestBlockEntity nest) {
        if (!nest.isOwner(p)) return "nest.level.not_owner";
        int level = nest.nestLevel();
        boolean home = Nests.isHome(p, nest) || !Nests.hasHome(p);
        int homeLevel = home ? NestLevels.MAX + 1 : Math.max(1, Nests.homeLevel(p));
        EvolutionData evo = Evolution.get(p);
        boolean items = level < NestLevels.MAX && hasItems(p, NestLevels.items(level + 1, nest.place()));
        return NestLevels.refusal(level, evo.level(), home, homeLevel, goals(p, nest).stream().allMatch(NestGrowth.Goal::met), evo.dna(), items);
    }

    /** What the Nest must have done before its next level. A camp has none: its creatures are the tribe's. */
    public static List<NestGrowth.Goal> goals(ServerPlayer p, NestBlockEntity nest) {
        if (nest.isCamp() || nest.owner() == null) return List.of();
        NestYard y = nest.yard();
        return NestGrowth.goals(nest.nestLevel() + 1, deeds(p, nest), new NestGrowth.Home(NestCare.look(nest), y.raidsHeld, y.guardNights, y.hatched, y.leadsFollowed));
    }

    /**
     * What {@code p} has done as a creature, from their journal. Fossils, migrations and friends born to a role are
     * counted since these goals came; before that a part found in a Fossil counts as one dug, and a friend they still have
     * counts if it is born to its role.
     */
    static NestGrowth.Deeds deeds(ServerPlayer p, NestBlockEntity nest) {
        var journal = dev.primordia.neoforge.data.Journals.get(p);
        var species = journal.species().values();
        var tallies = journal.extras().tallies();
        int fossilParts = (int) journal.parts().values().stream().filter(f -> f == PartFind.FOSSIL).count();
        boolean born = tallies.getOrDefault(JournalExtras.BORN_FRIENDS, 0) > 0
                || CreatureMoves.rows(p, nest).stream().anyMatch(r -> r.ratings().values().stream().anyMatch(x -> x.pips() >= NestGrowth.BORN_TO_IT));
        return new NestGrowth.Deeds(species.stream().mapToInt(r -> r.befriended()).sum(), (int) species.stream().filter(r -> r.befriended() > 0).count(), species.size(),
                (int) journal.chronicle().entries().stream().filter(e -> e.kind() == Chronicle.Kind.BEAST).count(),
                tallies.getOrDefault(JournalExtras.MIGRATIONS, 0), NestLedger.ownedBy(p.server, nest.owner()).size(),
                Math.max(fossilParts, tallies.getOrDefault(JournalExtras.FOSSILS, 0)), born);
    }

    /** {@code p} befriended this creature: noted if its body is born to a role. */
    public static void befriended(ServerPlayer p, dev.primordia.neoforge.entity.CreatureEntity c) {
        if (NestJobs.ratings(c.genome(), java.util.Map.of()).values().stream().anyMatch(r -> r.pips() >= NestGrowth.BORN_TO_IT))
            dev.primordia.neoforge.data.Journals.tally(p, JournalExtras.BORN_FRIENDS);
    }

    /** Buys the next level if it can. Returns the refusal key, or "" when it went up. */
    public static String upgrade(ServerPlayer p, NestBlockEntity nest) {
        if (dev.primordia.neoforge.entity.MovedNest.rise(p, nest)) return ""; // a level it already paid for
        String why = refusal(p, nest);
        if (!why.isEmpty()) return why;
        int next = nest.nestLevel() + 1;
        Optional<EvolutionData> paid = Evolution.get(p).spend(NestLevels.dna(next));
        if (paid.isEmpty()) return "nest.level.dna";
        Evolution.set(p, paid.get());
        for (NestLevels.Cost c : NestLevels.items(next, nest.place())) take(p, matcher(c.item()), c.count());
        nest.setNestLevel(next);
        if (nest.getLevel() != null) nest.getLevel().playSound(null, nest.getBlockPos(), SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.6f, 1.4f);
        Notify.event(p, "creature", "nest.upgrades.level_up", next, nest.residentCapacity(), nest.radius());
        return "";
    }

    /** "Make this my home": the Nest becomes the player's home. Only their own Nest. */
    public static boolean makeHome(ServerPlayer p, NestBlockEntity nest) {
        if (!nest.isOwner(p) || Nests.isHome(p, nest)) return false;
        Nests.setHome(p, nest);
        dev.primordia.neoforge.nest.NestLedger.record(nest);
        Notify.event(p, "creature", "nest.upgrades.new_home");
        return true;
    }

    /** The next level's materials as "count item-id" lines, for the Nest screen. */
    public static List<String> costLines(ServerPlayer p, NestBlockEntity nest) {
        List<String> out = new ArrayList<>();
        if (nest.nestLevel() >= NestLevels.MAX) return out;
        for (NestLevels.Cost c : NestLevels.items(nest.nestLevel() + 1, nest.place())) out.add(c.count() + " " + c.item() + " " + count(p, matcher(c.item())));
        return out;
    }

    private static Predicate<ItemStack> matcher(String id) {
        if (NestLevels.ANY_OF.get(id) instanceof String kind) {
            var tag = ItemTags.create(ResourceLocation.parse(kind));
            return s -> s.is(tag);
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        return s -> s.is(item);
    }

    static boolean hasItems(ServerPlayer p, List<NestLevels.Cost> costs) {
        for (NestLevels.Cost c : costs) if (count(p, matcher(c.item())) < c.count()) return false;
        return true;
    }

    private static int count(ServerPlayer p, Predicate<ItemStack> m) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (m.test(s)) n += s.getCount();
        return n;
    }

    private static void take(ServerPlayer p, Predicate<ItemStack> m, int count) {
        for (ItemStack s : p.getInventory().items) {
            if (count <= 0) return;
            if (!m.test(s)) continue;
            int n = Math.min(count, s.getCount());
            s.shrink(n);
            count -= n;
        }
    }
}

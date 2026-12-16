package dev.primordia.neoforge.progress;

import dev.primordia.core.journal.SpeciesRecord;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.progress.CreatureGoals.Where;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.social.Social;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The Goal Scent (0.17.2): the Migration Scent's compass, kept for good, that leads to the place of your current
 * goal. The goal line said what to do but never where ("Meet a wild species", "Dig fossils"); Spore is weak here
 * too. Every two seconds it points at the first goal on the tracker that has a place: your Nest, the nearest
 * creature of the species you are working on, a species you haven't met, a herd alpha, a fossil, or the apex lair.
 * With no such goal it spins. It is given on reaching the creature stage, and again at your Nest if lost.
 */
public final class GoalScent {
    private GoalScent() {}

    public static final String TAG = "primordia_goal_scent";
    /** Persisted flag: the first scent was given (later ones come quietly). */
    static final String GIVEN = "primordia_goal_scent_given";
    /** How far it smells creatures, and fossils (in chunks). */
    static final double CREATURE_RANGE = 96;
    static final int FOSSIL_CHUNKS = 3;
    /** A replacement is handed over within this many blocks of your home Nest. */
    static final double NEST_RANGE = 8;

    /** Where it leads now: a position and what is there, for the lore. */
    public record Target(BlockPos pos, String what) {}

    public static ItemStack create() {
        ItemStack s = new ItemStack(Items.COMPASS);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("Goal Scent").withStyle(ChatFormatting.AQUA));
        s.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.empty(), false));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        lore(s, "nothing yet");
        return s;
    }

    public static boolean is(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(TAG);
    }

    static void lore(ItemStack s, String what) {
        s.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Leads to: " + what).withStyle(ChatFormatting.GRAY),
                Component.literal("Follows the goal at the top of your screen.").withStyle(ChatFormatting.DARK_GRAY))));
    }

    /** Every two seconds: hand one over if needed, then point every scent you carry at the current goal. */
    public static void tick(ServerPlayer p) {
        if (!LoopGoals.inCreatureStage(p) || !dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        var inv = p.getInventory();
        boolean has = false;
        for (int i = 0; i < inv.getContainerSize() && !has; i++) has = is(inv.getItem(i));
        if (!has) has = maybeGive(p);
        if (!has) return;
        Target t = target(p);
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (is(s)) point(s, p.serverLevel(), t);
        }
    }

    /** The first one comes on its own; a lost one is replaced when you are back at your Nest. */
    static boolean maybeGive(ServerPlayer p) {
        CompoundTag data = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        boolean first = !data.getBoolean(GIVEN);
        if (!first) {
            NestBlockEntity home = Nests.home(p);
            if (home == null || home.getLevel() != p.level()
                    || home.getBlockPos().getCenter().distanceToSqr(p.position()) > NEST_RANGE * NEST_RANGE) return false;
        }
        ItemStack s = create();
        if (!p.getInventory().add(s)) return false;
        data.putBoolean(GIVEN, true);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
        if (first) p.sendSystemMessage(Component.literal("You catch a Goal Scent. ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("Hold it to see which way your next goal lies. If you lose it, your Nest gives you another.")
                        .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    /** Updates one scent, only touching the item when its target really changed (so it doesn't resync for nothing). */
    public static void point(ItemStack s, ServerLevel level, Target t) {
        Optional<GlobalPos> want = t == null ? Optional.empty() : Optional.of(GlobalPos.of(level.dimension(), t.pos()));
        LodestoneTracker now = s.get(DataComponents.LODESTONE_TRACKER);
        boolean moved = now == null || now.target().isPresent() != want.isPresent()
                || (want.isPresent() && (!now.target().get().dimension().equals(want.get().dimension())
                || now.target().get().pos().distSqr(want.get().pos()) > 4));
        if (moved) s.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(want, false));
        String what = t == null ? "nothing yet" : t.what();
        ItemLore lore = s.get(DataComponents.LORE);
        String had = lore == null || lore.lines().isEmpty() ? "" : lore.lines().get(0).getString();
        if (!had.equals("Leads to: " + what)) lore(s, what);
    }

    /** The place of the first goal on the tracker that has one and can be found now, or null. */
    public static Target target(ServerPlayer p) {
        for (CreatureGoals.Goal g : LoopGoals.goals(p)) {
            Target t = targetFor(p, g);
            if (t != null) return t;
        }
        return null;
    }

    public static Target targetFor(ServerPlayer p, CreatureGoals.Goal g) {
        return switch (g.where()) {
            case NONE -> null;
            case NEST -> {
                NestBlockEntity home = Nests.home(p);
                yield home != null && home.getLevel() == p.level() ? new Target(home.getBlockPos(), "your Nest") : null;
            }
            case SPECIES -> {
                String id = speciesId(p, g.subject());
                CreatureEntity c = id == null ? null : nearest(p, x -> id.equals(Social.species(x)));
                yield c == null ? null : new Target(c.blockPosition(), "the " + g.subject());
            }
            case NEW_SPECIES -> {
                var met = Journals.get(p).species();
                CreatureEntity c = nearest(p, x -> !Social.species(x).isEmpty() && !met.containsKey(Social.species(x)));
                yield c == null ? null : new Target(c.blockPosition(), "a species you haven't met");
            }
            case ALPHA -> {
                CreatureEntity c = nearest(p, CreatureEntity::isAlpha);
                yield c == null ? null : new Target(c.blockPosition(), "a herd alpha");
            }
            case FOSSIL -> {
                BlockPos f = nearestFossil(p);
                yield f == null ? null : new Target(f, "a buried fossil");
            }
            case LAIR -> {
                var gl = Evolution.get(p).goals();
                yield gl.hasLair() && p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD
                        ? new Target(new BlockPos(gl.lairX(), p.getBlockY(), gl.lairZ()), "the apex lair") : null;
            }
        };
    }

    static String speciesId(ServerPlayer p, String name) {
        for (var e : Journals.get(p).species().entrySet()) {
            SpeciesRecord r = e.getValue();
            if (Objects.equals(r.name(), name)) return e.getKey();
        }
        return null;
    }

    static CreatureEntity nearest(ServerPlayer p, java.util.function.Predicate<CreatureEntity> want) {
        CreatureEntity best = null;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(CREATURE_RANGE),
                c -> c.isAlive() && !c.isTame() && !c.isApex() && !c.isGiant() && want.test(c))) {
            if (best == null || c.distanceToSqr(p) < best.distanceToSqr(p)) best = c;
        }
        return best;
    }

    /** The nearest Fossil block in loaded chunks around you; only sections whose palette has one are searched. */
    static BlockPos nearestFossil(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var fossil = Primordia.FOSSIL.get();
        int pcx = p.getBlockX() >> 4, pcz = p.getBlockZ() >> 4;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int cx = pcx - FOSSIL_CHUNKS; cx <= pcx + FOSSIL_CHUNKS; cx++) {
            for (int cz = pcz - FOSSIL_CHUNKS; cz <= pcz + FOSSIL_CHUNKS; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                LevelChunkSection[] sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    LevelChunkSection sec = sections[si];
                    if (sec.hasOnlyAir() || !sec.maybeHas(st -> st.is(fossil))) continue;
                    int baseY = level.getSectionYFromSectionIndex(si) << 4;
                    for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                        if (!sec.getBlockState(x, y, z).is(fossil)) continue;
                        BlockPos at = new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z);
                        double d = at.distSqr(p.blockPosition());
                        if (d < bestD) { bestD = d; best = at; }
                    }
                }
            }
        }
        return best;
    }
}

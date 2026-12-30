package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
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
 * The Goal Scent: a pouch of musk you sniff for a rough sense of where your current goal lies. In 0.17.2 it was a
 * glowing lodestone compass that always pointed at the exact spot, which playtesting found too much handholding.
 * Since 0.17.5 it is a plain item you choose to use: a sniff gives only a rough direction relative to you
 * ("ahead and to your left") and a rough distance ("a way off"), with a short drift of scent that way, and then
 * your nose needs a rest. That is closer to Spore's own sniff, and to Breath of the Wild's sensor, which only says
 * whether you are facing the right way. The goal line works without it.
 *
 * <p>It leads to the first goal on the tracker that has a place: your Nest, the species you are working on, a
 * species you haven't met, a herd alpha, a fossil, or the apex lair. It is given on reaching the creature stage,
 * and again at your Nest if lost.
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
        return new ItemStack(Primordia.GOAL_SCENT.get());
    }

    public static boolean is(ItemStack s) {
        return s.is(Primordia.GOAL_SCENT.get());
    }

    /** The 0.17.2 compass, recognised so it can be swapped for the pouch. */
    static boolean isOldCompass(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(TAG);
    }

    /** Every two seconds: swap an old compass for the pouch, and hand one over if needed. */
    public static void tick(ServerPlayer p) {
        if (!LoopGoals.inCreatureStage(p) || !dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        var inv = p.getInventory();
        boolean has = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (isOldCompass(inv.getItem(i))) inv.setItem(i, create());
            has |= is(inv.getItem(i));
        }
        if (!has) maybeGive(p);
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
        if (first) dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("progress.goal_scent.find_goal_scent").withStyle(ChatFormatting.GREEN)
                .append(Notify.text("progress.goal_scent.use_sniff_out_roughly")
                        .withStyle(ChatFormatting.GRAY)));
        return true;
    }

    /** Ticks between sniffs (30 seconds). */
    public static final int COOLDOWN = 30 * 20;
    /** Distances, in blocks, for "close by" and "a way off"; beyond is "far off". */
    static final double NEAR = 32, MID = 128;
    /** The drift of scent strays up to this many degrees either side of the true way. */
    static final float SPREAD = 20;

    /** One sniff: a rough direction and distance in words, and a drift of scent roughly that way. */
    public static void sniff(ServerPlayer p) {
        if (!LoopGoals.inCreatureStage(p) || !dev.primordia.neoforge.form.Forms.isEvolved(p)) {
            p.displayClientMessage(Notify.text("progress.goal_scent.can_t_make_anything"), true);
            return;
        }
        p.getCooldowns().addCooldown(Primordia.GOAL_SCENT.get(), COOLDOWN);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.SCENT.get(), net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.0f);
        Target t = target(p);
        if (t == null) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.goal_scent.sniff_but_nothing_stands");
            return;
        }
        double dx = t.pos().getX() + 0.5 - p.getX(), dz = t.pos().getZ() + 0.5 - p.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        String where = dist < 6 ? "right here" : words(bearing(p.getYRot(), dx, dz)) + ", " + (dist < NEAR ? "close by" : dist < MID ? "a way off" : "far off");
        Notify.bar(p, Notify.Tone.NEWS, "progress.goal_scent.smell", t.what(), where);
        if (dist >= 6) drift(p, Math.atan2(dz, dx) + Math.toRadians((p.getRandom().nextFloat() * 2 - 1) * SPREAD));
    }

    /** Where a target is relative to where you face, in degrees: 0 ahead, 90 right, 180 behind, -90 left. */
    public static double bearing(float yRot, double dx, double dz) {
        double toTarget = Math.toDegrees(Math.atan2(-dx, dz)); // Minecraft yaw: 0 faces +z, 90 faces -x
        return net.minecraft.util.Mth.wrapDegrees(toTarget - yRot);
    }

    /** Eight rough sectors in plain words. */
    public static String words(double rel) {
        int sector = Math.floorMod((int) Math.floor((rel + 22.5) / 45.0), 8);
        return switch (sector) {
            case 0 -> "ahead";
            case 1 -> "ahead and to your right";
            case 2 -> "to your right";
            case 3 -> "behind you, to the right";
            case 4 -> "behind you";
            case 5 -> "behind you, to the left";
            case 6 -> "to your left";
            default -> "ahead and to your left";
        };
    }

    /** A short, faint trail of scent drifting off along {@code angle} (radians, in the x-z plane), seen only by you. */
    static void drift(ServerPlayer p, double angle) {
        double cx = Math.cos(angle), cz = Math.sin(angle);
        for (int i = 1; i <= 6; i++) {
            double d = 1.2 + i * 0.7;
            p.serverLevel().sendParticles(p, dev.primordia.neoforge.Motes.SCENT.type(), false,
                    p.getX() + cx * d, p.getEyeY() - 0.3 + i * 0.05, p.getZ() + cz * d, 2, 0.08, 0.05, 0.08, 0);
        }
    }

    /** Persisted: the species id the player tracks from the journal's catalogue, or absent. */
    static final String TRACKED = "primordia_tracked_species";

    /** Tracks a species the player has met (from the journal), or stops tracking with an empty or unknown id. */
    public static void track(ServerPlayer p, String speciesId) {
        CompoundTag data = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (speciesId == null || speciesId.isEmpty() || !Journals.get(p).hasMet(speciesId)) data.remove(TRACKED);
        else data.putString(TRACKED, speciesId);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
    }

    /** The species the player tracks, or empty. */
    public static String tracked(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getString(TRACKED);
    }

    /** The nearest herd of the tracked species within smelling range, or null. */
    public static Target trackedTarget(ServerPlayer p) {
        String id = tracked(p);
        if (id.isEmpty()) return null;
        CreatureEntity c = nearest(p, x -> id.equals(Social.species(x)));
        if (c == null) return null;
        SpeciesRecord r = Journals.get(p).species().get(id);
        return new Target(c.blockPosition(), "the " + (r == null || r.name().isEmpty() ? c.speciesName() : r.name()));
    }

    /** The place of the tracked species if one is near, else of the first goal on the tracker that has one, or null. */
    public static Target target(ServerPlayer p) {
        var bones = dev.primordia.neoforge.remains.OldBones.nearest(p);
        if (bones != null) return new Target(bones.at().pos(), "your old bones");
        Target t0 = trackedTarget(p);
        if (t0 != null) return t0;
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

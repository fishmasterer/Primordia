package dev.primordia.neoforge.nest;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.nest.MigrationRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Nest migration: a Migration Scent (a pouch that smells of somewhere else and points there like a compass) on reaching levels 2, 3 and 4.
 * Placing a Nest at the site within three days, with half your pack, pays DNA and gives the new Nest more herd
 * room. The old Nest stays as a second Nest; the new one becomes your home and respawn point.
 */
public final class Migrations {
    private Migrations() {}

    /** Marks a Migration Scent, in its custom data (before 0.23.0 the scent was a renamed compass). */
    public static final String SCENT_TAG = "primordia_migration_scent";

    static void register() {
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(40, Migrations::check);
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getPlacedBlock().is(Primordia.NEST.get())
                    && p.level().getBlockEntity(e.getPos()) instanceof NestBlockEntity nest) {
                tryArrive(p, nest);
            }
        });
    }

    private static long now(ServerPlayer p) {
        return dev.primordia.neoforge.clock.WorldClock.now(p.server);
    }

    /** Whether the player's stage has migrations: not as a Spawnling, nor once they lead a tribe. */
    private static boolean allowed(ServerPlayer p) {
        return dev.primordia.neoforge.stage.Stages.allows(p, dev.primordia.core.stage.StageRules.Feature.MIGRATION);
    }

    /** Whether the player is on a migration now. One left open from an earlier stage doesn't count. */
    public static boolean migrating(ServerPlayer p) {
        return NestFeatures.get(p).migrating() && allowed(p);
    }

    /**
     * Gives a scent for a newly reached level, and lets an old one fade after three days. In a stage without
     * migrations it quietly ends one still open and takes the scent, wherever it turns up (say, out of a chest).
     */
    public static void check(ServerPlayer p) {
        swapOldCompass(p);
        NestProgress np = NestFeatures.get(p);
        if (!allowed(p)) {
            if (np.migrating()) NestFeatures.set(p, np.endMigration());
            removeScent(p);
            return;
        }
        int level = MigrationRules.newScentLevel(np.scentsUpTo(), Evolution.get(p).level());
        if (level > 0) {
            if (NestConfig.get(NestConfig.MIGRATION)) issue(p, level);
            else NestFeatures.set(p, np.skipScentsTo(level));
        } else if (np.migrating() && MigrationRules.expired(np.issuedAt(), now(p))) {
            fade(p);
        } else if (np.migrating() && p.isAlive() && !hasScent(p)) {
            restore(p, np);
        }
    }

    /**
     * The scent comes back while the migration is on (0.17.5): it used to drop with everything else on death and
     * be lost with the migration. It isn't an item you can really lose; it is something your creature smells.
     */
    static void restore(ServerPlayer p, NestProgress np) {
        ResourceLocation dim = ResourceLocation.tryParse(np.siteDim());
        if (dim == null) return;
        ItemStack scent = scentFor(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim), new BlockPos(np.siteX(), p.getBlockY(), np.siteZ()));
        if (!p.getInventory().add(scent)) return;
        Notify.bar(p, Notify.Tone.NEWS, "nest.migrations.catch_migration_scent_again");
    }

    /** A scent from before 0.23.0 is a renamed compass: swap it for the pouch, keeping the site it leads to. */
    static void swapOldCompass(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.COMPASS) || !isScent(s)) continue;
            LodestoneTracker t = s.get(DataComponents.LODESTONE_TRACKER);
            if (t == null || t.target().isEmpty()) continue;
            inv.setItem(i, scentFor(t.target().get().dimension(), t.target().get().pos()));
        }
    }

    static boolean hasScent(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isScent(inv.getItem(i))) return true;
        return false;
    }

    /** Starts a migration: picks a site, gives the scent. Returns the site. */
    public static BlockPos issue(ServerPlayer p, int level) {
        NestBlockEntity home = Nests.home(p);
        ServerLevel world = home != null && home.getLevel() instanceof ServerLevel sl ? sl : p.serverLevel();
        BlockPos origin = home != null ? home.getBlockPos() : p.blockPosition();
        BlockPos site = findSite(world, origin, MigrationRules.fittingTags(Forms.diet(p)), new Random(p.getRandom().nextLong()));
        int required = MigrationRules.requiredPack(CreatureEntity.packSize(p));
        NestFeatures.set(p, NestFeatures.get(p).withScent(level, world.dimension().location().toString(),
                site.getX(), site.getZ(), now(p), required));
        removeScent(p);
        ItemStack scent = scentFor(world.dimension(), site);
        if (!p.getInventory().add(scent)) p.drop(scent, false);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("nest.migrations.catch_migration_scent").withStyle(ChatFormatting.GOLD)
                .append(Notify.text("nest.migrations.follow_about_blocks_place", (int) Math.sqrt(origin.distSqr(site)), (required > 0 ? ", with at least " + required + " of your pack," : "")).withStyle(ChatFormatting.GRAY)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.SCENT.get(), SoundSource.PLAYERS, 1.0f, 0.9f);
        return site;
    }

    /** A random site 300 to 600 blocks away, in a biome that fits {@code tags} if one turns up, never in water. */
    public static BlockPos findSite(ServerLevel level, BlockPos origin, List<String> tags, Random rng) {
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        List<TagKey<Biome>> want = tags.stream().map(Migrations::tag).flatMap(Optional::stream).toList();
        List<TagKey<Biome>> avoid = MigrationRules.AVOID_TAGS.stream().map(Migrations::tag).flatMap(Optional::stream).toList();
        BlockPos fallback = null;
        for (int i = 0; i < MigrationRules.SITE_TRIES; i++) {
            int[] off = MigrationRules.siteOffset(rng);
            BlockPos pos = new BlockPos(origin.getX() + off[0], level.getSeaLevel(), origin.getZ() + off[1]);
            if (fallback == null) fallback = pos;
            Holder<Biome> biome = source.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()),
                    QuartPos.fromBlock(pos.getZ()), sampler);
            if (avoid.stream().anyMatch(biome::is)) continue;
            if (want.isEmpty() || want.stream().anyMatch(biome::is)) return pos;
            fallback = pos; // dry land at least
        }
        return fallback;
    }

    private static Optional<TagKey<Biome>> tag(String id) {
        return Optional.ofNullable(ResourceLocation.tryParse(id)).map(rl -> TagKey.create(Registries.BIOME, rl));
    }

    public static ItemStack scentFor(ResourceKey<net.minecraft.world.level.Level> dim, BlockPos site) {
        ItemStack s = new ItemStack(dev.primordia.neoforge.Primordia.MIGRATION_SCENT.get());
        s.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(dim, site)), false));
        s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false); // a plain pouch, not a glowing one
        s.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Migration Scent").withStyle(ChatFormatting.GOLD));
        s.set(DataComponents.LORE, new ItemLore(List.of(
                Notify.text("nest.migrations.leads_site_for_new").withStyle(ChatFormatting.GRAY),
                Notify.text("nest.migrations.place_nest_there_within").withStyle(ChatFormatting.GRAY),
                Notify.text("nest.migrations.comes_back_if_lost").withStyle(ChatFormatting.DARK_GRAY))));
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(SCENT_TAG, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return s;
    }

    public static boolean isScent(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d != null && d.copyTag().getBoolean(SCENT_TAG);
    }

    private static void removeScent(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isScent(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
    }

    private static void fade(ServerPlayer p) {
        NestFeatures.set(p, NestFeatures.get(p).endMigration());
        removeScent(p);
        Notify.news(p, Notify.Tone.NOTE, "nest.migrations.migration_scent_has_faded");
    }

    /**
     * A Nest was placed: if it is at the migration site, in time and with enough of the pack, the migration is done.
     * Returns true if it finished.
     */
    public static boolean tryArrive(ServerPlayer p, NestBlockEntity nest) {
        NestProgress np = NestFeatures.get(p);
        if (!migrating(p) || !(nest.getLevel() instanceof ServerLevel level)) return false;
        if (MigrationRules.expired(np.issuedAt(), now(p))) {
            fade(p);
            return false;
        }
        BlockPos pos = nest.getBlockPos();
        if (!level.dimension().location().toString().equals(np.siteDim())
                || !MigrationRules.arrived(pos.getX() - np.siteX(), pos.getZ() - np.siteZ())) {
            return false; // an ordinary extra Nest
        }
        int pack = packNear(p, level, pos);
        if (pack < np.requiredPack()) {
            Notify.news(p, Notify.Tone.HINT, "nest.migrations.this_place_but_pack", np.requiredPack(), pack);
            return false;
        }
        if (!nest.isOwner(p)) nest.claim(p);
        nest.addResidentRoom(MigrationRules.HERD_BONUS);
        Nests.setHome(p, nest);
        p.setRespawnPosition(level.dimension(), pos.above(), p.getYRot(), true, false);
        NestFeatures.set(p, np.endMigration());
        removeScent(p);
        Progression.giveDna(p, MigrationRules.rewardDna(np.scentLevel()), "migration");
        dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.MIGRATIONS);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("nest.migrations.migration_complete").withStyle(ChatFormatting.GOLD)
                .append(Notify.text("nest.migrations.this_nest_new_home", nest.residentCapacity()).withStyle(ChatFormatting.GRAY)));
        level.playSound(null, pos, PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        NeoForge.EVENT_BUS.post(new dev.primordia.api.event.PlayerProgressEvent.MigrationCompleted(p, pos, np.scentLevel()));
        return true;
    }

    static int packNear(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(MigrationRules.PACK_RANGE),
                c -> c.isAlive() && c.isOwnedBy(p)).size();
    }
}

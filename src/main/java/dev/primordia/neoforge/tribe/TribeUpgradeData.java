package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a tribe's town bought for its colonists and the DNA its chief gets back for the kin training and job mastery of old,
 * saved per tribe in world data {@code primordia_tribe_upgrades}, and the part sample a won rival leaves. Rules: {@link TribeUpgrades}.
 */
public final class TribeUpgradeData extends SavedData {
    public static final String NAME = "primordia_tribe_upgrades";
    public static final Factory<TribeUpgradeData> FACTORY = new Factory<>(TribeUpgradeData::new, TribeUpgradeData::load, null);
    static final ResourceLocation KIN_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_training_health");
    static final ResourceLocation KIN_ATTACK = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_training_attack");

    private final Map<UUID, TribeUpgrades.State> states = new HashMap<>();

    /**
     * DNA a tribe's chief gets back. It stays here for good with whom it was paid to, and the player keeps a note of it beside their
     * DNA, in the same file: if the game stops between saving the two, it is paid again or not at all, but never twice.
     */
    private record Refund(int dna, UUID to) {}

    private final Map<UUID, Refund> refunds = new HashMap<>();
    /** On the player, kept through death: the tribes whose refund they had. */
    static final String TAG_REFUNDED = "PrimordiaTrainingRefunded";

    /** Pays the chief back, once, what they had bought before bodies for jobs took its place. */
    public static void refund(ServerPlayer p, Tribe t) {
        get(p.server).refund(p, t, true);
    }

    /** {@link #refund(ServerPlayer, Tribe)} out of this data. */
    public void refund(ServerPlayer p, Tribe t, boolean tell) {
        Refund r = refunds.get(t.id());
        if (r == null || !t.chief().equals(p.getUUID()) || r.to() != null && !r.to().equals(p.getUUID())) return;
        CompoundTag kept = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        CompoundTag had = kept.getCompound(TAG_REFUNDED);
        if (had.getBoolean(t.id().toString())) return;
        if (!pay(p, -r.dna())) return;
        had.putBoolean(t.id().toString(), true);
        kept.put(TAG_REFUNDED, had);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, kept);
        refunds.put(t.id(), new Refund(r.dna(), p.getUUID()));
        setDirty();
        if (tell) Notify.event(p, "tribe", "tribe.bodies.refund", r.dna());
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TribeUpgradeData::onJoin);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Tribes.ledBy(p).ifPresent(t -> refund(p, t));
        });
    }

    public static TribeUpgradeData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static TribeUpgrades.State of(MinecraftServer server, UUID tribe) {
        return get(server).states.getOrDefault(tribe, TribeUpgrades.State.NONE);
    }

    /** Whether the tribe has founded a town. */
    public static boolean hasTown(MinecraftServer server, UUID tribe) {
        return dev.primordia.neoforge.civ.TownSavedData.get(server).get(tribe).isPresent();
    }

    void put(UUID tribe, TribeUpgrades.State s) {
        states.put(tribe, s);
        setDirty();
    }

    // ---- buying ----------------------------------------------------------------------------------------------

    /**
     * Anyone of a town with a colony buys its colonists' next training tier with their own DNA. Returns false (with a
     * message) if they can't. The caller has checked that the town and its colony are theirs.
     */
    public static boolean trainColonists(ServerPlayer p, UUID town) {
        TribeUpgrades.State s = of(p.server, town);
        int cost = s.nextColonistDna();
        if (cost < 0) return refuse(p, cost);
        if (!pay(p, cost)) return refuse(p, cost);
        TribeUpgrades.State after = s.trainColonists();
        get(p.server).put(town, after);
        for (CreatureEntity c : dev.primordia.neoforge.voyage.Outposts.loadedColonists(p.server, town)) applyColonist(c, after);
        Notify.event(p, "voyage", "voyage.colony.trained", after.colonistTier(), TribeUpgrades.COLONIST_TRAINING_DNA.length, Math.round(after.colonistBonus() * 100),
                Notify.text(after.colonistTier() >= TribeUpgrades.COLONISTS_HOLD ? "voyage.colony.trained.hold" : "voyage.colony.trained.fight"));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CRAFT.get(), SoundSource.PLAYERS, 0.5f, 1.4f);
        return true;
    }

    private static boolean pay(ServerPlayer p, int dna) {
        var paid = Evolution.get(p).spend(dna);
        paid.ifPresent(d -> Evolution.set(p, d));
        return paid.isPresent();
    }

    private static boolean refuse(ServerPlayer p, int cost) {
        p.displayClientMessage(Component.literal(cost < 0 ? "Already at the top rank." : "That needs " + cost + " DNA.").withStyle(ChatFormatting.RED), true);
        return false;
    }

    // ---- effects ---------------------------------------------------------------------------------------------

    /** Extra role skills for a tribe's members, from the chief's Creature mark. */
    public static Map<String, Double> withBonuses(Map<String, Double> skills, MinecraftServer server, Tribe t) {
        return TribeUpgrades.apply(skills, Optional.of(LineageRules.creature(t.copy().effectiveStyle())));
    }

    /** Colonists get what their town trained them to whenever they load. */
    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        Optional<UUID> town = dev.primordia.neoforge.voyage.Outposts.townOfColonist(c);
        town.ifPresent(id -> applyColonist(c, of(c.getServer(), id)));
    }

    /** A colonist's training: health and attack over its body's own, and the marks they wear for it. With {@link TribeUpgrades.State#NONE} it is taken off. */
    public static void applyColonist(CreatureEntity c, TribeUpgrades.State s) {
        modifier(c.getAttribute(Attributes.MAX_HEALTH), KIN_HEALTH, s.colonistBonus());
        modifier(c.getAttribute(Attributes.ATTACK_DAMAGE), KIN_ATTACK, s.colonistBonus());
        c.setTraining(s.colonistTier());
        if (c.getHealth() > c.getMaxHealth()) c.setHealth(c.getMaxHealth());
    }

    private static void modifier(AttributeInstance a, ResourceLocation id, double share) {
        if (a == null) return;
        a.removeModifier(id);
        if (share != 0) a.addTransientModifier(new AttributeModifier(id, share, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /**
     * A won rival leaves a Genetic Sample of one part on its species' body that the chief hasn't unlocked, at the
     * chief's feet. Returns the part, if one was missing.
     */
    public static Optional<String> rivalSample(ServerPlayer chief, UUID rivalSpecies) {
        var species = dev.primordia.neoforge.species.SpeciesRegistry.get(chief.server).find(rivalSpecies);
        if (species.isEmpty()) return Optional.empty();
        var have = Evolution.get(chief).unlockedParts();
        List<String> missing = species.get().body().parts().stream().map(pl -> pl.partId()).filter(id -> !have.contains(id) && dev.primordia.neoforge.progress.Progression.bodiesTeach(id)).distinct().toList();
        if (missing.isEmpty()) return Optional.empty();
        String part = missing.get(chief.getRandom().nextInt(missing.size()));
        dev.primordia.neoforge.progress.Samples.give(chief, part, null);
        Notify.event(chief, "tribe", "tribe.tribe_upgrade_data.they_leave_genetic_sample");
        return Optional.of(part);
    }

    public TribeUpgrades.State forTestsState(UUID tribe) {
        return states.getOrDefault(tribe, TribeUpgrades.State.NONE);
    }

    public void forTestsForget(UUID tribe) {
        states.remove(tribe);
        setDirty();
    }

    // ---- saving ----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        java.util.Set<UUID> all = new java.util.HashSet<>(states.keySet());
        all.addAll(refunds.keySet());
        all.forEach(tribe -> {
            TribeUpgrades.State s = states.getOrDefault(tribe, TribeUpgrades.State.NONE);
            CompoundTag c = new CompoundTag();
            c.putUUID("Tribe", tribe);
            Refund back = refunds.get(tribe);
            if (back != null) {
                c.putInt("Refund", back.dna());
                if (back.to() != null) c.putUUID("RefundTo", back.to());
            }
            c.putInt("ColonistTier", s.colonistTier());
            list.add(c);
        });
        tag.put("Tribes", list);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TRIBE_UPGRADES);
    }

    static TribeUpgradeData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TRIBE_UPGRADES);
        TribeUpgradeData d = new TribeUpgradeData();
        for (Tag t : tag.getList("Tribes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            UUID tribe = c.getUUID("Tribe");
            d.states.put(tribe, new TribeUpgrades.State(c.getInt("ColonistTier")));
            if (c.getInt("Refund") > 0) d.refunds.put(tribe, new Refund(c.getInt("Refund"), c.hasUUID("RefundTo") ? c.getUUID("RefundTo") : null));
        }
        return d;
    }
}

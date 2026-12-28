package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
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
 * DNA upgrades bought at the Totem (0.17): kin training and role mastery, saved per tribe in world data
 * {@code primordia_tribe_upgrades}, and the part sample a won rival leaves. Rules: {@link TribeUpgrades}.
 */
public final class TribeUpgradeData extends SavedData {
    public static final String NAME = "primordia_tribe_upgrades";
    public static final Factory<TribeUpgradeData> FACTORY = new Factory<>(TribeUpgradeData::new, TribeUpgradeData::load, null);
    static final ResourceLocation KIN_HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_training_health");
    static final ResourceLocation KIN_ATTACK = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_training_attack");
    static final ResourceLocation KIN_SIZE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kin_training_size");

    private final Map<UUID, TribeUpgrades.State> states = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TribeUpgradeData::onJoin);
    }

    public static TribeUpgradeData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static TribeUpgrades.State of(MinecraftServer server, UUID tribe) {
        TribeUpgrades.State s = get(server).states.getOrDefault(tribe, TribeUpgrades.State.NONE);
        return s.mastery().isEmpty() || hasTown(server, tribe) ? s : s.folded();
    }

    /** Whether the tribe has founded a town, which opens citizen training (0.20). */
    public static boolean hasTown(MinecraftServer server, UUID tribe) {
        return dev.primordia.neoforge.civ.TownSavedData.get(server).get(tribe).isPresent();
    }

    void put(UUID tribe, TribeUpgrades.State s) {
        states.put(tribe, s);
        setDirty();
    }

    // ---- buying ----------------------------------------------------------------------------------------------

    /** The chief buys the next kin training tier. Returns false (with a message) if they can't. */
    public static boolean trainKin(ServerPlayer p) {
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty()) return false;
        TribeUpgrades.State s = of(p.server, t.get().id());
        var refusal = TribeUpgrades.kinRefusal(s, Evolution.get(p).dna(), hasTown(p.server, t.get().id()));
        if (refusal.isPresent()) return refuse(p, refusal.get(), s.nextKinDna());
        if (!pay(p, s.nextKinDna())) return false;
        TribeUpgrades.State after = s.trainKin();
        get(p.server).put(t.get().id(), after);
        for (ServerLevel level : p.server.getAllLevels()) for (TribeMember m : t.get().members())
            if (m.kin() && level.getEntity(m.id()) instanceof CreatureEntity c) applyKin(c, after);
        String kind = after.kinTier() > TribeUpgrades.TRIBE_KIN_TIERS ? "Citizen training " : "Kin training ";
        dev.primordia.neoforge.util.Notify.event(p, "tribe", Component.literal(kind + after.kinTier() + " of " + TribeUpgrades.KIN_TRAINING_DNA.length
                + ": your kin now have " + Math.round((1 + dev.primordia.core.tribe.TribeCombatRules.kinShareDelta(after)) * 100)
                + "% of your body's health and attack."
                + TribeUpgrades.KinMark.of(after.kinTier()).map(m -> " " + m.displayName + " marks every one of them.").orElse(""))
                .withStyle(ChatFormatting.GOLD));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CRAFT.get(), SoundSource.PLAYERS, 0.5f, 1.4f);
        return true;
    }

    /**
     * Anyone of a town with a colony buys its colonists' next training tier with their own DNA. Returns false (with a
     * message) if they can't. The caller has checked that the town and its colony are theirs.
     */
    public static boolean trainColonists(ServerPlayer p, UUID town) {
        TribeUpgrades.State s = of(p.server, town);
        int cost = s.nextColonistDna();
        if (cost < 0) return refuse(p, TribeUpgrades.Refusal.TOP, cost);
        if (!pay(p, cost)) return refuse(p, TribeUpgrades.Refusal.NO_DNA, cost);
        TribeUpgrades.State after = s.trainColonists();
        get(p.server).put(town, after);
        for (CreatureEntity c : dev.primordia.neoforge.voyage.Outposts.loadedColonists(p.server, town)) applyColonist(c, after);
        Notify.event(p, "voyage", "voyage.colony.trained", after.colonistTier(), TribeUpgrades.COLONIST_TRAINING_DNA.length, Math.round(after.colonistBonus() * 100),
                Notify.text(after.colonistTier() >= TribeUpgrades.COLONISTS_HOLD ? "voyage.colony.trained.hold" : "voyage.colony.trained.fight"));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CRAFT.get(), SoundSource.PLAYERS, 0.5f, 1.4f);
        return true;
    }

    /** The chief buys the next mastery rank for {@code role}. Returns false (with a message) if they can't. */
    public static boolean master(ServerPlayer p, String role) {
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty()) return false;
        TribeUpgrades.State s = of(p.server, t.get().id());
        var refusal = TribeUpgrades.masteryRefusal(s, role, Evolution.get(p).dna(), hasTown(p.server, t.get().id()));
        if (refusal.isPresent()) return refuse(p, refusal.get(), s.nextMasteryDna(role));
        if (!pay(p, s.nextMasteryDna(role))) return false;
        TribeUpgrades.State after = s.master(role);
        get(p.server).put(t.get().id(), after);
        Notify.event(p, "tribe", "tribe.tribe_upgrade_data.mastery_for_every_role", after.rank(role), TribeUpgrades.MASTERY_DNA.length, role, Math.round(after.rank(role) * TribeUpgrades.MASTERY_SKILL * 100));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_CRAFT.get(), SoundSource.PLAYERS, 0.5f, 1.6f);
        return true;
    }

    private static boolean pay(ServerPlayer p, int dna) {
        var paid = Evolution.get(p).spend(dna);
        paid.ifPresent(d -> Evolution.set(p, d));
        return paid.isPresent();
    }

    private static boolean refuse(ServerPlayer p, TribeUpgrades.Refusal r, int cost) {
        String why = switch (r) {
            case TOP -> "Already at the top rank.";
            case NO_DNA -> "That needs " + cost + " DNA.";
            case NOT_A_ROLE -> "That isn't a job.";
            case NEEDS_TOWN -> "Found a town to train your citizens further.";
        };
        p.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
        return false;
    }

    // ---- effects ---------------------------------------------------------------------------------------------

    /** Extra role skills for a tribe's members: mastery ranks and the chief's Creature mark. */
    public static Map<String, Double> withBonuses(Map<String, Double> skills, MinecraftServer server, Tribe t) {
        return TribeUpgrades.apply(skills, of(server, t.id()), Optional.of(LineageRules.creature(t.copy().effectiveStyle())));
    }

    /** Kin get their share of their body's health and attack (75%, more with training) whenever they load. */
    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        Optional<UUID> town = dev.primordia.neoforge.voyage.Outposts.townOfColonist(c);
        if (town.isPresent()) {
            applyColonist(c, of(c.getServer(), town.get()));
            return;
        }
        Optional<Tribe> t = TribeRoles.tribeOf(c);
        if (t.isEmpty()) return;
        boolean kin = t.get().find(c.getUUID()).map(TribeMember::kin).orElse(false);
        if (kin) applyKin(c, of(c.getServer(), t.get().id()));
    }

    /** A colonist's training: health and attack over its body's own, and the marks kin wear for theirs. With {@link TribeUpgrades.State#NONE} it is taken off. */
    public static void applyColonist(CreatureEntity c, TribeUpgrades.State s) {
        modifier(c.getAttribute(Attributes.MAX_HEALTH), KIN_HEALTH, s.colonistBonus());
        modifier(c.getAttribute(Attributes.ATTACK_DAMAGE), KIN_ATTACK, s.colonistBonus());
        c.setTraining(s.colonistTier());
        if (c.getHealth() > c.getMaxHealth()) c.setHealth(c.getMaxHealth());
    }

    public static void applyKin(CreatureEntity c, TribeUpgrades.State s) {
        double share = dev.primordia.core.tribe.TribeCombatRules.kinShareDelta(s);
        modifier(c.getAttribute(Attributes.MAX_HEALTH), KIN_HEALTH, share);
        modifier(c.getAttribute(Attributes.ATTACK_DAMAGE), KIN_ATTACK, share);
        // The marks training puts on kin: a crest and war paint (drawn from the synced tier), then a larger build.
        c.setTraining(s.kinTier());
        modifier(c.getAttribute(Attributes.SCALE), KIN_SIZE,
                TribeUpgrades.KinMark.LARGER.worn(s.kinTier()) ? TribeUpgrades.KIN_SIZE_BONUS : 0);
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
        List<String> missing = species.get().body().parts().stream().map(pl -> pl.partId()).filter(id -> !have.contains(id)).distinct().toList();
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
        states.forEach((tribe, s) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Tribe", tribe);
            c.putInt("KinTier", s.kinTier());
            CompoundTag m = new CompoundTag();
            s.mastery().forEach(m::putInt);
            c.put("Mastery", m);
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
            CompoundTag m = c.getCompound("Mastery");
            Map<String, Integer> mastery = new HashMap<>();
            for (String k : m.getAllKeys()) mastery.put(k, m.getInt(k));
            d.states.put(c.getUUID("Tribe"), new TribeUpgrades.State(c.getInt("KinTier"), mastery, c.getInt("ColonistTier")));
        }
        return d;
    }
}

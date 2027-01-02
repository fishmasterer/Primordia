package dev.primordia.neoforge.vanilla;

import dev.primordia.core.people.Pillagers;
import dev.primordia.core.people.Villagers;
import dev.primordia.core.progress.MobParts;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.wild.MonsterSight;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Minecraft's pillagers read the body a player has ({@code docs/pillagers.md}): patrols and outposts hunt what they can bring down, hold
 * back from what they can't, and respect whoever beats their captain alone. The rules and numbers are in {@link Pillagers}. All that
 * changes is whom they go for; a raid, its raiders and Bad Omen stay Minecraft's. With the {@code pillagersReadBodies} setting off
 * nothing here happens.
 */
public final class PillagerPeople {
    private PillagerPeople() {}

    /** How often a player's surroundings are looked at, in ticks. */
    private static final int LOOK = 20;

    /** What one of them has in mind. */
    private static final class Mind {
        /** Whom it fights though their standing wouldn't have it, and until when. */
        private final Map<UUID, Long> angry = new HashMap<>();
        @Nullable private UUID scaredOf;
        private long scaredUntil;
        /** Whether it lives in a woodland mansion, looked up once. */
        @Nullable private Boolean mansion;
        private boolean company;
        private long companyAt = Long.MIN_VALUE / 2;

        private boolean angryAt(Player p, long now) { return angry.getOrDefault(p.getUUID(), Long.MIN_VALUE) > now; }

        private boolean scaredOf(Player p, long now) { return now < scaredUntil && p.getUUID().equals(scaredOf); }
    }

    /** What is known of one player. */
    private static final class Known {
        private long near = Long.MIN_VALUE / 2, warned = -1, truceUntil = Long.MIN_VALUE / 2, bandAt = Long.MIN_VALUE / 2;
        @Nullable private UUID truceWith;
        private Band band = Band.HOSTILE;
    }

    /** One player's fight with a captain. */
    private record Fight(UUID captain, ResourceKey<Level> level, long began) {}

    private static final ServerScoped<Map<UUID, Mind>> MINDS = ServerScoped.of(HashMap::new); // memory-only: by pillager, and one that leaves its level is forgotten
    private static final ServerScoped<Map<UUID, Known>> KNOWN = ServerScoped.perPlayer(HashMap::new); // memory-only: when a player was last near, a warning and a truce of seconds
    private static final ServerScoped<Map<UUID, Fight>> FIGHTS = ServerScoped.of(HashMap::new); // memory-only: by player, a fight lasts two minutes at most

    private static Mind mind(Entity e) { return MINDS.get().computeIfAbsent(e.getUUID(), k -> new Mind()); }

    private static Known known(ServerPlayer p) { return KNOWN.get().computeIfAbsent(p.getUUID(), k -> new Known()); }

    public static void register() {
        LoweredCrossbow.register();
        WorldClock.everyPlayer(LOOK, PillagerPeople::look);
        WorldClock.every(1, PillagerPeople::fights);
        NeoForge.EVENT_BUS.addListener(PillagerPeople::use);
        NeoForge.EVENT_BUS.addListener(PillagerPeople::targets);
        NeoForge.EVENT_BUS.addListener((LivingEvent.LivingVisibilityEvent e) -> { // it doesn't look for somebody it leaves alone, and so still sees whoever is behind them
            if (e.getEntity() instanceof ServerPlayer p && e.getLookingEntity() instanceof Raider m && isOne(m) && reads(p) && !hunts(m, p)) e.modifyVisibility(0);
        });
        NeoForge.EVENT_BUS.addListener(PillagerPeople::incoming);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PillagerPeople::softened);
        NeoForge.EVENT_BUS.addListener(PillagerPeople::hurt);
        NeoForge.EVENT_BUS.addListener(PillagerPeople::killed);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Raider m) || !Pillagers.isOne(id(m), true)
                    || m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof HoldOff)) return;
            m.goalSelector.addGoal(1, new RunOff(m));
            m.goalSelector.addGoal(1, new HoldOff(m));
        });
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent e) -> { if (e.getEntity() instanceof Raider && !e.getLevel().isClientSide()) MINDS.get().remove(e.getEntity().getUUID()); });
    }

    // ---- who reads whom --------------------------------------------------------------------------------------------

    public static boolean on() { return PrimordiaConfig.get(PrimordiaConfig.PILLAGERS_READ_BODIES); }

    private static String id(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    /** Whether there is a body to read: a grown creature's, up and about, in a world with something to fear. On either side. */
    public static boolean reads(Player p) {
        return on() && Forms.isEvolved(p) && !Stages.isSpawnling(p) && !p.isCreative() && !p.isSpectator() && !Forms.downedHere(p) && p.isAlive() && p.level().getDifficulty() != Difficulty.PEACEFUL;
    }

    /**
     * Whether this is one of the people: on patrol or at an outpost, no raider while the raid goes on, none of those in a woodland
     * mansion, and a witch only in the others' company. On the server.
     */
    public static boolean isOne(@Nullable Entity e) {
        if (!(e instanceof Raider m) || !(m.level() instanceof ServerLevel) || m.hasActiveRaid() || !Pillagers.isOne(id(m), true)) return false;
        Mind mind = mind(m);
        if (m instanceof Witch) {
            long now = m.level().getGameTime();
            if (now - mind.companyAt >= LOOK) {
                mind.companyAt = now;
                mind.company = !m.level().getEntitiesOfClass(AbstractIllager.class, m.getBoundingBox().inflate(Pillagers.COMPANY), o -> o.isAlive() && !o.hasActiveRaid()).isEmpty();
            }
            if (!Pillagers.isOne(id(m), mind.company)) return false;
        }
        if (mind.mansion == null) mind.mansion = within(m, BuiltinStructures.WOODLAND_MANSION);
        return !mind.mansion;
    }

    private static boolean within(Entity e, ResourceKey<Structure> structure) {
        return ((ServerLevel) e.level()).structureManager().getStructureWithPieceAt(e.blockPosition(), s -> s.is(structure)).isValid();
    }

    /** Those of a patrol or an outpost round a place. */
    private static List<Raider> around(ServerLevel level, Entity at) {
        return level.getEntitiesOfClass(Raider.class, at.getBoundingBox().inflate(Pillagers.PATROL), m -> m.isAlive() && m.distanceTo(at) <= Pillagers.PATROL && isOne(m));
    }

    private static boolean sees(Raider m, ServerPlayer p) { return !p.isInvisible() && !Stealth.isHidden(p) && m.getSensing().hasLineOfSight(p); }

    /** Whether one of them goes for a player now. Anybody else is left alone. */
    private static boolean hunts(Raider m, ServerPlayer p) {
        long now = m.level().getGameTime();
        Mind mind = mind(m);
        if (fightOf(m) instanceof UUID with) return with.equals(p.getUUID());
        if (looksOn(m, p) || mind.scaredOf(p, now)) return false;
        return mind.angryAt(p, now) || band(p) == Band.HOSTILE;
    }

    private static void targets(LivingChangeTargetEvent e) {
        if (!(e.getEntity() instanceof Raider m) || !isOne(m)) return;
        LivingEntity to = e.getNewAboutToBeSetTarget();
        if (to != null && fightOf(m) instanceof UUID with && !with.equals(to.getUUID())) { // its captain has eyes for one
            e.setCanceled(true);
            return;
        }
        if (!(to instanceof ServerPlayer p) || !reads(p)) return;
        if (!hunts(m, p)) {
            if (m.getTarget() == null || m.getTarget() == p) e.setNewAboutToBeSetTarget(null);
            else e.setCanceled(true);
            return;
        }
        Mind mind = mind(m);
        long now = m.level().getGameTime();
        if (mind.angryAt(p, now)) mind.angry.put(p.getUUID(), now + Pillagers.ANGER);
    }

    // ---- standing --------------------------------------------------------------------------------------------------

    /** What they hold of a player, kept with the player's own saved data, so a death doesn't lose it. */
    private static final String DATA = "primordia_pillagers", EARNED = "earned", SINCE = "since", GIFT_DAY = "gift_day", GIFTS = "gifts", FOUGHT = "fought";

    private static CompoundTag data(ServerPlayer p) {
        CompoundTag all = p.getPersistentData();
        if (!all.contains(Player.PERSISTED_NBT_TAG)) all.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        CompoundTag kept = all.getCompound(Player.PERSISTED_NBT_TAG);
        if (!kept.contains(DATA)) kept.put(DATA, new CompoundTag());
        return kept.getCompound(DATA);
    }

    private static Pillagers.Sees sees(ServerPlayer p) { return Pillagers.sees(Forms.diet(p), p.getMaxHealth()); }

    private static int earned(ServerPlayer p) {
        CompoundTag d = data(p);
        return Pillagers.faded(d.getInt(EARNED), WorldClock.playedDay(p.server) - d.getLong(SINCE));
    }

    /** How they stand with a player, whoever else that player's friends are. */
    public static int standing(ServerPlayer p) { return Pillagers.standing(sees(p), earned(p)); }

    /** Whether the villagers where a player is think well of them, or hail them as their hero. */
    private static boolean villagersFriend(ServerPlayer p) {
        return p.hasEffect(MobEffects.HERO_OF_THE_VILLAGE)
                || VillagerPeople.on() && Villagers.band(VillagerPeople.standing(VillagerPeople.around(p), p)).ordinal() >= Band.FRIENDLY.ordinal();
    }

    /** The band they go by, looked up at most once a second. */
    public static Band band(ServerPlayer p) {
        Known k = known(p);
        long now = p.level().getGameTime();
        if (now < k.bandAt || now - k.bandAt >= LOOK) {
            k.band = Pillagers.band(standing(p), villagersFriend(p));
            k.bandAt = now;
        }
        return k.band;
    }

    /** Moves standing, and says so if it is another band. */
    public static void earn(ServerPlayer p, int by, boolean tell) {
        known(p).bandAt = Long.MIN_VALUE / 2;
        Band was = band(p);
        CompoundTag d = data(p);
        d.putInt(EARNED, Pillagers.earn(sees(p), earned(p), by));
        d.putLong(SINCE, WorldClock.playedDay(p.server));
        known(p).bandAt = Long.MIN_VALUE / 2;
        if (tell && band(p) != was) Notify.news(p, by < 0 ? Notify.Tone.DANGER : Notify.Tone.NEWS, "vanilla.pillagers.now", VillagerPeople.name(band(p)));
    }

    // ---- every second ----------------------------------------------------------------------------------------------

    private static void look(ServerPlayer p) {
        if (!reads(p)) return;
        Known k = known(p);
        List<Raider> there = around(p.serverLevel(), p);
        if (there.isEmpty()) {
            k.warned = -1;
            return;
        }
        long now = p.level().getGameTime();
        Band band = band(p);
        if (there.stream().anyMatch(m -> sees(m, p))) {
            if (now - k.near >= Pillagers.GONE_TICKS) tell(p, band);
            k.near = now;
        }
        if (there.size() >= Pillagers.A_FEW && band == Band.ALLIED) Progression.allied(p, MobParts.PILLAGER);
        tooClose(p, k, there, band, now);
    }

    /** How they stand with a player. Whom they know only by their body hears what they make of it. */
    private static void tell(ServerPlayer p, Band band) {
        boolean capped = Pillagers.band(standing(p), false) != band;
        if (capped) Notify.news(p, Notify.Tone.NOTE, "vanilla.pillagers.villagers");
        else if (earned(p) == 0) Notify.news(p, band == Band.HOSTILE ? Notify.Tone.DANGER : Notify.Tone.NOTE, "vanilla.pillagers.sees." + sees(p).name().toLowerCase(Locale.ROOT));
        else Notify.bar(p, band == Band.HOSTILE ? Notify.Tone.DANGER : Notify.Tone.NOTE, "vanilla.pillagers.near." + band.name().toLowerCase(Locale.ROOT));
    }

    /** The Wary let nobody near their captain or into their tower. They say so first. */
    private static void tooClose(ServerPlayer p, Known k, List<Raider> there, Band band, long now) {
        boolean minds = band == Band.WARY && now >= k.truceUntil && !FIGHTS.get().containsKey(p.getUUID()) && !anyScared(there, p, now);
        Raider captain = !minds ? null : there.stream().filter(m -> m.isCaptain() && m.distanceTo(p) <= Pillagers.CLOSE && calm(m, p, now) && sees(m, p)).findFirst().orElse(null);
        Raider by = captain != null || !minds || !within(p, BuiltinStructures.PILLAGER_OUTPOST) ? captain
                : there.stream().filter(m -> calm(m, p, now) && sees(m, p)).findFirst().orElse(null);
        if (by == null) {
            k.warned = -1;
        } else if (k.warned < 0) {
            k.warned = now;
            by.playAmbientSound();
            Notify.bar(p, Notify.Tone.DANGER, captain != null ? "vanilla.pillagers.close" : "vanilla.pillagers.tower", Pillagers.WARNING / 20);
        } else if (now - k.warned >= Pillagers.WARNING) {
            k.warned = -1;
            provoke(p, by);
        }
    }

    private static boolean anyScared(List<Raider> there, ServerPlayer p, long now) { return there.stream().anyMatch(m -> mind(m).scaredOf(p, now)); }

    private static boolean calm(Raider m, ServerPlayer p, long now) { return !mind(m).angryAt(p, now) && m.getTarget() != p; }

    /** All of them round {@code by} go for a player, whatever they thought of them. */
    private static void provoke(ServerPlayer p, Raider by) {
        long now = p.level().getGameTime();
        for (Raider m : around(p.serverLevel(), by)) {
            Mind mind = mind(m);
            mind.angry.put(p.getUUID(), now + Pillagers.ANGER);
            if (p.getUUID().equals(mind.scaredOf)) mind.scaredOf = null;
            if (!(m.getTarget() instanceof Player)) m.setTarget(p);
        }
    }

    /** All of them round {@code at} let a player be. */
    private static void letBe(ServerPlayer p, Entity at) {
        for (Raider m : around((ServerLevel) at.level(), at)) {
            mind(m).angry.remove(p.getUUID());
            letGo(m, p);
        }
    }

    private static void letGo(Raider m, ServerPlayer p) {
        if (m.getLastHurtByMob() == p) m.setLastHurtByMob(null);
        if (m.getTarget() != p) return;
        m.targetSelector.getAvailableGoals().stream().filter(WrappedGoal::isRunning).forEach(WrappedGoal::stop); // one that answers a blow remembers by itself who struck it
        m.setTarget(null);
        m.setAggressive(false);
    }

    // ---- blows -----------------------------------------------------------------------------------------------------

    /** The player behind a blow: whoever struck it, or whose companion did. */
    @Nullable
    private static ServerPlayer behind(@Nullable Entity striker) {
        return striker instanceof ServerPlayer p ? p : striker instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : null;
    }

    /** In a captain's fight nobody else strikes. Just after it, nobody does. */
    private static void incoming(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof Raider m) || !(m.level() instanceof ServerLevel level) || !(e.getSource().getEntity() instanceof LivingEntity by)) return;
        if (fightOf(m) instanceof UUID with) {
            if (!by.getUUID().equals(with)) e.setCanceled(true);
            return;
        }
        ServerPlayer p = behind(by);
        if (p == null) return;
        Known k = KNOWN.get().get(p.getUUID());
        if (k != null && level.getGameTime() < k.truceUntil && m.getUUID().equals(k.truceWith) || by != p && looksOn(m, p)) e.setCanceled(true);
    }

    /** Nobody dies in a captain's fight: no blow takes either of them below where they have lost. */
    private static void softened(LivingDamageEvent.Pre e) {
        if (FIGHTS.get().isEmpty() || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        LivingEntity hurt = e.getEntity();
        boolean captain = hurt instanceof Raider m && fightOf(m) != null;
        boolean player = hurt instanceof ServerPlayer p && FIGHTS.get().get(p.getUUID()) instanceof Fight f && e.getSource().getEntity() instanceof Entity by && by.getUUID().equals(f.captain());
        if (captain || player) e.setNewDamage((float) Pillagers.lands(e.getNewDamage(), hurt.getHealth() + hurt.getAbsorptionAmount(), hurt.getMaxHealth()));
    }

    private static void hurt(LivingDamageEvent.Post e) {
        if (e.getNewDamage() <= 0 || !(e.getEntity() instanceof Raider m) || !isOne(m) || fightOf(m) != null) return;
        ServerPlayer p = behind(e.getSource().getEntity());
        if (p == null || p.level() != m.level() || !reads(p)) return;
        if (looksOn(m, p)) end(p, "broken"); // whoever turns on the others has no quarrel with the captain alone
        boolean first = !mind(m).angryAt(p, m.level().getGameTime());
        provoke(p, m);
        if (first) earn(p, Pillagers.HIT, true);
    }

    private static void killed(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Raider m) || !isOne(m)) return;
        ServerPlayer p = behind(e.getSource().getEntity());
        if (p != null && reads(p)) earn(p, m.isCaptain() ? Pillagers.KILL_CAPTAIN : Pillagers.KILL, true);
    }

    // ---- a click ---------------------------------------------------------------------------------------------------

    private static void use(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof Raider m) || !m.isAlive() || !Pillagers.isOne(id(m), true) || !reads(e.getEntity())) return;
        boolean gift = e.getEntity().isSecondaryUseActive() && e.getItemStack().is(Tags.Items.FOODS_RAW_MEAT);
        if (!gift && !(e.getEntity() instanceof ServerPlayer && e.getHand() == InteractionHand.MAIN_HAND && e.getItemStack().isEmpty())) return;
        if (e.getEntity() instanceof ServerPlayer p && (!isOne(m) || !(gift ? gift(p, m, e) : challenge(p, m)))) return;
        e.setCanceled(true); // a gift on both sides, or the player would take a bite of it
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
    }

    private static boolean angryOrScared(Raider m, ServerPlayer p) {
        long now = m.level().getGameTime();
        return !calm(m, p, now) || mind(m).scaredOf(p, now);
    }

    /** Raw meat, given sneaking. */
    private static boolean gift(ServerPlayer p, Raider m, PlayerInteractEvent.EntityInteract e) {
        if (band(p) == Band.HOSTILE || angryOrScared(m, p) || FIGHTS.get().containsKey(p.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.refused");
            return true;
        }
        long today = WorldClock.playedDay(p.server);
        CompoundTag d = data(p);
        int given = d.contains(GIFT_DAY) && d.getLong(GIFT_DAY) == today ? d.getInt(GIFTS) : 0;
        if (villagersFriend(p)) Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.villagers");
        else if (!Pillagers.takesGift(given)) Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.enough");
        else {
            d.putLong(GIFT_DAY, today);
            d.putInt(GIFTS, given + 1);
            e.getItemStack().consume(1, p);
            m.swing(InteractionHand.MAIN_HAND);
            m.level().playSound(null, m, SoundEvents.GENERIC_EAT, SoundSource.HOSTILE, 1, m.getVoicePitch());
            m.playSound(m.getCelebrateSound(), 1, m.getVoicePitch());
            earn(p, Pillagers.GIFT, true);
        }
        return true;
    }

    // ---- the captain's fight --------------------------------------------------------------------------------------

    /** With whom this captain fights, or null. */
    @Nullable
    private static UUID fightOf(Raider m) {
        if (FIGHTS.get().isEmpty()) return null;
        for (var f : FIGHTS.get().entrySet()) if (f.getValue().captain().equals(m.getUUID())) return f.getKey();
        return null;
    }

    /** Whether it stands by while its captain fights this player. */
    private static boolean looksOn(Raider m, ServerPlayer p) {
        return FIGHTS.get().get(p.getUUID()) instanceof Fight f && f.level().equals(m.level().dimension()) && !f.captain().equals(m.getUUID()) && m.distanceTo(p) <= 2 * Pillagers.PATROL;
    }

    /** An empty hand held out to a captain. Returns whether he answered. */
    private static boolean challenge(ServerPlayer p, Raider m) {
        if (!m.isCaptain() || p.isPassenger() || fightOf(m) != null || FIGHTS.get().containsKey(p.getUUID()) || angryOrScared(m, p) || !Pillagers.offers(band(p))) return false;
        if (villagersFriend(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.villagers");
            return true;
        }
        long today = WorldClock.playedDay(p.server);
        CompoundTag d = data(p);
        if (d.contains(FOUGHT) && d.getLong(FOUGHT) == today) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.contest.tomorrow");
            return true;
        }
        if (p.getHealth() < Pillagers.FIT * p.getMaxHealth()) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.contest.unfit");
            return true;
        }
        d.putLong(FOUGHT, today);
        known(p).warned = -1;
        FIGHTS.get().put(p.getUUID(), new Fight(m.getUUID(), p.level().dimension(), WorldClock.now(p.server)));
        m.setHealth(m.getMaxHealth()); // rested, or whoever beat him yesterday would find him half beaten
        m.playSound(m.getCelebrateSound(), 1, m.getVoicePitch());
        m.setTarget(p);
        Notify.bar(p, Notify.Tone.HINT, "vanilla.pillagers.contest.begins");
        return true;
    }

    private static void fights(MinecraftServer server) {
        if (FIGHTS.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (UUID who : List.copyOf(FIGHTS.get().keySet())) {
            Fight f = FIGHTS.get().get(who);
            ServerPlayer p = server.getPlayerList().getPlayer(who);
            ServerLevel level = server.getLevel(f.level());
            Raider m = level != null && level.getEntity(f.captain()) instanceof Raider x && x.isAlive() ? x : null;
            if (p == null) { // gone is fled, and the day's fight with it
                FIGHTS.get().remove(who);
                if (m != null) m.setTarget(null);
            } else if (m == null || !isOne(m)) { // he was taken from them: it doesn't count
                data(p).remove(FOUGHT);
                FIGHTS.get().remove(who);
            } else if (Pillagers.beaten(m.getHealth(), m.getMaxHealth())) won(p, m);
            else if (!p.isAlive() || Forms.isDowned(p) || Pillagers.beaten(p.getHealth(), p.getMaxHealth())) end(p, "lost");
            else if (p.level() != level || m.distanceTo(p) > Pillagers.FLED) end(p, "fled");
            else if (now - f.began() > Pillagers.LONGEST) end(p, "draw");
            else if (!reads(p)) { // the setting, or their game mode
                data(p).remove(FOUGHT);
                end(p, null);
            } else if (m.getTarget() != p) m.setTarget(p);
        }
    }

    /** The fight is over, and they let each other be. */
    private static void end(ServerPlayer p, @Nullable String how) {
        Fight f = FIGHTS.get().remove(p.getUUID());
        if (f == null) return;
        Known k = known(p);
        k.truceWith = f.captain();
        k.warned = -1;
        if (!"broken".equals(how)) k.truceUntil = p.level().getGameTime() + Pillagers.TRUCE;
        ServerLevel level = p.server.getLevel(f.level());
        if (level != null && level.getEntity(f.captain()) instanceof Raider m) letBe(p, m);
        if (how != null) Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.contest." + how);
    }

    private static void won(ServerPlayer p, Raider m) {
        end(p, null);
        earn(p, Pillagers.won(standing(p)), false);
        for (Raider o : around(p.serverLevel(), m)) if (o != m) o.playSound(o.getCelebrateSound(), 1, o.getVoicePitch());
        Notify.news(p, Notify.Tone.NEWS, "vanilla.pillagers.contest.won", VillagerPeople.name(band(p)));
    }

    // ---- frightened off -------------------------------------------------------------------------------------------

    /** A player's Flare or Roar sends a patrol off, if they have at least the health of the strongest there ({@link MonsterSight#flinches}, as for any living monster). */
    public static void frighten(ServerPlayer p, double range) {
        if (!reads(p) || FIGHTS.get().containsKey(p.getUUID())) return;
        List<Raider> there = around(p.serverLevel(), p);
        long now = p.level().getGameTime();
        if (there.stream().noneMatch(m -> m.distanceTo(p) <= range && sees(m, p) && !mind(m).scaredOf(p, now) && (m.getTarget() == p || band(p).ordinal() <= Band.WARY.ordinal()))) return;
        double strongest = there.stream().mapToDouble(Raider::getMaxHealth).max().orElse(0);
        if (!MonsterSight.flinches(false, true, strongest, p.getMaxHealth())) {
            Notify.bar(p, Notify.Tone.NOTE, "vanilla.pillagers.unmoved");
            return;
        }
        for (Raider m : there) {
            Mind mind = mind(m);
            mind.scaredOf = p.getUUID();
            mind.scaredUntil = now + Pillagers.RUNS;
            mind.angry.remove(p.getUUID());
            letGo(m, p);
            m.getNavigation().stop();
            if (!m.isPatrolLeader() || !m.hasPatrolTarget()) continue; // one at home comes back
            Vec3 way = m.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(Pillagers.LEAVES);
            m.setPatrolTarget(m.blockPosition().offset((int) way.x, 0, (int) way.z));
        }
        Notify.bar(p, Notify.Tone.NEWS, "vanilla.pillagers.frightened");
    }

    // ---- what they do with their bodies ----------------------------------------------------------------------------

    /** It runs from who frightened it, its crossbow down. */
    public static final class RunOff extends Goal {
        private final Raider mob;

        private RunOff(Raider mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private ServerPlayer from() {
            Mind mind = MINDS.get().get(mob.getUUID());
            if (mind == null || mind.scaredOf == null || mob.level().getGameTime() >= mind.scaredUntil || !isOne(mob)) return null;
            return mob.getServer().getPlayerList().getPlayer(mind.scaredOf) instanceof ServerPlayer p && p.level() == mob.level() && mob.distanceTo(p) < Pillagers.RUNS_TO ? p : null;
        }

        @Override
        public boolean canUse() { return from() != null; }

        @Override
        public void start() { LoweredCrossbow.lower(mob, true); }

        @Override
        public void stop() {
            LoweredCrossbow.lower(mob, false);
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (from() instanceof ServerPlayer p) MonsterReads.walkAway(mob, p);
        }
    }

    /**
     * It stops and faces somebody it is Wary of, its crossbow down, and steps back from who comes near: further from a body with
     * Intimidate. The captain gives no ground. The others do the same about whoever fights him.
     */
    public static final class HoldOff extends Goal {
        private final Raider mob;
        @Nullable private ServerPlayer faced;
        private boolean away;

        private HoldOff(Raider mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private ServerPlayer faces() {
            if (!on() || mob.getTarget() != null || !(mob.level() instanceof ServerLevel level) || level.players().isEmpty() || !isOne(mob) || fightOf(mob) != null) return null;
            ServerPlayer nearest = null;
            for (ServerPlayer p : level.players()) {
                if (!reads(p) || nearest != null && mob.distanceTo(p) >= mob.distanceTo(nearest)) continue;
                if (looksOn(mob, p) || mob.distanceTo(p) <= Pillagers.WATCHES && !angryOrScared(mob, p) && band(p) == Band.WARY && sees(mob, p)) nearest = p;
            }
            return nearest;
        }

        @Override
        public boolean canUse() { return (faced = faces()) != null; }

        @Override
        public void start() {
            mob.getNavigation().stop();
            LoweredCrossbow.lower(mob, true);
        }

        @Override
        public void stop() {
            LoweredCrossbow.lower(mob, false);
            mob.getNavigation().stop();
            faced = null;
            away = false;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            ServerPlayer p = faced;
            if (p == null) return;
            double distance = mob.distanceTo(p);
            boolean leads = mob.isCaptain();
            if (!leads && distance < MonsterSight.BACKED_OFF && MonsterSight.backsAway(false, true, Forms.abilities(p)) && !offers(p) && MonsterReads.walkAway(mob, p)) {
                away = true;
                return;
            }
            if (away) mob.getNavigation().stop();
            away = false;
            mob.getLookControl().setLookAt(p, 30, 30);
            if (!leads && distance < Pillagers.KEEPS_OFF && !offers(p)) MonsterReads.stepBack(mob, p);
        }

        /** Whether they hold meat out. Nobody steps back from that. */
        private static boolean offers(ServerPlayer p) { return p.isShiftKeyDown() && (p.getMainHandItem().is(Tags.Items.FOODS_RAW_MEAT) || p.getOffhandItem().is(Tags.Items.FOODS_RAW_MEAT)); }
    }

    // ---- for tests -----------------------------------------------------------------------------------------------

    /** Forgets all that was between a player and them, for the test tools. */
    public static void forget(ServerPlayer p) {
        p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(DATA);
        KNOWN.get().remove(p.getUUID());
        FIGHTS.get().remove(p.getUUID());
    }

    /** Those round a player let them be, for the test tools. */
    public static void settle(ServerPlayer p) { letBe(p, p); }

    public static boolean fightForTest(ServerPlayer p) { return FIGHTS.get().containsKey(p.getUUID()); }

    /** Looks at the villagers round a player and at their body again now. */
    public static Band bandForTest(ServerPlayer p) {
        known(p).bandAt = Long.MIN_VALUE / 2;
        return band(p);
    }
}

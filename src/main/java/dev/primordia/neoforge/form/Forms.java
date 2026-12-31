package dev.primordia.neoforge.form;

import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.skill.BodySkills;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.crown.ArenaBody;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.DietRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SyncFormPayload;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Playing as your creature. Your design becomes your body: other players see it, its stats replace yours
 * (health, speed, attack, armour, jump, size) and its parts' abilities and diet apply to you. You keep your
 * own inventory, hunger and tools, so survival works as usual.
 */
public final class Forms {
    private Forms() {}

    /** How long a downed player has to be revived by a teammate, and how close a teammate must be for it. */
    public static final int PLAYER_DOWNED_TICKS = 30 * 20;
    public static final double TEAMMATE_RANGE = 64;

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> downed = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a downed player's count, reset by a restart
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Boolean>> guarded = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: downed players a packmate stands over
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> byNest = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: ticks until a downed player by a Nest gets up
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> recentMeals = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: recent meals for the full-belly rule

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Forms::loggedIn);
        NeoForge.EVENT_BUS.addListener(Forms::respawned);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Forms::cloned);
        NeoForge.EVENT_BUS.addListener(Forms::changedDimension);
        NeoForge.EVENT_BUS.addListener(Forms::startTracking);
        NeoForge.EVENT_BUS.addListener(Forms::tick);
        NeoForge.EVENT_BUS.addListener(Forms::fall);
        NeoForge.EVENT_BUS.addListener(Forms::incomingDamage);
        NeoForge.EVENT_BUS.addListener(Forms::finishEating);
        NeoForge.EVENT_BUS.addListener(Forms::equipmentChanged);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, Forms::death);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Forms::fell);
        NeoForge.EVENT_BUS.addListener(Forms::interact);
        NeoForge.EVENT_BUS.addListener(Forms::loggedOut);
        NeoForge.EVENT_BUS.addListener(Forms::breakSpeed);
        // Downed means down: no tools, blocks, items or attacks until revived (0.25.6; before, it was only slowness).
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> { if (downedHere(e.getEntity())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); } });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> { if (downedHere(e.getEntity())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); } });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock e) -> { if (downedHere(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> { if (downedHere(e.getEntity())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); } });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> { if (downedHere(e.getEntity())) { e.setCanceled(true); e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL); } });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) -> { if (downedHere(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Start e) -> { if (e.getEntity() instanceof Player p && downedHere(p)) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW, (PlayerEvent.BreakSpeed e) -> { if (downedHere(e.getEntity())) e.setCanceled(true); });
        Movement.register();
    }

    // ---- state -------------------------------------------------------------------------------------------

    public static PlayerForm get(Player player) {
        return player.getData(Primordia.FORM);
    }

    public static boolean isEvolved(Player player) {
        return get(player).evolved();
    }

    public static Optional<Genome> genome(Player player) {
        return get(player).genome();
    }

    /** Changes the player's body (empty = back to a normal player), reapplies stats and tells every client. */
    public static void set(ServerPlayer player, Optional<Genome> genome) {
        player.setData(Primordia.FORM, get(player).withBody(genome));
        // The Journal keeps every body worn, for the Lineage tab.
        genome.ifPresent(g -> dev.primordia.neoforge.data.Journals.update(player,
                j -> j.wore(g, dev.primordia.neoforge.clock.WorldClock.day(player.server))));
        dev.primordia.neoforge.stage.Stages.recordSpecies(player);
        applyStats(player);
        player.refreshDimensions();
        sync(player);
    }

    /** What a player's body can do and is worth where they are: in an arena, only what the Creature stage gives. */
    private static CreatureProfile profile(Player player, Genome g) {
        return StatCalculator.profile(dev.primordia.neoforge.arena.ArenaLevel.is(player.level()) ? ArenaBody.of(g) : g, PartDataLoader.INSTANCE);
    }

    /** What a player's body is worth in an arena, wherever they are now. */
    public static Optional<Stats> arenaStats(ServerPlayer p) {
        return genome(p).map(g -> arenaStats(p, StatCalculator.profile(ArenaBody.of(g), PartDataLoader.INSTANCE)));
    }

    private static Stats stats(ServerPlayer p, CreatureProfile profile) {
        return dev.primordia.neoforge.arena.ArenaLevel.is(p.level()) ? arenaStats(p, profile) : profile.stats();
    }

    private static Stats arenaStats(ServerPlayer p, CreatureProfile profile) {
        return ArenaBody.of(profile.stats(), profile.complexity(), dev.primordia.neoforge.data.Evolution.get(p).creatureCap());
    }

    /** An ability's level for this player's body: 0 without it, else 1 to 3 from the best tier of part granting it. */
    public static int abilityLevel(Player player, String ability) {
        return genome(player).map(g -> profile(player, g).level(ability)).orElse(0);
    }

    public static Set<String> abilities(Player player) {
        return genome(player).map(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities()).orElse(Set.of());
    }

    /** The moves and guarded sides of the body a player plays (plain for a normal player). */
    public static dev.primordia.core.companion.MoveRules.Body fight(Player player) {
        return genome(player).map(g -> dev.primordia.core.companion.MoveRules.Body.of(g, PartDataLoader.INSTANCE))
                .orElse(dev.primordia.core.companion.MoveRules.Body.PLAIN);
    }

    public static boolean has(Player player, String ability) {
        return abilities(player).contains(ability);
    }

    public static Diet diet(Player player) {
        return genome(player).map(g -> Diet.of(g, PartDataLoader.INSTANCE)).orElse(Diet.OMNIVORE);
    }

    /** Client only: whether this game's own player is downed, from the last form sync. */
    public static volatile boolean localDowned;

    /** Whether this player is downed, on whichever side the event fires (the client knows only its own player). */
    public static boolean downedHere(Player player) {
        if (!player.level().isClientSide) return isDowned(player);
        return localDowned && player.isLocalPlayer();
    }

    public static boolean isDowned(Player player) {
        return downed.get().containsKey(player.getUUID());
    }

    /** Seconds a downed player has left to be revived (0 when not downed). */
    public static int downedSecondsLeft(Player player) {
        Integer ticks = downed.get().get(player.getUUID());
        return ticks == null ? 0 : (ticks + 19) / 20;
    }

    // ---- sync --------------------------------------------------------------------------------------------

    static SyncFormPayload payload(ServerPlayer p) {
        return new SyncFormPayload(p.getId(), genome(p), isDowned(p), get(p).stage(), dev.primordia.neoforge.tidepool.TidePool.data(p).step(), get(p).born().id(),
                dev.primordia.core.weapon.Design.codes(dev.primordia.neoforge.weapon.Weapons.worn(p).stream().map(dev.primordia.core.weapon.Weapon::design).toList()));
    }

    /** Hears each body and stage told to clients; for tests, whose players have no client. */
    public static java.util.function.Consumer<SyncFormPayload> forTestsSent = m -> { };

    public static void sync(ServerPlayer player) {
        SyncFormPayload msg = payload(player);
        forTestsSent.accept(msg);
        Net.send(player, msg);
        for (ServerPlayer other : player.serverLevel().getChunkSource().chunkMap.getPlayers(player.chunkPosition(), false)) {
            if (other != player) Net.send(other, msg);
        }
    }

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            applyStats(p);
            sync(p);
            if (p.getPersistentData().getBoolean(LEFT_DOWNED)) {
                p.getPersistentData().remove(LEFT_DOWNED);
                Notify.alert(p, "form.forms.left_while_down_so");
                p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
            }
        }
    }

    /** Test hook: what logging out does to a downed player. */
    public static void loggedOutForTest(ServerPlayer p) {
        loggedOut(new PlayerEvent.PlayerLoggedOutEvent(p));
    }

    /** Test hook: what logging back in does. */
    public static void loggedInForTest(ServerPlayer p) {
        loggedIn(new PlayerEvent.PlayerLoggedInEvent(p));
    }

    private static void respawned(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            clearDowned(p);
            applyStats(p);
            // Vanilla filled the new player's health before the body's extra hearts were on.
            if (!e.isEndConquered()) p.setHealth(p.getMaxHealth());
            sync(p);
            dev.primordia.neoforge.entity.CreatureEntity.bringCompanions(p, e.isEndConquered());
        }
    }

    /** Coming back from the End makes a new player with the old one's health, cut to 20: put it back once the body is on. */
    private static void cloned(PlayerEvent.Clone e) {
        if (e.isWasDeath() || !(e.getEntity() instanceof ServerPlayer p)) return;
        applyStats(p);
        p.setHealth(e.getOriginal().getHealth());
    }

    private static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { applyStats(p); sync(p); }
    }

    private static void startTracking(PlayerEvent.StartTracking e) {
        if (e.getTarget() instanceof ServerPlayer target && e.getEntity() instanceof ServerPlayer watcher) {
            Net.send(watcher, payload(target));
        }
    }

    /** Saved on a player who logged out while downed: they come back dead, so leaving can't dodge a death (0.16.4). */
    static final String LEFT_DOWNED = "PrimordiaLeftDowned";

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        // Like a downed player who disconnects in Apex Legends or Fortnite: leaving while down counts as dying.
        if (clearDowned(e.getEntity())) e.getEntity().getPersistentData().putBoolean(LEFT_DOWNED, true);
        recentMeals.get().remove(e.getEntity().getUUID());
    }

    // ---- stats ---------------------------------------------------------------------------------------------

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "form_" + name);
    }

    /** On land a body stands 0.5 to 2.5 blocks tall as drawn; its hitbox stops at a human's (see {@link Movement#hitbox}). */
    public static final double MIN_HEIGHT = BodyFit.MIN_HEIGHT, MAX_HEIGHT = BodyFit.MAX_HEIGHT;

    /** How a design fits the world: height, hitbox, eye height, and its proportions' effect on speed and jump. */
    public static BodyFit fit(Genome g) {
        return BodyFit.of(g, PartDataLoader.INSTANCE);
    }

    /** Player scale for a creature: its standing height over a player's 1.8 blocks, within the limits. */
    public static double scaleFor(Genome g) {
        return fit(g).height() / 1.8;
    }

    /** How much bigger than a human the body itself makes this player: 1 without one. Both sides know it, and it costs no look at the body. */
    static double bodyScale(Player p) {
        var inst = p.getAttribute(Attributes.SCALE);
        var mine = inst == null ? null : inst.getModifier(id("scale"));
        return mine == null ? 1 : 1 + mine.amount();
    }

    /** Mean leg reach in blocks once the body is scaled to its clamped height; 0 for a legless body. */
    public static double worldLegReach(Genome g) {
        return fit(g).legReach();
    }

    /** Every modifier a land body has, for one that has none. */
    private static final String[] OF_THE_BODY = {"health", "talent_health", "speed", "attack", "armor", "jump", "scale", "swim", "safe_fall", "step", "reach", "kb_resist", "kb",
            "weapon_rate", "weapon_reach", "running", "claws"};

    public static void applyStats(ServerPlayer p) {
        Optional<Genome> g = genome(p);
        if (g.isEmpty()) {
            for (String n : OF_THE_BODY) remove(p, n);
            dev.primordia.neoforge.tidepool.TidePool.removeStats(p);
            return;
        }
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(p)) {
            // A Spawnling's body follows its growth step, not its parts (see TidePool).
            for (String n : OF_THE_BODY) remove(p, n);
            dev.primordia.neoforge.tidepool.TidePool.applyStats(p);
            return;
        }
        dev.primordia.neoforge.tidepool.TidePool.removeStats(p);
        CreatureProfile profile = profile(p, g.get());
        Stats s = stats(p, profile);
        BodyFit fit = fit(g.get());
        // Growth steps between levels 4 and 5 add up to two hearts, inside the 60 cap.
        int growth = dev.primordia.core.progress.DnaRewards.growthHealth(dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna());
        // Saved with the player, unlike the rest: vanilla cuts the saved health to the maximum while loading, before
        // loggedIn can put the body's hearts back.
        var maxHealth = p.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.addOrReplacePermanentModifier(
                new AttributeModifier(id("health"), clamp(s.health() + growth, 8, 60) - 20, AttributeModifier.Operation.ADD_VALUE));
        modifier(p, Attributes.MOVEMENT_SPEED, "speed", clamp(s.speed() * fit.speedMultiplier() / 0.22 - 1, -0.4, 0.6), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        double running = BodySkills.value(p, Skill.RUNNING);
        modifier(p, Attributes.MOVEMENT_SPEED, "running", SkillRules.pace(running) + dev.primordia.neoforge.skill.Talents.own(p, dev.primordia.core.skill.Boon.SPEED), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        dev.primordia.neoforge.skill.Talents.toughen(p);
        applyGear(p, s);
        double jumpAdd = clamp(s.jump() + fit.jumpBonus() - CompanionRules.VANILLA_JUMP, -0.1, 0.5);
        modifier(p, Attributes.JUMP_STRENGTH, "jump", jumpAdd, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.SCALE, "scale", fit.height() / 1.8 - 1, AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.STEP_HEIGHT, "step", CompanionRules.stepHeight(fit.legReach()) - 0.6, AttributeModifier.Operation.ADD_VALUE);
        // Size in a fight: big bodies reach further, push harder and resist pushes (see CombatRules).
        double scale = fit.height() / 1.8;
        modifier(p, Attributes.ENTITY_INTERACTION_RANGE, "reach", CombatRules.reachBonus(scale), AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.KNOCKBACK_RESISTANCE, "kb_resist", CombatRules.knockbackResistance(scale) + SkillRules.footing(running) + dev.primordia.neoforge.skill.Talents.own(p, dev.primordia.core.skill.Boon.FOOTING), AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ATTACK_KNOCKBACK, "kb", CombatRules.attackKnockback(scale), AttributeModifier.Operation.ADD_VALUE);
        boolean swim = profile.abilities().contains(Abilities.SWIM), glide = profile.abilities().contains(Abilities.GLIDE);
        if (swim) modifier(p, Attributes.WATER_MOVEMENT_EFFICIENCY, "swim", 1.0, AttributeModifier.Operation.ADD_VALUE); else remove(p, "swim");
        // Gliders fall safely from far up; everyone else may drop as far as their own jump climbs higher than a player's.
        double safeFall = glide ? 64 : CompanionRules.safeFallBonus(CompanionRules.VANILLA_JUMP + jumpAdd);
        if (safeFall > 0) modifier(p, Attributes.SAFE_FALL_DISTANCE, "safe_fall", safeFall, AttributeModifier.Operation.ADD_VALUE); else remove(p, "safe_fall");
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void modifier(ServerPlayer p, Holder<Attribute> attr, String name, double amount, AttributeModifier.Operation op) {
        var inst = p.getAttribute(attr);
        if (inst != null) inst.addOrUpdateTransientModifier(new AttributeModifier(id(name), amount, op));
    }

    /** Whether a player strikes with a creature's body, so that what they hold only adds to it: not before they have one, nor as a Spawnling. */
    public static boolean strikesWithBody(ServerPlayer p) { return genome(p).isPresent() && !dev.primordia.neoforge.stage.Stages.isSpawnling(p); }

    /** What the thing in hand adds to a plain attribute. */
    private static double held(ServerPlayer p, Holder<Attribute> attr) {
        double[] sum = {0};
        p.getMainHandItem().forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (a, m) -> {
            if (a.is(attr) && m.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += m.amount();
        });
        return sum[0];
    }

    /** What the thing in hand would add to a bare hand's blow, but for what depends on whom it strikes. */
    public static double heldAttack(ServerPlayer p) { return held(p, Attributes.ATTACK_DAMAGE); }

    /**
     * The body's attack and pace in place of the held thing's ({@link CombatRules#held}), and its defence counted against the armour worn
     * ({@link CombatRules#bodyBonusWithGear}).
     */
    static void applyGear(ServerPlayer p, Stats s) {
        modifier(p, Attributes.ATTACK_SPEED, "claws", SkillRules.blows(BodySkills.value(p, Skill.CLAWS)), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        // What it does to the damage is in WeaponBlows: the attribute is what the body's other moves go by too.
        var worn = dev.primordia.neoforge.weapon.Weapons.inUse(p).map(dev.primordia.core.weapon.Weapon::stats).orElse(null);
        double held = heldAttack(p);
        double armour = gearBonus(p, Attributes.ARMOR, "armor");
        modifier(p, Attributes.ATTACK_DAMAGE, "attack", CombatRules.playerBodyAttack(s.attack() - 1) + CombatRules.held(held, worn != null) - held,
                AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ARMOR, "armor", CombatRules.bodyBonusWithGear(s.defence(), armour, CombatRules.ARMOUR_OVERLAP),
                AttributeModifier.Operation.ADD_VALUE);
        modifier(p, Attributes.ATTACK_SPEED, "weapon_rate", (worn == null ? 0 : worn.rate() - p.getAttributeBaseValue(Attributes.ATTACK_SPEED)) - held(p, Attributes.ATTACK_SPEED),
                AttributeModifier.Operation.ADD_VALUE);
        if (worn == null) remove(p, "weapon_reach");
        else modifier(p, Attributes.ENTITY_INTERACTION_RANGE, "weapon_reach", worn.reach(), AttributeModifier.Operation.ADD_VALUE);
    }

    /** What gear adds to an attribute: its value without the base and without the body's own modifier. */
    private static double gearBonus(ServerPlayer p, net.minecraft.core.Holder<Attribute> attr, String bodyModifier) {
        var inst = p.getAttribute(attr);
        if (inst == null) return 0;
        var mine = inst.getModifier(id(bodyModifier));
        return Math.max(0, inst.getValue() - inst.getBaseValue() - (mine == null ? 0 : mine.amount()));
    }

    /** Re-weigh body against gear whenever a hand or armour slot changes. */
    private static void equipmentChanged(net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || dev.primordia.neoforge.stage.Stages.isSpawnling(p)) return;
        // The event fires before vanilla swaps the item's own modifiers, so re-weigh once that has happened.
        p.server.execute(() -> genome(p).ifPresent(g -> {
            applyGear(p, stats(p, profile(p, g)));
            dev.primordia.neoforge.weapon.HeldThings.changed(p);
        }));
    }

    private static void remove(ServerPlayer p, String name) {
        for (Holder<Attribute> a : new Holder[]{Attributes.MAX_HEALTH, Attributes.MOVEMENT_SPEED, Attributes.ATTACK_DAMAGE, Attributes.ARMOR,
                Attributes.JUMP_STRENGTH, Attributes.SCALE, Attributes.WATER_MOVEMENT_EFFICIENCY, Attributes.SAFE_FALL_DISTANCE,
                Attributes.STEP_HEIGHT, Attributes.ENTITY_INTERACTION_RANGE, Attributes.KNOCKBACK_RESISTANCE, Attributes.ATTACK_KNOCKBACK,
                Attributes.ATTACK_SPEED}) {
            var inst = p.getAttribute(a);
            if (inst != null) inst.removeModifier(id(name));
        }
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    // ---- abilities ---------------------------------------------------------------------------------------

    private static final ResourceLocation SPRINT = id("sprint");

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        UUID uuid = p.getUUID();
        if (downed.get().containsKey(uuid)) {
            if (p.tickCount % 10 == 0 && guarded.get().containsKey(uuid) && !dev.primordia.neoforge.entity.BondFights.isStoodOver(p)) {
                guarded.get().remove(uuid);
                if (guardianLost(p)) return;
            }
            if (nestTick(p)) return;
            // Forgiving downs (0.25): the clock stops while an ally stands with you.
            boolean held = allyHolding(p);
            int left = downed.get().get(uuid) - (held ? 0 : 1);
            if (left <= 0 && !threatened(p)) {
                getUpAlone(p); // nobody came, but nothing is hunting you either
            } else if (left <= 0) {
                dieDowned(p);
            } else {
                downed.get().put(uuid, left);
                weaken(p);
                // Every second, so the count reads as a clock; it says so when an ally beside you is holding it.
                if (p.tickCount % 20 == 0 && !dev.primordia.neoforge.entity.BondFights.isStoodOver(p)) p.displayClientMessage(Component.literal((dev.primordia.neoforge.tidepool.TidePool.isSpawnling(p)
                        ? "You're down. A teammate can swim up to you to revive you (" : "You're down. A teammate can feed you to revive you (")
                        + (left + 19) / 20 + "s" + (held ? ", held while an ally is beside you" : "") + ")").withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (p.tickCount % 1200 == 0) recentMeals.get().computeIfPresent(uuid, (k, v) -> v > 1 ? v - 1 : null);
        if (!isEvolved(p) || p.tickCount % 5 != 0) return;
        if (p.tickCount % 20 == 0 && !p.getAbilities().invulnerable) {
            genome(p).ifPresent(g -> p.causeFoodExhaustion((float) DietRules.upkeepExhaustionPerSecond(
                    StatCalculator.profile(g, PartDataLoader.INSTANCE).complexity())));
        }

        if (dev.primordia.neoforge.stage.Stages.isSpawnling(p)) return; // land abilities wait until it crawls ashore
        Set<String> ab = abilities(p);
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            if (ab.contains(Abilities.SPRINT) && p.isSprinting())
                speed.addOrUpdateTransientModifier(new AttributeModifier(SPRINT, CombatRules.PLAYER_SPRINT_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            else speed.removeModifier(SPRINT);
        }
        // With the elements off, any swim part means you never drown (PlayerElements keeps the breath otherwise).
        if (!dev.primordia.neoforge.dwell.PlayerElements.on() && (ab.contains(Abilities.SWIM) || ab.contains(Abilities.GILLS)) && p.isInWater())
            p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 60, 0, true, false));
        // Glowing eyes see in the dark (kept above 10 s so night vision never flickers).
        if (ab.contains(Abilities.NIGHT_EYES) && p.tickCount % 40 == 0
                && p.level().getMaxLocalRawBrightness(p.blockPosition()) < 8)
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false));
        if (ab.contains(Abilities.INTIMIDATE) && p.tickCount % CompanionRules.INTIMIDATE_INTERVAL_TICKS == 0) {
            for (Monster m : p.level().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(CompanionRules.INTIMIDATE_RADIUS))) {
                if (m.getTarget() == p) {
                    m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
                    m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0));
                }
            }
        }
    }

    /** Hands matter but never lock you out: see {@link CompanionRules#mineSpeed}. */
    private static void breakSpeed(PlayerEvent.BreakSpeed e) {
        Player p = e.getEntity();
        Optional<Genome> g = genome(p);
        if (g.isEmpty()) return;
        boolean graspers = g.get().parts().stream().anyMatch(pl -> PartDataLoader.INSTANCE.get(pl.partId())
                .map(d -> d.slot().is(dev.primordia.core.part.PartSlot.ARM)).orElse(false));
        boolean tool = p.getMainHandItem().get(DataComponents.TOOL) != null;
        double attack = StatCalculator.profile(g.get(), PartDataLoader.INSTANCE).stats().attack();
        boolean dig = has(p, Abilities.DIG);
        boolean soft = e.getState().is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL);
        e.setNewSpeed((float) (e.getNewSpeed() * CompanionRules.mineSpeed(graspers, tool, attack, dig, soft)));
    }

    private static void fall(LivingFallEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (has(p, Abilities.GLIDE)) e.setDamageMultiplier(0);
        // Your own jump never hurts to land, a block lower included. Measured here, not as an attribute: low gravity makes every jump higher.
        double forgiven = CompanionRules.playerFallForgiven(p.getAttributeValue(Attributes.JUMP_STRENGTH) + p.getJumpBoostPower(), p.getGravity(),
                p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE));
        e.setDistance((float) Math.max(0, e.getDistance() - forgiven));
    }

    /** Bites from an evolved player hit harder on an opening or from behind; downed players can't be hurt except by /kill. */
    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof Player victim && isDowned(victim) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            e.setCanceled(true);
            return;
        }
        if (e.getEntity() instanceof ServerPlayer victim && isEvolved(victim) && e.getAmount() > 0) {
            // Your body has guarded and soft sides too: plates and armoured legs take the front, a shell the back.
            var hit = dev.primordia.neoforge.entity.HitSides.of(victim, e.getSource());
            if (hit != null && hit != dev.primordia.core.companion.MoveRules.HitKind.PLAIN) {
                e.setAmount((float) (e.getAmount() * hit.multiplier));
                dev.primordia.neoforge.entity.HitSides.feedback(victim, hit, e.getSource());
            }
            dev.primordia.neoforge.entity.PartHooks.onHurt(victim, abilities(victim), e.getSource());
        }
        if (e.getSource().getDirectEntity() instanceof ServerPlayer attacker && e.getSource().getEntity() == attacker) {
            if (isDowned(attacker)) { e.setCanceled(true); return; }
            // Bite is skill, not luck (decided 16 Dec 2026): it lands on an open creature or from behind.
            double bite = ActiveAbilities.lungeHitting || dev.primordia.neoforge.stage.Stages.isSpawnling(attacker) ? 1
                    : CreatureEntity.biteMultiplier(attacker, has(attacker, Abilities.BITE), e.getEntity());
            // Familiar pack creatures follow up when you hit an opening.
            if (e.getEntity() instanceof CreatureEntity open && open.isOpen() && !open.isTame())
                dev.primordia.neoforge.entity.BondFights.followUp(attacker, open);
            if (bite > 1) {
                e.setAmount((float) (e.getAmount() * bite));
                var v = e.getEntity();
                dev.primordia.neoforge.voice.Voices.say(attacker, dev.primordia.core.voice.Voice.Utterance.BITE);
                attacker.serverLevel().sendParticles(Motes.HIT.type(), v.getX(), v.getY(0.6), v.getZ(), 8, 0.25, 0.25, 0.25, 0.2);
            }
        }
    }

    // ---- diet and eating ---------------------------------------------------------------------------------

    /**
     * Diet is real: right food feeds you fully (omnivores a little less) and earns DNA; wrong food gives only a
     * quarter of its hunger and a short nausea. Nobody is locked out of eating.
     */
    private static void finishEating(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !isEvolved(p)) return;
        FoodProperties food = e.getItem().get(DataComponents.FOOD);
        if (food == null) return;
        Diet d = diet(p);
        boolean right = d.accepts(CreatureEntity.isMeat(e.getItem()));
        int penalty = DietRules.hungerPenalty(d, right, food.nutrition());
        if (penalty > 0) {
            var fd = p.getFoodData();
            fd.setFoodLevel(Math.max(0, fd.getFoodLevel() - penalty));
            fd.setSaturation(Math.min(fd.getSaturationLevel(), fd.getFoodLevel()));
        }
        if (!right) {
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0));
            p.displayClientMessage(Component.literal(d == Diet.NONE ? "Without a mouth that barely helped. Add one at your Nest."
                    : "That didn't agree with you. You're a " + d.id() + "."), true);
            return;
        }
        int nutrition = food.nutrition();
        if (dev.primordia.neoforge.nether.NetherLife.isNetherPlant(e.getItem())) {
            // Nether plants: a small meal for every body, a full one that pays DNA with a Fungal Maw.
            boolean maw = has(p, Abilities.FUNGIVORE);
            int extra = dev.primordia.core.wild.NetherRules.extraNutrition(maw);
            if (extra > 0) p.getFoodData().eat(extra, dev.primordia.core.wild.NetherRules.MAW_SATURATION);
            if (maw) dev.primordia.neoforge.nether.NetherParts.ateNetherPlant(p, e.getItem());
            if (!dev.primordia.core.wild.NetherRules.paysDna(maw)) return;
            nutrition = dev.primordia.core.wild.NetherRules.MAW_NUTRITION;
        }
        ate(p, nutrition);
    }

    /** {@code p} had a meal that suits its body: DNA for it, less for each one more in a row, and the day's instinct. */
    public static void ate(ServerPlayer p, int nutrition) {
        int meals = recentMeals.get().getOrDefault(p.getUUID(), 0);
        Progression.giveDna(p, DnaRewards.food(nutrition, meals), "ate");
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.EAT);
        recentMeals.get().put(p.getUUID(), meals + 1);
    }

    // ---- downed and revive (co-op) -----------------------------------------------------------------------

    /** True if a teammate of this player is online and close enough to come and help. */
    static boolean teammateNearby(ServerPlayer p) {
        return !p.level().getEntitiesOfClass(Player.class, p.getBoundingBox().inflate(TEAMMATE_RANGE),
                o -> o != p && o.isAlive() && !o.isSpectator() && !isDowned(o) && dev.primordia.neoforge.team.Teams.allied(p, o)).isEmpty();
    }

    /** The teammates of this player lying downed within reviving range. */
    private static java.util.List<ServerPlayer> downedTeammates(ServerPlayer p) {
        return p.level().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(TEAMMATE_RANGE),
                o -> o != p && o.isAlive() && isDowned(o) && dev.primordia.neoforge.team.Teams.allied(p, o));
    }

    /** True if a teammate can still come: one standing close by, or a downed one about to get up by themselves. */
    private static boolean helpNearby(ServerPlayer p) {
        return teammateNearby(p) || downedTeammates(p).stream().anyMatch(Forms::recovering);
    }

    /** The last one standing fell: the teammates lying downed near {@code p} whom nobody can get up any more die too. */
    private static void fallTogether(ServerPlayer p) {
        java.util.List<ServerPlayer> lost = downedTeammates(p).stream()
                .filter(o -> !recovering(o) && !helpNearby(o)).toList();
        for (ServerPlayer o : lost) {
            Notify.alert(o, "form.forms.team_fell");
            dieDowned(o);
        }
    }

    /** A death that wasn't put off by going down. One who was already down had no part in keeping the others alive. */
    private static void fell(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !isDowned(p)) fallTogether(p);
    }

    /** The packmate standing over {@code p} is gone. Returns true if that was the team's last hope and they all die. */
    private static boolean guardianLost(ServerPlayer p) {
        if (downedTeammates(p).isEmpty() || atNest(p) || helpNearby(p)) return false;
        fallTogether(p);
        Notify.alert(p, "form.forms.team_fell");
        dieDowned(p);
        return true;
    }

    /** Ends a downed player's wait with their death. They count as downed until it is done, so {@link #fell} skips them. */
    private static void dieDowned(ServerPlayer p) {
        p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
        clearDowned(p);
        sync(p);
    }

    /** Forgets that a player was downed. Returns whether they were. */
    private static boolean clearDowned(Player p) {
        guarded.get().remove(p.getUUID());
        byNest.get().remove(p.getUUID());
        return downed.get().remove(p.getUUID()) != null;
    }

    /** True if a Nest this player may use is close enough to get them back up. */
    private static boolean atNest(ServerPlayer p) {
        return dev.primordia.neoforge.tribe.Tribes.usableNestNear(p, p.serverLevel(), p.blockPosition(), CompanionRules.DOWNED_NEST_RANGE).isPresent();
    }

    /** True if this downed player is about to get up without a teammate: by a Nest, or with a packmate standing over them. */
    private static boolean recovering(ServerPlayer p) {
        return dev.primordia.neoforge.entity.BondFights.isStoodOver(p) || atNest(p);
    }

    /** By a Nest a downed player gets up after a short rest, and their clock waits. Returns true while there; leaving starts it over. */
    private static boolean nestTick(ServerPlayer p) {
        UUID id = p.getUUID();
        if (p.tickCount % 10 == 0) {
            if (atNest(p)) byNest.get().putIfAbsent(id, CompanionRules.DOWNED_NEST_TICKS);
            else byNest.get().remove(id);
        }
        Integer left = byNest.get().get(id);
        if (left == null) return false;
        if (left <= 1) {
            getUp(p, CompanionRules.REVIVE_HEALTH);
            Notify.event(p, "creature", "form.forms.got_up_by_nest");
            return true;
        }
        byNest.get().put(id, left - 1);
        weaken(p);
        if (p.tickCount % 20 == 0 && !dev.primordia.neoforge.entity.BondFights.isStoodOver(p))
            p.displayClientMessage(Notify.text("form.forms.down_by_nest", (left + 18) / 20).withStyle(ChatFormatting.GREEN), true);
        return true;
    }

    /** Keeps a downed player slow and harmless; lapses by itself soon after they are up. */
    private static void weaken(ServerPlayer p) {
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 5, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 10, 10, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 10, 5, false, false));
    }

    private static void getUp(ServerPlayer p, double health) {
        clearDowned(p);
        p.setHealth(Math.max(1, p.getMaxHealth() * (float) health));
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        p.removeEffect(MobEffects.WEAKNESS);
        p.removeEffect(MobEffects.DIG_SLOWDOWN);
        sync(p);
    }

    /** Whether nobody can get this downed player up again: no teammate on their feet, and no companion over them. */
    public static boolean pastHelp(ServerPlayer p) { return isDowned(p) && !helpNearby(p) && !recovering(p); }

    /** Out of a fight that kills nobody: whoever was downed there stands up. */
    public static void standUp(ServerPlayer p) {
        if (isDowned(p)) getUp(p, CompanionRules.REVIVE_HEALTH);
    }

    /** A downed player held the give up key: they die now instead of waiting for the clock. */
    public static void giveUp(ServerPlayer p) {
        if (isDowned(p) && p.isAlive()) dieDowned(p);
    }

    private static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && goesDown(p, e.getSource())) e.setCanceled(true);
    }

    /** What would kill this player only downs them, if anyone can still get them up. False if it kills them. */
    public static boolean goesDown(ServerPlayer p, net.minecraft.world.damagesource.DamageSource source) {
        if (!isEvolved(p) || isDowned(p) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // Going down needs someone who can get you up. The last one standing dies, and the downed ones with them (see fell).
        // By a Nest they go down with the others instead, since the Nest gets them back up to help.
        boolean team = helpNearby(p) || !downedTeammates(p).isEmpty() && atNest(p);
        // Alone: a Loyal pack creature close by may stand over you instead (once per in-game day).
        var guardian = team ? java.util.Optional.<CreatureEntity>empty() : dev.primordia.neoforge.entity.BondFights.standOver(p);
        if (!team && guardian.isEmpty()) return false;
        p.setHealth(1);
        int ticks = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.DOWNED_SECONDS) * 20;
        guardian.ifPresent(c -> c.standOver(p));
        if (guardian.isPresent()) guarded.get().put(p.getUUID(), true);
        downed.get().put(p.getUUID(), Math.max(ticks, dev.primordia.core.companion.BondPerks.STAND_OVER_REVIVE_TICKS + 20));
        dev.primordia.neoforge.progress.Prompts.meet(p, "downed");
        sync(p);
        if (!team) return true;
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o != p && dev.primordia.neoforge.team.Teams.allied(p, o)) o.sendSystemMessage(Component.literal(p.getName().getString()
                    + (dev.primordia.neoforge.tidepool.TidePool.isSpawnling(p) ? " is down! Swim up to them within " : " is down! Feed them within ")
                    + ticks / 20 + " seconds to revive them.").withStyle(ChatFormatting.RED));
        }
        return true;
    }

    /** Right-click a downed teammate with food they can eat to revive them. */
    private static void interact(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof ServerPlayer target) || !(e.getEntity() instanceof ServerPlayer helper)) return;
        if (!isDowned(target) || !dev.primordia.neoforge.team.Teams.allied(helper, target)) return;
        ItemStack stack = e.getItemStack();
        if (stack.get(DataComponents.FOOD) == null || !diet(target).accepts(CreatureEntity.isMeat(stack))) return;
        if (Shaken.stops(helper)) {
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            return;
        }
        stack.consume(1, helper);
        revive(target, helper);
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    public static void revive(ServerPlayer p, net.minecraft.world.entity.LivingEntity by) {
        dev.primordia.neoforge.entity.BossThreat.gotUp(by, p);
        getUp(p, CompanionRules.REVIVE_HEALTH);
        Notify.event(p, "creature", "form.forms.revived_by", by.getName().getString());
    }

    /** The clock ran out somewhere safe: the player gets up by themselves, weaker than a revive leaves them. */
    static void getUpAlone(ServerPlayer p) {
        getUp(p, CompanionRules.SELF_RECOVER_HEALTH);
        Notify.event(p, "creature", "form.forms.got_up_alone");
    }

    /** True if a living, standing player allied with {@code who} is close enough to hold its revive clock. */
    public static boolean allyHolding(net.minecraft.world.entity.LivingEntity who) {
        return !who.level().getEntitiesOfClass(Player.class, who.getBoundingBox().inflate(CompanionRules.DOWNED_HOLD_RANGE),
                o -> o != who && o.isAlive() && !o.isSpectator() && !isDowned(o) && dev.primordia.neoforge.team.Teams.allied(o, who)).isEmpty();
    }

    /** True if a hostile mob, or anything hunting {@code who} or its side, is within the safe range. */
    public static boolean threatened(net.minecraft.world.entity.LivingEntity who) {
        return !who.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, who.getBoundingBox().inflate(CompanionRules.DOWNED_SAFE_RANGE),
                m -> m != who && m.isAlive() && !(m instanceof CreatureEntity c && c.isDowned()) && !dev.primordia.neoforge.team.Teams.allied(m, who)
                        && (m instanceof net.minecraft.world.entity.monster.Enemy
                            || (m.getTarget() != null && (m.getTarget() == who || dev.primordia.neoforge.team.Teams.allied(m.getTarget(), who))))).isEmpty();
    }

    /** Test hook: knock a player down as if they had died with a teammate near. */
    public static void knockDownForTest(ServerPlayer p) {
        p.setHealth(1);
        downed.get().put(p.getUUID(), PLAYER_DOWNED_TICKS);
    }

    /** Test hook. */
    public static void forceSync(ServerPlayer p) {
        PacketDistributor.sendToPlayer(p, payload(p));
    }
}

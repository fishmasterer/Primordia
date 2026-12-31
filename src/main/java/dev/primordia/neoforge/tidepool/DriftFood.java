package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.progress.Keys;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.PoolJoy;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/**
 * Drift Food, the Spawnling's only food. Plant bits drift off kelp, seagrass and sea pickles (and, more rarely, off
 * open water as plankton) around each Spawnling; meat bits come off fish and micro-swimmers that are hurt or killed
 * nearby. Swimming into a bit eats it: growth, DNA, a little hunger, and a mark in the food log that sets the diet.
 */
public final class DriftFood {
    private DriftFood() {}

    /** How often each Spawnling's surroundings shed food, how far, and how many bits may be around it at once. */
    static final int SHED_TICKS = 40, SHED_RANGE = 6, MAX_NEARBY = 10;
    /** How far below the Spawnling shedding looks for food plants, so kelp on a deep seabed still feeds it. */
    static final int SHED_BELOW = 6;
    /** Hunger from one bit. */
    static final int PLANT_HUNGER = 1, MEAT_HUNGER = 2;
    /** Meat on a fish or squid, before {@link TidePoolRules#killBits}. */
    static final int MEAT_PER_KILL = 2;
    /** How far past its body a Spawnling reaches a bit to eat it, in blocks: forgiving at hatchling size in 3D. */
    static final double EAT_REACH = 0.4;
    /** Meat a kill leaves when no Spawnling made it (a hunter eating), and how long it lasts: a scrap to snatch, not a farm. */
    static final int SCAVENGE_MEAT = 1, SCAVENGE_LIFE = 200;
    /** How often the life around each Spawnling is topped up, in ticks. */
    static final int POPULATE_TICKS = 60;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(DriftFood::tick);
        NeoForge.EVENT_BUS.addListener(DriftFood::hurt);
        NeoForge.EVENT_BUS.addListener(DriftFood::died);
        FeedingSpot.register();
        WaterPowers.register();
        SwimPartsAshore.register();
        SeaDefence.register();
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !TidePool.isSpawnling(p) || p.isSpectator()) return;
        if (p.tickCount % 2 == 0) {
            eatNearby(p);
            brush(p);
        }
        if (p.tickCount % SHED_TICKS == 0 && p.tickCount >= heldUntil(p)) shed(p);
        if (p.tickCount % GlowMorsels.TICKS == 20) GlowMorsels.tick(p);
        if (p.tickCount % FeedingSpot.TICKS == 0) FeedingSpot.tick(p);
        if (p.tickCount % POPULATE_TICKS == 0) MicroSwimmer.populate(p);
        if (p.tickCount % (4 * POPULATE_TICKS) == 90) PoolFind.populate(p);
        if (p.tickCount % 20 == 0) TidePool.giantsSnap(p);
        if (p.tickCount % 20 == 10) SeaDefence.poison(p);
        if (p.tickCount % SwimParts.FILTER_TICKS == 0) filter(p);
    }

    // ---- filter feeding --------------------------------------------------------------------------------------

    /** Where each Spawnling was at the last filter check, and the growth it has filtered toward its next logged plant. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Vec3>> filterAt = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: last filter check spot
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Integer>> filtered = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: growth toward the next logged plant
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<java.util.UUID>> toldFilter = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashSet<>()); // memory-only: a hint shown once

    /**
     * A filter mouth held still in open deep water strains plankton ({@link SwimParts#filters}): a little growth
     * each check, and a plant in the food log for every plant morsel's worth, so it still points to a plant diet.
     */
    public static void filter(ServerPlayer p) {
        Vec3 last = filterAt.get().put(p.getUUID(), p.position());
        if (last == null || Forms.isDowned(p)) return;
        double speed = last.distanceTo(p.position()) / SwimParts.FILTER_TICKS;
        SpawnlingData d = TidePool.data(p);
        var body = Forms.genome(p);
        if (body.isEmpty() || !TidePool.inWater(p) || !SwimParts.filters(body.get(), TidePool.deepWater(p), SeaDefence.inCover(p), speed,
                TidePoolRules.fullSize(d.growth()))) return;
        int f = filtered.get().merge(p.getUUID(), SwimParts.FILTER_GROWTH, Integer::sum);
        FoodLog food = d.food();
        if (f >= SwimParts.FILTER_PER_PLANT) {
            filtered.get().remove(p.getUUID());
            food = food.eat(false);
            p.getFoodData().eat(PLANT_HUNGER, 0.3f);
            p.heal(TidePoolRules.BITE_HEAL);
        }
        grow(p, d, SwimParts.FILTER_GROWTH, food);
        p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE,
                p.getX(), p.getY() + p.getBbHeight() * 0.6, p.getZ(), 3, 0.1, 0.05, 0.1, 0.01);
        if (toldFilter.get().add(p.getUUID()))
            Notify.bar(p, Notify.Tone.NEWS, "tidepool.drift_food.holding_still_filter_mouth");
    }

    /** Forgets a player's filter state when they leave (called on logout). */
    public static void forget(java.util.UUID id) {
        filterAt.get().remove(id);
        filtered.get().remove(id);
        toldFilter.get().remove(id);
        hunted.get().remove(id);
        brushed.get().remove(id);
        GlowMorsels.forget(id);
    }

    // ---- weeds ------------------------------------------------------------------------------------------------

    /** When each Spawnling last shook weeds. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Integer>> brushed = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: a few seconds' rest

    private static int heldUntil(ServerPlayer p) {
        Integer at = brushed.get().get(p.getUUID());
        // A new body in this world counts its ticks from 0 again.
        return at == null || at > p.tickCount ? 0 : at + PoolJoy.WEED_HOLD;
    }

    /** Weeds swum through at speed let go of their bits at once, and then of none for a while ({@link PoolJoy#WEED_BITS}). */
    public static void brush(ServerPlayer p) {
        Integer at = brushed.get().get(p.getUUID());
        if (at != null && at <= p.tickCount && p.tickCount - at < PoolJoy.WEED_REST || !p.isSprinting() && !p.isSwimming() || Forms.isDowned(p)
                || p.getKnownMovement().length() < PoolJoy.WEED_SPEED) return;
        BlockPos b = BlockPos.containing(p.getBoundingBox().getCenter());
        if (isFoodPlant(p.level().getBlockState(b))) shake(p, b);
    }

    /** This plant is shaken (and see {@link #brush}). */
    public static void shake(ServerPlayer p, BlockPos b) {
        brushed.get().put(p.getUUID(), p.tickCount);
        var rng = p.getRandom();
        for (int i = 0; i < PoolJoy.WEED_BITS; i++) {
            DriftMorsel m = spawn(p.serverLevel(), Vec3.atCenterOf(b).add(rng.nextDouble() * 0.8 - 0.4, rng.nextDouble() * 0.5 - 0.1, rng.nextDouble() * 0.8 - 0.4), false);
            m.setDeltaMovement((rng.nextDouble() - 0.5) * 0.12, 0.05, (rng.nextDouble() - 0.5) * 0.12);
        }
        p.serverLevel().playSound(null, b, PrimordiaSounds.TIDE_RUSTLE.get(), SoundSource.BLOCKS, 0.7f, 0.95f + 0.1f * rng.nextFloat());
        joy(p, PoolJoy.Moment.WEEDS, 0, Vec3.atCenterOf(b), null);
    }

    /** Has this Spawnling's own client show that something paid off. */
    static void joy(ServerPlayer p, PoolJoy.Moment what, int value, Vec3 at, @javax.annotation.Nullable net.minecraft.world.entity.Entity whom) {
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SpawnlingJoyPayload(what.ordinal(), value, (float) at.x, (float) at.y, (float) at.z, whom == null ? -1 : whom.getId()));
    }

    // ---- shedding ------------------------------------------------------------------------------------------

    public static boolean isFoodPlant(BlockState s) {
        return s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.SEA_PICKLE);
    }

    /**
     * Drops plant bits by water plants near the Spawnling, up to {@link #MAX_NEARBY} around it. The more food plants
     * around, the more fall at once ({@link FeedingSpots#bedShed}), so a thick kelp bed is worth swimming to.
     */
    public static void shed(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int nearby = level.getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(SHED_RANGE + 4)).size();
        int friends = TidePool.spawnlingsNear(p, SHED_RANGE + 4);
        int cap = TidePoolRules.sharedCap(MAX_NEARBY, friends);
        if (nearby >= cap) return;
        var rng = p.getRandom();
        BlockPos at = p.blockPosition();
        java.util.List<BlockPos> plants = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            BlockPos b = at.offset(rng.nextInt(2 * SHED_RANGE + 1) - SHED_RANGE, rng.nextInt(SHED_BELOW + 3) - SHED_BELOW, rng.nextInt(2 * SHED_RANGE + 1) - SHED_RANGE);
            if (level.getFluidState(b).is(FluidTags.WATER) && isFoodPlant(level.getBlockState(b))) plants.add(b);
        }
        int n = Math.min(FeedingSpots.bedShed(plants.size()), cap - nearby);
        for (int i = 0; i < n; i++)
            spawn(level, Vec3.atCenterOf(plants.get(i)).add(rng.nextDouble() * 0.4 - 0.2, 0.2, rng.nextDouble() * 0.4 - 0.2), false);
        if (n > 0) return;
        // Open water: plankton, and never too little of it. Like the cell stage's sea of floating plant bits, a
        // Spawnling far above the seabed (a deep or wide ocean) always has a few bits within reach.
        int plantBits = level.getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(SHED_RANGE + 4), m -> !m.isMeat()).size();
        if (rng.nextDouble() >= FeedingSpots.planktonChance(plantBits / Math.max(1, friends))) return;
        for (int i = 0; i < 8; i++) {
            BlockPos b = at.offset(rng.nextInt(9) - 4, rng.nextInt(3) - 1, rng.nextInt(9) - 4);
            if (!level.getFluidState(b).is(FluidTags.WATER)) continue;
            spawn(level, Vec3.atCenterOf(b).add(rng.nextDouble() * 0.6 - 0.3, rng.nextDouble() * 0.6 - 0.3, rng.nextDouble() * 0.6 - 0.3), false);
            return;
        }
    }

    public static DriftMorsel spawn(ServerLevel level, Vec3 pos, boolean meat) {
        DriftMorsel m = DriftMorsel.create(level, pos, meat);
        level.addFreshEntity(m);
        return m;
    }

    /** Meat bits come off a fish or squid hurt near a Spawnling (one) or killed (three). */
    private static void hurt(LivingDamageEvent.Post e) {
        // 0.14.1: hurting a fish no longer sheds meat (hit-and-release farmed it); only a kill does.
    }

    private static void died(LivingDeathEvent e) {
        boolean byYou = e.getSource().getEntity() instanceof ServerPlayer sp && TidePool.isSpawnling(sp);
        // A hunter that ate leaves the fish alone for a while.
        if (e.getSource().getEntity() instanceof MicroSwimmer hunter) hunter.fed();
        if (bleeds(e.getEntity())) {
            // Your kill leaves food you can eat: a mouth for plants alone gets what the prey had grazed.
            if (byYou) meat(e.getEntity(), TidePoolRules.killBits(e.getEntity() instanceof MicroSwimmer m ? m.kind().meat : MEAT_PER_KILL), 0,
                    Forms.diet((ServerPlayer) e.getSource().getEntity()) != Diet.HERBIVORE);
            else meat(e.getEntity(), SCAVENGE_MEAT, SCAVENGE_LIFE, true);
        }
        // The Old One pays its fighters itself (OldOne.beaten).
        if (e.getEntity() instanceof MicroSwimmer m && m.kind() != MicroSwimmers.Kind.OLD_ONE && e.getSource().getEntity() instanceof ServerPlayer p && TidePool.isSpawnling(p)
                && !TidePoolRules.fullSize(TidePool.data(p).growth()))
        {
            pay(p, m);
            findPart(p, m);
            // Killed by what it wears or knocked, not by a bite: that feeds it too, so a plant eater lives by its defences.
            if (WaterPowers.partHit()) growBy(p, TidePoolRules.PART_KILL_GROWTH, false);
            // A Leechling eaten gives back what it took.
            if (m.kind() == MicroSwimmers.Kind.LEECHLING) growBy(p, dev.primordia.core.tidepool.TidePoolLife.LEECH_GROWTH_BACK, false);
        }
        if (byYou && e.getEntity() instanceof MicroSwimmer m && m.kind() != MicroSwimmers.Kind.OLD_ONE) {
            ServerPlayer p = (ServerPlayer) e.getSource().getEntity();
            joy(p, PoolJoy.Moment.KILL, m.kind().dna, m.getBoundingBox().getCenter(), m);
            MicroSwimmer.scatter(p, m);
        }
    }

    /** The hunt DNA of each Spawnling since its last size-up, which the next one counts ({@link TidePoolRules#sizeDna}). */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Integer>> hunted = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: hunt DNA since the last size-up

    /** The DNA of a swimmer killed or driven off, once for each swimmer, whichever comes first. */
    private static void pay(ServerPlayer p, MicroSwimmer m) {
        if (!m.payOnce()) return;
        dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.POOL_HUNTS);
        Progression.giveDna(p, m.kind().dna, TidePool.DNA_HUNT);
        hunted.get().merge(p.getUUID(), m.kind().dna, Integer::sum);
        // Hunting together pays: teammates' Spawnlings close by get an assist share.
        for (ServerPlayer o : p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(TidePoolRules.HUNT_SHARE_RANGE),
                o -> o != p && TidePool.isSpawnling(o) && !TidePoolRules.fullSize(TidePool.data(o).growth())
                        && dev.primordia.neoforge.team.Teams.allied(p, o)))
            Progression.giveDna(o, TidePoolRules.huntAssist(m.kind().dna), TidePool.DNA_HUNT);
    }

    /**
     * A hunter on this Spawnling was driven off by its spikes, poison, zap or looks, or shaken off its back: that pays what a
     * kill does, the same DNA and as many bits of food, of the kind this Spawnling eats. An idle player earns nothing by it.
     */
    static void drivenOff(ServerPlayer p, MicroSwimmer m) {
        if (!TidePoolRules.fullSize(TidePool.data(p).growth()) && WaterPowers.stillTicks(p) < IDLE_TICKS) {
            pay(p, m);
            meat(m, TidePoolRules.killBits(m.kind().meat), 0, eatsMeat(p));
        }
        joy(p, PoolJoy.Moment.DRIVEN, m.kind().dna, m.getBoundingBox().getCenter(), m);
        // The bigger it is, the deeper its yelp.
        m.level().playSound(null, m.blockPosition(), PrimordiaSounds.TIDE_YELP.get(), SoundSource.HOSTILE, 0.9f, (float) net.minecraft.util.Mth.clamp(1.35 - m.kind().height, 0.6, 1.3));
        MicroSwimmer.scatter(p, m);
    }

    /** A Spawnling that has held still this long (10 seconds) is not driving anything off. */
    static final int IDLE_TICKS = 200;

    /** Which food this Spawnling's kind is: what its mouth takes, or with a mouth for both what it has mostly eaten. */
    static boolean eatsMeat(ServerPlayer p) {
        Diet mouth = Forms.diet(p);
        if (mouth == Diet.HERBIVORE || mouth == Diet.CARNIVORE) return mouth == Diet.CARNIVORE;
        FoodLog food = TidePool.data(p).food();
        return food.meat() > food.plant() || food.meat() == food.plant() && p.getRandom().nextBoolean();
    }

    /**
     * A micro-swimmer you kill may leave one of the found swim parts it wears (SwimParts.FOUND_ON): spikes from a
     * Shellmite, quills from a Stingbell, a jet fin from a Glimmerfry, and so on.
     */
    static void findPart(ServerPlayer p, MicroSwimmer m) {
        var body = m.genome().orElse(null);
        if (body == null) return;
        EvolutionData d = Evolution.get(p);
        var part = SwimParts.dropFrom(body, d.unlockedParts(), p.getRandom().nextDouble(), p.getRandom().nextDouble());
        if (part.isEmpty()) return;
        Evolution.set(p, d.unlock(part.get()));
        PartOffers.settle(p); // one of an open choice may have just been found
        TidePool.syncProgress(p);
        dev.primordia.neoforge.data.Journals.foundPart(p, part.get(), dev.primordia.core.journal.PartFind.SWIMMER);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Component.translatable("primordia.tidepool.found_part",
                Component.literal(Progression.prettyPart(part.get())).withStyle(ChatFormatting.YELLOW), m.kind().name).withStyle(ChatFormatting.AQUA));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 1.8f);
    }

    private static boolean bleeds(LivingEntity v) {
        return (v instanceof AbstractFish || v instanceof Squid || v instanceof dev.primordia.neoforge.entity.CreatureEntity c && TidePool.isMicroSwimmer(c))
                && v.level() instanceof ServerLevel;
    }

    private static void meat(LivingEntity v, int n, int life, boolean meat) {
        ServerLevel level = (ServerLevel) v.level();
        if (level.getEntitiesOfClass(ServerPlayer.class, v.getBoundingBox().inflate(16), TidePool::isSpawnling).isEmpty()) return;
        for (int i = 0; i < n; i++) {
            DriftMorsel m = spawn(level, v.position().add(0, v.getBbHeight() / 2, 0), meat);
            if (life > 0) m.setLife(life);
        }
    }

    // ---- eating ----------------------------------------------------------------------------------------------

    public static void eatNearby(ServerPlayer p) {
        double pull = dev.primordia.neoforge.phone.PhoneCompass.on(p) ? TidePoolRules.PULL_PHONE : TidePoolRules.PULL;
        List<DriftMorsel> near = p.serverLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(pull));
        if (near.isEmpty()) return;
        var reach = p.getBoundingBox().inflate(EAT_REACH);
        Diet diet = Forms.diet(p);
        boolean pulls = TidePool.inWater(p) && !Forms.isDowned(p);
        for (DriftMorsel m : near) {
            if (!m.isAlive()) continue;
            if (!reach.intersects(m.getBoundingBox())) {
                if (pulls && (m.isGlow() ? diet != Diet.NONE : diet.accepts(m.isMeat()))) m.pull(p.getBoundingBox().getCenter());
                continue;
            }
            if (m.isGlow()) {
                if (diet == Diet.NONE || TidePoolRules.fullSize(TidePool.data(p).growth())) continue;
                eatGlow(p, m.getBoundingBox().getCenter());
                m.eaten();
                continue;
            }
            if (!eat(p, m.isMeat(), m.getBoundingBox().getCenter())) continue;
            m.discard();
        }
    }

    /** A glowing morsel: three bites' worth at once. It is neither plant nor meat, so it says nothing about the diet. */
    public static void eatGlow(ServerPlayer p, Vec3 at) {
        p.getFoodData().eat(MEAT_HUNGER, 0.5f);
        if (!Forms.isDowned(p)) p.heal(PoolJoy.GLOW_HEAL);
        joy(p, PoolJoy.Moment.GLOW, 0, at, null);
        SpawnlingData d = TidePool.data(p);
        grow(p, d, PoolJoy.GLOW_GROWTH, d.food());
    }

    public static boolean eat(ServerPlayer p, boolean meat) {
        return eat(p, meat, p.getBoundingBox().getCenter());
    }

    /** The Spawnling eats one bit. False if its mouth can't take that food (it ignores the bit). */
    private static boolean eat(ServerPlayer p, boolean meat, Vec3 at) {
        Diet diet = Forms.diet(p);
        if (!diet.accepts(meat)) {
            if (p.tickCount % 60 == 0) p.displayClientMessage(Component.literal(diet == Diet.NONE ? "You have no mouth to eat with."
                    : "Your mouth can't eat " + (meat ? "meat" : "plants") + "."), true);
            return false;
        }
        SpawnlingData d = TidePool.data(p);
        int before = d.growth();
        p.getFoodData().eat(meat ? MEAT_HUNGER : PLANT_HUNGER, 0.3f);
        p.serverLevel().playSound(p, p.blockPosition(), PrimordiaSounds.EAT.get(), SoundSource.PLAYERS, 0.25f, 1.9f); // its own client plays its own (PoolJoys)
        joy(p, meat ? PoolJoy.Moment.MEAT : PoolJoy.Moment.PLANT, 0, at, null);
        // Food pays no DNA (TidePoolRules.PLANT_DNA and MEAT_DNA are 0): growth steps, kills and crawling ashore do.
        if (!TidePoolRules.fullSize(before) && (meat ? TidePoolRules.MEAT_DNA : TidePoolRules.PLANT_DNA) > 0)
            Progression.giveDna(p, meat ? TidePoolRules.MEAT_DNA : TidePoolRules.PLANT_DNA, TidePool.DNA_DRIFT);
        if (!Forms.isDowned(p)) p.heal(TidePoolRules.BITE_HEAL);
        grow(p, d, meat ? TidePoolRules.MEAT_GROWTH : TidePoolRules.PLANT_GROWTH, d.food().eat(meat));
        return true;
    }

    /** Adds growth from something other than a morsel (a sucker ride, a Leechling eaten), logging a meat if asked. */
    public static void growBy(ServerPlayer p, int gain, boolean meat) {
        SpawnlingData d = TidePool.data(p);
        if (meat) p.getFoodData().eat(MEAT_HUNGER, 0.3f);
        grow(p, d, gain, meat ? d.food().eat(true) : d.food());
    }

    /** Adds growth and the new food log, and pays out any growth steps reached. */
    private static void grow(ServerPlayer p, SpawnlingData d, int gain, FoodLog food) {
        int before = d.growth(), after = before + gain;
        TidePool.set(p, d.withGrowth(after).withFood(food));
        int[] steps = TidePoolRules.stepsReached(before, after);
        int size = TidePoolRules.size(after);
        int sizes = size - TidePoolRules.size(before);
        if (sizes > 0) {
            Integer had = hunted.get().remove(p.getUUID());
            int dna = TidePoolRules.sizeDna(had == null ? 0 : had) + (sizes - 1) * TidePoolRules.SIZE_DNA;
            if (dna > 0) Progression.giveDna(p, dna, TidePool.DNA_GROWTH);
        }
        if (steps.length == 0 && sizes > 0) sizedUp(p, size);
        for (int step : steps) grew(p, step);
        TidePool.syncProgress(p);
    }

    /** A size-up inside a step ({@link TidePoolRules#SIZE_GROWTH}): a little bigger, with a ring of bubbles and a note, one higher each time. */
    static void sizedUp(ServerPlayer p, int size) {
        Forms.applyStats(p);
        p.refreshDimensions();
        ServerLevel level = p.serverLevel();
        double r = p.getBbWidth() * 0.9 + 0.1, y = p.getY() + p.getBbHeight() / 2;
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * 2 * i / 10, x = Math.cos(a), z = Math.sin(a);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, p.getX() + x * r, y, p.getZ() + z * r, 0, x, 0.1, z, 0.12);
        }
        int note = TidePoolRules.sizeInStep(size) - 1;
        level.playSound(p, p.blockPosition(), PrimordiaSounds.TIDE_POP.get(), SoundSource.PLAYERS, 0.35f, PoolJoy.note(note));
        joy(p, PoolJoy.Moment.SIZE, note, p.getBoundingBox().getCenter(), null);
    }

    /** A growth step reached: bigger, DNA, new swim parts, and at full size the call to leave the pool, with every way out. */
    static void grew(ServerPlayer p, int step) {
        EvolutionData d = Evolution.get(p);
        for (String part : SwimParts.newAt(step)) d = d.unlock(part);
        Evolution.set(p, d);
        Progression.giveDna(p, TidePoolRules.stepDna(step), TidePool.DNA_GROWTH);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        p.serverLevel().playSound(p, p.blockPosition(), PrimordiaSounds.TIDE_STEP.get(), SoundSource.PLAYERS, 0.5f, 1);
        joy(p, PoolJoy.Moment.STEP, step, p.getBoundingBox().getCenter(), null);
        if (step >= TidePoolRules.STEPS) {
            boolean sink = p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && SinkCave.dig(p, p.blockPosition()).isPresent();
            Notify.event(p, "tidepool", sink ? "tidepool.way_out.full_sink" : "tidepool.drift_food.re_full_grown_swim", dev.primordia.neoforge.progress.Keys.sneak());
            Notify.news(p, Notify.Tone.NEWS, sink ? "tidepool.way_out.others_sink" : "tidepool.way_out.others");
        } else {
            String parts = String.join(", ", SwimParts.newAt(step).stream().map(Progression::prettyPart).toList());
            Notify.news(p, Notify.Tone.NEWS, "tidepool.drift_food.grew_growth", step, TidePoolRules.STEPS, (parts.isEmpty() ? "." : ". New swim parts: " + parts + "."));
            // Say how to use them now, while it matters: the mate call is the only way into the Swim Editor.
            if (!parts.isEmpty() && !Mates.met(p) && !Mates.waiting(p))
                dev.primordia.neoforge.util.Notify.news(p, Component.literal(Evolution.get(p).dna() >= TidePoolRules.MATE_CALL_DNA
                        ? "Press " : "Earn " + TidePoolRules.MATE_CALL_DNA + " DNA, then press ")
                        .append(Keys.stance()).append(" to call a mate and try them on.")
                        .withStyle(ChatFormatting.GRAY));
        }
        PartOffers.offer(p, step);
        MicroSwimmer.outgrown(p, step);
        // What is new in the water at this size is met, not announced: see client/PoolMeetings.
    }
}

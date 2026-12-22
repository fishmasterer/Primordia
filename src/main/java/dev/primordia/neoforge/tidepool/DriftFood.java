package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.progress.Keys;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.MicroSwimmers;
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
    static final int SHED_TICKS = 30, SHED_RANGE = 6, MAX_NEARBY = 10;
    /** How far below the Spawnling shedding looks for food plants, so kelp on a deep seabed still feeds it. */
    static final int SHED_BELOW = 6;
    /** Hunger from one bit. */
    static final int PLANT_HUNGER = 1, MEAT_HUNGER = 2;
    /** Meat bits a fish, squid or micro-swimmer leaves when a Spawnling kills it near you. */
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
        if (p.tickCount % 2 == 0) eatNearby(p);
        if (p.tickCount % SHED_TICKS == 0) shed(p);
        if (p.tickCount % FeedingSpot.TICKS == 0) FeedingSpot.tick(p);
        if (p.tickCount % POPULATE_TICKS == 0) MicroSwimmer.populate(p);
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
            if (byYou) meat(e.getEntity(), e.getEntity() instanceof MicroSwimmer m ? m.kind().meat : MEAT_PER_KILL, 0);
            else meat(e.getEntity(), SCAVENGE_MEAT, SCAVENGE_LIFE);
        }
        // The Old One pays its fighters itself (OldOne.beaten).
        if (e.getEntity() instanceof MicroSwimmer m && m.kind() != MicroSwimmers.Kind.OLD_ONE && e.getSource().getEntity() instanceof ServerPlayer p && TidePool.isSpawnling(p)
                && !TidePoolRules.fullSize(TidePool.data(p).growth()))
        {
            Progression.giveDna(p, m.kind().dna, TidePool.DNA_HUNT);
            findPart(p, m);
            // A Leechling eaten gives back what it took.
            if (m.kind() == MicroSwimmers.Kind.LEECHLING) growBy(p, dev.primordia.core.tidepool.TidePoolLife.LEECH_GROWTH_BACK, false);
            // Hunting together pays: teammates' Spawnlings close by get an assist share.
            for (ServerPlayer o : p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(TidePoolRules.HUNT_SHARE_RANGE),
                    o -> o != p && TidePool.isSpawnling(o) && !TidePoolRules.fullSize(TidePool.data(o).growth())
                            && dev.primordia.neoforge.team.Teams.allied(p, o)))
                Progression.giveDna(o, TidePoolRules.huntAssist(m.kind().dna), TidePool.DNA_HUNT);
        }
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
        dev.primordia.neoforge.data.Journals.foundPart(p, part.get(), dev.primordia.core.journal.PartFind.SWIMMER);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Component.translatable("primordia.tidepool.found_part",
                Component.literal(Progression.prettyPart(part.get())).withStyle(ChatFormatting.YELLOW), m.kind().name).withStyle(ChatFormatting.AQUA));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.5f, 1.8f);
    }

    private static boolean bleeds(LivingEntity v) {
        return (v instanceof AbstractFish || v instanceof Squid || v instanceof dev.primordia.neoforge.entity.CreatureEntity c && TidePool.isMicroSwimmer(c))
                && v.level() instanceof ServerLevel;
    }

    private static void meat(LivingEntity v, int n, int life) {
        ServerLevel level = (ServerLevel) v.level();
        if (level.getEntitiesOfClass(ServerPlayer.class, v.getBoundingBox().inflate(16), TidePool::isSpawnling).isEmpty()) return;
        for (int i = 0; i < n; i++) {
            DriftMorsel m = spawn(level, v.position().add(0, v.getBbHeight() / 2, 0), true);
            if (life > 0) m.setLife(life);
        }
    }

    // ---- eating ----------------------------------------------------------------------------------------------

    public static void eatNearby(ServerPlayer p) {
        List<DriftMorsel> near = p.serverLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(EAT_REACH));
        for (DriftMorsel m : near) {
            if (!m.isAlive()) continue;
            if (!eat(p, m.isMeat())) return;
            m.discard();
        }
    }

    /** The Spawnling eats one bit. False if its mouth can't take that food (it ignores the bit). */
    public static boolean eat(ServerPlayer p, boolean meat) {
        Diet diet = Forms.diet(p);
        if (!diet.accepts(meat)) {
            if (p.tickCount % 60 == 0) p.displayClientMessage(Component.literal(diet == Diet.NONE ? "You have no mouth to eat with."
                    : "Your mouth can't eat " + (meat ? "meat" : "plants") + "."), true);
            return false;
        }
        SpawnlingData d = TidePool.data(p);
        int before = d.growth();
        p.getFoodData().eat(meat ? MEAT_HUNGER : PLANT_HUNGER, 0.3f);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.EAT.get(), SoundSource.PLAYERS, 0.25f, 1.9f);
        // Food pays no DNA (TidePoolRules.PLANT_DNA and MEAT_DNA are 0): growth steps, kills and crawling ashore do.
        if (!TidePoolRules.fullSize(before) && (meat ? TidePoolRules.MEAT_DNA : TidePoolRules.PLANT_DNA) > 0)
            Progression.giveDna(p, meat ? TidePoolRules.MEAT_DNA : TidePoolRules.PLANT_DNA, TidePool.DNA_DRIFT);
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
        for (int step : TidePoolRules.stepsReached(before, after)) grew(p, step);
        TidePool.syncProgress(p);
    }

    /** A growth step reached: bigger, DNA, new swim parts, and at full size the call to go ashore. */
    static void grew(ServerPlayer p, int step) {
        EvolutionData d = Evolution.get(p);
        for (String part : SwimParts.newAt(step)) d = d.unlock(part);
        Evolution.set(p, d);
        Progression.giveDna(p, TidePoolRules.stepDna(step), TidePool.DNA_GROWTH);
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.6f);
        if (step >= TidePoolRules.STEPS) {
            Notify.event(p, "tidepool", "tidepool.drift_food.re_full_grown_swim");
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
        // Something new lives in the water at this size, as each layer of flOw or each size in Feeding Frenzy brings.
        for (MicroSwimmers.Kind k : MicroSwimmers.newAt(step))
            dev.primordia.neoforge.util.Notify.news(p, Notify.text("tidepool.drift_food.new_in_water", k.name, hint(k)).withStyle(k.threat() ? ChatFormatting.GOLD : ChatFormatting.GREEN));
    }

    /** One line on what a newly met kind does. */
    static String hint(MicroSwimmers.Kind k) {
        return switch (k) {
            case STINGBELL -> "It drifts and never chases, but stings anything that touches it.";
            case SHELLMITE -> "Slow and armoured, it creeps along the bottom. Hard to crack, full of meat.";
            case LURKJAW -> "It lies still on the seabed and lunges at what swims close. Watch the bottom.";
            case GULPER -> "Bigger than you will ever be here. Everything flees it, and so should you.";
            case KELPCOIL -> "It hunts in the kelp and seagrass, where hiding no longer saves you, but it never leaves the weeds. Open water is safe from it.";
            case RINGFIN -> "It circles you, closer each lap, then darts in for a nip. Time your bite as it passes.";
            case LEECHLING -> "It latches onto your back and drains your growth. Dash, scrape it off on kelp, or zap it.";
            case SPITFRY -> "It keeps its distance and fires slow spines. Dodge them, or put kelp between you.";
            case BLOATFIN -> "Harmless until crowded or bitten, then it swells and shoves. Bite it when it shrinks back.";
            case DRIFTJAW -> "Slow, and it never gives up. You can always outswim it.";
            case PEBBLESHELL -> "It can't be eaten or hurt. Swim into it and it flies, hitting whatever is in the way.";
            case POPBLADDER -> "A drifting sac. Bite it and it bursts into plant bits, with a shove.";
            case SEEPLING -> "Bite it and it lives, leaking meat as it flees. Follow it to keep feeding.";
            case NIPPER -> "It darts in, bites once, flees and comes back. One bite kills it, if you catch it.";
            case OLD_ONE -> "The Old One. It passes as a shadow and harms only what swims into its mouth. At step 4, bite it to fight: after each move a spot on its side glows, and only bites there count.";
            case LINKWORM -> "A chain of segments with a biting head. Only the last segment can be bitten off, and each one lost makes it faster.";
            default -> "";
        };
    }
}

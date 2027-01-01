package dev.primordia.neoforge.nest;

import dev.primordia.core.companion.FieldSkills;
import dev.primordia.core.companion.FieldSkills.Skill;
import dev.primordia.core.companion.Resting;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.nest.NestService;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;

/**
 * Field skills in the world ({@link FieldSkills} has the rules and numbers): once a second each player's pack does
 * what its bodies are best at. A creature told to stay, downed, or far from its owner does nothing.
 */
public final class PackSkills {
    private PackSkills() {}

    /** What a creature keeps for its field skill and its care. Not saved: a restart only starts the waits again. */
    public static final class Field {
        private Genome body;
        private Map<String, Integer> days = Map.of();
        private Skill skill = Skill.NONE;
        /** When a skill that comes now and then may come again; -1 before it first walked with its owner. */
        private long next = -1;
        private Vec3 lastFind;
        /** When this Gatherer may harvest again, and this Scout warn of a creeper again. */
        private long farmNext, creeperNext;
        /** When it last took damage, and the creature it cares for at the Nest as a Healer. */
        long hurtAt = Long.MIN_VALUE / 2;
        CreatureEntity patient;
    }

    /** One player's pack: the last blow the player took or dealt, its last healing pulse, where the owner was, and who they struck first. */
    private static final class Pack {
        long fought = Long.MIN_VALUE / 2, mended = Long.MIN_VALUE / 2, struckAt;
        Vec3 was;
        int still;
        LivingEntity struck;
    }

    private static final ServerScoped<Map<UUID, Pack>> PACKS = ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: fights and pulses

    /** The client's answer for one of its own creatures by entity id, from the pack display's data. */
    public static IntFunction<Skill> clientSkill = id -> Skill.NONE;

    static void register() {
        WorldClock.everyPlayer(20, PackSkills::tick);
        NeoForge.EVENT_BUS.addListener(PackSkills::hunterHits);
        NeoForge.EVENT_BUS.addListener(PackSkills::damaged);
        NeoForge.EVENT_BUS.addListener(PackSkills::digging);
    }

    private static Pack of(UUID owner) { return PACKS.get().computeIfAbsent(owner, k -> new Pack()); }

    /** The field skill a creature's body and service give it, whether or not it walks in a pack now. */
    public static Skill skill(CreatureEntity c) {
        Genome body = c.genome().orElse(null);
        if (body == null) return Skill.NONE;
        Field f = c.field;
        if (body != f.body || !c.work.days().equals(f.days)) {
            f.body = body;
            f.days = Map.copyOf(c.work.days());
            f.skill = FieldSkills.of(NestJobs.ratings(c.genome(), f.days), NestService.seasoned(f.days));
        }
        return f.skill;
    }

    /** Test hook: gives a creature this skill whatever its body, until its body or service changes. */
    public static void giveForTest(CreatureEntity c, String role, boolean strong) {
        c.field.body = c.genome().orElseThrow();
        c.field.days = Map.copyOf(c.work.days());
        c.field.skill = new Skill(role, strong);
    }

    /** Test hook: how long ago the pack last fought, and that its skills are due now. */
    public static void readyForTest(ServerPlayer p, List<CreatureEntity> pack, long sinceFight) {
        Pack own = of(p.getUUID());
        own.fought = p.level().getGameTime() - sinceFight;
        own.mended = Long.MIN_VALUE / 2;
        for (CreatureEntity c : pack) {
            c.field.next = 0;
            c.field.hurtAt = own.fought;
        }
    }

    private static boolean inPack(CreatureEntity c) {
        return c.isAlive() && c.isTame() && c.groupOwner().isEmpty() && c.order().inPack();
    }

    /** Walking with its owner now, so its skill works. */
    private static boolean walks(CreatureEntity c, Player p) {
        return inPack(c) && c.isOwnedBy(p) && !c.isDowned() && !c.isOrderedToSit() && c.distanceToSqr(p) <= FieldSkills.REACH * FieldSkills.REACH;
    }

    private static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(FieldSkills.REACH), c -> walks(c, p));
    }

    /** One second of the pack's skills. */
    public static void tick(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return;
        Pack own = of(p.getUUID());
        Vec3 at = p.position();
        own.still = own.was != null && own.was.distanceToSqr(at) < 0.25 ? own.still + 1 : 0;
        own.was = at;
        List<CreatureEntity> pack = pack(p);
        if (pack.isEmpty()) return;
        heal(p, own, pack);
        for (CreatureEntity c : pack) {
            Skill s = skill(c);
            if (s.is(Roles.GATHERER)) farm(p, c);
            if (s.is(JobCatalogue.SCOUT)) creeper(p, c);
            switch (s.role()) {
                case JobCatalogue.HAULER -> haul(p, own, c, s);
                case Roles.GUARD, JobCatalogue.SCOUT, Roles.GATHERER -> now(p, c, s);
                default -> {}
            }
        }
    }

    /** A skill that comes now and then: tried each second once its wait is over, and waits again after it worked. */
    private static void now(ServerPlayer p, CreatureEntity c, Skill s) {
        long now = p.level().getGameTime();
        boolean guard = s.is(Roles.GUARD);
        if (c.field.next < 0) c.field.next = guard ? now : now + FieldSkills.every(s) / 2;
        if (now < c.field.next) return;
        boolean done = guard ? draw(p, c, s) : s.is(JobCatalogue.SCOUT) ? spot(p, c) : find(p, c, s);
        if (done) c.field.next = now + FieldSkills.every(s);
        else if (!guard) c.field.next = now + 100; // looking round costs more than checking who attacks
    }

    // ---- healer --------------------------------------------------------------------------------------------------

    private static void heal(ServerPlayer p, Pack own, List<CreatureEntity> pack) {
        long now = p.level().getGameTime();
        List<CreatureEntity> healers = pack.stream().filter(c -> skill(c).is(JobCatalogue.HEALER) && !dev.primordia.neoforge.form.Shaken.is(c))
                .sorted(Comparator.comparing(c -> !skill(c).strong())).toList();
        for (CreatureEntity c : healers) {
            if (!FieldSkills.mends(now, own.mended, skill(c).strong())) continue;
            LivingEntity hurt = mostHurt(p, own, c, now);
            if (hurt == null) continue;
            dev.primordia.neoforge.entity.BossThreat.healed(c, hurt, FieldSkills.MENDS);
            hurt.heal(FieldSkills.MENDS);
            own.mended = now;
            p.serverLevel().sendParticles(Motes.BOND.type(), hurt.getX(), hurt.getY() + hurt.getBbHeight(), hurt.getZ(), 1, 0.2, 0.1, 0.2, 0);
            return;
        }
    }

    /** The most hurt of the owner and the pack who have fallen back near this Healer, never itself and never a downed one. */
    private static LivingEntity mostHurt(ServerPlayer p, Pack own, CreatureEntity healer, long now) {
        double r = FieldSkills.MEND_REACH * FieldSkills.MEND_REACH;
        List<LivingEntity> near = new ArrayList<>(p.serverLevel().getEntitiesOfClass(CreatureEntity.class, healer.getBoundingBox().inflate(FieldSkills.MEND_REACH),
                c -> c != healer && inPack(c) && c.isOwnedBy(p) && !c.isDowned() && FieldSkills.rested(now, c.field.hurtAt, c.getTarget() != null)));
        if (!Forms.isDowned(p) && FieldSkills.rested(now, own.fought, false)) near.add(p);
        return near.stream().filter(e -> e.getHealth() < e.getMaxHealth() && e.distanceToSqr(healer) <= r)
                .min(Comparator.comparingDouble(e -> e.getHealth() / e.getMaxHealth())).orElse(null);
    }

    /** A blow taken, or one the player deals, starts that one's own wait for the Healer again. */
    private static void damaged(LivingDamageEvent.Post e) {
        if (e.getEntity().level().isClientSide || e.getNewDamage() <= 0) return;
        long now = e.getEntity().level().getGameTime();
        if (e.getEntity() instanceof CreatureEntity c) c.field.hurtAt = now;
        Entity by = e.getSource().getEntity();
        if (e.getEntity() instanceof ServerPlayer p) of(p.getUUID()).fought = now;
        if (by instanceof ServerPlayer p) of(p.getUUID()).fought = now;
        // The one the owner struck first stays the pack's mark until it dies or is left alone.
        if (by instanceof ServerPlayer p && e.getEntity() != p) {
            Pack own = of(p.getUUID());
            if (own.struck == null || !own.struck.isAlive() || own.struck.level() != p.level() || now - own.struckAt > FieldSkills.MARK_TICKS) own.struck = e.getEntity();
            if (own.struck == e.getEntity()) own.struckAt = now;
        }
    }

    /** One of a player's own that goes with them, or waits where it was told to, gets well slowly once its fight is over. */
    public static void rest(CreatureEntity c) {
        if (!inPack(c) || c.isDowned() || c.isKnockedOut() || c.getHealth() >= c.getMaxHealth()) return;
        if (Resting.mends(c.level().getGameTime(), c.field.hurtAt, c.getTarget() != null)) c.heal(Resting.step(c.getMaxHealth()));
    }

    // ---- hunter --------------------------------------------------------------------------------------------------

    private static void hunterHits(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof CreatureEntity c) || c.level().isClientSide || !inPack(c) || c.getOwnerUUID() == null
                || e.getEntity() instanceof Player) return;
        Skill s = skill(c);
        if (!s.is(Roles.HUNTER)) return;
        Pack own = PACKS.get().get(c.getOwnerUUID());
        if (own == null || own.struck != e.getEntity() || c.level().getGameTime() - own.struckAt > FieldSkills.MARK_TICKS) return;
        e.setAmount((float) (e.getAmount() * FieldSkills.hunterDamage(s.strong())));
    }

    // ---- guard ---------------------------------------------------------------------------------------------------

    /** Whatever attacks the owner turns on the Guard for a while. */
    private static boolean draw(ServerPlayer p, CreatureEntity c, Skill s) {
        List<Mob> after = p.serverLevel().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(FieldSkills.DRAW_REACH),
                m -> m.isAlive() && m.getTarget() == p && c.canAttack(m) && !m.isAlliedTo(c));
        if (after.isEmpty()) return false;
        int ticks = s.strong() ? FieldSkills.DRAW_TICKS_STRONG : FieldSkills.DRAW_TICKS;
        for (Mob m : after) {
            boolean boss = m instanceof CreatureEntity w && (w.isApex() || w.isGiant() || w.isAlpha());
            c.drawAttention(m, boss ? ticks / 2 : ticks);
        }
        p.serverLevel().sendParticles(Motes.ANGRY.type(), c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
        return true;
    }

    // ---- scout ---------------------------------------------------------------------------------------------------

    /** Marks an alpha, a Fossil or prey near the Scout with a short glow, whichever it lights on. */
    private static boolean spot(ServerPlayer p, CreatureEntity c) {
        ServerLevel level = p.serverLevel();
        List<Runnable> seen = new ArrayList<>();
        var box = c.getBoundingBox().inflate(FieldSkills.SPOT_REACH);
        Comparator<Entity> near = Comparator.comparingDouble(e -> e.distanceToSqr(c));
        level.getEntitiesOfClass(CreatureEntity.class, box, a -> a.isAlive() && a.isAlpha() && !a.isTame()).stream().min(near)
                .ifPresent(a -> seen.add(() -> mark(p, c, a, "nest.pack_skills.spotted_alpha")));
        level.getEntitiesOfClass(Animal.class, box, a -> !(a instanceof CreatureEntity) && TribeGoals.prey(c, a)).stream().min(near)
                .ifPresent(a -> seen.add(() -> mark(p, c, a, "nest.pack_skills.spotted_prey")));
        BlockPos.findClosestMatch(c.blockPosition(), FieldSkills.FOSSIL_REACH, FieldSkills.FOSSIL_REACH, b -> level.isLoaded(b) && isFossil(level.getBlockState(b)))
                .map(BlockPos::immutable).ifPresent(b -> seen.add(() -> {
                    glow(level, b);
                    tell(p, c, "nest.pack_skills.spotted_fossil");
                }));
        if (seen.isEmpty()) return false;
        seen.get(c.getRandom().nextInt(seen.size())).run();
        return true;
    }

    private static void mark(ServerPlayer p, CreatureEntity c, LivingEntity it, String what) {
        it.addEffect(new MobEffectInstance(MobEffects.GLOWING, FieldSkills.SPOT_TICKS, 0, false, false));
        tell(p, c, what);
    }

    private static void tell(ServerPlayer p, CreatureEntity c, String what) {
        p.displayClientMessage(Notify.text(what, c.getName().getString()), true);
    }

    /** Stone and ores a Builder in the pack helps mine (second vanilla audit, finding 20). */
    static boolean minable(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_NETHER)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
    }

    static boolean isFossil(BlockState s) { return s.is(Primordia.FOSSIL.get()) || s.is(Primordia.NETHER_FOSSIL.get()); }

    /** A glowing copy of the block over it, seen through the rock. It is never saved and goes after a moment. */
    private static void glow(ServerLevel level, BlockPos at) {
        Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level) {
            private int left = FieldSkills.SPOT_TICKS;

            @Override
            public void tick() {
                super.tick();
                if (--left <= 0 || !isFossil(level().getBlockState(at))) discard();
            }

            @Override
            public boolean shouldBeSaved() { return false; }
        };
        CompoundTag tag = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(level.getBlockState(at)));
        d.load(tag);
        d.setPos(at.getX(), at.getY(), at.getZ());
        d.setGlowingTag(true);
        level.addFreshEntity(d);
    }

    // ---- gatherer ------------------------------------------------------------------------------------------------

    /** Food from what really grows beside the way, in country nobody has claimed, once per stretch of road. */
    private static boolean find(ServerPlayer p, CreatureEntity c, Skill s) {
        ServerLevel level = p.serverLevel();
        if (c.field.lastFind == null) c.field.lastFind = p.position();
        if (c.field.lastFind.distanceTo(p.position()) < FieldSkills.FIND_TRAVEL) return false;
        if (dev.primordia.neoforge.claim.Claims.ownerAt(p.server, level.dimension(), c.blockPosition()).isPresent()) return false;
        BlockPos at = BlockPos.findClosestMatch(c.blockPosition(), 5, 2, b -> level.isLoaded(b) && TribeGoals.forageValue(level, b) > 0).orElse(null);
        if (at == null) return false;
        ItemStack found = NestGoals.forage(level, at);
        String what = found.getHoverName().getString();
        give(p, c, found);
        c.field.lastFind = p.position();
        level.playSound(null, at, dev.primordia.neoforge.sound.PrimordiaSounds.TRIBE_GATHER.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
        p.displayClientMessage(Notify.text("nest.pack_skills.found_food", c.getName().getString(), what), true);
        return true;
    }

    /**
     * Harvests one ripe crop near its owner on land the owner may farm, replants it, and hands over the harvest less
     * the seed it planted: the same as picking by hand (second vanilla audit, finding 19). Public for tests.
     */
    public static boolean farm(ServerPlayer p, CreatureEntity c) {
        long now = p.level().getGameTime();
        if (now < c.field.farmNext) return false;
        c.field.farmNext = now + FieldSkills.FARM_EVERY;
        ServerLevel level = p.serverLevel();
        BlockPos at = BlockPos.findClosestMatch(p.blockPosition(), FieldSkills.FARM_REACH, 2, b -> level.isLoaded(b)
                && level.getBlockState(b).getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(level.getBlockState(b))).map(BlockPos::immutable).orElse(null);
        if (at == null) return false;
        if (dev.primordia.neoforge.claim.Claims.ownerAt(p.server, level.dimension(), at).isEmpty()
                || !dev.primordia.neoforge.claim.Claims.may(p, level.dimension(), at, dev.primordia.core.claim.ClaimAction.BREAK)) return false;
        List<ItemStack> drops = reap(level, at, c);
        level.playSound(null, at, SoundEvents.CROP_BREAK, SoundSource.NEUTRAL, 0.6f, 1.0f);
        for (ItemStack d : drops) give(p, c, d);
        return true;
    }

    /** Takes a ripe crop as bare hands would and plants it again: what it gave, less the seed that went back into the ground. */
    public static List<ItemStack> reap(ServerLevel level, BlockPos at, Entity by) {
        BlockState ripe = level.getBlockState(at);
        var crop = (net.minecraft.world.level.block.CropBlock) ripe.getBlock();
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(ripe, level, at, null, by, ItemStack.EMPTY);
        ItemStack seed = ripe.getBlock().getCloneItemStack(level, at, ripe);
        for (ItemStack d : drops) if (!seed.isEmpty() && ItemStack.isSameItem(d, seed)) { d.shrink(1); seed = ItemStack.EMPTY; }
        level.setBlock(at, crop.getStateForAge(0), net.minecraft.world.level.block.Block.UPDATE_ALL);
        return drops.stream().filter(d -> !d.isEmpty()).toList();
    }

    /** Marks a creeper coming after its owner with a glow and a growl, at most once in ten seconds (finding 21). Public for tests. */
    public static boolean creeper(ServerPlayer p, CreatureEntity c) {
        long now = p.level().getGameTime();
        if (now < c.field.creeperNext) return false;
        var near = p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class, p.getBoundingBox().inflate(FieldSkills.CREEPER_REACH),
                k -> k.isAlive() && k.getTarget() == p && !k.hasEffect(MobEffects.GLOWING));
        if (near.isEmpty()) return false;
        var k = near.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).get();
        k.addEffect(new MobEffectInstance(MobEffects.GLOWING, FieldSkills.SPOT_TICKS, 0, false, false));
        p.serverLevel().playSound(null, c.blockPosition(), SoundEvents.WOLF_GROWL, SoundSource.NEUTRAL, 0.8f, 0.9f);
        tell(p, c, "nest.pack_skills.spotted_creeper");
        c.field.creeperNext = now + FieldSkills.CREEPER_EVERY;
        return true;
    }

    private static void give(ServerPlayer p, CreatureEntity c, ItemStack s) {
        if (!p.getInventory().add(s)) c.spawnAtLocation(s); // what fitted has left the stack
    }

    // ---- hauler --------------------------------------------------------------------------------------------------

    /** Picks up what lies round the owner on the move, never what a player threw down, and hands it over at a stop. */
    private static void haul(ServerPlayer p, Pack own, CreatureEntity c, Skill s) {
        if (own.still >= 2) {
            if (c.work.carriedCount() == 0 || c.distanceToSqr(p) > FieldSkills.MEND_REACH * FieldSkills.MEND_REACH) return;
            int before = c.work.carriedCount();
            c.work.unload(st -> {
                p.getInventory().add(st);
                return st;
            });
            if (c.work.carriedCount() < before) pop(p.serverLevel(), c, 1.2f);
            return;
        }
        double reach = s.strong() ? FieldSkills.PICK_REACH_STRONG : FieldSkills.PICK_REACH;
        int room = (s.strong() ? FieldSkills.LOAD_STRONG : FieldSkills.LOAD) - c.work.carriedCount();
        boolean took = false;
        for (ItemEntity i : p.serverLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(reach),
                i -> i.isAlive() && !i.hasPickUpDelay() && i.getAge() >= FieldSkills.LAIN_TICKS && i.getOwner() == null && i.getTarget() == null)) {
            ItemStack left = i.getItem().copy();
            // Saddlebags (Palworld audit, idea 4) take what they can; what doesn't fit is carried as before.
            int before = left.getCount();
            if (c.wearsBags()) left = c.putInBags(left);
            boolean bagged = left.getCount() < before;
            if (!left.isEmpty() && room > 0) {
                ItemStack taken = left.split(Math.min(room, left.getCount()));
                room -= taken.getCount();
                c.work.carry(taken);
                bagged = true;
            }
            if (!bagged) {
                if (room <= 0 && !c.wearsBags()) break;
                continue;
            }
            if (left.isEmpty()) i.discard();
            else i.setItem(left);
            took = true;
        }
        if (took) pop(p.serverLevel(), c, 0.8f);
    }

    private static void pop(ServerLevel level, CreatureEntity c, float pitch) {
        level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4f, pitch);
    }

    // ---- builder -------------------------------------------------------------------------------------------------

    /** Runs on both sides, so the crack on the block keeps time with the server. */
    private static void digging(PlayerEvent.BreakSpeed e) {
        boolean fossil = isFossil(e.getState());
        Player p = e.getEntity();
        if (!fossil && !minable(e.getState())) return;
        if (!fossil && p.hasEffect(MobEffects.DIG_SPEED)) return; // never on top of Haste
        Vec3 at = e.getPosition().map(Vec3::atCenterOf).orElse(p.position());
        double best = 1;
        for (CreatureEntity c : p.level().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(FieldSkills.DIG_REACH),
                c -> p.level().isClientSide || walks(c, p))) {
            Skill s = p.level().isClientSide ? clientSkill.apply(c.getId()) : skill(c);
            if (s.is(Roles.BUILDER)) best = Math.max(best, fossil ? FieldSkills.digSpeed(s.strong()) : FieldSkills.MINE);
        }
        if (best > 1) e.setNewSpeed((float) (e.getNewSpeed() * best));
    }
}

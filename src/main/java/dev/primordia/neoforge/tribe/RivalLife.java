package dev.primordia.neoforge.tribe;

import dev.primordia.core.look.Dress;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalRoutineRules;
import dev.primordia.core.tribe.RivalRoutineRules.Phase;
import dev.primordia.core.tribe.RivalRoutineRules.Role;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The day of a rival camp's members ({@link RivalRoutineRules}): each has a role from its camp's land and works at it
 * by day, sits at the fire at dusk and sleeps at night, while the guards keep their posts and the chief keeps to its
 * Totem and walks round its camp. All of it is for show: nothing here moves a block or changes a record. A member
 * drops it the moment it has someone to fight, and stops to watch a performance or a player who walks up to it.
 *
 * <p>The chief is dressed to be picked out of a crowd: it stands a quarter taller, wears a headdress in its tribe's
 * colour, carries the chief's staff and shows its name from afar.
 */
public final class RivalLife {
    private RivalLife() {}

    static final String TAG_ROLE = "PrimordiaRivalRole", TAG_SLOT = "PrimordiaRivalSlot";
    static final RivalCamps.ResourceLocationHolder CHIEF_SCALE = new RivalCamps.ResourceLocationHolder("rival_chief_scale");
    /** The chief's tool, drawn held like a hunter's spear. */
    public static final String CHIEF_STAFF = "tribe_chief_staff";

    // ---- roles -----------------------------------------------------------------------------------------------------

    /** The kit this rival's camp is built from, read from the land at its Totem ({@link CampPlan#biome}). */
    static String kit(ServerLevel level, RivalTribe r) {
        String id = level.getBiome(RivalCamps.campPos(r)).unwrapKey().map(k -> k.location().toString()).orElse("");
        return CampPlan.biome(id).name();
    }

    /** Gives a member just shown at the camp the first free slot among {@code others} and that slot's role and tool. */
    static void assign(ServerLevel level, RivalTribe r, CreatureEntity c, List<CreatureEntity> others) {
        List<Integer> used = new ArrayList<>();
        for (CreatureEntity o : others) if (o != c && o.getPersistentData().contains(TAG_SLOT)) used.add(o.getPersistentData().getInt(TAG_SLOT));
        int slot = RivalRoutineRules.freeSlot(used);
        Role role = RivalRoutineRules.roleOf(kit(level, r), slot);
        c.getPersistentData().putInt(TAG_SLOT, slot);
        c.getPersistentData().putString(TAG_ROLE, role.id());
        c.setTribeTool(role.tool);
        KinDress.camp(r, c, role);
    }

    /** A rival member's role, if it has one (the chief has none). */
    public static Optional<Role> roleOf(Entity e) {
        return e.getPersistentData().contains(TAG_ROLE) ? Optional.of(Role.of(e.getPersistentData().getString(TAG_ROLE))) : Optional.empty();
    }

    /** Dresses a rival chief to stand out: taller, a headdress in its tribe's colour, the staff, and its name shown. */
    static void dressChief(RivalTribe r, CreatureEntity c) {
        DyeColor dye = DyeColor.byName(CampPlan.colour(r.index()), DyeColor.YELLOW);
        dressChief(c, dye.getTextureDiffuseColor(), RivalRoutineRules.CHIEF_SCALE);
        KinDress.chief(r, c);
    }

    /** The same for any chief, a city's too: this much taller than its people, dressed in {@code colour}. */
    public static void dressChief(CreatureEntity c, int colour, double taller) {
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null && !scale.hasModifier(CHIEF_SCALE.id()))
            scale.addPermanentModifier(new AttributeModifier(CHIEF_SCALE.id(), taller, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        ItemStack hat = new ItemStack(Outfits.HEADDRESS.get());
        hat.set(DataComponents.DYED_COLOR, new DyedItemColor(colour & 0xFFFFFF, false));
        c.setItemSlot(EquipmentSlot.HEAD, hat);
        c.setDropChance(EquipmentSlot.HEAD, 0f); // nobody farms chiefs for hats
        c.setTribeTool(CHIEF_STAFF);
        c.setCustomNameVisible(true);
    }

    /** How much bigger than their people a lord and a ruler are, and how tall the smallest of them stands, in blocks. */
    private static final double LORD = 1.2, RULER = 1.4, LORD_TALL = 1.9, RULER_TALL = 2.2, MOST = 3;

    /** Dresses who leads a city's troops on the roads: bigger than those they lead, in a cloak of their side's colour, a ruler with a crown. */
    public static void cloak(CreatureEntity c, int colour, boolean ruler, int look) {
        c.setDress(Dress.pack(ruler ? Dress.Job.RULER : Dress.Job.LORD, colour, look));
        tower(c, ruler ? RULER : LORD, ruler ? RULER_TALL : LORD_TALL);
    }

    /** Dresses who leads an empire, in its headquarters: a ruler's size, in a cloak and with what the leaders of its kind wear on their heads. */
    public static void regent(CreatureEntity c, dev.primordia.core.voyage.headquarters.HqKind kind, String empire) {
        c.setDress(Dress.regent(kind.ordinal(), Dress.regentCloth(kind.ordinal(), c.genome().map(g -> g.paint().base()).orElse(0x808080)), empire.hashCode()));
        tower(c, RULER, RULER_TALL);
        c.setCustomNameVisible(true);
    }

    private static void tower(CreatureEntity c, double bigger, double tall) {
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        double size = Math.min(MOST, Math.max(bigger, tall / Math.max(0.1, c.getBbHeight())));
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null && !scale.hasModifier(CHIEF_SCALE.id()))
            scale.addPermanentModifier(new AttributeModifier(CHIEF_SCALE.id(), size - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /** Where the camp's fire is: the plan's origin, which the Totem stands off by the camp's turn. */
    static BlockPos fire(RivalTribe r) {
        CampPlan.Pos t = CampPlan.totem(RivalCampBuilder.turns(r));
        BlockPos totem = RivalCamps.campPos(r);
        return new BlockPos(totem.getX() - t.x(), totem.getY(), totem.getZ() - t.z());
    }

    // ---- the goal --------------------------------------------------------------------------------------------------

    static void add(CreatureEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals) {
        goals.addGoal(TribeGoals.ROLE_PRIORITY, new RoutineGoal(c));
    }

    /** What the goal is doing at its spot. */
    private enum Doing { WORK, LOOK_OUT, SIT, CELEBRATE, SLEEP, WATCH, VISIT }

    static final class RoutineGoal extends Goal {
        private final CreatureEntity c;
        private int wait, timer, turn, stuck;
        @Nullable private Vec3 stand, look;
        @Nullable private BlockPos workBlock;
        @Nullable private Entity watching;
        private Doing doing = Doing.LOOK_OUT;
        private boolean arrived, chiefAtTotem;

        RoutineGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Nullable
        private RivalTribe rival() {
            if (c.getServer() == null) return null;
            Optional<UUID> id = RivalCamps.rivalOf(c);
            return id.flatMap(i -> RivalSavedData.get(c.getServer()).get(i)).orElse(null);
        }

        /** Whether this is a camp member with nothing more pressing to do. */
        private boolean free() {
            if (!c.isAlive() || c.getTarget() != null || c.isBaby() || c.isDowned() || !(c.level() instanceof ServerLevel)) return false;
            if (!RivalCamps.rivalOf(c).isPresent() || RivalRaids.isRaider(c) || MeetingStones.isEnvoy(c)) return false;
            if (c.recovery().fighting()) return false; // a chief in a champion's fight
            return !RivalCamps.running(c.getServer(), RivalCamps.rivalOf(c).get());
        }

        @Override
        public boolean canUse() {
            if (--wait > 0 || !free()) return false;
            wait = 10;
            RivalTribe r = rival();
            return r != null && plan(r);
        }

        @Override
        public boolean canContinueToUse() {
            return free() && stand != null && timer > 0;
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            arrived = false;
            stuck = 0;
            if (doing == Doing.WATCH) {
                c.getNavigation().stop();
                arrived = true;
                return;
            }
            Path path = c.getNavigation().createPath(BlockPos.containing(stand), 1);
            if (path != null) c.getNavigation().moveTo(path, 0.8);
            else arrive();
        }

        @Override
        public void stop() {
            stand = null;
            look = null;
            workBlock = null;
            watching = null;
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
        }

        @Override
        public void tick() {
            timer--;
            if (!arrived) {
                if (c.position().distanceToSqr(stand) < 2.5 || c.getNavigation().isDone()) arrive();
                else if (++stuck > 200) arrive(); // close enough: it works where it got to
                return;
            }
            if (doing == Doing.WATCH && watching != null) {
                if (!watching.isAlive() || watching.distanceToSqr(c) > 64) timer = 0;
                else c.getLookControl().setLookAt(watching, 30f, 30f);
                return;
            }
            if (doing == Doing.VISIT && watching != null && watching.isAlive()) {
                c.getLookControl().setLookAt(watching, 20f, 20f);
                return;
            }
            if (look != null) c.getLookControl().setLookAt(look.x, look.y, look.z, 10f, 20f);
            
        }

        private void arrive() {
            arrived = true;
            c.getNavigation().stop();
            c.setActivity(switch (doing) {
                case WORK -> work();
                case CELEBRATE -> Activity.CELEBRATE;
                case SLEEP -> Activity.REST;
                default -> Activity.NONE;
            });
        }

        /** The move for what it works at. */
        private Activity work() {
            if (workBlock == null) return Activity.WORK;
            BlockState s = c.level().getBlockState(workBlock);
            return seaPlant(s) ? Activity.HARVEST : s.getFluidState().is(FluidTags.WATER) ? Activity.FISH : gathered(s) ? Activity.HARVEST : s.is(BlockTags.CAMPFIRES) ? Activity.KINDLE : Activity.HAMMER;
        }

        /** A spot of its own camp's floor, under the water or the rock for a people that lives there. */
        private Vec3 ground(ServerLevel level, int x, int z, int y) {
            if (c.dwelling() == dev.primordia.core.dwell.Dwelling.LAND) return groundAt(level, x, z, y);
            Vec3 there = LowTribes.floorAt(level, x, z, y - 1, c.livesInWater());
            return there != null ? there : c.position();
        }

        // ---- choosing what to do next -----------------------------------------------------------------------------

        /** Picks the next spot and what to do there. Returns false if there is nothing to do. */
        private boolean plan(RivalTribe r) {
            ServerLevel level = (ServerLevel) c.level();
            RandomSource rng = c.getRandom();
            workBlock = null;
            watching = null;
            // A performance or a visitor close by: stop and look.
            ServerPlayer near = level.getNearestPlayer(c, 3.5) instanceof ServerPlayer p && !p.isSpectator() ? p : null;
            if (RivalMusic.performing(r.id())) near = level.getNearestPlayer(c, 24) instanceof ServerPlayer p ? p : near;
            if (near != null) {
                doing = Doing.WATCH;
                watching = near;
                stand = c.position();
                timer = 60;
                return true;
            }
            BlockPos totem = RivalCamps.campPos(r), fire = fire(r);
            int slot = c.getPersistentData().getInt(TAG_SLOT);
            Phase phase = RivalRoutineRules.phase(level.getServer().overworld().getDayTime(), RivalRoutineRules.shift(c.getUUID().getLeastSignificantBits()));
            if (RivalCamps.isChief(c)) return planChief(r, level, rng, totem, fire, phase);
            Role role = roleOf(c).orElse(Role.GATHERER);
            if (phase == Phase.SLEEP && !RivalRoutineRules.sleeps(role) || phase == Phase.WORK && role == Role.GUARD) {
                int[] o = RivalRoutineRules.post(slot, turn++);
                stand = ground(level, totem.getX() + o[0], totem.getZ() + o[1], totem.getY());
                look = new Vec3(totem.getX() + o[0] * 3, stand.y + 1, totem.getZ() + o[1] * 3); // out over the land
                doing = Doing.LOOK_OUT;
                timer = 300 + rng.nextInt(200);
                return true;
            }
            if (phase == Phase.GATHER || phase == Phase.SLEEP || phase == Phase.WAKE) {
                int[] o = RivalRoutineRules.place(slot, phase);
                stand = ground(level, fire.getX() + o[0], fire.getZ() + o[1], fire.getY());
                look = Vec3.atCenterOf(fire);
                doing = phase == Phase.SLEEP ? Doing.SLEEP : phase == Phase.GATHER && rng.nextInt(5) == 0 ? Doing.CELEBRATE : Doing.SIT;
                timer = phase == Phase.SLEEP ? 600 : 160 + rng.nextInt(120);
                return true;
            }
            return planWork(level, rng, totem, role);
        }

        private boolean planWork(ServerLevel level, RandomSource rng, BlockPos totem, Role role) {
            timer = RivalRoutineRules.workTicks(rng.nextInt());
            doing = Doing.WORK;
            switch (role) {
                case FISHER -> {
                    BlockPos water = sample(level, totem, role.range, rng, (p, s) -> s.getFluidState().is(FluidTags.WATER) && level.getBlockState(p.above()).isAir());
                    Vec3 shore = water == null ? null : shore(level, water);
                    if (shore != null) return workAt(water, shore);
                    return planWork(level, rng, totem, Role.GATHERER); // no water near: it forages instead
                }
                case GATHERER -> {
                    BlockPos plant = sample(level, totem, role.range, rng, (p, s) -> gathered(s) || c.livesInWater() && seaPlant(s));
                    if (plant != null) return workAt(plant, Vec3.atBottomCenterOf(plant));
                }
                case BUILDER -> {
                    BlockPos wall = sample(level, totem, role.range, rng, (p, s) -> built(s) && level.getBlockState(p.below()).isSolid() || s.is(BlockTags.CAMPFIRES));
                    return workAt(wall != null ? wall : totem, Vec3.atBottomCenterOf(wall != null ? wall : totem)); // nothing to mend: it carves the Totem
                }
                default -> { }
            }
            // A hunter (or a gatherer with nothing to pick) walks out towards the camp's edge and looks over the land.
            double a = rng.nextDouble() * Math.PI * 2, d = role.range - 4 + rng.nextInt(5);
            stand = ground(level, totem.getX() + (int) Math.round(Math.cos(a) * d), totem.getZ() + (int) Math.round(Math.sin(a) * d), totem.getY());
            Animal prey = level.getNearestEntity(Animal.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat(), c, stand.x, stand.y, stand.z,
                    c.getBoundingBox().move(stand.subtract(c.position())).inflate(14));
            look = prey != null ? prey.position() : new Vec3(stand.x + Math.cos(a) * 8, stand.y + 1, stand.z + Math.sin(a) * 8);
            doing = Doing.LOOK_OUT;
            timer = 80 + rng.nextInt(80);
            return true;
        }

        private boolean workAt(BlockPos block, Vec3 at) {
            workBlock = block;
            stand = at;
            look = Vec3.atCenterOf(block);
            return true;
        }

        /** The chief keeps to its Totem, walks over to one of its members now and then, and sits at the fire at dusk. */
        private boolean planChief(RivalTribe r, ServerLevel level, RandomSource rng, BlockPos totem, BlockPos fire, Phase phase) {
            if (phase == Phase.GATHER) {
                stand = ground(level, fire.getX() + 2, fire.getZ(), fire.getY());
                look = Vec3.atCenterOf(fire);
                doing = rng.nextInt(4) == 0 ? Doing.CELEBRATE : Doing.SIT;
                timer = 200;
                return true;
            }
            int[] o = RivalRoutineRules.post(0, 0);
            Vec3 home = ground(level, totem.getX() + Integer.signum(o[0]) * 2, totem.getZ() + Integer.signum(o[1]) * 2, totem.getY());
            if (phase == Phase.SLEEP) {
                stand = home;
                look = Vec3.atCenterOf(totem);
                doing = Doing.SLEEP;
                timer = 600;
                return true;
            }
            List<CreatureEntity> members = RivalCamps.guards(level.getServer(), r.id());
            if (chiefAtTotem && !members.isEmpty()) {
                CreatureEntity m = members.get(rng.nextInt(members.size()));
                Vec3 to = m.position().subtract(c.position());
                double len = to.length();
                stand = len < 3 ? c.position() : c.position().add(to.scale((len - 2.5) / len));
                watching = m;
                doing = Doing.VISIT;
                timer = 140;
                chiefAtTotem = false;
                return true;
            }
            stand = home;
            look = new Vec3(home.x + o[0] * 2, home.y + 1, home.z + o[1] * 2);
            doing = Doing.LOOK_OUT;
            timer = RivalRoutineRules.chiefRest(rng.nextInt());
            chiefAtTotem = true;
            return true;
        }
    }

    // ---- the land ------------------------------------------------------------------------------------------------

    /** A spot to stand at {@code x, z}: the first open ground within a few blocks of {@code y}. */
    static Vec3 groundAt(ServerLevel level, int x, int z, int y) {
        for (int dy = 3; dy >= -4; dy--) {
            BlockPos p = new BlockPos(x, y + dy, z);
            if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).isSolid())
                return Vec3.atBottomCenterOf(p);
        }
        return Vec3.atBottomCenterOf(new BlockPos(x, y, z));
    }

    /** A random block within {@code range} of {@code centre} that {@code want} takes, or null after a few looks. */
    @Nullable
    static BlockPos sample(ServerLevel level, BlockPos centre, int range, RandomSource rng, BiPredicate<BlockPos, BlockState> want) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 40; i++) {
            int dx = rng.nextInt(range * 2 + 1) - range, dz = rng.nextInt(range * 2 + 1) - range;
            if (dx * dx + dz * dz > range * range) continue;
            for (int dy = -3; dy <= 4; dy++) {
                m.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                if (!level.isLoaded(m)) break;
                if (want.test(m, level.getBlockState(m))) return m.immutable();
            }
        }
        return null;
    }

    /** Dry ground beside {@code water} to stand on and fish from, or null. */
    @Nullable
    static Vec3 shore(ServerLevel level, BlockPos water) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = water.relative(d);
            BlockState s = level.getBlockState(n);
            if (s.isSolid() && level.getBlockState(n.above()).isAir() && level.getBlockState(n.above(2)).isAir()) return Vec3.atBottomCenterOf(n.above());
            if (s.isAir() && level.getBlockState(n.below()).isSolid()) return Vec3.atBottomCenterOf(n);
        }
        return null;
    }

    /** Plants a gatherer picks at: leaves in reach, flowers, crops, berries, grass, cactus, the camp's bales. */
    static boolean gathered(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS)
                || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.CACTUS) || s.is(Blocks.MELON)
                || s.is(Blocks.PUMPKIN) || s.is(Blocks.BAMBOO) || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.VINE)
                || s.is(Blocks.NETHER_WART) || s.is(Blocks.CRIMSON_ROOTS) || s.is(Blocks.WARPED_ROOTS) || s.is(Blocks.CRIMSON_FUNGUS)
                || s.is(Blocks.WARPED_FUNGUS) || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(BlockTags.WART_BLOCKS);
    }

    /** What grows on the sea floor for a people of the sea to pick. */
    static boolean seaPlant(BlockState s) {
        return s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.SEA_PICKLE) || s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get());
    }

    /** What a camp is built of, for a builder to mend: hut walls and posts in any of the land kits. */
    static boolean built(BlockState s) {
        return s.getBlock() instanceof HutBlocks.Piece || s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOOL) || s.is(BlockTags.FENCES)
                || s.is(Blocks.MUD_BRICKS) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.BAMBOO_BLOCK) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BARREL) || s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.RED_NETHER_BRICKS)
                || s.is(Blocks.BLACKSTONE) || s.is(Blocks.POLISHED_BLACKSTONE_BRICKS);
    }
}

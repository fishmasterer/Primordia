package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.nest.Tending;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.nest.Chores;
import dev.primordia.neoforge.nest.NestJobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Kin tend the camp (Palworld audit, idea 9, with idea 2's Crafter): on the Help out rung, a member with nothing from
 * its own job loads the furnaces, smokers and blast furnaces on the tribe's land with ore or raw food and fuel from the
 * Totem's stores, and carries what they made back; a Builder with nothing to build works a Crafter there the same way.
 *
 * <p>Balance (the audit's): kin always burn real fuel from the stores, never a heat part, because every member wears
 * the chief's body and one heat part would light the whole camp for free. Vanilla cooking speed. Cooked food goes into
 * the tribe's food at what the raw food was worth, the same points the Firepit's meals use, so the dawn meal bonus is
 * not doubled. The Crafter keeps a Nest's pace ({@link Tending#craftTicks}). Blocked members say why with the reason
 * codes jobs already use.
 */
public final class CampChores {
    private CampChores() {}

    /** Ore and raw metal a furnace or blast furnace takes: vanilla's common tags. */
    static final TagKey<Item> ORES = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "ores"));
    static final TagKey<Item> RAW = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "raw_materials"));

    /** What kin put in a furnace: ore, raw metal and raw food. Sand, logs and stone are the builders', so they stay. */
    static boolean smeltable(ItemStack s) {
        return s.is(ORES) || s.is(RAW) || Tribes.foodValue(s) > 0;
    }

    /** Fuel kin burn, best first: coal and charcoal, then planks. Logs are the Firepit's and the builders'. */
    static int fuelRank(ItemStack s) {
        if (s.is(Items.COAL) || s.is(Items.CHARCOAL)) return 0;
        if (s.is(Items.COAL_BLOCK)) return 1;
        if (s.is(ItemTags.PLANKS)) return 2;
        return -1;
    }

    /** Where the tribe's furnaces and Crafters may stand: its land, as far as members work. */
    static int landReach(Tribe t) {
        return HelpOut.scoutRadius(t);
    }

    public static void add(CreatureEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals) {
        int p = Ladder.Rung.HELP_OUT.priority();
        goals.addGoal(p, new CraftGoal(c));
        goals.addGoal(p, new SmeltGoal(c));
    }

    // ---- what raw food a cooked food was ----------------------------------------------------------------------------

    private static final dev.primordia.neoforge.util.ServerScoped<Map<RecipeManager, Map<Item, Integer>>> RAW_WORTH = dev.primordia.neoforge.util.ServerScoped.of(java.util.WeakHashMap::new); // memory-only: worked out again from the recipes after each reload

    /** Whether a furnace, a smoker or a campfire makes this food. */
    public static boolean cooked(ServerLevel level, ItemStack food) {
        rawWorth(level, food);
        return RAW_WORTH.get().get(level.getRecipeManager()).containsKey(food.getItem());
    }

    /**
     * Food points a cooked item counts for: the least its raw food is worth, from the cooking recipes that make it.
     * Something no recipe cooks counts as itself.
     */
    static int rawWorth(ServerLevel level, ItemStack cooked) {
        RecipeManager rm = level.getRecipeManager();
        Map<Item, Integer> m = RAW_WORTH.get().computeIfAbsent(rm, k -> {
            Map<Item, Integer> out = new IdentityHashMap<>();
            for (RecipeType<? extends AbstractCookingRecipe> type : List.of(RecipeType.SMELTING, RecipeType.SMOKING, RecipeType.CAMPFIRE_COOKING))
                for (var h : k.getAllRecipesFor(type)) {
                    Item made = h.value().getResultItem(level.registryAccess()).getItem();
                    for (var ing : h.value().getIngredients())
                        for (ItemStack raw : ing.getItems()) {
                            int v = Tribes.foodValue(raw);
                            if (v > 0) out.merge(made, v, Math::min);
                        }
                }
            return out;
        });
        Integer v = m.get(cooked.getItem());
        return v != null ? v : Tribes.foodValue(cooked);
    }

    // ---- shared ----------------------------------------------------------------------------------------------------

    abstract static class ChoreGoal extends Goal {
        final CreatureEntity c;
        final List<ItemStack> load = new ArrayList<>();
        final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
        final Map<Long, Long> avoid = new java.util.HashMap<>();
        int cooldown;

        ChoreGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        Optional<Tribe> ready() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty() || !HelpOut.working(c, t.get()) || !HelpOut.free(c, t.get())) return Optional.empty();
            // Carrying what lies about comes first, as it always has on this rung.
            if (HelpOut.nearestDrop(c, t.get(), HelpOut.ITEM_AGE, p -> false).isPresent()) return Optional.empty();
            return t;
        }

        ServerLevel level() {
            return (ServerLevel) c.level();
        }

        boolean avoided(BlockPos p) {
            Long until = avoid.get(p.asLong());
            return until != null && c.level().getGameTime() < until;
        }

        void giveUp(BlockPos p) {
            avoid.put(p.asLong(), c.level().getGameTime() + TribeWorkRules.AVOID_TICKS);
            walk.reset();
        }

        /** Walks to {@code p}; true once there. One that can't get there gives the place up. */
        boolean reach(BlockPos p, double near) {
            double left = TribeGoals.dist(c, p);
            if (left <= TribeWorkRules.reach(near, c.getBbWidth())) {
                walk.reset();
                c.getNavigation().stop();
                c.getLookControl().setLookAt(Vec3.atCenterOf(p));
                return true;
            }
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
            if (walk.stuck(left)) giveUp(p);
            else TribeGoals.walkTo(c, p, 1.0);
            return false;
        }

        void report(Tribe t, String task) {
            Activities.working(c, TribeRoles.roleOf(t, c.getUUID()), Ladder.Rung.HELP_OUT, task);
        }

        void blocked(Tribe t, String task, String reason) {
            Activities.blocked(c, TribeRoles.roleOf(t, c.getUUID()), task, reason);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            for (ItemStack s : load) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), s);
            load.clear();
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
            walk.reset();
        }
    }

    // ---- furnaces --------------------------------------------------------------------------------------------------

    static final class SmeltGoal extends ChoreGoal {
        private enum Step { FETCH, LOAD, COLLECT, HOME }

        private Step step;
        private BlockPos furnace;
        /** For COLLECT: food it may take out now, by what the tribe's food has room for. */
        private int foodRoom;

        SmeltGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 20 != 0) return false;
            Optional<Tribe> t = ready();
            if (t.isEmpty()) return false;
            if (--cooldown > 0) return false;
            cooldown = 3;
            return find(t.get());
        }

        private boolean find(Tribe t) {
            ServerLevel level = level();
            BlockPos totem = Tribes.totemPos(t);
            List<Container> stores = TribeHuts.stores(level, t);
            step = null;
            furnace = null;
            walk.reset();
            long now = level.getGameTime();
            avoid.values().removeIf(until -> now >= until);
            boolean wantedFuel = false;
            for (BlockPos p : NestJobs.find(level, totem, landReach(t), 8, s -> s.getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock, 32).stream()
                    .sorted(Comparator.comparingDouble(p -> p.distSqr(c.blockPosition()))).toList()) {
                if (avoided(p) || !(level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity f)) continue;
                ItemStack out = f.getItem(2);
                // Done or stuck: what it made comes home. Cooked food only as far as the tribe's food has room for it.
                if (!out.isEmpty() && (f.getItem(0).isEmpty() || !Chores.canCook(level, f))) {
                    foodRoom = Tribes.foodValue(out) > 0 ? Math.min(Tribes.foodRoom(level.getServer(), t.id()), Tribes.intakeRoom(level.getServer(), t.id())) : Integer.MAX_VALUE;
                    if (foodRoom >= rawWorth(level, out)) {
                        furnace = p;
                        step = Step.COLLECT;
                        return true;
                    }
                }
                if (!f.getItem(0).isEmpty()) continue;
                ItemStack fuelIn = f.getItem(1);
                // Something in the stores this furnace cooks, and fuel for it.
                for (Container x : stores)
                    for (int i = 0; i < x.getContainerSize(); i++) {
                        ItemStack s = x.getItem(i);
                        if (s.isEmpty() || !smeltable(s) || Chores.recipe(level, f, s).isEmpty()) continue;
                        if (!fuelIn.isEmpty() && fuelRank(fuelIn) < 0) continue; // a fuel kin don't top up: leave it to the chief
                        if (fuelIn.isEmpty() && best(stores).isEmpty()) {
                            wantedFuel = true;
                            continue;
                        }
                        furnace = p;
                        step = Step.FETCH;
                        return true;
                    }
            }
            if (wantedFuel) blocked(t, Tending.TASK_SMELT, Reason.with(Reason.NO_MATERIALS, "minecraft:coal"));
            return false;
        }

        /** Fuel items of the kind {@code fuel} for {@code n} of {@code s} in this furnace. */
        private static int fuelFor(ServerLevel level, AbstractFurnaceBlockEntity f, ItemStack s, int n, ItemStack fuel) {
            int cook = Chores.recipe(level, f, s).map(r -> r.value().getCookingTime()).orElse(200);
            int burn = fuel.isEmpty() ? 0 : fuel.getBurnTime(f.recipeType);
            return Tending.fuelFor(n, cook, burn);
        }

        @Override
        public boolean canContinueToUse() {
            return step != null && TribeGoals.tribe(c).map(t -> HelpOut.working(c, t)).orElse(false);
        }

        @Override
        public void stop() {
            super.stop();
            step = null;
        }

        @Override
        public void tick() {
            Optional<Tribe> ot = TribeGoals.tribe(c);
            if (ot.isEmpty() || step == null) return;
            Tribe t = ot.get();
            ServerLevel level = level();
            report(t, Tending.TASK_SMELT);
            BlockPos totem = Tribes.totemPos(t);
            switch (step) {
                case FETCH -> {
                    if (!reach(totem, TribeWorkRules.HAND_IN_RANGE)) {
                        if (avoided(totem)) step = null;
                        return;
                    }
                    if (!(level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity f) || !f.getItem(0).isEmpty()) {
                        step = null;
                        return;
                    }
                    List<Container> stores = TribeHuts.stores(level, t);
                    ItemStack input = Chores.take(stores, s -> smeltable(s) && Chores.recipe(level, f, s).isPresent(), Tending.KIN_LOAD);
                    if (input.isEmpty()) {
                        step = null;
                        return;
                    }
                    ItemStack fuelIn = f.getItem(1);
                    ItemStack fuel = ItemStack.EMPTY;
                    // The best fuel the stores hold, or more of what is in the furnace already.
                    Optional<ItemStack> kind = fuelIn.isEmpty() ? best(stores) : Optional.of(fuelIn.copyWithCount(1));
                    if (kind.isEmpty()) {
                        HelpOut.store(c, t, new ArrayList<>(List.of(input)));
                        blocked(t, Tending.TASK_SMELT, Reason.with(Reason.NO_MATERIALS, "minecraft:coal"));
                        step = null;
                        return;
                    }
                    {
                        int need = fuelFor(level, f, input, input.getCount(), kind.get()) - fuelIn.getCount();
                        if (need > 0) fuel = Chores.take(stores, s -> ItemStack.isSameItemSameComponents(s, kind.get()), need);
                        if (need > 0 && fuel.getCount() < need) {
                            // Short of fuel: cook only what the fuel covers, and put the rest back.
                            int burn = kind.get().getBurnTime(f.recipeType);
                            int cook = Chores.recipe(level, f, input).map(r -> r.value().getCookingTime()).orElse(200);
                            int covers = (int) ((long) (fuel.getCount() + fuelIn.getCount()) * burn / Math.max(1, cook));
                            if (covers <= 0) {
                                HelpOut.store(c, t, new ArrayList<>(List.of(input, fuel)));
                                blocked(t, Tending.TASK_SMELT, Reason.with(Reason.NO_MATERIALS, "minecraft:coal"));
                                step = null;
                                return;
                            }
                            HelpOut.store(c, t, new ArrayList<>(List.of(input.split(input.getCount() - Math.min(covers, input.getCount())))));
                        }
                    }
                    load.add(input);
                    if (!fuel.isEmpty()) load.add(fuel);
                    c.swing(InteractionHand.MAIN_HAND);
                    step = Step.LOAD;
                }
                case LOAD -> {
                    if (!reach(furnace, 2.5)) {
                        if (avoided(furnace)) step = Step.HOME;
                        return;
                    }
                    if (level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity f) {
                        for (ItemStack s : load) {
                            int slot = fuelRank(s) >= 0 && !smeltable(s) ? 1 : 0;
                            ItemStack in = f.getItem(slot);
                            if (in.isEmpty()) {
                                f.setItem(slot, s.copy());
                                s.setCount(0);
                            } else if (ItemStack.isSameItemSameComponents(in, s)) {
                                int n = Math.min(s.getCount(), in.getMaxStackSize() - in.getCount());
                                in.grow(n);
                                s.shrink(n);
                            }
                        }
                        load.removeIf(ItemStack::isEmpty);
                        f.setChanged();
                        c.swing(InteractionHand.MAIN_HAND);
                    }
                    step = load.isEmpty() ? null : Step.HOME;
                }
                case COLLECT -> {
                    if (!reach(furnace, 2.5)) {
                        if (avoided(furnace)) step = null;
                        return;
                    }
                    if (level.getBlockEntity(furnace) instanceof AbstractFurnaceBlockEntity f && !f.getItem(2).isEmpty()) {
                        ItemStack out = f.getItem(2);
                        int worth = Math.max(1, rawWorth(level, out));
                        int n = Tribes.foodValue(out) > 0 ? Math.min(out.getCount(), foodRoom / worth) : out.getCount();
                        if (n > 0) {
                            load.add(f.removeItem(2, n));
                            f.setChanged();
                            c.swing(InteractionHand.MAIN_HAND);
                        }
                    }
                    step = load.isEmpty() ? null : Step.HOME;
                }
                case HOME -> {
                    if (!reach(totem, TribeWorkRules.HAND_IN_RANGE) && !avoided(totem)) return;
                    hand(t, level);
                    step = null;
                }
            }
        }

        /** At the Totem: cooked food into the tribe's food at its raw worth, the rest into the stores. */
        private void hand(Tribe t, ServerLevel level) {
            List<ItemStack> rest = new ArrayList<>();
            for (ItemStack s : load) {
                if (Tribes.foodValue(s) > 0 && !smeltable(s)) {
                    int worth = Math.max(1, rawWorth(level, s));
                    while (!s.isEmpty() && Tribes.feedTotem(level.getServer(), t.id(), worth) > 0) s.shrink(1);
                }
                if (!s.isEmpty()) rest.add(s);
            }
            load.clear();
            if (!rest.isEmpty() && !HelpOut.store(c, t, rest)) blocked(t, Tending.TASK_SMELT, Reason.STORE_FULL);
        }

        private static Optional<ItemStack> best(List<Container> stores) {
            ItemStack best = ItemStack.EMPTY;
            for (Container x : stores)
                for (int i = 0; i < x.getContainerSize(); i++) {
                    ItemStack s = x.getItem(i);
                    int r = fuelRank(s);
                    if (r >= 0 && (best.isEmpty() || r < fuelRank(best))) best = s;
                }
            return best.isEmpty() ? Optional.empty() : Optional.of(best.copyWithCount(1));
        }
    }

    // ---- the Crafter -----------------------------------------------------------------------------------------------

    static final class CraftGoal extends ChoreGoal {
        private BlockPos crafter;
        private boolean home;
        private int work;

        CraftGoal(CreatureEntity c) { super(c); }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 20 != 0) return false;
            Optional<Tribe> t = ready();
            if (t.isEmpty() || !TribeRoles.roleOf(t.get(), c.getUUID()).equals(Roles.BUILDER)) return false;
            if (--cooldown > 0) return false;
            cooldown = 3;
            return find(t.get());
        }

        private boolean find(Tribe t) {
            ServerLevel level = level();
            List<Container> stores = TribeHuts.stores(level, t);
            crafter = null;
            home = false;
            work = 0;
            walk.reset();
            String why = "";
            for (BlockPos p : NestJobs.find(level, Tribes.totemPos(t), landReach(t), 8, Chores.CRAFTER, 16).stream()
                    .sorted(Comparator.comparingDouble(p -> p.distSqr(c.blockPosition()))).toList()) {
                if (avoided(p) || !(level.getBlockEntity(p) instanceof CrafterBlockEntity x) || Chores.result(level, x).isEmpty()) continue;
                Optional<ItemStack> lack = Chores.short_(x, stores);
                if (lack.isPresent()) {
                    why = Reason.with(Reason.NO_MATERIALS, BuiltInRegistries.ITEM.getKey(lack.get().getItem()).toString());
                    continue;
                }
                if (!fits(level, t, Chores.result(level, x))) {
                    why = Reason.STORE_FULL;
                    continue;
                }
                crafter = p;
                return true;
            }
            if (!why.isEmpty()) blocked(t, Tending.TASK_CRAFT, why);
            return false;
        }

        private boolean fits(ServerLevel level, Tribe t, ItemStack s) {
            return level.getBlockEntity(Tribes.totemPos(t)) instanceof Container stores && NestJobs.fits(stores, s);
        }

        @Override
        public boolean canContinueToUse() {
            return (crafter != null || !load.isEmpty()) && TribeGoals.tribe(c).map(t -> HelpOut.working(c, t)).orElse(false);
        }

        @Override
        public void stop() {
            super.stop();
            crafter = null;
        }

        @Override
        public void tick() {
            Optional<Tribe> ot = TribeGoals.tribe(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            ServerLevel level = level();
            report(t, Tending.TASK_CRAFT);
            if (home || crafter == null) {
                BlockPos totem = Tribes.totemPos(t);
                if (!reach(totem, TribeWorkRules.HAND_IN_RANGE) && !avoided(totem)) return;
                if (!load.isEmpty() && !HelpOut.store(c, t, load)) blocked(t, Tending.TASK_CRAFT, Reason.STORE_FULL);
                load.clear();
                home = false;
                crafter = null;
                return;
            }
            if (!(level.getBlockEntity(crafter) instanceof CrafterBlockEntity x) || Chores.result(level, x).isEmpty()) {
                home = !load.isEmpty();
                crafter = null;
                return;
            }
            if (!reach(crafter, 2.5)) {
                if (avoided(crafter)) {
                    crafter = null;
                    home = !load.isEmpty();
                }
                return;
            }
            c.setActivity(dev.primordia.core.anim.Activity.WORK);
            int pips = c.genome().map(g -> dev.primordia.neoforge.job.Jobs.rate(g).get(Roles.BUILDER)).map(r -> r.pips()).orElse(1);
            if (++work < Tending.craftTicks(pips)) return;
            work = 0;
            List<Container> stores = TribeHuts.stores(level, t);
            if (!fits(level, t, Chores.result(level, x)) || load.size() >= HelpOut.CARRY_STACKS) {
                home = true;
                return;
            }
            if (!Chores.topUp(x, stores)) {
                Chores.short_(x, stores).ifPresent(s -> blocked(t, Tending.TASK_CRAFT,
                        Reason.with(Reason.NO_MATERIALS, BuiltInRegistries.ITEM.getKey(s.getItem()).toString())));
                home = true;
                return;
            }
            for (ItemStack s : Chores.craft(level, crafter, x)) merge(s);
            c.swing(InteractionHand.MAIN_HAND);
        }

        private void merge(ItemStack s) {
            for (ItemStack l : load)
                if (ItemStack.isSameItemSameComponents(l, s) && l.getCount() < l.getMaxStackSize()) {
                    int n = Math.min(s.getCount(), l.getMaxStackSize() - l.getCount());
                    l.grow(n);
                    s.shrink(n);
                    if (s.isEmpty()) return;
                }
            load.add(s);
        }
    }
}

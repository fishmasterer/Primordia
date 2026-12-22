package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.PartyRules;
import dev.primordia.core.tribe.PartyRules.Kind;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Party commands on the server ({@link PartyRules}): the members following a player act on what the player points
 * the Bone Whistle at. Fighting uses the members' own attack goals; gathering, raiding a store and holding a spot
 * run in {@link PartyGoal}, ahead of following. Commands aren't saved: a restart drops them.
 */
public final class Party {
    private Party() {}

    /** One player's standing command. */
    static final class Command {
        final Kind kind;
        final BlockPos pos;
        final long until;
        final Set<UUID> done = new HashSet<>();
        /** Spots members are working, so two don't pick the same bush. */
        final Map<UUID, BlockPos> working = new HashMap<>();
        boolean stoleOnce;
        long lastFound;

        Command(Kind kind, BlockPos pos, long now) {
            this.kind = kind;
            this.pos = pos;
            this.until = now + PartyRules.ticks(kind);
            this.lastFound = now;
        }
    }

    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Command>> COMMANDS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a party order, members go back to their roles

    /** The members following {@code p} within whistle range, in a tribe {@code p} may command. */
    public static List<CreatureEntity> of(ServerPlayer p) {
        List<CreatureEntity> out = new ArrayList<>();
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(PartyRules.RANGE),
                c -> !c.isDowned() && c.isAlive())) {
            Optional<Tribe> t = TribeRoles.tribeOf(c);
            if (t.isEmpty() || !TribeRoles.mayCommand(p, t.get())) continue;
            if (TribeGoals.leader(c, t.get()).filter(l -> l == p).isPresent()) out.add(c);
        }
        return out;
    }

    /** The player a tribe member follows now, or null. */
    @javax.annotation.Nullable
    public static ServerPlayer leader(CreatureEntity c) {
        return TribeRoles.tribeOf(c).flatMap(t -> TribeGoals.leader(c, t)).orElse(null);
    }

    /** Whistle on a living thing that isn't one of your members: the party fights it. Returns whether it was handled. */
    public static boolean attack(ServerPlayer p, LivingEntity target) {
        if (target instanceof Player) return false;
        List<CreatureEntity> party = of(p);
        if (party.isEmpty()) return false;
        int n = 0;
        for (CreatureEntity c : party) {
            if (c == target || Ownership.allied(c, target)) continue;
            c.setTarget(target);
            n++;
        }
        if (n == 0) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.party.party_won_t_turn");
            return true;
        }
        COMMANDS.get().remove(p.getUUID());
        say(p, n, Kind.ATTACK, target.position());
        return true;
    }

    /** Whistle on a block: gather, raid a rival's store, or hold there. Returns whether a party took the command. */
    public static boolean command(ServerPlayer p, BlockPos clicked) {
        List<CreatureEntity> party = of(p);
        if (party.isEmpty()) return false;
        ServerLevel level = p.serverLevel();
        Kind kind = kindAt(level, clicked);
        BlockPos at = kind == Kind.GO ? clicked.above() : clicked;
        COMMANDS.get().put(p.getUUID(), new Command(kind, at, level.getGameTime()));
        for (CreatureEntity c : party) {
            c.setTarget(null);
            c.getNavigation().stop();
        }
        say(p, party.size(), kind, Vec3.atCenterOf(at));
        return true;
    }

    /** Whistle in the air with a command standing: the party falls back in behind you. */
    public static boolean recall(ServerPlayer p) {
        if (COMMANDS.get().remove(p.getUUID()) == null) return false;
        Notify.bar(p, Notify.Tone.NEWS, "tribe.party.party_falls_in_behind");
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 0.8f, 0.9f);
        return true;
    }

    public static Kind kindAt(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof Container
                && Rivals.campAround(level.getServer(), level.dimension().location().toString(), pos).filter(r -> !r.won()).isPresent())
            return Kind.STEAL;
        for (BlockPos q : new BlockPos[]{pos, pos.above()}) {
            BlockState s = level.getBlockState(q);
            if (TribeGoals.harvestValue(level, q, s) > 0 || TribeGoals.forageValue(level, q) > 0) return Kind.GATHER;
        }
        return Kind.GO;
    }

    private static void say(ServerPlayer p, int n, Kind k, Vec3 at) {
        p.displayClientMessage(Component.literal(PartyRules.announce(n, k)).withStyle(ChatFormatting.GOLD), true);
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 0.9f,
                k == Kind.ATTACK ? 1.5f : k == Kind.STEAL ? 0.7f : 1.1f);
        level.sendParticles(p, k == Kind.ATTACK ? ParticleTypes.ANGRY_VILLAGER : ParticleTypes.HAPPY_VILLAGER, true,
                at.x, at.y + 0.6, at.z, 8, 0.4, 0.3, 0.4, 0.0);
    }

    /** The command {@code c}'s leader has standing, if any and still running. */
    static Optional<Command> commandFor(CreatureEntity c) {
        Optional<Tribe> t = TribeGoals.tribe(c);
        if (t.isEmpty()) return Optional.empty();
        Optional<ServerPlayer> leader = TribeGoals.leader(c, t.get());
        if (leader.isEmpty()) return Optional.empty();
        Command cmd = COMMANDS.get().get(leader.get().getUUID());
        if (cmd == null) return Optional.empty();
        if (c.level().getGameTime() > cmd.until) {
            COMMANDS.get().remove(leader.get().getUUID());
            return Optional.empty();
        }
        return cmd.done.contains(c.getUUID()) ? Optional.empty() : Optional.of(cmd);
    }

    /** Ends {@code cmd} for everyone, telling its player why. */
    static void end(CreatureEntity c, Command cmd, String why) {
        COMMANDS.get().entrySet().removeIf(e -> {
            if (e.getValue() != cmd) return false;
            ServerPlayer p = c.getServer() == null ? null : c.getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null) p.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.GRAY), true);
            return true;
        });
    }

    /**
     * A party member's kill on a hunt the chief leads: its meat goes straight to the Totem, doubled and past the daily
     * intake cap ({@link PartyRules#ledHuntFood}).
     */
    static boolean sharedKill(CreatureEntity hunter, Tribe t, int meat) {
        if (TribeGoals.leader(hunter, t).isEmpty() || hunter.getServer() == null) return false;
        double skill = Math.max(TribeRoles.skill(hunter, Roles.HUNTER), 1.0);
        int food = PartyRules.ledHuntFood(TribeWorkRules.yield(meat, skill, t.copy().diet() == dev.primordia.core.progress.Diet.OMNIVORE));
        int kept = Tribes.storeFood(hunter.getServer(), t.id(), food);
        TribeGoals.leader(hunter, t).ifPresent(p -> Notify.bar(p, Notify.Tone.NEWS, "tribe.party.hunt_food_totem", kept));
        return true;
    }

    /**
     * The chief's own kill while leading kin: the party shares it, so it goes to the Totem as a led hunt's food.
     * Returns whether it counted (the chief leads a tribe and someone is following).
     */
    static boolean chiefKill(ServerPlayer p, int meat) {
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty() || of(p).isEmpty()) return false;
        int food = PartyRules.ledHuntFood(TribeWorkRules.yield(meat, 1.0, t.get().copy().diet() == dev.primordia.core.progress.Diet.OMNIVORE));
        int kept = Tribes.storeFood(p.server, t.get().id(), food);
        Notify.bar(p, Notify.Tone.NEWS, "tribe.party.hunt_food_totem", kept);
        return true;
    }

    /** Gather, raid or hold for the party's command. Ahead of following, behind fighting. */
    static final class PartyGoal extends Goal {
        private final CreatureEntity c;
        private Command cmd;
        private BlockPos spot;
        private int work, wait;

        PartyGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (--wait > 0 || c.getTarget() != null) return false;
            wait = 5;
            cmd = commandFor(c).filter(k -> k.kind != Kind.ATTACK).orElse(null);
            return cmd != null;
        }

        @Override
        public boolean canContinueToUse() {
            return c.getTarget() == null && commandFor(c).filter(k -> k == cmd).isPresent();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            if (cmd != null) cmd.working.remove(c.getUUID());
            cmd = null;
            spot = null;
            work = 0;
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
        }

        @Override
        public void tick() {
            switch (cmd.kind) {
                case GO -> hold();
                case GATHER -> gather();
                case STEAL -> steal();
                default -> { }
            }
        }

        private void hold() {
            // Members stand round the spot rather than on it.
            int i = Math.floorMod(c.getId(), 5);
            BlockPos at = cmd.pos.offset(i == 1 ? 2 : i == 2 ? -2 : 0, 0, i == 3 ? 2 : i == 4 ? -2 : 0);
            if (TribeGoals.dist(c, at) > 1.5) TribeGoals.walkTo(c, at, 1.2);
        }

        private void gather() {
            ServerLevel level = (ServerLevel) c.level();
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            long now = level.getGameTime();
            if (spot == null || value(level, spot) == 0) {
                spot = find(level, t.get(), now);
                work = 0;
                if (spot == null) {
                    cmd.working.remove(c.getUUID());
                    if (now - cmd.lastFound > 200) end(c, cmd, "Nothing left to gather there");
                    else hold();
                    return;
                }
                cmd.working.put(c.getUUID(), spot);
                cmd.lastFound = now;
            }
            if (TribeGoals.dist(c, spot) > 2.5) {
                TribeGoals.walkTo(c, spot, 1.15);
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                return;
            }
            c.getLookControl().setLookAt(Vec3.atCenterOf(spot));
            c.setActivity(dev.primordia.core.anim.Activity.WORK);
            double skill = Math.max(TribeRoles.skill(c, Roles.GATHERER), 0.75);
            BlockState s = level.getBlockState(spot);
            boolean ripe = TribeGoals.harvestValue(level, spot, s) > 0;
            int base = TribeWorkRules.HARVEST_TICKS * (ripe ? 1 : TribeWorkRules.FORAGE_SLOWDOWN);
            if (++work < TribeWorkRules.ticksFor(base, skill)) return;
            work = 0;
            int value = value(level, spot);
            if (ripe) {
                TribeGoals.harvest(level, spot, s, c);
                value = (int) Math.round(value * TribeGoals.gatherShare(t.get().copy().diet()));
            } else {
                TribeGoals.USED.get().computeIfAbsent(t.get().id(), k -> new HashMap<>()).put(spot.asLong(), now);
                level.playSound(null, spot, s.getFluidState().is(net.minecraft.tags.FluidTags.WATER)
                        ? PrimordiaSounds.TRIBE_FISH.get() : PrimordiaSounds.TRIBE_GATHER.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
            }
            c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            int food = Math.max(1, (int) Math.round(value * skill));
            Tribes.storeFood(level.getServer(), t.get().id(), food);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight() + 0.2, c.getZ(), 2, 0.2, 0.1, 0.2, 0);
            spot = null;
        }

        private int value(ServerLevel level, BlockPos p) {
            int v = TribeGoals.harvestValue(level, p, level.getBlockState(p));
            return v > 0 ? v : TribeGoals.forageValue(level, p);
        }

        private BlockPos find(ServerLevel level, Tribe t, long now) {
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            int r = PartyRules.GATHER_RADIUS;
            for (BlockPos q : BlockPos.betweenClosed(cmd.pos.offset(-r, -3, -r), cmd.pos.offset(r, 3, r))) {
                if (cmd.working.values().contains(q) && !q.equals(cmd.working.get(c.getUUID()))) continue;
                int v = TribeGoals.harvestValue(level, q, level.getBlockState(q));
                if (v == 0 && (TribeGoals.forageValue(level, q) == 0 || !TribeGoals.rested(t, q, now))) continue;
                double d = c.distanceToSqr(Vec3.atCenterOf(q)) - v * 4; // ripe food first
                if (d < bestD) {
                    bestD = d;
                    best = q.immutable();
                }
            }
            return best;
        }

        private void steal() {
            ServerLevel level = (ServerLevel) c.level();
            if (!(level.getBlockEntity(cmd.pos) instanceof Container store)) {
                end(c, cmd, "That store is gone");
                return;
            }
            if (TribeGoals.dist(c, cmd.pos) > 2.5) {
                TribeGoals.walkTo(c, cmd.pos, 1.3);
                return;
            }
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            Optional<RivalTribe> rival = Rivals.campAround(level.getServer(), level.dimension().location().toString(), cmd.pos);
            if (!cmd.stoleOnce && rival.isPresent()) {
                cmd.stoleOnce = true;
                Rivals.steal(level.getServer(), rival.get()); // the rival notices, and its own store is raided too
            }
            int left = PartyRules.STEAL_ITEMS, food = 0;
            for (int i = 0; i < store.getContainerSize() && left > 0; i++) {
                ItemStack s = store.getItem(i);
                int each = Tribes.foodValue(s);
                if (each == 0) continue;
                int n = Math.min(left, s.getCount());
                food += each * n;
                left -= n;
                store.removeItem(i, n);
            }
            store.setChanged();
            cmd.done.add(c.getUUID());
            c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.playSound(null, cmd.pos, dev.primordia.neoforge.sound.PrimordiaSounds.PARTY_SUPPLY.get(), SoundSource.NEUTRAL, 0.7f, 1.1f);
            int kept = food > 0 ? Tribes.storeFood(level.getServer(), t.get().id(), food) : 0;
            boolean empty = true;
            for (int i = 0; i < store.getContainerSize(); i++) if (Tribes.foodValue(store.getItem(i)) > 0) empty = false;
            ServerPlayer p = TribeGoals.leader(c, t.get()).orElse(null);
            if (p != null) {
                if (kept > 0) Notify.bar(p, Notify.Tone.NEWS, "tribe.party.carried_off", c.getName().getString(), kept);
                else Notify.bar(p, Notify.Tone.NOTE, "tribe.party.no_food_in_store");
            }
            if (empty) end(c, cmd, "Their store is empty");
        }
    }
}

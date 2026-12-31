package dev.primordia.neoforge.claim;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.ClaimEvent;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.ClaimMap;
import dev.primordia.core.claim.ClaimPolicy;
import dev.primordia.core.claim.ClaimRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.OwnershipRules;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

/**
 * The world's land claims as one service: who owns a chunk (loaded or not), and the single "may this player do
 * this here" check that tribes, towns, colonies and add-ons all use. Claimed land is protected against breaking,
 * placing, using blocks, opening containers and hurting animals, by the owner's {@link ClaimPolicy}.
 *
 * <p>Who counts as a member or an ally of an owner: a player's own land is theirs and their teammates are allies;
 * a team's members are members; a species' or settlement's players (see {@code OwnershipRules}) are members and
 * their teammates allies. Other systems add their answers with {@link #addRelations} (factions at war, say) and
 * new owner kinds with {@link #addKind}.
 */
public final class Claims {
    private Claims() {}

    private static final List<ClaimRules.Relations> extraRelations = new CopyOnWriteArrayList<>();
    private static final Map<String, ClaimRules.Relations> kindRelations = new ConcurrentHashMap<>();
    private static final Map<String, BiFunction<MinecraftServer, UUID, String>> kindNames = new ConcurrentHashMap<>();
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> bypass = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashSet<>()); // memory-only: an op's bypass toggle, off again after a restart

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Claims::onBreak);
        NeoForge.EVENT_BUS.addListener(Claims::onPlace);
        NeoForge.EVENT_BUS.addListener(Claims::onUseBlock);
        NeoForge.EVENT_BUS.addListener(Claims::onUseItem);
        NeoForge.EVENT_BUS.addListener(Claims::onAttack);
        NeoForge.EVENT_BUS.addListener(Claims::onHurt);
        NeoForge.EVENT_BUS.addListener(Claims::onExplosion);
        NeoForge.EVENT_BUS.addListener(Claims::onMobGrief);
        NeoForge.EVENT_BUS.addListener(Claims::onTrample);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> bypass.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> bypass.get().clear());
        ClaimCommands.register();
    }

    /** The side a claim owner is in the relations ledger, if it has one. */
    static Optional<dev.primordia.core.faction.Side> side(Claimant owner) {
        return switch (owner.kind()) {
            case Claimant.PLAYER -> Optional.of(dev.primordia.core.faction.Side.player(owner.id()));
            case Claimant.TEAM -> Optional.of(dev.primordia.core.faction.Side.team(owner.id()));
            case Claimant.SPECIES -> Optional.of(dev.primordia.core.faction.Side.species(owner.id().toString()));
            default -> dev.primordia.core.faction.Side.parse(owner.kind() + ":" + owner.id()).filter(s -> s.kind().equals(owner.kind()));
        };
    }

    /**
     * Ledger stances between the player (or their team) and the owner: war makes them hostile, an alliance an
     * ally. Neutral says nothing.
     */
    static Relation ledgerRelation(MinecraftServer server, UUID player, Claimant owner) {
        Optional<dev.primordia.core.faction.Side> theirs = side(owner);
        if (theirs.isEmpty()) return null;
        List<dev.primordia.core.faction.Side> mine = new java.util.ArrayList<>();
        mine.add(dev.primordia.core.faction.Side.player(player));
        Teams.roster(server).teamOf(player).ifPresent(t -> mine.add(dev.primordia.core.faction.Side.team(t)));
        Relation r = null;
        for (var s : mine) {
            if (s.equals(theirs.get())) continue;
            var stance = dev.primordia.neoforge.faction.Relations.get(server, s, theirs.get()).stance();
            Relation here = stance == dev.primordia.core.faction.Stance.WAR ? Relation.HOSTILE
                    : stance == dev.primordia.core.faction.Stance.ALLIED ? Relation.ALLY : null;
            if (here != null) r = r == null ? here : r.combine(here);
        }
        return r;
    }

    // ---- extension points ----------------------------------------------------------------------------------

    /**
     * Adds a source of relations, asked for every owner kind after the built-in rules. Answers are combined:
     * membership anywhere wins, then hostility anywhere, then the friendliest. Return null for "no opinion".
     */
    public static void addRelations(ClaimRules.Relations relations) {
        extraRelations.add(relations);
    }

    /** Adds an owner kind (say {@code colony}): who its members and allies are, and its name in messages. */
    public static void addKind(String kind, ClaimRules.Relations relations, BiFunction<MinecraftServer, UUID, String> name) {
        kindRelations.put(kind, relations);
        kindNames.put(kind, name);
    }

    // ---- reading -------------------------------------------------------------------------------------------

    public static ClaimMap map(MinecraftServer server) {
        return ClaimData.get(server).map;
    }

    public static ChunkRef chunk(ResourceKey<Level> dim, BlockPos pos) {
        return ChunkRef.ofBlock(dim.location().toString(), pos.getX(), pos.getZ());
    }

    /** Who owns the chunk at {@code pos}. Works for chunks that aren't loaded. */
    public static Optional<Claimant> ownerAt(MinecraftServer server, ResourceKey<Level> dim, BlockPos pos) {
        return map(server).ownerAt(chunk(dim, pos));
    }

    /** How {@code player} stands with {@code owner}, whatever the land. */
    public static Relation relation(MinecraftServer server, UUID player, Claimant owner) {
        Relation r = builtIn(server, player, owner);
        if (r == Relation.MEMBER) return r;
        // A town's resident who is no teammate of its leader is still its friend (civ.Residents).
        if (r == Relation.OUTSIDER && resident(server, player, owner)) r = Relation.ALLY;
        Relation ledger = ledgerRelation(server, player, owner);
        if (ledger != null) r = r.combine(ledger);
        for (ClaimRules.Relations extra : extraRelations) {
            Relation other = extra.relation(player, owner);
            if (other != null) r = r.combine(other);
        }
        return r;
    }

    private static Relation builtIn(MinecraftServer server, UUID player, Claimant owner) {
        switch (owner.kind()) {
            case Claimant.TEAM -> {
                var roster = Teams.roster(server);
                if (roster.teamOf(player).filter(owner.id()::equals).isPresent()) return Relation.MEMBER;
                for (UUID m : roster.teams().getOrDefault(owner.id(), List.of())) {
                    if (Teams.allied(server, m, player)) return Relation.ALLY;
                }
                return Relation.OUTSIDER;
            }
            case Claimant.PLAYER, Claimant.SPECIES, Claimant.SETTLEMENT -> {
                Owner o = new Owner(Owner.Kind.valueOf(owner.kind().toUpperCase(java.util.Locale.ROOT)), owner.id());
                var world = Ownership.world(server);
                if (OwnershipRules.canCommand(o, player, world)) return Relation.MEMBER;
                return OwnershipRules.friendlyToPlayer(o, player, world) ? Relation.ALLY : Relation.OUTSIDER;
            }
            default -> {
                ClaimRules.Relations r = kindRelations.get(owner.kind());
                Relation answer = r == null ? null : r.relation(player, owner);
                return answer == null ? Relation.OUTSIDER : answer;
            }
        }
    }

    /** The one check: may {@code player} do {@code action} in {@code where}? Fires {@link ClaimEvent.Check} on claimed land. */
    public static boolean may(MinecraftServer server, UUID player, ChunkRef where, ClaimAction action) {
        if (bypass.get().contains(player) || !enabled(server)) return true;
        ClaimMap map = map(server);
        if (map.ownerAt(where).isEmpty()) return true;
        ClaimRules.Decision d = guestDecision(server, player, action,
                ClaimRules.check(map, where, player, action, (p, o) -> buildRelation(server, p, o)));
        return NeoForge.EVENT_BUS.post(new ClaimEvent.Check(server, where, player, action, d)).isAllowed();
    }

    /**
     * A newcomer in their guest time ({@link Teams#isGuest}) on a tribe's or town's land that only their team opens to
     * them: doors and the like, and nothing else. Land they lead, and anything a policy or an alliance would give
     * them without the team, is left as it is.
     */
    static ClaimRules.Decision guestDecision(MinecraftServer server, UUID player, ClaimAction action, ClaimRules.Decision d) {
        if (d.relation() != Relation.MEMBER || d.owner().isEmpty() || !Teams.isGuest(server, player)) return d;
        Claimant owner = holder(server, d.owner().get());
        if (!Claimant.SETTLEMENT.equals(owner.kind()) || relation(server, player, owner) == Relation.MEMBER) return d;
        return new ClaimRules.Decision(action == ClaimAction.USE, d.owner(), Relation.ALLY);
    }

    /**
     * How {@code player} stands with {@code owner} when it comes to building there. Teammates of whoever leads the
     * land (its player, its species' players, its settlement's leader) build like members: a team shares its
     * cities and claims (playtest 22 Dec: teammates couldn't place blocks or use items in a teammate's
     * civilization). Allies through the relations ledger and everyone else keep the owner's policy, and teammates
     * stay allies everywhere else (they can't unclaim, say).
     */
    public static Relation buildRelation(MinecraftServer server, UUID player, Claimant owner) {
        Claimant holder = holder(server, owner);
        if (!holder.equals(owner)) {
            Relation there = relation(server, player, owner);
            return there == Relation.MEMBER ? there : buildRelation(server, player, holder);
        }
        Relation r = relation(server, player, owner);
        if (r == Relation.OUTSIDER && townAlly(server, player, owner)) return Relation.ALLY;
        return r == Relation.ALLY && (teammateOfLeader(server, player, owner) || resident(server, player, owner)) ? Relation.MEMBER : r;
    }

    /** Whose rules a rival city's land goes by: those of the town that holds it, else its own. Any other land has its owner's. */
    static Claimant holder(MinecraftServer server, Claimant owner) {
        if (!Claimant.CITY.equals(owner.kind())) return owner;
        return dev.primordia.neoforge.civ.rival.RivalCities.holder(server, owner.id()).map(t -> new Claimant(Claimant.SETTLEMENT, t)).orElse(owner);
    }

    /** Whether the land is a town's and the player has a saved home in that town. */
    static boolean resident(MinecraftServer server, UUID player, Claimant owner) {
        return Claimant.SETTLEMENT.equals(owner.kind()) && dev.primordia.neoforge.civ.Residents.livesIn(server, player, owner.id());
    }

    /**
     * Whether the land is a town's and the player lives in a town allied with it. Only the land check asks this: an
     * allied town's people are welcome through its doors, but they don't live there (its Hall, Totem and stores).
     */
    static boolean townAlly(MinecraftServer server, UUID player, Claimant owner) {
        if (!Claimant.SETTLEMENT.equals(owner.kind())) return false;
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        if (towns.get(owner.id()).isEmpty()) return false;
        return dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, player).filter(t -> !t.id().equals(owner.id())
                && dev.primordia.neoforge.faction.Relations.allied(server, dev.primordia.core.faction.Side.town(t.id()),
                dev.primordia.core.faction.Side.town(owner.id()))).isPresent();
    }

    /** Whether the player is on the same team as a player who leads this owner's land. */
    static boolean teammateOfLeader(MinecraftServer server, UUID player, Claimant owner) {
        return switch (owner.kind()) {
            case Claimant.PLAYER, Claimant.SPECIES, Claimant.SETTLEMENT -> {
                Owner o = new Owner(Owner.Kind.valueOf(owner.kind().toUpperCase(java.util.Locale.ROOT)), owner.id());
                yield OwnershipRules.friendlyToPlayer(o, player, Ownership.world(server));
            }
            default -> false;
        };
    }

    public static boolean may(ServerPlayer player, ResourceKey<Level> dim, BlockPos pos, ClaimAction action) {
        return may(player.server, player.getUUID(), chunk(dim, pos), action);
    }

    /** A name for an owner in messages: the player's name, "your team", a settlement's name. */
    public static String describe(MinecraftServer server, Claimant owner) {
        return switch (owner.kind()) {
            case Claimant.PLAYER -> {
                ServerPlayer online = server.getPlayerList().getPlayer(owner.id());
                if (online != null) yield online.getGameProfile().getName();
                var cache = server.getProfileCache();
                yield cache == null ? "another player" : cache.get(owner.id()).map(g -> g.getName()).orElse("another player");
            }
            case Claimant.TEAM -> "a team";
            case Claimant.SPECIES -> SpeciesRegistry.get(server).find(owner.id()).map(s -> "the " + s.name() + " species").orElse("a species");
            case Claimant.SETTLEMENT -> OwnershipData.get(server).settlement(owner.id()).map(s -> s.name()).orElse("a settlement");
            default -> {
                var f = kindNames.get(owner.kind());
                yield f == null ? "a " + owner.kind() : f.apply(server, owner.id());
            }
        };
    }

    // ---- changing ------------------------------------------------------------------------------------------

    /**
     * Claims a chunk. {@code limit} caps how many chunks the owner may hold (0: no cap); {@code by} is the player
     * who made the claim, if any. Fires {@link ClaimEvent.Claim}; a cancelled claim answers {@code TAKEN}.
     */
    public static ClaimMap.Result claim(MinecraftServer server, ChunkRef where, Claimant owner, int limit, @Nullable UUID by) {
        ClaimData d = ClaimData.get(server);
        Optional<Claimant> now = d.map.ownerAt(where);
        if (now.isPresent()) return now.get().equals(owner) ? ClaimMap.Result.ALREADY_YOURS : ClaimMap.Result.TAKEN;
        if (limit > 0 && d.map.count(owner) >= limit) return ClaimMap.Result.LIMIT_REACHED;
        if (NeoForge.EVENT_BUS.post(new ClaimEvent.Claim(server, where, owner, by)).isCanceled()) return ClaimMap.Result.TAKEN;
        ClaimMap.Result r = d.map.claim(where, owner, limit);
        if (r == ClaimMap.Result.CLAIMED) d.setDirty();
        return r;
    }

    /** Releases a chunk if {@code owner} holds it. */
    public static boolean unclaim(MinecraftServer server, ChunkRef where, Claimant owner) {
        ClaimData d = ClaimData.get(server);
        if (!d.map.unclaim(where, owner)) return false;
        d.setDirty();
        NeoForge.EVENT_BUS.post(new ClaimEvent.Unclaimed(server, where, owner));
        return true;
    }

    /** Releases everything an owner holds (a team breaks up, a settlement is abandoned). */
    public static int releaseAll(MinecraftServer server, Claimant owner) {
        ClaimData d = ClaimData.get(server);
        List<ChunkRef> chunks = d.map.chunksOf(owner);
        int n = d.map.releaseAll(owner);
        if (n > 0) d.setDirty();
        for (ChunkRef c : chunks) NeoForge.EVENT_BUS.post(new ClaimEvent.Unclaimed(server, c, owner));
        return n;
    }

    /** Hands all of one owner's land to another (a player's land joining their tribe). */
    public static int transfer(MinecraftServer server, Claimant from, Claimant to) {
        ClaimData d = ClaimData.get(server);
        int n = d.map.transfer(from, to);
        if (n > 0) d.setDirty();
        return n;
    }

    public static void setPolicy(MinecraftServer server, Claimant owner, ClaimPolicy policy) {
        ClaimData d = ClaimData.get(server);
        d.map.setPolicy(owner, policy);
        d.setDirty();
    }

    /** Ops: ignore claims until toggled off or they log out. Returns the new state. */
    public static boolean toggleBypass(ServerPlayer p) {
        if (bypass.get().remove(p.getUUID())) return false;
        bypass.get().add(p.getUUID());
        return true;
    }

    // ---- protection ----------------------------------------------------------------------------------------

    /** Land protection is on (the {@code landClaims} config switch). */
    public static boolean enabled(MinecraftServer server) {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.LAND_CLAIMS);
    }

    private static boolean denied(ServerPlayer p, ResourceKey<Level> dim, BlockPos pos, ClaimAction action) {
        if (may(p, dim, pos, action)) return false;
        Optional<Claimant> owner = ownerAt(p.server, dim, pos);
        // A guest on their team's land reads why, not that it belongs to someone else.
        if (owner.isPresent() && Teams.isGuest(p.server, p.getUUID()) && buildRelation(p.server, p.getUUID(), owner.get()) == Relation.MEMBER) {
            Notify.bar(p, Notify.Tone.NOTE, "team.teams.guest_no");
            return true;
        }
        String who = owner.map(o -> describe(p.server, o)).orElse("someone");
        Notify.bar(p, Notify.Tone.DANGER, "claim.claims.this_land_belongs", who);
        return true;
    }

    private static void onBreak(BlockEvent.BreakEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof Level level
                && denied(p, level.dimension(), e.getPos(), ClaimAction.BREAK)) {
            e.setCanceled(true);
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getLevel() instanceof Level level
                && denied(p, level.dimension(), e.getPos(), ClaimAction.PLACE)) {
            e.setCanceled(true);
            dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
        }
    }

    private static void onUseBlock(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Level level = e.getLevel();
        BlockPos pos = e.getPos();
        if (ownerAt(p.server, level.dimension(), pos).isEmpty()) return;
        ClaimAction action = level.getBlockEntity(pos) instanceof Container ? ClaimAction.OPEN_CONTAINERS : ClaimAction.USE;
        // Sneaking with an item skips the block, as in vanilla; the item use is then a placement check.
        boolean usesBlock = !(p.isSecondaryUseActive() && !p.getItemInHand(e.getHand()).isEmpty());
        // A claim's own functional blocks (a rival city's Hall) run their own checks.
        if (level.getBlockState(pos).getBlock() instanceof ClaimExempt) usesBlock = false;
        // An item with rules of its own (a siege ladder) says itself why it can't be used there.
        boolean ruled = p.getItemInHand(e.getHand()).getItem() instanceof ClaimExempt;
        if (usesBlock && (ruled ? !may(p, level.dimension(), pos, action) : denied(p, level.dimension(), pos, action))) {
            e.setUseBlock(TriState.FALSE);
        }
        // Buckets, flint and steel, bone meal and the like change the land: the same rule as placing.
        if (!ruled && !p.getItemInHand(e.getHand()).isEmpty() && !may(p, level.dimension(), pos.relative(e.getFace() == null
                ? net.minecraft.core.Direction.UP : e.getFace()), ClaimAction.PLACE)) {
            e.setUseItem(TriState.FALSE);
            if (p.getItemInHand(e.getHand()).getItem() instanceof net.minecraft.world.item.BlockItem) dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
        }
        if (e.getUseBlock() == TriState.FALSE && e.getUseItem() == TriState.FALSE) {
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    /**
     * A bucket isn't used on the block but in the air, just after {@link #onUseBlock} has turned it down, and looks for its
     * own spot: filling or emptying one on someone's land is the same as placing there.
     */
    private static void onUseItem(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem)) return;
        if (!(p.pick(p.blockInteractionRange(), 1, true) instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return;
        // Using the block itself (a cauldron, a chest) comes first and is asked about there.
        if (!denied(p, p.level().dimension(), hit.getBlockPos(), ClaimAction.PLACE)
                && !denied(p, p.level().dimension(), hit.getBlockPos().relative(hit.getDirection()), ClaimAction.PLACE)) return;
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        p.containerMenu.sendAllDataToRemote(); // their client has already poured it
    }

    /**
     * Explosions leave claimed blocks alone: creepers, stray TNT, beds in the Nether, everything. The one
     * exception is an explosion a player set off (their TNT, their end crystal) on land where they may break.
     */
    private static void onExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || e.getAffectedBlocks().isEmpty()) return;
        MinecraftServer server = level.getServer();
        ClaimMap map = map(server);
        if (map.total() == 0 || !enabled(server)) return;
        ResourceKey<Level> dim = level.dimension();
        ServerPlayer cause = e.getExplosion().getIndirectSourceEntity() instanceof ServerPlayer p ? p : null;
        Map<Long, Boolean> safe = new java.util.HashMap<>(); // per chunk: protected?
        e.getAffectedBlocks().removeIf(pos -> safe.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(pos), k -> {
            ChunkRef c = chunk(dim, pos);
            if (map.ownerAt(c).isEmpty()) return false;
            return cause == null || !may(server, cause.getUUID(), c, ClaimAction.BREAK);
        }));
    }

    /**
     * Hostile mobs can't grief claimed land: endermen don't lift its blocks, zombies don't break its doors, ravagers and
     * withers don't smash it. Like MineColonies' colony protection; passive animals (sheep eating grass) still may.
     */
    private static void onMobGrief(net.neoforged.neoforge.event.entity.EntityMobGriefingEvent e) {
        if (!(e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy) || !(e.getEntity().level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        if (!enabled(level.getServer())) return;
        if (ownerAt(level.getServer(), level.dimension(), e.getEntity().blockPosition()).isPresent()) e.setCanGrief(false);
    }

    /**
     * Nobody tramples claimed farmland but those who may break there: not a visitor jumping on a rival city's crops
     * (0.24.6 playtest), nor their creatures, nor any mob. A tame creature answers for its owner.
     */
    private static void onTrample(BlockEvent.FarmlandTrampleEvent e) {
        if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || !enabled(level.getServer())) return;
        if (ownerAt(level.getServer(), level.dimension(), e.getPos()).isEmpty()) return;
        UUID who = e.getEntity() instanceof ServerPlayer p ? p.getUUID()
                : e.getEntity() instanceof net.minecraft.world.entity.OwnableEntity o ? o.getOwnerUUID() : null;
        if (who == null || !may(level.getServer(), who, chunk(level.dimension(), e.getPos()), ClaimAction.BREAK)) e.setCanceled(true);
    }

    private static void onAttack(AttackEntityEvent e) {
        Entity target = e.getTarget();
        // A besieged city's defenders may be fought by its besiegers on its own claim (playtest 19 Dec: players
        // couldn't hit guards; only their companions could).
        if (e.getEntity() instanceof ServerPlayer p && target instanceof Animal
                && !dev.primordia.neoforge.civ.war.Sieges.fightable(p.server, target, p)
                && !dev.primordia.neoforge.civ.influence.FestivalGuests.isGuest(target) && !dev.primordia.neoforge.contest.Championships.isFighter(target)
                && denied(p, target.level().dimension(), target.blockPosition(), ClaimAction.HURT_ANIMALS)) {
            e.setCanceled(true);
        }
    }

    /**
     * What a blow can't do on someone's land, a shot can't either (0.39.0 playtest: "you can shoot people with
     * projectiles while they are in their towns"): arrows, spit, thrown spears and anything else that hurts for a player.
     */
    private static void onHurt(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !sheltered(p, e.getEntity())) return;
        denied(p, e.getEntity().level().dimension(), e.getEntity().blockPosition(), ClaimAction.HURT_ANIMALS); // says whose land it is
        e.setCanceled(true);
    }

    /**
     * Whether the land {@code target} stands on keeps {@code p}'s shots off it. Not one that has turned on {@code p},
     * nor raiders and robbers, whoever's land they are on, nor a besieged city's defenders.
     */
    public static boolean sheltered(ServerPlayer p, Entity target) {
        if (!(target instanceof Animal a) || a.getTarget() == p || dev.primordia.neoforge.civ.influence.FestivalGuests.isGuest(target) || dev.primordia.neoforge.contest.Championships.isFighter(target)) return false;
        var d = target.getPersistentData();
        if (d.getBoolean(dev.primordia.neoforge.civ.war.TownRaids.TAG) || d.getBoolean(dev.primordia.neoforge.civ.rival.Robbery.TAG)
                || target.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG) && !dev.primordia.neoforge.civ.CityFolk.is(target)) return false;
        return !may(p, target.level().dimension(), target.blockPosition(), ClaimAction.HURT_ANIMALS)
                && !dev.primordia.neoforge.civ.war.Sieges.fightable(p.server, target, p);
    }
}

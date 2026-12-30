package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.Founding;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Tribe stage, server side: founding at an uncarved Totem, the free kin hatches, and dusk upkeep. The rules live in
 * {@code core.tribe}; this class reads the world for them and applies what they decide.
 */
public final class Tribes {
    private Tribes() {}

    /** How often the free-hatch timer is checked, in ticks. */
    static final int HATCH_CHECK = 20;

    public static void register() {
        WorldClock.every(HATCH_CHECK, Tribes::hatchDue);
        WorldClock.every(HATCH_CHECK, Tribes::milestones);
        WorldClock.every(LATE_JOIN_CHECK, Tribes::lateCompanions);
        TribeHud.register();
        SeaCamp.register();
        TribeRivalry.register();
        NightProwlers.register();
        DuskRitual.register();
        KinStories.register();
        TribeView.register();
        TribeMove.register();
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NightFell e) -> dusk(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && e.getEntity().level() instanceof ServerLevel level) memberGone(level.getServer(), c.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && e.getLevel() instanceof ServerLevel level) checkMembership(level.getServer(), c);
        });
    }

    /** A member died: it leaves the tribe's record, so it no longer fills a slot or eats. */
    static void memberGone(MinecraftServer server, UUID member) {
        TribeSavedData data = TribeSavedData.get(server);
        data.withMember(member).ifPresent(t -> data.put(t.leave(member)));
    }

    /** A member is gone for good though nobody saw it fall. */
    public static void lost(MinecraftServer server, UUID member) {
        memberGone(server, member);
    }

    /** The level a tribe or town lives in. */
    public static Optional<ServerLevel> level(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe).map(t -> levelOf(server, t));
    }

    /**
     * A creature owned by a tribe that no longer lists it (it left from hunger while unloaded, or the tribe is gone)
     * turns wild when it loads.
     */
    static void checkMembership(MinecraftServer server, CreatureEntity c) {
        Optional<Owner> owner = c.groupOwner();
        if (owner.isEmpty() || owner.get().kind() != Owner.Kind.SETTLEMENT || dev.primordia.neoforge.civ.war.Armies.madeHere(c)) return; // troops are nobody's members
        TribeSavedData data = TribeSavedData.get(server);
        boolean tribeOwned = data.get(owner.get().id()).isPresent() || OwnershipData.get(server).settlement(owner.get().id())
                .map(st -> st.species().equals(st.id())).orElse(false);
        if (!tribeOwned) return; // some other settlement
        if (data.get(owner.get().id()).map(t -> t.has(c.getUUID())).orElse(false)) return;
        turnWild(c);
    }

    static void turnWild(CreatureEntity c) {
        c.setGroupOwner(null);
        c.setTame(false, true);
        c.setSquadMarks(0); // no troop of anybody's
    }

    public static int maxMembers() {
        return TribeRules.MAX_MEMBERS;
    }

    /**
     * The tribe's member ceiling with its town's finished Houses and the room each rival tribe won adds. Both come on
     * top of what the Dens give ({@link TribeRules#populationCap}).
     */
    public static int maxMembers(MinecraftServer server, UUID tribeId) {
        return TribeRules.MAX_MEMBERS + dev.primordia.core.tribe.RivalRules.ROOM_PER_WIN * Rivals.wonCount(server, tribeId)
                + dev.primordia.core.civ.TownEffects.extraCitizens(
                dev.primordia.neoforge.civ.TownSavedData.get(server).buildings(tribeId));
    }

    /** The food store's cap with the town's Granary. */
    public static int foodCap(MinecraftServer server, Tribe t) {
        return dev.primordia.core.civ.TownEffects.foodCap(t.foodCap(), dev.primordia.neoforge.civ.TownSavedData.get(server).buildings(t.id()));
    }

    public static Optional<Tribe> ledBy(ServerPlayer p) {
        return TribeSavedData.get(p.server).ledBy(p.getUUID());
    }

    public static boolean leadsTribe(ServerPlayer p) {
        return ledBy(p).isPresent();
    }

    /**
     * The tribe the player lives in: the one they lead, else a teammate's. Teammates may each lead one; a player who
     * leads none lives in the one that is a town, else the oldest.
     */
    public static Optional<Tribe> teamTribe(ServerPlayer p) {
        Optional<Tribe> own = ledBy(p);
        if (own.isPresent()) return own;
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(p.server);
        return TribeSavedData.get(p.server).all().stream()
                .filter(t -> dev.primordia.neoforge.team.Teams.allied(p.server, t.chief(), p.getUUID()))
                .min(java.util.Comparator.<Tribe, Boolean>comparing(t -> towns.get(t.id()).isEmpty())
                        .thenComparing(Tribe::foundedDay).thenComparing(Tribe::id));
    }

    // ---- the founding checks ----------------------------------------------------------------------------------

    /** The founding site as {@link Founding} sees it, for a Totem at {@code pos}. */
    static Founding.Site site(ServerPlayer p, ServerLevel level, BlockPos pos) {
        boolean done = Stages.allows(p, StageRules.Feature.TRIBE_COMMAND);
        MinecraftServer server = p.server;
        Optional<NestBlockEntity> nest = usableNestNear(p, level, pos, TribeRules.NEST_RANGE);
        return new Founding.Site(done, leadsTribe(p), nest.isPresent(), nest.filter(n -> n.place() == dev.primordia.core.dwell.Dwelling.WATER).isPresent() && !SeaCamp.may(p),
                dev.primordia.neoforge.civ.rival.EarlyCities.tooNear(level, pos).isPresent(),
                c -> Claims.map(server).ownerAt(c).or(() -> reservedBy(server, c)),
                owner -> !Claimant.SETTLEMENT.equals(owner.kind()) && friendly(server, p.getUUID(), owner),
                c -> strangerNestIn(p, level, c));
    }

    /**
     * The tribe whose grown 5x5 land would cover this chunk, if any. Founding treats it as taken, so two tribes'
     * land never collides when they grow.
     */
    static Optional<Claimant> reservedBy(MinecraftServer server, ChunkRef c) { return reservedBy(server, c, null); }

    /** The same, with one tribe left out: the one that moves. */
    private static Optional<Claimant> reservedBy(MinecraftServer server, ChunkRef c, @javax.annotation.Nullable UUID but) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            if (t.id().equals(but)) continue;
            if (!t.totem().dim().equals(c.dim())) continue;
            ChunkRef centre = ChunkRef.ofBlock(t.totem().dim(), t.totem().x(), t.totem().z());
            if (Math.abs(centre.x() - c.x()) <= TribeRules.CLAIM_RADIUS_GROWN && Math.abs(centre.z() - c.z()) <= TribeRules.CLAIM_RADIUS_GROWN)
                return Optional.of(new Claimant(Claimant.SETTLEMENT, t.id()));
        }
        return Rivals.reservedBy(server, c); // a rival's camp is no place to found
    }

    public static boolean friendly(MinecraftServer server, UUID player, Claimant owner) {
        Relation r = Claims.relation(server, player, owner);
        return r == Relation.MEMBER || r == Relation.ALLY;
    }

    /** Why a tribe can't move its Totem to {@code pos}: the rules of founding, with its own land and its own reach left out. */
    public static Optional<Founding.Refusal> moveRefusal(ServerPlayer p, ServerLevel level, BlockPos pos, Tribe t) {
        Founding.Site s = site(p, level, pos);
        Claimant own = new Claimant(Claimant.SETTLEMENT, t.id());
        Founding.Site moving = new Founding.Site(s.creatureDone(), false, s.nestInRange(), s.seabed(), s.nearCity(),
                c -> Claims.map(p.server).ownerAt(c).filter(o -> !o.equals(own)).or(() -> reservedBy(p.server, c, t.id())), s.friendly(), s.strangerHome());
        return Founding.placeRefusal(moving, level.dimension().location().toString(), pos.getX(), pos.getZ());
    }

    /** One chat line naming the rule that failed. */
    static Component refusal(Founding.Refusal r) {
        return refusal(r, EarlyPeoplesRules.TOTEM_FROM_CITY);
    }

    /** @param fromCity how far from a village a Totem stands in this world */
    static Component refusal(Founding.Refusal r, int fromCity) {
        String text = switch (r) {
            case GATE -> "Finish the creature stage first: reach level 5 and deal with your region's apex.";
            case NETHER -> "A Totem can't stand in the Nether. Visit, hunt and trade here, and found your tribe at home.";
            case OTHER_WORLD -> "A Totem can only stand on your home planet, in the Overworld.";
            case HAS_TRIBE -> "You already lead a tribe.";
            case NO_NEST -> "A Totem must stand within " + TribeRules.NEST_RANGE + " blocks of a Nest you may use.";
            case SEABED -> "You and all your kin must breathe under water to live here. Add Gill slits at your Nest, be born to the sea, or raise your Totem on land or in a cave.";
            case NEAR_CITY -> "A village is too close. Settle at least " + fromCity + " blocks from it, so your tribe has room to become a town.";
            case CLAIM_TAKEN -> "Someone else's land is too close. A tribe's land grows to 5x5 chunks around its Totem.";
            case COVERS_HOME -> "Another player's Nest is too close. A tribe's land would cover it.";
            case NO_DNA -> "Founding a tribe costs " + TribeRules.FOUNDING_DNA + " DNA.";
        };
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    /** The nearest Nest within {@code range} blocks of {@code pos} that the player may use, in loaded chunks. */
    public static Optional<NestBlockEntity> usableNestNear(ServerPlayer p, ServerLevel level, BlockPos pos, int range) {
        NestBlockEntity best = null;
        double bestD = (double) range * range;
        for (BlockEntity be : blockEntitiesNear(level, pos, range)) {
            if (!(be instanceof NestBlockEntity nest) || !nest.mayUse(p)) continue;
            double d = nest.getBlockPos().distSqr(pos);
            if (d <= bestD) {
                best = nest;
                bestD = d;
            }
        }
        return Optional.ofNullable(best);
    }

    static boolean strangerNestIn(ServerPlayer p, ServerLevel level, ChunkRef c) {
        if (!c.dim().equals(level.dimension().location().toString()) || !level.hasChunk(c.x(), c.z())) return false;
        LevelChunk chunk = level.getChunk(c.x(), c.z());
        for (BlockEntity be : chunk.getBlockEntities().values())
            if (be instanceof NestBlockEntity nest && nest.owner() != null && !nest.mayUse(p)) return true;
        return false;
    }

    static List<BlockEntity> blockEntitiesNear(ServerLevel level, BlockPos pos, int range) {
        List<BlockEntity> out = new ArrayList<>();
        ChunkPos lo = new ChunkPos(pos.offset(-range, 0, -range)), hi = new ChunkPos(pos.offset(range, 0, range));
        for (int x = lo.x; x <= hi.x; x++)
            for (int z = lo.z; z <= hi.z; z++)
                if (level.hasChunk(x, z)) out.addAll(level.getChunk(x, z).getBlockEntities().values());
        return out;
    }

    /** The stage's goal is shown as a title this long after founding, once the founding title and the recap card have gone. */
    static final int GOAL_TITLE_DELAY = 300;
    /** What a new chief should know starts after that title, one line every six seconds. */
    static final int FIRST_LINE_DELAY = GOAL_TITLE_DELAY + 110, LINE_GAP = 120;

    /** Runs {@code job} for a new chief after {@code ticks}, if they are still here and still lead a tribe. */
    private static void toChief(ServerPlayer p, int ticks, java.util.function.Consumer<ServerPlayer> job) {
        MinecraftServer server = p.server;
        UUID id = p.getUUID();
        WorldClock.later(server, ticks, () -> {
            ServerPlayer chief = server.getPlayerList().getPlayer(id);
            if (chief != null && leadsTribe(chief)) job.accept(chief);
        });
    }

    // ---- founding ---------------------------------------------------------------------------------------------

    /**
     * Founds a tribe at an uncarved Totem: the checks again, the DNA, the record, the claim, the stage, and the pack,
     * herd and Nest food joining. Returns the tribe, or empty with the refusal sent to the player.
     */
    public static Optional<Tribe> found(ServerPlayer p, TotemBlockEntity totem, String name) {
        ServerLevel level = (ServerLevel) totem.getLevel();
        if (level == null) return Optional.empty();
        BlockPos pos = totem.getBlockPos();
        String dim = level.dimension().location().toString();
        EvolutionData evo = Evolution.get(p);
        Optional<Founding.Refusal> r = foundingRefusal(p, totem);
        if (r.isPresent()) {
            dev.primordia.neoforge.util.Notify.bar(p, refusal(r.get(), dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(p.server)));
            return Optional.empty();
        }
        Genome body = Forms.get(p).genome().orElse(null);
        if (body == null) return Optional.empty();
        Optional<EvolutionData> paid = evo.spend(TribeRules.FOUNDING_DNA);
        if (paid.isEmpty()) {
            dev.primordia.neoforge.util.Notify.bar(p, refusal(Founding.Refusal.NO_DNA));
            return Optional.empty();
        }
        Evolution.set(p, paid.get());

        UUID id = UUID.randomUUID();
        String tribeName = name == null || name.isBlank() ? body.name() + " Tribe" : cleanName(name);
        StageGoals.Style style = StageGoals.Style.parse(evo.goals().style());
        ChiefCopy copy = new ChiefCopy(body, Diet.of(body, PartDataLoader.INSTANCE), Forms.abilities(p), style);
        Optional<NestBlockEntity> nest = usableNestNear(p, level, pos, TribeRules.NEST_RANGE).filter(n -> n.isOwner(p));
        int nestFood = nest.map(n -> n.takeFood(TribeRules.BASE_FOOD_CAP)).orElse(0);
        Tribe tribe = Tribe.found(id, p.getUUID(), tribeName, new Tribe.Totem(dim, pos.getX(), pos.getY(), pos.getZ()), copy,
                nestFood, level.getGameTime(), WorldClock.day(p.server));

        // The tribe is a settlement in the ownership model, so its members answer the chief and their land is its land.
        // Its species is its own id, not the shared world species: other players of the species don't lead your tribe.
        OwnershipData.get(p.server).putSettlement(new Settlement(id, tribeName, id, Optional.of(p.getUUID()), dim,
                pos.getX(), pos.getY(), pos.getZ()));
        Claimant land = new Claimant(Claimant.SETTLEMENT, id);
        int claimed = 0;
        for (ChunkRef c : TribeRules.claimChunks(dim, pos.getX(), pos.getZ(), tribe.claimRadius()))
            if (Claims.claim(p.server, c, land, 0, p.getUUID()) == dev.primordia.core.claim.ClaimMap.Result.CLAIMED) claimed++;
        int shared = TribeRules.claimChunks(dim, pos.getX(), pos.getZ(), tribe.claimRadius()).size() - claimed;
        if (shared > 0) Notify.news(p, Notify.Tone.NOTE, "tribe.tribes.chunks_around_totem_stay", shared); // a teammate's chunk stays theirs: claims may overlap

        tribe = joinCompanions(p, level, pos, tribe, nest);
        TribeSavedData.get(p.server).put(tribe);
        totem.setTribe(id);
        TotemBlock.carve(level, pos);
        Firepit.first(level, tribe, p.getZ() < pos.getZ() + 0.5 ? Direction.NORTH : Direction.SOUTH);
        TribeView.sync(p); // the Totem bears its name at once
        Stages.enter(p, Stage.TRIBE);
        dev.primordia.neoforge.nest.Migrations.check(p); // "Migration turns off": one still open ends here
        members(level, tribe, CreatureEntity::celebrate); // the pack cheers its new Totem

        level.playSound(null, pos, PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.BLOCKS, 1.0f, 0.7f);
        firstInstrument(p, tribe.copy().diet());
        // One thing at a time (Tribe plan, step 4): the founding title, the card for the stage left behind, the goal as a
        // title, then what a new chief should know, a line at a time. The toast and all of the lines stay in the News.
        Notify.event(p, "tribe", "tribe.tribes.founded_first_kin_will", tribeName);
        int needed = Math.max(1, Rivals.board(p.server, tribe.id()).needed());
        Notify.log(p, Notify.text("tribe.tribes.goal_found_town", needed, TribeRules.TOWN_MEMBERS));
        toChief(p, GOAL_TITLE_DELAY, chief -> Notify.title(chief, Notify.text("tribe.tribes.goal_title", needed).withStyle(net.minecraft.ChatFormatting.GOLD),
                Notify.text("tribe.tribes.goal_subtitle")));
        String start = HutKind.startingRole(tribe.copy().diet());
        List<Component> lines = new ArrayList<>();
        lines.add(Notify.text(Notify.Tone.HINT, "tribe.tribes.first_keep_food_in"));
        if (tribe.population() > 0) lines.add(Notify.text(Notify.Tone.NOTE, "tribe.tribes.creatures_joined_tribe", tribe.population()));
        lines.add(Notify.text(Notify.Tone.NOTE, "tribe.tribes.kin_choose_their_own"));
        lines.add(Notify.text(Notify.Tone.NOTE, "tribe.tribes.kind_starts_with_work", startingToolName(start), start));
        if (ChiefPowers.view(p).held()) lines.add(Notify.text(Notify.Tone.HINT, "tribe.chief_powers.you_have_two"));
        lines.add(Notify.text(Notify.Tone.HINT, "weapon.chief_can_shape"));
        for (int n = 0; n < lines.size(); n++) {
            Component line = lines.get(n);
            toChief(p, FIRST_LINE_DELAY + n * LINE_GAP, chief -> Notify.news(chief, line));
        }
        dev.primordia.neoforge.civ.TeamTowns.joined(p.server, p.getUUID()); // it knows its teammates' tribes from the start
        return Optional.of(tribe);
    }

    /** A new chief's own instrument, by diet, unless it already carries one of that kind: the way of music is open from the start. */
    static void firstInstrument(ServerPlayer p, Diet diet) {
        var kind = dev.primordia.core.tribe.MusicRules.first(diet);
        if (RivalMusic.owned(p).contains(kind)) return;
        var item = new net.minecraft.world.item.ItemStack(switch (kind) {
            case DRUM -> dev.primordia.neoforge.goods.Goods.HIDE_DRUM.get();
            case FLUTE -> dev.primordia.neoforge.goods.Goods.REED_FLUTE.get();
            case HORN -> dev.primordia.neoforge.goods.Goods.TUSK_HORN.get();
        });
        Component name = item.getHoverName();
        p.getInventory().placeItemBackInInventory(item);
        Notify.news(p, Notify.Tone.NOTE, "tribe.tribes.first_instrument", name);
    }

    /** Why the player can't found at this Totem now, if they can't (the Found a tribe screen shows it too). */
    public static Optional<Founding.Refusal> foundingRefusal(ServerPlayer p, TotemBlockEntity totem) {
        if (!(totem.getLevel() instanceof ServerLevel level)) return Optional.of(Founding.Refusal.GATE);
        BlockPos pos = totem.getBlockPos();
        return Founding.foundRefusal(site(p, level, pos), level.dimension().location().toString(), pos.getX(), pos.getZ(),
                Evolution.get(p).dna());
    }

    /**
     * The residents of the Nest the Totem stands on join first, as companions (Nest levels design, step 4). Then pack members within {@link TribeRules#COMPANION_RANGE} of
     * the Totem, then creatures from the chief's storage, leaving room for the free kin
     * ({@link TribeRules#companionsAtFounding}). The rest stay as they are.
     */
    static Tribe joinCompanions(ServerPlayer p, ServerLevel level, BlockPos pos, Tribe tribe, Optional<NestBlockEntity> nest) {
        int room = TribeRules.companionsAtFounding(tribe.cap(maxMembers()));
        Owner owner = Owner.settlement(tribe.id());
        if (level.getBlockEntity(pos.below()) instanceof NestBlockEntity camp && camp.isOwner(p)) {
            for (UUID id : List.copyOf(camp.residents().keySet())) {
                if (room <= 0) break;
                if (!(level.getEntity(id) instanceof CreatureEntity c) || !c.isAlive() || c.groupOwner().isPresent() || !SeaCamp.lives(level, tribe, c)) continue;
                String was = camp.residents().get(id).working();
                c.setOrder(dev.primordia.core.companion.Order.FOLLOW); // leaves the Nest's list: it lives at the camp as a member now
                camp.removeResident(id);
                Ownership.assign(c, owner);
                tribe = TribeRoles.arrive(p.server, tribe.join(c.getUUID(), TribeMember.Kind.COMPANION, maxMembers()), c, was);
                room--;
            }
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(TribeRules.COMPANION_RANGE),
                c -> c.isAlive() && c.groupOwner().isEmpty() && c.isTame() && p.getUUID().equals(c.getOwnerUUID()))) {
            if (room <= 0) break;
            if (!SeaCamp.lives(level, tribe, c)) continue;
            Ownership.assign(c, owner);
            tribe = TribeRoles.arrive(p.server, tribe.join(c.getUUID(), TribeMember.Kind.COMPANION, maxMembers()), c, "");
            room--;
        }
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        while (room > 0 && !SeaCamp.at(level, tribe) && nest.isPresent() && storage.newest(p.getUUID()) != null) {
            CreatureEntity c = dev.primordia.neoforge.nest.CreatureStorage.release(p, storage.newest(p.getUUID()), level, nest.get().getBlockPos());
            if (c == null) break;
            Ownership.assign(c, owner);
            tribe = TribeRoles.arrive(p.server, tribe.join(c.getUUID(), TribeMember.Kind.COMPANION, maxMembers()), c, "");
            room--;
        }
        return tribe;
    }

    /**
     * A companion member leaves the tribe (moved to storage, the pack or an outpost from the camp's Creatures tab):
     * it is the chief's own again. Kin can't leave. Returns false if it isn't a companion of a tribe {@code p} leads.
     */
    public static boolean release(ServerPlayer p, CreatureEntity c) {
        Optional<Tribe> t = ledBy(p);
        if (t.isEmpty()) return false;
        Optional<TribeMember> m = t.get().find(c.getUUID());
        if (m.isEmpty() || m.get().kind() != TribeMember.Kind.COMPANION) return false;
        TribeSavedData.get(p.server).put(t.get().leave(c.getUUID()));
        Ownership.assign(c, Owner.player(p.getUUID()));
        c.setReefHome(false);
        c.tame(p);
        return true;
    }

    /** The tribe whose Totem stands on the Nest at {@code nest}, loaded or not. */
    public static Optional<Tribe> campAt(MinecraftServer server, net.minecraft.core.GlobalPos nest) {
        String dim = nest.dimension().location().toString();
        for (Tribe t : TribeSavedData.get(server).all())
            if (t.totem().dim().equals(dim) && totemPos(t).equals(nest.pos().above())) return Optional.of(t);
        return Optional.empty();
    }

    /** How often companions by the Totem are checked for room to join, in ticks. */
    static final int LATE_JOIN_CHECK = 100;

    /**
     * The chief's companion joins their tribe as a companion member, if they lead one with room. Returns whether it
     * joined. Used for creatures called out of the chief's Nest and for companions brought to the Totem after founding
     * (tribe playtest, Dec 2026: only the founding companions were ever on the members list).
     */
    public static boolean adopt(ServerPlayer chief, CreatureEntity c) {
        if (!c.isAlive() || c.groupOwner().isPresent() || !c.isTame() || !chief.getUUID().equals(c.getOwnerUUID())) return false;
        TribeSavedData data = TribeSavedData.get(chief.server);
        Optional<Tribe> t = data.ledBy(chief.getUUID());
        if (t.isEmpty()) return false;
        ServerLevel camp = levelOf(chief.server, t.get());
        if (camp != null && camp.isLoaded(totemPos(t.get())) && !SeaCamp.lives(camp, t.get(), c)) return false; // it would drown there
        Tribe after = t.get().join(c.getUUID(), TribeMember.Kind.COMPANION, maxMembers(chief.server, t.get().id()));
        if (after == t.get()) return false;
        Ownership.assign(c, Owner.settlement(t.get().id()));
        data.put(TribeRoles.arrive(chief.server, after, c, ""));
        return true;
    }

    /** Whether the chief's tribe has room for one more member. */
    public static boolean hasRoom(ServerPlayer chief) {
        return ledBy(chief).map(t -> t.population() < t.cap(maxMembers(chief.server, t.id()))).orElse(false);
    }

    /**
     * In the Tribe stage, the chief's following companions near the Totem join as companions while the tribe has room,
     * as the pack did at founding ("the rest can join when Dens add room", {@link TribeRules#companionsAtFounding}).
     */
    public static void lateCompanions(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief == null || !Stage.TRIBE.equals(Stages.current(chief))) continue;
            ServerLevel level = levelOf(server, t);
            if (level == null || chief.serverLevel() != level || !level.isLoaded(totemPos(t)) || !totemStands(level, t)) continue;
            for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(totemPos(t)).inflate(TribeRules.COMPANION_RANGE),
                    c -> c.isAlive() && !c.isDowned() && c.isTame() && c.groupOwner().isEmpty() && c.order().inPack()
                            && t.chief().equals(c.getOwnerUUID()) && !c.isVehicle())) {
                if (!SeaCamp.lives(level, t, c)) continue;
                if (!adopt(chief, c)) break;
                Notify.bar(chief, Notify.Tone.NOTE, "tribe.tribes.companion_joins", c.getName().getString());
            }
        }
    }

    // ---- population milestones --------------------------------------------------------------------------------

    /**
     * Pays the online chief for member milestones their tribe has reached (8 and 14; spec, "DNA in the tribe stage"),
     * once per chief. Reaching 14 also checks the town goal, since it may be the last piece after the rivals.
     */
    static void milestones(MinecraftServer server) {
        TribeSavedData data = TribeSavedData.get(server);
        for (Tribe t : data.all()) {
            var due = TribeRules.milestonesDue(data.milestonePaid(t.chief()), t.peak());
            boolean town = false;
            if (!due.isEmpty()) {
                ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
                if (chief == null) continue; // paid when they are back
                for (TribeRules.Milestone m : due) {
                    data.payMilestone(t.chief(), m.members());
                    dev.primordia.neoforge.progress.Progression.giveDna(chief, m.dna(), "your tribe reached " + m.members() + " members");
                    town |= m.members() >= TribeRules.TOWN_MEMBERS;
                }
            }
            if (town || t.reachedTownSize()) announceTown(server, t);
        }
    }

    /** Player data key: tribes whose chief has been told they are ready to found a town. */
    static final String TOWN_TOLD = "primordia_town_told";

    /** Tells the chief, once per tribe, that the town goal is met, and awards the tribe's card. */
    static void announceTown(MinecraftServer server, Tribe t) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return;
        var told = chief.getPersistentData().getCompound(TOWN_TOLD);
        if (told.getBoolean(t.id().toString())) return;
        var board = Rivals.board(server, t.id());
        if (!board.readyForTown()) {
            // Reached 14 first: say what is left, once.
            if (!told.getBoolean(t.id() + "/size")) {
                told.putBoolean(t.id() + "/size", true);
                chief.getPersistentData().put(TOWN_TOLD, told);
                Notify.event(chief, "tribe", "tribe.tribes.tribe_has_reached_members", TribeRules.TOWN_MEMBERS, (board.needed() - board.won()), (board.needed() - board.won() == 1 ? "" : "s"));
            }
            return;
        }
        told.putBoolean(t.id().toString(), true);
        chief.getPersistentData().put(TOWN_TOLD, told);
        TribeCards.check(server, t);
        dev.primordia.neoforge.civ.Towns.unlockRecipe(chief); // a chief past the Tribe stage gets no "stage complete"
        // The gate is met: the tribe stage is complete, so StageFlow marks Civilization as ready to enter
        // (Stages.readyToEnter), the same way finishing the creature stage readies the Totem.
        boolean completed = false;
        if (dev.primordia.core.stage.Stage.TRIBE.equals(dev.primordia.neoforge.stage.Stages.current(chief)))
            completed = dev.primordia.neoforge.stage.Stages.completeCurrent(chief).finished();
        if (!completed)
            dev.primordia.neoforge.util.Notify.event(chief, "tribe", Notify.text("tribe.tribes.ready_found_town").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        dev.primordia.neoforge.util.Notify.news(chief, Notify.text("tribe.tribes.town_brings").withStyle(ChatFormatting.GOLD));
    }

    /** Whether this chief's tribe has met the town gate: every rival won and 14 members reached at least once. */
    public static boolean readyForTown(MinecraftServer server, UUID chief) {
        return TribeSavedData.get(server).ledBy(chief).map(t -> Rivals.board(server, t.id()).readyForTown()).orElse(false);
    }

    // ---- kin --------------------------------------------------------------------------------------------------

    /**
     * Brings the tribe's copy of its chief up to the chief's current body, diet and abilities, so kin hatched after
     * the chief evolves look like the chief does now. Called when the chief saves a body at a Nest, and before any
     * hatch while the chief is online (which also mends tribes founded before this refresh existed). The style stays.
     */
    public static void refreshCopy(ServerPlayer chief) {
        Genome body = Forms.genome(chief).orElse(null);
        if (body == null) return;
        TribeSavedData data = TribeSavedData.get(chief.server);
        data.ledBy(chief.getUUID()).ifPresent(t -> {
            if (body.equals(t.copy().body())) return;
            data.put(t.withCopy(t.copy().withBody(body, Diet.of(body, PartDataLoader.INSTANCE), Forms.abilities(chief))));
        });
    }

    /** {@link #refreshCopy} for a tribe whose chief is online, and the tribe as it is afterwards. */
    static Tribe refreshed(MinecraftServer server, Tribe t) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief == null) return t;
        refreshCopy(chief);
        return TribeSavedData.get(server).get(t.id()).orElse(t);
    }

    /** The body a tribe's own kin hatch with, as its chief looks now; empty until the chief has one. */
    public static Optional<Genome> body(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe).map(t -> refreshed(server, t).copy().body());
    }

    static void hatchDue(MinecraftServer server) {
        TribeSavedData data = TribeSavedData.get(server);
        for (Tribe due : data.all()) {
            ServerLevel level = levelOf(server, due);
            if (level == null || !level.isLoaded(totemPos(due)) || !totemStands(level, due)) continue;
            if (!due.freeHatchDue(level.getGameTime(), maxMembers(server, due.id()))) continue;
            Tribe t = refreshed(server, due);
            if (!t.freeHatchDue(level.getGameTime(), maxMembers(server, t.id())) || t.copy().body() == null) continue;
            CreatureEntity kin = spawnKin(level, t);
            if (kin == null) continue;
            kin.hatchYoung(TribeRules.FREE_KIN_GROWTH_TICKS); // the first kin hatch small, grow up in a minute and get to work
            data.put(t.hatchFree(kin.getUUID(), level.getGameTime(), maxMembers(server, t.id())));
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null) Notify.news(chief, Notify.Tone.NOTE, "tribe.tribes.kin_hatched_at_totem");
        }
    }

    /**
     * A migrant from a Kindred city (win-routes 3.7) joins as kin at the Totem's foot, if the Totem is loaded and the
     * tribe has room. Returns whether one joined.
     */
    public static boolean migrant(MinecraftServer server, UUID tribeId) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(tribeId).map(x -> refreshed(server, x));
        if (t.isEmpty() || t.get().copy().body() == null) return false;
        ServerLevel level = levelOf(server, t.get());
        if (level == null || !level.isLoaded(totemPos(t.get())) || !totemStands(level, t.get())) return false;
        if (t.get().population() >= t.get().cap(maxMembers(server, tribeId))) return false;
        CreatureEntity kin = spawnKin(level, t.get());
        if (kin == null) return false;
        kin.setAge(0); // a migrant arrives grown
        Tribe after = t.get().join(kin.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, maxMembers(server, tribeId));
        if (after == t.get()) { kin.discard(); return false; }
        data.put(after);
        return true;
    }

    /** A newcomer moves into a town's House ({@code Arrivals}): grown, at {@code door}, living in the House on plot {@code home}. Returns who came, or empty when there was no room for them. */
    public static Optional<UUID> moveIn(MinecraftServer server, UUID tribeId, String home, BlockPos door) {
        return moveIn(server, tribeId, home, door, Optional.empty());
    }

    /** The same with a {@code body} of its own kind, for one of another city's people. */
    public static Optional<UUID> moveIn(MinecraftServer server, UUID tribeId, String home, BlockPos door, Optional<dev.primordia.core.genome.Genome> body) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(tribeId).map(x -> refreshed(server, x));
        if (t.isEmpty() || t.get().copy().body() == null || t.get().population() >= t.get().cap(maxMembers(server, tribeId))) return Optional.empty();
        ServerLevel level = levelOf(server, t.get());
        if (level == null || !level.isLoaded(door)) return Optional.empty();
        CreatureEntity c = spawnKin(level, t.get(), door, 4);
        if (c == null) return Optional.empty();
        body.ifPresent(c::setGenome);
        c.setAge(0);
        data.put(t.get().moveIn(c.getUUID(), home, maxMembers(server, tribeId)));
        return Optional.of(c.getUUID());
    }

    /** Whether this tribe's carved Totem still stands where the tribe thinks it does. */
    static boolean totemStands(ServerLevel level, Tribe t) {
        return level.getBlockEntity(totemPos(t)) instanceof TotemBlockEntity be && be.tribe().filter(t.id()::equals).isPresent();
    }

    /** A kin hatches at the Totem's foot with the tribe's copy of the chief's body, and belongs to the tribe. */
    static CreatureEntity spawnKin(ServerLevel level, Tribe t) {
        CreatureEntity c = spawnKin(level, t, totemPos(t), 0);
        if (c != null) level.playSound(null, totemPos(t), PrimordiaSounds.EGG_HATCH.get(), SoundSource.NEUTRAL, 1.0f, 1.0f);
        return c;
    }

    /** The same beside another spot, on ground up to {@code upDown} blocks over or under it. */
    private static CreatureEntity spawnKin(ServerLevel level, Tribe t, BlockPos at, int upDown) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.setGenome(t.copy().body());
        // Kin hatch as hatchlings and grow up over a day, as eggs from breeding do (0.16.0 playtest: they came out
        // fully grown). Feeding speeds it up; hatchlings don't take a role until grown (TribeRoles.recheck).
        c.hatchYoung(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        // The first free spot around the Totem's foot, so a kin never hatches inside a block.
        boolean placed = false, sea = SeaCamp.at(level, t);
        for (int tries = 0; tries < 16 && !placed; tries++) {
            int r = 1 + tries / 8;
            c.moveTo(at.getX() + 0.5 + level.random.nextInt(2 * r + 1) - r, at.getY(), at.getZ() + 0.5 + level.random.nextInt(2 * r + 1) - r,
                    level.random.nextFloat() * 360, 0);
            for (int d = 1; d <= 2 * upDown && !CampGround.standable(level, c.blockPosition(), sea); d++)
                c.setPos(c.getX(), at.getY() + (d % 2 == 0 ? -d / 2 : (d + 1) / 2), c.getZ());
            placed = level.noCollision(c) && (sea || !level.getBlockState(c.blockPosition()).liquid()) && (upDown == 0 || CampGround.standable(level, c.blockPosition(), sea));
        }
        if (!placed) return null;
        if (sea && !c.elements().canLiveAt(dev.primordia.core.dwell.Dwelling.WATER)) c.setDwelling(dev.primordia.core.dwell.Dwelling.WATER); // whatever its chief looks like by now, it is born there
        c.setReefHome(sea);
        level.addFreshEntity(c);
        Ownership.assign(c, Owner.settlement(t.id()));
        TribeUpgradeData.applyKin(c, TribeUpgradeData.of(level.getServer(), t.id())); // kin training (0.17)
        KinStories.tell(level.getServer(), c.getUUID(), dev.primordia.core.tribe.KinStory.Kind.HATCHED, "");
        c.celebrate();
        return c;
    }

    /** Runs {@code f} on every member loaded in {@code level}, for animations. */
    static void members(ServerLevel level, Tribe t, java.util.function.Consumer<CreatureEntity> f) {
        for (TribeMember m : t.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c) f.accept(c);
    }

    // ---- dusk -------------------------------------------------------------------------------------------------

    /** Every tribe eats at dusk. A kin that leaves from hunger turns wild where it stands. */
    static void dusk(MinecraftServer server) {
        TribeSavedData data = TribeSavedData.get(server);
        for (Tribe t : data.all()) {
            // No member is lost while the tribe is away: it eats only while its chief is on and its Totem is loaded.
            ServerLevel here = levelOf(server, t);
            if (server.getPlayerList().getPlayer(t.chief()) == null || here == null || !here.isLoaded(totemPos(t))) continue;
            TribeCards.check(server, t);
            Tribe.Dusk d = SmokeRack.beforeMeal(server, t).dusk(dev.primordia.neoforge.civ.Townsfolk.fed(server, t), dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent(), CrewOrders.away(t)); // the Smoke Rack tops up a short meal (brief T extra)
            data.put(d.tribe());
            if (d.eaten() > 0 && !d.tribe().starving()) dev.primordia.neoforge.skill.PartySkills.teach(server, t.chief(), dev.primordia.core.skill.Skill.PROVIDING, dev.primordia.core.skill.SkillRules.fed(t.members().size()));
            if (d.eaten() > 0 && !d.tribe().starving()) members(here, d.tribe(), CreatureEntity::playEat); // the dusk meal
            Firepit.dusk(server, here, d.tribe()); // the night's logs, or the fire goes out (brief T4)
            boolean hungry = d.tribe().starving();
            members(here, d.tribe(), c -> {
                if (hungry) c.setStatus(dev.primordia.core.companion.StatusBoard.Reason.HUNGRY);
                else c.clearStatus(dev.primordia.core.companion.StatusBoard.Reason.HUNGRY);
            });
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (d.left().isPresent()) {
                ServerLevel level = levelOf(server, t);
                if (level != null && level.getEntity(d.left().get()) instanceof CreatureEntity c) turnWild(c);
                if (chief != null) Notify.alert(chief, "tribe.tribes.hungry_for_too_long", t.name());
            } else if (chief != null && d.tribe().starving()) {
                Notify.news(chief, Notify.Tone.HINT, "tribe.tribes.went_hungry_tonight_bring", t.name());
            }
        }
    }

    // ---- disbanding --------------------------------------------------------------------------------------------

    /**
     * Ends a tribe, like abandoning a fort in Dwarf Fortress: its kin go wild and its companions back to the chief's pack, its land is released and its rivals
     * forgotten, but the Totem stays where it stood, uncarved, with whatever its stores held. Its old chief may found
     * again there or elsewhere, paying the founding DNA again. Their stage and their cards stay.
     */
    public static void disband(MinecraftServer server, Tribe t) {
        TribeSavedData.get(server).remove(t.id());
        ServerLevel level = levelOf(server, t);
        if (level != null) {
            FoodPile.clear(level, t); // the Larder's pile goes with the tribe (brief T4)
            for (TribeMember m : t.members()) {
                if (!(level.getEntity(m.id()) instanceof CreatureEntity c)) continue;
                if (m.kin()) turnWild(c);
                else c.setGroupOwner(null); // a companion goes back to the chief's pack
            }
            BlockPos pos = totemPos(t); // members not loaded turn wild when they load (checkMembership)
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof TotemBlockEntity totem
                    && totem.tribe().filter(t.id()::equals).isPresent()) {
                CampLand.clear(level, totem);
                totem.setTribe(null);
                TotemBlock.carve(level, pos, false);
            }
        }
        Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, t.id()));
        // The Settlement record stays: it is how members still out in unloaded chunks are known as orphans.
        dev.primordia.neoforge.civ.Crews.forget(server, t.id());
        dev.primordia.neoforge.civ.war.Garrisons.forget(server, t.id());
        dev.primordia.neoforge.civ.Townsfolk.forget(server, t.id());
        Rivals.forget(server, t.id()); // their camps stay standing as ruins
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null) Notify.event(chief, "tribe", "tribe.tribes.has_disbanded_totem_stands", t.name(), TribeRules.FOUNDING_DNA);
    }

    // ---- food -------------------------------------------------------------------------------------------------

    /** Food points one item is worth to a tribe ({@link TribeRules#foodValue}); 0 if it isn't food. */
    public static int foodValue(net.minecraft.world.item.ItemStack stack) {
        net.minecraft.world.food.FoodProperties food = stack.getFoodProperties(null);
        if (stack.isEmpty() || food == null) return 0;
        boolean harmful = food.effects().stream().anyMatch(e -> e.effect().getEffect().value().getCategory()
                == net.minecraft.world.effect.MobEffectCategory.HARMFUL);
        return TribeRules.foodValue(food.nutrition(), food.saturation(), harmful);
    }

    /** Food points the tribe's store still has room for. */
    public static int foodRoom(MinecraftServer server, UUID tribeId) {
        return TribeSavedData.get(server).get(tribeId).map(t -> foodCap(server, t) - t.food()).orElse(0);
    }

    /**
     * Food put on or into the Totem by a player or a hopper: stored as {@link #storeFood}, but no more than today's
     * intake room ({@link TribeRules#dailyIntakeCap}). Returns what was stored.
     */
    public static int feedTotem(MinecraftServer server, UUID tribeId, int points) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(tribeId);
        if (t.isEmpty()) return 0;
        long today = WorldClock.day(server);
        if (data.intakeRoom(t.get(), today) < points) return 0;
        int stored = storeFood(server, tribeId, points);
        data.noteIntake(tribeId, today, stored);
        return stored;
    }

    /** Hand and hopper food the Totem can still take today. */
    public static int intakeRoom(MinecraftServer server, UUID tribeId) {
        TribeSavedData data = TribeSavedData.get(server);
        return data.get(tribeId).map(t -> data.intakeRoom(t, WorldClock.day(server))).orElse(0);
    }

    /**
     * A meal from the tribe's store for a player who lives in it: cooked meat for a meat-eater, bread otherwise. It costs
     * exactly what the same item would add if it were put back, so food goes both ways without being made or lost.
     * Returns the item, or empty if the store can't pay for it.
     */
    /**
     * Takes one meal out of the Totem for {@code p}: food still waiting in the Stores comes out first, as it is, then
     * a meal bought from the tribe's food (Take a meal on the Tribe tab, or sneak and right-click with empty hands).
     */
    public static void takeOut(ServerPlayer p, TotemBlockEntity t) {
        if (t.tribe().isEmpty() || !TotemBlock.mayLive(p, t)) return;
        // A newcomer's guest time: they may add to a teammate's stores, not take from them.
        if (dev.primordia.neoforge.team.Teams.isGuest(p.server, p.getUUID()) && ledBy(p).filter(own -> own.id().equals(t.tribe().get())).isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "team.teams.guest_no");
            return;
        }
        for (int i = 0; i < TotemBlockEntity.SIZE; i++) {
            net.minecraft.world.item.ItemStack s = t.getItem(i);
            if (s.isEmpty() || s.get(net.minecraft.core.component.DataComponents.FOOD) == null) continue;
            net.minecraft.world.item.ItemStack one = s.split(1);
            t.setChanged();
            p.displayClientMessage(Notify.text("tribe.totem_block.took_from_stores", one.getHoverName()), true);
            if (!p.getInventory().add(one)) p.drop(one, false);
            return;
        }
        net.minecraft.world.item.ItemStack meal = takeMeal(p, t.tribe().get());
        if (meal.isEmpty()) {
            int food = TribeSavedData.get(p.server).get(t.tribe().get()).map(Tribe::food).orElse(0);
            p.displayClientMessage(Notify.text("tribe.totem_block.no_meal_to_take", food), true);
            return;
        }
        p.displayClientMessage(Notify.text("tribe.totem_block.took_meal", meal.getHoverName(), foodValue(meal)), true);
        if (!p.getInventory().add(meal)) p.drop(meal, false);
    }

    public static net.minecraft.world.item.ItemStack takeMeal(net.minecraft.server.level.ServerPlayer p, UUID tribeId) {
        Diet d = Forms.diet(p);
        net.minecraft.world.item.ItemStack meal = new net.minecraft.world.item.ItemStack(d.eatsMeat() && !d.eatsPlants()
                ? net.minecraft.world.item.Items.COOKED_BEEF : net.minecraft.world.item.Items.BREAD);
        int cost = foodValue(meal);
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribeId);
        if (t.isEmpty() || t.get().food() < cost) return net.minecraft.world.item.ItemStack.EMPTY;
        takeFood(p.server, tribeId, cost);
        return meal;
    }

    /** Removes up to {@code points} food from a tribe (rival raiders) and returns how much was taken. */
    public static int takeFood(MinecraftServer server, UUID tribeId, int points) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(tribeId);
        if (t.isEmpty()) return 0;
        Tribe after = t.get().takeFood(points);
        int taken = t.get().food() - after.food();
        if (taken > 0) data.put(after);
        return taken;
    }

    /** Stores food points at a founded Totem; returns how many fit. */
    public static int storeFood(MinecraftServer server, UUID tribeId, int points) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(tribeId);
        if (t.isEmpty()) return 0;
        Tribe.Stored s = t.get().storeFood(points, foodCap(server, t.get()));
        if (s.accepted() > 0) data.put(s.tribe());
        return s.accepted();
    }

    // ---- the screens ------------------------------------------------------------------------------------------

    /** The plural name of a role's starting tool, for the founding line. */
    static String startingToolName(String role) {
        return switch (role) {
            case dev.primordia.core.sim.Roles.HUNTER -> "spears";
            case dev.primordia.core.sim.Roles.BUILDER -> "mallets";
            default -> "baskets";
        };
    }

    /** How close a player must stand to use a Totem screen action. */
    static final double USE_RANGE = 8;

    /** Opens the Found a tribe screen (uncarved Totem) or the Totem screen (founded) for the player. */
    public static void openScreen(ServerPlayer p, TotemBlockEntity totem) {
        ServerLevel level = (ServerLevel) totem.getLevel();
        if (level == null) return;
        EvolutionData evo = Evolution.get(p);
        StageGoals.Style style = StageGoals.Style.parse(evo.goals().style());
        Optional<Tribe> tribe = totem.tribe().flatMap(id -> TribeSavedData.get(p.server).get(id));
        tribe.ifPresent(t -> TribeCards.check(p.server, t));
        tribe.ifPresent(t -> TribeMove.look(p, t));
        dev.primordia.neoforge.network.OpenTotemPayload msg;
        if (tribe.isEmpty()) {
            String body = Forms.get(p).genome().map(Genome::name).orElse("Your");
            Optional<NestBlockEntity> nest = usableNestNear(p, level, totem.getBlockPos(), TribeRules.NEST_RANGE).filter(n -> n.isOwner(p));
            int room = TribeRules.companionsAtFounding(TribeRules.populationCap(0, maxMembers()));
            List<Integer> pack = joining(p, level, totem.getBlockPos());
            int joining = Math.min(room, pack.size() + (nest.isPresent() ? dev.primordia.neoforge.nest.CreatureStorage.get(p.server).size(p.getUUID()) : 0));
            String refusal = foundingRefusal(p, totem).map(r -> refusal(r, dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(p.server)).getString()).orElse("");
            msg = new dev.primordia.neoforge.network.OpenTotemPayload(totem.getBlockPos(), false, body + " Tribe", refusal,
                    (style == StageGoals.Style.NONE ? StageGoals.Style.ADAPTIVE : style).displayName,
                    (style == StageGoals.Style.NONE ? StageGoals.Style.ADAPTIVE : style).ability, evo.dna(), TribeRules.FOUNDING_DNA,
                    joining, Math.min(TribeRules.BASE_FOOD_CAP, nest.map(NestBlockEntity::food).orElse(0)),
                    0, TribeRules.populationCap(0, maxMembers()), 0, TribeRules.BASE_FOOD_CAP, false, TribeRules.FREE_KIN, 0,
                    true, 0, 0, List.of(), cardView(p), 0, 0, dev.primordia.neoforge.network.TribeHudPayload.Powers.NONE);
        } else {
            Tribe t = tribe.get();
            boolean chief = t.chief().equals(p.getUUID());
            boolean hearthbound = t.copy().effectiveStyle() == StageGoals.Style.KINDRED;
            String refusal = !chief ? "Only the chief can hatch kin."
                    : t.paidHatchRefusal(evo.dna(), maxMembers(p.server, t.id()), hearthbound).map(Tribes::hatchRefusal).orElse("");
            List<dev.primordia.neoforge.network.OpenTotemPayload.Member> members = new ArrayList<>();
            for (TribeMember m : t.members()) {
                var e = level.getEntity(m.id());
                String name = e != null ? e.getName().getString() : (m.kin() ? "Kin" : "Companion") + " (away)";
                float hp = e instanceof CreatureEntity c ? c.getHealth() : 0, max = e instanceof CreatureEntity c ? c.getMaxHealth() : 0;
                members.add(new dev.primordia.neoforge.network.OpenTotemPayload.Member(name, m.kin(), hp, max));
            }
            StageGoals.Style s = t.copy().effectiveStyle();
            msg = new dev.primordia.neoforge.network.OpenTotemPayload(totem.getBlockPos(), true, t.name(), refusal, s.displayName, s.ability,
                    evo.dna(), TribeRules.FOUNDING_DNA, 0, 0, t.population(), t.cap(maxMembers(p.server, t.id())), t.food(), foodCap(p.server, t), t.starving(),
                    TribeRules.FREE_KIN - t.freeHatched(), t.foundedDay(), chief, TribeRules.hatchFood(hearthbound), TribeRules.HATCH_DNA, members,
                    chief ? cardView(p) : dev.primordia.neoforge.network.OpenTotemPayload.Card.NONE, TribeTools.showTenths(p.server, t), dev.primordia.core.civ.war.RosterRules.eats(dev.primordia.neoforge.civ.war.Garrisons.of(p.server, t.id()).roster().size()), chief ? ChiefPowers.view(p) : dev.primordia.neoforge.network.TribeHudPayload.Powers.NONE);
        }
        if (p.connection.hasChannel(msg)) { // test players have no client
            if (tribe.isEmpty()) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new dev.primordia.neoforge.network.CampScenePayload(totem.getBlockPos(), List.of(), List.of(), joining(p, level, totem.getBlockPos())));
            if (tribe.isPresent()) {
                boolean town = dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(tribe.get().id()).isPresent();
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, town ? dev.primordia.neoforge.civ.Crews.view(p.server, tribe.get())
                        : dev.primordia.neoforge.network.TownCrewsPayload.NONE);
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, scene(p, level, tribe.get()));
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, tabs(p, tribe.get()));
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, msg);
        }
    }

    /** The ids of the player's creatures near an uncarved Totem that would join a tribe founded there, as many as there is room for and in the order they would. */
    public static List<Integer> joining(ServerPlayer p, ServerLevel level, BlockPos pos) {
        List<Integer> out = new ArrayList<>();
        if (level.getBlockEntity(pos.below()) instanceof NestBlockEntity camp && camp.isOwner(p))
            for (UUID id : camp.residents().keySet())
                if (level.getEntity(id) instanceof CreatureEntity c && c.isAlive() && c.groupOwner().isEmpty()) out.add(c.getId());
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(TribeRules.COMPANION_RANGE),
                c -> c.isAlive() && c.groupOwner().isEmpty() && c.isTame() && p.getUUID().equals(c.getOwnerUUID()))) if (!out.contains(c.getId())) out.add(c.getId());
        return List.copyOf(out.subList(0, Math.min(out.size(), TribeRules.companionsAtFounding(TribeRules.populationCap(0, maxMembers())))));
    }

    /** The Huts tab's line on the Tribe extras: pinned fishing spots and the Smoke Rack's stock. */
    static String campLine(MinecraftServer server, Tribe t) {
        String fish = Fishers.line(server, t), smoke = SmokeRack.line(server, t);
        return fish.isEmpty() ? smoke : smoke.isEmpty() ? fish : fish + ". " + smoke;
    }

    /** What the Roles, Huts and Rivals tabs show for this player at this tribe. */
    public static dev.primordia.neoforge.network.TotemTabsPayload tabs(ServerPlayer p, Tribe t) {
        MinecraftServer server = p.server;
        var order = TribeRoles.order(server, t.id());
        List<dev.primordia.neoforge.network.TotemTabsPayload.Role> roles = new ArrayList<>();
        List<TribeRoles.RoleRow> rows = TribeRoles.rows(server, t.id());
        for (TribeRoles.RoleRow r : rows)
            roles.add(new dev.primordia.neoforge.network.TotemTabsPayload.Role(r.role(), r.unlocked(), r.hint(), r.target(), r.count(),
                    TribeUpgradeData.of(server, t.id()).rank(r.role()),
                    dev.primordia.core.tribe.TribeUpgrades.shownMasteryDna(TribeUpgradeData.of(server, t.id()), r.role(), TribeUpgradeData.hasTown(server, t.id())),
                    r.icon(), r.locked(), dev.primordia.neoforge.job.JobToday.of(server, t.id(), r.role()), r.weapon()));
        List<TribeRoles.Worker> ws = TribeRoles.workers(server, t, rows.stream().map(TribeRoles.RoleRow::role).toList());
        List<dev.primordia.neoforge.network.TotemTabsPayload.Worker> workers = new ArrayList<>();
        for (TribeRoles.Worker w : ws)
            workers.add(new dev.primordia.neoforge.network.TotemTabsPayload.Worker(w.id(), w.name(), w.job(), w.kin(), w.health(), w.maxHealth(),
                    w.task(), w.reason(), w.pinned(), w.best(), w.skills(), w.here(), w.weapon()));
        TribeRoles.Needs n = TribeRoles.needs(server, t, ws);
        List<dev.primordia.neoforge.network.TotemTabsPayload.Hut> huts = new ArrayList<>();
        for (TribeHuts.HutCard h : TribeHuts.cards(server, t.id(), p))
        {
            List<dev.primordia.neoforge.network.TotemTabsPayload.Style> styles = new ArrayList<>();
            for (TribeHuts.StyleCard st : h.styles()) {
                List<dev.primordia.neoforge.network.TotemTabsPayload.Mat> mats = new ArrayList<>();
                for (var e : st.need().entrySet())
                    mats.add(new dev.primordia.neoforge.network.TotemTabsPayload.Mat(e.getKey(), st.have().getOrDefault(e.getKey(), 0), e.getValue()));
                styles.add(new dev.primordia.neoforge.network.TotemTabsPayload.Style(st.name(), items(st.missing()), mats));
            }
            huts.add(new dev.primordia.neoforge.network.TotemTabsPayload.Hut(h.hut(), h.title(), h.effect(), h.built(), h.limit(), h.food(), h.helped(),
                    items(h.missing()), h.refusal().orElse(""), styles));
        }
        String building = TribeHuts.progress(server, t.id()).map(h -> h.hut().replace('_', ' ') + ": " + h.placed() + "/" + h.total()
                + " blocks, " + h.builders() + " building" + (h.waitingFor().isEmpty() ? "" : ", waiting for " + itemName(h.waitingFor()))).orElse("");
        var board = Rivals.board(server, t.id());
        List<dev.primordia.neoforge.network.TotemTabsPayload.Rival> rivals = new ArrayList<>();
        List<dev.primordia.core.tribe.RivalTribe> camps = Rivals.of(server, t.id()); // the board's order
        for (int i = 0; i < board.rivals().size(); i++) {
            var r = board.rivals().get(i);
            // Where its camp is, so the player can find it (0.16.0 playtest: "where do I find other tribes?").
            String where = i < camps.size() ? dev.primordia.neoforge.util.Where.describe(p, camps.get(i).camp().dim(),
                    camps.get(i).camp().x(), camps.get(i).camp().y(), camps.get(i).camp().z()) : "";
            rivals.add(new dev.primordia.neoforge.network.TotemTabsPayload.Rival(r.name(), r.colour(), r.mood().name().toLowerCase(java.util.Locale.ROOT),
                    r.route().map(x -> x.name().toLowerCase(java.util.Locale.ROOT)).orElse(""), r.progress(), r.target(), r.won(), r.members(),
                    r.trait(), r.hidden().orElse(""), where, i < camps.size() ? Alliances.cardNote(server, camps.get(i)) : "", r.meter(),
                    i < camps.size() ? Spoils.preview(server, camps.get(i)) : ""));
        }
        // Player tribes you've met (rival multiplayer design, tribe stage): their meter on the Rivals tab beside the AI rivals.
        for (TribeRivalry.Met m : TribeRivalry.metBy(server, t.id())) {
            var to = m.tribe().totem();
            rivals.add(new dev.primordia.neoforge.network.TotemTabsPayload.Rival(m.tribe().name(), 0xFFFFFF & m.tribe().id().hashCode(), "player",
                    "", 0, 0, false, m.tribe().members().size(), "a player's tribe", "",
                    dev.primordia.neoforge.util.Where.describe(p, to.dim(), to.x(), to.y(), to.z()), m.note(), m.meter(), "", String.join(",", m.acts())));
        }
        return new dev.primordia.neoforge.network.TotemTabsPayload(TribeRoles.mayCommand(p, t), order.id(), order.hint(),
                TribeRoles.idle(server, t.id()), roles, huts, building, rivals, board.won(), board.needed(),
                TribeUpgradeData.of(server, t.id()).kinTier(),
                dev.primordia.core.tribe.TribeUpgrades.shownKinDna(TribeUpgradeData.of(server, t.id()), TribeUpgradeData.hasTown(server, t.id())),
                TribeRoles.work(server, t).auto(), new dev.primordia.neoforge.network.TotemTabsPayload.Needs(n.foodDays(), n.materials(), n.safety(), n.pulling(), n.hands()),
                workers, dev.primordia.neoforge.civ.JobBoards.Data.get(server).of(t.id()).size(), dev.primordia.neoforge.civ.JobBoards.jobsFirst(p),
                campLine(server, t));
    }

    /** Where the camp's fire, its standing huts and its rivals' bodies and camps are, for the Totem's screen. Its rivals are in the order of {@link #tabs}. */
    public static dev.primordia.neoforge.network.CampScenePayload scene(ServerPlayer p, ServerLevel level, Tribe t) {
        List<dev.primordia.neoforge.network.CampScenePayload.Hut> huts = new ArrayList<>();
        var board = dev.primordia.neoforge.work.WorkData.get(p.server).board();
        String here = level.dimension().location().toString();
        for (var h : TribeHuts.here(p.server, t)) {
            var o = board.get(h.order());
            if (!h.done() || o.isEmpty() || !o.get().dimension().equals(here)) continue;
            var blocks = TribeHuts.hutBlocks(o.get());
            if (blocks.isEmpty()) continue;
            var box = net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(blocks).orElseThrow();
            huts.add(new dev.primordia.neoforge.network.CampScenePayload.Hut(h.kind().id(), new BlockPos(box.getCenter().getX(), box.maxY() + 1, box.getCenter().getZ())));
        }
        List<dev.primordia.neoforge.network.CampScenePayload.Rival> rivals = new ArrayList<>();
        for (dev.primordia.core.tribe.RivalTribe r : Rivals.of(p.server, t.id())) {
            long key = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).find(r.species())
                    .flatMap(s -> dev.primordia.neoforge.data.GenomeCodecs.GENOME.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s.body()).result())
                    .map(tag -> {
                        var body = (net.minecraft.nbt.CompoundTag) tag;
                        long k = dev.primordia.neoforge.species.GenomeSync.key(body);
                        dev.primordia.neoforge.species.GenomeSync.ensureSent(p, k, body);
                        return k;
                    }).orElse(0L);
            rivals.add(new dev.primordia.neoforge.network.CampScenePayload.Rival(key, r.camp().dim(), new BlockPos(r.camp().x(), r.camp().y(), r.camp().z())));
        }
        for (TribeRivalry.Met m : TribeRivalry.metBy(p.server, t.id())) {
            var to = m.tribe().totem();
            rivals.add(new dev.primordia.neoforge.network.CampScenePayload.Rival(0, to.dim(), new BlockPos(to.x(), to.y(), to.z())));
        }
        return new dev.primordia.neoforge.network.CampScenePayload(TribeLife.fire(level, t), huts, rivals, List.of());
    }

    /** "den#1#0#120#64#-8": the hut, its style and turn, and where it goes. Everything about the place is checked as for a Hut Stake. */
    public static boolean buildHut(ServerPlayer p, java.util.UUID tribe, String text) {
        String[] at = text.split("#");
        if (at.length != 6 || dev.primordia.core.tribe.HutKind.parse(at[0]).isEmpty()) return false;
        int[] n = new int[5];
        try {
            for (int i = 0; i < 5; i++) n[i] = Integer.parseInt(at[i + 1]);
        } catch (NumberFormatException e) {
            return false;
        }
        BlockPos origin = new BlockPos(n[2], n[3], n[4]);
        if (!origin.closerThan(p.blockPosition(), 48) || !p.serverLevel().isLoaded(origin)) return false;
        TribeHuts.Stake stake = new TribeHuts.Stake(at[0], tribe, dev.primordia.core.work.Blueprint.orientation(n[1]), n[0]);
        var t = TribeSavedData.get(p.server).get(tribe);
        if (t.isPresent()) stake = stake.in(SeaCamp.at(p.serverLevel(), t.get()));
        var bp = stake.blueprint();
        if (bp.isEmpty() || t.isEmpty() || TribeHuts.trouble(p.serverLevel(), bp.get(), origin, stake.turns(), c -> TribeHuts.inClaim(p.server, t.get(), p.serverLevel(), c)).isPresent()) return false;
        return TribeHuts.stake(p, stake, origin).isPresent();
    }

    /** "4 oak planks, 2 cobblestone" from item ids and counts. */
    /** "minecraft:oak_planks" → "oak planks". */
    static String itemName(String id) {
        return id.substring(id.indexOf(':') + 1).replace('_', ' ');
    }

    static String items(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        m.forEach((id, n) -> {
            if (n <= 0) return;
            if (b.length() > 0) b.append(", ");
            b.append(n).append(' ').append(id.substring(id.indexOf(':') + 1).replace('_', ' '));
        });
        return b.toString();
    }

    static dev.primordia.neoforge.network.OpenTotemPayload.Card cardView(ServerPlayer p) {
        dev.primordia.core.tribe.TribeCard.Held h = TribeCards.of(p.server, p.getUUID());
        return h.active().map(c -> new dev.primordia.neoforge.network.OpenTotemPayload.Card(c.displayName, c.ability, c.effect,
                h.mayUse(WorldClock.day(p.server)))).orElse(dev.primordia.neoforge.network.OpenTotemPayload.Card.NONE);
    }

    static String hatchRefusal(Tribe.HatchRefusal r) {
        return switch (r) {
            case FREE_PENDING -> "Your first kin are still hatching.";
            case FULL -> "The tribe is full. Build a Den for more room.";
            case NO_FOOD -> "Not enough food in the Totem.";
            case NO_DNA -> "Not enough DNA.";
        };
    }

    /** An action from a Totem screen, checked here: range, the Totem, and who may do it. */
    public static void action(ServerPlayer p, BlockPos pos, int action, String text) {
        // A town's Jobs screen opened from a job board (job system step 7) works from beside that board.
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > USE_RANGE * USE_RANGE
                && !dev.primordia.neoforge.civ.JobBoards.besideBoardFor(p, pos) && !dev.primordia.neoforge.civ.HallDoors.covers(p, pos)) return;
        if (!(p.level().getBlockEntity(pos) instanceof TotemBlockEntity totem)) return;
        String name = cleanName(text);
        switch (action) {
            case dev.primordia.neoforge.network.TotemActionPayload.FOUND -> {
                if (totem.tribe().isPresent() || totem.placer().filter(p.getUUID()::equals).isEmpty()) return;
                found(p, totem, name);
            }
            case dev.primordia.neoforge.network.TotemActionPayload.HATCH -> totem.tribe().ifPresent(id -> hatchPaid(p, id));
            case dev.primordia.neoforge.network.TotemActionPayload.NEST -> {
                if (p.level().getBlockEntity(pos.below()) instanceof NestBlockEntity camp && camp.mayUse(p)) dev.primordia.neoforge.entity.NestBlock.openScreen(p, camp);
                else dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "tribe.totem_block.no_nest_below");
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.CREATURES, dev.primordia.neoforge.network.TotemActionPayload.NESTS -> {
                if (!(p.level().getBlockEntity(pos.below()) instanceof NestBlockEntity camp) || !camp.mayUse(p))
                    dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "tribe.totem_block.no_nest_below");
                else if (action == dev.primordia.neoforge.network.TotemActionPayload.CREATURES) dev.primordia.neoforge.nest.CreatureMoves.open(p, camp);
                else dev.primordia.neoforge.nest.NestList.open(p, camp);
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.CONTEST -> {
                dev.primordia.neoforge.contest.Championships.enter(p);
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.MOVE_CAMP -> {
                TribeMove.pack(p, totem);
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.TAKE_MEAL -> {
                takeOut(p, totem);
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.STORES -> {
                if (totem.canOpen(p)) p.openMenu(totem);
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.RENAME -> totem.tribe().ifPresent(id -> {
                TribeSavedData data = TribeSavedData.get(p.server);
                data.get(id).filter(t -> t.chief().equals(p.getUUID()) && !name.isEmpty()).ifPresent(t -> {
                    data.put(t.withName(name));
                    OwnershipData od = OwnershipData.get(p.server);
                    od.settlement(id).ifPresent(st -> od.putSettlement(new Settlement(st.id(), name, st.species(), st.leader(),
                            st.dimension(), st.x(), st.y(), st.z())));
                    TribeView.sync(p);
                });
            });
            case dev.primordia.neoforge.network.TotemActionPayload.ABILITY -> totem.tribe()
                    .flatMap(id -> TribeSavedData.get(p.server).get(id))
                    .ifPresent(t -> TribeCards.use(p, t, (ServerLevel) p.level(), pos));
            case dev.primordia.neoforge.network.TotemActionPayload.ROLE -> totem.tribe().ifPresent(id -> {
                int colon = text.lastIndexOf(':'); // "role:n"
                if (colon <= 0) return;
                try { TribeRoles.setTarget(p, id, text.substring(0, colon), Integer.parseInt(text.substring(colon + 1))); }
                catch (NumberFormatException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.AUTO -> totem.tribe().ifPresent(id -> TribeRoles.setAuto(p, id, text.equals("on")));
            case dev.primordia.neoforge.network.TotemActionPayload.UNLOCK_JOB -> totem.tribe().ifPresent(id -> TribeRoles.unlockTarget(p, id, text));
            case dev.primordia.neoforge.network.TotemActionPayload.PIN -> totem.tribe().ifPresent(id -> {
                int bar = text.indexOf('|'); // "member-uuid|job"
                if (bar <= 0) return;
                try { TribeRoles.pin(p, id, UUID.fromString(text.substring(0, bar)), text.substring(bar + 1)); }
                catch (IllegalArgumentException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.WEAPON -> totem.tribe().flatMap(id -> TribeSavedData.get(p.server).get(id)).ifPresent(t -> {
                int bar = text.indexOf('|'); // "job|weapon"
                if (bar > 0) dev.primordia.core.tribe.Weapon.parse(text.substring(bar + 1)).ifPresent(w -> TribeTools.pick(p, t, text.substring(0, bar), w));
            });
            case dev.primordia.neoforge.network.TotemActionPayload.MOVE_JOB -> totem.tribe().ifPresent(id -> {
                int bar = text.indexOf('|'); // "job|-1"
                if (bar <= 0) return;
                try { TribeRoles.moveJob(p, id, text.substring(0, bar), Integer.parseInt(text.substring(bar + 1))); }
                catch (NumberFormatException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.SHARE -> totem.tribe().ifPresent(id -> {
                int colon = text.lastIndexOf(':'); // "job:blocks"
                if (colon <= 0) return;
                try { TribeRoles.setShare(p, id, text.substring(0, colon), Integer.parseInt(text.substring(colon + 1))); }
                catch (NumberFormatException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.LEAD -> totem.tribe().ifPresent(id -> {
                int bar = text.indexOf('|'); // "group|member-uuid", or "group|" for nobody
                if (bar <= 0) return;
                try { TribeRoles.setLeader(p, id, text.substring(0, bar), bar + 1 == text.length() ? null : UUID.fromString(text.substring(bar + 1))); }
                catch (IllegalArgumentException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.GOAL -> totem.tribe().ifPresent(id -> TribeRoles.setGoal(p, id, text));
            case dev.primordia.neoforge.network.TotemActionPayload.SPECIALTY -> totem.tribe().ifPresent(id -> TribeRoles.specialise(p, id, text));
            case dev.primordia.neoforge.network.TotemActionPayload.PUT_TO_WORK -> totem.tribe().ifPresent(id -> TribeRoles.putToWork(p, id));
            case dev.primordia.neoforge.network.TotemActionPayload.CALL -> {
                totem.tribe().ifPresent(id -> CrewOrders.call(p, id, text));
                return; // the page closed so the player can see them come
            }
            case dev.primordia.neoforge.network.TotemActionPayload.FIND -> {
                totem.tribe().ifPresent(id -> CrewOrders.find(p, id, text));
                return;
            }
            case dev.primordia.neoforge.network.TotemActionPayload.HOME -> totem.tribe().ifPresent(id -> {
                int bar = text.indexOf('|');
                if (bar <= 0) return;
                if (text.startsWith(CrewOrders.HOUSE)) {
                    CrewOrders.swap(p, id, text.substring(CrewOrders.HOUSE.length(), bar), text.substring(bar + 1));
                    return;
                }
                try { CrewOrders.home(p, id, UUID.fromString(text.substring(0, bar)), text.substring(bar + 1)); }
                catch (IllegalArgumentException ignored) {}
            });
            case dev.primordia.neoforge.network.TotemActionPayload.UPGRADE -> totem.tribe().flatMap(id -> TribeSavedData.get(p.server).get(id))
                    .filter(t -> t.chief().equals(p.getUUID()))
                    .ifPresent(t -> { if (text.equals("kin")) TribeUpgradeData.trainKin(p); else if (text.startsWith("mastery:")) TribeUpgradeData.master(p, text.substring(8)); });
            case dev.primordia.neoforge.network.TotemActionPayload.BUILD_HUT -> totem.tribe().ifPresent(id -> buildHut(p, id, text));
            case dev.primordia.neoforge.network.TotemActionPayload.CANCEL_HUT -> totem.tribe().ifPresent(id ->
                    TribeHuts.progress(p.server, id).ifPresent(h -> TribeHuts.cancel(p, id, h.order())));
            case dev.primordia.neoforge.network.TotemActionPayload.DISBAND -> {
                totem.tribe().flatMap(id -> TribeSavedData.get(p.server).get(id))
                        .filter(t -> t.chief().equals(p.getUUID())).ifPresent(t -> disband(p.server, t));
                p.closeContainer();
                return;
            }
            default -> { return; }
        }
        openScreen(p, totem);
    }

    /** A name a player typed: printable characters only, trimmed, at most the payload's length. */
    static String cleanName(String text) {
        if (text == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : text.toCharArray()) if (c >= 32 && c != 127 && c != '\u00a7') b.append(c);
        String s = b.toString().trim();
        return s.length() > dev.primordia.neoforge.network.TotemActionPayload.MAX_NAME
                ? s.substring(0, dev.primordia.neoforge.network.TotemActionPayload.MAX_NAME) : s;
    }

    /** A paid kin hatch by the chief: food from the Totem and DNA from the chief. */
    public static boolean hatchPaid(ServerPlayer p, UUID tribeId) {
        TribeSavedData data = TribeSavedData.get(p.server);
        Optional<Tribe> found = data.get(tribeId).filter(t -> t.chief().equals(p.getUUID()));
        if (found.isEmpty()) return false;
        Tribe t = refreshed(p.server, found.get());
        boolean hearthbound = t.copy().effectiveStyle() == StageGoals.Style.KINDRED;
        EvolutionData evo = Evolution.get(p);
        Optional<Tribe.HatchRefusal> r = t.paidHatchRefusal(evo.dna(), maxMembers(p.server, t.id()), hearthbound);
        ServerLevel level = levelOf(p.server, t);
        if (r.isPresent() || level == null || t.copy().body() == null) {
            r.ifPresent(x -> dev.primordia.neoforge.util.Notify.bar(p, Component.literal(hatchRefusal(x)).withStyle(ChatFormatting.RED)));
            return false;
        }
        Optional<EvolutionData> paid = evo.spend(TribeRules.HATCH_DNA);
        if (paid.isEmpty()) return false;
        CreatureEntity kin = spawnKin(level, t);
        if (kin == null) return false;
        if (dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(t.id()).isEmpty()) kin.hatchYoung(TribeRules.PAID_KIN_GROWTH_TICKS);
        Evolution.set(p, paid.get());
        data.put(t.hatchPaid(kin.getUUID(), maxMembers(p.server, t.id()), hearthbound));
        return true;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    public static BlockPos totemPos(Tribe t) {
        return new BlockPos(t.totem().x(), t.totem().y(), t.totem().z());
    }

    public static ServerLevel levelOf(MinecraftServer server, Tribe t) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(t.totem().dim())) return l;
        return null;
    }
}

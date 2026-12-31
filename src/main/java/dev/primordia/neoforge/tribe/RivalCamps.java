package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.RivalRaidRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeTactics;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A rival camp's members and chief as creatures, shown only while a player is near (like off-screen groups: the
 * record in {@link RivalSavedData} is the truth, entities are a view of it). Guards defend the camp from the rival's
 * own tribe when the rival is hostile or was struck; they never go after Spawnlings or creature-stage passers-by
 * ({@link RivalRules#mayTarget}). A guard's death is a guard defeated; the chief's death is the chief defeated.
 */
public final class RivalCamps {
    private RivalCamps() {}

    public static final int SHOW_RANGE = 48, HIDE_RANGE = 80, DISPLAY_CAP = 6, PERIOD = 20;
    public static final String TAG_RIVAL = "PrimordiaRival";
    static final String TAG_CHIEF = "PrimordiaRivalChief";
    static final ResourceLocationHolder CHIEF_HEALTH = new ResourceLocationHolder("rival_chief_health");
    static final ResourceLocationHolder CHIEF_ATTACK = new ResourceLocationHolder("rival_chief_attack");
    static final ResourceLocationHolder CHIEF_ARMOUR = new ResourceLocationHolder("rival_chief_armour");

    /** rival id → entity uuids shown now (chief first if shown). */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<UUID>>> shown = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: entities shown now
    /** Every rival entity we spawned, so stray saved copies are dropped when their chunk loads. */
    private static final dev.primordia.neoforge.util.ServerScoped<Set<UUID>> ours = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: entities spawned this session
    /** Players who struck a rival's member: the rival may fight back at them. rival → players */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Set<UUID>>> struckBy = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: who struck a rival lately

    /** rival → the game time its camp stops holding off after a gift of food. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> fedUntil = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a minute's peace

    /** The chief gave them food: a hostile camp lowers its guard for {@link RivalRules#FED_TRUCE_TICKS}, and forgives earlier blows. */
    static void fed(MinecraftServer server, RivalTribe r) {
        lowerGuard(server, r, "tribe.rivals.they_eat");
    }

    /** As {@link #fed}, for another reason; {@code line} tells the chief if the camp was hostile. */
    static void lowerGuard(MinecraftServer server, RivalTribe r, String line) {
        boolean was = holdsOff(server, r.id());
        fedUntil.get().put(r.id(), server.overworld().getGameTime() + RivalRules.FED_TRUCE_TICKS);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(r.tribe());
        // The gift speaks for the chief's side only: an outsider who struck them is still an enemy.
        Set<UUID> struck = struckBy.get().get(r.id());
        if (struck != null) tribe.ifPresent(t -> struck.removeIf(id -> id.equals(t.chief()) || dev.primordia.neoforge.team.Teams.allied(server, t.chief(), id)));
        for (UUID id : shown.get().getOrDefault(r.id(), List.of()))
            if (find(server, id) instanceof CreatureEntity c && c.getTarget() != null) c.setTarget(null);
        if (!was && RivalRules.raids(Rivals.meter(server, r)))
            tribe.map(t -> server.getPlayerList().getPlayer(t.chief())).ifPresent(p ->
                    dev.primordia.neoforge.util.Notify.news(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, line, r.name()));
    }

    /** The chief's side robbed it, broke or burnt its Totem, or made demands: a gift's peace is over, with no blow needed. */
    static void endTruce(UUID rival) { fedUntil.get().remove(rival); }

    /**
     * {@code p} was caught taking from the camp's stores: they count as having struck the camp, and any guard out
     * now turns on them. Returns whether any guard was there to see it.
     */
    static boolean caughtStealing(ServerPlayer p, UUID rival) {
        struckBy.get().computeIfAbsent(rival, k -> new HashSet<>()).add(p.getUUID());
        if (p.isCreative() || p.isSpectator()) return false;
        boolean seen = false;
        for (UUID id : shown.get().getOrDefault(rival, List.of()))
            if (find(p.server, id) instanceof CreatureEntity c && c.isAlive() && c.level() == p.level()
                    && c.distanceToSqr(p) < (double) (RivalRaidRules.AGGRO_RANGE + 8) * (RivalRaidRules.AGGRO_RANGE + 8)) {
                c.setTarget(p);
                seen = true;
            }
        return seen;
    }

    /** Whether the camp is keeping the peace after a gift. */
    public static boolean holdsOff(MinecraftServer server, UUID rival) {
        return server.overworld().getGameTime() < fedUntil.get().getOrDefault(rival, 0L);
    }

    static void register() {
        WorldClock.every(PERIOD, RivalCamps::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && rivalOf(c).isPresent()
                    && !ours.get().contains(c.getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(RivalCamps::died);
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && e.getSource().getEntity() instanceof ServerPlayer p)
                rivalOf(c).ifPresent(id -> {
                    struckBy.get().computeIfAbsent(id, k -> new HashSet<>()).add(p.getUUID());
                    RivalMusic.struck(p, id);
                    EarlyDeeds.struck(p, id);
                });
            // A blow from the chief's side, kin included, ends the peace a gift bought.
            if (e.getEntity() instanceof CreatureEntity c && !fedUntil.get().isEmpty()) rivalOf(c).filter(fedUntil.get()::containsKey).ifPresent(id -> {
                var by = e.getSource().getEntity();
                if (by instanceof ServerPlayer p && RivalSavedData.get(p.server).get(id).filter(r -> Rivals.mayConquer(p, r)).isPresent() || by instanceof CreatureEntity k && TribeRoles.tribeOf(k).isPresent()) fedUntil.get().remove(id);
            });
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            shown.get().clear();
            ours.get().clear();
            struckBy.get().clear();
            fedUntil.get().clear();
            routs.get().clear();
            pairs.get().clear();
            lines.get().clear();
            loose.get().clear();
        });
    }

    /**
     * Whether this creature fights for a rival tribe: a camp member or raider, or an ally's fighter sent out from its
     * camp. They read as the rival's, never "Wild" (playtest, 22 Dec 2026).
     */
    public static boolean isRivals(Entity e) {
        CompoundTag t = e.getPersistentData();
        return t.hasUUID(TAG_RIVAL) || t.getBoolean(Alliances.TAG_HELPER) || t.getBoolean(Alliances.TAG_ATTACKER);
    }

    public static Optional<UUID> rivalOf(Entity e) {
        CompoundTag t = e.getPersistentData();
        return t.hasUUID(TAG_RIVAL) ? Optional.of(t.getUUID(TAG_RIVAL)) : Optional.empty();
    }

    /**
     * A member of a rival tribe not yet won: it answers to its own chief and Totem, so food and displays can't win it
     * over one by one (playtest: befriending the rival chief took it without winning its tribe). Winning the tribe is
     * the only way in.
     */
    public static boolean unwonMember(Entity e) {
        if (dev.primordia.neoforge.voyage.people.PeopleMembers.isMember(e)) return true; // a planet's people answer to their camp (P5)
        Optional<UUID> id = rivalOf(e);
        if (id.isEmpty() || e.getServer() == null) return false;
        return RivalSavedData.get(e.getServer()).get(id.get()).map(r -> !r.won()).orElse(false);
    }

    /** Tells a player why a rival member won't be befriended, and how its tribe is won instead. */
    public static void refuseBefriend(net.minecraft.server.level.ServerPlayer p, Entity e) {
        if (dev.primordia.neoforge.voyage.people.PeopleMembers.isMember(e)) {
            p.displayClientMessage(Notify.text(dev.primordia.neoforge.voyage.people.PlanetCitizens.isCitizen(e) ? "voyage.people.answers_to_city" : "voyage.people.answers_to_camp", dev.primordia.neoforge.voyage.people.PlanetPeoples.campName(e)), true);
            return;
        }
        String tribe = rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id)).map(r -> r.name()).orElse("rival tribe");
        RivalChiefScreen.memberTalk(p, e); // its own words first, on a card; the rule stays on the bar
        p.displayClientMessage(Notify.text("tribe.rival_camps.member_answers_to_chief", tribe), true);
    }

    /**
     * A rival chief greeted by a player: its talk screen ({@link RivalChiefScreen}), opening with a few blunt words by
     * its mood and its tribe's voice.
     */
    public static void chiefTalk(net.minecraft.server.level.ServerPlayer p, Entity e) {
        rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id)).ifPresent(r -> {
            RivalChiefScreen.open(p, e, r);
            e.playSound(dev.primordia.neoforge.sound.PrimordiaSounds.TRIBE_AGREE.get(), 0.7f, 0.7f);
        });
    }

    public static boolean isChief(Entity e) {
        return e.getPersistentData().getBoolean(TAG_CHIEF);
    }

    /** The rival's chief entity, if shown. */
    @Nullable
    public static CreatureEntity chief(MinecraftServer server, UUID rival) {
        for (UUID id : shown.get().getOrDefault(rival, List.of()))
            if (find(server, id) instanceof CreatureEntity c && isChief(c) && c.isAlive()) return c;
        return null;
    }

    /** The Totem a member of a rival's camp belongs to, or null. */
    @Nullable
    public static BlockPos campOf(CreatureEntity c) {
        return rivalOf(c).flatMap(id -> RivalSavedData.get(c.getServer()).get(id)).map(RivalCamps::campPos).orElse(null);
    }

    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (RivalTribe r : RivalSavedData.get(server).all()) {
            ServerLevel level = Rivals.levelOf(server, r.camp().dim());
            if (level == null || !r.placed()) continue;
            if (!r.dwelling().buildable()) LowTribes.drums(level, r);
            Vec3 camp = Vec3.atBottomCenterOf(campPos(r));
            boolean active = shown.get().containsKey(r.id());
            boolean near = (!r.won() || dev.primordia.core.tribe.RivalBonds.allyRoute(r)) && playerWithin(level, camp, active ? HIDE_RANGE : SHOW_RANGE) && level.isLoaded(campPos(r));
            if (!near) {
                if (active) hide(server, r.id());
                continue;
            }
            show(level, r, now);
            defend(server, level, r, camp);
            if (EarlyDeeds.early(server, r)) EarlyHunters.camp(level, r, camp);
            CampSigns.show(level, r, guards(server, r.id()));
        }
        MeetingStones.tick(server);
    }

    /** A camp lets go of a player and calls it even. */
    static void forgive(MinecraftServer server, UUID rival, UUID player) {
        Set<UUID> struck = struckBy.get().get(rival);
        if (struck != null) struck.remove(player);
        for (CreatureEntity c : folk(server, rival)) if (c.getTarget() != null && c.getTarget().getUUID().equals(player)) c.setTarget(null);
    }
    /** Whether this player has struck one of a camp's people since it last forgot. */
    static boolean struckBy(UUID rival, UUID player) { return struckBy.get().getOrDefault(rival, Set.of()).contains(player); }

    static BlockPos campPos(RivalTribe r) {
        return new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
    }

    /** For tests: the camp's gate and flag in this mood, with nobody of the camp about. */
    public static void forTestsSigns(ServerLevel level, RivalTribe r, dev.primordia.core.tribe.RivalRules.Mood mood) {
        CampSigns.show(level, r, mood, List.of());
    }

    /** For tests: {@link #show} for one camp, now. */
    public static void forTestsShow(MinecraftServer server, RivalTribe r) {
        show(Rivals.levelOf(server, r.camp().dim()), r, server.overworld().getGameTime());
    }

    /** For tests: {@link #defend} for one camp, now. */
    public static void forTestsDefend(MinecraftServer server, RivalTribe r) {
        defend(server, Rivals.levelOf(server, r.camp().dim()), r, Vec3.atBottomCenterOf(campPos(r)));
    }

    /** For tests: sends a camp's folk away. */
    public static void forTestsHide(MinecraftServer server, UUID rival) {
        hide(server, rival);
        struckBy.get().remove(rival);
    }

    /** Spawns the chief (if home) and up to {@link #DISPLAY_CAP} guards, topping up to the record's count. */
    static void show(ServerLevel level, RivalTribe r, long now) {
        List<UUID> list = shown.get().computeIfAbsent(r.id(), k -> new ArrayList<>());
        list.removeIf(id -> !(find(level.getServer(), id) instanceof CreatureEntity c) || !c.isAlive());
        int guards = 0;
        boolean chief = false;
        for (UUID id : list) {
            if (find(level.getServer(), id) instanceof CreatureEntity c && isChief(c)) {
                chief = true;
                strengthen(c, r.won() || r.isFree()); // won since it came out: an ordinary chief again
            } else guards++;
        }
        if (!chief && r.chiefHome(now)) spawn(level, r, true);
        for (int i = guards; i < Math.min(DISPLAY_CAP, r.members()); i++) if (spawn(level, r, false) == null) break;
        // More shown than the record holds (members lost off-screen): send the extras home.
        while (guards > r.members() && !list.isEmpty()) {
            UUID id = list.remove(list.size() - 1);
            Entity e = find(level.getServer(), id);
            if (e != null && !isChief(e)) { e.discard(); guards--; }
        }
    }

    /** Twice a chief's body's health, with floors that make it a real fight until its tribe is won (RivalRules). It keeps its share of health. */
    private static void strengthen(CreatureEntity chief, boolean won) {
        float share = chief.getHealth() / chief.getMaxHealth();
        boolean changed = add(chief, Attributes.MAX_HEALTH, CHIEF_HEALTH, b -> dev.primordia.core.tribe.RivalRules.chiefHealthBonus(b, won));
        add(chief, Attributes.ARMOR, CHIEF_ARMOUR, b -> dev.primordia.core.tribe.RivalRules.chiefArmourBonus(b, won));
        add(chief, Attributes.ATTACK_DAMAGE, CHIEF_ATTACK, b -> dev.primordia.core.tribe.RivalRules.chiefAttackBonus(b, won));
        if (changed) chief.setHealth(share * chief.getMaxHealth());
    }

    private static boolean add(CreatureEntity chief, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, ResourceLocationHolder id,
                               java.util.function.DoubleUnaryOperator bonus) {
        var a = chief.getAttribute(what);
        if (a == null) return false;
        double add = bonus.applyAsDouble(a.getBaseValue());
        var old = a.getModifier(id.id());
        if (old != null && old.amount() == add) return false;
        a.addOrReplacePermanentModifier(new AttributeModifier(id.id(), add, AttributeModifier.Operation.ADD_VALUE));
        return true;
    }

    @Nullable
    static CreatureEntity spawn(ServerLevel level, RivalTribe r, boolean chief) {
        Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(r.species()).map(s -> s.body());
        if (body.isEmpty()) return null;
        RandomSource rng = level.getRandom();
        int x = r.camp().x() + rng.nextInt(11) - 5, z = r.camp().z() + rng.nextInt(11) - 5;
        if (!level.isLoaded(new BlockPos(x, 0, z))) return null;
        BlockPos at = r.dwelling().buildable() ? Rivals.stand(level, x, z, r.camp().y()) : new BlockPos(x, r.camp().y() - 1, z);
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.setDwelling(r.dwelling());
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, rng.nextFloat() * 360f, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        c.setGroupOwner(Owner.settlement(r.id())); // no settlement record: nobody commands it, and stage safety applies
        c.setPersistenceRequired();
        c.getPersistentData().putUUID(TAG_RIVAL, r.id());
        c.refreshBelonging();
        if (chief) {
            c.getPersistentData().putBoolean(TAG_CHIEF, true);
            c.setCustomName(Component.literal("Chief of the " + r.name()).withStyle(ChatFormatting.GOLD));
            strengthen(c, r.won() || r.isFree()); // a free tribe's chief is no champion
            c.setHealth(c.getMaxHealth());
            RivalLife.dressChief(r, c); // taller, a headdress in its colour, the staff, its name shown from afar
        } else RivalLife.assign(level, r, c, guards(level.getServer(), r.id())); // a role from its camp's land
        c.restrictTo(campPos(r), 16);
        if (!r.dwelling().buildable()) LowTribes.stand(level, r, c); // where it has room, now that it has its size
        Rivals.toughen(level.getServer(), r, c);
        Alliances.dressCampMember(level.getServer(), r, c);
        ours.get().add(c.getUUID());
        if (!level.addFreshEntity(c)) {
            ours.get().remove(c.getUUID());
            return null;
        }
        c.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // after joining: keeps plant-eaters from fleeing
        shown.get().computeIfAbsent(r.id(), k -> new ArrayList<>()).add(c.getUUID());
        return c;
    }

    static void hide(MinecraftServer server, UUID rival) {
        for (UUID id : shown.get().getOrDefault(rival, List.of())) {
            Entity e = find(server, id);
            ours.get().remove(id);
            if (e != null) e.discard();
        }
        shown.get().remove(rival);
    }

    /** Guards turn on the rival's own tribe near the camp while it is hostile, and on anyone who struck them. */
    static void defend(MinecraftServer server, ServerLevel level, RivalTribe r, Vec3 camp) {
        boolean hostile = !r.won() && RivalRules.raids(Rivals.meter(server, r)); // a won ally never turns on the tribe by itself
        if (RivalMusic.performing(r.id())) return; // nobody starts a fight in the middle of a performance
        if (holdsOff(server, r.id())) return; // nor just after being fed
        if (r.isFree()) callOff(server, r, camp);
        if (routed(server, r.id()) || besideChampion(server, r)) {
            if (lines.get().remove(r.id()) != null) guards(server, r.id()).forEach(g -> Tactics.forget(g.getUUID()));
            return;
        }
        Optional<Tribe> tribe = TribeSavedData.get(server).get(r.tribe());
        Set<UUID> struck = struckBy.get().getOrDefault(r.id(), Set.of());
        AABB box = new AABB(camp, camp).inflate(RivalRaidRules.AGGRO_RANGE + 4);
        List<LivingEntity> foes = new ArrayList<>();
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, box, p -> p.isAlive() && !p.isCreative() && !p.isSpectator())) {
            boolean inTribe = tribe.map(t -> t.chief().equals(p.getUUID())).orElse(false) && hostile;
            if (RivalRules.mayTarget(Stages.isSpawnling(p), inTribe, struck.contains(p.getUUID()))) foes.add(p);
        }
        if (hostile && tribe.isPresent())
            foes.addAll(level.getEntitiesOfClass(CreatureEntity.class, box, m -> m.isAlive() && !m.isDowned() && tribe.get().has(m.getUUID())));
        List<CreatureEntity> guards = guards(server, r.id());
        if (foes.isEmpty()) {
            if (lines.get().remove(r.id()) != null) guards.forEach(g -> Tactics.forget(g.getUUID()));
            return;
        }
        if (hostile && !r.isFree() && holdLine(server, level, r, camp, guards, foes)) {
            CreatureEntity chief = chief(server, r.id());
            if (chief != null && chief.getTarget() == null) chief.setTarget(foes.getFirst());
            return;
        }
        List<CreatureEntity> idle = folk(server, r.id()).stream().filter(c -> c.getTarget() == null).toList();
        if (!idle.isEmpty()) Tactics.share(idle, foes).forEach(CreatureEntity::setTarget);
    }

    /** rival → the line its guards stand in before their Totem. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Tactics.Line>> lines = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a fight in progress
    /** rival → the game time until which its guards, shot at from afar, have left their line. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> loose = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a fight in progress
    private static final int LOOSE_TICKS = 300, LINE_OUT = 4, AT_TOTEM = 4;

    /** A hostile camp's guards stand in a line before their Totem, facing whoever comes: the exam of what raids have taught. Whether they do. */
    private static boolean holdLine(MinecraftServer server, ServerLevel level, RivalTribe r, Vec3 camp, List<CreatureEntity> guards, List<LivingEntity> foes) {
        long now = server.overworld().getGameTime();
        if (guards.size() < 2 || !r.totemStanding() || r.dwelling() != dev.primordia.core.dwell.Dwelling.LAND || now < loose.get().getOrDefault(r.id(), 0L)
                || CampGround.covered(level, campPos(r))) return false;
        Tactics.Line line = lines.get().get(r.id());
        if (line == null) {
            Vec3 to = foes.getFirst().position().subtract(camp).multiply(1, 0, 1);
            Vec3 face = to.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : to.normalize();
            lines.get().put(r.id(), line = new Tactics.Line(camp.add(face.scale(LINE_OUT)), face, now));
        }
        // Nobody takes their Totem down behind their backs.
        boolean at = foes.stream().anyMatch(f -> f.position().distanceTo(camp) <= AT_TOTEM && guards.stream().noneMatch(g -> g.distanceTo(f) <= TribeTactics.REACH + 1));
        if (!at && Tactics.stand(level, guards, line, foes, false)) return true;
        lines.get().remove(r.id());
        loose.get().put(r.id(), now + LOOSE_TICKS);
        Tactics.rush(guards, foes);
        return true;
    }

    /** A free camp defends itself and no more: it lets go of whoever is past {@link EarlyPeoplesRules#CHASE} blocks, and calls it even. */
    private static void callOff(MinecraftServer server, RivalTribe r, Vec3 camp) {
        double far = (double) EarlyPeoplesRules.CHASE * EarlyPeoplesRules.CHASE;
        for (UUID id : shown.get().getOrDefault(r.id(), List.of())) {
            if (!(find(server, id) instanceof CreatureEntity c) || c.getTarget() == null) continue;
            if (c.getTarget().position().distanceToSqr(camp) <= far && c.position().distanceToSqr(camp) <= far) continue;
            Set<UUID> struck = struckBy.get().get(r.id());
            if (struck != null) struck.remove(c.getTarget().getUUID());
            c.setTarget(null);
        }
    }

    /** Whether this creature belongs to a free tribe, one that faces nobody yet. */
    public static boolean isFree(Entity e) {
        Optional<UUID> id = rivalOf(e);
        return id.isPresent() && e.getServer() != null && RivalSavedData.get(e.getServer()).get(id.get()).map(RivalTribe::isFree).orElse(false);
    }

    /** A free tribe has become somebody's rival: its folk come out afresh as that, and old blows are forgotten. */
    static void adopted(MinecraftServer server, UUID rival) {
        hide(server, rival);
        struckBy.get().remove(rival);
        fedUntil.get().remove(rival);
    }

    // ---- the chief as a champion --------------------------------------------------------------------------------

    /** rival → the game time its guards stop running, after its champion fell. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> routs = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: half a minute of running
    /** guard → the one of the player's kin it has taken. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<CreatureEntity, CreatureEntity>>> pairs = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a fight in progress

    /** Everyone of a camp who is out and alive, its chief too. */
    static List<CreatureEntity> folk(MinecraftServer server, UUID rival) {
        List<CreatureEntity> out = guards(server, rival);
        CreatureEntity chief = chief(server, rival);
        if (chief != null && chief.isAlive()) out.add(chief);
        return out;
    }

    static List<CreatureEntity> guards(MinecraftServer server, UUID rival) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : shown.get().getOrDefault(rival, List.of()))
            if (find(server, id) instanceof CreatureEntity c && c.isAlive() && !isChief(c)) out.add(c);
        return out;
    }

    /**
     * While the chief fights as a champion each guard takes one of the kin who came with the players, no two the same
     * ({@link ChampionRules#pair}). The guards left over stay out of it until the chief rallies them.
     */
    private static boolean besideChampion(MinecraftServer server, RivalTribe r) {
        CreatureEntity chief = chief(server, r.id());
        if (chief == null || !chief.recovery().fighting() || !chief.champion().on()) {
            pairs.get().remove(r.id());
            return false;
        }
        List<CreatureEntity> guards = guards(server, r.id());
        List<CreatureEntity> kin = chief.level().getEntitiesOfClass(CreatureEntity.class, chief.getBoundingBox().inflate(RivalRaidRules.AGGRO_RANGE + 4),
                k -> k.isTame() && k.isAlive() && !k.isDowned() && !k.isBaby() && !k.isAlliedTo(chief) && chief.canAttack(k) && comesWith(k, chief));
        var taken = ChampionRules.pair(pairs.get().getOrDefault(r.id(), Map.of()), guards, kin, CreatureEntity::distanceToSqr);
        pairs.get().put(r.id(), taken);
        for (CreatureEntity g : guards) {
            LivingEntity mine = taken.get(g);
            if (mine == null && chief.phase().called() && g.distanceTo(chief) <= ChampionRules.RALLY_RANGE) mine = chief.getTarget();
            boolean struck = g.getTarget() != null && g.getLastHurtByMob() == g.getTarget() && g.tickCount - g.getLastHurtByMobTimestamp() < GRUDGE_TICKS;
            if (g.getTarget() != mine && !struck && (mine == null || g.canAttack(mine))) g.setTarget(mine);
        }
        return true;
    }

    /** A guard keeps after whoever hit it for this long before it goes back to its own (5 s). */
    private static final int GRUDGE_TICKS = 100;

    /** Whether one of the player's kin or pack is on the side that is fighting this chief. */
    private static boolean comesWith(CreatureEntity kin, CreatureEntity chief) {
        var fighters = chief.recovery().fighters().keySet();
        if (fighters.contains(kin)) return true;
        LivingEntity leader = kin.getOwner() != null ? kin.getOwner() : Party.leader(kin);
        return leader != null && fighters.contains(leader);
    }

    /** At half health the champion calls its guards. */
    public static void rally(CreatureEntity chief) {
        dev.primordia.neoforge.voice.Voices.say(chief, dev.primordia.core.voice.Voice.Utterance.CALL);
        for (LivingEntity f : chief.recovery().fighters().keySet())
            if (f instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.DANGER, "tribe.rival_camps.chief_rallies", chief.getName().getString());
        rivalOf(chief).flatMap(id -> RivalSavedData.get(chief.getServer()).get(id)).ifPresent(r -> besideChampion(chief.getServer(), r));
    }

    /** The champion fell: its guards break and run. */
    private static void rout(MinecraftServer server, UUID rival) {
        pairs.get().remove(rival);
        if (guards(server, rival).isEmpty()) return;
        routs.get().put(rival, server.overworld().getGameTime() + ChampionRules.ROUT_TICKS);
        routed(server, rival);
    }

    /** Whether this rival's guards are running from the fall of their champion, without sending them on. */
    static boolean running(MinecraftServer server, UUID rival) {
        Long until = routs.get().get(rival);
        return until != null && server.overworld().getGameTime() < until;
    }

    /** Whether this rival's guards are running from the fall of their champion; if so, sends them on. */
    private static boolean routed(MinecraftServer server, UUID rival) {
        Long until = routs.get().get(rival);
        if (until == null) return false;
        if (server.overworld().getGameTime() >= until) {
            routs.get().remove(rival);
            return false;
        }
        for (CreatureEntity g : guards(server, rival)) g.runFrom(g.level().getNearestPlayer(g, ChampionRules.RALLY_RANGE));
        return true;
    }

    static void died(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getEntity() instanceof CreatureEntity c)) return;
        Optional<UUID> rival = rivalOf(c);
        if (rival.isEmpty() || !ours.get().remove(c.getUUID())) return;
        List<UUID> list = shown.get().get(rival.get());
        if (list != null) list.remove(c.getUUID());
        MinecraftServer server = c.getServer();
        if (server == null) return;
        if (RivalRaids.isRaider(c)) { RivalRaids.raiderDied(server, c); KinStories.beat(server, e.getSource().getEntity(), rival.get(), dev.primordia.core.tribe.KinStory.Kind.BEAT_RAIDER); return; }
        var killer = e.getSource().getEntity();
        net.minecraft.server.level.ServerPlayer by = killer instanceof net.minecraft.server.level.ServerPlayer sp ? sp
                : killer instanceof CreatureEntity ce ? ce.getOwner() instanceof net.minecraft.server.level.ServerPlayer o ? o : CampFight.leader(ce) != null ? CampFight.leader(ce) : ce.helped() : null;
        Optional<RivalTribe> free = RivalSavedData.get(server).get(rival.get()).filter(RivalTribe::isFree);
        if (free.isPresent()) { // whoever did it, the camp is one fewer until dusk, or a day without a chief
            RivalSavedData.get(server).put(isChief(c) ? free.get().freeChiefLost(server.overworld().getGameTime()) : free.get().freeMemberLost());
            if (by != null) RivalSavedData.get(server).get(rival.get()).ifPresent(r -> VillageRaids.beaten(by, r));
            return;
        }
        // Only the tribe's own side conquers: a guard or chief killed by an outside player (or their pet) doesn't count.
        if (by != null && RivalSavedData.get(server).get(rival.get()).map(r -> !Rivals.mayConquer(by, r)).orElse(false)) return;
        Optional<RivalTribe> rec = RivalSavedData.get(server).get(rival.get());
        if (rec.isPresent() && rec.get().won()) { // an ally's own, killed by the tribe's side
            if (by != null) Alliances.allyKilled(server, rec.get());
            return;
        }
        if (isChief(c)) rout(server, rival.get());
        if (isChief(c)) rec.flatMap(r -> TribeSavedData.get(server).get(r.tribe()).map(Tribe::chief))
                .ifPresent(ours -> dev.primordia.neoforge.weapon.Weapons.chiefBeaten(server, rival.get(), ours, rec.get().name()));
        if (isChief(c)) KinStories.beat(server, e.getSource().getEntity(), rival.get(), dev.primordia.core.tribe.KinStory.Kind.BEAT_CHIEF);
        if (isChief(c)) Rivals.chiefDefeated(server, rival.get());
        else Rivals.guardDefeated(server, rival.get());
    }

    /** Whether a wild helper of {@code p} may fight {@code e}: not another tribe's rival, nor an ally's own. */
    public static boolean fairGame(net.minecraft.server.level.ServerPlayer p, Entity e) {
        return rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id)).map(r -> !r.won() && Rivals.mayConquer(p, r)).orElse(true);
    }

    /** A rival entity spawned elsewhere (a raider): let it join the world. */
    static void adopt(CreatureEntity c) {
        ours.get().add(c.getUUID());
    }

    static void disown(CreatureEntity c) {
        ours.get().remove(c.getUUID());
    }

    /**
     * After a raid win, the camp's survivors still standing join the chief's tribe as companions, up to its room.
     * Their record count goes to zero either way.
     */
    static int survivorsJoin(MinecraftServer server, RivalTribe r, ServerPlayer chief) {
        Optional<Tribe> found = TribeSavedData.get(server).get(r.tribe());
        if (found.isEmpty()) return 0;
        Tribe t = found.get();
        int room = r.survivorsJoining(t.cap(Tribes.maxMembers(server, t.id())) - t.population());
        int joined = 0;
        for (UUID id : List.copyOf(shown.get().getOrDefault(r.id(), List.of()))) {
            if (joined >= room) break;
            if (!(find(server, id) instanceof CreatureEntity c) || !c.isAlive() || isChief(c)) continue;
            c.getPersistentData().remove(TAG_RIVAL);
            c.getPersistentData().remove(RivalLife.TAG_ROLE);
            c.getPersistentData().remove(RivalLife.TAG_SLOT);
            c.setDress(0); // and its clothes
            c.setTribeTool(""); // its new tribe's huts give it its tools
            c.removeTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
            c.setCustomName(null);
            c.clearRestriction();
            c.setTarget(null);
            c.tame(chief);
            Ownership.assign(c, Owner.settlement(t.id()));
            t = t.join(c.getUUID(), TribeMember.Kind.COMPANION, Tribes.maxMembers(server, t.id()));
            KinStories.tell(server, id, dev.primordia.core.tribe.KinStory.Kind.WON_OVER, r.name());
            ours.get().remove(id);
            // Off the camp's shown list, or hiding the camp below would discard the new members with it
            // (0.19.0 playtest: companions won from a rival never answered Rally).
            shown.get().getOrDefault(r.id(), new ArrayList<>()).remove(id);
            dev.primordia.neoforge.tribe.TribeRoles.applyJob(c, dev.primordia.core.sim.Roles.IDLE, Tribes.totemPos(t));
            joined++;
        }
        TribeSavedData.get(server).put(t);
        hide(server, r.id());
        return joined;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    @Nullable
    static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) return e;
        }
        return null;
    }

    static boolean playerWithin(ServerLevel level, Vec3 at, int range) {
        double r2 = (double) range * range;
        for (ServerPlayer p : level.players()) if (p.position().distanceToSqr(at) <= r2) return true;
        return false;
    }

    /** A namespaced id for an attribute modifier. */
    record ResourceLocationHolder(String path) {
        net.minecraft.resources.ResourceLocation id() {
            return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
        }
    }
}

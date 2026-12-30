package dev.primordia.neoforge.tribe;

import dev.primordia.core.ground.Trail;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.RivalWants;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.contest.SparGoal;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The five rivals' wants in the world ({@link RivalWants}): loads for the Hungry one, a bout for the Proud one, the
 * beast at the Frightened one's camp. The Musical one's is judged in {@link RivalMusic}, the Warlike one's in
 * {@link RivalRaids}. Also the offer to join once a rival is warm enough, and the trails to the camps the chief visits.
 */
public final class RivalMeetings {
    private RivalMeetings() {}

    static final String TAG_CHAMPION = "PrimordiaRivalChampion", TAG_BEAST = "PrimordiaRivalBeast";
    private static final ResourceLocation STRENGTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_strength");
    private static final ResourceLocation ON_TRAIL = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_trail");
    private static final int LOOK = 10, PAINT = 40, PAINT_REACH = 16, CLEAR_OF_CAMPS = 9;
    /** Ground at least this worn by a trail shows as a path. */
    private static final double WORN = 0.35;

    /** A Proud one's champion against one of the tribe's. */
    private static final class Bout {
        final UUID rival, tribe;
        final ServerLevel level;
        final CreatureEntity kin, champion;
        final SparGoal kinGoal;
        /** The kin's health before: it fights rested, and is as well or as hurt afterwards as it was. */
        final float health;
        int left = RivalWants.BOUT_TICKS;
        Boolean won;

        Bout(RivalTribe r, ServerLevel level, CreatureEntity kin, CreatureEntity champion) {
            this.rival = r.id();
            this.tribe = r.tribe();
            this.level = level;
            this.kin = kin;
            health = kin.getHealth();
            this.champion = champion;
            kinGoal = new SparGoal(kin, () -> won == null, () -> champion);
        }

        boolean has(Entity e) { return e == kin || e == champion; }
    }

    private record Beast(CreatureEntity body, long until) {}

    private record Asked(UUID kin, long until) {}

    private static final ServerScoped<Map<UUID, Bout>> BOUTS = ServerScoped.of(HashMap::new); // memory-only: a bout the world closes on is fought again
    private static final ServerScoped<Map<UUID, Asked>> ASKED = ServerScoped.of(HashMap::new); // memory-only: a question open for seconds
    private static final ServerScoped<Map<UUID, Beast>> BEASTS = ServerScoped.of(HashMap::new); // memory-only: the beast comes again
    private static final ServerScoped<Map<UUID, Long>> NEXT_BEAST = ServerScoped.of(HashMap::new); // memory-only: a pause of minutes
    private static final ServerScoped<Set<UUID>> OFFERED = ServerScoped.of(HashSet::new); // memory-only: told again after a restart
    private static final ServerScoped<Set<LivingEntity>> QUICK = ServerScoped.of(HashSet::new); // memory-only: the speed isn't saved either
    private static final ServerScoped<Set<UUID>> VISITING = ServerScoped.of(HashSet::new); // memory-only: a visit under way

    static void register() {
        WorldClock.every(LOOK, RivalMeetings::tick);
        WorldClock.every(PAINT, RivalMeetings::paintAll);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, RivalMeetings::struck);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RivalMeetings::hurt);
        NeoForge.EVENT_BUS.addListener(RivalMeetings::died);
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() != null && boutOf(e.getNewAboutToBeSetTarget()).isPresent()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !e.loadedFromDisk()) return;
            var data = e.getEntity().getPersistentData();
            if (data.getBoolean(TAG_CHAMPION) || data.getBoolean(TAG_BEAST) && BEASTS.get().values().stream().noneMatch(b -> b.body.getUUID().equals(e.getEntity().getUUID()))) e.setCanceled(true);
        });
    }

    static void tick(MinecraftServer server) {
        for (Bout b : List.copyOf(BOUTS.get().values())) tick(server, b);
        strayBeasts(server);
        Set<LivingEntity> quick = new HashSet<>();
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            List<RivalTribe> trails = new java.util.ArrayList<>();
            for (RivalTribe r : Rivals.of(server, t.id())) {
                if (!r.placed()) continue;
                if (chief != null) r = visit(server, chief, r);
                if (chief != null && !r.won()) beast(server, chief, r);
                if (r.hasTrail() && r.camp().dim().equals(t.totem().dim())) trails.add(r);
            }
            if (chief != null) answerDare(server, t, chief);
            if (!trails.isEmpty()) onTrails(server, t, trails, quick);
        }
        hurry(quick);
    }

    private static double away(ServerPlayer p, RivalTribe r) {
        return !p.level().dimension().location().toString().equals(r.camp().dim()) ? Double.MAX_VALUE : Math.hypot(p.getX() - r.camp().x(), p.getZ() - r.camp().z());
    }

    // ---- the offer to join --------------------------------------------------------------------------------------

    /** Tells the chief once that a rival warm enough would join. */
    static void offerIfReady(MinecraftServer server, UUID rival) {
        RivalTribe r = RivalSavedData.get(server).get(rival).orElse(null);
        if (r == null) return;
        if (!r.offers(Rivals.meter(server, r))) {
            OFFERED.get().remove(rival);
            return;
        }
        ServerPlayer chief = chief(server, r.tribe());
        if (chief == null || !OFFERED.get().add(rival)) return;
        Notify.event(chief, "tribe", "tribe.rival_wants.offers", r.name());
        chief.serverLevel().playSound(null, chief.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.9f, 1.0f);
    }

    private static ServerPlayer chief(MinecraftServer server, UUID tribe) {
        return TribeSavedData.get(server).get(tribe).map(t -> server.getPlayerList().getPlayer(t.chief())).orElse(null);
    }

    /** The chief says yes at the rival's Totem. Returns whether there was an offer. */
    static boolean accept(ServerPlayer p, RivalTribe r) {
        if (!accept(p.server, r)) return false;
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.0f, 1.1f);
        return true;
    }

    static boolean accept(MinecraftServer server, RivalTribe r) {
        RivalTribe.Outcome o = r.join(Rivals.meter(server, r));
        if (!o.won()) return false;
        OFFERED.get().remove(r.id());
        Rivals.apply(server, r, o, "The " + r.name() + " join you. Their carving joins your Totem.");
        return true;
    }

    // ---- the wants ----------------------------------------------------------------------------------------------

    /** A rival's want was met. Returns whether it counted. */
    static boolean met(MinecraftServer server, UUID rival) {
        RivalTribe r = RivalSavedData.get(server).get(rival).orElse(null);
        if (r == null) return false;
        return counted(server, r, r.wantMet(WorldClock.day(server)));
    }

    private static boolean counted(MinecraftServer server, RivalTribe r, RivalTribe.Outcome o) {
        if (o.rival() == r) return false;
        Rivals.apply(server, r, o, "", true, false);
        ServerPlayer chief = chief(server, r.tribe());
        if (chief != null && o.meterDelta() > 0) Notify.event(chief, "tribe", "tribe.rival_wants.met." + r.kind().id(), r.name(), o.meterDelta());
        return true;
    }

    /** The chief brings a Hungry one a hand load of the food it wants. Returns whether the use was that. */
    static boolean load(ServerPlayer p, RivalTribe r, ItemStack held) {
        long day = WorldClock.day(p.server);
        if (r.won() || r.kind() != RivalKind.HUNGRY || !r.meeting().wants(day) || !Rivals.isAsk(r.wantAsk(), held)) return false;
        int load = RivalRules.handLoad(r.wantAsk()), have = Rivals.askCount(p, r.wantAsk());
        if (have < load) {
            if (!Rivals.fedToday(p.server, r)) return false; // a first bite is a gift
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_wants.load_short", r.name(), load, Rivals.goods(r.wantAsk()), have);
            return true;
        }
        Rivals.takeAsk(p, r.wantAsk(), held, load);
        RivalCamps.fed(p.server, r);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.2f);
        RivalTribe.Outcome o = r.wantLoad(day);
        counted(p.server, r, o);
        if (o.meterDelta() == 0) Notify.bar(p, Notify.Tone.NEWS, "tribe.rival_wants.load_more", r.name(), load, Rivals.goods(r.wantAsk()));
        return true;
    }

    // ---- the champion's bout ------------------------------------------------------------------------------------

    /** The strongest of the tribe's own by the rival's Totem: health times blow. */
    static Optional<CreatureEntity> bestKin(ServerLevel level, Tribe t, RivalTribe r) {
        BlockPos camp = RivalCamps.campPos(r);
        return t.members().stream().map(m -> level.getEntity(m.id())).filter(e -> e instanceof CreatureEntity).map(e -> (CreatureEntity) e)
                .filter(c -> c.isAlive() && !c.isDowned() && !c.isBaby() && !c.isPassenger() && c.blockPosition().closerThan(camp, RivalWants.RING))
                .max(Comparator.comparingDouble(c -> c.getMaxHealth() * c.getAttributeValue(Attributes.ATTACK_DAMAGE)));
    }

    /** The chief at a Proud one's Totem: first who would fight is named, and a second use begins. Returns whether the use was that. */
    static boolean challenge(ServerPlayer p, RivalTribe r) {
        if (BOUTS.get().containsKey(r.id())) return true;
        if (!r.fights(WorldClock.day(p.server))) return false;
        long now = p.server.overworld().getGameTime();
        Tribe t = TribeSavedData.get(p.server).get(r.tribe()).orElse(null);
        if (t == null) return false;
        Optional<CreatureEntity> kin = bestKin(p.serverLevel(), t, r);
        if (kin.isEmpty()) return false; // the look line says to bring one
        if (!r.chiefHome(now) || RivalRules.raids(Rivals.meter(p.server, r)) && !Rivals.fedToday(p.server, r)) return false;
        Asked asked = ASKED.get().remove(r.id());
        if (asked == null || asked.until < now || !asked.kin.equals(kin.get().getUUID())) {
            ASKED.get().put(r.id(), new Asked(kin.get().getUUID(), now + RivalWants.ASK_TICKS));
            Notify.news(p, Notify.Tone.HINT, "tribe.rival_wants.champion_asks", r.name(), kin.get().getDisplayName().getString());
            return true;
        }
        return begin(p.serverLevel(), r, kin.get());
    }

    static boolean begin(ServerLevel level, RivalTribe r, CreatureEntity kin) {
        var body = SpeciesRegistry.get(level.getServer()).find(r.species()).map(s -> s.body());
        CreatureEntity c = body.isEmpty() ? null : Primordia.CREATURE.get().create(level);
        if (c == null) return false;
        BlockPos camp = RivalCamps.campPos(r);
        double angle = Math.atan2(camp.getZ() + 0.5 - kin.getZ(), camp.getX() + 0.5 - kin.getX());
        int x = (int) Math.floor(kin.getX() + Math.cos(angle) * 5), z = (int) Math.floor(kin.getZ() + Math.sin(angle) * 5);
        if (x == camp.getX() && z == camp.getZ()) x++;
        c.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(LowTribes.put(level, r, c, x, z, kin.getBlockY())), 0, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
        c.setGenome(body.get());
        c.getPersistentData().putBoolean(TAG_CHAMPION, true);
        c.setGroupOwner(Owner.settlement(new UUID(r.id().getMostSignificantBits(), ~r.id().getLeastSignificantBits()))); // nobody's to command
        // A match for the chief's own body, or for a companion's: skill, a weapon and a body made for fighting are the kin's to gain by.
        var plain = TribeRoles.tribeOf(kin).filter(t -> t.find(kin.getUUID()).filter(m -> m.kin()).isPresent()).map(t -> t.copy().body())
                .map(g -> dev.primordia.core.part.StatCalculator.profile(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats());
        set(c, Attributes.MAX_HEALTH, plain.map(s -> Math.max(1, s.health())).orElseGet(() -> body(kin, Attributes.MAX_HEALTH)) * RivalWants.CHAMPION_HEALTH);
        set(c, Attributes.ATTACK_DAMAGE, plain.map(s -> Math.max(1, s.attack())).orElseGet(() -> body(kin, Attributes.ATTACK_DAMAGE)) * RivalWants.CHAMPION_ATTACK);
        set(c, Attributes.ARMOR, 0);
        c.setHealth(c.getMaxHealth());
        c.setCustomName(Component.literal(r.name() + " fighter").withStyle(ChatFormatting.GOLD));
        c.setCustomNameVisible(true);
        Bout b = new Bout(r, level, kin, c);
        c.goalSelector.addGoal(0, new SparGoal(c, () -> b.won == null, () -> kin));
        kin.goalSelector.addGoal(0, b.kinGoal);
        kin.setTarget(null);
        kin.setHealth(kin.getMaxHealth());
        BOUTS.get().put(r.id(), b);
        if (!level.addFreshEntity(c)) {
            end(b);
            return false;
        }
        level.playSound(null, camp, PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.2f, 1);
        return true;
    }

    /** An attribute as the body alone gives it: its base and what is added, without shares on top. */
    private static double body(CreatureEntity c, Holder<Attribute> what) {
        AttributeInstance a = c.getAttribute(what);
        if (a == null) return 1;
        double v = a.getBaseValue();
        for (AttributeModifier m : a.getModifiers()) if (m.operation() == AttributeModifier.Operation.ADD_VALUE) v += m.amount();
        return Math.max(1, v);
    }

    private static void set(CreatureEntity c, Holder<Attribute> what, double to) {
        AttributeInstance a = c.getAttribute(what);
        if (a != null) a.addOrReplacePermanentModifier(new AttributeModifier(STRENGTH, to - a.getValue(), AttributeModifier.Operation.ADD_VALUE));
    }

    private static Optional<Bout> boutOf(Entity e) {
        for (Bout b : BOUTS.get().values()) if (b.has(e)) return Optional.of(b);
        return Optional.empty();
    }

    /** Only the two in a bout can hurt one another, and they nobody else. */
    private static void struck(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || BOUTS.get().isEmpty()) return;
        Entity by = e.getSource().getEntity();
        Bout b = boutOf(e.getEntity()).or(() -> by == null ? Optional.empty() : boutOf(by)).orElse(null);
        if (b != null && (b.won != null || by == null || !b.has(by) || !b.has(e.getEntity()))) e.setCanceled(true);
    }

    /** A blow that would go too far ends the bout and does no harm. */
    private static void hurt(LivingDamageEvent.Pre e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide || BOUTS.get().isEmpty()) return;
        boutOf(v).ifPresent(b -> {
            if (v.getHealth() - e.getNewDamage() > v.getMaxHealth() * RivalWants.YIELD) return;
            e.setNewDamage(0);
            if (b.won == null) b.won = v == b.champion;
        });
    }

    private static void tick(MinecraftServer server, Bout b) {
        if (b.won == null) {
            ServerPlayer p = chief(server, b.tribe);
            if (p == null || p.level() != b.level || p.distanceToSqr(b.champion) > RivalWants.BEAST_NEAR * RivalWants.BEAST_NEAR) {
                end(b); // a chief who walks off gives the bout up, or a losing one could be begun again and again
                settle(server, b.rival, b.kin, false);
                return;
            }
            if (!b.kin.isAlive() || b.kin.isRemoved() || !b.champion.isAlive() || b.champion.isRemoved()) {
                end(b); // broken off: it can be fought again
                return;
            }
            b.left -= LOOK;
            if (b.left > 0) return;
            b.won = RivalWants.onPoints(b.kin.getHealth() / b.kin.getMaxHealth(), b.champion.getHealth() / b.champion.getMaxHealth());
        }
        end(b);
        settle(server, b.rival, b.kin, b.won);
    }

    private static void settle(MinecraftServer server, UUID rival, CreatureEntity kin, boolean won) {
        if (won) {
            kin.celebrate();
            met(server, rival);
            return;
        }
        RivalTribe r = RivalSavedData.get(server).get(rival).orElse(null);
        if (r == null) return;
        RivalTribe.Outcome o = r.championWon(WorldClock.day(server));
        if (o.rival() == r) return;
        Rivals.apply(server, r, o, "", true, false);
        ServerPlayer p = chief(server, r.tribe());
        if (p != null) Notify.event(p, "tribe", o.meterDelta() > 0 ? "tribe.rival_wants.champion_won" : "tribe.rival_wants.champion_won_again", r.name(), o.meterDelta());
    }

    private static void end(Bout b) {
        BOUTS.get().remove(b.rival);
        b.kin.goalSelector.removeGoal(b.kinGoal);
        if (b.kin.isAlive()) b.kin.setHealth(Math.min(b.health, b.kin.getMaxHealth()));
        poof(b.champion);
    }

    private static void poof(CreatureEntity c) {
        if (c.isRemoved()) return;
        if (c.level() instanceof ServerLevel l) l.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
        c.discard();
    }

    // ---- the dare -----------------------------------------------------------------------------------------------

    /** Within this many blocks of their own Totem a chief is home for the raid they dared a rival to make. */
    private static final double HOME = 48;
    /** Tribe → the rival its chief dared, until it comes. */
    private static final ServerScoped<Map<UUID, UUID>> DARED = ServerScoped.of(HashMap::new); // memory-only: a dare is made again

    /**
     * The chief at a Warlike one's Totem dares it to raid, so its want waits on no night and no roll: a first use asks and a
     * second dares. It comes once the chief is home ({@link #answerDare}). Returns whether the use was that.
     */
    static boolean dare(ServerPlayer p, RivalTribe r) {
        if (r.won() || r.kind() != RivalKind.WARLIKE || !r.meeting().wants(WorldClock.day(p.server))) return false;
        Tribe t = TribeSavedData.get(p.server).get(r.tribe()).orElse(null);
        if (t == null) return false;
        if (!raidsAllowed(p.server) || r.members() <= 0 || !LowTribes.comes(Tribes.levelOf(p.server, t), t, r)) {
            Notify.news(p, Notify.Tone.NOTE, "tribe.rival_wants.dare_never", r.name());
            return false; // the use goes on to say how they stand
        }
        if (t.population() < dev.primordia.core.tribe.NightRules.MIN_MEMBERS) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_wants.dare_small", r.name(), dev.primordia.core.tribe.NightRules.MIN_MEMBERS);
            return true;
        }
        if (r.id().equals(DARED.get().get(t.id()))) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.rival_wants.dared", r.name());
            return true;
        }
        long now = p.server.overworld().getGameTime();
        Asked asked = ASKED.get().remove(r.id());
        if (asked == null || asked.until < now) {
            ASKED.get().put(r.id(), new Asked(r.id(), now + RivalWants.ASK_TICKS));
            Notify.news(p, Notify.Tone.HINT, "tribe.rival_wants.dare_asks", r.name());
            return true;
        }
        DARED.get().put(t.id(), r.id());
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.NEUTRAL, 0.8f, 1.1f);
        Notify.event(p, "tribe", "tribe.rival_wants.dared", r.name());
        return true;
    }

    private static boolean raidsAllowed(MinecraftServer server) {
        return RivalRaids.enabled && dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RAIDS) && dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server);
    }

    /** The dared rival sets out once the chief is home and no other raid is on. */
    private static void answerDare(MinecraftServer server, Tribe t, ServerPlayer chief) {
        UUID rival = DARED.get().get(t.id());
        if (rival == null) return;
        RivalTribe r = RivalSavedData.get(server).get(rival).orElse(null);
        if (r == null || r.won() || r.members() <= 0 || !r.tribe().equals(t.id()) || !r.meeting().wants(WorldClock.day(server)) || !raidsAllowed(server)) {
            DARED.get().remove(t.id());
            return;
        }
        if (RivalRaids.raidOn(t.id()).isPresent() || !chief.level().dimension().location().toString().equals(t.totem().dim())
                || !chief.blockPosition().closerThan(Tribes.totemPos(t), HOME) || !LowTribes.comes(chief.serverLevel(), t, r)) return;
        DARED.get().remove(t.id());
        RivalRaids.start(server, t, r, dev.primordia.core.tribe.RivalRaidRules.WARNING_TICKS * (RivalRaids.scouted(server, t) ? dev.primordia.core.nest.NestScouting.WARNING : 1));
        RivalSavedData.get(server).raided(t.id(), dev.primordia.core.nest.RaidRules.day(WorldClock.dayTime(server)));
    }

    // ---- the beast ----------------------------------------------------------------------------------------------

    /** Takes away the beasts nobody is left to drive off: the chief is offline, or the rival is won or gone. */
    private static void strayBeasts(MinecraftServer server) {
        for (var x : List.copyOf(BEASTS.get().entrySet())) {
            RivalTribe r = RivalSavedData.get(server).get(x.getKey()).orElse(null);
            if (r == null || r.won() || chief(server, r.tribe()) == null) sendOff(server, x.getKey(), x.getValue());
        }
    }

    private static void sendOff(MinecraftServer server, UUID rival, Beast b) {
        BEASTS.get().remove(rival);
        NEXT_BEAST.get().put(rival, server.overworld().getGameTime() + RivalWants.BEAST_GAP);
        poof(b.body);
        // Its land may have been unloaded and loaded again since, which makes it another body with the same id.
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(b.body.getUUID()) instanceof CreatureEntity c) poof(c);
    }

    /** A beast harries a Frightened one's camp while the chief is about, until it is driven off or they leave. */
    private static void beast(MinecraftServer server, ServerPlayer chief, RivalTribe r) {
        long now = server.overworld().getGameTime();
        Beast b = BEASTS.get().get(r.id());
        if (b != null) {
            if (b.body.isAlive() && !b.body.isRemoved() && now < b.until && away(chief, r) <= RivalWants.BEAST_FAR) return;
            sendOff(server, r.id(), b);
            return;
        }
        if (r.kind() != RivalKind.FRIGHTENED || !r.meeting().wants(WorldClock.day(server)) || away(chief, r) > RivalWants.BEAST_NEAR
                || now < NEXT_BEAST.get().getOrDefault(r.id(), 0L) || !dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server)) return;
        CreatureEntity c = Alliances.spawnAlpha(chief.serverLevel(), r);
        if (c == null) return;
        c.getPersistentData().putBoolean(TAG_BEAST, true);
        BEASTS.get().put(r.id(), new Beast(c, now + RivalRules.ALPHA_TICKS));
        Notify.event(chief, "tribe", "tribe.rival_wants.beast", r.name());
        chief.serverLevel().playSound(null, c.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.NEUTRAL, 0.6f, 1.3f);
    }

    private static void died(LivingDeathEvent e) {
        MinecraftServer server = e.getEntity().getServer();
        if (server == null || !e.getEntity().getPersistentData().getBoolean(TAG_BEAST)) return;
        for (var x : List.copyOf(BEASTS.get().entrySet())) {
            if (x.getValue().body != e.getEntity()) continue;
            BEASTS.get().remove(x.getKey());
            NEXT_BEAST.get().put(x.getKey(), server.overworld().getGameTime() + RivalWants.BEAST_GAP);
            RivalTribe r = RivalSavedData.get(server).get(x.getKey()).orElse(null);
            ServerPlayer p = r == null ? null : chief(server, r.tribe());
            if (p == null || away(p, r) > RivalWants.BEAST_NEAR) continue; // nobody saw the tribe do it
            if (met(server, r.id())) RivalCamps.fed(server, r); // as good as a meal: they lower their guard and listen today
        }
    }

    // ---- visits and trails --------------------------------------------------------------------------------------

    private static RivalTribe visit(MinecraftServer server, ServerPlayer chief, RivalTribe r) {
        double d = away(chief, r);
        if (d > RivalWants.VISIT_ENDS) VISITING.get().remove(r.id());
        else if (d <= RivalWants.VISIT_NEAR && VISITING.get().add(r.id()) && !r.hasTrail()) {
            RivalTribe after = r.visited();
            RivalSavedData.get(server).put(after);
            if (after.hasTrail() && !r.nether()) Notify.news(chief, Notify.Tone.NEWS, "tribe.rival_wants.trail", r.name());
            return after;
        }
        return r;
    }

    /** Adds the tribe's players and its own that are on one of its trails now. */
    private static void onTrails(MinecraftServer server, Tribe t, List<RivalTribe> trails, Set<LivingEntity> out) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return;
        for (ServerPlayer p : TribeTools.side(server, t)) if (p.level() == level && !p.isSpectator() && onTrail(t, trails, p)) out.add(p);
        for (var m : t.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c && onTrail(t, trails, c)) out.add(c);
    }

    /** Whoever is on a trail goes faster, and whoever was and isn't now, or left the tribe, no longer does. */
    private static void hurry(Set<LivingEntity> now) {
        for (LivingEntity e : QUICK.get()) if (!now.contains(e)) hurry(e, false);
        for (LivingEntity e : now) hurry(e, true);
        QUICK.get().clear();
        QUICK.get().addAll(now);
    }

    private static boolean onTrail(Tribe t, List<RivalTribe> trails, Entity e) {
        for (RivalTribe r : trails)
            if (RivalWants.onTrail(t.totem().x() + 0.5, t.totem().z() + 0.5, r.camp().x() + 0.5, r.camp().z() + 0.5, e.getX(), e.getZ())) return true;
        return false;
    }

    private static void hurry(LivingEntity e, boolean on) {
        AttributeInstance a = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null || a.hasModifier(ON_TRAIL) == on) return;
        if (on) a.addTransientModifier(new AttributeModifier(ON_TRAIL, RivalWants.TRAIL_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        else a.removeModifier(ON_TRAIL);
    }

    private static void paintAll(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            if (level == null) continue;
            for (RivalTribe r : Rivals.of(server, t.id())) {
                if (!r.placed() || !r.hasTrail() || !r.camp().dim().equals(t.totem().dim())) continue;
                for (ServerPlayer p : TribeTools.side(server, t)) if (p.level() == level) paint(level, t, r, p.blockPosition());
            }
        }
    }

    /** Wears grass down to a path along a trail near {@code by}. Only wild grass: never at either camp or on another's land. Returns blocks worn. */
    static int paint(ServerLevel level, Tribe t, RivalTribe r, BlockPos by) {
        double ax = t.totem().x() + 0.5, az = t.totem().z() + 0.5, bx = r.camp().x() + 0.5, bz = r.camp().z() + 0.5;
        Trail trail = new Trail(ax, az, bx, bz, r.seed());
        int worn = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = by.getX() - PAINT_REACH; x <= by.getX() + PAINT_REACH; x++)
            for (int z = by.getZ() - PAINT_REACH; z <= by.getZ() + PAINT_REACH; z++) {
                if (trail.wear(x + 0.5, z + 0.5) < WORN || Math.hypot(x + 0.5 - ax, z + 0.5 - az) < CLEAR_OF_CAMPS || Math.hypot(x + 0.5 - bx, z + 0.5 - bz) < CLEAR_OF_CAMPS) continue;
                at.set(x, by.getY(), z);
                if (!level.isLoaded(at)) continue;
                at.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
                if (!level.getBlockState(at).is(Blocks.GRASS_BLOCK)) continue;
                BlockState over = level.getBlockState(at.above());
                if (!over.isAir() && !(over.canBeReplaced() && over.getFluidState().isEmpty())) continue;
                if (dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at).isPresent()
                        || Rivals.reservedBy(level.getServer(), dev.primordia.core.claim.ChunkRef.ofBlock(t.totem().dim(), x, z)).isPresent()) continue;
                if (!over.isAir()) level.removeBlock(at.above(), false);
                level.setBlockAndUpdate(at, Blocks.DIRT_PATH.defaultBlockState());
                worn++;
            }
        return worn;
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    public static boolean forTestsBegin(ServerLevel level, UUID rival, CreatureEntity kin) {
        return begin(level, RivalSavedData.get(level.getServer()).get(rival).orElseThrow(), kin);
    }

    public static Optional<CreatureEntity> forTestsChampion(UUID rival) { return Optional.ofNullable(BOUTS.get().get(rival)).map(b -> b.champion); }

    public static Optional<CreatureEntity> forTestsBeast(UUID rival) { return Optional.ofNullable(BEASTS.get().get(rival)).map(Beast::body); }

    public static void forTestsTick(MinecraftServer server) { tick(server); }

    public static boolean forTestsAccept(MinecraftServer server, UUID rival) {
        return accept(server, RivalSavedData.get(server).get(rival).orElseThrow());
    }

    public static boolean forTestsMet(MinecraftServer server, UUID rival) { return met(server, rival); }

    public static int forTestsPaint(ServerLevel level, Tribe t, RivalTribe r, BlockPos by) { return paint(level, t, r, by); }

    /** Cleared between game tests. */
    public static void reset() {
        for (Bout b : List.copyOf(BOUTS.get().values())) end(b);
        for (Beast b : BEASTS.get().values()) poof(b.body);
        ASKED.get().clear();
        DARED.get().clear();
        BEASTS.get().clear();
        hurry(Set.of());
        NEXT_BEAST.get().clear();
        OFFERED.get().clear();
        VISITING.get().clear();
    }
}

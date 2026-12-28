package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.CampModels;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.war.LordSiegeRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What is seen of a siege by rival lords ({@link LordSieges}, docs/sieges.md, "What you see of it"): their tents before the gate, the engines that go
 * up piece by piece, stones that fly at the wall, and an assault at the gate. It only shows what the siege's numbers say and changes none of them.
 * No block is placed and nothing is saved.
 */
public final class LordCamps {
    private LordCamps() {}

    /** How far before the gate a lord stands, and the middle of their tents, their engines and the fight. */
    private static final int POST = 14, TENTS = 32, ENGINES = 22, FIGHT = 3;
    /** How far aside each engine stands, the way to the gate left free. */
    private static final int[] ASIDE = {-9, 9, -17, 17};
    /** Where the rack with the ladders stands: so far before the gate, and so far aside. */
    private static final int[] RACK = {26, 5};
    /** From how near it is seen and heard of, and how far off it is put away. */
    private static final int SHOW = 96, HIDE = 128;
    private static final int LOOK = 10;
    /** The most who are seen in the assault on each side, and about the fire. */
    private static final int ATTACK = 14, DEFEND = 9, ABOUT = 5;
    /** The most of a side who are seen to fall in one round. */
    private static final int FALL = 2;

    private static final class Engine {
        final CampWork kind;
        final BlockPos at;
        final List<Display.BlockDisplay> parts = new ArrayList<>();
        /** How far it has rolled on towards the wall. */
        double rolled;

        Engine(CampWork kind, BlockPos at) {
            this.kind = kind;
            this.at = at;
        }
    }

    private static final class Shown {
        final ServerLevel level;
        final RivalCity city;
        /** The city of the lord who began it. */
        final UUID by;
        /** The foot of the gateway, and the way out of it. */
        final Vec3 gate;
        final Direction out;
        final int colour, theirs;
        final LordLadders ladders;
        /** The rack in the camp, with the ladders it has when nobody storms. */
        @Nullable
        Engine rack;
        final List<Display.BlockDisplay> tents = new ArrayList<>();
        int stage;
        final List<Engine> engines = new ArrayList<>();
        final List<CreatureEntity> about = new ArrayList<>(), attackers = new ArrayList<>(), defenders = new ArrayList<>();
        final ServerBossEvent bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
        int many, defend;
        boolean taken;
        /** Looks since the siege was over. */
        int over;

        Shown(ServerLevel level, RivalCity city, UUID by, Vec3 gate, Direction out, int colour, int theirs, SiegeRules.Gate side) {
            this.level = level;
            this.city = city;
            this.by = by;
            this.gate = gate;
            this.out = out;
            this.colour = colour;
            this.theirs = theirs;
            Sieges.Geo g = Sieges.Geo.of(level.getServer(), city);
            ladders = new LordLadders(level, g, side, dev.primordia.core.civ.CityBuilder.stoneWall(dev.primordia.neoforge.civ.rival.RivalCityWorld.kit(level, city), city.size()), Vec3.atBottomCenterOf(ground(RACK[0] - 2, RACK[1])));
        }

        /** The ground so far before the gate and so far aside. */
        BlockPos ground(double before, double aside) {
            Direction side = out.getClockWise();
            return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(gate.x + out.getStepX() * before + side.getStepX() * aside, 0, gate.z + out.getStepZ() * before + side.getStepZ() * aside));
        }

        /** Whether something can stand there: dry, and not far above or below the gate. */
        boolean stands(BlockPos at) {
            return level.getFluidState(at.below()).isEmpty() && Math.abs(at.getY() - gate.y) <= 12;
        }

        List<CreatureEntity> bodies() {
            List<CreatureEntity> all = new ArrayList<>(about);
            all.addAll(attackers);
            all.addAll(defenders);
            all.addAll(ladders.wall());
            return all;
        }
    }

    private static final ServerScoped<Map<UUID, Shown>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: set up again from the siege

    public static void register() {
        WorldClock.every(LOOK, LordCamps::tick);
        WorldClock.every(1, server -> SHOWN.get().values().forEach(s -> {
            roll(s);
            s.ladders.tick();
        }));
        // They fight for show: who falls is what the siege says.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && !Armies.lies(c) && SHOWN.get().values().stream().anyMatch(s -> s.about.contains(c) || s.attackers.contains(c) || s.defenders.contains(c) || s.ladders.guards.containsValue(c)))
                e.setCanceled(true);
        });

    }

    /** Where a lord who besieges a city stands: before the gate that is nearest to them. */
    static double[] post(MinecraftServer server, RivalCity c, double x, double z) {
        return Gateway.outside(server, c, x, z, POST);
    }

    // ---- what the siege says ----------------------------------------------------------------------------------------

    /** A round of the assault is over, in which so many fell of {@code many} and {@code defend}. */
    static void fell(UUID city, LordSiegeRules.Round r, int many, int defend) {
        Shown s = SHOWN.get().get(city);
        if (s == null) return;
        s.many = many - r.attackers();
        s.defend = defend - r.defenders();
        if (r.attackers() >= r.defenders()) s.ladders.lost();
        fall(s, s.attackers, Math.min(FALL, r.attackers()));
        fall(s, s.defenders, s.defend == 0 ? s.defenders.size() : Math.min(FALL, r.defenders()));
    }

    /** So many of those nearest to the gate fall. */
    private static void fall(Shown s, List<CreatureEntity> side, int n) {
        side.removeIf(Entity::isRemoved);
        side.sort(Comparator.comparingDouble(c -> c.distanceToSqr(s.gate)));
        for (int i = 0; i < n && !side.isEmpty() && side.getFirst().distanceToSqr(s.gate) < 14 * 14; i++) Armies.dies(side.removeFirst());
    }

    /** The city is theirs: they go in. */
    static void taken(UUID city) {
        Shown s = SHOWN.get().get(city);
        if (s != null) s.taken = true;
    }

    /** Its catapults throw so many stones. */
    static void fires(UUID city, int stones) {
        Shown s = SHOWN.get().get(city);
        if (s == null) return;
        List<Engine> all = s.engines.stream().filter(e -> e.kind == CampWork.CATAPULT && e.parts.size() == CampModels.of(e.kind).size()).toList();
        for (int i = 0; i < Math.min(stones, all.size()); i++) {
            Vec3 from = Vec3.atBottomCenterOf(all.get(i).at).add(0, 3, 0);
            double aside = (s.level.getRandom().nextBoolean() ? 1 : -1) * (6 + s.level.getRandom().nextInt(6));
            Direction side = s.out.getClockWise();
            Vehicles.launchStone(s.level, from, s.gate.add(side.getStepX() * aside, 3 + s.level.getRandom().nextInt(4), side.getStepZ() * aside));
        }
    }

    // ---- each look --------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        List<LordSieges.Camp> camps = LordSieges.all(server);
        for (LordSieges.Camp camp : camps) if (!SHOWN.get().containsKey(camp.city())) begin(server, camp);
        for (Map.Entry<UUID, Shown> e : List.copyOf(SHOWN.get().entrySet())) {
            Shown s = e.getValue();
            if (near(s) > HIDE || !s.level.isPositionEntityTicking(BlockPos.containing(s.gate))) {
                putAway(e.getKey());
                continue;
            }
            LordSieges.Camp camp = camps.stream().filter(c -> c.city().equals(e.getKey())).findFirst().orElse(null);
            if (camp == null) {
                if (packed(s)) putAway(e.getKey());
                continue;
            }
            List<Roamer> lords = Roamers.all(server).stream().filter(r -> r.lord() && r.purpose().same(Roamer.Goal.BESIEGE, camp.city())).toList();
            build(s, camp);
            about(s, lords);
            assault(server, s, lords, LordSieges.storm(camp.city()).orElse(null));
            bar(server, s, camp);
        }
    }

    private static double near(Shown s) {
        return s.level.players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> Sieges.flat(p.position(), s.gate)).min().orElse(Double.MAX_VALUE);
    }

    private static void begin(MinecraftServer server, LordSieges.Camp camp) {
        RivalCity c = RivalCityData.get(server).get(camp.city()).orElse(null), by = RivalCityData.get(server).get(camp.by()).orElse(null);
        ServerLevel level = c == null ? null : RivalCities.level(server, c.dim()).orElse(null);
        if (level == null || by == null || !c.placed() || level.players().stream().noneMatch(p -> !p.isSpectator() && c.distanceTo(p.getBlockX(), p.getBlockZ()) <= c.reach() + SHOW)) return;
        Roamer lord = Roamers.all(server).stream().filter(r -> r.lord() && r.purpose().same(Roamer.Goal.BESIEGE, c.id())).findFirst().orElse(null);
        if (lord == null) return;
        SiegeRules.Gate gate = Gateway.nearest(server, c, lord.x(), lord.z());
        Shown s = new Shown(level, c, by.id(), Gateway.face(c, Sieges.Geo.of(server, c), gate, 0), Direction.getNearest(gate.dx, 0, gate.dz), Civilizations.colour(server, by), Civilizations.colour(server, c), gate);
        if (near(s) > SHOW || !level.isPositionEntityTicking(BlockPos.containing(s.gate)) || !level.isPositionEntityTicking(s.ground(TENTS + 6, 0))) return;
        SHOWN.get().put(c.id(), s);
    }

    /** Tents and engines as far as the camp has them. */
    private static void build(Shown s, LordSieges.Camp camp) {
        double done = camp.takes() == 0 ? 1 : (double) camp.work() / camp.takes();
        int want = camp.built() > 0 ? CampModels.TENTS.size() : 1 + (int) (done * (CampModels.TENTS.size() - 1));
        while (s.stage < want) {
            int[] at = CampModels.TENTS.get(s.stage);
            BlockPos on = s.ground(TENTS + at[0], at[1]);
            if (s.stands(on)) {
                if (s.stage == 0) Hideouts.fire(s.level, s.tents, on);
                else Hideouts.tent(s.level, s.tents, on, at[1] == 0 ? s.out.getOpposite() : at[1] > 0 ? s.out.getCounterClockWise() : s.out.getClockWise());
            }
            s.stage++;
        }
        if (s.rack == null && s.stage > 1) s.rack = new Engine(CampWork.LADDERS, s.ground(RACK[0], RACK[1]));
        if (s.rack != null && s.stands(s.rack.at) && s.rack.parts.size() < CampModels.of(CampWork.LADDERS).size()) {
            Display.BlockDisplay d = part(s, s.rack, CampModels.of(CampWork.LADDERS).get(s.rack.parts.size()));
            if (d != null) s.rack.parts.add(d);
        }
        for (int i = 0; i < camp.plan().size() && i < camp.built(); i++) {
            if (s.engines.size() <= i) s.engines.add(new Engine(camp.plan().get(i), s.ground(ENGINES, ASIDE[i % ASIDE.length])));
            Engine e = s.engines.get(i);
            List<CampModels.Part> all = CampModels.of(e.kind);
            int parts = i < camp.built() - 1 ? all.size() : (int) (done * all.size());
            if (!s.stands(e.at) || e.parts.size() >= parts) continue;
            while (e.parts.size() < parts) {
                Display.BlockDisplay d = part(s, e, all.get(e.parts.size()));
                if (d == null) break;
                e.parts.add(d);
            }
            s.level.playSound(null, e.at, net.minecraft.sounds.SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1, 0.8f);
        }
    }

    /** One piece of an engine, whose front looks at the gate. */
    @Nullable
    private static Display.BlockDisplay part(Shown s, Engine e, CampModels.Part p) {
        Direction on = s.out.getOpposite();
        return CampFrames.part(s.level, Vec3.atBottomCenterOf(e.at).add(on.getStepX() * e.rolled, 0, on.getStepZ() * e.rolled), on.getStepX(), on.getStepZ(), p);
    }

    /** In an assault the ram and the tower roll up to the wall beside the gate; they roll back when it is over. */
    private static void roll(Shown s) {
        boolean on = s.over == 0 && LordSieges.storm(s.city.id()).isPresent();
        for (Engine e : s.engines) {
            if (e.kind == CampWork.CATAPULT || e.parts.isEmpty()) continue;
            double to = on ? ENGINES - 5 : 0, step = Math.clamp(to - e.rolled, -0.06, 0.06);
            if (Math.abs(step) < 1e-6) continue;
            Direction way = s.out.getOpposite();
            double was = height(s, e);
            e.rolled += step;
            double up = height(s, e) - was;
            for (Display.BlockDisplay d : e.parts) d.teleportTo(d.getX() + way.getStepX() * step, d.getY() + up, d.getZ() + way.getStepZ() * step);
            if (s.level.getGameTime() % 40 == 0) s.level.playSound(null, e.parts.getFirst().blockPosition(), PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 1.2f, 0.8f);
        }
    }

    /** How high the ground is under an engine, evened out between one block and the next. */
    private static double height(Shown s, Engine e) {
        double at = Math.floor(e.rolled), part = e.rolled - at;
        double aside = s.out.getClockWise().getStepX() * (e.at.getX() + 0.5 - s.gate.x) + s.out.getClockWise().getStepZ() * (e.at.getZ() + 0.5 - s.gate.z);
        return s.ground(ENGINES - at, aside).getY() * (1 - part) + s.ground(ENGINES - at - 1, aside).getY() * part;
    }

    // ---- who is there -----------------------------------------------------------------------------------------------

    @Nullable
    private static CreatureEntity body(Shown s, UUID side, Squad squad, int colour, BlockPos at) {
        Genome body = SpeciesRegistry.get(s.level.getServer()).find(squad.species()).map(x -> x.body()).orElse(null);
        CreatureEntity c = body == null ? null : Armies.fighter(s.level, side, squad, body, colour).orElse(null);
        if (c == null) return null;
        Armies.set(s.level, c, at.below());
        if (!s.level.addFreshEntity(c)) {
            Armies.unmake(c);
            return null;
        }
        c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
        return c;
    }

    private static Optional<Squad> best(List<Roamer> lords, int i) {
        List<Squad> all = lords.stream().flatMap(r -> r.roster().stacks().stream()).sorted(Comparator.comparing(Squad::rank).reversed()).toList();
        return all.isEmpty() ? Optional.empty() : Optional.of(all.get(i % all.size()));
    }

    /** A few of them sit about the fire, or stand by the engine that is being built. */
    private static void about(Shown s, List<Roamer> lords) {
        s.about.removeIf(Entity::isRemoved);
        while (s.about.size() < ABOUT) {
            int i = s.about.size();
            double turn = i * Math.PI * 2 / ABOUT;
            Squad who = best(lords, i).orElse(null);
            CreatureEntity c = who == null ? null : body(s, s.by, who, s.colour, s.ground(TENTS + Math.cos(turn) * 3, Math.sin(turn) * 3));
            if (c == null) return;
            s.about.add(c);
        }
        Engine now = s.engines.stream().filter(e -> !e.parts.isEmpty() && e.parts.size() < CampModels.of(e.kind).size()).findFirst().orElse(null);
        for (int i = 0; i < s.about.size(); i++) {
            CreatureEntity c = s.about.get(i);
            c.setTarget(null);
            double turn = i * Math.PI * 2 / ABOUT;
            boolean works = now != null && i % 2 == 0;
            BlockPos to = works ? now.at.offset((int) Math.round(Math.cos(turn) * 3), 0, (int) Math.round(Math.sin(turn) * 3)) : s.ground(TENTS + Math.cos(turn) * 3, Math.sin(turn) * 3);
            go(c, Vec3.atBottomCenterOf(to), 2, 1);
            if (!works || c.distanceToSqr(Vec3.atBottomCenterOf(to)) > 9) continue;
            c.getLookControl().setLookAt(now.at.getX() + 0.5, now.at.getY() + 1, now.at.getZ() + 0.5);
            if (s.level.getRandom().nextInt(3) == 0) {
                c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                s.level.playSound(null, now.at, net.minecraft.sounds.SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1, 1);
            }
        }
    }

    private static void go(CreatureEntity c, Vec3 to, double near, double speed) {
        c.restrictTo(BlockPos.containing(to), 3);
        if (Sieges.flat(c.position(), to) <= near) {
            c.getNavigation().stop();
            return;
        }
        BlockPos on = c.getNavigation().getTargetPos();
        if (on == null || c.getNavigation().isDone() || on.distToCenterSqr(to) > 4) c.getNavigation().moveTo(to.x, to.y, to.z, speed);
    }

    /** They run at the gate, and the garrison meets them in it. Once it is over each side goes back where it came from. */
    private static void assault(MinecraftServer server, Shown s, List<Roamer> lords, @Nullable LordSieges.Storm storm) {
        s.attackers.removeIf(Entity::isRemoved);
        s.defenders.removeIf(Entity::isRemoved);
        if (storm == null) {
            if (s.many > 0) s.ladders.over(s.taken);
            s.many = s.defend = 0;
            home(s, s.attackers, TENTS);
            home(s, s.defenders, -6);
            return;
        }
        if (s.many == 0) {
            s.many = storm.many();
            s.defend = storm.troops() + storm.militia();
            s.level.playSound(null, BlockPos.containing(s.gate), net.minecraft.sounds.SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 48, 1);
        }
        for (int i = 0; i < 2 && s.attackers.size() < Math.min(ATTACK, s.many); i++) {
            int k = s.level.getRandom().nextInt(64);
            CreatureEntity c = best(lords, k).map(q -> body(s, s.by, q, s.colour, s.ground(TENTS - 6, k % 9 - 4))).orElse(null);
            if (c == null) break;
            s.attackers.add(c);
        }
        List<Squad> garrison = CityTroops.defenders(server, s.city, DEFEND);
        if (s.defenders.size() < Math.min(DEFEND, s.defend) && !garrison.isEmpty()) {
            BlockPos in = BlockPos.containing(s.gate.add(s.out.getStepX() * -4, 0, s.out.getStepZ() * -4));
            CreatureEntity c = body(s, s.city.id(), garrison.get(s.defenders.size() % garrison.size()), s.theirs, in);
            if (c != null) s.defenders.add(c);
        }
        s.ladders.look(s.attackers, top -> {
            CreatureEntity c = garrison.isEmpty() ? null : body(s, s.city.id(), garrison.getFirst(), s.theirs, BlockPos.containing(top));
            if (c != null) c.teleportTo(top.x, top.y, top.z);
            return c;
        });
        List<CreatureEntity> free = s.attackers.stream().filter(c -> !s.ladders.busy(c)).toList();
        fight(s, free, s.defenders, FIGHT);
        fight(s, s.defenders, free, 0);
    }

    private static void fight(Shown s, List<CreatureEntity> side, List<CreatureEntity> foes, double before) {
        for (CreatureEntity c : side) {
            CreatureEntity foe = foes.stream().filter(f -> f.isAlive() && f.distanceTo(c) <= 9).min(Comparator.comparingDouble(f -> f.distanceToSqr(c))).orElse(null);
            c.clearRestriction();
            c.setTarget(foe);
            if (foe == null) go(c, spot(s, c, before), 1.5, 1.2);
        }
    }

    /** A place of its own in the gateway. */
    private static Vec3 spot(Shown s, CreatureEntity c, double before) {
        double aside = Math.floorMod(c.getId(), 3) - 1;
        Direction side = s.out.getClockWise();
        return s.gate.add(s.out.getStepX() * before + side.getStepX() * aside, 0, s.out.getStepZ() * before + side.getStepZ() * aside);
    }

    private static void home(Shown s, List<CreatureEntity> side, double before) {
        for (CreatureEntity c : List.copyOf(side)) {
            c.setTarget(null);
            Vec3 to = before > 0 ? Vec3.atBottomCenterOf(s.ground(before, 0)) : spot(s, c, before);
            go(c, to, 1, 1.2);
            if (Sieges.flat(c.position(), to) > 4 && c.tickCount < 20 * 120) continue;
            side.remove(c);
            Armies.unmake(c);
        }
    }

    // ---- when it is over --------------------------------------------------------------------------------------------

    /** The camp is taken down, a piece at a time, and its people go. Returns whether nothing is left. */
    private static boolean packed(Shown s) {
        if (s.over++ == 0) {
            s.bar.removeAllPlayers();
            s.ladders.over(s.taken);
        }
        home(s, s.attackers, s.taken ? -6 : TENTS + 12);
        home(s, s.defenders, -6);
        if (s.over < 6) return false;
        for (Engine e : s.engines) if (!e.parts.isEmpty()) {
            for (int i = 0; i < 2 && !e.parts.isEmpty(); i++) e.parts.removeLast().discard();
            return false;
        }
        if (s.rack != null) s.rack.parts.forEach(Entity::discard);
        s.rack = null;
        for (int i = 0; i < 4 && !s.tents.isEmpty(); i++) s.tents.removeLast().discard();
        if (!s.tents.isEmpty()) return false;
        home(s, s.about, s.taken ? -6 : TENTS + 24);
        return s.bodies().isEmpty();
    }

    private static void putAway(UUID city) {
        Shown s = SHOWN.get().remove(city);
        if (s == null) return;
        s.bar.removeAllPlayers();
        s.tents.forEach(Entity::discard);
        s.engines.forEach(e -> e.parts.forEach(Entity::discard));
        if (s.rack != null) s.rack.parts.forEach(Entity::discard);
        s.ladders.over(false);
        s.bodies().forEach(Armies::unmake);
    }

    // ---- what it says -----------------------------------------------------------------------------------------------

    /** Whoever is near reads how far the siege is, over their screen. */
    private static void bar(MinecraftServer server, Shown s, LordSieges.Camp camp) {
        for (ServerPlayer p : List.copyOf(s.bar.getPlayers())) if (p.level() != s.level || Sieges.flat(p.position(), s.gate) > HIDE) s.bar.removePlayer(p);
        for (ServerPlayer p : s.level.players()) if (Sieges.flat(p.position(), s.gate) <= SHOW) s.bar.addPlayer(p);
        String name = s.city.name();
        if (s.many > 0) {
            s.bar.setName(Notify.text("civ.lord_siege.bar.storm", name, s.many, s.defend));
            s.bar.setProgress((float) s.many / Math.max(1, s.many + s.defend));
            return;
        }
        boolean ready = camp.takes() == 0;
        s.bar.setName(ready ? Notify.text("civ.lord_siege.bar.ready", name) : camp.built() == 0 ? Notify.text("civ.lord_siege.bar.camp", name)
                : Notify.text("civ.lord_siege.bar." + camp.plan().get(camp.built() - 1).id, name));
        s.bar.setProgress(ready ? 1 : Math.min(1, (float) camp.work() / camp.takes()));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** What is seen of a siege: pieces of tents, pieces of engines, those about the fire, attackers, defenders, players who read of it, and those who fight somebody. */
    record Seen(int tents, int engines, int about, int attackers, int defenders, int readers, int fighting) {}

    /** How many ladders of an assault are to be seen, and how many people on them or on the wall. */
    static int[] forTestsLadders(UUID city) {
        Shown s = SHOWN.get().get(city);
        return s == null ? new int[2] : s.ladders.seen();
    }

    static Seen forTestsSeen(UUID city) {
        Shown s = SHOWN.get().get(city);
        return s == null ? new Seen(0, 0, 0, 0, 0, 0, 0) : new Seen(s.tents.size(), s.engines.stream().mapToInt(e -> e.parts.size()).sum(), s.about.size(), s.attackers.size(), s.defenders.size(), s.bar.getPlayers().size(),
                (int) s.bodies().stream().filter(c -> c.getTarget() != null).count());
    }
}

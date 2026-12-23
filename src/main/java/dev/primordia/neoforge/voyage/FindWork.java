package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.FindTasks;
import dev.primordia.core.voyage.FindTasks.Task;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The small tasks at a planet's quieter finds ({@link FindTasks}): what keeps a find's chest shut, and how a team opens
 * it. One is under way for a team at a find from when its chest is first tried, or its first piece or its start is come
 * upon, until it is done or the team has been gone a while. It is kept in memory: after a restart it begins again. It
 * changes no block. The things to pick up are display entities, and those and the creatures are never saved with a task.
 */
public final class FindWork {
    private FindWork() {}

    static void register() {
        WorldClock.every(20, FindWork::second);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // What a task put out before a restart is nobody's now.
            CompoundTag t = e.getEntity().getPersistentData();
            if (!e.getLevel().isClientSide && t.contains(OF) && (!going.get().containsKey(t.getString(OF)) || e.loadedFromDisk() && !(e.getEntity() instanceof CreatureEntity))) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0 && e.getSource().getEntity() != null && e.getSource().getEntity() != p) knocked(p);
        });
    }

    /** Marks what a task put out, by the task's key. */
    private static final String OF = "primordia_find_task";

    /** A team at a find's task. */
    private static final class Going {
        final UUID team;
        final PlanetLevel level;
        final String planet;
        final int find;
        final Site site;
        final Task task;
        /** Pieces come upon, by number. */
        final Set<Integer> got = new java.util.HashSet<>();
        final List<CreatureEntity> foes = new ArrayList<>();
        final Map<Integer, Entity> shown = new HashMap<>();
        @Nullable UUID carrier;
        /** Where a dropped load lies, or null while it is where it was found or on someone's back. */
        @Nullable BlockPos load;
        int seconds, away, rest;
        boolean begun;

        Going(UUID team, PlanetLevel level, String planet, int find, Site site) {
            this.team = team;
            this.level = level;
            this.planet = planet;
            this.find = find;
            this.site = site;
            this.task = FindTasks.of(site.kind());
        }

        String key() {
            return FindWork.key(planet, find, team);
        }

        /** The creatures it put out that are still against the team. One whose chunk sleeps is: it hasn't been beaten. */
        List<CreatureEntity> against() {
            foes.replaceAll(c -> c.isRemoved() && level.getEntity(c.getUUID()) instanceof CreatureEntity again ? again : c);
            return foes.stream().filter(c -> !c.isDeadOrDying() && c.getRemovalReason() != Entity.RemovalReason.KILLED && c.getRemovalReason() != Entity.RemovalReason.DISCARDED
                    && !c.isKnockedOut() && c.getOwnerUUID() == null).toList();
        }
    }

    private static final ServerScoped<Map<String, Going>> going = ServerScoped.of(HashMap::new); // memory-only: a restart begins a task again

    private static String key(String planet, int find, UUID team) {
        return planet + "#" + find + "#" + team;
    }

    static boolean done(ServerPlayer p, String planet, int find) {
        Set<String> firsts = PlanetLife.firsts(p, planet);
        // Whoever emptied it before there were tasks has nothing left to do here.
        return firsts.contains(FindTasks.DONE + find) || firsts.contains(dev.primordia.core.voyage.FindRules.LOOT + find);
    }

    /** What a task tells its team, each a line of the find's own. */
    private enum Say { ASK, GOT, GO, COUNT, LATE, WAY, DONE }

    private static String line(Site s, Say what) {
        return "voyage.find.task." + s.kind().id() + "." + what.name().toLowerCase(java.util.Locale.ROOT);
    }

    // ---- the chest ------------------------------------------------------------------------------------------------

    /** Whether a find's chest opens for a player. If not, they are told what it wants, and the task is on. */
    static boolean opens(ServerPlayer p, Finds.Here h, BlockPos chest) {
        Task task = FindTasks.of(h.site().kind());
        if (task == Task.NONE || done(p, h.planetId(), h.find())) return true;
        UUID team = Finds.team(p);
        Going g = going.get().computeIfAbsent(key(h.planetId(), h.find(), team), k -> new Going(team, h.level(), h.planetId(), h.find(), h.site()));
        g.away = 0;
        if (task == Task.CARRY || task == Task.HAUL) {
            if (g.carrier == null && g.load == null) take(p, g);
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.find.task.taken");
            return false;
        }
        if (task == Task.BEAST && !g.begun) {
            foes(g, chest, 1, StageGoals.Rank.ALPHA, p);
            h.level().playSound(null, chest, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1f, 0.7f);
        }
        if (task == Task.RUN && g.begun) { // here in time, and quicker on the chest than the count
            done(g, p);
            return true;
        }
        if (task != Task.RUN) g.begun = true;
        Notify.alert(p, Notify.text(line(h.site(), Say.ASK), task == Task.RUN ? FindTasks.RUN : FindTasks.HOLD));
        show(g, players(g));
        return false;
    }

    // ---- once a second --------------------------------------------------------------------------------------------

    private static List<ServerPlayer> players(Going g) {
        return g.level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && Finds.team(p).equals(g.team)).toList();
    }

    private static double flat(Entity e, int x, int z) {
        return Math.hypot(x + 0.5 - e.getX(), z + 0.5 - e.getZ());
    }

    private static BlockPos ground(PlanetLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    static void second(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.level() instanceof PlanetLevel level && !p.isSpectator() && p.isAlive()) come(p, level);
        for (Going g : List.copyOf(going.get().values())) {
            List<ServerPlayer> team = players(g);
            // A carrier may take a load right across the planet; everyone else has gone once they are well away.
            boolean by = team.stream().anyMatch(p -> p.getUUID().equals(g.carrier) || flat(p, g.site.x(), g.site.z()) <= g.site.kind().radius + FindTasks.WITH || g.load != null && flat(p, g.load.getX(), g.load.getZ()) <= FindTasks.WITH);
            g.away = by ? 0 : g.away + 1;
            if (g.away > FindTasks.PATIENCE) {
                end(g);
                continue;
            }
            if (!by) continue;
            switch (g.task) {
                case HOLD -> hold(g, team);
                case BEAST -> beast(g, team);
                case PIECES -> pieces(g, team);
                case RUN -> run(g, team);
                case CARRY, HAUL -> carry(g, team);
                case NONE -> end(g);
            }
        }
    }

    /** A player near a piece, or at the start of a run, begins the task without having tried the chest; a hull under the sea gives back their breath. */
    private static void come(ServerPlayer p, PlanetLevel level) {
        List<Site> sites = level.recipe().sites();
        for (int i = 0; i < sites.size(); i++) {
            Site s = sites.get(i);
            double far = flat(p, s.x(), s.z());
            if (far > s.kind().radius + 40) continue;
            if (s.kind() == Site.Kind.DOCK && p.isUnderWater()) {
                int[] c = Finds.place(s, SiteShapes.Role.CHEST);
                if (c != null && flat(p, s.x() + c[0], s.z() + c[2]) <= 5) {
                    p.setAirSupply(p.getMaxAirSupply());
                    level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, p.getX(), p.getY() + 1, p.getZ(), 8, 0.4, 0.4, 0.4, 0.02);
                }
            }
            Task t = FindTasks.of(s.kind());
            if (t != Task.PIECES && t != Task.RUN) continue;
            String planet = Planets.dim(level);
            UUID team = Finds.team(p);
            if (going.get().containsKey(key(planet, i, team)) || done(p, planet, i)) continue;
            boolean at = t == Task.PIECES ? FindTasks.spots(s).stream().anyMatch(o -> flat(p, o[0], o[1]) <= 24) : flat(p, FindTasks.start(s)[0], FindTasks.start(s)[1]) <= 10;
            if (at) going.get().put(key(planet, i, team), new Going(team, level, planet, i, s));
        }
    }

    /** The stones: stand among them till they wake. The count waits while nobody does. */
    private static void hold(Going g, List<ServerPlayer> team) {
        List<ServerPlayer> in = team.stream().filter(p -> flat(p, g.site.x(), g.site.z()) <= FindTasks.HOLD_WITHIN).toList();
        if (in.isEmpty()) return;
        g.seconds++;
        BlockPos mid = ground(g.level, g.site.x(), g.site.z());
        if (FindTasks.wave(g.seconds)) {
            foes(g, mid, FindTasks.WAVE, null, in.getFirst());
            g.level.playSound(null, mid, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.6f, 1.6f);
        }
        hunt(g, in);
        g.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5, mid.getY() + 1, mid.getZ() + 0.5, 3 + g.seconds, 4, 0.5, 4, 0.02);
        if (g.seconds >= FindTasks.HOLD) done(g, in.getFirst());
        else for (ServerPlayer p : in) Notify.bar(p, Notify.Tone.HINT, line(g.site, Say.COUNT), FindTasks.HOLD - g.seconds);
    }

    private static void beast(Going g, List<ServerPlayer> team) {
        if (!g.begun) return;
        // It never goes far from what it sleeps by.
        for (CreatureEntity c : g.against()) if (!c.isRemoved() && flat(c, g.site.x(), g.site.z()) > g.site.kind().radius + 16) {
            BlockPos in = ground(g.level, g.site.x(), g.site.z());
            c.teleportTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5);
        }
        hunt(g, team);
        if (g.against().isEmpty()) nearest(g, team).ifPresent(p -> done(g, p));
    }

    private static java.util.Optional<ServerPlayer> nearest(Going g, List<ServerPlayer> team) {
        return team.stream().min(java.util.Comparator.comparingDouble(p -> flat(p, g.site.x(), g.site.z())));
    }

    private static void pieces(Going g, List<ServerPlayer> team) {
        List<int[]> spots = FindTasks.spots(g.site);
        show(g, team);
        for (int i = 0; i < spots.size(); i++) {
            if (g.got.contains(i)) continue;
            BlockPos at = piece(g, spots.get(i));
            for (ServerPlayer p : team) {
                if (flat(p, at.getX(), at.getZ()) > FindTasks.AT || Math.abs(p.getY() - at.getY()) > FindTasks.HIGH) continue;
                g.got.add(i);
                hide(g, i);
                g.level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.8f + 0.2f * g.got.size());
                g.level.sendParticles(ParticleTypes.GLOW, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 20, 0.4, 0.5, 0.4, 0.05);
                if (g.got.size() >= spots.size()) {
                    done(g, p);
                    return;
                }
                for (ServerPlayer o : team) Notify.alert(o, Notify.text(line(g.site, Say.GOT), g.got.size(), spots.size()));
                break;
            }
        }
    }

    /** Where a piece lies: on the ground, or on the bones' own floor under the ribs. */
    private static BlockPos piece(Going g, int[] at) {
        if (g.site.kind() != Site.Kind.BONES) return ground(g.level, at[0], at[1]);
        return new BlockPos(at[0], foot(g, at), at[1]);
    }

    /** The first open block over the ground at a spot that has bones over it. */
    private static int foot(Going g, int[] at) {
        int y = g.level.getChunkSource().getGenerator().getBaseHeight(at[0], at[1], Heightmap.Types.OCEAN_FLOOR_WG, g.level, g.level.getChunkSource().randomState());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(at[0], y, at[1]);
        while (!g.level.getBlockState(pos).isAir() && pos.getY() < y + 6) pos.move(0, 1, 0);
        return pos.getY();
    }

    private static void run(Going g, List<ServerPlayer> team) {
        int[] start = FindTasks.start(g.site), c = Finds.place(g.site, SiteShapes.Role.CHEST);
        if (c == null) return;
        if (!g.begun) {
            light(g.level, ground(g.level, start[0], start[1]));
            for (ServerPlayer p : team) if (flat(p, start[0], start[1]) <= FindTasks.AT + 1) {
                g.begun = true;
                g.seconds = 0;
                for (ServerPlayer o : team) Notify.alert(o, Notify.text(line(g.site, Say.GO), FindTasks.RUN));
                g.level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.5f);
                return;
            }
            return;
        }
        g.seconds++;
        for (ServerPlayer p : team) if (flat(p, g.site.x() + c[0], g.site.z() + c[2]) <= FindTasks.AT + 1) {
            done(g, p);
            return;
        }
        int left = FindTasks.RUN - g.seconds;
        if (left <= 0) {
            g.begun = false;
            for (ServerPlayer p : team) Notify.alert(p, Notify.text(line(g.site, Say.LATE)));
            return;
        }
        for (ServerPlayer p : team) {
            Notify.bar(p, Notify.Tone.HINT, line(g.site, Say.COUNT), left);
            if (left <= 10) p.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.7f, 1f);
        }
    }

    // ---- a load ---------------------------------------------------------------------------------------------------

    private static void take(ServerPlayer p, Going g) {
        g.carrier = p.getUUID();
        g.load = null;
        g.begun = true;
        hide(g, 0);
        Notify.alert(p, Notify.text(line(g.site, Say.ASK)));
        g.level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1f, 0.8f);
    }

    /** A blow makes a carrier drop their load where they stand. */
    private static void knocked(ServerPlayer p) {
        for (Going g : going.get().values()) if (p.getUUID().equals(g.carrier) && p.level() == g.level) drop(g, p);
    }

    private static void drop(Going g, ServerPlayer p) {
        g.carrier = null;
        g.load = p.blockPosition();
        g.rest = 3;
        Notify.alert(p, Notify.text("voyage.find.task.dropped"));
    }

    private static void carry(Going g, List<ServerPlayer> team) {
        ServerPlayer has = g.carrier == null ? null : g.level.getServer().getPlayerList().getPlayer(g.carrier);
        if (g.carrier != null && (has == null || !team.contains(has))) { // they fell, left or logged out: it is back where it was found
            g.carrier = null;
            for (ServerPlayer p : team) Notify.bar(p, Notify.Tone.NOTE, "voyage.find.task.back");
            return;
        }
        if (g.load != null) {
            show(g, team);
            if (g.rest > 0) g.rest--;
            else for (ServerPlayer p : team) if (p.position().distanceTo(Vec3.atBottomCenterOf(g.load)) <= FindTasks.AT) {
                take(p, g);
                return;
            }
            return;
        }
        if (has == null) return;
        BlockPos to = home(has, g);
        double far = flat(has, to.getX(), to.getZ());
        boolean there = g.task == Task.HAUL ? far <= FindTasks.AT + 1 && g.level.canSeeSky(has.blockPosition().above()) : far <= FindTasks.HOME;
        if (there) {
            done(g, has);
            return;
        }
        has.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, true, false));
        g.level.sendParticles(ParticleTypes.GLOW, has.getX(), has.getY() + has.getBbHeight() + 0.4, has.getZ(), 4, 0.2, 0.1, 0.2, 0);
        Notify.bar(has, Notify.Tone.HINT, line(g.site, Say.WAY), (int) Math.round(far));
    }

    /** Where a carrier's load goes: a mine's mouth, or the nearest of their ship, their Landing Beacon and the landing pads. */
    private static BlockPos home(ServerPlayer p, Going g) {
        if (g.task == Task.HAUL) return ground(g.level, FindTasks.out(g.site)[0], FindTasks.out(g.site)[1]);
        List<BlockPos> to = new ArrayList<>();
        g.level.recipe().script().pads().forEach(pad -> to.add(new BlockPos(pad.x(), 0, pad.z())));
        Voyage.Data.get(p.server).beacon(p.getUUID(), g.planet).ifPresent(to::add);
        PlanetCompass.ship(p).ifPresent(to::add);
        return to.stream().min(java.util.Comparator.comparingDouble(b -> flat(p, b.getX(), b.getZ()))).orElse(new BlockPos(g.site.x(), 0, g.site.z()));
    }

    // ---- the end of it --------------------------------------------------------------------------------------------

    /** It is done, by this player: for them and everyone of their team near them or the find. */
    private static void done(Going g, ServerPlayer by) {
        Planet planet = g.level.planet();
        BlockPos chest = chest(g);
        for (ServerPlayer p : players(g)) {
            if (p != by && p.distanceTo(by) > FindTasks.WITH && flat(p, g.site.x(), g.site.z()) > FindTasks.WITH) continue;
            if (!Voyage.Data.get(p.server).addFirst(p.getUUID(), g.planet, FindTasks.DONE + g.find)) continue;
            Progression.giveDna(p, FindTasks.DNA, "a find's task on " + planet.name());
            Notify.Toast.of("planet_firsts").title("voyage.life.site." + g.site.kind().id()).detail(Notify.text(line(g.site, Say.DONE))).icon(icon(g.site.kind())).send(p);
            p.playNotifySound(PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.1f);
            // What was carried away is opened where it was brought: nobody walks back for it.
            if (g.task == Task.CARRY || g.task == Task.HAUL)
                Finds.takeShare(p, new Finds.Here(g.level, g.planet, planet, g.find, g.site), chest);
        }
        end(g);
    }

    private static BlockPos chest(Going g) {
        int[] c = Finds.place(g.site, SiteShapes.Role.CHEST);
        return c == null ? new BlockPos(g.site.x(), 0, g.site.z()) : new BlockPos(g.site.x() + c[0], 0, g.site.z() + c[2]);
    }

    /** Puts away all a task put out. */
    private static void end(Going g) {
        for (int i : List.copyOf(g.shown.keySet())) hide(g, i);
        List<CreatureEntity> left = g.against();
        for (CreatureEntity c : g.foes) {
            c.getPersistentData().remove(OF); // won over, or being won: it is theirs
            if (!left.contains(c) || c.isRemoved()) continue;
            g.level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + c.getBbHeight() / 2, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
            c.discard();
        }
        going.get().remove(g.key());
    }

    // ---- creatures ------------------------------------------------------------------------------------------------

    private static void foes(Going g, BlockPos round, int n, @Nullable StageGoals.Rank rank, ServerPlayer at) {
        for (int i = 0; i < n; i++) {
            Genome design = Finds.guardianDesign(g.level, g.find);
            CreatureEntity c = Primordia.CREATURE.get().create(g.level);
            if (c == null || design == null) return;
            c.setGenome(design);
            if (rank != null) c.setRank(rank);
            double a = g.level.getRandom().nextDouble() * Math.PI * 2, far = rank != null ? 5 : 14;
            BlockPos to = ground(g.level, round.getX() + (int) Math.round(Math.cos(a) * far), round.getZ() + (int) Math.round(Math.sin(a) * far));
            c.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, g.level.getRandom().nextFloat() * 360, 0);
            c.getPersistentData().putString(OF, g.key());
            c.setPersistenceRequired();
            LairSites.settle(g.level, c, to, round);
            g.level.addFreshEntity(c);
            c.setTarget(at);
            g.foes.add(c);
        }
    }

    private static void hunt(Going g, List<ServerPlayer> team) {
        for (CreatureEntity c : g.against()) if (!c.isRemoved() && (c.getTarget() == null || !c.getTarget().isAlive()))
            team.stream().min(java.util.Comparator.comparingDouble(c::distanceTo)).filter(p -> p.distanceTo(c) <= 32).ifPresent(c::setTarget);
    }

    // ---- what is shown --------------------------------------------------------------------------------------------

    private static Item icon(Site.Kind kind) {
        return switch (kind) {
            case VAULT -> Items.ECHO_SHARD;
            case WRECK -> Items.HEAVY_CORE;
            case PROBE -> Items.NETHER_STAR;
            case MINE -> Items.RAW_GOLD_BLOCK;
            case BONES -> Items.BONE;
            case CAUSEWAY -> Items.CLOCK;
            default -> Items.CHEST;
        };
    }

    private static void light(ServerLevel level, BlockPos at) {
        level.sendParticles(ParticleTypes.END_ROD, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, 6, 0.1, 1.2, 0.1, 0.01);
    }

    /** Stands up what is still to be picked up near any of the team, and takes away what nobody is near. */
    private static void show(Going g, List<ServerPlayer> team) {
        if (g.task == Task.PIECES) {
            List<int[]> spots = FindTasks.spots(g.site);
            for (int i = 0; i < spots.size(); i++) if (!g.got.contains(i)) show(g, team, i, piece(g, spots.get(i)));
        } else if (g.load != null) show(g, team, 0, g.load);
    }

    private static void show(Going g, List<ServerPlayer> team, int i, BlockPos at) {
        boolean near = team.stream().anyMatch(p -> flat(p, at.getX(), at.getZ()) <= 80);
        if (!near) {
            hide(g, i);
            return;
        }
        light(g.level, at);
        if (g.shown.containsKey(i) && !g.shown.get(i).isRemoved()) return;
        Entity e = EntityType.ITEM_DISPLAY.create(g.level);
        if (e == null) return;
        CompoundTag t = new CompoundTag();
        t.put("item", new ItemStack(icon(g.site.kind())).save(g.level.registryAccess()));
        t.putString("billboard", "vertical");
        t.putBoolean("Glowing", true);
        e.load(t);
        e.setUUID(UUID.randomUUID());
        e.moveTo(at.getX() + 0.5, at.getY() + 0.9, at.getZ() + 0.5, 0, 0);
        e.getPersistentData().putString(OF, g.key());
        if (g.level.addFreshEntity(e)) g.shown.put(i, e);
    }

    private static void hide(Going g, int i) {
        Entity e = g.shown.remove(i);
        if (e != null) e.discard();
    }

    /** What a player is after now, for their compass. */
    static List<PlanetCompass.Entry> marks(ServerPlayer p) {
        List<PlanetCompass.Entry> out = new ArrayList<>();
        UUID team = Finds.team(p);
        for (Going g : going.get().values()) {
            if (g.level != p.level() || !g.team.equals(team)) continue;
            List<BlockPos> to = new ArrayList<>();
            if (g.task == Task.PIECES) {
                List<int[]> spots = FindTasks.spots(g.site);
                for (int i = 0; i < spots.size(); i++) if (!g.got.contains(i)) to.add(new BlockPos(spots.get(i)[0], 0, spots.get(i)[1]));
            } else if (g.task == Task.RUN) to.add(g.begun ? chest(g) : new BlockPos(FindTasks.start(g.site)[0], 0, FindTasks.start(g.site)[1]));
            else if (g.load != null) to.add(g.load.atY(0));
            else if (p.getUUID().equals(g.carrier)) to.add(home(p, g).atY(0));
            for (BlockPos at : to) out.add(new PlanetCompass.Entry(Bearings.Mark.GOAL, "", at));
        }
        return out;
    }

    // ---- what the four that are open give besides ------------------------------------------------------------------

    /** A player has just taken their share of a find. */
    static void after(ServerPlayer p, Finds.Here h) {
        switch (h.site().kind()) {
            case TOWER -> {
                Finds.light(p.server, Finds.team(p), h.planetId());
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 45, 0, true, false, true));
                Notify.alert(p, Notify.text("voyage.find.after.tower"));
            }
            case WELL -> {
                Planets.ease(p, 1);
                Notify.alert(p, Notify.text("voyage.find.after.well"));
                mineral(p, h, 4);
            }
            case MINE -> mineral(p, h, 6);
            case IDOL -> Underfoot.point(p, h.level(), h.planetId());
            default -> {}
        }
    }

    private static void mineral(ServerPlayer p, Finds.Here h, int n) {
        Minerals.of(h.level()).ifPresent(m -> {
            ItemStack give = new ItemStack(Minerals.set(m).piece().get(), n);
            if (!p.getInventory().add(give)) p.drop(give, false);
        });
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static boolean forTestsOpens(ServerPlayer p, BlockPos chest) {
        return Finds.forTestsAt(p.level(), chest, SiteShapes.Role.CHEST).map(h -> opens(p, h, chest)).orElse(false);
    }

    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    public static boolean forTestsGoing(ServerPlayer p, String planet, int find) {
        return going.get().containsKey(key(planet, find, Finds.team(p)));
    }

    public static List<CreatureEntity> forTestsFoes(ServerPlayer p, String planet, int find) {
        Going g = going.get().get(key(planet, find, Finds.team(p)));
        return g == null ? List.of() : g.against();
    }

    public static void forTestsKnock(ServerPlayer p) {
        knocked(p);
    }
}

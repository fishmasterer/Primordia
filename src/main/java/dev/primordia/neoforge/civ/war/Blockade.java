package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.sounds.SoundEvents;
import dev.primordia.core.battle.Hour;
import dev.primordia.core.civ.war.Larder;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.WallCross;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;

import java.util.Comparator;
import java.util.UUID;

/** A siege camp while it stands (docs/sieges.md, "While you camp"): its catapults at work, the city shut in, and the garrison that comes out when the camp is weak. The rules are {@link BlockadeRules}. */
final class Blockade {
    private Blockade() {}

    /** One second of a camp whose town has not sounded the assault. */
    static void tick(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        boolean manned = SiegeCamp.kept(level, s);
        s.stood += Sieges.SECOND;
        if (manned) s.manned += Sieges.SECOND;
        Sieges.Data.get(server).setDirty();
        if (manned) bombard(server, level, s, c, t);
        if (s.tunnel && manned) digs(server, level, s, c, t);
        if (Breaches.open(server, level, s, Sieges.Geo.of(server, c))) {
            PartySkills.together(server, t.leader(), Skill.BUILDING, SkillRules.BREACHED);
            Sieges.tell(server, t, Notify.text(s.breach2 == null ? "civ.siege.walls_down" : "civ.siege.walls_down_again", c.name(), s.breach.gate().name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GOLD));
        }
        // A camp has the time to set itself up that an assault on foot takes. From then on the city looks at it six times a day, and at once when its friends fight there.
        long now = WorldClock.now(server) / Sieges.SECOND;
        if (!manned || AssaultRules.wait(0, s.camp) > 0 || now % RELIEF_LOOKS != 0) return;
        if ((now % LOOKS == 0 || relief(level, s, c)) && comesOut(level, s, c)) sally(level, s, c, t);
    }

    // ---- the tunnel ------------------------------------------------------------------------------------------------

    /** Somebody in the camp who digs looks for the tunnel a people of burrowers brings its food in by, and comes on it after a while. */
    private static void digs(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        if (!digger(level, s) || (s.dug += Sieges.SECOND) < Larder.FINDS) return;
        s.tunnel = false;
        Vec3 at = Sieges.Geo.of(server, c).face(gate(s, Sieges.Geo.of(server, c)), 8);
        if (level.isLoaded(BlockPos.containing(at))) {
            level.playSound(null, BlockPos.containing(at), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 3, 0.5f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), at.x, at.y, at.z, 60, 1.5, 0.4, 1.5, 0.1);
        }
        Sieges.tell(server, t, Notify.text("civ.siege.tunnel_found", c.name()).withStyle(ChatFormatting.GOLD));
    }

    /** Whether somebody of the besiegers' town in the camp digs: a player by the body they wear, a companion, or troops of theirs who are fit. */
    private static boolean digger(ServerLevel level, Sieges.Siege s) {
        MinecraftServer server = level.getServer();
        for (ServerPlayer p : SiegeCamp.besiegers(level, s)) if (Forms.has(p, Abilities.DIG)) return true;
        for (Party a : Armies.all(server)) if (a.town().equals(s.town) && Armies.within(a, s.dim, s.banner.getX(), s.banner.getZ(), SiegeTuning.now().campRange()))
            for (Armies.Unit u : Armies.units(server, a)) if (u.fit() > 0 && (Crossers.how(u.squad()) == WallCross.How.UNDER
                    || Garrisons.look(server, u.squad()).filter(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities().contains(Abilities.DIG)).isPresent())) return true;
        return level.isLoaded(s.banner) && !level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.banner).inflate(SiegeTuning.now().campRange()),
                x -> x.isTame() && !x.isDowned() && x.abilityLevel(Abilities.DIG) > 0 && x.getOwner() instanceof ServerPlayer p && RivalCities.townOf(server, p.getUUID()).filter(t -> t.id().equals(s.town)).isPresent()).isEmpty();
    }

    // ---- the catapults ---------------------------------------------------------------------------------------------

    /** Its catapults on their plots: whole ones only, and nobody has to sit in them. */
    static int catapults(ServerLevel level, Sieges.Siege s) {
        int n = 0;
        for (UUID id : s.party) if (level.getEntity(id) instanceof VehicleEntity v && !v.knockedOut() && v.stats().catapult()
                && v.position().distanceTo(s.banner.getCenter()) <= SiegeTuning.now().campRange()) n++;
        return n;
    }

    /** The gate nearest the camp: the one it shoots at. */
    static SiegeRules.Gate gate(Sieges.Siege s, Sieges.Geo g) {
        return g.gates().stream().min(Comparator.comparingDouble(x -> Sieges.flat(g.face(x, 0), Vec3.atBottomCenterOf(s.banner)))).orElseThrow();
    }

    private static void bombard(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        Sieges.Geo g = Sieges.Geo.of(server, c);
        int with = g.walled() ? catapults(level, s) : 0;
        if (with == 0) return;
        int before = s.bombard, stones = BlockadeRules.stones(before, s.bombard += Sieges.SECOND);
        boolean stone = g.wall() == RivalCityLayout.Wall.STONE;
        SiegeRules.Gate gate = gate(s, g);
        double blow = stones == 0 ? 1 : 1 + SiegeCamp.besiegers(level, s).stream().mapToDouble(p -> PartySkills.gift(p, Boon.WALLS)).max().orElse(0);
        for (int i = 0; i < stones * with; i++) {
            // One stone at the gate and the next at the wall, or whichever still stands.
            boolean atGate = s.gates[gate.ordinal()] < 1 && ((s.bombard / Sieges.SECOND / SiegeTuning.now().bombardSeconds() + i) % 2 == 0 || s.walls >= 1 && s.more >= 1);
            if (atGate) {
                double now = s.gates[gate.ordinal()] = AssaultRules.struckGate(s.gates[gate.ordinal()], stone, blow * SiegeTuning.now().catapultBlow());
                if (now >= 1) Sieges.tell(server, t, Notify.text("civ.siege.gate_down", gate.name().toLowerCase(java.util.Locale.ROOT), c.name()).withStyle(ChatFormatting.GOLD));
            } else if (s.walls < 1) {
                s.walls = BlockadeRules.struckWalls(s.walls, stone, blow);
            } else if (s.more < 1) {
                s.more = BlockadeRules.struckWalls(s.more, stone, blow / BlockadeRules.AGAIN);
            } else return;
            lands(level, g, gate, atGate);
        }
    }

    /** A stone is thrown and comes down on the wall or the gate: seen and heard. The wall only breaks once all its strength is gone ({@link Breaches}). */
    private static void lands(ServerLevel level, Sieges.Geo g, SiegeRules.Gate gate, boolean atGate) {
        int along = atGate ? 0 : (level.random.nextBoolean() ? 1 : -1) * (8 + level.random.nextInt(6));
        Vec3 at = g.face(gate, 1).add(gate.dx == 0 ? along : 0, atGate ? 1.5 : 4, gate.dz == 0 ? along : 0);
        BlockPos b = BlockPos.containing(at);
        if (!level.isLoaded(b)) return;
        level.playSound(null, b, PrimordiaSounds.RAM_HIT.get(), SoundSource.BLOCKS, 3, 0.7f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE_BRICKS.defaultBlockState()), at.x, at.y, at.z, 60, 0.8, 0.8, 0.8, 0.15);
        level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 12, 0.6, 0.6, 0.6, 0.02);
    }

    // ---- a sally ---------------------------------------------------------------------------------------------------

    /** What a player in the camp is worth beside their troops, as a stack's strength is told. */
    private static final double PLAYER = 6;
    /** How often a city looks at the camp, in seconds: every 4 hours of its day, as in Bannerlord. While friends fight there, every 10 seconds. */
    private static final int LOOKS = 200, RELIEF_LOOKS = 10;
    /** How far from the banner its friends count. */
    private static final int FRIENDS = 64;

    /** The towns whose people count as besiegers: the one whose siege it is, and its allies. */
    private static java.util.Set<UUID> sides(MinecraftServer server, Sieges.Siege s) {
        java.util.Set<UUID> out = new java.util.HashSet<>();
        out.add(s.town);
        for (Town ally : dev.primordia.neoforge.civ.Diplomacy.allies(server, s.town)) out.add(ally.id());
        return out;
    }

    /** What the besiegers' troops in the camp are worth: the parties of players there from the town and its allies. */
    private static double troops(ServerLevel level, Sieges.Siege s) {
        java.util.Set<UUID> sides = sides(level.getServer(), s);
        return level.players().stream().filter(p -> SiegeCamp.inCamp(s, p)).flatMap(p -> Armies.with(p).stream()).filter(a -> sides.contains(a.town())).distinct()
                .flatMap(a -> Armies.units(level.getServer(), a).stream()).mapToDouble(u -> u.fit() * u.squad().rank().strength()).sum();
    }

    private static long players(ServerLevel level, Sieges.Siege s) {
        java.util.Set<UUID> sides = sides(level.getServer(), s);
        return level.players().stream().filter(x -> SiegeCamp.inCamp(s, x) && RivalCities.townOf(level.getServer(), x.getUUID()).filter(t -> sides.contains(t.id())).isPresent()).count();
    }

    /** What the besiegers in the camp are worth now, players and all. */
    static double besiegers(ServerLevel level, Sieges.Siege s) {
        return troops(level, s) + PLAYER * players(level, s);
    }

    /** The armies of the city's friends near the camp. */
    private static java.util.List<RivalArmies.Army> friends(ServerLevel level, Sieges.Siege s, RivalCity c) {
        return RivalArmies.near(level, s.banner.getX(), s.banner.getZ(), FRIENDS).stream().filter(a -> Civilizations.together(level.getServer(), c.id(), a.city())).toList();
    }

    /** The lords of the city's side near the camp, who come to break the siege as they would a rival lord's ({@link Roamers}). */
    private static java.util.List<dev.primordia.core.civ.roam.Roamer> lords(ServerLevel level, Sieges.Siege s, RivalCity c) {
        java.util.List<UUID> realm = Roamers.realm(level.getServer(), c.id());
        return Roamers.all(level.getServer()).stream().filter(r -> r.lord() && !r.inside(WorldClock.now(level.getServer())) && r.dim().equals(s.dim) && Roamers.ours(level.getServer(), realm, r)
                && r.from(s.banner.getX(), s.banner.getZ()) <= FRIENDS).toList();
    }

    /** Whether friends of the city are fighting the besiegers now: an army of theirs, or a lord who has met somebody of the camp. */
    private static boolean relief(ServerLevel level, Sieges.Siege s, RivalCity c) {
        return friends(level, s, c).stream().anyMatch(a -> RivalArmies.held(a.id()))
                || !lords(level, s, c).isEmpty() && level.players().stream().anyMatch(p -> SiegeCamp.inCamp(s, p) && dev.primordia.neoforge.civ.field.LordMeetings.fights(p.getUUID()));
    }

    /** Whether the garrison comes out as it looks at the camp. Only somebody with troops can meet it, so nobody else has to. The city counts a player as one Guard: it can't tell how well they fight. */
    static boolean comesOut(ServerLevel level, Sieges.Siege s, RivalCity c) {
        MinecraftServer server = level.getServer();
        double ours = troops(level, s);
        if (ours <= 0 || c.roster().army().isPresent()) return false;
        double friends = friends(level, s, c).stream().flatMap(a -> RivalArmies.units(server, a.id()).stream()).mapToDouble(u -> u.fit() * u.squad().rank().strength()).sum()
                + lords(level, s, c).stream().mapToDouble(r -> Roamers.strength(server, r)).sum();
        return BlockadeRules.sally(c.guards(WorldClock.day(server)), CityTroops.strength(server, c) + friends, ours + players(level, s), relief(level, s, c), dares(server, c));
    }

    /** How much it takes to bring it out at this hour: a people of the night comes out in the dark. */
    private static double dares(MinecraftServer server, RivalCity c) {
        return CityPeople.waking(server, c).map(w -> Larder.dares(w, Hour.at(server.overworld().getDayTime()))).orElse(1.0);
    }

    /** Whether its people are awake at night. */
    static boolean night(MinecraftServer server, RivalCity c) {
        return CityPeople.waking(server, c).filter(w -> w == Niche.Rhythm.NOCTURNAL).isPresent();
    }

    /** The whole garrison sets out for the War Banner. Whoever leads a party there meets it as they meet any army. */
    static boolean sally(ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        MinecraftServer server = level.getServer();
        Sieges.Geo g = Sieges.Geo.of(server, c);
        Vec3 out = g.face(gate(s, g), 4);
        s.sally = RivalArmies.sally(server, c, t, c.guards(WorldClock.day(server)), out.x, out.z).orElse(null);
        Sieges.Data.get(server).setDirty();
        if (s.sally == null) return false;
        level.playSound(null, BlockPos.containing(out), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 4, 0.8f);
        for (ServerPlayer p : level.players()) if (SiegeCamp.inCamp(s, p)) Notify.alert(p, night(server, c) && Hour.at(server.overworld().getDayTime()) == Hour.NIGHT ? "civ.siege.sally_dark" : "civ.siege.sally", c.name(),
                RivalCityData.get(server).get(c.id()).map(x -> x.roster().away(WorldClock.day(server))).orElse(0));
        return true;
    }
}

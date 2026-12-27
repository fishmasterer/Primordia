package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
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
        // A camp has the time to set itself up that an assault on foot takes, and a garrison comes out once a day.
        if (!manned || s.camp < SiegeTuning.now().onFootSeconds() * SiegeRules.SECOND || s.camp / Sieges.SECOND * Sieges.SECOND % LOOKS != 0 || s.sallyDay == WorldClock.day(server)) return;
        if (comesOut(level, s, c) && sally(level, s, c, t)) s.sallyDay = WorldClock.day(server);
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
        return java.util.Arrays.stream(SiegeRules.Gate.values()).min(Comparator.comparingDouble(x -> Sieges.flat(g.face(x, 0), Vec3.atBottomCenterOf(s.banner)))).orElseThrow();
    }

    private static void bombard(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        Sieges.Geo g = Sieges.Geo.of(server, c);
        int with = g.walled() ? catapults(level, s) : 0;
        if (with == 0) return;
        int before = s.bombard, stones = BlockadeRules.stones(before, s.bombard += Sieges.SECOND);
        boolean stone = g.wall() == RivalCityLayout.Wall.STONE;
        SiegeRules.Gate gate = gate(s, g);
        for (int i = 0; i < stones * with; i++) {
            // One stone at the gate and the next at the wall, or whichever still stands.
            boolean atGate = s.gates[gate.ordinal()] < 1 && ((s.bombard / Sieges.SECOND / SiegeTuning.now().bombardSeconds() + i) % 2 == 0 || s.walls >= 1);
            if (atGate) {
                double now = s.gates[gate.ordinal()] = AssaultRules.struckGate(s.gates[gate.ordinal()], stone, SiegeTuning.now().catapultBlow());
                if (now >= 1) Sieges.tell(server, t, Notify.text("civ.siege.gate_down", gate.name().toLowerCase(java.util.Locale.ROOT), c.name()).withStyle(ChatFormatting.GOLD));
            } else if (s.walls < 1) {
                s.walls = BlockadeRules.struckWalls(s.walls, stone);
                if (s.walls >= 1) Sieges.tell(server, t, Notify.text("civ.siege.walls_down", c.name()).withStyle(ChatFormatting.GOLD));
            } else return;
            lands(level, g, gate, atGate);
        }
    }

    /** A stone is thrown and comes down on the wall or the gate: seen and heard, and no block of it breaks. */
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
    /** How often a city looks at the camp, in ticks, and how far from the banner its friends count. */
    private static final int LOOKS = 200, FRIENDS = 64;

    /** What the besiegers' troops in the camp are worth: the parties of the town's players there. */
    private static double troops(ServerLevel level, Sieges.Siege s) {
        return level.players().stream().filter(p -> SiegeCamp.inCamp(s, p)).flatMap(p -> Armies.with(p).stream()).filter(a -> a.town().equals(s.town)).distinct()
                .flatMap(a -> Armies.units(level.getServer(), a).stream()).mapToDouble(u -> u.fit() * u.squad().rank().strength()).sum();
    }

    private static long players(ServerLevel level, Sieges.Siege s) {
        return level.players().stream().filter(x -> SiegeCamp.inCamp(s, x) && RivalCities.townOf(level.getServer(), x.getUUID()).filter(t -> t.id().equals(s.town)).isPresent()).count();
    }

    /** What the besiegers in the camp are worth now, players and all. */
    static double besiegers(ServerLevel level, Sieges.Siege s) {
        return troops(level, s) + PLAYER * players(level, s);
    }

    /** How surely the garrison comes out now. Only somebody with troops can meet it, so nobody else has to. The city counts a player as one Guard: it can't tell how well they fight. */
    static double chance(ServerLevel level, Sieges.Siege s, RivalCity c) {
        MinecraftServer server = level.getServer();
        double ours = troops(level, s);
        if (ours <= 0 || c.roster().army().isPresent()) return 0;
        double friends = 0;
        boolean relief = false;
        for (RivalArmies.Army a : RivalArmies.near(level, s.banner.getX(), s.banner.getZ(), FRIENDS)) {
            if (!Civilizations.together(server, c.id(), a.city())) continue;
            friends += RivalArmies.units(server, a.id()).stream().mapToDouble(u -> u.fit() * u.squad().rank().strength()).sum();
            relief |= RivalArmies.held(a.id());
        }
        return BlockadeRules.sally(c.guards(WorldClock.day(server)), CityTroops.strength(server, c) + friends, ours + players(level, s), s.food, c.trait(), relief);
    }

    /** Whether it comes out as it looks at the camp. A last try is made or not once a day. */
    private static boolean comesOut(ServerLevel level, Sieges.Siege s, RivalCity c) {
        double sure = chance(level, s, c);
        return sure >= 1 || sure > 0 && new java.util.Random(c.id().getMostSignificantBits() * 31 + WorldClock.day(level.getServer())).nextDouble() < sure;
    }

    /** All of the garrison but a few sets out for the War Banner. Whoever leads a party there meets it as they meet any army. */
    static boolean sally(ServerLevel level, Sieges.Siege s, RivalCity c, Town t) {
        MinecraftServer server = level.getServer();
        Sieges.Geo g = Sieges.Geo.of(server, c);
        Vec3 out = g.face(gate(s, g), 4);
        s.sally = RivalArmies.sally(server, c, t, BlockadeRules.goes(c.guards(WorldClock.day(server))), out.x, out.z).orElse(null);
        Sieges.Data.get(server).setDirty();
        if (s.sally == null) return false;
        level.playSound(null, BlockPos.containing(out), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 4, 0.8f);
        for (ServerPlayer p : level.players()) if (SiegeCamp.inCamp(s, p)) Notify.alert(p, "civ.siege.sally", c.name(),
                RivalCityData.get(server).get(c.id()).map(x -> x.roster().away(WorldClock.day(server))).orElse(0));
        return true;
    }
}

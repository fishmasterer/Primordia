package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.Bearings.Mark;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the compass strip shows a player on a planet (docs/small-finds.md, "The compass"; drawn by
 * {@code client.CompassHud}): their ship and Landing Beacon, finds and camps they know, the nearest find they don't as a
 * question mark, and for a minute after a pulse of the Survey Lens every unknown thing near them. Worked out once a
 * second and sent when it changes.
 */
public final class PlanetCompass {
    private PlanetCompass() {}

    static void register() {
        WorldClock.everyPlayer(20, PlanetCompass::second);
    }

    /** A find a marker stone has told a player of, kept with their firsts: {@code TOLD} followed by its number. */
    static final String TOLD = "told:";

    /** @param name what it is called, for a kind with names of its own: a find's id, a town, what a goal is. Else empty */
    public record Entry(int mark, String name, int x, int y, int z) {
        static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Entry::mark, ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.VAR_INT, Entry::x, ByteBufCodecs.VAR_INT, Entry::y, ByteBufCodecs.VAR_INT, Entry::z, Entry::new);

        Entry(Mark mark, String name, BlockPos at) {
            this(mark.ordinal(), name, at.getX(), at.getY(), at.getZ());
        }
    }

    /** Server → client: what is on the strip. {@code on} is false off a planet, where the strip is only for who plays on a phone ({@code phone.PhoneCompass}) and whoever holds a compass while a wreck of their town waits. */
    public record Payload(boolean on, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet_compass"));
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Payload::on,
                Entry.STREAM_CODEC.apply(ByteBufCodecs.list(96)), Payload::entries, Payload::new);
        static final Payload OFF = new Payload(false, List.of());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final ServerScoped<Map<UUID, Payload>> sent = ServerScoped.perPlayer(HashMap::new); // memory-only: sent again after a login
    /** Until when, in game ticks, each player's last pulse shows what is near. */
    private static final ServerScoped<Map<UUID, Long>> pulses = ServerScoped.perPlayer(HashMap::new); // memory-only
    /** Where each player's ship was last seen, as its chunk sleeps once they are far from it. */
    private static final ServerScoped<Map<UUID, GlobalPos>> ships = ServerScoped.perPlayer(HashMap::new); // memory-only: the Landing Beacon is saved

    static void second(ServerPlayer p) {
        Payload now = marks(p);
        if (now.equals(sent.get().getOrDefault(p.getUUID(), Payload.OFF))) return;
        if (Net.send(p, now)) sent.get().put(p.getUUID(), now);
    }

    /** A pulse of the lens: for a minute everything unknown near a player is on their strip. */
    static void pulse(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        pulses.get().put(p.getUUID(), level.getGameTime() + Bearings.PULSE_TICKS);
        for (int i = 0; i < 32; i++) {
            double a = Math.PI * i / 16;
            level.sendParticles(p, ParticleTypes.END_ROD, false, p.getX(), p.getY() + 0.3, p.getZ(), 0, Math.cos(a), 0, Math.sin(a), 0.5);
        }
        level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6f, 1.3f);
        second(p);
    }

    /** What is on a player's strip now. */
    static Payload marks(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var here = Deep.is(level) ? Optional.<Map.Entry<String, dev.primordia.core.voyage.Planet>>empty() : Planets.entryAt(level);
        if (p.isSpectator()) return Payload.OFF;
        if (here.isEmpty() && !Deep.is(level) && dev.primordia.neoforge.phone.PhoneCompass.on(p)) { // on a phone the strip is there everywhere
            List<Entry> out = new ArrayList<>(dev.primordia.neoforge.phone.PhoneCompass.marks(p));
            shipMark(p, out);
            out.addAll(wrecks(p));
            return new Payload(true, out);
        }
        if (here.isEmpty()) { // off a planet the strip is there for a compass in the hand, and only while a wreck waits
            List<Entry> wrecks = p.isHolding(net.minecraft.world.item.Items.COMPASS) ? wrecks(p) : List.of();
            return wrecks.isEmpty() ? Payload.OFF : new Payload(true, wrecks);
        }
        String id = here.get().getKey();
        Voyage.Data data = Voyage.Data.get(p.server);
        Set<String> firsts = data.firsts(p.getUUID(), id);
        boolean pulse = pulses.get().getOrDefault(p.getUUID(), 0L) > level.getGameTime();
        List<Entry> out = new ArrayList<>();
        if (pulse) {
            boolean pods = firsts.contains(SmallFinds.FIRST + SmallFinds.Kind.POD.id());
            Underfoot.near(p, Bearings.PULSE_RANGE).stream()
                    .filter(l -> l.kind() != SmallFinds.Kind.PUFF || !firsts.contains(SmallFinds.FIRST + l.kind().id()))
                    .sorted(Comparator.comparingDouble(l -> l.pos().distSqr(p.blockPosition()))).limit(Bearings.MOST)
                    .forEach(l -> out.add(new Entry(pods && l.kind() == SmallFinds.Kind.POD ? Mark.POD : Mark.UNKNOWN, "", l.pos())));
        }
        if (level instanceof PlanetLevel made) {
            List<Site> sites = made.recipe().sites();
            int next = SurveyRules.nextSite(sites, firsts, p.getX(), p.getZ());
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                BlockPos at = new BlockPos(s.x(), p.getBlockY(), s.z());
                double far = Math.hypot(s.x() + 0.5 - p.getX(), s.z() + 0.5 - p.getZ());
                if (firsts.contains(SurveyRules.SITE + i) || firsts.contains(TOLD + i)) out.add(new Entry(Mark.FIND, s.kind().id(), flat(at)));
                else if (i == next && far <= Bearings.HINT_RANGE || pulse && far <= Bearings.PULSE_RANGE) out.add(new Entry(Mark.UNKNOWN, "", flat(at)));
            }
            String team = PlanetPeoples.team(p.server, p.getUUID());
            PlanetPeoples.of(p.server, id).ifPresent(people -> people.camps().forEach(c -> {
                BlockPos at = new BlockPos(c.x(), 0, c.z());
                if (c.seen().contains(team)) out.add(new Entry(Mark.CAMP, "", at));
                else if (pulse && Math.hypot(c.x() + 0.5 - p.getX(), c.z() + 0.5 - p.getZ()) <= Bearings.PULSE_RANGE) out.add(new Entry(Mark.UNKNOWN, "", at));
            }));
            if (pulse) for (var relic : RelicHunt.buried(p, id)) if (Math.hypot(relic.x() + 0.5 - p.getX(), relic.z() + 0.5 - p.getZ()) <= Bearings.PULSE_RANGE)
                out.add(new Entry(Mark.UNKNOWN, "", new BlockPos(relic.x(), 0, relic.z())));
            var life = made.recipe().life();
            if (pulse && life.apex() && !firsts.contains(SurveyRules.APEX) && Math.hypot(life.lairX() + 0.5 - p.getX(), life.lairZ() + 0.5 - p.getZ()) <= Bearings.PULSE_RANGE)
                out.add(new Entry(Mark.UNKNOWN, "", new BlockPos(life.lairX(), 0, life.lairZ())));
        }
        data.beacon(p.getUUID(), Planets.dim(level)).ifPresent(b -> out.add(new Entry(Mark.BEACON, "", b)));
        shipMark(p, out);
        out.addAll(FindWork.marks(p));
        out.addAll(wrecks(p));
        return new Payload(true, out);
    }

    /** The player's ship, if it was last seen in the world they are in. */
    private static void shipMark(ServerPlayer p, List<Entry> out) {
        Voyage.Data.get(p.server).ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r))
                .ifPresent(s -> ships.get().put(p.getUUID(), GlobalPos.of(s.level().dimension(), s.blockPosition())));
        ship(p).ifPresent(at -> out.add(new Entry(Mark.SHIP, "", at)));
    }

    /** The wrecks of the player's town's vehicles in this world. */
    private static List<Entry> wrecks(ServerPlayer p) {
        return dev.primordia.neoforge.civ.vehicle.Wrecks.near(p).stream().map(w -> new Entry(Mark.WRECK, w.name(), flat(w.pos()))).toList();
    }

    /** Where a player's ship was last seen, if that was in the world they are in. */
    static Optional<BlockPos> ship(ServerPlayer p) {
        return Optional.ofNullable(ships.get().get(p.getUUID())).filter(s -> s.dimension() == p.level().dimension()).map(GlobalPos::pos);
    }

    /** Heights that would only make the strip be sent again as a player climbs are left out. */
    private static BlockPos flat(BlockPos at) {
        return at.atY(0);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Payload forTestsMarks(ServerPlayer p) {
        return marks(p);
    }

    public static void forTestsPulse(ServerPlayer p) {
        pulse(p);
    }
}

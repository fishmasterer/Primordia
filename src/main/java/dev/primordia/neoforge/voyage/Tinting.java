package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.voyage.PlanetTint;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.Sculpt.Refusal;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.PlanetChanges;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Colouring a planet: the Tinter, which paints the biome of the land under a ship from those the planet's level allows,
 * and the sky and water a team chooses for a Living planet of its own ({@link PlanetTint}).
 *
 * <p>Paint is kept in the chunk, one biome for each four blocks square from the ground to the sky, and laid over whatever
 * {@link TerraChunks} makes of the air there. It moves no block.
 */
public final class Tinting {
    private Tinting() {}

    /** Blocks along a cell of paint, which is how finely the game keeps biomes, and the columns in one. */
    public static final int CELL = 4;
    static final int COLUMNS = CELL * CELL;

    /** A chunk's paint. */
    static final class Paint {
        private static final Codec<Paint> CURRENT = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.listOf().fieldOf("cells").forGetter(p -> Arrays.stream(p.cells).boxed().toList()),
                Codec.STRING.listOf().fieldOf("palette").forGetter(p -> List.copyOf(p.palette))
        ).apply(i, Paint::new));

        /** For each cell its place in the palette, or -1 for bare. */
        final int[] cells = new int[COLUMNS];
        final List<String> palette = new ArrayList<>();

        Paint() {
            Arrays.fill(cells, -1);
        }

        private Paint(List<Integer> cells, List<String> palette) {
            this();
            for (int i = 0; i < this.cells.length && i < cells.size(); i++) if (cells.get(i) < palette.size()) this.cells[i] = cells.get(i);
            this.palette.addAll(palette);
        }

        /** The biome painted on a cell, or "". */
        String at(int cell) {
            return cells[cell] < 0 ? "" : palette.get(cells[cell]);
        }

        void put(int cell, String biome) {
            if (biome.isEmpty()) {
                cells[cell] = -1;
                return;
            }
            if (!palette.contains(biome)) palette.add(biome);
            cells[cell] = palette.indexOf(biome);
        }
    }

    static final Codec<Paint> CODEC = Versioned.codec(Paint.CURRENT, SaveFormats.PAINTED_BIOMES);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Paint>> PAINT = TerraChunks.ATTACHMENTS.register("painted_biomes",
            () -> AttachmentType.builder(() -> new Paint()).serialize(Tinting.CODEC).build());

    /** For {@code SaveFiles}. */
    public static Codec<?> savedAs() {
        return CODEC;
    }

    static void register() {
        // After RuntimePlanets has told them the planet's own colours.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (PlayerEvent.PlayerLoggedInEvent e) -> showTint(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (PlayerEvent.PlayerChangedDimensionEvent e) -> showTint(e.getEntity()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (PlayerEvent.PlayerRespawnEvent e) -> showTint(e.getEntity()));
    }

    // ---- the paint in a chunk ---------------------------------------------------------------------------------

    private static int cell(int quartX, int quartZ) {
        return (quartZ & 3) << 2 | quartX & 3;
    }

    /** What is painted at a spot, or empty. */
    static Optional<Holder<Biome>> painted(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        Paint p = chunk == null ? null : chunk.getExistingData(PAINT.get()).orElse(null);
        return p == null ? Optional.empty() : biome(level, p.at(cell(x >> 2, z >> 2)));
    }

    private static Optional<Holder<Biome>> biome(ServerLevel level, String id) {
        ResourceLocation at = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return at == null ? Optional.empty() : level.registryAccess().registryOrThrow(Registries.BIOME).getHolder(ResourceKey.create(Registries.BIOME, at)).map(h -> h);
    }

    /** A chunk's painted biomes by cell, null where it is bare; null for a chunk with no paint. */
    @Nullable static List<Holder<Biome>> over(ServerLevel level, LevelChunk chunk) {
        Paint p = chunk.getExistingData(PAINT.get()).orElse(null);
        if (p == null) return null;
        List<Holder<Biome>> out = new ArrayList<>();
        for (int i = 0; i < COLUMNS; i++) out.add(biome(level, p.at(i)).orElse(null));
        return out;
    }

    /** What is painted at a place in four-block steps, out of {@link #over}. */
    @Nullable static Holder<Biome> at(@Nullable List<Holder<Biome>> over, int quartX, int quartZ) {
        return over == null ? null : over.get(cell(quartX, quartZ));
    }

    // ---- the Tinter -------------------------------------------------------------------------------------------

    /** What the Tinter may paint here, after "" for the planet's own: nothing on a Barren planet or off one. */
    static List<String> choices(ServerLevel level) {
        var planet = Planets.entryAt(level);
        int stage = Climates.stageAt(level).ordinal();
        if (planet.isEmpty() || stage == 0) return List.of();
        List<String> out = new ArrayList<>(List.of(""));
        out.addAll(Climates.look(level.getServer(), planet.get().getKey()).allowed(stage));
        return out;
    }

    /** Once a second: whoever is new aboard a ship with a Tinter is told what it may paint, and everybody when that changes. */
    static void second(ServerLevel level, ShipEntity ship) {
        if (!ship.design().belt().contains(ShipPart.TINTER)) return;
        List<String> may = choices(level);
        ship.toldTints.keySet().retainAll(ship.getPassengers());
        for (Entity e : ship.getPassengers())
            if (e instanceof ServerPlayer p && !may.equals(ship.toldTints.put(p, may))) Net.send(p, new VoyagePayloads.TintChoices(may));
    }

    /** One hold of the Tinter. */
    static final class Stroke {
        final String biome;
        final int radius;
        int done;
        /** This pass: the cells left of it, by the corner of each, and the chunks to be told of. */
        final List<int[]> left = new ArrayList<>();
        final Set<Long> dirty = new LinkedHashSet<>();
        Sculpting.Scene scene;
        int moved;
        @Nullable Refusal no;
        long saidAt = Long.MIN_VALUE / 2;

        Stroke(String biome, int radius) {
            this.biome = biome;
            this.radius = radius;
        }
    }

    /** Use went down on the Tinter with one of the {@link #choices} in hand. Null if there is nothing to paint with. */
    @Nullable static Stroke stroke(ServerPlayer p, ServerLevel level, int choice) {
        List<String> may = choices(level);
        if (may.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, Planets.entryAt(level).isEmpty() ? "voyage.tint.no_planet" : "voyage.tint.barren");
            return null;
        }
        return new Stroke(may.get(Math.max(0, Math.min(may.size() - 1, choice))), Sculpt.radius(Deeds.rank(p)));
    }

    /** One tick of holding the Tinter. False ends it. */
    static boolean work(ServerLevel level, ShipEntity ship, ServerPlayer p, Stroke s) {
        if (s.left.isEmpty() && s.dirty.isEmpty()) {
            BlockPos under = ship.blockPosition();
            s.scene = new Sculpting.Scene(level, p, under.getX(), under.getZ(), s.radius + CELL);
            s.left.addAll(Sculpt.cells(under.getX(), under.getZ(), s.radius, CELL));
            s.moved = 0;
            s.no = null;
        }
        s.done += Sculpting.run(level, p.getUUID(), ship, s.done, COLUMNS, () -> !s.left.isEmpty(), () -> {
            int[] at = s.left.removeFirst();
            LevelChunk chunk = level.getChunkSource().getChunkNow(at[0] >> 4, at[1] >> 4);
            if (chunk == null) return 0;
            int cell = cell(at[0] >> 2, at[1] >> 2);
            Paint had = chunk.getExistingData(PAINT.get()).orElse(null);
            if ((had == null ? "" : had.at(cell)).equals(s.biome)) return 0;
            Refusal no = refusal(s.scene, chunk, at[0], at[1]);
            if (no != null) {
                s.no = Sculpting.worse(s.no, no);
                return 0;
            }
            chunk.getData(PAINT.get()).put(cell, s.biome);
            // It changes no block, so nothing else would keep this chunk through a prune.
            PlanetChanges.changed(level, chunk);
            WorldBreaker.built(level);
            chunk.setUnsaved(true);
            s.dirty.add(chunk.getPos().toLong());
            s.moved++;
            return COLUMNS;
        });
        // Out of energy with cells still to do: what is painted is shown all the same.
        if (!s.left.isEmpty() && ShipTools.energy(ship) > 0) return true;
        show(level, s);
        if (s.moved > 0) level.playSound(null, ship.blockPosition().below(4), SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 1.4f, 0.8f);
        else if (level.getGameTime() - s.saidAt >= 40) {
            s.saidAt = level.getGameTime();
            if (s.no != null) Sculpting.say(p, s.no);
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.tint.done");
        }
        return s.no != Refusal.OFF;
    }

    /** Lays the painted air in the chunks a stroke has touched, and shows it to whoever sees them. */
    static void show(ServerLevel level, Stroke s) {
        for (long at : s.dirty) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk != null) TerraChunks.air(level, chunk);
        }
        s.dirty.clear();
    }

    /** Why a cell can't be painted, or null: a place no ship may shape, in any of its columns. */
    @Nullable private static Refusal refusal(Sculpting.Scene s, LevelChunk chunk, int x, int z) {
        Refusal no = null;
        for (int dx = 0; dx < CELL; dx++) for (int dz = 0; dz < CELL; dz++) {
            int y = Sculpting.ground(s.level, x + dx, z + dz);
            no = Sculpting.worse(no, s.place(x + dx, z + dz, y == Sculpt.NONE ? s.level.getMinBuildHeight() : y));
            if (TerraChunks.touched(chunk, x + dx, z + dz)) no = Sculpting.worse(no, Refusal.BUILT);
        }
        for (BlockPos at : chunk.getBlockEntitiesPos())
            if (at.getX() >= x && at.getX() < x + CELL && at.getZ() >= z && at.getZ() < z + CELL) no = Sculpting.worse(no, Refusal.BUILT);
        return no;
    }

    // ---- a Living planet's sky and water ----------------------------------------------------------------------

    /** What everyone on this planet sees now: the team's colours stay with the planet, and show while it is Living. */
    static PlanetTint shown(MinecraftServer server, String planet) {
        Climates.World w = Voyage.Data.get(server).climates.get(planet);
        return w == null || w.stage != TerraRules.Stage.LIVING ? PlanetTint.NONE : w.tint;
    }

    /** Why this colony's town may not choose its planet's colours, or empty. */
    static Optional<PlanetTint.Refusal> refusal(MinecraftServer server, dev.primordia.core.voyage.Outpost o) {
        return PlanetTint.refusal(Climates.stage(server, o.planet()), Climates.colonies(server, o.planet()).stream().anyMatch(x -> !x.town().equals(o.town())),
                Climates.world(server, o.planet()).tintDay == WorldClock.day(server));
    }

    /** A colony's own chooses its planet's colours at the Outpost block. */
    static boolean choose(ServerPlayer p, dev.primordia.core.voyage.Outpost o, String arg) {
        Optional<PlanetTint> want = PlanetTint.decode(arg);
        if (want.isEmpty()) return false;
        Optional<PlanetTint.Refusal> no = refusal(p.server, o);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, switch (no.get()) {
                case SHARED -> "voyage.tint.shared";
                case TODAY -> "voyage.tint.today";
                case NOT_LIVING -> "voyage.tint.not_living";
            });
            return false;
        }
        Climates.World w = Climates.world(p.server, o.planet());
        if (w.tint.equals(want.get())) return true;
        w.tint = want.get();
        w.tintDay = WorldClock.day(p.server);
        Voyage.Data.get(p.server).setDirty();
        showAll(p.server, o.planet());
        return true;
    }

    /** Shows a planet's colours again to everyone on it. */
    static void showAll(MinecraftServer server, String planet) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (Planets.entryAt(p.level()).filter(e -> e.getKey().equals(planet)).isPresent()) showTint(p);
    }

    private static void showTint(Player player) {
        if (!(player instanceof ServerPlayer p)) return;
        PlanetTint t = Planets.entryAt(p.level()).map(e -> shown(p.server, e.getKey())).orElse(PlanetTint.NONE);
        int gauge = Planets.entryAt(p.level()).map(e -> Climates.peek(p.server, e.getKey()).water()).orElse(dev.primordia.core.voyage.Climate.BEST);
        Net.send(p, new VoyagePayloads.Tint(p.level().dimension().location(), t.sky(), t.water(), t.strength(), gauge, air(p)));
    }

    /** A Living planet has air, whatever it had. */
    static boolean air(ServerPlayer p) {
        return Planets.entryAt(p.level()).map(e -> !e.getValue().hazards().contains("no_air") || Climates.stage(p.server, e.getKey()) == dev.primordia.core.voyage.TerraRules.Stage.LIVING).orElse(true);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The biome painted at a spot, or "". */
    public static String forTestsPainted(ServerLevel level, int x, int z) {
        return painted(level, x, z).flatMap(Holder::unwrapKey).map(k -> k.location().toString()).orElse("");
    }

    /** What may be painted here, the planet's own first. */
    public static List<String> forTestsChoices(ServerLevel level) {
        return choices(level);
    }

    public static PlanetTint forTestsShown(MinecraftServer server, String planet) {
        return shown(server, planet);
    }

    /** Why a cell can't be painted, or empty. */
    public static Optional<Refusal> forTestsRefusal(ServerLevel level, ServerPlayer p, int x, int z) {
        return Optional.ofNullable(refusal(new Sculpting.Scene(level, p, x, z, CELL), level.getChunk(x >> 4, z >> 4), x & -CELL, z & -CELL));
    }
}

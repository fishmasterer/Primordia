package dev.primordia.core.home;

import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.voyage.FindTasks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * The finds on the home world (docs/home-finds.md; builder's brief "Spore finds on the home world"): four for the
 * Creature stage dealt on one grid, an old camp for each tribe, and the spice wellspring's look. Where a grid find
 * is and what kind it is are worked out from the world seed and never saved; what each player and tribe has done at
 * one is. Every line pays once for each player at each find, and nothing at a find is used up. Pure; the game side is
 * {@code neoforge.home}.
 */
public final class HomeFinds {
    private HomeFinds() {}

    /** Which of the world's layers a find lies in. */
    public enum Layer { LAND, SEA, CAVE }

    public enum Kind {
        /** Half-buried bones of something huge, guarded by a herd's alpha: four ribs and the skull to dig. */
        BONE_FIELD(18),
        /** A herd nest gone cold. Call at it and a straggler comes, with hunters after it. */
        EMPTY_NEST(6),
        /** A wreck nose down, hunters denning in the hull, and a hatch shut until its plates are found. */
        CRASHED_SHIP(20),
        /** A mound of bones with a giant asleep beside it. */
        BONE_HEAP(10),
        /** Fallen huts, a cold firepit and a cache: placed near each tribe, not by the grid. */
        OLD_CAMP(12),
        /** Great bones on the sea floor, with no guard: four ribs and the skull to dig. */
        SUNKEN_RIBS(18, Layer.SEA),
        /** Giant shells on the sea floor, three of them with something in. */
        SHELL_FIELD(9, Layer.SEA),
        /** A ring of warm chimneys: crusts to break off, and water that heals. */
        CHIMNEY_RING(8, Layer.SEA),
        /** A hollow grown over with crystal, three of them ripe. */
        CRYSTAL_CHAMBER(11, Layer.CAVE),
        /** A pit something fell into long ago: four ribs and the skull. */
        BONE_PIT(17, Layer.CAVE),
        /** A wall someone painted, and the old tale it tells. */
        PAINTED_WALL(10, Layer.CAVE);

        /** How far its blocks reach from its middle; a cave find's ways in go on past this. */
        public final int radius;
        public final Layer layer;

        Kind(int radius) {
            this(radius, Layer.LAND);
        }

        Kind(int radius, Layer layer) {
            this.radius = radius;
            this.layer = layer;
        }

        /** How far its working blocks reach from its middle: a wreck's plates lie out past its hull, a hollow has ways in. */
        public int reach() {
            return this == CRASHED_SHIP ? radius + PLATE_MAX - 8 : layer == Layer.CAVE ? radius + WAY_IN : radius;
        }

        /** Has ribs and a skull to dig. */
        public boolean bones() {
            return this == BONE_FIELD || this == SUNKEN_RIBS || this == BONE_PIT;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Kind> of(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return Optional.of(k);
            return Optional.empty();
        }

        /** Dealt by a grid, for a creature: every kind but a tribe's old camp. */
        public boolean creature() {
            return this != OLD_CAMP;
        }
    }

    // ---- the grid -------------------------------------------------------------------------------------------------

    /** One find to every cell of this many chunks a side (320 blocks), and never two nearer than SEPARATION chunks. */
    public static final int SPACING = 20, SEPARATION = 8;
    public static final int CELL = SPACING * 16;
    /** Within this many blocks of world spawn a ship or a heap is dealt as a bone field. */
    public static final int NEAR_SPAWN = 300;
    /** The middle needs dry ground that varies by this much or less across a square this many blocks a side. */
    public static final int FLAT = 6, SITE = 33;
    /** Chunks a find keeps from a village. */
    public static final int VILLAGE_CLEAR = 8;
    /** No Nest, Totem, Hall or Claim Post is founded this near a find. */
    public static final int NO_FOUNDING = 48;
    private static final long SALT = 0x486F6D6546696E64L; // "HomeFind"

    /** A find's place on the grid: its cell, the chunk its middle is in, and what was dealt there. */
    public record Spot(int cellX, int cellZ, int chunkX, int chunkZ, Kind kind, int turn) {
        public int x() {
            return chunkX * 16 + 8;
        }

        public int z() {
            return chunkZ * 16 + 8;
        }

        /** What a grid find is kept under: its cell. */
        public String key() {
            return key(cellX, cellZ);
        }

        public static String key(int cellX, int cellZ) {
            return cellX + "," + cellZ;
        }

        public boolean reaches(int x, int z, int more) {
            int r = Math.max(kind.reach(), kind.layer == Layer.LAND ? Kind.SUNKEN_RIBS.reach() : 0) + more; // the cell may turn out to be sea
            return Math.abs(x - x()) <= r && Math.abs(z - z()) <= r;
        }
    }

    /** The chunk a cell's find has its middle in, as {x, z}: vanilla's random spread, linear, from the seed. */
    public static int[] chunkIn(long seed, int cellX, int cellZ) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L ^ cellX * 341873128712L ^ cellZ * 132897987541L ^ SALT);
        int room = SPACING - SEPARATION;
        return new int[]{cellX * SPACING + r.nextInt(room), cellZ * SPACING + r.nextInt(room)};
    }

    /** How many cells across and down share one deck. */
    public static final int DECK_W = 5, DECK_H = 2;

    /** The deck of ten every 5 by 2 block of cells deals from: 4 bone fields, 3 empty nests, 2 crashed ships, 1 heap. */
    public static final List<Kind> DECK = List.of(Kind.BONE_FIELD, Kind.BONE_FIELD, Kind.BONE_FIELD, Kind.BONE_FIELD,
            Kind.EMPTY_NEST, Kind.EMPTY_NEST, Kind.EMPTY_NEST, Kind.CRASHED_SHIP, Kind.CRASHED_SHIP, Kind.BONE_HEAP);

    /** The kind a cell was dealt: its card in its block's deck, shuffled from the seed and the block. */
    public static Kind dealt(long seed, int cellX, int cellZ) {
        return dealt(seed, cellX, cellZ, DECK);
    }

    private static Kind dealt(long seed, int cellX, int cellZ, List<Kind> cards) {
        int bx = Math.floorDiv(cellX, DECK_W), bz = Math.floorDiv(cellZ, DECK_H);
        int card = (cellX - bx * DECK_W) + DECK_W * (cellZ - bz * DECK_H);
        Kind[] deck = cards.toArray(new Kind[0]);
        SplittableRandom r = new SplittableRandom(seed ^ bx * 0xC2B2AE3D27D4EB4FL ^ bz * 0x165667B19E3779F9L ^ SALT * 31);
        for (int i = deck.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            Kind t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        return deck[card];
    }

    /** The find a cell holds, if the land lets it: near spawn a ship or a heap is a bone field instead. */
    public static Spot spot(long seed, int cellX, int cellZ, int spawnX, int spawnZ) {
        int[] c = chunkIn(seed, cellX, cellZ);
        Kind kind = dealt(seed, cellX, cellZ);
        int x = c[0] * 16 + 8, z = c[1] * 16 + 8;
        if ((kind == Kind.CRASHED_SHIP || kind == Kind.BONE_HEAP) && (long) (x - spawnX) * (x - spawnX) + (long) (z - spawnZ) * (z - spawnZ) <= (long) NEAR_SPAWN * NEAR_SPAWN)
            kind = Kind.BONE_FIELD;
        int turn = (int) Math.floorMod(new SplittableRandom(seed ^ cellX * 0x632BE59BD9B4E019L ^ cellZ * 0x8CB92BA72F3D8DD7L).nextLong(), 4L);
        return new Spot(cellX, cellZ, c[0], c[1], kind, turn);
    }

    // ---- the sea and the caves ------------------------------------------------------------------------------------

    /** What a cell holds instead when its ground turns out to be sea floor, and what the caves' own grid deals. */
    public static final List<Kind> SEA_DECK = List.of(Kind.SUNKEN_RIBS, Kind.SUNKEN_RIBS, Kind.SUNKEN_RIBS, Kind.SUNKEN_RIBS,
            Kind.SHELL_FIELD, Kind.SHELL_FIELD, Kind.SHELL_FIELD, Kind.CHIMNEY_RING, Kind.CHIMNEY_RING, Kind.CHIMNEY_RING);
    public static final List<Kind> CAVE_DECK = List.of(Kind.BONE_PIT, Kind.BONE_PIT, Kind.BONE_PIT, Kind.BONE_PIT,
            Kind.CRYSTAL_CHAMBER, Kind.CRYSTAL_CHAMBER, Kind.CRYSTAL_CHAMBER, Kind.PAINTED_WALL, Kind.PAINTED_WALL, Kind.PAINTED_WALL);
    /** A sea find needs at least this much water over all of its floor. */
    public static final int SEA_DEEP = 8;
    /** How far each way into a hollow runs past its wall, looking for a cave to meet. */
    public static final int WAY_IN = 14, WAYS_IN = 3;
    /**
     * The caves' grid: one find to every cell of this many chunks a side (160 blocks). Twice as close as on the land,
     * as rock hides them and only some lie at the height you are at.
     */
    public static final int CAVE_SPACING = 10, CAVE_SEPARATION = 5, CAVE_CELL = CAVE_SPACING * 16;
    /** A cave find's floor lies from this height up to this far under the ground above it. */
    public static final int CAVE_LOW = -44, CAVE_COVER = 28;
    /** Sea and cave finds are come upon only within this many blocks up or down: not from a boat, nor from the grass above. */
    public static final int LEVEL_WITH = 14;
    /** Nothing is founded this near a hollow, up, down or across: rock is a wall already. */
    public static final int CAVE_NO_FOUNDING = 8;
    /** A sea or cave find not yet found gives itself away within this many blocks, as neither can be seen from afar. */
    public static final int NOTICE = 56;
    private static final long SEA_SALT = 0x536561466C6F6FL, CAVE_SALT = 0x43617665466E64L; // "SeaFloo", "CaveFnd"
    /** What a cave find's key begins with, before its cell. */
    public static final String CAVE_KEY = "c";

    /** The same cell when its ground is sea floor: the same place under the same key, with a sea find on it. */
    public static Spot sea(long seed, Spot s) {
        return new Spot(s.cellX(), s.cellZ(), s.chunkX(), s.chunkZ(), dealt(seed ^ SEA_SALT, s.cellX(), s.cellZ(), SEA_DECK), s.turn());
    }

    /** The find a cell of the caves' grid holds. Its height is {@link #caveY}. */
    public static Spot caveSpot(long seed, int cellX, int cellZ) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L ^ cellX * 341873128712L ^ cellZ * 132897987541L ^ CAVE_SALT);
        int room = CAVE_SPACING - CAVE_SEPARATION;
        return new Spot(cellX, cellZ, cellX * CAVE_SPACING + r.nextInt(room), cellZ * CAVE_SPACING + r.nextInt(room),
                dealt(seed ^ CAVE_SALT, cellX, cellZ, CAVE_DECK), r.nextInt(4));
    }

    /** The height of a cave find's floor under ground this high, or nothing where the rock is too thin to hold one. */
    public static Optional<Integer> caveY(long seed, Spot s, int ground) {
        int top = ground - CAVE_COVER;
        if (top < CAVE_LOW + 8) return Optional.empty();
        SplittableRandom r = new SplittableRandom(seed ^ s.cellX() * 0xC2B2AE3D27D4EB4FL ^ s.cellZ() * 0x165667B19E3779F9L ^ CAVE_SALT * 31);
        return Optional.of(CAVE_LOW + r.nextInt(top - CAVE_LOW + 1));
    }

    /** Every cave find whose cell could reach within {@code reach} blocks of a place. */
    public static List<Spot> nearCaves(long seed, int x, int z, int reach) {
        List<Spot> out = new ArrayList<>();
        int far = reach + Kind.BONE_PIT.reach();
        for (int cx = Math.floorDiv(x - far, CAVE_CELL); cx <= Math.floorDiv(x + far, CAVE_CELL); cx++)
            for (int cz = Math.floorDiv(z - far, CAVE_CELL); cz <= Math.floorDiv(z + far, CAVE_CELL); cz++) {
                Spot s = caveSpot(seed, cx, cz);
                if (s.reaches(x, z, reach)) out.add(s);
            }
        return out;
    }

    /** Whether someone this far up or down from a find's floor is at it: anywhere over a land find, near level with the rest. */
    public static boolean level(Kind kind, double up) {
        return kind.layer == Layer.LAND || Math.abs(up) <= LEVEL_WITH;
    }

    // ---- which finds are near ---------------------------------------------------------------------------------------

    /** Every find whose cell could reach within {@code reach} blocks of a place. Whether the land took it is the world's to say. */
    public static List<Spot> near(long seed, int x, int z, int reach, int spawnX, int spawnZ) {
        List<Spot> out = new ArrayList<>();
        int far = reach + Kind.CRASHED_SHIP.reach();
        for (int cx = Math.floorDiv(x - far, CELL); cx <= Math.floorDiv(x + far, CELL); cx++)
            for (int cz = Math.floorDiv(z - far, CELL); cz <= Math.floorDiv(z + far, CELL); cz++) {
                Spot s = spot(seed, cx, cz, spawnX, spawnZ);
                if (s.reaches(x, z, reach)) out.add(s);
            }
        return out;
    }

    /** Whether the ground round a find's middle is flat enough: heights sampled across the site, most minus least. */
    public static boolean flat(int[] heights) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int h : heights) {
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        return heights.length > 0 && hi - lo <= FLAT;
    }

    /** Where to sample a site's ground, as {dx, dz} from its middle: a 5 by 5 grid across {@link #SITE}. */
    public static List<int[]> samples() {
        List<int[]> out = new ArrayList<>();
        int half = SITE / 2;
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) out.add(new int[]{-half + i * half / 2, -half + j * half / 2});
        return out;
    }

    // ---- the pay table --------------------------------------------------------------------------------------------

    /** For finding one, at every kind. */
    public static final int FOUND = 10;
    /** The bone field: settling its alpha, and each of its four ribs. */
    public static final int ALPHA = 15, RIB = 5, RIBS = 4;
    /** Each of the three shells, crusts or crystals at a find that has them, and reading a painted wall. */
    public static final int GATHER = 10, GATHERS = 3, TALE = 20;
    /** What a shell feeds you, and how long a crust's or the ring's warm water goes on healing, in ticks. */
    public static final int SHELL_FOOD = 4, WARM_TICKS = 100;
    /** Tales a painted wall may tell. */
    public static final int TALES = 4;
    /** When a part is owed and there is none to find or refine. */
    public static final int NOTHING_LEFT = 25;
    /** The empty nest: holding it. */
    public static final int NEST_HELD = 20;
    /** The crashed ship: bringing its plates in. */
    public static final int SHIP_TASK = FindTasks.DNA;
    /** The heap: taking all three bones while it sleeps, or felling it (the giant's own pay). */
    public static final int HEAP_SNEAK = 120, HEAP_FELL = GiantRules.DNA;
    /** The old camp: DNA to each member near by, and food. */
    public static final int CAMP_DNA = 40, LARDER_FOOD = 40, ARMOURY_FOOD = 30, SETTLED_FOOD = 15, CAMP_GIFT = 20;

    /** A player's DNA from one find, once, by the peaceful way; the heap's fighting way pays {@link #dnaFought}. */
    public static int dna(Kind kind) {
        return switch (kind) {
            case BONE_FIELD -> FOUND + ALPHA + RIBS * RIB;
            case EMPTY_NEST -> FOUND + NEST_HELD;
            case CRASHED_SHIP -> FOUND + SHIP_TASK;
            case BONE_HEAP -> FOUND + HEAP_SNEAK;
            case OLD_CAMP -> CAMP_DNA;
            case SUNKEN_RIBS, BONE_PIT -> FOUND + RIBS * RIB;
            case SHELL_FIELD, CHIMNEY_RING, CRYSTAL_CHAMBER -> FOUND + GATHERS * GATHER;
            case PAINTED_WALL -> FOUND + TALE;
        };
    }

    public static int dnaFought(Kind kind) {
        return kind == Kind.BONE_HEAP ? FOUND + HEAP_FELL : dna(kind);
    }

    /** Parts a player takes from one: the skull, the hatch, or three heap bones. */
    public static int parts(Kind kind) {
        return switch (kind) {
            case BONE_FIELD, CRASHED_SHIP, SUNKEN_RIBS, BONE_PIT -> 1;
            case BONE_HEAP -> 3;
            default -> 0;
        };
    }

    /** Finds of each kind a player meets in the stage (an estimate: about 1.2 million square blocks of new land). */
    public static final double MET_PER_STAGE = 12;

    /** DNA a typical player earns from finds over the stage, by the deck's mix. */
    public static double stageDna() {
        double sum = 0;
        for (Kind k : DECK) sum += dna(k);
        return sum / DECK.size() * MET_PER_STAGE;
    }

    /** Parts a typical player takes from finds over the stage. */
    public static double stageParts() {
        double sum = 0;
        for (Kind k : DECK) sum += parts(k);
        return sum / DECK.size() * MET_PER_STAGE;
    }

    // ---- what is kept: a player's bits at one find --------------------------------------------------------------

    /** Been there. */
    public static final int FOUND_BIT = 1;
    /** Settled its guards, by friendship or by force (or the nest held, or the heap's pay taken). */
    public static final int SETTLED_BIT = 1 << 1;
    /** Taken their share: the skull, the hatch, the straggler, the cache. */
    public static final int SHARE_BIT = 1 << 2;
    /** Read the ship's console. */
    public static final int CONSOLE_BIT = 1 << 3;
    /** The ship's plates brought in. */
    public static final int TASK_BIT = 1 << 4;
    /** A tribe settled an old camp by winning its outcasts over (else it drove them off). */
    public static final int WON_BIT = 1 << 5;
    /** A team (in a wreck's team bits) has had the star its console charts once the team flies. */
    public static final int STAR_BIT = 1 << 6;
    /** A tribe (in a bone field's tribe bits) set this field's Great Bone at its Totem. */
    public static final int GREAT_BONE_BIT = 1 << 7;
    /** A tribe (in a bone field's tribe bits) carried this field's Great Bone to its town's Hall, for a Bone Arch. Clear of the spots' bits. */
    public static final int HALL_BONE_BIT = 1 << 16;
    /** A Great Bone at the Totem: Show it adds, and food it takes off each weapon rack. */
    public static final int GREAT_BONE_SHOW = 1, GREAT_BONE_RACKS = 10;
    /** A spot dug or taken: ribs 0 to 3, heap bones 0 to 2, plates 0 to 2. */
    private static final int SPOT_SHIFT = 8;

    public static int spotBit(int spot) {
        return 1 << (SPOT_SHIFT + spot);
    }

    public static boolean has(int bits, int bit) {
        return (bits & bit) == bit;
    }

    public static int spots(int bits) {
        return Integer.bitCount(bits >>> SPOT_SHIFT & 0xFF);
    }

    /** The bone field's skull opens once all four ribs are dug. */
    public static boolean skullOpen(int bits) {
        for (int i = 0; i < RIBS; i++) if (!has(bits, spotBit(i))) return false;
        return true;
    }

    /** Each player's own share of a find, the same however often it is asked for. */
    public static long shareSeed(long worldSeed, String key, UUID player) {
        return new SplittableRandom(worldSeed * 0x9E3779B97F4A7C15L ^ key.hashCode() * 0xC2B2AE3D27D4EB4FL
                ^ player.getMostSignificantBits() * 31 ^ player.getLeastSignificantBits()).nextLong();
    }

    /**
     * The part a bone or a hatch gives: one the player lacks if any, else one to refine, else none (and
     * {@link #NOTHING_LEFT} DNA instead). The same for the same share.
     */
    public static Optional<String> part(List<String> lacking, List<String> refinable, long share) {
        List<String> from = !lacking.isEmpty() ? lacking : refinable;
        if (from.isEmpty()) return Optional.empty();
        List<String> sorted = new ArrayList<>(from);
        sorted.sort(null);
        return Optional.of(sorted.get((int) Math.floorMod(share, (long) sorted.size())));
    }

    // ---- guards: an encounter, not residents ----------------------------------------------------------------------

    /** Guards wake when an unsettled player comes this near, and pay every unsettled player this near who took part. */
    public static final int WAKE = 32;
    /** Ticks after an encounter ends before guards wake again for a late-comer: two minutes. */
    public static final int RETURN_TICKS = 2400;
    /** Guards are tougher by this much for each extra player in it, as wild events are. */
    public static final double PER_PLAYER = 0.8;
    /** The bone field's alpha defends this near its skull. */
    public static final int DEFEND = 10;
    /** Digging a spot takes this long with an empty hand or any tool, in seconds. */
    public static final int DIG_SECONDS = 3;

    public static double toughness(int players) {
        return 1 + PER_PLAYER * Math.max(0, players - 1);
    }

    /** Whether a player is paid when guards are settled: they hadn't settled it, and they took part. */
    public static boolean paid(int bits, boolean tookPart) {
        return tookPart && !has(bits, SETTLED_BIT);
    }

    /** Whether a guard can be impressed: the first act decides, so not once anyone has struck it since it woke. */
    public static boolean mayImpress(boolean struck) {
        return !struck;
    }

    /** Whether a guard goes for a player: only one who hasn't settled the find, or who struck first. */
    public static boolean goesFor(int bits, boolean struck) {
        return struck || !has(bits, SETTLED_BIT);
    }

    // ---- the empty nest -------------------------------------------------------------------------------------------

    /** Call within this many blocks of the nest; the straggler comes after COMES, the hunters HUNTERS later, and it is held after HOLD. In ticks. */
    public static final int CALL_RANGE = 6, COMES = 400, HUNTERS = 200, HOLD = 1200;
    /** A straggler has at least this many work pips in the role it is picked for; three at a player's first nest. */
    public static final int STRAGGLER_PIPS = 2, FIRST_PIPS = 3;

    /** The Nest role a player's pack and home Nest have fewest of: fewest bodies with two or more pips, then role order. */
    public static String scarceRole(List<String> roles, Map<String, Integer> have) {
        String best = roles.getFirst();
        for (String r : roles) if (have.getOrDefault(r, 0) < have.getOrDefault(best, 0)) best = r;
        return best;
    }

    /**
     * Which of a biome's species comes as the straggler: one with at least {@code pips} in the role, the best at it
     * failing that; ties by order. {@code pipsBySpecies} is each species' pips in that role.
     */
    public static int straggler(List<Integer> pipsBySpecies, int pips, long share) {
        List<Integer> fit = new ArrayList<>();
        int best = 0;
        for (int i = 0; i < pipsBySpecies.size(); i++) {
            if (pipsBySpecies.get(i) >= pips) fit.add(i);
            if (pipsBySpecies.get(i) > pipsBySpecies.get(best)) best = i;
        }
        return fit.isEmpty() ? best : fit.get((int) Math.floorMod(share, (long) fit.size()));
    }

    // ---- the crashed ship ---------------------------------------------------------------------------------------

    /** Its hull plates, and how far out they lie. */
    public static final int PLATES = 3, PLATE_MIN = 12, PLATE_MAX = 30;
    /** Lines about the sky its console may write. */
    public static final int CONSOLE_LINES = 3;

    /** Where a ship's plates lie, as {dx, dz} from its middle: the same for the same find. */
    public static List<int[]> plates(long seed, String key) {
        SplittableRandom r = new SplittableRandom(seed ^ key.hashCode() * 0x5461736B73L);
        double from = r.nextDouble() * Math.PI * 2;
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < PLATES; i++) {
            double a = from + Math.PI * 2 * i / PLATES + (r.nextDouble() - 0.5) * 0.8;
            double far = Kind.CRASHED_SHIP.radius - 8 + PLATE_MIN + r.nextInt(PLATE_MAX - PLATE_MIN + 1);
            far = Math.min(far, Kind.CRASHED_SHIP.radius + PLATE_MAX - 8);
            out.add(new int[]{(int) Math.round(StrictMath.cos(a) * far), (int) Math.round(StrictMath.sin(a) * far)});
        }
        return out;
    }

    /** Which tale a painted wall tells: the same for everyone who reads it. */
    public static int tale(long seed) {
        return 1 + (int) Math.floorMod(seed, (long) TALES);
    }

    public static int consoleLine(long share) {
        return 1 + (int) Math.floorMod(share, (long) CONSOLE_LINES);
    }

    // ---- the giant's bone heap ------------------------------------------------------------------------------------

    /** It is put in the world with a player this near and taken out with none this near. */
    public static final int GIANT_IN = 64, GIANT_OUT = 96;
    /** It stirs every 20 to 30 seconds and looks about for 3. In ticks. */
    public static final int STIR_MIN = 400, STIR_MAX = 600, LOOK = 60;
    /** It hears and sees this near; stealth feet make it this. */
    public static final int HEARS = 12, HEARS_STEALTHY = 6;
    /** Awake, it lets go this far from the heap, and sleeps again after this long. */
    public static final int LET_GO = 48, SLEEPS_AGAIN = 2400;
    /** Felled, another sleeps there this many dawns later. */
    public static final int REGROWS = 10;
    /** The three bones lie this far from its head. */
    public static final int[] BONE_AT = {8, 5, 2};

    /** What a player is doing, to the sleeper's ears and eyes. */
    public record Stealth(boolean moving, boolean sneaking, boolean running, boolean landed, boolean struck, boolean stealthFeet, boolean allied) {}

    /** Whether the sleeper wakes for a player this far away. */
    public static boolean wakes(Stealth s, boolean looking, double distance) {
        if (s.allied()) return false;
        if (s.struck() && distance <= LET_GO) return true;
        int hears = s.stealthFeet() ? HEARS_STEALTHY : HEARS;
        if (distance > hears) return false;
        if (!s.sneaking() || s.running() || s.landed()) return true;
        return looking && s.moving();
    }

    /** The tick it next stirs, from the tick it last did. */
    public static long nextStir(long now, long share) {
        return now + STIR_MIN + Math.floorMod(share, (long) (STIR_MAX - STIR_MIN + 1));
    }

    /** Whether it is looking about now. */
    public static boolean looking(long stirredAt, long now) {
        return now >= stirredAt && now < stirredAt + LOOK;
    }

    /** Whether a giant sleeps at the heap: none has fallen there, or ten dawns have come since. */
    public static boolean sleeps(long fellOnDay, long today) {
        return fellOnDay < 0 || today - fellOnDay >= REGROWS;
    }

    /** The heap pays one of its two ways a player: whichever comes first. */
    public static int heapPay(int bits, boolean felled) {
        if (has(bits, SETTLED_BIT)) return 0;
        return felled ? HEAP_FELL : HEAP_SNEAK;
    }

    /** The peaceful and fighting ways at the heap, as a ratio: held inside 0.8 to 1.25 with the other routes. */
    public static double heapRouteRatio() {
        return dna(Kind.BONE_HEAP) / (double) dnaFought(Kind.BONE_HEAP);
    }

    // ---- old camps ------------------------------------------------------------------------------------------------

    /** Two near each tribe, this far from its Totem, and this far from any rival camp, Totem, claim or other find. */
    public static final int CAMPS = 2, CAMP_MIN = 200, CAMP_MAX = 450, CAMP_APART = 120;
    /** Its outcasts are this much of the weakest unwon rival's strength, and flee at this share of their health. */
    public static final double OUTCASTS = 0.8, FLEES_AT = 0.25;
    public static final int OUTCAST_COUNT = 3;
    /** Tries round the ring for a camp's spot, and the step between them (radians). */
    public static final int CAMP_TRIES = 24;
    public static final double CAMP_STEP = Math.PI / 9;

    /**
     * Where a tribe's old camp goes first: 200 to 450 blocks from its Totem, the same for the same tribe and try.
     * {@code tryIndex} steps round the ring at the same distance when a spot is taken.
     */
    public static int[] campSpot(long seed, long tribeBits, int index, int tryIndex, int totemX, int totemZ) {
        SplittableRandom r = new SplittableRandom(seed ^ tribeBits * 0x2545F4914F6CDD1DL ^ index * 0x9E3779B97F4A7C15L);
        double a = r.nextDouble() * Math.PI * 2 + tryIndex * CAMP_STEP * (tryIndex % 2 == 0 ? 1 : -1) * ((tryIndex + 1) / 2);
        double d = CAMP_MIN + r.nextDouble() * (CAMP_MAX - CAMP_MIN);
        return new int[]{totemX + (int) Math.round(StrictMath.cos(a) * d), totemZ + (int) Math.round(StrictMath.sin(a) * d)};
    }

    /** Whether a camp is near enough a Totem to count as one of its tribe's two. */
    public static boolean campNear(int x, int z, int totemX, int totemZ) {
        long dx = x - totemX, dz = z - totemZ;
        return dx * dx + dz * dz <= (long) CAMP_MAX * CAMP_MAX;
    }

    /** Which way a tribe's settled camps lean its mark: above 0 Welcoming, below 0 Aggressive. */
    public static int lean(Collection<Integer> tribeBits) {
        int sum = 0;
        for (int b : tribeBits) if (has(b, SETTLED_BIT)) sum += markLean(has(b, WON_BIT));
        return sum;
    }

    /** What an old camp's cache holds. */
    public enum Camp {
        /** A weapon rack the tribe lacks, already built, or food. */
        ARMOURY,
        /** Food. */
        LARDER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Which of a tribe's camps is which: its first is the armoury. */
    public static Camp camp(int index) {
        return index % 2 == 0 ? Camp.ARMOURY : Camp.LARDER;
    }

    /** How many old camps a new tribe still needs, given those already within reach of its Totem. */
    public static int campsNeeded(int alreadyNear) {
        return Math.max(0, CAMPS - alreadyNear);
    }

    /** Whether a spot is far enough from everything an old camp keeps clear of. */
    public static boolean campClear(int x, int z, Collection<int[]> keepFrom) {
        for (int[] o : keepFrom) {
            long dx = x - o[0], dz = z - o[1];
            if (dx * dx + dz * dz < (long) CAMP_APART * CAMP_APART) return false;
        }
        return true;
    }

    /** Food an armoury gives when the tribe has every rack already. */
    public static int armouryFood(boolean lacksARack) {
        return lacksARack ? 0 : ARMOURY_FOOD;
    }

    /** Food a settled camp gives besides its cache: a won-over outcast joins if there is room, else food. */
    public static int settledFood(boolean wonOver, boolean roomToJoin) {
        return wonOver && roomToJoin ? 0 : SETTLED_FOOD;
    }

    /** The tribe's mark a camp leans: won over leans Welcoming, driven off leans Aggressive. */
    public static int markLean(boolean wonOver) {
        return wonOver ? 1 : -1;
    }

    // ---- the spice wellspring ------------------------------------------------------------------------------------

    /** The vent mound round a spice wellspring: this far across from its middle, and this high at the middle. */
    public static final int VENT_REACH = 5, VENT_TOP = 3;
    /** Its plume's three heights in blocks, for a store up to 20, up to 40, and more; and how long the dawn plume lasts. */
    public static final int[] PLUME = {8, 16, 26};
    public static final int PLUME_TICKS = 200;

    /** How high the mound stands this far from the middle: 0 past its edge. */
    public static int vent(int dx, int dz) {
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d > VENT_REACH + 0.3) return 0;
        return Math.max(1, (int) Math.round(VENT_TOP - d * (VENT_TOP - 0.6) / VENT_REACH));
    }

    /** Which of the plume's three heights a store shows: 0 for up to 20, 1 for up to 40, 2 for more. */
    public static int plume(int store) {
        return store <= 20 ? 0 : store <= 40 ? 1 : 2;
    }
}

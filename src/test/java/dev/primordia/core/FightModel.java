package dev.primordia.core;

import dev.primordia.core.companion.BossHide;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossPhases.Plan;
import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.CreatureTactics;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Sides;
import dev.primordia.core.companion.MoveRules.Weight;
import dev.primordia.core.companion.MoveRules.Zone;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.core.companion.StaggerRules;
import dev.primordia.core.nest.RaidRoles;
import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.RivalRules;

import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.WeaponStats;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * How long a fight with a giant or an apex takes. It plays the fight tick by tick with the game's own rules for the
 * boss's choice of moves, its hide, rests, phases and stagger bar, against players and companions who behave as the
 * constants below say. Those are guesses, not measured, so read its seconds as good to about a fifth. {@code main}
 * prints the table that goes with a balance change.
 */
public final class FightModel {
    private FightModel() {}

    // ---- how the fighters behave ----------------------------------------------------------------------------

    /** Share of a player's blows that land when they are in reach and free to strike. */
    private static final double LANDS = 0.9;
    /** A companion bites once a second. */
    private static final int BITE_TICKS = 20;
    /** Back in reach this long after stepping out of a wide move, after a charge ran past, and after the roar threw them. */
    private static final int AFTER_WIDE = 12, AFTER_CHARGE = 20, AFTER_ROAR = 40;
    /** A Runner or Flier needs this long to dart in at an open boss. */
    private static final int DART = 8;
    /** The target of a move stops to answer it this long before it lands: they see the glint. */
    private static final int ANSWERS = MoveRules.AIM_LOCK_HEAVY + 2;
    /** A boss's roar takes this off every bite for a while (Weakness I). Players are only slowed. */
    private static final double ROAR_WEAKENS = 4;
    /** How long a charge or pounce is under way. */
    private static final int LEAP = 12;
    /** A fight that takes longer than this is lost, ticks. */
    private static final int GIVES_UP = 20 * 900;
    private static final int RUNS = 40;

    /** A boss as the game sets it up. */
    record Boss(String name, Plan plan, BossHide.Body hide, Sides sides, List<Kind> moves, Signature signature, double health, double armour, double toughness, double attack, BossPhases.Temper temper) {
        Boss(String name, Plan plan, BossHide.Body hide, Sides sides, List<Kind> moves, Signature signature, double health, double armour, double toughness, double attack) {
            this(name, plan, hide, sides, moves, signature, health, armour, toughness, attack, BossPhases.Temper.USUAL);
        }

        /** The chief of a rival tribe or city: no tough hide, and a smaller stagger bar. */
        boolean champion() { return plan == Plan.TRIBE_CHAMPION || plan == Plan.CITY_CHAMPION; }

        Boss health(double h) { return new Boss(name, plan, hide, sides, moves, signature, h, armour, toughness, attack, temper); }

        /** As it is in the arena of a land this hard. */
        Boss in(dev.primordia.core.crown.Crown.Step s) { return new Boss(name, plan, hide, sides, moves, signature, StageGoals.APEX_HEALTH * s.health, armour, toughness, s.attack, s.temper); }
    }

    /** One companion. {@code taunts}: it can Stand guard. {@code jaws}: it bites harder where the boss is soft or open. */
    record Ally(Place place, double bite, boolean taunts, boolean jaws) {}

    /**
     * A war party's kin and the guards they meet. Each guard keeps one of the kin to itself while it stands, and at most
     * {@link ChampionRules#KIN_PLACES} of the others are on the champion; the rest help with the guards.
     *
     * @param guard a guard's health
     */
    record War(int kin, int guards, double guard) {}

    /** Share of a kin's bites at a guard that count: they step out, chase and are thrown back. */
    private static final double KIN_LANDS = 0.6;

    /** One player and their pack; {@code hit} every {@code interval} seconds, with a {@code bow} from out of reach or by hand. */
    record Side(double hit, double interval, List<Ally> pack, boolean bow) {
        Side(double hit, double interval, List<Ally> pack) { this(hit, interval, pack, false); }
    }

    /**
     * What came of it, on average.
     *
     * @param open      share of the fight the boss lay open
     * @param falls     times its stagger bar filled
     * @param guarded   share of the players' blows that met a closed side
     * @param byPack    share of its health the companions took
     * @param byWaiters the same for Runners and Fliers alone
     * @param heavies   heavy or signature moves it made a minute
     * @param stamina   the least stamina the player it hunts had left, answering every move
     */
    record Result(double seconds, double open, double falls, double guarded, double byPack, double byWaiters, double heavies, double stamina, Map<Kind, Integer> made) {}

    static Result fight(Boss b, List<Side> sides) { return fight(b, sides, null); }

    /** With a war party, whose kin on the champion are the sides' companions, as many as are free. */
    static Result fight(Boss b, List<Side> sides, War war) {
        double s = 0, o = 0, f = 0, g = 0, p = 0, w = 0, h = 0, st = 0;
        Map<Kind, Integer> made = new EnumMap<>(Kind.class);
        for (int i = 0; i < RUNS; i++) {
            Result r = new Run(b, sides, war, new Random(i)).play();
            s += r.seconds / RUNS;
            o += r.open / RUNS;
            f += r.falls / RUNS;
            g += r.guarded / RUNS;
            p += r.byPack / RUNS;
            w += r.byWaiters / RUNS;
            h += r.heavies / RUNS;
            st += r.stamina / RUNS;
            r.made.forEach((k, n) -> made.merge(k, n, Integer::sum));
        }
        made.replaceAll((k, n) -> Math.round((float) n / RUNS));
        return new Result(s, o, f, g, p, w, h, st, made);
    }

    private static final class Fighter {
        final boolean player;
        final Ally ally;
        final double hit, every;
        final int side;
        final boolean bow;
        double next;
        /** Not in reach until then. */
        int away;
        int hurtUntil;
        /** With a guard, not the champion. */
        boolean busy;
        double lastHurt;

        Fighter(boolean player, Ally ally, double hit, double every, int side, boolean bow, Random r) {
            this.player = player;
            this.ally = ally;
            this.hit = hit;
            this.every = every;
            this.side = side;
            this.bow = bow;
            next = r.nextDouble() * every;
        }

        boolean waits() { return ally != null && dev.primordia.core.companion.PackPlaces.waitsForOpening(ally.place); }
    }

    private enum State { FREE, TELL, STRIKE, REST, DOWN }

    private static final class Run {
        final Boss b;
        final Random r;
        final List<Fighter> all = new ArrayList<>();
        final double max;
        double health, stagger;
        /** Past the game's limit on health a boss takes less instead ({@code BossCoop}). */
        final double takes;
        final Map<Kind, Integer> used = new EnumMap<>(Kind.class);
        final Map<Kind, Integer> made = new EnumMap<>(Kind.class);
        final EvadeRules.Stamina stamina = new EvadeRules.Stamina();
        int t, until, phase = 1, stunnedIn, lastOpen, lastStruck, signatureAt, tauntUntil, tauntReady;
        State state = State.FREE;
        Kind kind, last;
        boolean signing;
        int row = 1;
        int owed, rest;
        final List<Kind> left = new ArrayList<>();
        Fighter target;
        double openTicks, falls, blows, met, pack, waiters, heavies, least = EvadeRules.STAMINA;
        int rearSoft, weakUntil, lights;

        final War war;
        /** Health left to the guards together. */
        double guards;

        Run(Boss b, List<Side> sides, War war, Random r) {
            this.war = war;
            guards = war == null ? 0 : war.guards * war.guard;
            this.b = b;
            this.r = r;
            for (int i = 0; i < sides.size(); i++) {
                Side s = sides.get(i);
                all.add(new Fighter(true, null, s.hit, s.interval * 20, i, s.bow, r));
                for (Ally a : s.pack) all.add(new Fighter(false, a, a.bite, BITE_TICKS, i, false, r));
            }
            double tough = b.health * (1 + BossPhases.toughness(sides.size()));
            max = Math.min(1024, tough);
            takes = max / tough;
            health = max;
            target = all.get(0);
            until = r.nextInt(20);
        }

        Result play() {
            double ends = b.plan == Plan.CITY_CHAMPION ? max * SiegeRules.CHIEF_YIELDS : 0;
            for (t = 0; health > ends && t < GIVES_UP; t++) {
                muster();
                boss();
                for (Fighter f : all) strike(f);
                stagger = StaggerRules.decay(stagger, capacity(), t - lastStruck);
                stamina.tick(t, EvadeRules.STAMINA, EvadeRules.REFILL / 20);
                if (open()) {
                    openTicks++;
                    if (state == State.DOWN || rest >= Weight.HEAVY.recovery * BossPhases.LAST_REST) lastOpen = t;
                }
            }
            return new Result(t / 20.0, openTicks / t, falls, met / Math.max(1, blows), pack / max, waiters / max, heavies * 1200 / t, least, made);
        }

        double capacity() {
            return b.champion() ? StaggerRules.championCapacity(max) : StaggerRules.capacity(max, b.plan == Plan.GIANT ? StageGoals.Rank.GIANT : StageGoals.Rank.APEX);
        }

        /** Who of a war party is free of the guards. */
        void muster() {
            if (war == null) return;
            int standing = (int) Math.ceil(guards / war.guard), free = Math.max(0, war.kin - standing), on = Math.min(ChampionRules.KIN_PLACES, free);
            int n = 0;
            for (Fighter f : all) if (f.ally != null) f.busy = n++ >= on;
            double bite = all.stream().filter(f -> f.ally != null).mapToDouble(f -> f.hit).findFirst().orElse(0);
            guards = Math.max(0, guards - (war.kin - on) * bite * RaidRoles.AURA_DAMAGE_TAKEN * KIN_LANDS / BITE_TICKS);
        }

        /** Whether it has its signature yet. */
        boolean signs() {
            return b.plan == Plan.APEX && phase >= b.temper.signsFrom() || b.plan == Plan.CITY_CHAMPION && phase >= 2 || b.plan == Plan.TRIBE_CHAMPION && health <= max * ChampionRules.RALLY_AT;
        }

        boolean open() { return state == State.REST || state == State.DOWN; }

        void boss() {
            // A companion that can bellows for the boss's attention whenever it may.
            if (t >= tauntReady && !target.player | all.size() > 1) for (Fighter f : all) if (f.ally != null && f.ally.taunts && !f.busy && t >= tauntReady) {
                target = f;
                tauntUntil = t + SignatureMoves.GUARD_TAUNT_TICKS;
                tauntReady = t + SignatureMoves.COOLDOWN_TICKS + r.nextInt(40);
            }
            if (t >= tauntUntil && !target.player) target = all.stream().filter(f -> f.player).skip(r.nextInt((int) all.stream().filter(f -> f.player).count())).findFirst().orElseThrow();
            if (t < until) return;
            switch (state) {
                case TELL -> {
                    state = State.STRIKE;
                    until = t + switch (kind) {
                        case CHARGE, POUNCE, LUNGE -> LEAP;
                        case DOUBLE_SWIPE -> MoveRules.SWIPE_GAP_TICKS;
                        case STOMP -> b.hide == BossHide.Body.GIANT && phase >= 2 ? BossPhases.SECOND_RING_TICKS : 1;
                        case TAIL_WAVE -> dev.primordia.core.companion.ApexMoves.lasts(kind) + (b.hide == BossHide.Body.GIANT && phase >= 2 ? 12 : 0);
                        default -> dev.primordia.core.companion.ApexMoves.lasts(kind);
                    };
                }
                case STRIKE -> struck();
                case REST, DOWN -> {
                    state = State.FREE;
                    until = t + BossMoves.REST_TICKS;
                    signing = false;
                    row = 1;
                    left.clear();
                }
                case FREE -> choose();
            }
        }

        /** The strike is over: everyone goes back in, and it carries on or rests. */
        void struck() {
            if (kind == Kind.FURY) {
                phase = BossPhases.phase(b.plan, health / max);
                stagger = 0;
                for (Fighter f : all) f.away = t + AFTER_ROAR;
            } else if (kind == Kind.CHARGE) for (Fighter f : all) f.away = t + AFTER_CHARGE;
            else if (MoveRules.wide(kind)) for (Fighter f : all) if (f == target || !f.player) f.away = t + AFTER_WIDE;
            if (kind == Kind.ROAR) weakUntil = t + CombatRules.ROAR_EFFECT_TICKS;
            if (kind == Kind.TAIL_SLAM) rearSoft = t + MoveRules.TAIL_SOFT_TICKS;
            if (signing && !left.isEmpty()) {
                make(left.remove(0));
                return;
            }
            if (kind == Kind.CHARGE && b.signature == Signature.NIGHTFALL && !signing && phase > stunnedIn) { // each phase one of its charges ends at a pillar
                stunnedIn = phase;
                rest = MoveRules.WALL_STUN_TICKS;
                state = State.REST;
                until = t + rest;
                return;
            }
            int own = BossHide.rest(b.hide, kind);
            if (!signing && kind != Kind.FURY && !due() && BossPhases.chains(b.plan, phase, b.temper, row)) {
                var next = BossMoves.chain(look(), kind, this::ready);
                if (next != null) {
                    owed = row == 1 ? own : Math.max(owed, own);
                    make(next.move());
                    row++;
                    return;
                }
            }
            rest = signing ? BossPhases.SIGNATURE_REST_TICKS : BossPhases.rest(b.plan, phase, b.temper, row > 1 ? Math.max(owed, own) : own, row > 1);
            state = State.REST;
            until = t + rest;
        }

        boolean due() { return BossPhases.phase(b.plan, health / max) > phase; }

        void choose() {
            if (due()) {
                make(Kind.FURY);
                return;
            }
            if (signs() && t >= signatureAt) {
                signatureAt = t + BossPhases.SIGNATURE_EVERY_TICKS;
                left.addAll(b.signature.moves(b.moves));
                make(left.remove(0));
                signing = true;
                return;
            }
            var c = BossMoves.next(look(), this::ready);
            if (c == null) until = t + 2;
            else make(c.move());
        }

        BossMoves.Fight look() {
            boolean reach = t >= target.away;
            int near = (int) all.stream().filter(f -> t >= f.away && !f.busy && !(f.waits() && !open())).count();
            boolean behind = all.stream().anyMatch(f -> zone(f) == Zone.REAR && t >= f.away && !f.busy);
            return new BossMoves.Fight(b.moves, -1, near, reach, Zone.FRONT, behind, reach ? 2 : 6, last, BossHide.owesOpening(t - lastOpen) || lights >= BossMoves.LIGHTS, false, false);
        }

        boolean ready(Kind k) {
            if (k == Kind.ROAR && all.size() < CreatureTactics.ROAR_CROWD && health > max * CreatureTactics.ROAR_HEALTH) return false;
            if (k == Kind.DUST_KICK && !ready(Kind.CHARGE)) return false;
            int every = switch (k) {
                case SNAP -> 0;
                case CHARGE -> StageGoals.CHARGE_COOLDOWN_TICKS;
                case POUNCE -> CompanionRules.POUNCE_COOLDOWN_TICKS;
                case ROAR -> CreatureTactics.cooldown(CreatureTactics.Move.ROAR);
                case LUNGE -> CreatureTactics.cooldown(CreatureTactics.Move.LUNGE);
                case SPIT -> 80;
                case QUILL_FAN -> 160;
                case ACID_LOB -> 240;
                default -> dev.primordia.core.companion.ApexMoves.cooldown(k);
            };
            return !used.containsKey(k) || t - used.get(k) >= every;
        }

        void make(Kind k) {
            kind = last = k;
            made.merge(k, 1, Integer::sum);
            used.put(k, t);
            state = State.TELL;
            until = t + MoveRules.duration(k, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, false) + (b.temper.holds() > 0 && BossPhases.holds(k) && r.nextInt(BossPhases.HOLDS_ONE_IN) == 0 ? b.temper.holds() : 0);
            lights = k.weight == Weight.LIGHT ? lights + 1 : 0;
            if (k.weight != Weight.LIGHT) heavies++;
            if (!target.player || k == Kind.FURY || k == Kind.ROAR || dev.primordia.core.companion.ApexMoves.harmless(k)) return;
            // Whoever it hunts sidesteps the big ones and braces the rest.
            stamina.spend(k.weight != Weight.LIGHT || !MoveRules.shape(k).blockable() ? EvadeRules.Step.SIDESTEP.cost : EvadeRules.BRACE_LIGHT * (k == Kind.DOUBLE_SWIPE ? 2 : k == Kind.RAKE ? 3 : 1), t);
            least = Math.min(least, stamina.left());
        }

        Zone zone(Fighter f) {
            if (f == target) return Zone.FRONT;
            if (f.player) return Zone.SIDE;
            return switch (f.ally.place) {
                case FRONT -> Zone.FRONT;
                case BEHIND -> Zone.REAR;
                default -> all.indexOf(f) % 2 == 0 ? Zone.REAR : Zone.SIDE;
            };
        }

        /** Whether it can strike now: not while it is out of reach, answering a move or making room for one. */
        boolean free(Fighter f) {
            if (f.bow) return f != target || state != State.TELL && state != State.STRIKE || until - t > ANSWERS;
            if (t < f.away || f.busy) return false;
            if (state == State.DOWN) return true;
            if (state == State.REST) return !f.waits() || t - (until - rest) >= DART;
            if (f.waits()) return false;
            if (state == State.FREE) return true;
            if (kind == Kind.FURY) return state == State.TELL;
            boolean soon = state == State.STRIKE || until - t <= ANSWERS;
            if (f == target) return !soon;
            return !MoveRules.wide(kind) || (f.player ? !soon : false);
        }

        void strike(Fighter f) {
            if (t < f.next || !free(f)) return;
            f.next = t + f.every * (0.95 + 0.1 * r.nextDouble());
            if (f.player && r.nextDouble() > LANDS) return;
            HitKind h = BossHide.hit(b.hide, b.sides, zone(f), open(), t < rearSoft, state == State.TELL && (kind == Kind.STOMP || kind == Kind.AVALANCHE));
            if (f.player) {
                blows++;
                if (h == HitKind.GUARDED) met++;
            }
            double hit = f.ally != null && t < weakUntil ? Math.max(0, f.hit - ROAR_WEAKENS) : f.hit;
            double raw = hit * takes * (f.bow ? BossHide.arrow(b.champion() ? null : b.hide, h, false) : b.champion() ? h.multiplier : BossHide.blow(h)) * (f.ally != null ? MoveRules.biteMultiplier(f.ally.jaws, h) : 1);
            // For half a second after a blow only a harder one from the same player or their pack gets through, and only by the difference.
            Fighter hurts = all.stream().filter(x -> x.side == f.side).findFirst().orElseThrow();
            double through = t < hurts.hurtUntil ? raw - hurts.lastHurt : raw;
            if (through <= 0) return;
            hurts.lastHurt = raw;
            if (t >= hurts.hurtUntil) hurts.hurtUntil = t + 10;
            double did = StageGoals.afterArmour(through, b.armour, b.toughness);
            health -= did;
            if (f.ally != null) pack += did;
            if (f.waits()) waiters += did;
            lastStruck = t;
            if (state == State.DOWN) return;
            if (f.bow) return; // an arrow topples nobody
            stagger += b.champion() ? StaggerRules.fill(raw, h) : BossHide.stagger(raw, h, false);
            if (stagger < capacity()) return;
            stagger = 0;
            falls++;
            state = State.DOWN;
            rest = StaggerRules.COLLAPSE_TICKS;
            until = t + rest;
            lastOpen = t;
            left.clear();
        }
    }

    // ---- the bosses -----------------------------------------------------------------------------------------

    private static List<String> list(String json, String key) {
        var at = Pattern.compile("\"" + key + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (!at.find()) return List.of();
        List<String> out = new ArrayList<>();
        var id = Pattern.compile("\"([^\"]+)\"").matcher(at.group(1));
        while (id.find()) out.add(id.group(1));
        return out;
    }

    /** What the game reads from these parts for a fight. */
    static MoveRules.Body body(Collection<String> parts) throws IOException {
        Set<String> abilities = new HashSet<>();
        List<String> moves = new ArrayList<>();
        Set<MoveRules.Guard> guards = EnumSet.noneOf(MoveRules.Guard.class);
        for (String p : parts) {
            String json = Files.readString(Path.of("src/main/resources/data/primordia/parts/" + p.replace("primordia:", "") + ".json"));
            abilities.addAll(list(json, "abilities"));
            moves.addAll(list(json, "moves"));
            var guard = Pattern.compile("\"guard\"\\s*:\\s*\"([a-z]+)\"").matcher(json);
            if (guard.find()) guards.add(MoveRules.Guard.valueOf(guard.group(1).toUpperCase(java.util.Locale.ROOT)));
        }
        return new MoveRules.Body(MoveRules.movesFor(abilities, moves), Sides.of(guards), abilities);
    }

    private static List<Kind> with(List<Kind> moves, Kind own) {
        List<Kind> all = new ArrayList<>(moves);
        if (!all.contains(own)) all.add(own);
        return all;
    }

    /** An apex, by the name of its design's file. */
    static Boss apex(String design) throws IOException {
        var body = body(list(Files.readString(Path.of("src/main/resources/data/primordia/apex/" + design + ".json")), "parts"));
        var hide = switch (design) {
            case "badlands" -> BossHide.Body.RAVAGER;
            case "snowy" -> BossHide.Body.COLOSSUS;
            case "soul_sand" -> BossHide.Body.RIBWALKER;
            default -> BossHide.Body.PARTS;
        };
        var sign = switch (design) {
            case "badlands" -> Signature.CHARGES;
            case "jungle" -> Signature.AMBUSH;
            case "snowy" -> Signature.WHITEOUT;
            case "soul_sand" -> Signature.DEATH_GLIDE;
            case "selke" -> Signature.PULL_BITE;
            case "reef" -> Signature.OLD_TIDE;
            case "caves" -> Signature.NIGHTFALL;
            case "loft" -> Signature.STORMCIRCLE;
            case "verdance" -> Signature.FALSE_LIGHTS;
            case "kiln" -> Signature.REFORGED;
            case "desert" -> Signature.SINKHOLE;
            case "forest" -> Signature.OLD_GROWTH;
            case "swamp" -> Signature.DEEP_CROAK;
            case "plains" -> Signature.HARVEST;
            case "savanna" -> Signature.HIGH_NOON;
            case "coast" -> Signature.ABANDON_SHIP;
            case "hills" -> Signature.LANDSLIDE;
            case "hush" -> Signature.LIGHTS_OUT;
            case "scald" -> Signature.ERUPTION;
            case "brumal" -> Signature.HERD_MEMORY;
            default -> Signature.HEAVIEST;
        };
        return new Boss(design, Plan.APEX, hide, body.sides(), dev.primordia.core.companion.ApexMoves.moves(sign, dev.primordia.core.companion.ApexMoves.charges(sign) ? with(body.moves(), Kind.CHARGE) : body.moves()), sign, StageGoals.APEX_HEALTH, StageGoals.APEX_ARMOUR, StageGoals.APEX_TOUGHNESS, StageGoals.APEX_ATTACK);
    }

    static final List<String> LAIRS = List.of("badlands", "jungle", "snowy", "desert", "forest", "swamp", "plains", "savanna", "reef", "caves", "coast", "hills"), OTHERS = List.of("soul_sand", "brumal", "hush", "kiln", "scald", "verdance", "selke", "loft");

    static Boss giant(String name, String... parts) throws IOException {
        var body = body(List.of(parts));
        return new Boss(name, Plan.GIANT, BossHide.Body.GIANT, body.sides(), with(body.moves(), name.startsWith("drifting") ? Kind.TAIL_WAVE : Kind.STOMP), Signature.HEAVIEST, name.startsWith("drifting") ? GiantRules.SEA_HEALTH : GiantRules.HEALTH, GiantRules.ARMOUR, GiantRules.TOUGHNESS, GiantRules.ATTACK);
    }

    /** A plain giant, and one whose parts give it more to do than stomp. */
    static List<Boss> giants() throws IOException {
        return List.of(giant("plain giant", "leg_fast", "mouth_basic"), giant("armed giant", "leg_stout", "mouth_tusks", "arm_claw", "detail_frill"),
                giant("drifting giant", "fin_tail", "mouth_filter"), burrower());
    }

    /** One of the diggers of the caves. It goes under from half health on; here it always may. */
    private static Boss burrower() throws IOException {
        Boss b = giant("burrowing giant", "leg_fast", "mouth_basic", "arm_claw");
        return new Boss(b.name, b.plan, b.hide, b.sides, with(b.moves, Kind.UPHEAVAL), b.signature, GiantRules.CAVE_HEALTH, b.armour, b.toughness, b.attack);
    }

    /** Bodies a rival species might have, from plain to well armed. */
    private static final Map<String, List<String>> CHIEFS = new java.util.LinkedHashMap<>();
    static {
        CHIEFS.put("plain", List.of("leg_fast", "mouth_basic"));
        CHIEFS.put("clawed", List.of("leg_fast", "mouth_basic", "arm_claw"));
        CHIEFS.put("armed", List.of("leg_stout", "mouth_tusks", "arm_claw", "detail_frill"));
    }

    static List<Boss> chiefs() throws IOException {
        List<Boss> out = new ArrayList<>();
        for (Plan plan : List.of(Plan.TRIBE_CHAMPION, Plan.CITY_CHAMPION)) for (var c : CHIEFS.entrySet()) {
            var body = body(c.getValue());
            double health = plan == Plan.CITY_CHAMPION ? ChampionRules.CITY_HEALTH : RivalRules.CHIEF_MIN_HEALTH, armour = plan == Plan.CITY_CHAMPION ? ChampionRules.CITY_ARMOUR : RivalRules.CHIEF_MIN_ARMOUR;
            out.add(new Boss(c.getKey() + (plan == Plan.CITY_CHAMPION ? " city" : " tribe"), plan, BossHide.Body.PARTS, body.sides(), with(body.moves(), Kind.CHARGE), Signature.HEAVIEST, health, armour, 0, plan == Plan.CITY_CHAMPION ? ChampionRules.CITY_ATTACK : RivalRules.CHIEF_MIN_ATTACK));
        }
        return out;
    }

    /** A guard of theirs, in health. */
    static final double GUARD_HEALTH = 40;
    static final int TRIBE_GUARDS = 6, HONOUR_GUARDS = 2;
    static final int[] PARTIES = {4, 10, 16};

    // ---- the players ----------------------------------------------------------------------------------------

    /** A middling companion's bite before its owner's level counts. */
    private static final double BITE = 5;

    static List<Ally> pack(int level, Place... places) {
        double bite = BITE * (1 + Might.ownerBonus(level));
        return java.util.Arrays.stream(places).map(p -> new Ally(p, bite, p == Place.FRONT, p != Place.FRONT)).toList();
    }

    /**
     * A player who strikes with their body, in armour of their stage.
     *
     * @param raw    the body's attack over a bare hand
     * @param tier   of the made weapon they wear, or 0 with an iron sword in hand
     * @param claws  their Claws skill, 0 to 300
     * @param learnt what talents, Prowess and books multiply their blows by besides, before the most there is at a boss
     */
    static Side player(double raw, int tier, double claws, double learnt, int level, Place... pack) {
        double gain = CombatRules.learnt(1, (1 + SkillRules.damage(Skill.CLAWS, claws)) * learnt);
        if (tier == 0) return new Side((1 + CombatRules.playerBodyAttack(raw) + CombatRules.held(5, false)) * gain, .5, pack(level, pack));
        WeaponStats w = WeaponStats.of(Design.of(List.of(Piece.HOOKED_RAKE, Piece.LONG_HOOK, Piece.TWIN_SICKLE, Piece.CLEAVER).get(tier - 1)), Quality.PLAIN);
        return new Side(w.blow(raw) * gain, 1 / Math.min(2, w.rate() * (1 + SkillRules.blows(claws))), pack(level, pack));
    }

    /** A level-3 creature with a sword, who meets a giant. */
    static Side young(Place... pack) { return player(6, 0, 30, 1, 3, pack); }

    /** A fully grown body with nothing on it or in its hand, whom the arenas are set for, and its health and defence. */
    static Side bare(Place... pack) { return new Side((1 + CombatRules.playerBodyAttack(12)) * (1 + SkillRules.damage(Skill.CLAWS, 100)), .5 / (1 + SkillRules.blows(100)), pack(5, pack)); }

    static final double BARE_HEALTH = 30, BARE_DEFENCE = 6;

    /** A grown creature with a bone weapon, who faces the apex. */
    static Side grown(Place... pack) { return player(10, 1, 60, 1, 4, pack); }

    /** With everything there is to learn and wear, which is held to {@link CombatRules#LEARNT_MOST_AT_BOSSES}. */
    static Side finished(Place... pack) { return player(16, 4, 300, 1.8, 4, pack); }

    /** The strongest bow there is, Power V, at full draw. */
    static Side archer(Place... pack) { return new Side(19, 1.15, pack(4, pack), true); }

    /** A player of the stage {@code chief} belongs to: iron against a tribe, diamond against a city. */
    static Side stage(Boss chief, Place... pack) { return chief.plan == Plan.CITY_CHAMPION ? player(12, 3, 150, 1, 4, pack) : player(10, 2, 90, 1, 3, pack); }

    /** The same with companions of their own. */
    static Side pack(Boss chief) {
        return stage(chief, Place.FRONT, Place.FLANK, Place.FLANK);
    }

    static War war(Boss chief, int kin) { return new War(kin, chief.plan == Plan.CITY_CHAMPION ? HONOUR_GUARDS : TRIBE_GUARDS, GUARD_HEALTH); }

    private static void row(String who, Boss b, List<Side> sides) { row(who, b, sides, null); }

    private static void row(String who, Boss b, List<Side> sides, War war) {
        Result r = fight(b, sides, war);
        System.out.printf("%-12s %-22s %4.0f s  open %2.0f%%  falls %.1f  closed %2.0f%%  pack %2.0f%% (waiters %2.0f%%)  heavies/min %4.1f  stamina %3.0f  %s%n", b.name, who, r.seconds, 100 * r.open, r.falls, 100 * r.guarded,
                100 * r.byPack, 100 * r.byWaiters, r.heavies, r.stamina, r.made);
    }

    /** The kin a champion has round it at most. */
    static Side kin(Side player) { return new Side(player.hit, player.interval, pack(3, Place.FLANK, Place.FLANK, Place.FLANK)); }

    public static void main(String[] args) throws IOException {
        for (Boss b : chiefs()) {
            Side p = stage(b);
            row("alone", b, List.of(p));
            row("pack of three", b, List.of(pack(b)));
            for (int n : PARTIES) row("war party of " + n, b, List.of(kin(p)), war(b, n));
            row("two and a party of 10", b, List.of(kin(p), p), war(b, 10));
        }
        Side pack = grown(Place.FRONT, Place.FLANK, Place.FLANK), darts = grown(Place.FRONT, Place.CIRCLE, Place.BEHIND);
        List<String> all = new ArrayList<>(LAIRS);
        all.addAll(OTHERS);
        for (String d : all) {
            Boss b = apex(d);
            row("alone", b, List.of(grown()));
            row("pack of three", b, List.of(pack));
            row("with runner and flier", b, List.of(darts));
            row("two players", b, List.of(pack, pack));
            row("four players", b, List.of(pack, pack, pack, pack));
        }
        for (Boss b : giants()) {
            row("alone", b, List.of(young()));
            row("pack of two", b, List.of(young(Place.FRONT, Place.FLANK)));
            row("bruiser and runner", b, List.of(young(Place.FRONT, Place.CIRCLE)));
            row("two players", b, List.of(young(Place.FRONT, Place.FLANK), young(Place.FRONT, Place.FLANK)));
        }
    }
}

package dev.primordia.neoforge.dwell;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ElementsPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.vanilla.MonsterReads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The elements on a player's own body ({@code docs/elements.md}): breath under water is Minecraft's own, made to last
 * as long as the body's parts let it; Wet, Dark and Glare are kept here and told to their own player. A player with no
 * creature body, and a Spawnling in its Tide Pool, are left as they are.
 */
public final class PlayerElements {
    private PlayerElements() {}

    /** The sense and the dryness last told to each player. */
    private static final ServerScoped<Map<UUID, ElementsPayload>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: worked out again within half a second
    /** Who has struck each player lately, and until when it is no surprise. */
    private static final ServerScoped<Map<UUID, Map<UUID, Long>>> struck = ServerScoped.perPlayer(HashMap::new); // memory-only: a fight is over by a restart

    private static final int SENSE_EVERY = 10, NOTICE_EVERY = 40;
    /** The furthest a glowing body is ever noticed from. */
    private static final double MOST_NOTICED = 48;

    private static final ElementsPayload CLEAR = new ElementsPayload(0, Elements.Sense.CLEAR.id());

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerElements::breathe);
        NeoForge.EVENT_BUS.addListener(PlayerElements::tick);
        NeoForge.EVENT_BUS.addListener(PlayerElements::visibility);
        // Before anything else at login gives the player a body or a part.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) greet(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            if (!e.isEndConquered()) dry(p, 0);
            told.get().remove(p.getUUID()); // the client's copy went with the old player
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            told.get().remove(e.getEntity().getUUID());
            struck.get().remove(e.getEntity().getUUID());
        });
    }

    public static boolean on() { return PrimordiaConfig.get(PrimordiaConfig.ELEMENTS); }

    public static boolean relaxed() { return PrimordiaConfig.get(PrimordiaConfig.RELAXED_ELEMENTS); }

    /** A player's body as the elements see it, on either side. */
    public static Elements.Body body(Player p) { return new Elements.Body(Forms.get(p).born(), Forms.abilities(p)); }

    /** Whether the elements mean anything to this player now. */
    private static boolean feels(Player p) { return on() && Forms.isEvolved(p) && !Stages.isSpawnling(p); }

    // ---- breath --------------------------------------------------------------------------------------------------

    /** Runs on the client too, so the bubbles don't jump between the server's word and its own count. */
    private static void breathe(LivingBreatheEvent e) {
        if (e.getEntity() instanceof CreatureEntity c && !e.canBreathe() && on() && c.isEyeInFluid(FluidTags.WATER)) {
            hold(e, c.elements().body().breathSeconds(relaxed()));
            return;
        }
        if (!(e.getEntity() instanceof Player p) || e.canBreathe() || !p.isEyeInFluid(FluidTags.WATER) || !feels(p)) return;
        int seconds = body(p).breathSeconds(relaxed());
        if (seconds == 0) e.setCanBreathe(true);
        else hold(e, seconds);
    }

    /** Makes the breath last so many seconds. The last bubble gone, it drowns at Minecraft's own pace. */
    private static void hold(LivingBreatheEvent e, int seconds) {
        LivingEntity who = e.getEntity();
        if (seconds > 0 && who.getAirSupply() > 0 && who.tickCount % Elements.breathEvery(seconds) != 0) e.setConsumeAirAmount(0);
    }

    // ---- wet, dark and glare -------------------------------------------------------------------------------------

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % SENSE_EVERY != 0) return;
        boolean feels = feels(p) && !dev.primordia.neoforge.arena.TestFights.in(p) && !p.isCreative() && !p.isSpectator() && p.isAlive();
        if (p.tickCount % 20 == 0) wetSecond(p, feels);
        ElementsPayload now = feels ? new ElementsPayload((float) dry(p), look(p).id()) : CLEAR;
        if (!now.equals(told.get().getOrDefault(p.getUUID(), CLEAR)) || p.tickCount % 200 == 0 && !now.equals(CLEAR)) Net.send(p, now);
        told.get().put(p.getUUID(), now);
        if (feels && p.tickCount % NOTICE_EVERY == 0 && Forms.has(p, Abilities.GLOW)) noticed(p);
    }

    /** How dried out a player is, 0 to 1. */
    public static double dry(Player p) { return p.getData(Primordia.ELEMENTS).dry(); }

    public static void dry(ServerPlayer p, double now) {
        if (dry(p) != now) p.setData(Primordia.ELEMENTS, p.getData(Primordia.ELEMENTS).dry(now));
    }

    private static void wetSecond(ServerPlayer p, boolean feels) {
        if (!feels) {
            if (!on() || !Forms.isEvolved(p) || Stages.isSpawnling(p)) dry(p, 0);
            return;
        }
        if (Forms.isDowned(p)) return;
        boolean wrapped = p.hasEffect(LowGear.WRAPPED);
        if (wrapped && p.isInWaterOrBubble()) LowGear.soak(p); // the wrap drinks its fill again
        double before = dry(p), after = Elements.dry(before, body(p).wetSeconds(relaxed()),
                p.isInWaterOrBubble() ? Elements.Footing.WATER : wrapped || p.isInWaterOrRain() ? Elements.Footing.RAIN : Elements.Footing.DRY);
        dry(p, after);
        if (before < 0.5 && after >= 0.5) Notify.bar(p, Notify.Tone.DANGER, "elements.drying");
        if (after >= 1) p.hurt(p.damageSources().dryOut(), Elements.WET_HURT);
    }

    /** What the light does to a player's sight now, as last worked out. */
    public static Elements.Sense sense(Player p) {
        ElementsPayload t = told.get().get(p.getUUID());
        return t == null ? Elements.Sense.CLEAR : Elements.Sense.byId(t.sense());
    }

    private static Elements.Sense look(ServerPlayer p) {
        var level = p.level();
        // The Nether and the End have no light of the sky's and are lit all the same, as are a ship's rooms and space.
        if (!level.dimensionType().hasSkyLight() || p.hasEffect(MobEffects.NIGHT_VISION)) return Elements.Sense.CLEAR;
        BlockPos eyes = BlockPos.containing(p.getEyePosition());
        Elements.Body body = body(p);
        // Minecraft's own Darkness, such as the Nightbellow's roar brings, puts out every light, and a body's own glow with them.
        if (p.hasEffect(MobEffects.DARKNESS)) return body.snuffed().sense(0, false, false);
        if (p.isEyeInFluid(FluidTags.WATER) && body.seesUnderWater()) return Elements.Sense.CLEAR;
        int light = level.getMaxLocalRawBrightness(eyes);
        boolean sun = !body.bearsGlare() && level.isDay() && !level.isRaining() && level.canSeeSky(eyes);
        return body.sense(light, light < Elements.DARK_BELOW && !body.seesInDark() && (LowGear.litBy(p) || glowNear(p)), sun);
    }

    private static boolean glowNear(ServerPlayer p) {
        return !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(Elements.GLOW_RANGE), o -> o != p && o.isAlive()
                && o.distanceTo(p) <= Elements.GLOW_RANGE
                && (LowGear.litBy(o) || (o instanceof CreatureEntity c ? c.has(Abilities.GLOW) : o instanceof Player other && Forms.has(other, Abilities.GLOW)))).isEmpty();
    }

    // ---- being seen ----------------------------------------------------------------------------------------------

    /** Whoever looks for a glowing body finds it from further off. A monster that reads bodies counts the glow with the rest of it. */
    private static void visibility(LivingEvent.LivingVisibilityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getLookingEntity() != null && feels(p) && Forms.has(p, Abilities.GLOW)
                && !MonsterReads.notices(e.getLookingEntity(), p)) e.modifyVisibility(Elements.GLOW_NOTICED);
    }

    /** Hunters look only as far as they ever do, so those past that are told of a glowing body here. */
    private static void noticed(ServerPlayer p) {
        if (p.isInvisible() || dev.primordia.neoforge.form.Stealth.isHidden(p)) return;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(MOST_NOTICED), m -> m instanceof Enemy && m.getTarget() == null && !m.isNoAi())) {
            if (MonsterReads.notices(m, p)) continue; // it looks as far as it should by itself
            var range = m.getAttribute(Attributes.FOLLOW_RANGE);
            if (range == null || m.distanceTo(p) > Math.min(MOST_NOTICED, range.getValue() * Elements.GLOW_NOTICED)) continue;
            if (m.canAttack(p) && m.hasLineOfSight(p)) m.setTarget(p);
        }
    }

    /**
     * Whether a creature's blow comes from out of a player's sight: it sees where they can't, and hasn't struck them
     * lately. Counts the blow.
     */
    public static boolean surprises(CreatureEntity c, ServerPlayer p) {
        long now = p.level().getGameTime();
        var by = struck.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        by.values().removeIf(until -> until <= now);
        boolean first = by.put(c.getUUID(), now + Elements.SURPRISE_SECONDS * 20L) == null;
        if (!first) return false;
        Elements.Body body = c.elements().body();
        return switch (sense(p)) {
            case DARK -> body.seesInDark();
            case GLARE -> body.bearsGlare();
            case CLEAR -> false;
        };
    }

    // ---- swimmers from before gills ------------------------------------------------------------------------------

    /**
     * The first time a player is seen since only gills keep a body from drowning: one whose body swims has Gill slits
     * for nothing, as it never used to drown.
     */
    static void greet(ServerPlayer p) {
        ElementsData d = p.getData(Primordia.ELEMENTS);
        if (d.greeted() || !on()) return;
        p.setData(Primordia.ELEMENTS, d.greet());
        // A Spawnling's fins never kept it from drowning, its pool did, and it hasn't lived ashore yet.
        if (Stages.isSpawnling(p) || !Forms.has(p, Abilities.SWIM) || Evolution.get(p).unlockedParts().contains(GILL_SLITS)) return;
        if (Progression.unlockPart(p, GILL_SLITS)) Notify.chat(p, Notify.Tone.HINT, "elements.free_gills");
    }

    public static final String GILL_SLITS = "primordia:gill_slits";

    // ---- the Test menu and tests ---------------------------------------------------------------------------------

    /** Makes a player's species one born to another element. */
    public static void bear(ServerPlayer p, Dwelling element) {
        p.setData(Primordia.FORM, Forms.get(p).bornTo(element));
        Forms.sync(p);
    }

    /** One second of Wet for a player, as the tick gives. */
    public static void secondForTest(ServerPlayer p) { wetSecond(p, feels(p)); }

    public static void greetForTest(ServerPlayer p) { greet(p); }
}

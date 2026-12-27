package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.RivalRaidRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.ThiefRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Food thieves ({@link ThiefRules}): one member of a rival gone cold walks in by day for the Totem's food. It fights
 * nobody. Any blow turns it, and one struck on its way out drops what it took. It costs neither side any goodwill, and
 * the rival no member, so the only stake is the food.
 */
public final class FoodThieves {
    private FoodThieves() {}

    static final String TAG = "PrimordiaFoodThief";

    /** One thief: whose food, who sent it, what it carries and, once it has turned, until when it runs. */
    private static final class Thief {
        final UUID tribe, rival;
        final CreatureEntity body;
        int carries;
        long runsUntil;
        /** Where it came in from, to go back to. */
        BlockPos from;

        Thief(UUID tribe, UUID rival, CreatureEntity body) {
            this.tribe = tribe;
            this.rival = rival;
            this.body = body;
        }

        boolean turned() { return runsUntil != 0; }
    }

    private static final ServerScoped<Map<UUID, Thief>> OUT = ServerScoped.of(() -> new HashMap<>()); // memory-only: a restart sends a thief home, and the saved day keeps a second one away

    static void register() {
        // The day's roll runs on the wild events director's clock and switch (its food_thief event).
        WorldClock.every(20, FoodThieves::check);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().getBoolean(TAG) && !OUT.get().containsKey(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() != null && isThief(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getSource().getEntity() != null && !e.getEntity().level().isClientSide()) {
                Thief t = OUT.get().get(e.getEntity().getUUID());
                if (t != null) struck(t, e.getSource().getEntity());
            }
        });
    }

    public static boolean isThief(Entity e) {
        return e.getPersistentData().getBoolean(TAG);
    }

    /** Once a second, from the wild events director: each tribe whose day it is, and whose chief is home, gets its thief. */
    public static void dayRoll(MinecraftServer server, double chance) {
        dayRoll(server, chance, WorldClock.dayTime(server));
    }

    /** As above, at this time of day (tests pass their own). */
    public static void dayRoll(MinecraftServer server, double chance, long dayTime) {
        if (!dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server)) return;
        RivalSavedData data = RivalSavedData.get(server);
        long today = dev.primordia.core.clock.WorldCalendar.day(dayTime);
        for (Tribe t : TribeSavedData.get(server).all()) {
            if (!ThiefRules.mayCome(dayTime, chiefHome(server, t), t.population(), t.food(), data.lastThiefDay(t.id()))
                    || !ThiefRules.rolls(t.id(), today, chance)
                    || RivalRaids.raidOn(t.id()).isPresent()
                    || dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent()) continue;
            Optional<RivalTribe> from = ThiefRules.sender(data.of(t.id()), r -> Rivals.meter(server, r));
            if (from.isEmpty() || RivalMusic.performing(from.get().id())) continue;
            if (send(server, t, from.get()) != null) data.thiefCame(t.id(), today);
        }
    }

    private static boolean chiefHome(MinecraftServer server, Tribe t) {
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        return chief != null && chief.level().dimension().location().toString().equals(t.totem().dim())
                && chief.blockPosition().distSqr(Tribes.totemPos(t)) <= RivalRaidRules.CHIEF_RANGE * RivalRaidRules.CHIEF_RANGE;
    }

    /** A thief from {@code rival} sets out for the tribe's food from the side its camp lies, or null if it can't appear there. */
    private static CreatureEntity send(MinecraftServer server, Tribe t, RivalTribe rival) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null || !level.isLoaded(Tribes.totemPos(t)) || !Tribes.totemStands(level, t) || SeaCamp.at(level, t)) return null; // it can't dive
        Optional<Genome> body = SpeciesRegistry.get(server).find(rival.species()).map(s -> s.body());
        double toward = Math.atan2(rival.camp().z() - t.totem().z(), rival.camp().x() - t.totem().x());
        if (body.isEmpty() || !level.isLoaded(out(t, toward, ThiefRules.SPAWN_DISTANCE))) return null;
        BlockPos at = CampWay.arrival(level, Tribes.totemPos(t), toward, ThiefRules.SPAWN_DISTANCE, List.of());
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.setGenome(body.get());
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        track(c, t, rival);
        OUT.get().get(c.getUUID()).from = at;
        if (!level.addFreshEntity(c)) {
            OUT.get().remove(c.getUUID());
            return null;
        }
        level.playSound(null, at, PrimordiaSounds.PROWLER_HOWL.get(), SoundSource.HOSTILE, 1.0f, 1.3f);
        boolean watched = TribeRoles.work(server, t).built(HutKind.WATCH_POST) > 0;
        for (ServerPlayer p : TribeTools.side(server, t)) {
            if (watched) Notify.alert(p, List.of(body.get()), "tribe.food_thieves.coming_from", rival.name(), NightProwlers.compass(Math.atan2(at.getZ() - t.totem().z(), at.getX() - t.totem().x())));
            else Notify.alert(p, List.of(body.get()), "tribe.food_thieves.coming", rival.name());
        }
        return c;
    }

    private static BlockPos out(Tribe t, double angle, int distance) {
        return new BlockPos(t.totem().x() + (int) Math.round(Math.cos(angle) * distance), t.totem().y(), t.totem().z() + (int) Math.round(Math.sin(angle) * distance));
    }

    /** Makes {@code c} a thief from {@code rival} after {@code t}'s food: members go for it as they do for a prowler. */
    public static void track(CreatureEntity c, Tribe t, RivalTribe rival) {
        c.setGroupOwner(Owner.settlement(rival.id()));
        c.setCustomName(Component.literal(rival.name() + " thief").withStyle(ChatFormatting.GOLD));
        c.getPersistentData().putBoolean(TAG, true);
        c.getPersistentData().putBoolean(NightProwlers.TAG, true);
        c.restrictTo(Tribes.totemPos(t), 1);
        OUT.get().put(c.getUUID(), new Thief(t.id(), rival.id(), c));
    }

    /** Every second: a thief at the Totem helps itself and runs; one far enough off, or out after dark, is gone. */
    public static void check(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Thief x : List.copyOf(OUT.get().values())) {
            CreatureEntity c = x.body;
            Optional<Tribe> t = TribeSavedData.get(server).get(x.tribe);
            Optional<RivalTribe> rival = RivalSavedData.get(server).get(x.rival);
            boolean late = x.turned() ? now >= x.runsUntil : WorldClock.isNight(server) && !dev.primordia.neoforge.util.SharedTestWorld.is(server);
            if (!c.isAlive() || t.isEmpty() || rival.isEmpty() || late) {
                leave(x);
                continue;
            }
            double off = Math.sqrt(c.blockPosition().distSqr(Tribes.totemPos(t.get())));
            if (x.turned()) {
                if (off >= ThiefRules.GONE) leave(x);
                else run(x, t.get(), rival.get());
            } else if (off <= ThiefRules.REACH) {
                x.carries = Tribes.takeFood(server, x.tribe, ThiefRules.STEAL_FOOD);
                RivalSavedData.get(server).put(rival.get().gather(x.carries));
                c.level().playSound(null, c.blockPosition(), PrimordiaSounds.PROWLER_RAID.get(), SoundSource.HOSTILE, 1.0f, 1.2f);
                for (ServerPlayer p : TribeTools.side(server, t.get())) Notify.alert(p, "tribe.food_thieves.took", rival.get().name(), x.carries);
                turn(x, t.get(), rival.get());
            } else if (c.level() instanceof ServerLevel level && (c.getNavigation().isDone() || CampGround.covered(level, Tribes.totemPos(t.get())))) {
                CampWay.approach(level, c, Tribes.totemPos(t.get()), 1.1);
            }
        }
    }

    /** Any blow turns it; on its way out it drops what it took. */
    private static void struck(Thief x, Entity by) {
        MinecraftServer server = x.body.getServer();
        Optional<Tribe> t = TribeSavedData.get(server).get(x.tribe);
        Optional<RivalTribe> rival = RivalSavedData.get(server).get(x.rival);
        if (t.isEmpty() || rival.isEmpty() || x.turned() && x.carries == 0) return;
        KinStories.beat(server, by, x.rival, dev.primordia.core.tribe.KinStory.Kind.CAUGHT_THIEF);
        boolean had = x.carries > 0;
        if (had) {
            Tribes.storeFood(server, x.tribe, x.carries);
            RivalSavedData.get(server).put(rival.get().paid(x.carries));
            x.carries = 0;
        }
        for (ServerPlayer p : TribeTools.side(server, t.get()))
            Notify.news(p, Notify.Tone.NEWS, had ? "tribe.food_thieves.dropped" : "tribe.food_thieves.chased_off");
        turn(x, t.get(), rival.get());
    }

    /** It gives up on the food and makes for home; the tribe lets it go. */
    private static void turn(Thief x, Tribe t, RivalTribe rival) {
        if (!x.turned()) x.runsUntil = x.body.getServer().overworld().getGameTime() + ThiefRules.RUN_TICKS;
        x.body.getPersistentData().remove(NightProwlers.TAG);
        x.body.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ThiefRules.RUN_TICKS, 1, false, false));
        for (CreatureEntity m : x.body.level().getEntitiesOfClass(CreatureEntity.class, new AABB(x.body.blockPosition()).inflate(ThiefRules.GONE), m -> m.getTarget() == x.body))
            m.setTarget(null);
        run(x, t, rival);
    }

    private static void run(Thief x, Tribe t, RivalTribe rival) {
        x.body.runFrom(null); // it stops for nobody
        if (x.from != null && x.body.level() instanceof ServerLevel level && CampGround.covered(level, Tribes.totemPos(t))) {
            x.body.restrictTo(x.from, 1);
            CampWay.retreat(level, x.body, Tribes.totemPos(t), x.from, 1.4);
            return;
        }
        BlockPos home = out(t, Math.atan2(rival.camp().z() - t.totem().z(), rival.camp().x() - t.totem().x()), ThiefRules.GONE + 4);
        x.body.restrictTo(home, 1);
        x.body.getNavigation().moveTo(home.getX() + 0.5, x.body.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getX(), home.getZ()), home.getZ() + 0.5, 1.4);
    }

    private static void leave(Thief x) {
        OUT.get().remove(x.body.getUUID());
        if (!x.body.isAlive() || !(x.body.level() instanceof ServerLevel level)) return;
        level.sendParticles(ParticleTypes.POOF, x.body.getX(), x.body.getY() + 0.5, x.body.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
        x.body.discard();
    }

    /** For tests: the thief after this tribe's food, or null. */
    public static CreatureEntity forTestsThief(UUID tribe) {
        return OUT.get().values().stream().filter(x -> x.tribe.equals(tribe)).map(x -> x.body).findFirst().orElse(null);
    }
}

package dev.primordia.neoforge.civ.influence;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Games (win-routes 3.3, after Mount &amp; Blade's arena and Crusader Kings' tournaments): three bouts on your stage
 * against a neighbour's sparring partner, veteran and champion, in that city's body. A fighter yields at 30% health
 * before any real harm; a bout that runs a minute goes on points. Each bout won is a star. The host is rested back to
 * full health before each bout, and the champion fights only the host: no one else can hurt it.
 */
public final class Games {
    private Games() {}

    public static final String TAG = "PrimordiaChampion";
    static final ResourceLocation HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_health"),
            DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_damage");

    static void register() {
        NeoForge.EVENT_BUS.addListener(Games::hurt);
        NeoForge.EVENT_BUS.addListener(Games::joined);
        NeoForge.EVENT_BUS.addListener(RivalGames::attack);
        NeoForge.EVENT_BUS.addListener(RivalGames::commands);
    }

    // ---- who sends the champions -------------------------------------------------------------------------------

    /** The first guest of honour, or else the nearest city you have met and don't hold. */
    static Optional<RivalCity> rival(MinecraftServer server, Town t, java.util.List<UUID> guests) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID g : guests) {
            Optional<RivalCity> c = data.get(g);
            if (c.isPresent()) return c;
        }
        RivalCity best = null;
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            Optional<CityStanding> st = data.existing(id, t.id());
            if (c.isEmpty() || st.isEmpty() || !st.get().met() || st.get().holds()) continue;
            if (best == null || Influence.distance(t, c.get()) < Influence.distance(t, best)) best = c.get();
        }
        return Optional.ofNullable(best);
    }

    // ---- the bouts ---------------------------------------------------------------------------------------------

    /** Moves the Games on; returns true when the last bout is over. */
    static boolean tick(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s, int ticks) {
        if (s.t < InfluenceRules.LEAD_TICKS) return false;
        if (s.bout >= InfluenceRules.BOUTS) return true;
        if (!s.rivals.isEmpty()) return RivalGames.tick(server, level, s, ticks);
        if (s.champs.isEmpty()) {
            if (s.pause > 0) { s.pause -= ticks; return false; }
            if (!RivalGames.spawn(server, level, host, s)) spawn(server, level, host, s);
            return s.bout >= InfluenceRules.BOUTS;
        }
        if (standing(level, s, s.champs).isEmpty() && s.champs.stream().noneMatch(s.out::contains)) {
            // lost (unloaded or removed): the bout is void and the next comes on
            clearBout(level, s);
            s.bout++;
            s.pause = InfluenceRules.BOUT_PAUSE;
            return s.bout >= InfluenceRules.BOUTS;
        }
        s.boutT += ticks;
        if (s.boutT >= InfluenceRules.BOUT_TICKS) {
            List<double[]> sides = new ArrayList<>();
            for (List<UUID> side : List.of(s.fighters, s.champs)) {
                double[] h = new double[side.size()];
                for (int i = 0; i < side.size(); i++) {
                    Entity e = level.getEntity(side.get(i));
                    if (e == null) e = server.getPlayerList().getPlayer(side.get(i));
                    h[i] = s.out.contains(side.get(i)) || !(e instanceof LivingEntity l) ? 0 : l.getHealth() / Math.max(1e-9, l.getMaxHealth());
                }
                sides.add(h);
            }
            resolve(level, s, InfluenceRules.sideWinsOnPoints(sides.get(0), sides.get(1)), true);
        }
        return s.bout >= InfluenceRules.BOUTS;
    }

    /** The bout's creatures still standing. */
    static List<CreatureEntity> standing(ServerLevel level, Festivals.Session s, List<UUID> ids) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : ids)
            if (!s.out.contains(id) && level.getEntity(id) instanceof CreatureEntity c && c.isAlive()) out.add(c);
        return out;
    }

    /** Members of the host's town at the stage, the host first: who may enter the ring. */
    static List<ServerPlayer> entrants(MinecraftServer server, ServerPlayer host, Festivals.Session s) {
        List<ServerPlayer> out = new ArrayList<>();
        if (host != null) out.add(host);
        var town = dev.primordia.neoforge.civ.TownSavedData.get(server).get(s.town);
        if (town.isEmpty()) return out;
        List<UUID> members = new ArrayList<>(dev.primordia.neoforge.civ.rival.RivalCities.members(server, town.get()));
        members.sort(null);
        for (UUID m : members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null || out.contains(p) || !p.level().dimension().location().toString().equals(s.dim)
                    || p.blockPosition().distSqr(s.stage) > (double) Festivals.STAGE_RANGE * Festivals.STAGE_RANGE) continue;
            out.add(p);
        }
        return out;
    }

    static void spawn(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s) {
        RivalCity city = RivalCityData.get(server).get(s.rival).orElse(null);
        List<ServerPlayer> entrants = entrants(server, host, s);
        List<ServerPlayer> fighters = new ArrayList<>();
        for (int i : InfluenceRules.boutFighters(entrants.size(), s.bout)) fighters.add(entrants.get(i));
        InfluenceRules.Champion kit = InfluenceRules.champion(s.bout);
        List<CreatureEntity> made = new ArrayList<>();
        for (int i = 0; city != null && i < fighters.size(); i++) {
            BlockPos at = ring(level, fighters.get(i));
            CreatureEntity e = guest(server, level, city, at);
            if (e == null) break;
            scale(e.getAttribute(Attributes.MAX_HEALTH), HEALTH, kit.health());
            scale(e.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE, kit.damage());
            e.setHealth(e.getMaxHealth());
            e.setCustomName(Component.literal(city.name() + " " + kit.title()).withStyle(ChatFormatting.GOLD));
            e.goalSelector.addGoal(0, new SparGoal(e, s));
            if (level.addFreshEntity(e)) made.add(e);
        }
        if (made.isEmpty()) { // nobody to fight: the bout is skipped, unwon
            s.bout++;
            s.pause = InfluenceRules.BOUT_PAUSE;
            return;
        }
        s.out.clear();
        s.champs.clear();
        s.fighters.clear();
        for (CreatureEntity e : made) s.champs.add(e.getUUID());
        for (ServerPlayer f : fighters) {
            s.fighters.add(f.getUUID());
            f.setHealth(f.getMaxHealth()); // rested between bouts
        }
        s.blows = 0;
        s.boutT = 0;
        level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BELL.get(), SoundSource.BLOCKS, 1.0f, 0.8f + 0.1f * s.bout);
        List<String> names = new ArrayList<>();
        for (ServerPlayer f : fighters) names.add(f.getGameProfile().getName());
        for (ServerPlayer e : entrants)
            Notify.news(e, Notify.Tone.HINT, "civ.games.bout_steps_into_ring", (s.bout + 1), InfluenceRules.BOUTS, city.name(), kit.title());
        if (fighters.size() > 1 || entrants.size() > 1)
            for (ServerPlayer e : entrants) Notify.bar(e, Notify.Tone.NOTE, "civ.games.in_the_ring", String.join(" and ", names), made.size());
    }

    /** A creature of the city's species, made for a festival (not yet added to the level). */
    static CreatureEntity guest(MinecraftServer server, ServerLevel level, RivalCity city, BlockPos at) {
        var body = SpeciesRegistry.get(server).find(city.species()).map(sp -> sp.body());
        CreatureEntity e = body.isEmpty() ? null : Primordia.CREATURE.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        e.setGenome(body.get());
        e.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(city.id()));
        e.addTag(TAG);
        return e;
    }

    /** A free spot a few blocks from the host, on the host's floor. */
    static BlockPos ring(ServerLevel level, ServerPlayer host) {
        return ring(level, host.blockPosition());
    }

    static BlockPos ring(ServerLevel level, BlockPos h) {
        int[][] tries = {{4, 0}, {-4, 0}, {0, 4}, {0, -4}, {3, 3}, {-3, -3}, {2, 0}, {-2, 0}};
        for (int[] d : tries)
            for (int dy = 0; dy <= 2; dy++)
                for (int sign : new int[] {1, -1}) {
                    BlockPos p = h.offset(d[0], dy * sign, d[1]);
                    if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                            && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP))
                        return p;
                }
        return h;
    }

    /** The bout's end: the champions bow out, the fighters are told, the next bout follows a short pause. */
    static void resolve(ServerLevel level, Festivals.Session s, boolean won, boolean onPoints) {
        MinecraftServer server = level.getServer();
        boolean good = !won && InfluenceRules.goodLoss(s.blows);
        List<ServerPlayer> told = new ArrayList<>();
        for (UUID f : s.fighters) {
            ServerPlayer p = server.getPlayerList().getPlayer(f);
            if (p != null) told.add(p);
        }
        clearBout(level, s);
        if (won) s.wins++;
        else if (good) s.goodLosses++;
        s.bout++;
        s.pause = InfluenceRules.BOUT_PAUSE;
        if (won) {
            level.sendParticles(ParticleTypes.HEART, s.stage.getX() + 0.5, s.stage.getY() + 1.5, s.stage.getZ() + 0.5, 6, 2, 0.5, 2, 0);
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_CHIME.get(), SoundSource.BLOCKS, 1.0f, 1.0f + s.wins / 6f);
        } else {
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BASS.get(), SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        for (ServerPlayer p : told)
            Notify.chat(p, won ? Notify.Tone.NEWS : Notify.Tone.NOTE, won ? (onPoints ? "civ.games.won_on_points" : "civ.games.won")
                    : good ? "civ.games.good_loss" : (onPoints ? "civ.games.lost_on_points" : "civ.games.lost"), s.wins, s.bout);
    }

    static void clearBout(ServerLevel level, Festivals.Session s) {
        for (UUID id : s.champs) {
            Entity champ = level.getEntity(id);
            if (champ == null) continue;
            level.sendParticles(ParticleTypes.POOF, champ.getX(), champ.getY() + 0.5, champ.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
            champ.discard();
        }
        s.champs.clear();
        s.fighters.clear();
        s.out.clear();
    }

    /** Ends the Games early (the host left, or the festival is over): the champion leaves. */
    static void clear(MinecraftServer server, Festivals.Session s) {
        RivalGames.refund(server, s);
        for (UUID id : s.champs) discard(server, id);
        discard(server, s.buyer);
        s.champs.clear();
        s.fighters.clear();
        s.out.clear();
        s.buyer = null;
    }

    static void discard(MinecraftServer server, UUID id) {
        if (id == null) return;
        for (ServerLevel l : server.getAllLevels()) {
            Entity e = l.getEntity(id);
            if (e != null) e.discard();
        }
    }

    static Festivals.Session sessionOfChampion(Entity e) {
        for (Festivals.Session s : Festivals.all()) if (s.champs.contains(e.getUUID())) return s;
        return null;
    }

    /** Whether {@code e} is in a bout or at a Fair: its own rules say who may land a blow, not the land's. */
    public static boolean isGuest(Entity e) {
        return e.getTags().contains(TAG) && sessionOfGuest(e) != null;
    }

    static Festivals.Session sessionOfGuest(Entity e) {
        for (Festivals.Session s : Festivals.all()) if (s.champs.contains(e.getUUID()) || e.getUUID().equals(s.buyer)) return s;
        return null;
    }

    /** Nobody is hurt: blows that would carry a fighter past the yield line take them out of the bout instead. */
    static void hurt(LivingIncomingDamageEvent e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide || !(v.level() instanceof ServerLevel)) return;
        Entity by = e.getSource().getEntity();
        if (v.getTags().contains(TAG) && sessionOfGuest(v) != null && sessionOfChampion(v) == null) {
            e.setCanceled(true); // a Fair's buyer is a guest
            return;
        }
        if (v.getTags().contains(TAG) && sessionOfChampion(v) != null) {
            if (championHit(v, by, e.getAmount())) e.setCanceled(true);
            return;
        }
        if (v instanceof ServerPlayer p && fighterHit(p, by, e.getAmount())) e.setCanceled(true);
    }

    /**
     * A blow on a champion. Only a fighter still in the bout can land one; one past the yield line takes the champion
     * out (and the last one out wins the bout). Returns whether the blow is cancelled. Public for tests.
     */
    public static boolean championHit(LivingEntity champ, Entity by, float amount) {
        Festivals.Session s = sessionOfChampion(champ);
        if (s == null) return false;
        if (by == null || !s.fighters.contains(by.getUUID()) || s.out.contains(by.getUUID()) || s.out.contains(champ.getUUID())) return true;
        s.blows++;
        if (!InfluenceRules.yields(champ.getHealth(), amount, champ.getMaxHealth())) return false;
        ServerLevel level = (ServerLevel) champ.level();
        s.out.add(champ.getUUID());
        level.sendParticles(ParticleTypes.POOF, champ.getX(), champ.getY() + 0.5, champ.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
        champ.discard();
        if (s.champs.stream().allMatch(s.out::contains)) resolve(level, s, true, false);
        return true;
    }

    /** A champion's blow on a fighter: past the yield line the fighter yields (and the last one out loses the bout). Public for tests. */
    public static boolean fighterHit(ServerPlayer p, Entity by, float amount) {
        if (by == null) return false;
        for (Festivals.Session g : Festivals.all())
            if (g.fighters.contains(p.getUUID()) && g.champs.contains(by.getUUID())) {
                if (!InfluenceRules.yields(p.getHealth(), amount, p.getMaxHealth())) return false;
                g.out.add(p.getUUID());
                Notify.bar(p, Notify.Tone.NOTE, "civ.games.you_yield");
                if (g.fighters.stream().allMatch(g.out::contains)) resolve(p.serverLevel(), g, false, false);
                return true;
            }
        return false;
    }

    /** A champion left over from a festival that is gone (a restart) walks off. */
    static void joined(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.getEntity().getTags().contains(TAG) && e.loadedFromDisk()
                && sessionOfGuest(e.getEntity()) == null)
            e.setCanceled(true);
    }

    static void scale(AttributeInstance a, ResourceLocation id, double factor) {
        if (a == null) return;
        a.removeModifier(id);
        if (factor != 1) a.addPermanentModifier(new AttributeModifier(id, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /** A champion closes on the nearest fighter still in the bout and strikes, once a second. */
    static final class SparGoal extends Goal {
        private final CreatureEntity c;
        private final Festivals.Session s;
        private int cooldown;

        SparGoal(CreatureEntity c, Festivals.Session s) {
            this.c = c;
            this.s = s;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            return c.isAlive() && s.champs.contains(c.getUUID()) && !s.out.contains(c.getUUID());
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (cooldown > 0) cooldown--;
            if (!(c.level() instanceof ServerLevel level)) return;
            ServerPlayer host = null; // the nearest fighter still in the bout
            for (UUID f : s.fighters) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(f);
                if (p == null || p.level() != level || s.out.contains(f)) continue;
                if (host == null || p.distanceTo(c) < host.distanceTo(c)) host = p;
            }
            if (host == null) return;
            c.getLookControl().setLookAt(host, 30, 30);
            if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 10)) c.getNavigation().moveTo(host, 1.15);
            double reach = c.getBbWidth() / 2 + host.getBbWidth() / 2 + 1.5;
            if (cooldown == 0 && c.distanceTo(host) <= reach) {
                c.swing(InteractionHand.MAIN_HAND);
                c.doHurtTarget(host);
                cooldown = 20;
            }
        }
    }
}

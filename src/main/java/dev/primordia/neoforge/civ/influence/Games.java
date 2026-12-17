package dev.primordia.neoforge.civ.influence;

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

import java.util.EnumSet;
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

    static final String TAG = "PrimordiaChampion";
    static final ResourceLocation HEALTH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_health"),
            DAMAGE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "champion_damage");

    static void register() {
        NeoForge.EVENT_BUS.addListener(Games::hurt);
        NeoForge.EVENT_BUS.addListener(Games::joined);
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
        CreatureEntity champ = champion(level, s);
        if (champ == null) {
            if (s.champion != null) { // lost (unloaded or removed): the bout is void and the next comes on
                s.champion = null;
                s.bout++;
                s.pause = InfluenceRules.BOUT_PAUSE;
                return s.bout >= InfluenceRules.BOUTS;
            }
            if (s.pause > 0) { s.pause -= ticks; return false; }
            spawn(server, level, host, s);
            return false;
        }
        s.boutT += ticks;
        if (s.boutT >= InfluenceRules.BOUT_TICKS)
            resolve(level, host, s, InfluenceRules.hostWinsOnPoints(host.getHealth(), host.getMaxHealth(), champ.getHealth(), champ.getMaxHealth()), true);
        return s.bout >= InfluenceRules.BOUTS;
    }

    static CreatureEntity champion(ServerLevel level, Festivals.Session s) {
        if (s.champion == null) return null;
        Entity e = level.getEntity(s.champion);
        return e instanceof CreatureEntity c && c.isAlive() ? c : null;
    }

    static void spawn(MinecraftServer server, ServerLevel level, ServerPlayer host, Festivals.Session s) {
        RivalCity city = RivalCityData.get(server).get(s.rival).orElse(null);
        BlockPos at = ring(level, host);
        CreatureEntity e = city == null ? null : guest(server, level, city, at);
        if (e == null) { // nobody to fight: the bout is skipped, unwon
            s.bout++;
            s.pause = InfluenceRules.BOUT_PAUSE;
            return;
        }
        InfluenceRules.Champion kit = InfluenceRules.champion(s.bout);
        scale(e.getAttribute(Attributes.MAX_HEALTH), HEALTH, kit.health());
        scale(e.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE, kit.damage());
        e.setHealth(e.getMaxHealth());
        e.setCustomName(Component.literal(city.name() + " " + kit.title()).withStyle(ChatFormatting.GOLD));
        e.goalSelector.addGoal(0, new SparGoal(e, s));
        if (!level.addFreshEntity(e)) {
            s.bout++;
            s.pause = InfluenceRules.BOUT_PAUSE;
            return;
        }
        s.champion = e.getUUID();
        s.boutT = 0;
        host.setHealth(host.getMaxHealth()); // rested between bouts
        level.playSound(null, at, PrimordiaSounds.FESTIVAL_BELL.get(), SoundSource.BLOCKS, 1.0f, 0.8f + 0.1f * s.bout);
        host.sendSystemMessage(Component.literal("Bout " + (s.bout + 1) + " of " + InfluenceRules.BOUTS + ": " + city.name() + "'s "
                + kit.title() + " steps into the ring. Bring them to yield; yield yourself before you are hurt.")
                .withStyle(ChatFormatting.YELLOW));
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

    /** The bout's end: the champion bows out, the host is told, the next bout follows a short pause. */
    static void resolve(ServerLevel level, ServerPlayer host, Festivals.Session s, boolean hostWon, boolean onPoints) {
        CreatureEntity champ = champion(level, s);
        if (champ != null) {
            level.sendParticles(ParticleTypes.POOF, champ.getX(), champ.getY() + 0.5, champ.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
            champ.discard();
        }
        s.champion = null;
        if (hostWon) s.wins++;
        s.bout++;
        s.pause = InfluenceRules.BOUT_PAUSE;
        if (hostWon) {
            level.sendParticles(ParticleTypes.HEART, s.stage.getX() + 0.5, s.stage.getY() + 1.5, s.stage.getZ() + 0.5, 6, 2, 0.5, 2, 0);
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_CHIME.get(), SoundSource.BLOCKS, 1.0f, 1.0f + s.wins / 6f);
        } else {
            level.playSound(null, s.stage, PrimordiaSounds.FESTIVAL_BASS.get(), SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        if (host != null) host.sendSystemMessage(Component.literal((hostWon ? "You win the bout" : "You yield the bout")
                + (onPoints ? " on points" : "") + ". " + s.wins + " of " + s.bout + " won.")
                .withStyle(hostWon ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    /** Ends the Games early (the host left, or the festival is over): the champion leaves. */
    static void clear(MinecraftServer server, Festivals.Session s) {
        discard(server, s.champion);
        discard(server, s.buyer);
        s.champion = null;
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
        for (Festivals.Session s : Festivals.all()) if (e.getUUID().equals(s.champion)) return s;
        return null;
    }

    static Festivals.Session sessionOfGuest(Entity e) {
        for (Festivals.Session s : Festivals.all()) if (e.getUUID().equals(s.champion) || e.getUUID().equals(s.buyer)) return s;
        return null;
    }

    /** Nobody is hurt: blows that would carry a fighter past the yield line end the bout instead. */
    static void hurt(LivingIncomingDamageEvent e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide || !(v.level() instanceof ServerLevel level)) return;
        Entity by = e.getSource().getEntity();
        if (v.getTags().contains(TAG) && sessionOfGuest(v) != null && !v.getUUID().equals(sessionOfGuest(v).champion)) {
            e.setCanceled(true); // a Fair's buyer is a guest
            return;
        }
        Festivals.Session s = v.getTags().contains(TAG) ? sessionOfChampion(v) : null;
        if (s != null) {
            if (by == null || !by.getUUID().equals(s.host)) { e.setCanceled(true); return; } // only the host spars it
            if (InfluenceRules.yields(v.getHealth(), e.getAmount(), v.getMaxHealth())) {
                e.setCanceled(true);
                resolve(level, (ServerPlayer) by, s, true, false);
            }
            return;
        }
        if (v instanceof ServerPlayer p && hostHit(p, by, e.getAmount())) e.setCanceled(true);
    }

    /** A champion's blow on its host: past the yield line, the host yields the bout and the blow is cancelled (returns true). */
    public static boolean hostHit(ServerPlayer p, Entity by, float amount) {
        if (by == null) return false;
        for (Festivals.Session g : Festivals.all())
            if (g.host.equals(p.getUUID()) && by.getUUID().equals(g.champion)) {
                if (!InfluenceRules.yields(p.getHealth(), amount, p.getMaxHealth())) return false;
                resolve(p.serverLevel(), p, g, false, false);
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

    /** The champion closes on the host and strikes, once a second. */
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
            return c.isAlive() && c.getUUID().equals(s.champion);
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
            ServerPlayer host = level.getServer().getPlayerList().getPlayer(s.host);
            if (host == null || host.level() != level) return;
            c.getLookControl().setLookAt(host, 30, 30);
            if (c.getNavigation().isDone() || c.tickCount % 10 == 0) c.getNavigation().moveTo(host, 1.15);
            double reach = c.getBbWidth() / 2 + host.getBbWidth() / 2 + 1.5;
            if (cooldown == 0 && c.distanceTo(host) <= reach) {
                c.swing(InteractionHand.MAIN_HAND);
                c.doHurtTarget(host);
                cooldown = 20;
            }
        }
    }
}

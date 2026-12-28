package dev.primordia.neoforge.stage;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.api.event.PlayerProgressEvent;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The moment at each stage change (0.17): a title, a sound, the world around the player reacting, and a keepsake
 * (an advancement, and at the end of the Tribe stage a banner). Everything uses vanilla tools: title packets,
 * challenge advancements, particles, fireworks and the creatures' existing celebrate animation.
 *
 * <p>Two titles belong to other code and are left alone here: "Ready to found a tribe" ({@code FoundingSteps},
 * when the Creature stage ends) and "Ready to found a town" (the town code, when the Tribe stage ends). This class
 * adds the world reaction and keepsake on the same events, so the beats land together.
 */
public final class Transitions {
    private Transitions() {}

    /** Wild creatures this close turn to look when you crawl ashore. */
    public static final double WATCH_RANGE = 16;
    /** How long the founding ring takes to run out to the claim border. */
    static final int RING_TICKS = 40;
    /** Fireworks over the Totem when the Tribe stage ends, one every {@link #FIREWORK_GAP} ticks. */
    static final int FIREWORKS = 6, FIREWORK_GAP = 10;

    public static final String ROOT = "stages/root", ASHORE = "stages/ashore", READY = "stages/ready",
            FOUNDED = "stages/founded", UNITED = "stages/united";

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Transitions::onStageCompleted);
        NeoForge.EVENT_BUS.addListener(Transitions::onTick);
        NeoForge.EVENT_BUS.addListener(Transitions::onAdvancement);
        // LOWEST and not for cancelled deaths: a player who is only downed has not died.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, Transitions::onDeathForJournal);
    }

    // ---- the stage events ------------------------------------------------------------------------------------

    static void onStageCompleted(PlayerProgressEvent.StageCompleted e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        switch (e.getStage()) {
            case Stage.TIDE_POOL -> crawledAshore(p);
            case Stage.CREATURE -> creatureDone(p);
            case Stage.TRIBE -> tribeDone(p);
            default -> { }
        }
    }

    /** Called by {@link Stages#enter} when a player moves into a stage by founding it (today only the Tribe). */
    static void entered(ServerPlayer p, String stage) {
        if (Stage.TRIBE.equals(stage)) {
            tribeFounded(p);
            dev.primordia.neoforge.progress.Crowns.send(p); // closed from here on
        }
        else if (Stage.VOYAGE.equals(stage)) dev.primordia.neoforge.voyage.Voyage.entered(p);
    }

    /** Crawling ashore: a title, a splash, and every wild creature nearby turns to look at the newcomer. */
    static void crawledAshore(ServerPlayer p) {
        String name = Forms.genome(p).map(g -> g.name()).filter(s -> !s.isBlank()).orElse("Your kind");
        String mark = Lineage.rows(p).stream().filter(r -> r.stage().equals(Stage.TIDE_POOL))
                .map(r -> ", a " + r.mark().displayName).findFirst().orElse("");
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 0.3, p.getZ(), 60, 1.2, 0.3, 1.2, 0.2);
        level.sendParticles(ParticleTypes.BUBBLE_POP, p.getX(), p.getY() + 0.5, p.getZ(), 20, 0.8, 0.4, 0.8, 0.05);
        // The first breath is held for a beat: the title and the stage's music wait for it (client/PoolView).
        later(p.server, dev.primordia.core.tidepool.PoolSenses.BREATH_TICKS, () -> {
            if (p.hasDisconnected() || !Stage.CREATURE.equals(Stages.current(p))) return;
            title(p, Notify.text(switch (Forms.get(p).born()) {
                case WATER -> "stage.transitions.took_to_the_sea";
                case UNDERGROUND -> "stage.transitions.went_below";
                default -> "stage.transitions.crawled_ashore";
            }).withStyle(ChatFormatting.GOLD), Component.literal(name + mark));
            p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.STAGE_EMERGE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        });
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(WATCH_RANGE), c -> !c.isTame()))
            c.getLookControl().setLookAt(p, 30, 30);
        award(p, ASHORE);
    }

    /** The Creature stage done: the pack celebrates around you (the title and Totem recipe are FoundingSteps'). */
    static void creatureDone(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        for (CreatureEntity c : pack(p)) {
            c.celebrate();
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 8, 0.4, 0.3, 0.4, 0);
        }
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 40, 0.6, 0.8, 0.6, 0.3);
        award(p, READY);
    }

    /** Founding: "The [name]", the Totem lights, a ring runs out to the claim border, and the server hears of it. */
    static void tribeFounded(ServerPlayer p) {
        Optional<Tribe> found = dev.primordia.neoforge.tribe.Tribes.ledBy(p);
        if (found.isEmpty()) { // a teammate's tribe: no ring and no broadcast, that was the chief's moment
            dev.primordia.neoforge.tribe.Tribes.teamTribe(p).ifPresent(t -> {
                title(p, Component.literal(t.name()).withStyle(ChatFormatting.GOLD), Notify.text("stage.transitions.team_tribe"));
                award(p, FOUNDED);
            });
            return;
        }
        Tribe t = found.get();
        dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.FOUNDED, t.name(), "tribe");
        title(p, Component.literal(t.name()).withStyle(ChatFormatting.GOLD), Notify.text("stage.transitions.tribe_founded"));
        ServerLevel level = totemLevel(p.server, t).orElse(p.serverLevel());
        BlockPos totem = new BlockPos(t.totem().x(), t.totem().y(), t.totem().z());
        level.sendParticles(ParticleTypes.FLAME, totem.getX() + 0.5, totem.getY() + 2.2, totem.getZ() + 0.5, 30, 0.25, 0.4, 0.25, 0.02);
        level.sendParticles(ParticleTypes.LAVA, totem.getX() + 0.5, totem.getY() + 2.2, totem.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0);
        level.playSound(null, totem, PrimordiaSounds.STAGE_TOTEM.get(), SoundSource.BLOCKS, 0.8f, 0.8f);
        rings.get().add(new Ring(level, totem, t.claimRadius(), 0));
        p.server.getPlayerList().broadcastSystemMessage(Notify.text("stage.transitions.founded", p.getName().getString(), t.name())
                .withStyle(ChatFormatting.GOLD), false);
        award(p, FOUNDED);
    }

    /**
     * The Tribe stage done (every rival won, the town gate met): the members celebrate at the Totem under
     * fireworks in the species colours, and the chief gets a banner of the tribe to keep.
     */
    public static void tribeDone(ServerPlayer p) {
        Optional<Tribe> found = dev.primordia.neoforge.tribe.Tribes.ledBy(p);
        int base = Forms.genome(p).map(g -> g.paint().base() & 0xFFFFFF).orElse(0x36B3A4);
        int accent = Forms.genome(p).map(g -> g.paint().accent() & 0xFFFFFF).orElse(0xE2505E);
        ServerLevel level = found.flatMap(t -> totemLevel(p.server, t)).orElse(p.serverLevel());
        BlockPos at = found.map(t -> new BlockPos(t.totem().x(), t.totem().y(), t.totem().z())).orElse(p.blockPosition());
        found.ifPresent(t -> {
            for (TribeMember m : t.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c) c.celebrate();
        });
        for (int i = 0; i < (found.isPresent() ? FIREWORKS : 0); i++) { // a teammate watches the chief's
            int n = i;
            later(p.server, i * FIREWORK_GAP, () -> firework(level, at, n, base, accent));
        }
        ItemStack banner = new ItemStack(dev.primordia.neoforge.goods.Goods.SPECIES_BANNER_ITEM.get());
        String name = dev.primordia.neoforge.tribe.Tribes.teamTribe(p).map(Tribe::name).orElse("your tribe");
        banner.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Banner of " + name).withStyle(ChatFormatting.GOLD));
        if (!p.getInventory().add(banner)) p.drop(banner, false);
        Notify.chat(p, Notify.Tone.NEWS, "stage.transitions.tribe_celebrates_keep_banner");
        award(p, UNITED);
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    static void title(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
    }

    /** Every Primordia advancement with a title is a line in the journal's chronicle, under its title. */
    static void onAdvancement(net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var id = e.getAdvancement().id();
        if (!id.getNamespace().equals(Primordia.MODID) || id.getPath().equals(ROOT)) return;
        e.getAdvancement().value().display().ifPresent(d -> dev.primordia.neoforge.data.Journals.note(p,
                dev.primordia.core.journal.Chronicle.Kind.MILESTONE, d.getTitle().getString(), id.getPath()));
    }

    /**
     * The journal's sad lines: the player's own death (what they fell to) and the death of one of their companions.
     * Both are counted for the Records page.
     */
    static void onDeathForJournal(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
            var killer = e.getSource().getEntity();
            String cause = killer != null && killer != p ? killer.getName().getString() : e.getSource().type().msgId();
            dev.primordia.neoforge.data.Journals.fell(p, cause, killer != null && killer != p);
        } else if (e.getEntity() instanceof CreatureEntity c && c.isTame() && c.groupOwner().isEmpty() && c.getOwner() instanceof ServerPlayer owner) {
            String species = c.genome().map(dev.primordia.core.genome.Genome::name).orElse("");
            dev.primordia.neoforge.data.Journals.lost(owner, c.getName().getString(), species);
        }
    }

    /** Grants one of the stage advancements (and the tab's root, which has no toast). */
    public static void award(ServerPlayer p, String path) {
        for (String id : new String[]{ROOT, path}) {
            var holder = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id));
            if (holder != null) p.getAdvancements().award(holder, "done");
        }
    }

    /** Whether the player has one of the stage advancements (for tests). */
    public static boolean has(ServerPlayer p, String path) {
        var holder = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path));
        return holder != null && p.getAdvancements().getOrStartProgress(holder).isDone();
    }

    static List<CreatureEntity> pack(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(32),
                c -> c.isTame() && c.isOwnedBy(p));
    }

    static Optional<ServerLevel> totemLevel(MinecraftServer server, Tribe t) {
        for (ServerLevel l : server.getAllLevels())
            if (l.dimension().location().toString().equals(t.totem().dim())) return Optional.of(l);
        return Optional.empty();
    }

    static void firework(ServerLevel level, BlockPos at, int n, int base, int accent) {
        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        var shape = n % 3 == 2 ? FireworkExplosion.Shape.STAR : FireworkExplosion.Shape.LARGE_BALL;
        rocket.set(DataComponents.FIREWORKS, new Fireworks(1,
                List.of(new FireworkExplosion(shape, IntList.of(n % 2 == 0 ? base : accent), IntList.of(n % 2 == 0 ? accent : base), false, true))));
        double a = n * Math.PI * 2 / FIREWORKS;
        level.addFreshEntity(new FireworkRocketEntity(level, at.getX() + 0.5 + Math.cos(a) * 3, at.getY() + 1, at.getZ() + 0.5 + Math.sin(a) * 3, rocket));
    }

    // ---- effects that run over a few ticks (kept in memory: losing one on a restart costs nothing) -------------

    record Ring(ServerLevel level, BlockPos centre, int claimRadius, int age) {}
    record Later(MinecraftServer server, long at, Runnable run) {}

    static final dev.primordia.neoforge.util.ServerScoped<List<Ring>> rings = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: a transition's ring effect, a few seconds
    static final dev.primordia.neoforge.util.ServerScoped<List<Later>> pending = dev.primordia.neoforge.util.ServerScoped.of(() -> new ArrayList<>()); // memory-only: only the celebration fireworks wait here; the stage change itself is already saved

    public static void later(MinecraftServer server, int ticks, Runnable run) {
        if (ticks <= 0) run.run();
        else pending.get().add(new Later(server, server.getTickCount() + ticks, run));
    }

    static void onTick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (!pending.get().isEmpty()) {
            List<Later> due = new ArrayList<>();
            pending.get().removeIf(l -> {
                if (l.server() != server) return true;
                if (l.at() > server.getTickCount()) return false;
                due.add(l);
                return true;
            });
            due.forEach(l -> l.run().run());
        }
        if (rings.get().isEmpty()) return;
        List<Ring> next = new ArrayList<>();
        for (Ring r : rings.get()) {
            if (r.level().getServer() != server) continue;
            drawRing(r);
            if (r.age() < RING_TICKS) next.add(new Ring(r.level(), r.centre(), r.claimRadius(), r.age() + 2));
        }
        rings.get().clear();
        rings.get().addAll(next);
    }

    /** The claim is a square of chunks around the Totem's chunk; the ring grows into that square's border. */
    static void drawRing(Ring r) {
        int cx = (r.centre().getX() >> 4) * 16 + 8, cz = (r.centre().getZ() >> 4) * 16 + 8;
        double half = (r.claimRadius() + 0.5) * 16;
        double grown = half * Math.min(1, r.age() / (double) RING_TICKS);
        ParticleOptions dust = r.age() >= RING_TICKS ? ParticleTypes.END_ROD : ParticleTypes.FLAME;
        int points = Math.max(16, (int) (grown * 2));
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points;
            // A circle stretched into the square: max(|cos|, |sin|) puts every point on the square's edge.
            double k = grown / Math.max(Math.abs(Math.cos(a)), Math.abs(Math.sin(a)));
            double x = cx + Math.cos(a) * k, z = cz + Math.sin(a) * k;
            int y = r.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            r.level().sendParticles(dust, x, y + 0.3, z, 1, 0, 0.05, 0, 0);
        }
    }

    /** For tests: whether a founding ring is still running. */
    public static boolean ringRunning() {
        return !rings.get().isEmpty();
    }
}

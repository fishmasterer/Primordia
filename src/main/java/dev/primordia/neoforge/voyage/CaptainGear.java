package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.GearRules.Kind;
import dev.primordia.core.voyage.GearRules.Slot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Captain's gear ({@link GearRules}), server side: the pieces as items, what each player wears in the three slots beside
 * their armour, and what it does. A piece is put on by using it, or from the slots by the armour in the inventory; it stays
 * on through death. Badges give it ({@link #give}) and empires sell it (the Shipyard topic).
 */
public final class CaptainGear {
    private CaptainGear() {}

    /** One worn piece. */
    public record Piece(Kind kind, int tier) {
        static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.byId(Kind::byId, (Kind k) -> k.id, "gear").fieldOf("kind").forGetter(Piece::kind),
                dev.primordia.neoforge.save.WorldCodecs.field(Codec.INT, "tier", 1).forGetter(Piece::tier)
        ).apply(i, Piece::new));

        public Piece {
            tier = GearRules.tier(tier);
        }
    }

    /** What a player wears, one to a slot, and the highest tier of each piece their badges have already given. */
    public record Worn(List<Piece> on, Map<String, Integer> given) {
        public static final Worn NONE = new Worn(List.of(), Map.of());
        private static final Codec<Worn> CURRENT = RecordCodecBuilder.create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.list(Piece.CODEC).optionalFieldOf("on", List.of()).forGetter(Worn::on),
                Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("given", Map.of()).forGetter(Worn::given)
        ).apply(i, Worn::new));

        public Worn {
            // One to a slot, whatever was saved.
            Map<Slot, Piece> m = new EnumMap<>(Slot.class);
            for (Piece p : on) m.putIfAbsent(p.kind().slot, p);
            on = List.copyOf(m.values());
            given = Map.copyOf(given);
        }

        public Optional<Piece> in(Slot s) {
            for (Piece p : on) if (p.kind().slot == s) return Optional.of(p);
            return Optional.empty();
        }

        /** The tier of this piece worn, or 0. */
        public int tier(Kind k) {
            for (Piece p : on) if (p.kind() == k) return p.tier();
            return 0;
        }

        Worn with(Slot s, Piece p) {
            List<Piece> next = new java.util.ArrayList<>(on.stream().filter(x -> x.kind().slot != s).toList());
            if (p != null) next.add(p);
            return new Worn(next, given);
        }

        Worn given(Kind k, int tier) {
            Map<String, Integer> next = new HashMap<>(given);
            next.put(k.id, tier);
            return new Worn(on, next);
        }
    }

    /** Saved with its save version (see {@link SaveFormats#CAPTAIN_GEAR}). */
    public static final Codec<Worn> WORN_CODEC = Versioned.codec(Worn.CURRENT, SaveFormats.CAPTAIN_GEAR);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Primordia.MODID);
    private static final Supplier<AttachmentType<Worn>> WORN = ATTACHMENTS.register("captain_gear",
            () -> AttachmentType.builder(() -> Worn.NONE).serialize(CaptainGear.WORN_CODEC).copyOnDeath().build());
    public static final Map<Kind, DeferredItem<GearItem>> ITEMS = items();

    private static Map<Kind, DeferredItem<GearItem>> items() {
        Map<Kind, DeferredItem<GearItem>> m = new EnumMap<>(Kind.class);
        for (Kind k : Kind.values()) m.put(k, Voyage.ITEMS.register("gear_" + k.id, () -> new GearItem(k, new Item.Properties().stacksTo(1))));
        return m;
    }

    /** The moment's state: none of it is worth saving. The helper's rest outlives a log-out, so leaving doesn't skip it. */
    private static final class State {
        float charge;
        long hurt = Long.MIN_VALUE / 2, filled, ready;
        int jumped;
        String sent = "";
    }

    private static final ServerScoped<Map<UUID, State>> STATES = ServerScoped.of(HashMap::new); // memory-only: a shield's charge and a helper's rest, a minute or two long

    private static State state(Player p) {
        return STATES.get().computeIfAbsent(p.getUUID(), k -> new State());
    }

    public static Worn worn(Player p) {
        return p.getData(WORN);
    }

    // ---- messages ----------------------------------------------------------------------------------------------

    /** Client to server: a jump in the air, the helper used, or a press on one of the inventory's gear slots. */
    public record Act(int what) implements CustomPacketPayload {
        public static final int JUMP = 0, HELP = 1, SLOT = 2;
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gear_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Act::new, Act::what);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to client: what the player with this entity id wears, as {kind: tier}; and for them alone, their shield's charge and the helper's rest. */
    public record Shown(int entity, CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gear"));
        public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shown::entity, ByteBufCodecs.COMPOUND_TAG, Shown::tag, Shown::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1");
            r.playToClient(Shown.TYPE, Shown.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.GearClient.receive(msg)));
            r.playToServer(Act.TYPE, Act.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) act(p, msg.what()); }));
        });
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES)
                for (Kind k : Kind.values()) for (int t = 1; t <= GearRules.TIERS; t++) e.accept(of(k, t));
        });
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(CaptainGear::damaged);
        bus.addListener(CaptainGear::tick);
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) show(p); });
        bus.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) show(p); });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) show(p); });
        bus.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer of && e.getEntity() instanceof ServerPlayer to && !worn(of).on().isEmpty()) Net.send(to, new Shown(of.getId(), tag(of)));
        });
        WorldClock.everyPlayer(100, CaptainGear::give);
    }

    private static CompoundTag tag(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        for (Piece x : worn(p).on()) t.putInt(x.kind().id, x.tier());
        return t;
    }

    /** Tells the player and everyone who sees them what they wear. */
    private static void show(ServerPlayer p) {
        Shown msg = new Shown(p.getId(), tag(p));
        for (ServerPlayer other : p.serverLevel().getChunkSource().chunkMap.getPlayers(p.chunkPosition(), false)) if (other != p) Net.send(other, msg);
        state(p).sent = "";
        status(p);
    }

    /** Tells the player what their own gear shows on the screen, when it has changed. */
    private static void status(ServerPlayer p) {
        State s = state(p);
        int charge = (int) Math.ceil(s.charge), rest = (int) Math.max(0, (s.ready - WorldClock.now(p.server) + 19) / 20);
        String now = charge + "," + rest;
        if (now.equals(s.sent)) return;
        s.sent = now;
        CompoundTag t = tag(p);
        t.putInt("Charge", charge);
        t.putInt("Rest", rest);
        Net.send(p, new Shown(p.getId(), t));
    }

    static void act(ServerPlayer p, int what) {
        if (p.isSpectator() || !p.isAlive() || Forms.isDowned(p)) return;
        if (what == Act.JUMP) jump(p);
        else if (what == Act.HELP) help(p);
        else if (what >= Act.SLOT && what - Act.SLOT < Slot.values().length) press(p, Slot.values()[what - Act.SLOT]);
    }

    // ---- putting it on -----------------------------------------------------------------------------------------

    public static ItemStack of(Kind k, int tier) {
        ItemStack s = new ItemStack(ITEMS.get(k).get());
        CompoundTag t = new CompoundTag();
        t.putInt("Tier", GearRules.tier(tier));
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return s;
    }

    /** A piece as this captain has it: the third tier is only earned, so it names who earned it and fits nobody else. */
    static ItemStack of(Kind k, int tier, ServerPlayer earner) {
        ItemStack s = of(k, tier);
        if (tier > GearRules.SOLD) CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putUUID("Earner", earner.getUUID()));
        return s;
    }

    /** Whether a piece fits this player: anyone's does, unless somebody else earned it. */
    static boolean fits(ServerPlayer p, ItemStack s) {
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return !t.hasUUID("Earner") || t.getUUID("Earner").equals(p.getUUID());
    }

    public static Optional<Piece> piece(ItemStack s) {
        return s.getItem() instanceof GearItem g ? Optional.of(new Piece(g.kind, s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("Tier"))) : Optional.empty();
    }

    private static void set(ServerPlayer p, Worn w) {
        p.setData(WORN, w);
        State s = state(p);
        s.charge = Math.min(s.charge, w.tier(Kind.SHIELD_BAND) == 0 ? 0 : GearRules.shield(w.tier(Kind.SHIELD_BAND)));
        show(p);
    }

    /** Puts a piece on in its slot, or nothing (null). Returns what was there, as an item. */
    static ItemStack wear(ServerPlayer p, Slot slot, @javax.annotation.Nullable Piece next) {
        Optional<Piece> was = worn(p).in(slot);
        set(p, worn(p).with(slot, next));
        // A shield starts empty however it is swapped: taking it off and on is no way to fill it.
        if (slot == Slot.SHIELD) state(p).charge = 0;
        if (next != null) p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
        return was.map(x -> of(x.kind(), x.tier(), p)).orElse(ItemStack.EMPTY);
    }

    /** A gear slot pressed in the inventory: what is on the cursor goes on if it fits there, and what was on comes off. */
    private static void press(ServerPlayer p, Slot slot) {
        if (p.containerMenu != p.inventoryMenu) return;
        ItemStack held = p.inventoryMenu.getCarried();
        Optional<Piece> next = piece(held);
        if (!held.isEmpty() && next.filter(x -> x.kind().slot == slot).isEmpty()) return;
        if (held.isEmpty() && worn(p).in(slot).isEmpty()) return;
        if (!fits(p, held)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.not_yours");
            return;
        }
        p.inventoryMenu.setCarried(wear(p, slot, next.orElse(null)));
        p.inventoryMenu.broadcastChanges();
    }

    // ---- where it comes from -----------------------------------------------------------------------------------

    /** Hands over the pieces a captain's badges have earned and not yet given: on the piece they wear or hold, else a new one. */
    static void give(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p) || p.isSpectator() || !p.isAlive()) return;
        for (Kind k : Kind.values()) {
            int tier = Badges.get(k.badge).map(b -> b.tier(Deeds.count(p, k.badge))).orElse(0), had = worn(p).given().getOrDefault(k.id, 0);
            if (tier <= had) continue;
            set(p, worn(p).given(k, tier));
            hand(p, k, tier);
            Notify.Toast.of("gear").title("voyage.toast.gear").icon(ITEMS.get(k).get()).detail(of(k, tier).getHoverName()).send(p);
        }
    }

    /** Gives a tier of a piece: a lower tier of it that they wear or carry becomes this one. */
    static void hand(ServerPlayer p, Kind k, int tier) {
        int on = worn(p).tier(k);
        if (on > 0 && on < tier) {
            wear(p, k.slot, new Piece(k, tier));
            return;
        }
        for (ItemStack s : p.getInventory().items) if (piece(s).filter(x -> x.kind() == k && x.tier() < tier).isPresent()) {
            s.set(DataComponents.CUSTOM_DATA, of(k, tier, p).get(DataComponents.CUSTOM_DATA));
            return;
        }
        p.getInventory().placeItemBackInInventory(of(k, tier, p));
    }

    /** The best tier of a piece a player wears or carries. */
    private static int best(ServerPlayer p, Kind k) {
        int best = worn(p).tier(k);
        for (ItemStack s : p.getInventory().items) best = Math.max(best, piece(s).filter(x -> x.kind() == k).map(Piece::tier).orElse(0));
        return best;
    }

    /** The tier this empire would sell the player next, or 0. */
    static int next(ServerPlayer p, Kind k) {
        int t = best(p, k) + 1;
        return t > GearRules.SOLD ? 0 : t;
    }

    private static Optional<String> refusal(ServerPlayer p, UUID town, String place, String empireId, Kind k) {
        int tier = next(p, k);
        if (tier == 0) return Optional.of("yard_had");
        if (!EmpireHails.holds(p.server, place, empireId)) return Optional.of("yard_elsewhere");
        var r = Empires.relation(p.server, town, empireId);
        if (r.stance() == dev.primordia.core.faction.Stance.WAR) return Optional.of("not_now");
        if (r.meter() < GearRules.standing(tier)) return Optional.of("yard_standing");
        return Money.balance(p) < GearRules.price(tier) ? Optional.of("no_money") : Optional.empty();
    }

    /** Buys the piece this empire sells, at the tier after the player's own. */
    static boolean buy(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        Kind k = GearRules.soldBy(e.trait()).orElse(null);
        if (k == null) return false;
        Optional<String> no = refusal(p, town, place, empireId, k);
        if (no.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hail.no." + no.get(), e.name());
            return false;
        }
        int tier = next(p, k);
        if (!Money.pay(p, GearRules.price(tier), MoneyRules.GEAR)) return false;
        hand(p, k, tier);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.gear.bought", of(k, tier).getHoverName());
        return true;
    }

    /** The gear row of an empire's Shipyard topic. */
    static ListTag goods(ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        ListTag out = new ListTag();
        GearRules.soldBy(e.trait()).ifPresent(k -> {
            int tier = Math.max(1, Math.min(GearRules.SOLD, best(p, k) + 1));
            CompoundTag t = new CompoundTag();
            t.putString("Id", "gear:" + k.id + ":" + tier);
            t.putInt("Price", GearRules.price(tier));
            t.putString("No", refusal(p, town, place, empireId, k).orElse(""));
            out.add(t);
        });
        return out;
    }

    // ---- what it does ------------------------------------------------------------------------------------------

    /** Whether gear that moves its wearer about works here: never in a ship's rooms, a colosseum, a seat or water. */
    public static boolean moves(Player p) {
        return !Interiors.is(p.level()) && !dev.primordia.neoforge.arena.ArenaLevel.colosseum(p.level()) && !p.isPassenger() && !p.isInWater() && !p.isSpectator() && !p.getAbilities().flying && !Stages.isSpawnling(p);
    }

    private static void damaged(LivingDamageEvent.Pre e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        int tier = worn(p).tier(Kind.SHIELD_BAND);
        if (tier == 0) return;
        State s = state(p);
        s.hurt = WorldClock.now(p.server);
        var src = e.getSource();
        boolean pierces = src.is(DamageTypeTags.BYPASSES_ARMOR) || src.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        boolean player = src.getEntity() instanceof Player o && o != p || src.getEntity() instanceof CreatureEntity c && c.getOwnerUUID() != null && !c.getOwnerUUID().equals(p.getUUID());
        float soaked = GearRules.soaks(e.getNewDamage(), s.charge, pierces, player, PrimordiaConfig.creaturePvp());
        if (soaked <= 0) return;
        s.charge -= soaked;
        e.setNewDamage(e.getNewDamage() - soaked);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7f, s.charge > 0 ? 1.5f : 0.8f);
        p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + p.getBbHeight() / 2, p.getZ(), 10, p.getBbWidth() / 2, p.getBbHeight() / 3, p.getBbWidth() / 2, 0.05);
        status(p);
    }

    private static final ResourceLocation STRIDE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gear_striders");

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Worn w = worn(p);
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        int stride = w.tier(Kind.STRIDERS);
        if (speed != null) {
            double want = stride > 0 && p.isSprinting() && moves(p) ? GearRules.stride(stride) : 0;
            var on = speed.getModifier(STRIDE);
            if ((on == null ? 0 : on.amount()) != want) {
                speed.removeModifier(STRIDE);
                if (want > 0) speed.addTransientModifier(new AttributeModifier(STRIDE, want, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        if (w.on().isEmpty()) return;
        State s = state(p);
        if (p.onGround()) s.jumped = 0;
        // Coming down as slowly as the glider lets them, they land softly; one who drops is falling faster than that.
        int glider = w.tier(Kind.GLIDER);
        if (glider > 0 && !p.onGround() && moves(p) && p.getKnownMovement().y >= -GearRules.sink(glider) - 0.06) p.resetFallDistance();
        long now = WorldClock.now(p.server);
        int shield = w.tier(Kind.SHIELD_BAND);
        if (shield > 0 && s.charge < GearRules.shield(shield) && now - s.hurt >= GearRules.SHIELD_QUIET && now - s.filled >= GearRules.SHIELD_EVERY) {
            s.filled = now;
            s.charge = Math.min(GearRules.shield(shield), s.charge + 1);
        }
        if (p.tickCount % 10 == 0) status(p);
    }

    /** A jump in the air. The client has already gone up; here it is counted, and breaks a few blocks of the fall. */
    static boolean jump(ServerPlayer p) {
        int tier = worn(p).tier(Kind.JUMP_PACK);
        State s = state(p);
        if (tier == 0 || p.onGround() || !moves(p) || s.jumped >= GearRules.jumps(tier)) return false;
        s.jumped++;
        p.fallDistance = GearRules.fallAfterJump(p.fallDistance);
        p.serverLevel().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 8, p.getBbWidth() / 3, 0.05, p.getBbWidth() / 3, 0.02);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6f, 1.3f);
        return true;
    }

    /** Uses the worn helper: a mender heals its wearer and friends close by, a pack caller brings their pack. */
    static boolean help(ServerPlayer p) {
        Piece h = worn(p).in(Slot.HELPER).orElse(null);
        if (h == null) return false;
        State s = state(p);
        long now = WorldClock.now(p.server);
        if (now < s.ready) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.resting", (s.ready - now + 19) / 20);
            return false;
        }
        boolean done = h.kind() == Kind.MENDER ? mend(p, h.tier()) : call(p, h.tier());
        if (!done) return false;
        s.ready = now + GearRules.rest(h.kind(), h.tier());
        status(p);
        return true;
    }

    private static boolean friend(ServerPlayer p, LivingEntity e) {
        return e == p || e instanceof ServerPlayer o && Teams.allied(p.server, p.getUUID(), o.getUUID())
                || e instanceof CreatureEntity c && (p.getUUID().equals(c.getOwnerUUID()) || c.getOwnerUUID() != null && Teams.allied(p.server, p.getUUID(), c.getOwnerUUID()));
    }

    /** Whether the two have hit each other in the last few seconds: a friend in a duel isn't healed by the other side. */
    private static boolean fighting(ServerPlayer p, LivingEntity e) {
        return e != p && (p.getLastHurtByMob() == e || e.getLastHurtByMob() == p);
    }

    private static boolean mend(ServerPlayer p, int tier) {
        List<LivingEntity> hurt = p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(GearRules.MEND_RANGE),
                e -> e.isAlive() && e.getHealth() < e.getMaxHealth() && friend(p, e) && !fighting(p, e) && !(e instanceof CreatureEntity c && c.isDowned()) && !(e instanceof Player o && Forms.isDowned(o)));
        if (hurt.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.nobody_hurt");
            return false;
        }
        for (LivingEntity e : hurt) {
            e.heal(GearRules.mends(tier));
            p.serverLevel().sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), 3, 0.3, 0.2, 0.3, 0);
        }
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 1.6f);
        return true;
    }

    private static boolean call(ServerPlayer p, int tier) {
        List<CreatureEntity> pack = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(CreatureEntity.REJOIN_RANGE),
                c -> c.isAlive() && !c.isDowned() && !c.isPassenger() && p.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner());
        if (pack.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.no_pack");
            return false;
        }
        for (CreatureEntity c : pack) {
            if (c.distanceTo(p) > 6) c.teleportNear(p.blockPosition(), 2);
            c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, GearRules.rally(tier), 0));
            c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, GearRules.rally(tier), 0));
        }
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 1.5f, 1.4f);
        return true;
    }

    // ---- the items ---------------------------------------------------------------------------------------------

    /** A piece of gear in the hand: using it puts it on, and hands back what it takes the place of. */
    public static final class GearItem extends Item {
        public final Kind kind;

        GearItem(Kind kind, Properties props) {
            super(props);
            this.kind = kind;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack s = player.getItemInHand(hand);
            if (!(player instanceof ServerPlayer p)) return InteractionResultHolder.success(s);
            if (Stages.isSpawnling(p) || !Forms.isEvolved(p)) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.no_body");
                return InteractionResultHolder.fail(s);
            }
            if (!fits(p, s)) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.gear.not_yours");
                return InteractionResultHolder.fail(s);
            }
            Piece next = piece(s).orElseThrow();
            Notify.bar(p, Notify.Tone.NEWS, "voyage.gear.on", s.getHoverName());
            return InteractionResultHolder.consume(wear(p, kind.slot, next));
        }

        @Override
        public Component getName(ItemStack s) {
            return Component.translatable("primordia.gear.tiered", super.getName(s), Component.translatable("primordia.gear.tier." + piece(s).map(Piece::tier).orElse(1)));
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            int t = piece(s).map(Piece::tier).orElse(1);
            lines.add(Component.translatable("primordia.gear.slot." + kind.slot.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("primordia.gear." + kind.id + ".does", numbers(kind, t)).withStyle(ChatFormatting.GRAY));
            if (s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains("Earner")) lines.add(Component.translatable("primordia.gear.earned").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** The numbers a piece's tooltip names, in order. */
    private static Object[] numbers(Kind k, int t) {
        return switch (k) {
            case SHIELD_BAND -> new Object[]{GearRules.shield(t), GearRules.SHIELD_QUIET / 20};
            case JUMP_PACK -> new Object[]{GearRules.jumps(t)};
            case GLIDER -> new Object[]{Math.round(GearRules.carry(t) * 20)};
            case STRIDERS -> new Object[]{Math.round(GearRules.stride(t) * 100)};
            case MENDER -> new Object[]{GearRules.mends(t), (int) GearRules.MEND_RANGE, GearRules.rest(k, t) / 20};
            case PACK_CALLER -> new Object[]{GearRules.rally(t) / 20, GearRules.rest(k, t) / 20};
        };
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static ItemStack forTestsWear(ServerPlayer p, Kind k, int tier) {
        return wear(p, k.slot, tier == 0 ? null : new Piece(k, tier));
    }

    public static void forTestsGive(ServerPlayer p) {
        give(p);
    }

    public static void forTestsAct(ServerPlayer p, int what) {
        act(p, what);
    }

    /** The shield full, or its charge as it is (a negative number). */
    public static float forTestsCharge(ServerPlayer p, float charge) {
        if (charge >= 0) state(p).charge = charge;
        return state(p).charge;
    }

    public static boolean forTestsJump(ServerPlayer p) {
        return jump(p);
    }

    public static boolean forTestsHelp(ServerPlayer p) {
        return help(p);
    }

    public static void forTestsRested(ServerPlayer p) {
        state(p).ready = 0;
    }

    public static boolean forTestsBuy(ServerPlayer p, UUID town, String place, String empireId) {
        return buy(p, town, place, empireId, Empires.get(empireId).orElseThrow());
    }
}

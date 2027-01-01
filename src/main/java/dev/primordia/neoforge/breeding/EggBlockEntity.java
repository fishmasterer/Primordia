package dev.primordia.neoforge.breeding;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.breeding.EggBuild;
import dev.primordia.core.breeding.EggCalling;
import dev.primordia.core.breeding.LandGift;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.nest.NestService;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.core.companion.Order;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEventListener;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An incubating egg: what will hatch, who will raise it, and how far along it is. */
public class EggBlockEntity extends BlockEntity implements GameEventListener.Provider<EggEars> {
    /** Blocks within this range of the egg can keep it warm. */
    public static final int WARM_RANGE = 2;

    @Nullable private EggData data;
    @Nullable private UUID keeper;

    @Nullable public UUID keeper() { return keeper; }
    private int progress;
    private boolean warm;
    /** What the land has given it so far ({@link LandGift}): how often it was looked at, what was seen, and what came of it. */
    private int looks;
    private final int[] seen = new int[LandGift.values().length];
    private boolean settled;
    @Nullable private LandGift gift;
    /** The gifts whose part its keeper had found when they were last online, by bit: they may be away when it hatches. */
    private int found;

    /** The same for its build ({@link EggBuild}), in its second third. */
    private int buildLooks;
    private final int[] buildSeen = new int[EggBuild.values().length];
    private boolean built;
    @Nullable private EggBuild build;
    /** How often it heard each kind of work in its last third ({@link EggCalling}), and when it last did (memory only). */
    private final Map<String, Integer> heard = new HashMap<>();
    private final Map<String, Long> heardAt = new HashMap<>();
    private final EggEars ears = new EggEars(this);
    /** The species that carried it off from a Nest ({@code nest.EggThieves}), "" for none. */
    private String takenBy = "";
    /** Whether the cold slows it at the moment. */
    private boolean cold;

    public EggBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.EGG_ENTITY.get(), pos, state);
    }

    @Nullable public EggData data() { return data; }

    public int progress() { return progress; }

    public boolean warm() { return warm; }

    /** Called when the egg is set down: the player who set it down raises the hatchling. */
    public void start(EggData data, @Nullable Player keeper) {
        this.data = data;
        this.keeper = keeper == null ? null : keeper.getUUID();
        this.progress = 0;
        this.looks = 0;
        java.util.Arrays.fill(seen, 0);
        this.settled = false;
        this.gift = null;
        this.found = 0;
        this.buildLooks = 0;
        java.util.Arrays.fill(buildSeen, 0);
        this.built = false;
        this.build = null;
        this.cold = false;
        this.takenBy = "";
        this.heard.clear();
        this.heardAt.clear();
        if (keeper instanceof ServerPlayer p) learn(p);
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Raiders of {@code species} have it now: it has some time left yet, so that its keeper can come for it. */
    public void takenBy(String species) {
        takenBy = species;
        progress = dev.primordia.core.nest.EggThiefRules.held(progress, BreedingRules.INCUBATION_TICKS);
        setChanged();
    }

    public String takenBy() { return takenBy; }

    /** Goes on from what an egg was elsewhere ({@code saveWithoutMetadata}, or an item's {@link #stackAsItIs}). */
    public void resume(CompoundTag as, HolderLookup.Provider registries) {
        loadCustomOnly(as, registries);
        if (level == null) return;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Set down again from an item, by {@code by}: one won back from thieves goes on from where it was. */
    public void setDown(ItemStack stack, EggData data, @Nullable Player by) {
        start(data, by);
        var as = stack.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
        if (as == null || level == null) return;
        resume(as.copyTag(), level.registryAccess());
        takenBy = "";
        keeper = by == null ? null : by.getUUID();
        if (by instanceof ServerPlayer p) learn(p);
    }

    /** The egg as an item that goes on from where it was once it is set down. */
    public ItemStack stackAsItIs(HolderLookup.Provider registries) {
        ItemStack stack = stackFor(data);
        saveToItem(stack, registries);
        return stack;
    }

    /** Test hook: jump the incubation forward. */
    public void advance(int ticks) {
        progress += ticks;
        setChanged();
    }

    /** What the land gave it, once that is settled. */
    public Optional<LandGift> gift() { return Optional.ofNullable(gift); }

    /** Whether its first third is over, and with it what the land can give. */
    public boolean settled() { return settled; }

    /** What warmth made of its build, once its second third is over. */
    public Optional<EggBuild> build() { return Optional.ofNullable(build); }

    /** The game hands an egg the sounds near it, as it does a sculk sensor. */
    @Override
    public EggEars getListener() { return ears; }

    /** Whether it is in its last third. */
    boolean listens() { return data != null && built && EggBuild.over(progress); }

    /** Counts work it hears. False if it has just heard the same. */
    boolean hear(ServerLevel level, String job) {
        long now = level.getGameTime();
        Long last = heardAt.get(job);
        if (last != null && now - last < EggCalling.EVERY && now >= last) return false;
        heardAt.put(job, now);
        heard.merge(job, 1, Integer::sum);
        puff(level, net.minecraft.core.particles.ParticleTypes.NOTE, 1);
        setChanged();
        return true;
    }

    /** How often it has heard a job. */
    public int hears(String job) { return heard.getOrDefault(job, 0); }

    /** The job it would hatch with now. */
    public Optional<String> calling() { return EggCalling.of(heard); }

    private static boolean canDo(Genome body, String job) {
        var r = NestJobs.ratings(Optional.of(body), Map.of()).get(job);
        return r != null && r.pips() > 0;
    }

    /** The body as it will hatch. */
    private Genome shaped() {
        Genome body = gifted();
        return build == null ? body : build.shape(body, PartDataLoader.INSTANCE);
    }

    private Component callingLine() {
        String job = EggCalling.loudest(heard).orElse(null);
        if (data == null) return Component.empty();
        if (job == null) return Notify.text("breeding.calling.nothing_yet");
        if (EggCalling.muddled(heard)) return Notify.text("breeding.calling.muddled");
        return Notify.text(!canDo(shaped(), job) ? "breeding.calling.cant" : calling().isPresent() ? "breeding.calling.enough" : "breeding.calling.more", jobName(job));
    }

    private static Component jobName(String job) { return Component.translatable("primordia.ui.journal.pack.job." + job); }

    private void learn(ServerPlayer p) {
        found = 0;
        for (LandGift g : LandGift.values()) if (LandGifts.found(p, g)) found |= 1 << g.ordinal();
    }

    private boolean found(LandGift g) { return (found & 1 << g.ordinal()) != 0; }

    /** Looks at the land round it. */
    private void look(ServerLevel level) {
        if (keeper != null && level.getServer().getPlayerList().getPlayer(keeper) instanceof ServerPlayer p) learn(p);
        LandGift.Spot spot = LandGifts.spot(level, worldPosition);
        Optional<EggBuild> shapes = EggBuild.of(spot);
        cold = shapes.orElse(null) == EggBuild.BULKIER;
        if (settled) {
            if (built || !EggBuild.during(progress)) return;
            buildLooks++;
            shapes.ifPresent(b -> {
                buildSeen[b.ordinal()]++;
                if (changes(b)) puff(level, LandGifts.sign(b), 2);
            });
            return;
        }
        looks++;
        LandGift.of(spot).ifPresent(g -> {
            seen[g.ordinal()]++;
            if (takes(g)) puff(level, LandGifts.sign(g), 2);
        });
    }

    /** Its first third is over: it keeps what it saw most of the time. */
    private void settle(ServerLevel level) {
        if (looks == 0) look(level);
        settle(level, LandGift.most(looks, seen).orElse(null));
    }

    private void settle(ServerLevel level, @Nullable LandGift g) {
        settled = true;
        gift = g;
        if (g != null && takes(g)) puff(level, LandGifts.sign(g), 16);
        setChanged();
    }

    /** Its second third is over: its build is what warmth made of it most of that time. */
    private void settleBuild(ServerLevel level) {
        built = true;
        cold = false;
        // Hurried through it by a command, it has not looked yet.
        build = (buildLooks == 0 ? EggBuild.of(LandGifts.spot(level, worldPosition)) : EggBuild.most(buildLooks, buildSeen)).orElse(null);
        if (build != null && changes(build)) puff(level, LandGifts.sign(build), 16);
        setChanged();
    }

    /** The body it hatches with before warmth has its say. */
    private Genome gifted() {
        return gift != null && takes(gift) ? gift.give(data.genome(), PartDataLoader.INSTANCE).body() : data.genome();
    }

    private boolean changes(EggBuild b) {
        if (data == null) return false;
        Genome body = gifted();
        return !b.shape(body, PartDataLoader.INSTANCE).equals(body);
    }

    /** Lightning struck beside it. */
    void struck(ServerLevel level) {
        if (data != null && !settled && !LandGift.over(progress)) settle(level, LandGift.SPARK);
    }

    private boolean takes(LandGift g) {
        return data != null && g.fate(data.genome(), found(g), PartDataLoader.INSTANCE) == LandGift.Fate.TAKES;
    }

    private void puff(ServerLevel level, net.minecraft.core.particles.ParticleOptions sign, int n) {
        level.sendParticles(sign, worldPosition.getX() + 0.5, worldPosition.getY() + 0.6, worldPosition.getZ() + 0.5, n, 0.25, 0.2, 0.25, 0.01);
    }

    /** How long it has left, and what the land does for it. */
    public Component state(ServerLevel level) {
        boolean warmNow = isWarm(level, worldPosition) || warm;
        LandGift.Spot spot = LandGifts.spot(level, worldPosition);
        boolean coldNow = !built && EggBuild.of(spot).orElse(null) == EggBuild.BULKIER;
        int minutes = Math.max(1, (int) Math.ceil(EggBuild.ticksLeft(progress, warmNow, coldNow) / 1200.0));
        var line = Notify.text("breeding.land.left", minutes).append(" ");
        if (!LandGift.over(progress)) return line.append(landLine(spot)); // lightning may have settled it already
        if (!EggBuild.over(progress)) return line.append(buildLine(spot));
        return line.append(callingLine());
    }

    private Component buildLine(LandGift.Spot spot) {
        if (data == null) return Component.empty();
        if (spot.fire() && spot.isCold()) return Notify.text("breeding.build.fire_and_cold");
        return EggBuild.of(spot).map(b -> Notify.text("breeding.build." + b.id + (changes(b) ? ".gives" : ".full")))
                .orElseGet(() -> Notify.text("breeding.build.nothing_yet"));
    }

    private Component landLine(LandGift.Spot spot) {
        if (data == null) return Component.empty();
        if (settled) return gift == null ? Notify.text("breeding.land.nothing_took") : line(gift, true);
        if (spot.mixed()) return Notify.text(spot.fire() ? "breeding.land.fire_and_cold" : "breeding.land.water_and_cold");
        return LandGift.of(spot).map(g -> line(g, false)).orElseGet(() -> Notify.text("breeding.land.nothing_yet"));
    }

    private Component line(LandGift g, boolean done) {
        return Notify.text("breeding.land." + g.id + switch (g.fate(data.genome(), found(g), PartDataLoader.INSTANCE)) {
            case TAKES -> done ? ".took" : ".gives";
            case UNFOUND -> ".unfound";
            case HAS -> ".has";
            case NO_ROOM -> ".no_room";
        });
    }

    /** Whether the land where it stands does anything for it that is worth telling whoever set it down. */
    boolean landSpeaks(ServerLevel level) {
        LandGift.Spot spot = LandGifts.spot(level, worldPosition);
        return spot.mixed() || LandGift.of(spot).isPresent();
    }

    public static ItemStack stackFor(EggData data) {
        ItemStack stack = new ItemStack(Primordia.CREATURE_EGG_ITEM.get());
        stack.set(Primordia.EGG_DATA.get(), data);
        return stack;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, EggBlockEntity egg) {
        if (egg.data == null || !(level instanceof ServerLevel server)) return;
        if (level.getGameTime() % 40 == 0) {
            egg.warm = isWarm(level, pos) || dev.primordia.neoforge.nest.NestCare.healerWarms(server, pos, egg.keeper);
            if (egg.warm) server.sendParticles(ParticleTypes.SMALL_FLAME, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 1, 0.15, 0.1, 0.15, 0);
            egg.look(server);
        }
        if (!egg.cold || !EggBuild.during(egg.progress) || level.getGameTime() % EggBuild.COLD_SLOWS == 0) egg.progress += BreedingRules.incubationStep(egg.warm);
        if (egg.progress % 20 == 0) egg.setChanged();
        if (!egg.settled && LandGift.over(egg.progress)) egg.settle(server);
        if (egg.settled && !egg.built && EggBuild.over(egg.progress)) egg.settleBuild(server);

        int crack = Math.min(2, egg.progress * 3 / BreedingRules.INCUBATION_TICKS);
        if (crack != state.getValue(EggBlock.HATCH)) {
            level.setBlock(pos, state.setValue(EggBlock.HATCH, crack), 3); // comparators are told too
            level.playSound(null, pos, PrimordiaSounds.EGG_CRACK.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        }
        if (egg.progress >= BreedingRules.INCUBATION_TICKS) egg.hatch(server, pos);
    }

    /** On moss (like a sniffer egg), or next to a Nest, a lit campfire, fire, lava or magma. */
    public static boolean isWarm(Level level, BlockPos pos) {
        if (level.getBlockState(pos.below()).is(Blocks.MOSS_BLOCK)) return true;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-WARM_RANGE, -1, -WARM_RANGE), pos.offset(WARM_RANGE, 1, WARM_RANGE))) {
            BlockState s = level.getBlockState(p);
            if (s.is(Primordia.NEST.get()) || LandGifts.burns(s)) return true;
        }
        return false;
    }

    /** Removes the egg and hatches a young creature bonded to whoever set the egg down. */
    @Nullable
    public CreatureEntity hatch(ServerLevel level, BlockPos pos) {
        if (data == null) return null;
        EggData d = data;
        boolean theirs = !takenBy.isEmpty() && dev.primordia.neoforge.nest.EggThieves.keep(level, pos, takenBy);
        data = null; // the block's drops are empty from here on
        level.removeBlock(pos, false);
        level.playSound(null, pos, PrimordiaSounds.EGG_HATCH_BIG.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        level.sendParticles(dev.primordia.neoforge.Motes.SHELL.type(), pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 14, 0.2, 0.2, 0.2, 0.08);

        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
        ServerPlayer owner = keeper == null ? null : level.getServer().getPlayerList().getPlayer(keeper);
        if (owner != null) learn(owner);
        LandGift took = gift != null && gift.fate(d.genome(), found(gift), PartDataLoader.INSTANCE) == LandGift.Fate.TAKES ? gift : null;
        Genome body = d.genome();
        if (took != null) {
            LandGift.Given given = took.give(body, PartDataLoader.INSTANCE);
            body = given.body();
            if (!d.lines().contains(took.id)) LandGifts.mark(c.getPersistentData(), took, given.was()); // else it is its own now, and its young's
        }
        Genome shaped = build == null ? body : build.shape(body, PartDataLoader.INSTANCE);
        EggBuild grew = shaped.equals(body) ? null : build;
        if (grew != null) LandGifts.markBuild(c.getPersistentData(), body.maxRadius());
        body = theirs ? dev.primordia.core.progress.MobParts.without(shaped, PartDataLoader.INSTANCE) : shaped; // wild from here on
        c.setGenome(body);
        Genome grown = body;
        String called = calling().filter(j -> canDo(grown, j)).orElse(null);
        if (called != null) c.work.setDays(Map.of(called, EggCalling.DAYS));
        c.setDwelling(dev.primordia.core.dwell.Dwelling.byId(d.born()));
        c.hatchYoung(BreedingRules.GROWTH_TICKS);
        c.setPersistenceRequired();
        if (theirs) {
            // Those who took it raise it: it is one of the wild, and can be won over like any other.
        } else if (owner != null) {
            c.tame(owner);
        } else if (keeper != null) {
            c.setTame(true, true);
            c.setOwnerUUID(keeper);
        }
        if (!theirs) c.setOrder(Order.FOLLOW);
        level.addFreshEntity(c);
        if (theirs) {
            if (owner != null) Notify.event(owner, "pack", Optional.of(body), "nest.thief.hatched_theirs", d.genome().name());
            return c;
        }
        dev.primordia.neoforge.nest.NestCare.hatched(level, pos, keeper);

        if (owner != null) {
            // Its parents' parts only: what the land gave is a part they have found already, which would be refined for nothing.
            for (PartPlacement p : d.genome().parts())
                if (Progression.bodiesTeach(p.partId()))
                    Progression.unlockPart(owner, p.partId());
            Notify.event(owner, "pack", Optional.of(body), "breeding.egg_block_entity.hatchling_has_hatched_fragile", d.genome().name());
            if (took != null) Notify.event(owner, "pack", Optional.of(body), "breeding.land." + took.id + (d.lines().contains(took.id) ? ".true" : ".hatched"));
            if (grew != null) Notify.event(owner, "pack", Optional.of(body), "breeding.build." + grew.id + ".hatched");
            if (called != null) Notify.event(owner, "pack", Optional.of(body), "breeding.calling.hatched", jobName(called), EggCalling.DAYS, NestService.DAYS);
            if (CreatureEntity.packSize(owner) > CreatureEntity.packLimit(owner)) {
                if (Nests.hasRoom(owner)) {
                    Nests.sendHome(owner, c);
                } else {
                    c.setOrder(Order.STAY);
                    Notify.bar(owner, Notify.Tone.NOTE, "breeding.egg_block_entity.pack_full_so_waits");
                }
            }
        }
        return c;
    }

    // ---- saving and syncing ------------------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (data != null) EggData.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), data)
                .result().ifPresent(t -> tag.put("Egg", t));
        if (keeper != null) tag.putUUID("Keeper", keeper);
        tag.putInt("Progress", progress);
        if (!takenBy.isEmpty()) tag.putString("TakenBy", takenBy);
        CompoundTag land = new CompoundTag();
        land.putBoolean("Settled", settled);
        if (gift != null) land.putString("Gift", gift.id);
        land.putInt("Looks", looks);
        land.putIntArray("Seen", seen);
        land.putInt("Found", found);
        land.putBoolean("Built", built);
        if (build != null) land.putString("Build", build.id);
        land.putInt("BuildLooks", buildLooks);
        land.putIntArray("BuildSeen", buildSeen);
        CompoundTag sounds = new CompoundTag();
        heard.forEach(sounds::putInt);
        land.put("Heard", sounds);
        tag.put("Land", land);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        data = tag.contains("Egg") ? EggData.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("Egg"))
                .result().orElse(null) : null;
        keeper = tag.hasUUID("Keeper") ? tag.getUUID("Keeper") : null;
        progress = tag.getInt("Progress");
        takenBy = tag.getString("TakenBy");
        CompoundTag land = tag.getCompound("Land");
        settled = !tag.contains("Land") || land.getBoolean("Settled"); // an egg set down before there was any of this hatches as it was laid
        gift = LandGift.byId(land.getString("Gift")).orElse(null);
        looks = land.getInt("Looks");
        read(land.getIntArray("Seen"), seen);
        found = land.getInt("Found");
        // One from before warmth shaped anything keeps its build if it is past its second third.
        built = !tag.contains("Land") || (land.contains("Built") ? land.getBoolean("Built") : EggBuild.over(progress));
        build = EggBuild.byId(land.getString("Build")).orElse(null);
        buildLooks = land.getInt("BuildLooks");
        read(land.getIntArray("BuildSeen"), buildSeen);
        heard.clear();
        CompoundTag sounds = land.getCompound("Heard");
        for (String job : NestRoles.ALL) if (sounds.getInt(job) > 0) heard.put(job, sounds.getInt(job));
    }

    private static void read(int[] from, int[] into) {
        for (int i = 0; i < into.length; i++) into[i] = i < from.length ? from[i] : 0;
    }

    /** Clients get the whole egg: they need its colours to tint the shell. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

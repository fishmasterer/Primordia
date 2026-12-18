package dev.primordia.neoforge.ownership;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.Roster;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.save.Migrations;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World data for shared ownership: every owned creature (with a snapshot of the ones in unloaded chunks) and
 * every settlement. Lives with the overworld's data, so it is there whoever is online.
 */
public final class OwnershipData extends WorldStore<OwnershipData.Owned> {
    public static final String NAME = "primordia_ownership";
    /** Its save format lives with the others in {@link dev.primordia.neoforge.save.SaveFormats#OWNERSHIP}. */
    static final Migrations<CompoundTag> MIGRATIONS = dev.primordia.neoforge.save.SaveFormats.OWNERSHIP;

    /** The roster and the settlements. Mutable, so changed through {@link #edit} on a copy. */
    public record Owned(Roster<CompoundTag> roster, Map<UUID, Settlement> settlements) {
        static Owned empty() {
            return new Owned(new Roster<>(), new LinkedHashMap<>());
        }

        Owned copy() {
            return new Owned(roster.copy(), new LinkedHashMap<>(settlements));
        }
    }

    static final Codec<Owner> OWNER = WorldCodecs.byId(Owner::parse, Owner::encode, "owner");

    static final Codec<Roster.Entry<CompoundTag>> MEMBER = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Entity").forGetter(Roster.Entry::entity),
            OWNER.fieldOf("Owner").forGetter(Roster.Entry::owner),
            WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Roster.Entry::name),
            WorldCodecs.field(Codec.STRING, "Dimension", "").forGetter(Roster.Entry::dimension),
            WorldCodecs.field(Codec.DOUBLE, "X", 0.0).forGetter(Roster.Entry::x),
            WorldCodecs.field(Codec.DOUBLE, "Y", 0.0).forGetter(Roster.Entry::y),
            WorldCodecs.field(Codec.DOUBLE, "Z", 0.0).forGetter(Roster.Entry::z),
            WorldCodecs.field(WorldCodecs.byName(Roster.State.class), "State", Roster.State.UNLOADED).forGetter(Roster.Entry::state),
            WorldCodecs.field(Codec.LONG, "LastSeen", 0L).forGetter(Roster.Entry::lastSeen),
            WorldCodecs.optional(CompoundTag.CODEC, "Data").forGetter(e -> Optional.ofNullable(e.data()))
    ).apply(i, (id, owner, name, dim, x, y, z, state, seen, data) ->
            new Roster.Entry<>(id, owner, name, dim, x, y, z, state, seen, data.orElse(null))));

    static final Codec<Settlement> SETTLEMENT = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Settlement::id),
            WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Settlement::name),
            WorldCodecs.UUID.fieldOf("Species").forGetter(Settlement::species),
            WorldCodecs.optional(WorldCodecs.UUID, "Leader").forGetter(Settlement::leader),
            WorldCodecs.field(Codec.STRING, "Dimension", "").forGetter(Settlement::dimension),
            WorldCodecs.field(Codec.INT, "X", 0).forGetter(Settlement::x),
            WorldCodecs.field(Codec.INT, "Y", 0).forGetter(Settlement::y),
            WorldCodecs.field(Codec.INT, "Z", 0).forGetter(Settlement::z)
    ).apply(i, Settlement::new));

    /** {@code Members}: the roster, {@code Settlements}: every settlement. */
    static final Codec<Owned> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(MEMBER), "Members", List.of()).forGetter(o -> List.copyOf(o.roster().all())),
            WorldCodecs.field(WorldCodecs.list(SETTLEMENT), "Settlements", List.of()).forGetter(o -> List.copyOf(o.settlements().values()))
    ).apply(i, (members, towns) -> {
        Owned o = Owned.empty();
        members.forEach(o.roster()::put);
        towns.forEach(s -> o.settlements().put(s.id(), s));
        return o;
    }));

    public static final Kind<Owned, OwnershipData> KIND =
            WorldStore.kind(NAME, MIGRATIONS, CODEC, Owned::empty, OwnershipData::new).copyOnWrite(Owned::copy);
    public static final Factory<OwnershipData> FACTORY = KIND.factory();

    private OwnershipData(Owned owned) {
        super(KIND, owned);
    }

    public static OwnershipData get(MinecraftServer server) {
        return KIND.get(server);
    }

    /** Every owned creature. Read-only: change it with {@link #putMember} and {@link #removeMember}. */
    public Roster<CompoundTag> roster() { return get().roster(); }

    /** Records (or updates) a member. */
    public void putMember(Roster.Entry<CompoundTag> e) {
        edit(o -> { o.roster().put(e); return null; });
    }

    /** Takes a member off the roster. Returns its entry, if it had one. */
    public Optional<Roster.Entry<CompoundTag>> removeMember(UUID entity) {
        if (roster().get(entity).isEmpty()) return Optional.empty();
        return edit(o -> o.roster().remove(entity));
    }

    public Optional<Settlement> settlement(UUID id) { return Optional.ofNullable(get().settlements().get(id)); }

    public Collection<Settlement> settlements() { return java.util.Collections.unmodifiableCollection(get().settlements().values()); }

    public void putSettlement(Settlement s) {
        edit(o -> o.settlements().put(s.id(), s));
    }

    public Optional<Settlement> settlementNamed(String name) {
        return get().settlements().values().stream().filter(s -> s.name().equalsIgnoreCase(name)).findFirst();
    }
}

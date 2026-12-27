package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The deeds of the kin of a world ({@link KinStory}). Anything that wants one told calls {@link #tell}, with the creature's id. */
public final class KinStories {
    private KinStories() {}

    public static final class Data extends WorldStore<KinStory.Book> {
        public static final String NAME = "primordia_kin_stories";

        private static final Codec<KinStory.Deed> DEED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(KinStory.Kind::byId, KinStory.Kind::id, "deed").fieldOf("Kind").forGetter(KinStory.Deed::kind),
                WorldCodecs.field(Codec.STRING, "About", "").forGetter(KinStory.Deed::about),
                WorldCodecs.field(Codec.LONG, "Day", 1L).forGetter(KinStory.Deed::day)
        ).apply(i, KinStory.Deed::new));
        private static final Codec<KinStory.Book> BOOK = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.unboundedMap(WorldCodecs.UUID_TEXT, WorldCodecs.list(DEED, () -> SaveBackups.unreadable(NAME)).xmap(KinStory::new, KinStory::deeds)),
                        "Stories", Map.of()).forGetter(KinStory.Book::stories)
        ).apply(i, KinStory.Book::new));

        public static final Kind<KinStory.Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.KIN_STORIES, BOOK, () -> KinStory.Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(KinStory.Book b) {
            super(KIND, b);
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getServer() != null) forget(c.getServer(), c.getUUID());
        });
    }

    public static KinStory of(MinecraftServer server, UUID id) {
        return Data.KIND.get(server).get().of(id);
    }

    /** A deed of this creature's, done today. It need not be a member of anything, nor be loaded. */
    public static void tell(MinecraftServer server, UUID id, KinStory.Kind kind, String about) {
        long day = WorldClock.day(server) + 1;
        Data.KIND.get(server).update(b -> b.add(id, new KinStory.Deed(kind, about, day)));
    }

    static void forget(MinecraftServer server, UUID id) {
        Data.KIND.get(server).update(b -> b.without(id));
    }

    /** {@code by} brought down one of a rival's. Told only of a member of the tribe that is at odds with them. */
    static void beat(MinecraftServer server, Entity by, UUID rival, KinStory.Kind kind) {
        if (!(by instanceof CreatureEntity c)) return;
        Optional<RivalTribe> r = RivalSavedData.get(server).get(rival);
        if (r.isEmpty() || TribeRoles.tribeOf(c).filter(t -> t.id().equals(r.get().tribe())).isEmpty()) return;
        tell(server, c.getUUID(), kind, r.get().name());
    }

    /** The raiders were beaten off: told of the guards who were at the camp. */
    static void held(MinecraftServer server, Tribe t, String rival) {
        var level = Tribes.levelOf(server, t);
        if (level == null) return;
        List<UUID> there = t.members().stream().filter(m -> m.role().equals(dev.primordia.core.sim.Roles.GUARD)).map(TribeMember::id)
                .filter(id -> level.getEntity(id) instanceof CreatureEntity c && c.isAlive()).toList();
        there.forEach(id -> tell(server, id, KinStory.Kind.HELD_CAMP, rival));
    }

    /** The stories read again as they would be after a restart. */
    public static KinStory.Book forTestsAgain(MinecraftServer server) {
        var saved = Data.KIND.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        return Data.FACTORY.deserializer().apply(saved, server.registryAccess()).get();
    }
}

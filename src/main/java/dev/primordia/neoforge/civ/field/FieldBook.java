package dev.primordia.neoforge.civ.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Optional;

/**
 * World data {@code primordia_battlefields}: what each square of the map was like the first time armies met there, so its
 * battlefield is always the same one. The ground itself is not kept: it can always be made again.
 */
public final class FieldBook extends WorldStore<FieldBook.Book> {
    public static final String NAME = "primordia_battlefields";

    /** One battlefield: the dimension it belongs to, by id, its square of that map, and what it is made from. */
    public record Field(String dim, int x, int z, FieldPlace place) {}

    public record Book(List<Field> fields) {
        static final Book EMPTY = new Book(List.of());
    }

    private static final Codec<FieldPlace> PLACE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byName(FieldLand.class).fieldOf("Land").forGetter(FieldPlace::land),
            Codec.doubleRange(0, 1).fieldOf("Hills").forGetter(FieldPlace::hills),
            Codec.BOOL.fieldOf("Water").forGetter(FieldPlace::water),
            Codec.doubleRange(0, 1).fieldOf("Woods").forGetter(FieldPlace::woods),
            Codec.LONG.fieldOf("Seed").forGetter(FieldPlace::seed)
    ).apply(i, FieldPlace::new));
    private static final Codec<Field> FIELD = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("Dim").forGetter(Field::dim),
            Codec.INT.fieldOf("X").forGetter(Field::x),
            Codec.INT.fieldOf("Z").forGetter(Field::z),
            PLACE.fieldOf("Place").forGetter(Field::place)
    ).apply(i, Field::new));
    static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(FIELD), "Fields", List.of()).forGetter(Book::fields)
    ).apply(i, Book::new));

    public static final Kind<Book, FieldBook> KIND = WorldStore.kind(NAME, SaveFormats.BATTLEFIELDS, CODEC, () -> Book.EMPTY, FieldBook::new);
    public static final Factory<FieldBook> FACTORY = KIND.factory();

    private FieldBook(Book b) {
        super(KIND, b);
    }

    public static FieldBook get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Optional<Field> find(String dim, int x, int z) {
        return get().fields().stream().filter(f -> f.x() == x && f.z() == z && f.dim().equals(dim)).findFirst();
    }

    /** Keeps what a square is like. If it was kept already, that stands. */
    void keep(Field field) {
        if (find(field.dim(), field.x(), field.z()).isEmpty()) update(b -> new Book(WorldCodecs.plus(b.fields(), field)));
    }
}

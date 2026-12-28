package dev.primordia.neoforge.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.weapon.Armoury;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Enchant;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** World data {@code primordia_weapons}: the {@link Armoury}. Kept by player, so no body, death or copy of a creature can lose or double a weapon. */
public final class WeaponsData extends WorldStore<Armoury> {
    public static final String NAME = "primordia_weapons";

    public static final Codec<Design> DESIGN = WorldCodecs.byId(Design::parse, Design::code, "weapon design");

    private static final Codec<Weapon> WEAPON = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Weapon::id),
            DESIGN.fieldOf("Design").forGetter(Weapon::design),
            WorldCodecs.field(WorldCodecs.byId(Quality::byId, Quality::id, "quality"), "Quality", Quality.PLAIN).forGetter(Weapon::quality),
            WorldCodecs.field(Codec.STRING, "From", "").forGetter(Weapon::from),
            WorldCodecs.flag("Won").forGetter(Weapon::won),
            WorldCodecs.optional(WorldCodecs.UUID, "Wearer").forGetter(Weapon::wearer),
            WorldCodecs.unless(WorldCodecs.map(WorldCodecs.byId(Enchant::byId, Enchant::id, "weapon enchantment"), Codec.INT, WeaponsData::backUp), "Enchants", Map.of()).forGetter(Weapon::enchants)
    ).apply(i, Weapon::new));

    public static final Codec<WeaponBook> BOOK = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.byId(Piece::byId, Piece::id, "weapon piece"), Codec.DOUBLE, WeaponsData::backUp), "Points", Map.of()).forGetter(WeaponBook::points),
            WorldCodecs.field(Codec.DOUBLE, "Stamina", CarvingRules.maxStamina(CarvingRules.FIRST_HAND)).forGetter(WeaponBook::stamina),
            WorldCodecs.field(WorldCodecs.list(WEAPON, WeaponsData::backUp), "Weapons", List.of()).forGetter(WeaponBook::weapons),
            WorldCodecs.field(WorldCodecs.list(DESIGN, WeaponsData::backUp), "Designs", List.of()).forGetter(WeaponBook::designs)
    ).apply(i, WeaponBook::new));

    public static final Codec<Armoury> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, BOOK, WeaponsData::backUp), "Books", Map.of()).forGetter(Armoury::books),
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "Chiefs", List.of()).forGetter(a -> List.copyOf(a.chiefs())),
            WorldCodecs.unless(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.DOUBLE), "Carving", Map.of()).forGetter(Armoury::carving)
    ).apply(i, (books, chiefs, carving) -> new Armoury(books, Set.copyOf(chiefs), carving)));

    public static final Kind<Armoury, WeaponsData> KIND = WorldStore.kind(NAME, SaveFormats.WEAPONS, CODEC, () -> Armoury.EMPTY, WeaponsData::new);
    public static final Factory<WeaponsData> FACTORY = KIND.factory();

    private WeaponsData(Armoury armoury) {
        super(KIND, armoury);
    }

    /** Something in the file couldn't be read, and the next save will be without it. */
    private static void backUp() { SaveBackups.skipped(NAME); }

    public static void forTestsOldSkill(MinecraftServer server, Map<java.util.UUID, Double> carving) {
        get(server).update(a -> new Armoury(a.books(), a.chiefs(), carving));
    }

    static WeaponsData get(MinecraftServer server) {
        return KIND.get(server);
    }
}

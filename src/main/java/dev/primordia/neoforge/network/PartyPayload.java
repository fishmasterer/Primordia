package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.SquadNbt;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: everything the Party screen shows (docs/squads.md, "The Party screen"). The screen works its numbers out from
 * the two rosters with the same rules as the server, so that it can show them before anything is settled.
 *
 * @param open     whether the screen opens if it isn't yet
 * @param town     the town whose fund pays, "" without one
 * @param apart    why troops can't be moved to and from the garrison, a key under {@code party.apart}, or "" while they can
 * @param party    the player's own troops, and {@code garrison} the town's
 * @param state    what the party does: a {@code Party.State}, or "" without one
 * @param numbers  see {@link Numbers}
 * @param commands whether the player may move the garrison's troops, and {@code spends} whether they may spend the town's fund
 * @param steps    every step up from a troop that is here, and what stops it
 * @param bodies   the bodies of the species that are here
 * @param heroes   those who go with the player, and {@code leaders} who drills the garrison
 * @param held     the captives with the party, and {@code jail} those in the town's Jail
 * @param buyer    the city that buys captives from them now, "" without one
 * @param post     the city their town holds that they stand in, whose garrison is the one beside them
 * @param captain  the hero whose party {@code garrison} is instead, or {@link PartyActionPayload#GARRISON}
 * @param yard     where the garrison stands, or nothing for a party that is met where the player is
 */
public record PartyPayload(boolean open, String town, String apart, Roster party, Roster garrison, String state, Numbers numbers, boolean commands, boolean spends,
                           List<Up> steps, List<Genome> bodies, List<Hero> heroes, List<Hero> leaders,
                           Captives held, Captives jail, String buyer, Post post, UUID captain, Optional<Yard> yard) implements CustomPacketPayload {
    /**
     * @param most    the most troops of the party, and {@code garrisonMost} of the garrison
     * @param day     the town's online day, by which wounds are told
     * @param food    what the party carries, {@code hungry} the dawns it had too little, {@code spirit} what recent fights did to its morale
     * @param store   the town's food store, and {@code citizens} who eat from it
     * @param fund    what the town's fund holds
     * @param able    citizens who can still be called up today
     * @param jailMost the most captives the Jail holds, and {@code purse} what the city that buys them can still spend today
     * @param heroTroops what the heroes with the player add to {@code most}, and {@code heroMorale} to the party's morale, {@code cheaper} hundredths off its wages, and {@code ransom} hundredths more for captives
     * @param fare    how many kinds of food the party has with it
     * @param before  how many of the town's troops share its free guard before the party does, and {@code others} how many are out without it
     */
    public record Numbers(int most, int garrisonMost, long day, int food, int hungry, int spirit, int garrisonHungry, int store, int citizens, int fund, int able, int colour, boolean marshal, int barracks, int heroTroops, int heroMorale, int jailMost, int purse, int cheaper, int ransom, int fare, int before, int others) {
        public static final Numbers NONE = new Numbers(30, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** One step up for a species: from a troop to the next, what one costs, and what stops it but learning and money. */
    public record Up(UUID species, String from, String to, int price, List<String> stops) {}

    /**
     * Somebody with a name.
     *
     * @param is     what they are: "" for the player and for whoever is no hero, else a key under {@code hero}: kin or companion
     * @param task   where a hero is or what they do, a key under {@code hero.task}
     * @param skill  the id of a hero's best skill, or "" with none yet, and {@code level} how good they are at it
     * @param choice whether a talent waits to be chosen
     */
    public record Hero(UUID id, String name, Genome body, int pips, String is, String task, String skill, int level, boolean choice) {
        public Hero(UUID id, String name, Genome body, int pips) {
            this(id, name, body, pips, "", "", "", 0, false);
        }
    }

    /**
     * A held city and its garrison: its name, "" without one.
     *
     * @param beaten whether it was taken today, so that its own troops can be made captives
     * @param limit  the daily wages its governor hires up to, and {@code needs} the troops that keep it from rebelling
     */
    public record Post(String city, boolean beaten, int limit, int needs) {
        public static final Post NONE = new Post("", false, 0, 0);
    }

    /** The building the town's troops stand before, the middle of its floor and the ground before its front. */
    public record Yard(BlockPos middle, BlockPos door) {}

    public static final PartyPayload NONE = new PartyPayload(false, "", "", Roster.NONE, Roster.NONE, "", Numbers.NONE, false, false, List.of(), List.of(), List.of(), List.of(), Captives.NONE, Captives.NONE, "", Post.NONE, PartyActionPayload.GARRISON, Optional.empty());

    public static final Type<PartyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "party"));
    public static final StreamCodec<FriendlyByteBuf, PartyPayload> STREAM_CODEC = StreamCodec.of(PartyPayload::write, PartyPayload::read);
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);

    private static void write(FriendlyByteBuf b, PartyPayload m) {
        b.writeBoolean(m.open);
        b.writeUtf(m.town);
        b.writeUtf(m.apart);
        CompoundTag t = new CompoundTag();
        t.put("Party", SquadNbt.writeAll(m.party.stacks()));
        t.put("Garrison", SquadNbt.writeAll(m.garrison.stacks()));
        t.put("Held", captives(m.held));
        t.put("Jail", captives(m.jail));
        b.writeNbt(t);
        b.writeUtf(m.buyer);
        b.writeUtf(m.state);
        Numbers n = m.numbers;
        for (int i : new int[] {n.most, n.garrisonMost, n.food, n.hungry, n.spirit, n.garrisonHungry, n.store, n.citizens, n.fund, n.able, n.colour, n.barracks, n.heroTroops, n.heroMorale, n.jailMost, n.purse, n.cheaper, n.ransom, n.fare, n.before, n.others}) b.writeInt(i);
        b.writeVarLong(n.day);
        b.writeBoolean(n.marshal);
        b.writeBoolean(m.commands);
        b.writeBoolean(m.spends);
        b.writeCollection(m.steps, (o, u) -> {
            o.writeUUID(u.species);
            o.writeUtf(u.from);
            o.writeUtf(u.to);
            o.writeVarInt(u.price);
            o.writeCollection(u.stops, FriendlyByteBuf::writeUtf);
        });
        b.writeCollection(m.bodies, BODY);
        for (List<Hero> l : List.of(m.heroes, m.leaders)) b.writeCollection(l, (o, h) -> {
            o.writeUUID(h.id);
            o.writeUtf(h.name);
            BODY.encode(o, h.body);
            o.writeByte(h.pips);
            o.writeUtf(h.is);
            o.writeUtf(h.task);
            o.writeUtf(h.skill);
            o.writeVarInt(h.level);
            o.writeBoolean(h.choice);
        });
        b.writeUtf(m.post.city);
        b.writeBoolean(m.post.beaten);
        b.writeVarInt(m.post.limit);
        b.writeVarInt(m.post.needs);
        b.writeUUID(m.captain);
        b.writeOptional(m.yard, (o, y) -> {
            o.writeBlockPos(y.middle);
            o.writeBlockPos(y.door);
        });
    }

    private static PartyPayload read(FriendlyByteBuf b) {
        boolean open = b.readBoolean();
        String town = b.readUtf(), apart = b.readUtf();
        CompoundTag t = b.readNbt();
        if (t == null) t = new CompoundTag();
        Roster party = new Roster(SquadNbt.readAll(t, "Party")), garrison = new Roster(SquadNbt.readAll(t, "Garrison"));
        Captives held = captives(t, "Held"), jail = captives(t, "Jail");
        String buyer = b.readUtf();
        String state = b.readUtf();
        int[] n = new int[21];
        for (int i = 0; i < n.length; i++) n[i] = b.readInt();
        Numbers numbers = new Numbers(n[0], n[1], b.readVarLong(), n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10], b.readBoolean(), n[11], n[12], n[13], n[14], n[15], n[16], n[17], n[18], n[19], n[20]);
        return new PartyPayload(open, town, apart, party, garrison, state, numbers, b.readBoolean(), b.readBoolean(),
                b.readList(i -> new Up(i.readUUID(), i.readUtf(), i.readUtf(), i.readVarInt(), i.readList(FriendlyByteBuf::readUtf))),
                b.readList(BODY), b.readList(PartyPayload::hero), b.readList(PartyPayload::hero), held, jail, buyer, new Post(b.readUtf(), b.readBoolean(), b.readVarInt(), b.readVarInt()), b.readUUID(), b.readOptional(i -> new Yard(i.readBlockPos(), i.readBlockPos())));
    }

    private static CompoundTag captives(Captives c) {
        CompoundTag t = new CompoundTag();
        SquadNbt.writeCaptives(t, c);
        return t;
    }

    private static Captives captives(CompoundTag t, String key) {
        return SquadNbt.readCaptives(t.getCompound(key));
    }

    private static Hero hero(FriendlyByteBuf b) {
        return new Hero(b.readUUID(), b.readUtf(), BODY.decode(b), b.readByte(), b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

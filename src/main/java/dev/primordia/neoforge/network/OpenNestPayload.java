package dev.primordia.neoforge.network;

import dev.primordia.core.nest.NestNeeds;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: open the Nest screen for the Nest at {@code pos}, with what it holds. {@code seaBlocked} is why a
 * new generation can't start here (a lang key, see {@link dev.primordia.core.tidepool.NewGeneration#blocked}), or ""
 * if it can. {@code stored} is how many creatures the player has in storage. {@code level}, {@code radius} and
 * {@code home} describe the Nest (Nest levels); {@code upgradeRefusal} is why it can't go up a level now (a
 * {@code primordia.ui.} key) or "", and {@code upgradeDna} and {@code upgradeItems} ("count item-id") are the next
 * level's cost, with what the player holds of each ("count item-id held"). {@code evolutionLevel} and {@code dna} are the
 * player's; {@code living} is who lives here, for the picture (empty unless the player owns the Nest). {@code camp}: a founded
 * Totem stands on it, so the screen wears the Totem's style and has a Tribe tab. {@code morning}: what the last dawn brought,
 * "count item-id" with "food" for food points. {@code how}: its needs, goals and last raid.
 */
public record OpenNestPayload(BlockPos pos, String owner, int food, int foodCapacity, int stored, int residents,
                              int residentCapacity, int pack, int packLimit, String seaBlocked, int level, int radius,
                              boolean home, boolean mine, String upgradeRefusal, int upgradeDna, List<String> upgradeItems,
                              int evolutionLevel, int dna, List<OpenCreaturesPayload.Row> living, boolean camp, List<String> morning,
                              Home how)
        implements CustomPacketPayload {
    public static final Type<OpenNestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_nest"));

    /**
     * How the Nest is doing: the needs, whether it is Thriving, the goals before its next level ("key have need", see
     * {@code NestGrowth}) and how the night's raid ended ({@code NestYard.raidMorning}), and its Scout's lead ({@code NestScouting.Sight.line}), "" for none.
     */
    public record Home(NestNeeds.Look look, boolean thriving, List<String> goals, String raid, String lead) {
        static final StreamCodec<ByteBuf, Home> CODEC = new StreamCodec<>() {
            @Override
            public Home decode(ByteBuf b) {
                int[] n = new int[6];
                for (int i = 0; i < n.length; i++) n[i] = ByteBufCodecs.VAR_INT.decode(b);
                return new Home(new NestNeeds.Look(n[0], n[1], n[2], n[3], n[4], n[5]), ByteBufCodecs.BOOL.decode(b), LINES.decode(b),
                        ByteBufCodecs.STRING_UTF8.decode(b), ByteBufCodecs.STRING_UTF8.decode(b));
            }

            @Override
            public void encode(ByteBuf b, Home m) {
                NestNeeds.Look l = m.look;
                for (int i : new int[]{l.residents(), l.working(), l.food(), l.beds(), l.guards(), l.raiders()}) ByteBufCodecs.VAR_INT.encode(b, i);
                ByteBufCodecs.BOOL.encode(b, m.thriving);
                LINES.encode(b, m.goals);
                ByteBufCodecs.STRING_UTF8.encode(b, m.raid);
                ByteBufCodecs.STRING_UTF8.encode(b, m.lead);
            }
        };
    }

    private static final StreamCodec<ByteBuf, List<String>> LINES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
    private static final StreamCodec<ByteBuf, List<OpenCreaturesPayload.Row>> ROWS = OpenCreaturesPayload.Row.CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<ByteBuf, OpenNestPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OpenNestPayload decode(ByteBuf b) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(b);
            String owner = ByteBufCodecs.STRING_UTF8.decode(b);
            int[] n = new int[7];
            for (int i = 0; i < n.length; i++) n[i] = ByteBufCodecs.VAR_INT.decode(b);
            String sea = ByteBufCodecs.STRING_UTF8.decode(b);
            int level = ByteBufCodecs.VAR_INT.decode(b), radius = ByteBufCodecs.VAR_INT.decode(b);
            boolean home = ByteBufCodecs.BOOL.decode(b), mine = ByteBufCodecs.BOOL.decode(b);
            String refusal = ByteBufCodecs.STRING_UTF8.decode(b);
            int dna = ByteBufCodecs.VAR_INT.decode(b);
            List<String> items = LINES.decode(b);
            int evo = ByteBufCodecs.VAR_INT.decode(b), held = ByteBufCodecs.VAR_INT.decode(b);
            return new OpenNestPayload(pos, owner, n[0], n[1], n[2], n[3], n[4], n[5], n[6], sea, level, radius, home, mine,
                    refusal, dna, items, evo, held, ROWS.decode(b), ByteBufCodecs.BOOL.decode(b), LINES.decode(b),
                    Home.CODEC.decode(b));
        }

        @Override
        public void encode(ByteBuf b, OpenNestPayload m) {
            BlockPos.STREAM_CODEC.encode(b, m.pos);
            ByteBufCodecs.STRING_UTF8.encode(b, m.owner);
            for (int i : new int[]{m.food, m.foodCapacity, m.stored, m.residents, m.residentCapacity, m.pack, m.packLimit})
                ByteBufCodecs.VAR_INT.encode(b, i);
            ByteBufCodecs.STRING_UTF8.encode(b, m.seaBlocked);
            ByteBufCodecs.VAR_INT.encode(b, m.level);
            ByteBufCodecs.VAR_INT.encode(b, m.radius);
            ByteBufCodecs.BOOL.encode(b, m.home);
            ByteBufCodecs.BOOL.encode(b, m.mine);
            ByteBufCodecs.STRING_UTF8.encode(b, m.upgradeRefusal);
            ByteBufCodecs.VAR_INT.encode(b, m.upgradeDna);
            LINES.encode(b, m.upgradeItems);
            ByteBufCodecs.VAR_INT.encode(b, m.evolutionLevel);
            ByteBufCodecs.VAR_INT.encode(b, m.dna);
            ROWS.encode(b, m.living);
            ByteBufCodecs.BOOL.encode(b, m.camp);
            LINES.encode(b, m.morning);
            Home.CODEC.encode(b, m.how);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

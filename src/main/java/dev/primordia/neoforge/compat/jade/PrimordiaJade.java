package dev.primordia.neoforge.compat.jade;

import dev.primordia.core.civ.Town;
import dev.primordia.core.people.Villagers;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.vanilla.PillagerPeople;
import dev.primordia.neoforge.vanilla.VillagerPeople;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.raid.Raider;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * Optional Jade support: looking at a Nest, a Totem or a Town Hall shows whose it is and how it stands, in Jade's
 * tooltip, and looking at one of Minecraft's villagers or pillagers shows your standing with them. Jade finds this class by its {@link WailaPlugin} annotation; nothing else in Primordia refers to this
 * package, so without Jade it is never loaded (as {@code compat.controlify} is for Controlify).
 * <p>
 * The server works out the lines' facts and sends them as a small tag; the client only lays them out. Each block can
 * be turned off in Jade's plugin settings.
 */
@WailaPlugin
public final class PrimordiaJade implements IWailaPlugin {
    static final ResourceLocation NEST = id("nest"), TOTEM = id("totem"), TOWN_HALL = id("town_hall"), VILLAGER = id("villager"), PILLAGER = id("pillager");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
    }

    @Override
    public void register(IWailaCommonRegistration r) {
        r.registerBlockDataProvider(Nest.INSTANCE, NestBlockEntity.class);
        r.registerBlockDataProvider(Totem.INSTANCE, TotemBlockEntity.class);
        r.registerBlockDataProvider(Hall.INSTANCE, TownHallBlockEntity.class);
        r.registerEntityDataProvider(Standing.INSTANCE, Villager.class);
        r.registerEntityDataProvider(PillagerStanding.INSTANCE, Raider.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration r) {
        r.registerBlockComponent(Nest.INSTANCE, NestBlock.class);
        r.registerBlockComponent(Totem.INSTANCE, TotemBlock.class);
        r.registerBlockComponent(Hall.INSTANCE, TownHallBlock.class);
        r.registerEntityComponent(Standing.INSTANCE, Villager.class);
        r.registerEntityComponent(PillagerStanding.INSTANCE, Raider.class);
    }

    static Component line(String key, Object... args) {
        return Component.translatable("primordia.jade." + key, args).withStyle(ChatFormatting.GRAY);
    }

    static String nameOf(MinecraftServer server, UUID player) {
        var online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        return Optional.ofNullable(server.getProfileCache()).flatMap(c -> c.get(player)).map(p -> p.getName()).orElse("");
    }

    // ---- the Nest ---------------------------------------------------------------------------------------------

    enum Nest implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag t, BlockAccessor a) {
            if (!(a.getBlockEntity() instanceof NestBlockEntity n)) return;
            t.putString("Owner", n.owner() == null ? "" : n.ownerName());
            t.putInt("Level", n.nestLevel());
            t.putBoolean("Camp", n.isCamp());
            t.putInt("Residents", n.residentCount());
            t.putInt("Room", n.residentCapacity());
            t.putInt("Food", n.food());
        }

        @Override
        public void appendTooltip(ITooltip tip, BlockAccessor a, IPluginConfig config) {
            CompoundTag t = a.getServerData();
            if (!t.contains("Level")) return;
            if (t.getString("Owner").isEmpty()) tip.add(line("unclaimed"));
            else tip.add(line("owner", t.getString("Owner")));
            tip.add(line(t.getBoolean("Camp") ? "nest.camp_level" : "nest.level", t.getInt("Level")));
            tip.add(line("nest.residents", t.getInt("Residents"), t.getInt("Room")));
            tip.add(line("nest.food", t.getInt("Food")));
        }

        @Override
        public ResourceLocation getUid() {
            return NEST;
        }
    }

    // ---- the Totem --------------------------------------------------------------------------------------------

    enum Totem implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag t, BlockAccessor a) {
            if (!(a.getBlockEntity() instanceof TotemBlockEntity totem) || a.getLevel().getServer() == null) return;
            MinecraftServer server = a.getLevel().getServer();
            Optional<Tribe> tribe = totem.tribe().flatMap(id -> TribeSavedData.get(server).get(id));
            t.putBoolean("Founded", tribe.isPresent());
            tribe.ifPresent(tr -> {
                t.putString("Name", tr.name());
                t.putString("Chief", nameOf(server, tr.chief()));
                t.putInt("Members", tr.population());
            });
        }

        @Override
        public void appendTooltip(ITooltip tip, BlockAccessor a, IPluginConfig config) {
            CompoundTag t = a.getServerData();
            if (!t.contains("Founded")) return;
            if (!t.getBoolean("Founded")) {
                tip.add(line("totem.no_tribe"));
                return;
            }
            tip.add(Component.literal(t.getString("Name")).withStyle(ChatFormatting.GOLD));
            if (!t.getString("Chief").isEmpty()) tip.add(line("totem.chief", t.getString("Chief")));
            tip.add(line("totem.members", t.getInt("Members")));
        }

        @Override
        public ResourceLocation getUid() {
            return TOTEM;
        }
    }

    // ---- the Town Hall ----------------------------------------------------------------------------------------

    enum Hall implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag t, BlockAccessor a) {
            if (!(a.getBlockEntity() instanceof TownHallBlockEntity hall) || a.getLevel().getServer() == null) return;
            MinecraftServer server = a.getLevel().getServer();
            Optional<Town> town = hall.town().flatMap(id -> TownSavedData.get(server).get(id));
            t.putBoolean("Founded", town.isPresent());
            town.ifPresent(tw -> {
                t.putString("Name", tw.name());
                t.putString("Leader", nameOf(server, tw.leader()));
                t.putInt("Level", tw.level());
                t.putInt("Citizens", TownChests.citizens(server, tw.id()));
            });
        }

        @Override
        public void appendTooltip(ITooltip tip, BlockAccessor a, IPluginConfig config) {
            CompoundTag t = a.getServerData();
            if (!t.contains("Founded")) return;
            if (!t.getBoolean("Founded")) {
                tip.add(line("town_hall.no_town"));
                return;
            }
            tip.add(Component.literal(t.getString("Name")).withStyle(ChatFormatting.GOLD));
            if (!t.getString("Leader").isEmpty()) tip.add(line("town_hall.leader", t.getString("Leader")));
            tip.add(line("town_hall.level", t.getInt("Level")));
            tip.add(line("town_hall.citizens", t.getInt("Citizens")));
        }

        @Override
        public ResourceLocation getUid() {
            return TOWN_HALL;
        }
    }

    // ---- a villager -------------------------------------------------------------------------------------------

    enum Standing implements IEntityComponentProvider, IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag t, EntityAccessor a) {
            if (a.getEntity() instanceof Villager v && VillagerPeople.reads(a.getPlayer())) t.putInt("Band", Villagers.band(v.getPlayerReputation(a.getPlayer())).ordinal());
        }

        @Override
        public void appendTooltip(ITooltip tip, EntityAccessor a, IPluginConfig config) {
            CompoundTag t = a.getServerData();
            if (t.contains("Band")) tip.add(line("villager.standing", VillagerPeople.name(Band.values()[t.getInt("Band")])));
        }

        @Override
        public ResourceLocation getUid() {
            return VILLAGER;
        }
    }

    // ---- a pillager -------------------------------------------------------------------------------------------

    /** Of a patrol or an outpost, with the witches and beasts in their company. Raiders have no standing to show. */
    enum PillagerStanding implements IEntityComponentProvider, IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag t, EntityAccessor a) {
            if (a.getPlayer() instanceof ServerPlayer p && PillagerPeople.isOne(a.getEntity()) && PillagerPeople.reads(p)) t.putInt("Band", PillagerPeople.band(p).ordinal());
        }

        @Override
        public void appendTooltip(ITooltip tip, EntityAccessor a, IPluginConfig config) {
            CompoundTag t = a.getServerData();
            if (t.contains("Band")) tip.add(line("pillager.standing", VillagerPeople.name(Band.values()[t.getInt("Band")])));
        }

        @Override
        public ResourceLocation getUid() {
            return PILLAGER;
        }
    }
}

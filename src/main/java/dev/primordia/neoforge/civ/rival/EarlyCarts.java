package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.tribe.Contracts;
import dev.primordia.core.tribe.CreatureDeeds;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.EarlyDeeds;
import dev.primordia.neoforge.tribe.EarlyHunters;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A player at the Creature stage and a civilization's trade carts (docs/early-peoples.md): robbing one feeds the pack,
 * driving hunters off one earns scraps, and the civilization remembers both when that player's town first meets its cities.
 */
final class EarlyCarts {
    private EarlyCarts() {}

    /** How far its guards throw, and how much a spear does. They throw every other second. */
    private static final double REACH = 20;
    private static final float SPEAR = 2;

    /** Its guards fight whoever robs it from where they sit. One they beat is left lying where it fell, and never followed. */
    static void defend(ServerLevel level, List<CreatureEntity> crew, Set<UUID> robbers) {
        if (level.getGameTime() / 20 % 2 != 0) return;
        for (UUID id : List.copyOf(robbers)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || !p.isAlive()) { robbers.remove(id); continue; }
            for (CreatureEntity g : crew) {
                if (!g.isAlive() || g.isDowned() || g.distanceTo(p) > REACH) continue;
                if (p.getHealth() <= 3 * SPEAR) {
                    knockOut(p);
                    robbers.remove(id);
                    break;
                }
                ThrownSpear.launch(g, p, SPEAR);
            }
        }
    }

    private static void knockOut(ServerPlayer p) {
        p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 4));
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 4));
        Notify.bar(p, Notify.Tone.DANGER, "civ.carts.knocked_out");
    }

    /** A cart was beaten. Its load falls once a day a civilization; every robber at the Creature stage is remembered. */
    static void robbed(MinecraftServer server, ServerLevel level, Set<UUID> robbers, RivalCity from, RivalCity to, Vec3 at) {
        List<ServerPlayer> creatures = robbers.stream().map(server.getPlayerList()::getPlayer).filter(p -> p != null && EarlyDeeds.creature(p)).toList();
        if (creatures.isEmpty()) return;
        Optional<Civilization> civ = Civilizations.of(server, from.id());
        UUID people = civ.map(Civilization::id).orElse(from.id());
        String name = Civilizations.label(server, from);
        EarlyHunters.drop(people);
        boolean pays = EarlyDeeds.cartPays(server, people);
        if (pays) {
            EarlyDeeds.food(level, at, CreatureDeeds.FOOD);
            Containers.dropItemStack(level, at.x, at.y + 0.5, at.z, EarlyDeeds.crate(goods(to)));
        }
        for (ServerPlayer p : creatures) {
            boolean first = !EarlyDeeds.carts(server, p.getUUID(), people).sampled();
            EarlyDeeds.changeCarts(p, people, CreatureDeeds.Carts::robbed);
            if (first) EarlyDeeds.sample(p, from.species());
            Notify.event(p, "rival", pays ? "civ.carts.robbed" : "civ.carts.robbed_empty", name);
        }
    }

    private static Item goods(RivalCity to) {
        return to.wants().stream().map(ResourceLocation::tryParse).filter(id -> id != null && BuiltInRegistries.ITEM.containsKey(id)).map(BuiltInRegistries.ITEM::get)
                .findFirst().orElse(Items.OAK_LOG);
    }

    /** A cart is out with a player near: on some days hunters come for it. */
    static void hunted(MinecraftServer server, ServerLevel level, List<CreatureEntity> crew, Set<UUID> robbers, RivalCity from, Vec3 at) {
        UUID people = Civilizations.of(server, from.id()).map(Civilization::id).orElse(from.id());
        if (!robbers.isEmpty() || !EarlyHunters.due(server, people)) return;
        for (ServerPlayer p : level.players())
            if (p.position().distanceTo(at) <= 48 && EarlyDeeds.creature(p)) {
                come(server, level, crew, from, at, p);
                return;
            }
    }

    static boolean come(MinecraftServer server, ServerLevel level, List<CreatureEntity> crew, RivalCity from, Vec3 at, ServerPlayer p) {
        UUID people = Civilizations.of(server, from.id()).map(Civilization::id).orElse(from.id());
        String name = Civilizations.label(server, from);
        boolean out = EarlyHunters.start(level, people, at, p, () -> crew, (by, fell) -> {
            EarlyDeeds.food(by.serverLevel(), fell, CreatureDeeds.SCRAPS);
            EarlyDeeds.changeCarts(by, people, CreatureDeeds.Carts::defended);
            Notify.event(by, "rival", "civ.carts.defended", name);
        });
        if (out) Notify.bar(p, Notify.Tone.DANGER, "civ.carts.hunters", name);
        return out;
    }

    /**
     * A town meets the first city of a civilization: what each of the town's players did as a creature counts, and what its tribe did under contract,
     * once, as its cities think as one. All of it together is worth no more than either could be.
     */
    static void remembered(MinecraftServer server, RivalCity city, Town town) {
        Civilization civ = Civilizations.of(server, city.id()).orElse(null);
        UUID people = civ == null ? city.id() : civ.id();
        long online = TownSavedData.get(server).onlineDays(town.id());
        if (civ != null && civ.cities().stream().anyMatch(o -> !o.equals(city.id()) && RivalCityData.get(server).standing(o, town.id(), online).met())) return;
        int carts = CreatureDeeds.together(RivalCities.members(server, town).stream().map(m -> EarlyDeeds.carts(server, m, people)).toList());
        int hired = TribeContracts.standing(server, town.id(), people);
        int n = Contracts.start(carts + hired);
        if (n == 0) return;
        String why = Math.abs(hired) > Math.abs(carts) ? n > 0 ? "your tribe worked for it" : "your tribe worked for its enemy"
                : n > 0 ? "you kept hunters off its carts" : "you robbed its carts";
        RivalCities.addRelation(server, city.id(), town.id(), n, why);
    }
}

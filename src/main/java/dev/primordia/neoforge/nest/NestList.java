package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenNestsPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** The Nests tab on the server: every Nest a player owns, read from the {@link NestLedger}, and choosing the home among them. */
public final class NestList {
    private NestList() {}

    /** Sends the Nests tab, opened at {@code nest}. False if the client can't show it. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        int evo = Evolution.get(p).level();
        return Net.send(p, new OpenNestsPayload(nest.getBlockPos(), CreatureMoves.shell(p, nest), NestLevels.maxNests(evo), evo, cards(p)));
    }

    /** {@code p}'s Nests as cards, home first and then nearest first. */
    public static List<OpenNestsPayload.Card> cards(ServerPlayer p) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        List<OpenNestsPayload.Card> out = new ArrayList<>();
        NestLedger.owned(p).forEach((at, e) -> out.add(new OpenNestsPayload.Card(at, !home.isEmpty() && home.get(0).equals(at), e.biome(),
                Math.max(1, e.level()), e.residentCapacity(), e.food(), NestLedger.yard(p.server, at).store().items(), NestDawnPay.goesHome(p.server, at, e), e.living().stream().map(Resident::body).toList())));
        return out;
    }

    /**
     * "Make Home" on the Nests tab open at the Nest at {@code pos}: the Nest at {@code target}, however far, becomes
     * {@code p}'s home. The ledger knows it stands and whose it is, so its chunk isn't loaded.
     */
    public static boolean chooseHome(ServerPlayer p, BlockPos pos, GlobalPos target) {
        if (p.distanceToSqr(pos.getCenter()) > CreatureMoves.USE_RANGE * CreatureMoves.USE_RANGE) return false;
        if (!(p.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(p)) return false;
        List<GlobalPos> home = p.getData(Primordia.HOME);
        boolean ok = NestLedger.owned(p).containsKey(target) && (home.isEmpty() || !home.get(0).equals(target));
        if (ok) {
            p.setData(Primordia.HOME, List.of(target));
            Notify.event(p, "creature", "nest.upgrades.new_home");
        }
        open(p, nest);
        return ok;
    }
}

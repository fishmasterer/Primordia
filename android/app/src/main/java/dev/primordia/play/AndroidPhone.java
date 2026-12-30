package dev.primordia.play;

import android.util.Log;
import dev.primordia.link.Phone;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;

/** What the Go half has to ask Android for. */
final class AndroidPhone implements Phone {
    @Override public String interfaces() {
        JSONArray all = new JSONArray();
        try {
            for (NetworkInterface i : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                try {
                    JSONArray addresses = new JSONArray();
                    for (InterfaceAddress a : i.getInterfaceAddresses()) {
                        String ip = a.getAddress().getHostAddress();
                        int zone = ip.indexOf('%');
                        addresses.put((zone < 0 ? ip : ip.substring(0, zone)) + "/" + a.getNetworkPrefixLength());
                    }
                    all.put(new JSONObject().put("name", i.getName()).put("index", i.getIndex()).put("mtu", i.getMTU())
                            .put("up", i.isUp()).put("loopback", i.isLoopback()).put("addrs", addresses));
                } catch (Exception gone) {
                    Log.w("Primordia", "skipped " + i.getName(), gone); // it went away while being asked
                }
            }
        } catch (Exception e) {
            Log.w("Primordia", "no network interfaces", e);
        }
        return all.toString();
    }

    @Override public void log(String line) {
        if (BuildInfo.DEBUG) Log.d("PrimordiaLink", line);
    }
}

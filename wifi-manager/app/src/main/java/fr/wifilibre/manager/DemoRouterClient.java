package fr.wifilibre.manager;

import java.util.ArrayList;
import java.util.List;

/** Faux routeur pour tester l'interface sans matériel. */
public class DemoRouterClient implements RouterClient {

    private final List<Device> devices = new ArrayList<>();

    public DemoRouterClient() {
        devices.add(new Device("A4:C3:F0:12:34:01", "192.168.1.10", "iPhone-de-Paul", true, false));
        devices.add(new Device("3C:52:82:AB:CD:02", "192.168.1.11", "", true, false));
        devices.add(new Device("F8:1A:67:99:00:03", "192.168.1.12", "Samsung-TV", true, false));
        devices.add(new Device("00:1B:44:11:3A:04", "192.168.1.13", "ordi-bureau", false, false));
        devices.add(new Device("B0:BE:76:55:66:05", "192.168.1.14", "tablette", false, true));
    }

    @Override
    public synchronized List<Device> listDevices() {
        return new ArrayList<>(devices);
    }

    @Override
    public synchronized void setBlocked(String mac, boolean blocked) {
        for (int i = 0; i < devices.size(); i++) {
            if (devices.get(i).mac.equals(mac)) {
                devices.set(i, devices.get(i).withBlocked(blocked));
                return;
            }
        }
    }

    @Override
    public String name() {
        return "démo";
    }
}

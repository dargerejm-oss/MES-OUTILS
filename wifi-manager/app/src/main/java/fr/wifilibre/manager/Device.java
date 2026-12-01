package fr.wifilibre.manager;

/** Un appareil vu par le routeur. */
public class Device {
    public final String mac;
    public final String ip;
    /** Nom donné par l'appareil lui-même (peut être vide). */
    public final String hostname;
    public final boolean online;
    public final boolean blocked;

    public Device(String mac, String ip, String hostname, boolean online, boolean blocked) {
        this.mac = mac;
        this.ip = ip;
        this.hostname = hostname;
        this.online = online;
        this.blocked = blocked;
    }

    public Device withBlocked(boolean newBlocked) {
        return new Device(mac, ip, hostname, online, newBlocked);
    }
}

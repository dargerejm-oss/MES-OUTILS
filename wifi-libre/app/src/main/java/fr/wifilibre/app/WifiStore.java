package fr.wifilibre.app;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Favoris, historique de connexion et positions des réseaux vus.
 * Logique pure (sans API Android) : testable sur la JVM.
 */
public class WifiStore {

    /** Stockage clé/valeur : SharedPreferences sur Android, Map dans les tests. */
    public interface Storage {
        /** Renvoie la valeur, ou null si absente. */
        String read(String key);

        void write(String key, String value);
    }

    /** Une tentative de connexion. */
    public static class Entry {
        public final String ssid;
        public final long timestamp; // millisecondes depuis l'epoch
        public final boolean success;

        public Entry(String ssid, long timestamp, boolean success) {
            this.ssid = ssid;
            this.timestamp = timestamp;
            this.success = success;
        }
    }

    /** Un réseau vu à une position donnée. */
    public static class Sighting {
        public final String ssid;
        public final double lat;
        public final double lon;
        public final long timestamp;
        public final boolean secured;

        public Sighting(String ssid, double lat, double lon, long timestamp, boolean secured) {
            this.ssid = ssid;
            this.lat = lat;
            this.lon = lon;
            this.timestamp = timestamp;
            this.secured = secured;
        }
    }

    static final int MAX_HISTORY = 50;
    static final int MAX_SIGHTINGS = 500;

    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_SIGHTINGS = "sightings";

    private final Storage storage;
    private final Set<String> favorites = new LinkedHashSet<>();
    private final List<Entry> history = new ArrayList<>();
    private final List<Sighting> sightings = new ArrayList<>();

    public WifiStore(Storage storage) {
        this.storage = storage;
        load();
    }

    public boolean isFavorite(String ssid) {
        return favorites.contains(ssid);
    }

    /** Ajoute ou retire le favori. Renvoie true si le réseau est maintenant en favori. */
    public boolean toggleFavorite(String ssid) {
        boolean nowFavorite;
        if (favorites.remove(ssid)) {
            nowFavorite = false;
        } else {
            favorites.add(ssid);
            nowFavorite = true;
        }
        saveFavorites();
        return nowFavorite;
    }

    public List<String> getFavorites() {
        return new ArrayList<>(favorites);
    }

    /** Ajoute une tentative en tête d'historique (la plus récente d'abord). */
    public void addHistory(String ssid, long timestamp, boolean success) {
        history.add(0, new Entry(ssid, timestamp, success));
        while (history.size() > MAX_HISTORY) {
            history.remove(history.size() - 1);
        }
        saveHistory();
    }

    public List<Entry> getHistory() {
        return new ArrayList<>(history);
    }

    /** Ajoute des positions de réseaux vus (la plus ancienne est supprimée au-delà du maximum). */
    public void addSightings(List<Sighting> newOnes) {
        if (newOnes.isEmpty()) {
            return;
        }
        sightings.addAll(newOnes);
        while (sightings.size() > MAX_SIGHTINGS) {
            sightings.remove(0);
        }
        saveSightings();
    }

    public List<Sighting> getSightings() {
        return new ArrayList<>(sightings);
    }

    /** Pour chaque réseau, sa position la plus récente. */
    public Map<String, Sighting> latestPerSsid() {
        Map<String, Sighting> latest = new LinkedHashMap<>();
        for (Sighting s : sightings) {
            Sighting current = latest.get(s.ssid);
            if (current == null || s.timestamp >= current.timestamp) {
                latest.put(s.ssid, s);
            }
        }
        return latest;
    }

    private void saveFavorites() {
        StringBuilder sb = new StringBuilder();
        for (String ssid : favorites) {
            sb.append(encode(ssid)).append('\n');
        }
        storage.write(KEY_FAVORITES, sb.toString());
    }

    private void saveHistory() {
        StringBuilder sb = new StringBuilder();
        for (Entry e : history) {
            // Format : timestamp|succès(1/0)|ssid encodé. Le ssid encodé ne contient jamais '|' ni '\n'.
            sb.append(e.timestamp).append('|')
              .append(e.success ? '1' : '0').append('|')
              .append(encode(e.ssid)).append('\n');
        }
        storage.write(KEY_HISTORY, sb.toString());
    }

    private void saveSightings() {
        StringBuilder sb = new StringBuilder();
        for (Sighting s : sightings) {
            // Format : timestamp|lat|lon|protégé(1/0)|ssid encodé
            sb.append(s.timestamp).append('|')
              .append(s.lat).append('|')
              .append(s.lon).append('|')
              .append(s.secured ? '1' : '0').append('|')
              .append(encode(s.ssid)).append('\n');
        }
        storage.write(KEY_SIGHTINGS, sb.toString());
    }

    private void load() {
        String fav = storage.read(KEY_FAVORITES);
        if (fav != null) {
            for (String line : fav.split("\n")) {
                if (!line.isEmpty()) {
                    favorites.add(decode(line));
                }
            }
        }

        String hist = storage.read(KEY_HISTORY);
        if (hist != null) {
            for (String line : hist.split("\n")) {
                String[] parts = line.split("\\|", -1);
                if (parts.length != 3) {
                    continue; // ligne corrompue : ignorée
                }
                try {
                    long ts = Long.parseLong(parts[0]);
                    history.add(new Entry(decode(parts[2]), ts, "1".equals(parts[1])));
                } catch (NumberFormatException ignored) {
                    // ligne corrompue : ignorée
                }
            }
            while (history.size() > MAX_HISTORY) {
                history.remove(history.size() - 1);
            }
        }

        String sig = storage.read(KEY_SIGHTINGS);
        if (sig != null) {
            for (String line : sig.split("\n")) {
                String[] parts = line.split("\\|", -1);
                if (parts.length != 5) {
                    continue; // ligne corrompue : ignorée
                }
                try {
                    sightings.add(new Sighting(
                            decode(parts[4]),
                            Double.parseDouble(parts[1]),
                            Double.parseDouble(parts[2]),
                            Long.parseLong(parts[0]),
                            "1".equals(parts[3])));
                } catch (NumberFormatException ignored) {
                    // ligne corrompue : ignorée
                }
            }
            while (sightings.size() > MAX_SIGHTINGS) {
                sightings.remove(0);
            }
        }
    }

    static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}

package fr.wifilibre.app;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Favoris et historique de connexion.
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

    static final int MAX_HISTORY = 50;

    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_HISTORY = "history";

    private final Storage storage;
    private final Set<String> favorites = new LinkedHashSet<>();
    private final List<Entry> history = new ArrayList<>();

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
        trimHistory();
        saveHistory();
    }

    public List<Entry> getHistory() {
        return new ArrayList<>(history);
    }

    private void trimHistory() {
        while (history.size() > MAX_HISTORY) {
            history.remove(history.size() - 1);
        }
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
            trimHistory();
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

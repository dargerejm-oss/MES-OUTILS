package fr.wifilibre.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WifiStoreTest {

    /** Stockage en mémoire, pour simuler les SharedPreferences. */
    static class MemStorage implements WifiStore.Storage {
        final Map<String, String> data = new HashMap<>();

        @Override
        public String read(String key) {
            return data.get(key);
        }

        @Override
        public void write(String key, String value) {
            data.put(key, value);
        }
    }

    @Test
    public void toggleFavoriteAddsAndRemoves() {
        WifiStore store = new WifiStore(new MemStorage());

        assertTrue(store.toggleFavorite("Cafe"));
        assertTrue(store.isFavorite("Cafe"));

        assertFalse(store.toggleFavorite("Cafe"));
        assertFalse(store.isFavorite("Cafe"));
    }

    @Test
    public void favoritesSurviveReload() {
        MemStorage storage = new MemStorage();
        new WifiStore(storage).toggleFavorite("Bibliotheque");

        WifiStore reloaded = new WifiStore(storage);
        assertTrue(reloaded.isFavorite("Bibliotheque"));
        assertEquals(1, reloaded.getFavorites().size());
    }

    @Test
    public void historyIsNewestFirstWithSuccessFlag() {
        WifiStore store = new WifiStore(new MemStorage());
        store.addHistory("A", 1000L, true);
        store.addHistory("B", 2000L, false);

        List<WifiStore.Entry> history = store.getHistory();
        assertEquals(2, history.size());
        assertEquals("B", history.get(0).ssid);
        assertFalse(history.get(0).success);
        assertEquals("A", history.get(1).ssid);
        assertTrue(history.get(1).success);
    }

    @Test
    public void historySurvivesReload() {
        MemStorage storage = new MemStorage();
        new WifiStore(storage).addHistory("Gare", 42L, true);

        List<WifiStore.Entry> history = new WifiStore(storage).getHistory();
        assertEquals(1, history.size());
        assertEquals("Gare", history.get(0).ssid);
        assertEquals(42L, history.get(0).timestamp);
        assertTrue(history.get(0).success);
    }

    @Test
    public void historyIsCappedAtMaxEntries() {
        WifiStore store = new WifiStore(new MemStorage());
        for (int i = 0; i < WifiStore.MAX_HISTORY + 10; i++) {
            store.addHistory("net" + i, i, true);
        }

        List<WifiStore.Entry> history = store.getHistory();
        assertEquals(WifiStore.MAX_HISTORY, history.size());
        // Le plus récent est en tête, les plus anciens sont tombés.
        assertEquals("net" + (WifiStore.MAX_HISTORY + 9), history.get(0).ssid);
    }

    @Test
    public void specialCharactersRoundTrip() {
        MemStorage storage = new MemStorage();
        String weird = "Café | bar\nligne 2 ✓";
        WifiStore store = new WifiStore(storage);
        store.toggleFavorite(weird);
        store.addHistory(weird, 7L, false);

        WifiStore reloaded = new WifiStore(storage);
        assertTrue(reloaded.isFavorite(weird));
        assertEquals(weird, reloaded.getHistory().get(0).ssid);
        assertFalse(reloaded.getHistory().get(0).success);
    }

    @Test
    public void corruptHistoryLinesAreIgnored() {
        MemStorage storage = new MemStorage();
        storage.write("history", "pas-un-nombre|1|abc\n12|1|ok\nligne-incomplete\n");

        List<WifiStore.Entry> history = new WifiStore(storage).getHistory();
        assertEquals(1, history.size());
        assertEquals("ok", history.get(0).ssid);
    }
}

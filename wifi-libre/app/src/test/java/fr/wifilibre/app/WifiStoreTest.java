package fr.wifilibre.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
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

    @Test
    public void sightingsKeepLatestPositionPerSsid() {
        WifiStore store = new WifiStore(new MemStorage());
        store.addSightings(Arrays.asList(
                new WifiStore.Sighting("Gare", 48.1, 2.1, 100L, false),
                new WifiStore.Sighting("Gare", 48.2, 2.2, 300L, false),
                new WifiStore.Sighting("Cafe", 48.3, 2.3, 200L, true)));

        Map<String, WifiStore.Sighting> latest = store.latestPerSsid();
        assertEquals(2, latest.size());
        assertEquals(48.2, latest.get("Gare").lat, 1e-9);
        assertTrue(latest.get("Cafe").secured);
    }

    @Test
    public void sightingsSurviveReloadWithCoordinates() {
        MemStorage storage = new MemStorage();
        new WifiStore(storage).addSightings(Collections.singletonList(
                new WifiStore.Sighting("Mairie | annexe", 48.8566, 2.3522, 42L, true)));

        List<WifiStore.Sighting> sightings = new WifiStore(storage).getSightings();
        assertEquals(1, sightings.size());
        assertEquals("Mairie | annexe", sightings.get(0).ssid);
        assertEquals(48.8566, sightings.get(0).lat, 1e-9);
        assertEquals(2.3522, sightings.get(0).lon, 1e-9);
        assertTrue(sightings.get(0).secured);
    }

    @Test
    public void sightingsAreCapped() {
        WifiStore store = new WifiStore(new MemStorage());
        for (int i = 0; i < WifiStore.MAX_SIGHTINGS + 5; i++) {
            store.addSightings(Collections.singletonList(
                    new WifiStore.Sighting("n" + i, 0, 0, i, false)));
        }
        assertEquals(WifiStore.MAX_SIGHTINGS, store.getSightings().size());
    }
}

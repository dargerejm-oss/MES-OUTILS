package fr.wifilibre.app;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Carte OpenStreetMap des réseaux Wi-Fi vus, avec leur dernière position connue. */
public class MapActivity extends AppCompatActivity {

    private MapView map;
    private TextView txtInfo;
    private WifiStore store;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // OpenStreetMap demande un identifiant d'application dans l'en-tête des requêtes de tuiles.
        Configuration.getInstance().load(getApplicationContext(),
                getSharedPreferences("osmdroid", MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(getPackageName());
        File base = new File(getCacheDir(), "osmdroid");
        Configuration.getInstance().setOsmdroidBasePath(base);
        Configuration.getInstance().setOsmdroidTileCache(new File(base, "tiles"));

        setContentView(R.layout.activity_map);
        txtInfo = findViewById(R.id.txtMapInfo);
        map = findViewById(R.id.map);
        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);

        store = new WifiStore(PrefsStorage.of(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        showMarkers();
    }

    @Override
    protected void onPause() {
        map.onPause();
        super.onPause();
    }

    private void showMarkers() {
        map.getOverlays().clear();
        List<WifiStore.Sighting> sightings = new ArrayList<>(store.latestPerSsid().values());

        if (sightings.isEmpty()) {
            txtInfo.setText(R.string.map_empty);
            map.getController().setZoom(4.0);
            map.getController().setCenter(new GeoPoint(46.6, 2.4));
            map.invalidate();
            return;
        }

        WifiStore.Sighting newest = sightings.get(0);
        for (WifiStore.Sighting s : sightings) {
            Marker m = new Marker(map);
            m.setPosition(new GeoPoint(s.lat, s.lon));
            m.setTitle(s.ssid);
            m.setSnippet(getString(s.secured ? R.string.secure_yes : R.string.secure_no));
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            map.getOverlays().add(m);
            if (s.timestamp > newest.timestamp) {
                newest = s;
            }
        }

        map.getController().setZoom(16.0);
        map.getController().setCenter(new GeoPoint(newest.lat, newest.lon));
        txtInfo.setText(getString(R.string.map_info, sightings.size()));
        map.invalidate();
    }
}

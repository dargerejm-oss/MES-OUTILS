package fr.wifilibre.app;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements WifiAdapter.Listener {

    private static final int REQ_LOCATION = 1;
    private static final int CONNECT_TIMEOUT_MS = 30_000;
    private static final String PREFS_NAME = "wifi_libre";

    private static final int TAB_SCAN = 0;
    private static final int TAB_FAVORITES = 1;
    private static final int TAB_HISTORY = 2;

    /** Un réseau ouvert trouvé par le dernier scan. */
    private static class Net {
        final String ssid;
        final int level;
        final int frequency;

        Net(String ssid, int level, int frequency) {
            this.ssid = ssid;
            this.level = level;
            this.frequency = frequency;
        }
    }

    private WifiManager wifiManager;
    private ConnectivityManager connectivityManager;
    private WifiStore store;
    private WifiAdapter adapter;
    private TextView txtStatus;
    private int tab = TAB_SCAN;
    private List<Net> lastScan = new ArrayList<>();
    private boolean scanReceiverRegistered = false;
    private boolean hasScanned = false;
    private LinearProgressIndicator progress;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Filet de sécurité : si Android ne renvoie jamais le résultat, on arrête l'attente. */
    private final Runnable scanTimeout = () -> finishScan();
    private ConnectivityManager.NetworkCallback connectCallback;

    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finishScan();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        connectivityManager = getSystemService(ConnectivityManager.class);
        store = new WifiStore(preferencesStorage());

        txtStatus = findViewById(R.id.txtStatus);
        progress = findViewById(R.id.progressScan);
        MaterialButtonToggleGroup tabs = findViewById(R.id.toggleTabs);
        RecyclerView list = findViewById(R.id.listWifi);
        ExtendedFloatingActionButton fab = findViewById(R.id.btnScanFab);

        adapter = new WifiAdapter(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        tabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            if (checkedId == R.id.btnFavorites) {
                showTab(TAB_FAVORITES);
            } else if (checkedId == R.id.btnHistory) {
                showTab(TAB_HISTORY);
            } else {
                showTab(TAB_SCAN);
            }
        });
        fab.setOnClickListener(this::onScanClicked);
        // L'onglet Scanner lance aussi la recherche (il est aussi le point d'entrée naturel).
        findViewById(R.id.btnScan).setOnClickListener(this::onScanClicked);

        refresh();
    }

    private WifiStore.Storage preferencesStorage() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return new WifiStore.Storage() {
            @Override
            public String read(String key) {
                return prefs.getString(key, null);
            }

            @Override
            public void write(String key, String value) {
                prefs.edit().putString(key, value).apply();
            }
        };
    }

    private void showTab(int newTab) {
        tab = newTab;
        refresh();
    }

    private void onScanClicked(View v) {
        tab = TAB_SCAN;
        ((MaterialButtonToggleGroup) findViewById(R.id.toggleTabs)).check(R.id.btnScan);
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
            return;
        }
        startScan();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startScan();
            } else {
                txtStatus.setText(R.string.status_permission);
            }
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startScan() {
        if (!isLocationOn()) {
            txtStatus.setText(R.string.status_location_off);
            return;
        }
        if (!wifiManager.isWifiEnabled()) {
            // Depuis Android 10, une app ne peut plus activer le Wi-Fi elle-même.
            txtStatus.setText(R.string.status_wifi_off);
            return;
        }

        if (!scanReceiverRegistered) {
            ContextCompat.registerReceiver(this, scanReceiver,
                    new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            scanReceiverRegistered = true;
        }

        hasScanned = true;
        progress.setVisibility(View.VISIBLE);
        txtStatus.setText(R.string.status_scanning);
        handler.removeCallbacks(scanTimeout);
        handler.postDelayed(scanTimeout, 12_000);

        boolean started;
        try {
            started = wifiManager.startScan();
        } catch (SecurityException e) {
            handler.removeCallbacks(scanTimeout);
            progress.setVisibility(View.GONE);
            txtStatus.setText(R.string.status_permission);
            return;
        }
        if (!started) {
            // Android limite les scans : on affiche les derniers résultats connus tout de suite.
            handler.removeCallbacks(scanTimeout);
            finishScan();
            txtStatus.setText(R.string.status_throttled);
        }
    }

    private boolean isLocationOn() {
        LocationManager lm = getSystemService(LocationManager.class);
        return lm != null && lm.isLocationEnabled();
    }

    /** Fin de recherche : cache la progression et affiche les résultats. */
    private void finishScan() {
        handler.removeCallbacks(scanTimeout);
        progress.setVisibility(View.GONE);
        readScanResults();
        refresh();
    }

    /** Garde les réseaux ouverts, sans doublons, du plus fort au plus faible. */
    private void readScanResults() {
        List<ScanResult> results;
        try {
            results = wifiManager.getScanResults();
        } catch (SecurityException e) {
            txtStatus.setText(R.string.status_permission);
            return;
        }

        Map<String, Net> best = new HashMap<>();
        for (ScanResult r : results) {
            String ssid = r.SSID;
            if (ssid == null || ssid.isEmpty() || !isOpen(r.capabilities)) {
                continue;
            }
            Net current = best.get(ssid);
            if (current == null || r.level > current.level) {
                best.put(ssid, new Net(ssid, r.level, r.frequency));
            }
        }

        lastScan = new ArrayList<>(best.values());
        lastScan.sort((a, b) -> Integer.compare(b.level, a.level));
    }

    /** Met la liste et le texte de statut à jour selon l'onglet affiché. */
    private void refresh() {
        List<WifiAdapter.Row> rows = new ArrayList<>();

        if (tab == TAB_SCAN) {
            for (Net n : lastScan) {
                String details = getString(R.string.signal_format, n.level, bandLabel(n.frequency));
                rows.add(new WifiAdapter.Row(n.ssid, details, store.isFavorite(n.ssid)));
            }
            if (lastScan.isEmpty()) {
                txtStatus.setText(hasScanned ? getString(R.string.status_none) : getString(R.string.status_idle));
            } else {
                txtStatus.setText(getString(R.string.status_found, lastScan.size()));
            }

        } else if (tab == TAB_FAVORITES) {
            List<String> favorites = store.getFavorites();
            for (String ssid : favorites) {
                rows.add(new WifiAdapter.Row(ssid, getString(R.string.detail_favorite), true));
            }
            txtStatus.setText(favorites.isEmpty()
                    ? getString(R.string.status_fav_empty)
                    : getString(R.string.status_fav_count, favorites.size()));

        } else {
            List<WifiStore.Entry> history = store.getHistory();
            for (WifiStore.Entry e : history) {
                String result = getString(e.success ? R.string.hist_ok : R.string.hist_fail);
                String details = getString(R.string.detail_history, formatDate(e.timestamp), result);
                rows.add(new WifiAdapter.Row(e.ssid, details, store.isFavorite(e.ssid)));
            }
            txtStatus.setText(history.isEmpty()
                    ? getString(R.string.status_hist_empty)
                    : getString(R.string.status_hist_count, history.size()));
        }

        adapter.setRows(rows);
    }

    @Override
    public void onStarClick(WifiAdapter.Row row) {
        store.toggleFavorite(row.ssid);
        refresh();
    }

    @Override
    public void onRowClick(WifiAdapter.Row row) {
        connectTo(row.ssid);
    }

    /** Un réseau est « ouvert » si sa description ne mentionne aucun chiffrement. */
    private static boolean isOpen(String capabilities) {
        if (capabilities == null) {
            return false;
        }
        return !capabilities.matches("(?s).*(WEP|WPA|SAE|PSK|EAP).*");
    }

    private String bandLabel(int freqMhz) {
        if (freqMhz >= 5925) {
            return getString(R.string.band_6);
        } else if (freqMhz >= 4900) {
            return getString(R.string.band_5);
        }
        return getString(R.string.band_24);
    }

    private static String formatDate(long timestamp) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(new Date(timestamp));
    }

    private void connectTo(String ssid) {
        if (connectCallback != null) {
            connectivityManager.unregisterNetworkCallback(connectCallback);
            connectCallback = null;
        }

        WifiNetworkSpecifier specifier = new WifiNetworkSpecifier.Builder()
                .setSsid(ssid)
                .build();

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build();

        txtStatus.setText(getString(R.string.status_connecting, ssid));

        connectCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                // Route le trafic de l'app vers ce Wi-Fi.
                connectivityManager.bindProcessToNetwork(network);
                runOnUiThread(() -> {
                    store.addHistory(ssid, System.currentTimeMillis(), true);
                    txtStatus.setText(getString(R.string.status_connected, ssid));
                    if (tab == TAB_HISTORY) {
                        refresh();
                    }
                });
            }

            @Override
            public void onUnavailable() {
                runOnUiThread(() -> {
                    store.addHistory(ssid, System.currentTimeMillis(), false);
                    txtStatus.setText(R.string.status_failed);
                    if (tab == TAB_HISTORY) {
                        refresh();
                    }
                });
            }
        };

        connectivityManager.requestNetwork(request, connectCallback, CONNECT_TIMEOUT_MS);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(scanTimeout);
        if (scanReceiverRegistered) {
            unregisterReceiver(scanReceiver);
            scanReceiverRegistered = false;
        }
        if (connectCallback != null) {
            connectivityManager.unregisterNetworkCallback(connectCallback);
            connectCallback = null;
        }
    }
}

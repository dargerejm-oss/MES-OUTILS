package fr.wifilibre.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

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
    private static final long MAX_LOCATION_AGE_MS = 10 * 60 * 1000L;
    private static final long SCAN_TIMEOUT_MS = 12_000L;

    private static final int TAB_SCAN = 0;
    private static final int TAB_FAVORITES = 1;
    private static final int TAB_HISTORY = 2;

    /** Un réseau trouvé par le dernier scan (ouvert ou protégé). */
    private static class Net {
        final String ssid;
        final int level;
        final int frequency;
        final String capabilities;

        Net(String ssid, int level, int frequency, String capabilities) {
            this.ssid = ssid;
            this.level = level;
            this.frequency = frequency;
            this.capabilities = capabilities;
        }

        boolean secured() {
            return isSecured(capabilities);
        }
    }

    private WifiManager wifiManager;
    private ConnectivityManager connectivityManager;
    private LocationManager locationManager;
    private WifiStore store;
    private WifiAdapter adapter;
    private TextView txtStatus;
    private LinearProgressIndicator progress;
    private int tab = TAB_SCAN;
    private List<Net> lastScan = new ArrayList<>();
    /** Chiffrement de chaque réseau vu au dernier scan, par nom. */
    private final Map<String, String> lastCaps = new HashMap<>();
    private boolean scanReceiverRegistered = false;
    private boolean hasScanned = false;
    private ConnectivityManager.NetworkCallback connectCallback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Filet de sécurité : si Android ne renvoie jamais le résultat, on arrête l'attente. */
    private final Runnable scanTimeout = this::finishScan;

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
        locationManager = getSystemService(LocationManager.class);
        store = new WifiStore(PrefsStorage.of(this));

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
        // L'onglet Scanner lance aussi la recherche.
        findViewById(R.id.btnScan).setOnClickListener(this::onScanClicked);
        findViewById(R.id.btnMap).setOnClickListener(v ->
                startActivity(new Intent(this, MapActivity.class)));

        refresh();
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

    private boolean isLocationOn() {
        return locationManager != null && locationManager.isLocationEnabled();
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
        handler.postDelayed(scanTimeout, SCAN_TIMEOUT_MS);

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

    /** Fin de recherche : cache la progression, lit les résultats et les enregistre sur la carte. */
    private void finishScan() {
        handler.removeCallbacks(scanTimeout);
        progress.setVisibility(View.GONE);
        readScanResults();
        recordSightings();
        refresh();
    }

    /** Garde chaque réseau une fois, avec son signal le plus fort, du plus fort au plus faible. */
    private void readScanResults() {
        List<ScanResult> results;
        try {
            results = wifiManager.getScanResults();
        } catch (SecurityException e) {
            txtStatus.setText(R.string.status_permission);
            return;
        }

        Map<String, Net> best = new HashMap<>();
        lastCaps.clear();
        for (ScanResult r : results) {
            String ssid = r.SSID;
            if (ssid == null || ssid.isEmpty()) {
                continue;
            }
            String caps = r.capabilities == null ? "" : r.capabilities;
            lastCaps.put(ssid, caps);
            Net current = best.get(ssid);
            if (current == null || r.level > current.level) {
                best.put(ssid, new Net(ssid, r.level, r.frequency, caps));
            }
        }

        lastScan = new ArrayList<>(best.values());
        lastScan.sort((a, b) -> Integer.compare(b.level, a.level));
    }

    /** Enregistre la position actuelle pour chaque réseau vu, si la localisation est récente. */
    private void recordSightings() {
        if (lastScan.isEmpty()) {
            return;
        }
        Location loc = bestLocation();
        if (loc == null) {
            return;
        }
        long now = System.currentTimeMillis();
        List<WifiStore.Sighting> sightings = new ArrayList<>();
        for (Net n : lastScan) {
            sightings.add(new WifiStore.Sighting(n.ssid, loc.getLatitude(), loc.getLongitude(),
                    now, n.secured()));
        }
        store.addSightings(sightings);
    }

    /** Dernière position connue et assez récente, ou null. */
    @SuppressLint("MissingPermission")
    private Location bestLocation() {
        if (!hasLocationPermission() || locationManager == null) {
            return null;
        }
        Location best = null;
        long now = System.currentTimeMillis();
        for (String provider : new String[]{
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            if (!locationManager.isProviderEnabled(provider)) {
                continue;
            }
            Location l = locationManager.getLastKnownLocation(provider);
            if (l != null && now - l.getTime() < MAX_LOCATION_AGE_MS
                    && (best == null || l.getTime() > best.getTime())) {
                best = l;
            }
        }
        return best;
    }

    /** Met la liste et le texte de statut à jour selon l'onglet affiché. */
    private void refresh() {
        List<WifiAdapter.Row> rows = new ArrayList<>();

        if (tab == TAB_SCAN) {
            for (Net n : lastScan) {
                String details = getString(R.string.signal_format, n.level, bandLabel(n.frequency))
                        + " · " + getString(n.secured() ? R.string.secure_yes : R.string.secure_no);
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
        String caps = lastCaps.get(row.ssid);
        if (caps != null && !isSecured(caps)) {
            // Réseau vu comme ouvert : connexion directe.
            connectTo(row.ssid, null);
        } else {
            // Protégé, ou inconnu du dernier scan : on demande le mot de passe.
            askPassword(row.ssid);
        }
    }

    /** Demande le mot de passe. Un champ vide signifie réseau ouvert. */
    private void askPassword(String ssid) {
        String caps = lastCaps.get(ssid);
        if (caps != null && caps.contains("EAP")) {
            txtStatus.setText(R.string.status_eap);
            return;
        }

        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(R.string.password_hint);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle(ssid)
                .setMessage(R.string.password_message)
                .setView(input)
                .setPositiveButton(R.string.btn_connect,
                        (dialog, which) -> connectTo(ssid, input.getText().toString()))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    /** Un réseau est protégé si sa description mentionne un chiffrement. */
    static boolean isSecured(String capabilities) {
        if (capabilities == null) {
            return false;
        }
        return capabilities.matches("(?s).*(WEP|WPA|SAE|PSK|EAP).*");
    }

    /** WPA3 seul (SAE sans PSK) : Android exige alors une clé WPA3. */
    private boolean isWpa3Only(String caps) {
        return caps != null && caps.contains("SAE") && !caps.contains("PSK");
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

    /** Connexion à un réseau. passphrase null ou vide : réseau ouvert. */
    private void connectTo(String ssid, String passphrase) {
        if (connectCallback != null) {
            connectivityManager.unregisterNetworkCallback(connectCallback);
            connectCallback = null;
        }

        WifiNetworkSpecifier.Builder builder = new WifiNetworkSpecifier.Builder().setSsid(ssid);
        if (passphrase != null && !passphrase.isEmpty()) {
            if (isWpa3Only(lastCaps.get(ssid))) {
                builder.setWpa3Passphrase(passphrase);
            } else {
                builder.setWpa2Passphrase(passphrase);
            }
        }

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(builder.build())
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

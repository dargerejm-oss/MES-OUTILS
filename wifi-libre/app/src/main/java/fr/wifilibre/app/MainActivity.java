package fr.wifilibre.app;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int REQ_LOCATION = 1;
    private static final int CONNECT_TIMEOUT_MS = 30_000;

    private WifiManager wifiManager;
    private ConnectivityManager connectivityManager;
    private WifiAdapter adapter;
    private TextView txtStatus;
    private boolean scanReceiverRegistered = false;
    private ConnectivityManager.NetworkCallback connectCallback;

    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showResults();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        connectivityManager = getSystemService(ConnectivityManager.class);

        txtStatus = findViewById(R.id.txtStatus);
        Button btnScan = findViewById(R.id.btnScan);
        RecyclerView list = findViewById(R.id.listWifi);

        adapter = new WifiAdapter(this::connectTo);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        btnScan.setOnClickListener(this::onScanClicked);
    }

    private void onScanClicked(View v) {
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

        txtStatus.setText(R.string.status_scanning);
        boolean started = wifiManager.startScan();
        if (!started) {
            // Android limite le nombre de scans : on affiche les derniers résultats connus.
            txtStatus.setText(R.string.status_throttled);
        }
        showResults();
    }

    /** Lit les résultats, ne garde que les réseaux ouverts, sans doublons, du plus fort au plus faible. */
    private void showResults() {
        List<ScanResult> results;
        try {
            results = wifiManager.getScanResults();
        } catch (SecurityException e) {
            txtStatus.setText(R.string.status_permission);
            return;
        }

        Map<String, WifiAdapter.WifiItem> best = new HashMap<>();
        for (ScanResult r : results) {
            String ssid = r.SSID;
            if (ssid == null || ssid.isEmpty() || !isOpen(r.capabilities)) {
                continue;
            }
            WifiAdapter.WifiItem current = best.get(ssid);
            if (current == null || r.level > current.level) {
                best.put(ssid, new WifiAdapter.WifiItem(ssid, r.level, r.frequency));
            }
        }

        List<WifiAdapter.WifiItem> items = new ArrayList<>(best.values());
        items.sort((a, b) -> Integer.compare(b.level, a.level));
        adapter.setItems(items);

        if (items.isEmpty()) {
            txtStatus.setText(R.string.status_none);
        } else {
            txtStatus.setText(getString(R.string.status_found, items.size()));
        }
    }

    /** Un réseau est « ouvert » si sa description ne mentionne aucun chiffrement. */
    private static boolean isOpen(String capabilities) {
        if (capabilities == null) {
            return false;
        }
        return !capabilities.matches("(?s).*(WEP|WPA|SAE|PSK|EAP).*");
    }

    private void connectTo(WifiAdapter.WifiItem item) {
        if (connectCallback != null) {
            connectivityManager.unregisterNetworkCallback(connectCallback);
            connectCallback = null;
        }

        WifiNetworkSpecifier specifier = new WifiNetworkSpecifier.Builder()
                .setSsid(item.ssid)
                .build();

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build();

        txtStatus.setText(getString(R.string.status_connecting, item.ssid));

        connectCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                // Route le trafic de l'app vers ce Wi-Fi.
                connectivityManager.bindProcessToNetwork(network);
                runOnUiThread(() -> txtStatus.setText(getString(R.string.status_connected, item.ssid)));
            }

            @Override
            public void onUnavailable() {
                runOnUiThread(() -> txtStatus.setText(R.string.status_failed));
            }
        };

        connectivityManager.requestNetwork(request, connectCallback, CONNECT_TIMEOUT_MS);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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

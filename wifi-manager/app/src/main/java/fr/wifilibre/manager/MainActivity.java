package fr.wifilibre.manager;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements DeviceAdapter.Listener {

    private static final String PREFS = "device_names";

    private RouterClient router;
    private DeviceAdapter adapter;
    private SharedPreferences names;
    private TextView txtSummary;
    private TextView txtMode;
    private TextView txtError;
    private MaterialButton btnRefresh;
    private final ExecutorService network = Executors.newSingleThreadExecutor();

    private List<Device> lastDevices = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        names = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        router = createRouterClient();

        txtSummary = findViewById(R.id.txtSummary);
        txtMode = findViewById(R.id.txtMode);
        txtError = findViewById(R.id.txtError);
        btnRefresh = findViewById(R.id.btnRefresh);

        adapter = new DeviceAdapter(this);
        RecyclerView list = findViewById(R.id.listDevices);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        btnRefresh.setOnClickListener(v -> load());
        txtMode.setText(getString(R.string.summary_demo));
        load();
    }

    /**
     * Point d'entrée pour le vrai routeur. Pour l'instant : faux routeur de démonstration.
     * Une implémentation réelle remplacera DemoRouterClient ici.
     */
    private RouterClient createRouterClient() {
        return new DemoRouterClient();
    }

    /** Charge les appareils en arrière-plan, puis met l'écran à jour. */
    private void load() {
        btnRefresh.setEnabled(false);
        network.execute(() -> {
            try {
                List<Device> devices = router.listDevices();
                runOnUiThread(() -> {
                    lastDevices = devices;
                    showError(null);
                    render();
                    btnRefresh.setEnabled(true);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    showError(getString(R.string.error_router) + "\n" + e.getMessage());
                    btnRefresh.setEnabled(true);
                });
            }
        });
    }

    private void render() {
        List<DeviceAdapter.Row> rows = new ArrayList<>();
        int online = 0;
        int blocked = 0;
        for (Device d : lastDevices) {
            if (d.online) {
                online++;
            }
            if (d.blocked) {
                blocked++;
            }
            rows.add(new DeviceAdapter.Row(d, nameOf(d)));
        }
        // Connectés d'abord, puis hors ligne ; bloqués à la fin de chaque groupe.
        rows.sort((a, b) -> {
            int oa = a.device.online ? 0 : 1;
            int ob = b.device.online ? 0 : 1;
            if (oa != ob) {
                return Integer.compare(oa, ob);
            }
            return Boolean.compare(a.device.blocked, b.device.blocked);
        });
        adapter.setRows(rows);

        txtSummary.setText(getString(R.string.summary_connected, online)
                + "\n" + getString(R.string.summary_blocked, blocked));
    }

    /** Surnom donné par l'utilisateur, sinon nom de l'appareil, sinon texte par défaut. */
    private String nameOf(Device d) {
        String custom = names.getString(d.mac, null);
        if (custom != null && !custom.isEmpty()) {
            return custom;
        }
        if (d.hostname != null && !d.hostname.isEmpty()) {
            return d.hostname;
        }
        return getString(R.string.device_unknown);
    }

    private void showError(String message) {
        if (message == null) {
            txtError.setVisibility(View.GONE);
        } else {
            txtError.setText(message);
            txtError.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onDeviceClick(Device device) {
        String[] actions = {
                getString(R.string.btn_rename),
                getString(device.blocked ? R.string.action_unblock : R.string.action_block)
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(nameOf(device))
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        askRename(device);
                    } else {
                        askBlock(device);
                    }
                })
                .show();
    }

    private void askRename(Device device) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(R.string.rename_hint);
        String current = names.getString(device.mac, "");
        input.setText(current);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.rename_title)
                .setView(input)
                .setPositiveButton(R.string.btn_confirm, (d, w) -> {
                    names.edit().putString(device.mac, input.getText().toString().trim()).apply();
                    render();
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void askBlock(Device device) {
        boolean block = !device.blocked;
        // Bloquer demande confirmation ; débloquer non.
        if (!block) {
            changeBlocked(device, false);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.block_title, nameOf(device)))
                .setMessage(R.string.block_message)
                .setPositiveButton(R.string.btn_confirm, (d, w) -> changeBlocked(device, true))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void changeBlocked(Device device, boolean blocked) {
        network.execute(() -> {
            try {
                router.setBlocked(device.mac, blocked);
                runOnUiThread(this::load);
            } catch (IOException e) {
                runOnUiThread(() -> showError(getString(R.string.error_router) + "\n" + e.getMessage()));
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        network.shutdownNow();
    }
}

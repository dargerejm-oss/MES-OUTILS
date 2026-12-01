package fr.wifilibre.manager;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;

/** Liste colorée des appareils : vert = en ligne, rose = bloqué, gris = hors ligne. */
public class DeviceAdapter extends RecyclerView.Adapter<DeviceAdapter.Holder> {

    /** Un appareil affiché, avec le nom à afficher (surnom ou nom réseau). */
    public static class Row {
        public final Device device;
        public final String name;

        public Row(Device device, String name) {
            this.device = device;
            this.name = name;
        }
    }

    public interface Listener {
        void onDeviceClick(Device device);
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public DeviceAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setRows(List<Row> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_device, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = rows.get(position);
        Device d = row.device;
        View ctx = h.itemView;

        h.name.setText(row.name);
        h.details.setText(ctx.getContext().getString(R.string.device_details, d.ip, d.mac));

        int accent;
        int chipBg;
        int chipText;
        String chip;
        if (d.blocked) {
            accent = R.color.blocked_text;
            chipBg = R.color.blocked_bg;
            chipText = R.color.blocked_text;
            chip = ctx.getContext().getString(R.string.status_blocked);
        } else if (d.online) {
            accent = R.color.accent_teal;
            chipBg = R.color.online_bg;
            chipText = R.color.online_text;
            chip = ctx.getContext().getString(R.string.status_online);
        } else {
            accent = R.color.muted;
            chipBg = R.color.background;
            chipText = R.color.muted;
            chip = "—";
        }

        ctx.findViewById(R.id.colorBar).setBackgroundColor(ContextCompat.getColor(ctx.getContext(), accent));
        ((MaterialCardView) ctx).setStrokeColor(ContextCompat.getColor(ctx.getContext(), accent));
        h.status.setText(chip);
        h.status.setBackgroundColor(ContextCompat.getColor(ctx.getContext(), chipBg));
        h.status.setTextColor(ContextCompat.getColor(ctx.getContext(), chipText));

        ctx.setOnClickListener(v -> listener.onDeviceClick(d));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView details;
        final TextView status;

        Holder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.txtName);
            details = itemView.findViewById(R.id.txtDetails);
            status = itemView.findViewById(R.id.txtStatus);
        }
    }
}

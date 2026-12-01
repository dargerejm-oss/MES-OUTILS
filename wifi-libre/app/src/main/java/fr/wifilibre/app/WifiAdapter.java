package fr.wifilibre.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Liste des réseaux Wi-Fi ouverts affichés à l'écran. */
public class WifiAdapter extends RecyclerView.Adapter<WifiAdapter.Holder> {

    public static class WifiItem {
        public final String ssid;
        public final int level;      // dBm, ex. -55
        public final int frequency;  // MHz, ex. 2437

        public WifiItem(String ssid, int level, int frequency) {
            this.ssid = ssid;
            this.level = level;
            this.frequency = frequency;
        }
    }

    public interface OnItemClick {
        void onClick(WifiItem item);
    }

    private final List<WifiItem> items = new ArrayList<>();
    private final OnItemClick listener;

    public WifiAdapter(OnItemClick listener) {
        this.listener = listener;
    }

    public void setItems(List<WifiItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_wifi, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        WifiItem item = items.get(position);
        holder.ssid.setText(item.ssid);
        holder.details.setText(holder.itemView.getContext().getString(
                R.string.signal_format, item.level, bandLabel(holder, item.frequency)));
        holder.itemView.setOnClickListener(v -> listener.onClick(item));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String bandLabel(Holder holder, int freqMhz) {
        int resId;
        if (freqMhz >= 5925) {
            resId = R.string.band_6;
        } else if (freqMhz >= 4900) {
            resId = R.string.band_5;
        } else {
            resId = R.string.band_24;
        }
        return holder.itemView.getContext().getString(resId);
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView ssid;
        final TextView details;

        Holder(@NonNull View itemView) {
            super(itemView);
            ssid = itemView.findViewById(R.id.txtSsid);
            details = itemView.findViewById(R.id.txtDetails);
        }
    }
}

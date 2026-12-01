package fr.wifilibre.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Liste de réseaux (scan, favoris ou historique) affichée à l'écran. */
public class WifiAdapter extends RecyclerView.Adapter<WifiAdapter.Holder> {

    /** Une ligne affichée. */
    public static class Row {
        public final String ssid;
        public final String details;
        public final boolean favorite;

        public Row(String ssid, String details, boolean favorite) {
            this.ssid = ssid;
            this.details = details;
            this.favorite = favorite;
        }
    }

    public interface Listener {
        void onRowClick(Row row);

        void onStarClick(Row row);
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public WifiAdapter(Listener listener) {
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
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_wifi, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Row row = rows.get(position);
        holder.ssid.setText(row.ssid);
        holder.details.setText(row.details);
        holder.star.setText(row.favorite ? "★" : "☆");
        holder.star.setTextColor(ContextCompat.getColor(holder.itemView.getContext(),
                row.favorite ? R.color.star_on : R.color.star_off));
        holder.itemView.setOnClickListener(v -> listener.onRowClick(row));
        holder.star.setOnClickListener(v -> listener.onStarClick(row));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView ssid;
        final TextView details;
        final TextView star;

        Holder(@NonNull View itemView) {
            super(itemView);
            ssid = itemView.findViewById(R.id.txtSsid);
            details = itemView.findViewById(R.id.txtDetails);
            star = itemView.findViewById(R.id.txtStar);
        }
    }
}

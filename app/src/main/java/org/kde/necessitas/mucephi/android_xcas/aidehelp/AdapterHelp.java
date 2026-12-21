package org.kde.necessitas.mucephi.android_xcas.aidehelp;

import android.os.Bundle;
import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;
import org.kde.necessitas.mucephi.android_xcas.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Created by leonel on 23/11/17.
 */

public class AdapterHelp extends RecyclerView.Adapter<AdapterHelp.ViewHolder>{

    private List<JSONObject> mDataset;
    private List<JSONObject> mCleanCopyDataset;
    private RowCickListener rowCickListener;

    public static class ViewHolder extends RecyclerView.ViewHolder{

        private TextView itemviewfunction;

        public ViewHolder(View itemView) {
            super(itemView);

            itemviewfunction = itemView.findViewById(R.id.txt_item_function);
        }
    }

    public interface RowCickListener{

        public void onRowClick(Bundle params);
    }

    public AdapterHelp(List<JSONObject> mDataset, RowCickListener rowCickListener){

        this.mDataset = mDataset != null ? new ArrayList<>(mDataset) : new ArrayList<JSONObject>();
        this.mCleanCopyDataset = new ArrayList<>(this.mDataset);
        this.rowCickListener = rowCickListener;
    }

    @Override
    public AdapterHelp.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.row_item_help, parent, false);


        AdapterHelp.ViewHolder vh = new AdapterHelp.ViewHolder(v);
        return vh;
    }

    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {

        final JSONObject item = mDataset.get(position);

        try {

            holder.itemviewfunction.setText(item.getString("function"));

        } catch (JSONException e) {
            e.printStackTrace();
        }

        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                int pos = holder.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || pos >= mDataset.size()) {
                    return;
                }
                JSONObject current = mDataset.get(pos);

                Bundle options = new Bundle();

                try {
                    options.putString("function", current.optString("function", ""));
                    options.putString("describe", current.optString("describe", ""));
                    options.putString("args", current.optString("args", ""));
                    options.putStringArrayList("related", toStringList(current.get("related")));
                    options.putStringArrayList("examples", toStringList(current.get("examples")));
                } catch (Exception e) {
                    e.printStackTrace();
                }

                if (rowCickListener != null) {
                    rowCickListener.onRowClick(options);
                }
            }
        });
    }

    public void filter(String charText){

        if (charText == null) {
            charText = "";
        }
        charText = charText.toLowerCase(java.util.Locale.ROOT);

        mDataset = new ArrayList<JSONObject>();

        if (charText.length() == 0) {
            mDataset.addAll(mCleanCopyDataset);
        } else {
            for (JSONObject item : mCleanCopyDataset) {

                try {

                    if (item.optString("function", "").toLowerCase(java.util.Locale.ROOT).contains(charText)) {
                        mDataset.add(item);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        notifyDataSetChanged();

    }

    private static ArrayList<String> toStringList(Object value) {
        ArrayList<String> out = new ArrayList<>();
        if (value instanceof java.util.List) {
            for (Object element : (java.util.List<?>) value) {
                if (element != null) {
                    out.add(String.valueOf(element));
                }
            }
        } else if (value instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                String element = array.optString(i, null);
                if (element != null) {
                    out.add(element);
                }
            }
        }
        return out;
    }

    @Override
    public int getItemCount() {
        return mDataset.size();
    }
}

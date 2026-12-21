package io.github.zxcv10336.blogadmin.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.zxcv10336.blogadmin.R;

public class RunsAdapter extends RecyclerView.Adapter<RunsAdapter.VH> {

    private JSONArray runs = new JSONArray();

    public void submit(JSONArray arr) {
        runs = arr == null ? new JSONArray() : arr;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_run, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        try {
            JSONObject r = runs.getJSONObject(position);
            int res;
            String status = r.optString("status");
            String conclusion = r.optString("conclusion", "");
            if (!"completed".equals(status)) res = R.drawable.dot_orange;
            else if ("success".equals(conclusion)) res = R.drawable.dot_green;
            else res = R.drawable.dot_red;
            h.dot.setBackgroundResource(res);
            h.title.setText(r.optString("display_title", r.optString("name", "部署")));
            String br = r.optString("head_branch");
            String time = DeployFragment.pretty(r.optString("created_at"));
            h.meta.setText(time + " · " + br + " · " + label(status, conclusion));
        } catch (Exception ignored) {
        }
    }

    private String label(String status, String conclusion) {
        if (!"completed".equals(status)) return "进行中";
        if ("success".equals(conclusion)) return "成功";
        if ("failure".equals(conclusion)) return "失败";
        return conclusion;
    }

    @Override
    public int getItemCount() {
        return runs.length();
    }

    static class VH extends RecyclerView.ViewHolder {
        final View dot;
        final TextView title;
        final TextView meta;

        VH(@NonNull View v) {
            super(v);
            dot = v.findViewById(R.id.dot);
            title = v.findViewById(R.id.r_title);
            meta = v.findViewById(R.id.r_meta);
        }
    }
}

package io.github.zxcv10336.blogadmin.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.R;

/** 私信会话列表。 */
public class DmAdapter extends RecyclerView.Adapter<DmAdapter.VH> {

    public interface OnOpen {
        void open(Comments.DmConv t);
    }

    private final List<Comments.DmConv> data = new ArrayList<>();
    private final OnOpen onOpen;

    public DmAdapter(OnOpen onOpen) {
        this.onOpen = onOpen;
    }

    public void set(List<Comments.DmConv> rows) {
        data.clear();
        if (rows != null) data.addAll(rows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_dm, parent, false);
        io.github.zxcv10336.blogadmin.Press.card(v);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Comments.DmConv t = data.get(position);
        String name = t.name == null || t.name.isEmpty() ? "读者" : t.name;
        Av.bind(h.avatar, name, t.avatar, 15f);
        h.name.setText(name);
        String last = t.last == null ? "" : t.last.replaceAll("\\[文件] voice-(\\d+)s\\.m4a", "[语音] $1″");
        h.last.setText((t.mine ? "我：" : "") + last);
        h.time.setText(fmt(t.at));
        if (t.unread > 0) {
            h.badge.setVisibility(View.VISIBLE);
            h.badge.setText(t.unread > 99 ? "99+" : String.valueOf(t.unread));
        } else {
            h.badge.setVisibility(View.GONE);
        }
        h.itemView.setOnClickListener(v -> {
            if (onOpen != null) onOpen.open(t);
        });
    }

    private String fmt(long t) {
        if (t <= 0) return "";
        Date d = new Date(t);
        Date now = new Date();
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        if (day.format(d).equals(day.format(now))) return new SimpleDateFormat("HH:mm", Locale.CHINA).format(d);
        return new SimpleDateFormat("M/d", Locale.CHINA).format(d);
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView avatar;
        final TextView name;
        final TextView last;
        final TextView time;
        final TextView badge;

        VH(@NonNull View v) {
            super(v);
            avatar = v.findViewById(R.id.dr_avatar);
            name = v.findViewById(R.id.dr_name);
            last = v.findViewById(R.id.dr_last);
            time = v.findViewById(R.id.dr_time);
            badge = v.findViewById(R.id.dr_badge);
        }
    }
}

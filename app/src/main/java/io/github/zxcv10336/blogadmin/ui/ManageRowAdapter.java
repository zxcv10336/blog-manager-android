package io.github.zxcv10336.blogadmin.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import io.github.zxcv10336.blogadmin.R;

/**
 * 管理页通用的一行：左边可选头像，中间标题/两行说明/小字，右边一个「⋯」。
 * 文章管理和说说管理共用它，行里挂的原始对象放在 tag 上，页面自己解释。
 */
public class ManageRowAdapter extends RecyclerView.Adapter<ManageRowAdapter.VH> {

    public static class Row {
        public String title = "";
        public String sub = "";
        public String meta = "";
        public String avatar = "";
        public String avatarName = "";
        public String role = "";
        public boolean showAvatar;
        /** 原始对象（Post / Comments.Moment），页面点击时取回去用。 */
        public Object tag;
    }

    public interface Listener {
        void onOpen(Row row);

        void onMore(Row row, View anchor);
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public ManageRowAdapter(Listener l) {
        this.listener = l;
    }

    public void submit(List<Row> data) {
        rows.clear();
        if (data != null) rows.addAll(data);
        notifyDataSetChanged();
    }

    public int size() {
        return rows.size();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_manage_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Row r = rows.get(position);
        h.title.setText(r.title);
        h.sub.setText(r.sub);
        h.meta.setText(r.meta);
        h.meta.setVisibility(r.meta.isEmpty() ? View.GONE : View.VISIBLE);
        if (r.showAvatar) {
            h.av.setVisibility(View.VISIBLE);
            Av.bind(h.av, r.avatarName, r.avatar, 13f, r.role);
        } else {
            h.av.setVisibility(View.GONE);
        }
        h.itemView.setOnClickListener(v -> listener.onOpen(r));
        h.itemView.setOnLongClickListener(v -> {
            listener.onMore(r, h.more);
            return true;
        });
        h.more.setOnClickListener(v -> listener.onMore(r, v));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView av;
        final TextView title;
        final TextView sub;
        final TextView meta;
        final TextView more;

        VH(@NonNull View v) {
            super(v);
            av = v.findViewById(R.id.mr_av);
            title = v.findViewById(R.id.mr_title);
            sub = v.findViewById(R.id.mr_sub);
            meta = v.findViewById(R.id.mr_meta);
            more = v.findViewById(R.id.mr_more);
        }
    }
}

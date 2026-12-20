package io.github.zxcv10336.blogadmin.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.zxcv10336.blogadmin.Post;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.U;

/** 与博客首页同一套文章卡：左边日期，右边标题、摘要、字数与标签。 */
public class PostsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onClick(Post post);

        void onLongClick(Post post);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_POST = 1;

    private static class Row {
        String book;
        int count;
        Post post;
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public PostsAdapter(Listener l) {
        this.listener = l;
    }

    public void submit(List<Post> posts, Map<String, String> books) {
        final List<Row> next = new ArrayList<>();
        LinkedHashMap<String, List<Post>> groups = new LinkedHashMap<>();
        for (Post p : posts) {
            String key = p.bookTitle == null || p.bookTitle.isEmpty() ? "未分类" : p.bookTitle;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }
        for (Map.Entry<String, List<Post>> e : groups.entrySet()) {
            Row h = new Row();
            h.book = e.getKey();
            h.count = e.getValue().size();
            next.add(h);
            for (Post p : e.getValue()) {
                Row r = new Row();
                r.post = p;
                next.add(r);
            }
        }

        final List<Row> old = new ArrayList<>(rows);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return old.size();
            }

            @Override
            public int getNewListSize() {
                return next.size();
            }

            @Override
            public boolean areItemsTheSame(int o, int n) {
                Row a = old.get(o), b = next.get(n);
                if ((a.post == null) != (b.post == null)) return false;
                if (a.post == null) return a.book.equals(b.book);
                return a.post.path.equals(b.post.path);
            }

            @Override
            public boolean areContentsTheSame(int o, int n) {
                Row a = old.get(o), b = next.get(n);
                if (a.post == null) return a.count == b.count && a.book.equals(b.book);
                Post x = a.post, y = b.post;
                return eq(x.sha, y.sha) && eq(x.title, y.title) && eq(x.bookTitle, y.bookTitle)
                        && eq(x.desc, y.desc) && eq(x.date, y.date) && x.views == y.views;
            }
        });

        rows.clear();
        rows.addAll(next);
        diff.dispatchUpdatesTo(this);
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).post == null ? TYPE_HEADER : TYPE_POST;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(inflater.inflate(R.layout.item_book_header, parent, false));
        }
        return new PostVH(inflater.inflate(R.layout.item_post, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (holder instanceof HeaderVH) {
            HeaderVH h = (HeaderVH) holder;
            h.title.setText(row.book);
            h.count.setText(row.count + " 篇");
            return;
        }
        Post p = row.post;
        PostVH h = (PostVH) holder;
        h.title.setText(p.title);

        String body = p.doc == null || p.doc.body == null ? "" : p.doc.body;
        int chars = body.replaceAll("\\s", "").length();
        int minutes = Math.max(1, Math.round(chars / 350f));

        boolean hasDate = p.date != null && p.date.length() >= 10;
        h.day.setText(hasDate ? String.valueOf(p.day()) : "·");
        h.month.setText(hasDate ? p.month() : "");

        StringBuilder meta = new StringBuilder();
        if (chars > 0) {
            meta.append(String.format(Locale.CHINA, "%,d", chars)).append(" 字 · ").append(minutes).append(" 分钟");
        }
        if (p.views > 0) {
            if (meta.length() > 0) meta.append("   ");
            meta.append(String.format(Locale.CHINA, "%,d", p.views)).append(" 阅读");
        }
        for (int i = 0; i < Math.min(2, p.tags.size()); i++) {
            if (meta.length() > 0) meta.append("   ");
            meta.append("#").append(p.tags.get(i));
        }
        h.meta.setText(meta.toString());
        h.meta.setVisibility(meta.length() == 0 ? View.GONE : View.VISIBLE);

        h.desc.setText(U.ellipsis(p.desc, 72));
        h.desc.setVisibility(p.desc == null || p.desc.isEmpty() ? View.GONE : View.VISIBLE);

        h.itemView.setOnClickListener(v -> listener.onClick(p));
        h.itemView.setOnLongClickListener(v -> {
            listener.onLongClick(p);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView count;

        HeaderVH(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.book_title);
            count = v.findViewById(R.id.book_count);
        }
    }

    static class PostVH extends RecyclerView.ViewHolder {
        final TextView day;
        final TextView month;
        final TextView title;
        final TextView meta;
        final TextView desc;

        PostVH(@NonNull View v) {
            super(v);
            day = v.findViewById(R.id.date_day);
            month = v.findViewById(R.id.date_month);
            title = v.findViewById(R.id.title);
            meta = v.findViewById(R.id.meta);
            desc = v.findViewById(R.id.desc);
        }
    }
}

package io.github.zxcv10336.blogadmin.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.zxcv10336.blogadmin.Post;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Recommend;
import io.github.zxcv10336.blogadmin.U;

/**
 * 与博客首页同一套文章卡：左边日期，右边标题、摘要、字数与标签。
 * 「推荐」流里还会混进说说卡，一条说说占一格，点开去动态页。
 */
public class PostsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onClick(Post post);

        void onLongClick(Post post);

        /** 推荐流里的说说卡被点了。 */
        void onMomentClick(Recommend.Item item);

        /** 推荐流里的说说卡被长按了（管理端才有菜单）。 */
        void onMomentLongClick(Recommend.Item item);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_POST = 1;
    private static final int TYPE_MOMENT = 2;

    private static class Row {
        String book;
        int count;
        Post post;
        Recommend.Item item;

        boolean header() {
            return book != null && post == null && item == null;
        }

        boolean moment() {
            return item != null;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public PostsAdapter(Listener l) {
        this.listener = l;
    }

    public void submit(List<Post> posts, Map<String, String> books) {
        submit(posts, books, true);
    }

    /**
     * @param groupByMonth 文章流按「2026 年 12 月」分块；推荐流传 false，平铺，
     *                     顺序就是推荐算法的顺序，中间不插任何标题。
     */
    public void submit(List<Post> posts, Map<String, String> books, boolean groupByMonth) {
        // 「全部」不再按文集分块，改成按发布月份分块：同一时间线的文章排在一起，
        // 读者点开首页，看到的就是"最近发了什么"，而不是"每个文集各有什么"。
        final List<Row> next = new ArrayList<>();
        if (!groupByMonth) {
            for (Post p : posts) {
                Row r = new Row();
                r.post = p;
                next.add(r);
            }
        } else {
            LinkedHashMap<String, List<Post>> groups = new LinkedHashMap<>();
            for (Post p : posts) {
                groups.computeIfAbsent(monthLabel(p), k -> new ArrayList<>()).add(p);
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
        }
        swap(next);
    }

    /** 推荐流：文章卡与说说卡按传入顺序混排，不分组。 */
    public void submitRec(List<Recommend.Item> items) {
        final List<Row> next = new ArrayList<>();
        for (Recommend.Item it : items) {
            if (it == null) continue;
            Row r = new Row();
            if (it.isMoment()) {
                r.item = it;
            } else if (it.post != null) {
                r.post = it.post;
            } else {
                continue;
            }
            next.add(r);
        }
        swap(next);
    }

    private void swap(final List<Row> next) {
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
                if (a.header() != b.header()) return false;
                if (a.moment() != b.moment()) return false;
                if (a.header()) return a.book.equals(b.book);
                if (a.moment()) return a.item.key().equals(b.item.key());
                return a.post.path.equals(b.post.path);
            }

            @Override
            public boolean areContentsTheSame(int o, int n) {
                Row a = old.get(o), b = next.get(n);
                if (a.header()) return a.count == b.count && a.book.equals(b.book);
                if (a.moment()) {
                    return eq(a.item.text, b.item.text) && eq(a.item.at, b.item.at)
                            && eq(a.item.by, b.item.by);
                }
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

    /** 2026-12-20 … → 「2026 年 12 月」，日期缺失就归到一个兜底组。 */
    static String monthLabel(Post p) {
        String d = p == null || p.date == null ? "" : p.date.trim();
        if (d.length() >= 7 && d.charAt(4) == '-') {
            String year = d.substring(0, 4);
            String month = d.substring(5, 7);
            if (month.startsWith("0")) month = month.substring(1);
            return year + " 年 " + month + " 月";
        }
        return "未注明日期";
    }

    @Override
    public int getItemViewType(int position) {
        Row row = rows.get(position);
        if (row.header()) return TYPE_HEADER;
        return row.moment() ? TYPE_MOMENT : TYPE_POST;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(inflater.inflate(R.layout.item_book_header, parent, false));
        }
        if (viewType == TYPE_MOMENT) {
            View mv = inflater.inflate(R.layout.item_rec_moment, parent, false);
            io.github.zxcv10336.blogadmin.Press.card(mv);
            return new MomentVH(mv);
        }
        View pv = inflater.inflate(R.layout.item_post, parent, false);
        io.github.zxcv10336.blogadmin.Press.card(pv);
        return new PostVH(pv);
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
        if (holder instanceof MomentVH) {
            MomentVH h = (MomentVH) holder;
            Recommend.Item it = row.item;
            String text = it.text == null || it.text.trim().isEmpty() ? "（这条说说没有文字）" : it.text;
            h.text.setText(text);
            io.github.zxcv10336.blogadmin.LinkCard.attach(h.link, it.text);
            h.meta.setText(meta(it.at, it.by));
            Av.bind(h.av, it.by, fullAvatar(h.itemView, it.avatar), 13f, it.role);
            h.name.setText(it.by == null || it.by.isEmpty() ? "匿名" : it.by);
            h.who.setText(time(it.at) + " · 说说");
            if (it.images.isEmpty()) {
                h.pic.setVisibility(View.GONE);
                h.pic.setImageDrawable(null);
                h.pic.setTag(null);
            } else {
                h.pic.setVisibility(View.VISIBLE);
                h.pic.setImageDrawable(null);
                Pics.load(h.pic, it.images.get(0), 14f);
            }
            h.itemView.setOnClickListener(v -> listener.onMomentClick(it));
            h.itemView.setOnLongClickListener(v -> {
                listener.onMomentLongClick(it);
                return true;
            });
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

    /** 「2026.12.20 · 博主推荐」；时间读不出来就只留后半截。 */
    /** 清单里可能写的是站内相对路径（/images/…），App 里要补成整站地址才加载得出来。 */
    private static String fullAvatar(View v, String avatar) {
        if (avatar == null || avatar.isEmpty()) return "";
        if (!avatar.startsWith("/")) return avatar;
        return Prefs.get(v.getContext()).site() + avatar;
    }

    private static String time(String at) {
        if (at == null || at.length() < 16) return "";
        return at.substring(5, 10).replace('-', '.') + " " + at.substring(11, 16);
    }

    private static String meta(String at, String by) {
        String day = "";
        if (at != null && at.length() >= 10) {
            day = at.substring(0, 10).replace('-', '.');
        }
        String who = by == null || by.isEmpty() ? "" : by + "推荐";
        if (!day.isEmpty() && !who.isEmpty()) return day + " · " + who;
        return day.isEmpty() ? who : day;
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

    static class MomentVH extends RecyclerView.ViewHolder {
        final TextView text;
        final TextView meta;
        final TextView av;
        final TextView name;
        final TextView who;
        final ImageView pic;
        final android.widget.FrameLayout link;

        MomentVH(@NonNull View v) {
            super(v);
            text = v.findViewById(R.id.rm_text);
            meta = v.findViewById(R.id.rm_meta);
            av = v.findViewById(R.id.rm_av);
            name = v.findViewById(R.id.rm_name);
            who = v.findViewById(R.id.rm_who);
            pic = v.findViewById(R.id.rm_pic);
            link = v.findViewById(R.id.rm_link);
        }
    }
}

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

/**
 * 消息页的混合列表：先「评论与回复」，再「私信」，中间用标题行隔开。
 * 两种消息都在这里，底栏的红点也按两边的未读数加起来。
 */
public class MsgFeedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnNotice {
        void open(Comments.Notice n);
    }

    public interface OnConv {
        void open(Comments.DmConv t);
    }

    private static final int TYPE_HEAD = 0;
    private static final int TYPE_NOTICE = 1;
    private static final int TYPE_DM = 2;

    private static class Row {
        String title;
        String count;
        Comments.Notice notice;
        Comments.DmConv conv;
    }

    private final List<Row> rows = new ArrayList<>();
    private final OnNotice onNotice;
    private final OnConv onConv;

    public MsgFeedAdapter(OnNotice n, OnConv c) {
        this.onNotice = n;
        this.onConv = c;
    }

    /** 单栏页面（全部通知）不需要「通知与互动」这种分栏标题，关掉即可 */
    public boolean showHeads = true;

    /** 上次列表的指纹：内容没变就不重绘，20 秒一轮的轮询不再让列表一闪一闪。 */
    private String lastSig = "";

    public void set(List<Comments.Notice> notices, List<Comments.DmConv> convs) {
        java.util.ArrayList<Row> next = new java.util.ArrayList<>();
        if (notices != null && !notices.isEmpty()) {
            if (showHeads) next.add(head("通知与互动", notices.size() + " 条"));
            for (Comments.Notice n : notices) {
                Row r = new Row();
                r.notice = n;
                next.add(r);
            }
        }
        if (convs != null && !convs.isEmpty()) {
            int unread = 0;
            for (Comments.DmConv c : convs) unread += c.unread;
            if (showHeads) next.add(head("私信", unread > 0 ? unread + " 条未读" : convs.size() + " 个会话"));
            for (Comments.DmConv c : convs) {
                Row r = new Row();
                r.conv = c;
                next.add(r);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Row r : next) {
            if (r.notice != null) {
                sb.append('n').append(r.notice.id).append(r.notice.read ? '1' : '0')
                        .append(r.notice.excerpt).append(r.notice.status);
            } else if (r.conv != null) {
                sb.append('c').append(r.conv.uid).append(r.conv.unread)
                        .append(r.conv.at).append(r.conv.last);
            } else {
                sb.append('h').append(r.title).append(r.count);
            }
            sb.append('\n');
        }
        String sig = sb.toString();
        if (sig.equals(lastSig)) return;
        lastSig = sig;
        rows.clear();
        rows.addAll(next);
        notifyDataSetChanged();
    }

    private static Row head(String title, String count) {
        Row r = new Row();
        r.title = title;
        r.count = count;
        return r;
    }

    @Override
    public int getItemViewType(int position) {
        Row r = rows.get(position);
        if (r.notice != null) return TYPE_NOTICE;
        if (r.conv != null) return TYPE_DM;
        return TYPE_HEAD;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_NOTICE) {
            return new NoticeVH(inf.inflate(R.layout.item_notice, parent, false));
        }
        if (viewType == TYPE_DM) {
            return new DmVH(inf.inflate(R.layout.item_dm, parent, false));
        }
        return new HeadVH(inf.inflate(R.layout.item_book_header, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row r = rows.get(position);
        if (holder instanceof HeadVH) {
            HeadVH h = (HeadVH) holder;
            h.title.setText(r.title);
            h.count.setText(r.count);
            return;
        }
        if (holder instanceof NoticeVH) {
            NoticeVH h = (NoticeVH) holder;
            Comments.Notice n = r.notice;
            String who = n.fromName == null || n.fromName.isEmpty() ? "有人" : n.fromName;
            Av.bind(h.avatar, who, "", 14f);
            h.title.setText(n.label());
            h.excerpt.setText(n.excerpt == null ? "" : n.excerpt);
            String page = n.page == null || n.page.isEmpty() ? "" : n.page;
            h.page.setText(page);
            h.page.setVisibility(page.isEmpty() ? View.GONE : View.VISIBLE);
            h.time.setText(fmt(n.createdAt));
            h.dot.setVisibility(n.read ? View.GONE : View.VISIBLE);
            // 历史里看过的淡一点：这一页现在连以前的点赞、审核结果一起列着，得能一眼分出新的
            float a = n.read ? 0.58f : 1f;
            h.title.setAlpha(a);
            h.excerpt.setAlpha(a);
            h.avatar.setAlpha(n.read ? 0.75f : 1f);
            h.itemView.setOnClickListener(v -> {
                if (onNotice != null) onNotice.open(n);
            });
            return;
        }
        DmVH h = (DmVH) holder;
        Comments.DmConv t = r.conv;
        String name = t.name == null || t.name.isEmpty() ? "读者" : t.name;
        Av.bind(h.avatar, name, t.avatar, 15f);
        h.name.setText(name);
        h.last.setText((t.mine ? "我：" : "") + t.last);
        h.time.setText(fmt(t.at));
        if (t.unread > 0) {
            h.badge.setVisibility(View.VISIBLE);
            h.badge.setText(t.unread > 99 ? "99+" : String.valueOf(t.unread));
        } else {
            h.badge.setVisibility(View.GONE);
        }
        h.itemView.setOnClickListener(v -> {
            if (onConv != null) onConv.open(t);
        });
    }

    private String fmt(long t) {
        if (t <= 0) return "";
        Date d = new Date(t);
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        if (day.format(d).equals(day.format(new Date()))) {
            return new SimpleDateFormat("HH:mm", Locale.CHINA).format(d);
        }
        return new SimpleDateFormat("M/d", Locale.CHINA).format(d);
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class HeadVH extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView count;

        HeadVH(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.book_title);
            count = v.findViewById(R.id.book_count);
        }
    }

    static class NoticeVH extends RecyclerView.ViewHolder {
        final TextView avatar;
        final TextView title;
        final TextView excerpt;
        final TextView page;
        final TextView time;
        final TextView dot;

        NoticeVH(@NonNull View v) {
            super(v);
            avatar = v.findViewById(R.id.nt_avatar);
            title = v.findViewById(R.id.nt_title);
            excerpt = v.findViewById(R.id.nt_excerpt);
            page = v.findViewById(R.id.nt_page);
            time = v.findViewById(R.id.nt_time);
            dot = v.findViewById(R.id.nt_dot);
        }
    }

    static class DmVH extends RecyclerView.ViewHolder {
        final TextView avatar;
        final TextView name;
        final TextView last;
        final TextView time;
        final TextView badge;

        DmVH(@NonNull View v) {
            super(v);
            avatar = v.findViewById(R.id.dr_avatar);
            name = v.findViewById(R.id.dr_name);
            last = v.findViewById(R.id.dr_last);
            time = v.findViewById(R.id.dr_time);
            badge = v.findViewById(R.id.dr_badge);
        }
    }
}

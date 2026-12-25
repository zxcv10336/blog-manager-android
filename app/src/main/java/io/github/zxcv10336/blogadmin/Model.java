package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 纯数据模型层：评论、通知、投稿、私信、群组、通话、统计、说说、用户页的全部载体。
 *
 * <p>以前这二十多个类全挤在 {@link Comments}（三千多行的网络门面）里，
 * 改一个字段要在三千行里翻。现在单独成一层，{@code Comments} 继承本类，
 * 所以外部原来写的 {@code Comments.Item}、{@code Comments.Moment} 照旧可用，一行调用都不用改。
 */
public class Model {

    protected Model() {
    }

public static class Item {
    public String id = "";
    public String page = "";
    public String name = "";
    public String email = "";
    public String content = "";
    public long createdAt;
    public boolean pinned;
    public String ip = "";
    public String city = "";
    public String region = "";
    public String country = "";
    public String ua = "";
    public String ref = "";
    public String tz = "";
    public String client = "";
    public String parentId = "";
    public String replyToName = "";
    public String uid = "";
    public String avatar = "";
    public boolean anon;

    public boolean isReply() { return parentId != null && !parentId.isEmpty(); }
}

public static class Friend {
    public String id = "";
    public String url = "";
    public String name = "";
    public String desc = "";
    public String avatar = "";
    public long createdAt = 0;
}

public static class User {
    public String uid = "";
    public String name = "";
    public String email = "";
    public String role = "user";
    public String avatar = "";
    public String bio = "";
    public int comments = 0;
    public long createdAt = 0;
    public long lastLoginAt = 0;
    public String regIp = "";
    public String regCity = "";
    public String regRegion = "";
    public String regCountry = "";
    public String regClient = "";
    public String lastIp = "";
    public String lastCity = "";
    public String lastRegion = "";
    public String lastCountry = "";
    public String lastClient = "";
    public boolean blocked = false;
    public String blockReason = "";
    /** 禁言到期，0 表示没禁言 */
    public long mutedUntil;

    public boolean isAdmin() { return "admin".equals(role); }
    public boolean isEditor() { return "editor".equals(role); }
    public boolean isStaff() { return isAdmin() || isEditor(); }
}

public static class Card {
    public String uid = "";
    public String name = "";
    public String avatar = "";
    public String bio = "";
    public String role = "user";
    public long createdAt;
    public int comments;
    /** 禁言到期时间戳，0 表示没禁言 */
    public long mutedUntil;
    public boolean isAdmin() { return "admin".equals(role); }
    public boolean isEditor() { return "editor".equals(role); }
}

public static class Notice {
    public String id = "";
    public String kind = "comment";
    public String page = "";
    public String commentId = "";
    /** 说说 id / 投稿 id：点通知时用来跳到对应内容 */
    public String mid = "";
    public String submissionId = "";
    public String status = "";
    public String fromName = "";
    public String fromUid = "";
    public String excerpt = "";
    public long createdAt = 0;
    public boolean read = false;

    /** 一条通知在列表里怎么念：评论、回复、说说、点赞、审核结果、关注 */
    public String label() {
        String who = fromName == null || fromName.isEmpty() ? "有人" : fromName;
        switch (kind == null ? "" : kind) {
            case "reply": return who + " 回复了你的评论";
            case "comment": return who + " 评论了文章";
            case "momcomment": return who + " 评论了你的说说";
            case "momreply": return who + " 回复了你的说说评论";
            case "like": return who + " 赞了你的说说";
            case "fav": return who + " 收藏了你的说说";
            case "forward": return who + " 转发了你的说说";
            case "follow": return who + " 关注了你";
            case "review": return "published".equals(status) ? "投稿已通过审核" : "投稿被退回了";
            case "submit": return who + " 投稿给你";
            default: return who + " 有新消息";
        }
    }
}

public static class Submit {
    public String id = "";
    public String uid = "";
    public String name = "";
    public String title = "";
    public String intro = "";
    public String content = "";
    public String status = "pending";
    public String reason = "";
    public String publishedPath = "";
    public long createdAt;
    public long reviewedAt;
    public String kind = "post";
    public String text = "";
    public java.util.List<String> images = new ArrayList<>();
    public long updatedAt;
    public long withdrawnAt;

    public boolean isMoment() { return "moment".equals(kind); }
}

public static final class Snap<T> {
    public List<T> items = new ArrayList<>();
    public int unread = 0;
    public long at = 0L;
}

public static class DmMsg {
    public String id = "";
    public String content = "";
    public long createdAt = 0L;
    public boolean mine;
    /** text / image / file / location */
    public String kind = "text";
    public String fileId = "";
    public String fileName = "";
    public long fileSize = 0L;
    public double lat = 0, lng = 0;
    public String place = "";
    /** 引用卡片：kind = ref 时有效，k 是 post / moment */
    public String refKind = "";
    public String refId = "";
    public String refTitle = "";
    public String refSummary = "";
    public String refCover = "";
    public String refUrl = "";
    public String refAuthor = "";
    public long refAt = 0L;
    /** 随引用一起写的那句话 */
    public String refText = "";
    /** 刚发出去、还没从服务器取回来的本地 data URL，用来立刻显示图片 */
    public String local = "";
    /** 已经画在列表里、还在往服务器送 */
    public boolean pending;
    /** 送失败了，气泡旁边标一句 */
    public boolean failed;
    /** 群消息带上发送者，群里要按人分气泡 */
    public String fromUid = "";
    public String fromName = "";
    /** 群系统消息（谁进群、谁改名）居中显示 */
    public boolean sys;
}

public static class Group {
    public String gid = "";
    public String name = "";
    public String avatar = "";
    public String ownerUid = "";
    public String last = "";
    public String lastFrom = "";
    public String lastKind = "text";
    public int memberCount = 0;
    public int unread = 0;
    public boolean isOwner = false;
    public long at = 0L;
}

public static class GroupMember {
    public String uid = "";
    public String name = "";
    public String avatar = "";
    public String role = "user";
    public boolean owner = false;
}

public static class GroupInfo {
    public Group group = new Group();
    public final List<GroupMember> members = new ArrayList<>();
}

public static class DmConv {
    public String uid = "";
    public String name = "";
    public String avatar = "";
    public String last = "";
    public long at = 0L;
    public boolean mine;
    public int unread = 0;
}

public static class FileMeta {
    public String name = "";
    public String mime = "";
    public int total = 0;
    public long size = 0L;
    public String data = "";
}

public static class DmPing {
    public String fromUid = "";
    public String fromName = "";
    public String excerpt = "";
    public long createdAt = 0L;
}

public static class CallInfo {
    public String id = "";
    public String from = "";
    public String to = "";
    public String fromName = "";
    public String fromAvatar = "";
    public String state = "ringing";
    public String offer = "";
    public String answer = "";
    public final java.util.List<IceItem> iceF = new ArrayList<>();
    public final java.util.List<IceItem> iceT = new ArrayList<>();
    public long createdAt;
    public long answeredAt;
    public long endedAt;

    public boolean ended() {
        return "ended".equals(state) || "declined".equals(state) || "missed".equals(state);
    }
}

public static class IceItem {
    public String mid = "0";
    public int idx = 0;
    public String sdp = "";

    public IceItem() {
    }

    public IceItem(String mid, int idx, String sdp) {
        this.mid = mid;
        this.idx = idx;
        this.sdp = sdp;
    }
}

public static class TrendDay {
    public String day = "";
    public String label = "";
    public int events;
}

public static class Trend {
    public final java.util.List<TrendDay> days = new ArrayList<>();
    public int limit = 2000;
    public int warn = 1500;
    public int today;
    public int peak;
    public int avg;
    public boolean over;
    public boolean near;
    public String note = "";
}

public static class Moment {
    public String id = "";
    /** 互动都挂在原说说上：转发卡片也带着它。 */
    public String mid = "";
    public String kind = "moment";
    public String text = "";
    public java.util.List<String> images = new ArrayList<>();
    public String uid = "";
    public String name = "";
    public String avatar = "";
    /** 级职：博主 admin / 编辑 editor / 读者 user，头像角标用 */
    public String role = "user";
    public long createdAt;
    public int likes;
    public String vis = "public";
    public int likeCount;
    public int favCount;
    public int commentCount;
    public int forwardCount;
    public boolean myLike;
    public boolean myFav;
    /** 转发时引用的原说说（顺带存一份快照，原贴删了也还看得见说了什么）。 */
    public String srcText = "";
    public String srcName = "";
    public String srcUid = "";
    public long srcAt;
    public final java.util.List<String> srcImages = new ArrayList<>();

    public boolean isForward() { return "forward".equals(kind); }

    static Moment parse(JSONObject o) {
        Moment m = new Moment();
        if (o == null) return m;
        m.id = o.optString("id", "");
        m.mid = o.optString("mid", m.id);
        if (m.mid.isEmpty()) m.mid = m.id;
        m.kind = o.optString("kind", "moment");
        m.text = o.optString("text", "");
        m.uid = o.optString("uid", "");
        m.name = o.optString("name", "");
        m.avatar = o.optString("avatar", "");
        m.role = o.optString("role", "user");
        m.createdAt = o.optLong("createdAt", 0L);
        m.likes = o.optInt("likes", 0);
        m.vis = o.optString("vis", "public");
        m.likeCount = o.optInt("likeCount", m.likes);
        m.favCount = o.optInt("favCount", 0);
        m.commentCount = o.optInt("commentCount", 0);
        m.forwardCount = o.optInt("forwardCount", 0);
        m.myLike = o.optBoolean("myLike", false);
        m.myFav = o.optBoolean("myFav", false);
        JSONArray a = o.optJSONArray("images");
        for (int i = 0; a != null && i < a.length(); i++) {
            String u = a.optString(i, "");
            if (!u.isEmpty()) m.images.add(u);
        }
        JSONObject src = o.optJSONObject("src");
        if (src != null) {
            m.srcText = src.optString("text", "");
            m.srcName = src.optString("name", "");
            m.srcUid = src.optString("uid", "");
            m.srcAt = src.optLong("createdAt", 0L);
            JSONArray sa = src.optJSONArray("images");
            for (int i = 0; sa != null && i < sa.length(); i++) {
                String u = sa.optString(i, "");
                if (!u.isEmpty()) m.srcImages.add(u);
            }
        }
        return m;
    }
}

public static class MomentComment {
    public String id = "";
    public String uid = "";
    public String name = "";
    public String avatar = "";
    public String text = "";
    public String role = "user";
    public long createdAt;
    /** 个人主页「评论」栏用：被评论的那条说说写了什么 */
    public String onText = "";
    public String onName = "";

    static MomentComment parse(JSONObject o) {
        MomentComment c = new MomentComment();
        if (o == null) return c;
        c.id = o.optString("id", "");
        c.uid = o.optString("uid", "");
        c.name = o.optString("name", "");
        c.avatar = o.optString("avatar", "");
        c.role = o.optString("role", "user");
        c.text = o.optString("text", "");
        c.createdAt = o.optLong("createdAt", 0L);
        c.onText = o.optString("onText", "");
        c.onName = o.optString("onName", "");
        return c;
    }
}

public static class MomentPage {
    public java.util.List<Moment> items = new ArrayList<>();
    public int total = 0;
    public boolean hasMore = false;
}

public static class UserPage {
    public Card user = new Card();
    public final java.util.List<Submit> posts = new ArrayList<>();
    public final java.util.List<Moment> moments = new ArrayList<>();
    public final java.util.List<Moment> forwards = new ArrayList<>();
    public final java.util.List<Moment> likes = new ArrayList<>();
    public final java.util.List<Moment> favs = new ArrayList<>();
    public final java.util.List<MomentComment> comments = new ArrayList<>();
    public boolean self;
    /** 这一页是不是我自己（博主看别人时 self=true，但 isMe=false） */
    public boolean isMe;
    public boolean following;
    /** 对方有没有关注我：只他没关注我时按钮写「回关」 */
    public boolean followedBy;
    public boolean mutual;
    /** 关注了多少人 / 被多少人关注 */
    public int followCount;
    public int fansCount;
    public boolean showForwards = true;
    public boolean showLikes = true;
    public boolean showFavs = true;
    public boolean showComments = true;
}

public static class FollowUser {
    public String uid = "";
    public String name = "读者";
    public String avatar = "";
    public String role = "user";
    public String bio = "";
    public long createdAt;
    public boolean self;
    public boolean following;
    public boolean followedBy;
    public boolean mutual;
}

public static class FollowList {
    public String kind = "following";
    public final java.util.List<FollowUser> items = new ArrayList<>();
}

public static class NeedFollow extends Exception {
    public NeedFollow() {
        super("对方还没关注你，互关之后才能继续发消息");
    }
}
}

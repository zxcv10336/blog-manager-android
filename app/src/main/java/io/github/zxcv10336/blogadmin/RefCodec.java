package io.github.zxcv10336.blogadmin;

import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 私信里的引用卡：文章或说说，压成一段 base64 标记跟在正文后面。
 *
 * 为什么要塞进正文而不是新开字段：评论后端有两套（Supabase / CloudBase），
 * 其中一套不在本机源码里，新字段它不认。写进正文，两套后端都当普通文本存，
 * 新旧版本混用也不会报错，只有认这个标记的客户端才把它画成卡片。
 *
 * 标记长这样：[[ref:eyJrIjoicG9zdCIs...]]，解码出来是一小段 JSON。
 */
public final class RefCodec {

    private static final Pattern MARK = Pattern.compile("\\[\\[ref:([A-Za-z0-9+/=]+)]]");

    private RefCodec() {
    }

    /** 单条私信正文上限，后端也是 1000，留 10 个字符的余量。 */
    private static final int LIMIT = 990;

    /** 正文 + 标记。字写太长就先压摘要、再截文字，标记本身一定留在最后。 */
    public static String compose(String text, Comments.DmMsg ref) {
        String mark = mark(ref);
        String head = text == null ? "" : text.trim();
        if (head.isEmpty()) {
            head = ("moment".equals(ref.refKind) ? "【引用说说】" : "【引用文章】") + nz(ref.refTitle);
        }
        int room = LIMIT - mark.length() - 2;
        if (room < 40) {
            // 标记自己就超长（一般是封面地址太长）：去掉封面重来
            mark = mark(withoutCover(ref));
            room = LIMIT - mark.length() - 2;
        }
        if (head.length() > room) {
            head = head.substring(0, Math.max(0, room - 1)) + "…";
        }
        return head + "\n\n" + mark;
    }

    private static String mark(Comments.DmMsg ref) {
        return "[[ref:" + encode(ref) + "]]";
    }

    private static Comments.DmMsg withoutCover(Comments.DmMsg ref) {
        Comments.DmMsg c = new Comments.DmMsg();
        c.refKind = ref.refKind;
        c.refId = ref.refId;
        c.refTitle = ref.refTitle;
        c.refSummary = ref.refSummary;
        c.refAuthor = ref.refAuthor;
        c.refAt = ref.refAt;
        return c;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String cut(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    public static String encode(Comments.DmMsg ref) {
        try {
            JSONObject o = new JSONObject()
                    .put("k", ref.refKind)
                    .put("id", cut(ref.refId, 120))
                    .put("t", cut(ref.refTitle, 40))
                    .put("s", cut(ref.refSummary, 60))
                    .put("c", cut(ref.refCover, 140))
                    .put("a", cut(ref.refAuthor, 12))
                    .put("at", ref.refAt);
            return Base64.encodeToString(o.toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 从正文里摘出引用卡：解出来的字段填进 into，返回剩下的纯文字。
     * 没有标记就原样返回，into 不动。
     */
    public static String strip(String content, Comments.DmMsg into) {
        if (content == null) return "";
        Matcher m = MARK.matcher(content);
        if (!m.find()) return content;
        String plain = content.replace(m.group(), "").trim();
        // 没写别的字时，开头那行「【引用文章】标题」只是给会话列表看的，气泡里不必重复
        if (plain.startsWith("【引用")) {
            int nl = plain.indexOf('\n');
            plain = nl >= 0 ? plain.substring(nl + 1).trim() : "";
        }
        try {
            String json = new String(Base64.decode(m.group(1), Base64.NO_WRAP), StandardCharsets.UTF_8);
            JSONObject o = new JSONObject(json);
            into.kind = "ref";
            into.refKind = o.optString("k", "post");
            into.refId = o.optString("id", "");
            into.refTitle = o.optString("t", "");
            into.refSummary = o.optString("s", "");
            into.refCover = o.optString("c", "");
            into.refAuthor = o.optString("a", "");
            into.refAt = o.optLong("at", 0L);
            into.refText = plain;
            return plain;
        } catch (Exception e) {
            return content;
        }
    }
}

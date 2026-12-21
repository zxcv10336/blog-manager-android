package io.github.zxcv10336.blogadmin;

/**
 * 把站点 feed 里的正文 HTML 折成阅读页能吃的 Markdown。
 * 只处理 Hexo 文章里真正会出现的标签，不追求完整 HTML 解析。
 */
public final class Html2Md {

    private Html2Md() {}

    /** 取纯文本，用于列表摘要和字数统计。 */
    public static String plain(String html, int max) {
        String md = convert(html, "");
        StringBuilder sb = new StringBuilder();
        for (String line : md.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("![") || t.startsWith("```")) continue;
            t = t.replaceAll("^#{1,6}\\s*", "")
                    .replaceAll("^>\\s*", "")
                    .replaceAll("^[-*+]\\s+", "")
                    .replaceAll("\\*\\*(.+?)\\*\\*", "$1")
                    .replaceAll("`(.+?)`", "$1")
                    .replaceAll("\\[(.+?)]\\(.*?\\)", "$1");
            sb.append(t).append(' ');
            if (sb.length() >= max) break;
        }
        String s = sb.toString().trim();
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    public static String convert(String html, String siteBase) {
        if (html == null) return "";
        String s = html;

        // 代码块先摘出来，避免里面的尖括号被当标签处理
        java.util.List<String> codes = new java.util.ArrayList<>();
        java.util.regex.Matcher cm = java.util.regex.Pattern
                .compile("<pre[^>]*>(.*?)</pre>", java.util.regex.Pattern.DOTALL).matcher(s);
        StringBuffer cb = new StringBuffer();
        while (cm.find()) {
            String code = cm.group(1).replaceAll("<[^>]+>", "");
            codes.add(decode(code).trim());
            cm.appendReplacement(cb, "\u0000CODE" + (codes.size() - 1) + "\u0000");
        }
        cm.appendTail(cb);
        s = cb.toString();

        // Hexo 标题旁的 headerlink 锚点先去掉，否则会变成重复一遍的空链接
        s = s.replaceAll("(?i)<a[^>]*headerlink[^>]*>.*?</a>", "");
        // 图片外面裹着链接时（文章里为了「点图存原图」），先把链接壳去掉，只留图片
        s = s.replaceAll("(?is)<a\\b[^>]*>\\s*(<img\\b[^>]*?>)\\s*</a>", "$1");
        // 图片、链接
        s = s.replaceAll("(?i)<img[^>]*?src=[\"']([^\"']+)[\"'][^>]*>", "![]($1)");
        s = s.replaceAll("(?i)<a[^>]*?href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", "[$2]($1)");
        // 空文本链接直接抹掉，正文里没有意义
        s = s.replaceAll("(?<!!)\\[\\]\\([^)]*\\)", "");
        // 标题
        for (int i = 1; i <= 6; i++) {
            StringBuilder hashes = new StringBuilder();
            for (int k = 0; k < i; k++) hashes.append('#');
            s = s.replaceAll("(?i)<h" + i + "[^>]*>(.*?)</h" + i + ">",
                    "\n\n" + hashes + " $1\n\n");
        }
        // 引用
        s = s.replaceAll("(?i)<blockquote[^>]*>(.*?)</blockquote>",
                "\n\n> $1\n\n");
        // 列表
        s = s.replaceAll("(?i)<li[^>]*>", "\n- ");
        // 强调
        s = s.replaceAll("(?i)<(strong|b)>(.*?)</\\1>", "**$2**");
        s = s.replaceAll("(?i)<(em|i)>(.*?)</\\1>", "*$2*");
        s = s.replaceAll("(?i)<code>(.*?)</code>", "`$1`");
        // 段落与换行
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</p>", "\n\n");
        s = s.replaceAll("(?i)<hr[^>]*>", "\n\n---\n\n");
        s = s.replaceAll("(?i)</?(p|div|section|article|span|ul|ol|figure|figcaption|table|thead|tbody|tr|td|th)[^>]*>", "");
        // 视频 / 音频：先把源摘出来占位，别被后面的「去标签」吃掉
        java.util.List<String> medias = new java.util.ArrayList<>();
        java.util.regex.Matcher vm = java.util.regex.Pattern.compile(
                "<(video|audio)\\b[^>]*?(?:\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']"
                        + "|<source[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"'])",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(s);
        StringBuffer vb = new StringBuffer();
        while (vm.find()) {
            String kind = vm.group(1) == null ? "video" : vm.group(1).toLowerCase(java.util.Locale.ROOT);
            String src = vm.group(2) != null ? vm.group(2) : vm.group(3);
            if (src == null) continue;
            if (siteBase != null && !siteBase.isEmpty() && src.startsWith("/")) src = siteBase + src;
            medias.add("<" + kind + " src=\"" + src + "\"></" + kind + ">");
            vm.appendReplacement(vb, "\u0000MED" + (medias.size() - 1) + "\u0000");
        }
        vm.appendTail(vb);
        s = vb.toString();

        // 其余标签一律去掉
        s = s.replaceAll("<[^>]+>", "");
        s = decode(s);

        // 图片相对路径补全成站点绝对地址
        if (siteBase != null && !siteBase.isEmpty()) {
            s = s.replaceAll("!\\[]\\((/[^)]+)\\)", "![](" + siteBase + "$1)");
            s = s.replaceAll("\\]\\((/[^)]+)\\)", "](" + siteBase + "$1)");
        }

        // 代码块回填
        for (int i = 0; i < codes.size(); i++) {
            s = s.replace("\u0000CODE" + i + "\u0000", "\n```\n" + codes.get(i) + "\n```\n");
        }
        // 音视频占位还原
        for (int i = 0; i < medias.size(); i++) {
            s = s.replace("\u0000MED" + i + "\u0000", "\n\n" + medias.get(i) + "\n\n");
        }

        // 收拾空行
        s = s.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n");
        return s.trim();
    }

    private static String decode(String s) {
        return s.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&hellip;", "…")
                .replace("&mdash;", "—")
                .replace("&ldquo;", "“")
                .replace("&rdquo;", "”");
    }
}

package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写作辅助：本机跑的 Markdown 识别与整理，不联网。
 * 三件事——统计结构、一键排版、把 Markdown 画成能读的样子。
 */
public final class Markdown {

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s*(.*)$");
    private static final Pattern ITEM = Pattern.compile("^([-*+])\\s*(?!\\*)(.+)$");
    private static final Pattern QUOTE = Pattern.compile("^>\\s*(.*)$");
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*\\n]{1,120})\\*\\*");
    private static final Pattern CODE = Pattern.compile("`([^`\\n]{1,160})`");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]\\n]{1,80})]\\(([^)\\s]{1,300})\\)");

    private Markdown() {
    }

    // ---------------- 结构统计 ----------------

    public static final class Stats {
        public int words;
        public int paragraphs;
        public int headings;
        public int items;
        public int codes;
        public int minutes;

        public String line() {
            if (words == 0) return "还没开始写";
            StringBuilder sb = new StringBuilder();
            sb.append(words).append(" 字");
            if (paragraphs > 0) sb.append(" · ").append(paragraphs).append(" 段");
            if (headings > 0) sb.append(" · ").append(headings).append(" 个标题");
            if (items > 0) sb.append(" · ").append(items).append(" 条列表");
            if (codes > 0) sb.append(" · ").append(codes).append(" 段代码");
            sb.append(" · 阅读约 ").append(minutes).append(" 分钟");
            return sb.toString();
        }
    }

    public static Stats stats(String md) {
        Stats s = new Stats();
        if (md == null) return s;
        String text = md.replace("\r\n", "\n");
        s.words = text.replaceAll("\\s", "").length();
        s.minutes = Math.max(1, (int) Math.ceil(s.words / 400.0));
        boolean inCode = false;
        for (String raw : text.split("\n", -1)) {
            String t = raw.trim();
            if (t.startsWith("```")) {
                inCode = !inCode;
                if (inCode) s.codes++;
                continue;
            }
            if (inCode) continue;
            if (t.isEmpty()) continue;
            if (HEADING.matcher(t).matches()) {
                s.headings++;
            } else if (ITEM.matcher(t).matches()) {
                s.items++;
            } else {
                s.paragraphs++;
            }
        }
        return s;
    }

    // ---------------- 一键排版 ----------------

    /**
     * 规范标题层级、列表符号、标点与中英文间距，压掉多余空行。
     * 代码块原样保留，行内代码和链接所在行不做标点替换，避免改坏。
     */
    public static String tidy(String src) {
        if (src == null) return "";
        String md = src.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = md.split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean inCode = false;
        boolean prevBlank = true;
        boolean prevItem = false;

        for (String raw : lines) {
            String t = raw.trim();
            boolean fence = t.startsWith("```");
            if (fence) inCode = !inCode;
            if (inCode || fence) {
                out.append(raw).append('\n');
                prevBlank = false;
                prevItem = false;
                continue;
            }
            if (t.isEmpty()) {
                if (!prevBlank) out.append('\n');
                prevBlank = true;
                prevItem = false;
                continue;
            }

            String line = t;
            String prefix = "";
            Matcher h = HEADING.matcher(line);
            Matcher it = ITEM.matcher(line);
            boolean rule = line.matches("^([-*_])\\1{2,}$");
            if (h.matches()) {
                line = h.group(1) + " " + h.group(2).trim();
                if (!prevBlank) out.append('\n');
                prevItem = false;
            } else if (it.matches() && !rule) {
                // 缩进按两个空格算层级，条目符号统一成 -
                prefix = indentOf(raw);
                line = "- " + it.group(2).trim();
                if (!prevBlank && !prevItem) out.append('\n');
                prevItem = true;
            } else if (line.matches("^\\d+\\.\\s*.*")) {
                // 有序列表补一个空格：1.第一步 -> 1. 第一步
                prefix = indentOf(raw);
                line = line.replaceFirst("^(\\d+)\\.\\s*", "$1. ");
                if (!prevBlank && !prevItem) out.append('\n');
                prevItem = true;
            } else {
                prevItem = false;
                if (!rule) line = fixPunct(line);
                line = fixSpacing(line);
            }
            line = line.replaceAll("[ \t]{2,}", " ").trim();
            out.append(prefix).append(line).append('\n');
            prevBlank = false;
        }

        String res = out.toString();
        res = res.replaceAll("\n{3,}", "\n\n");
        return res.trim();
    }

    /** 中文语境里的半角标点改全角；数字小数、URL、行内代码不动。 */
    private static String fixPunct(String s) {
        if (s.contains("`") || s.contains("](") || s.contains("://")) return s;
        char[] a = s.toCharArray();
        for (int i = 0; i < a.length; i++) {
            char c = a[i];
            char rep = 0;
            if (c == ',') rep = '，';
            else if (c == '.') rep = '。';
            else if (c == '?') rep = '？';
            else if (c == '!') rep = '！';
            else if (c == ':') rep = '：';
            else if (c == ';') rep = '；';
            if (rep == 0) continue;
            char prev = i > 0 ? a[i - 1] : 0;
            char next = i + 1 < a.length ? a[i + 1] : 0;
            if (c == '.' && Character.isDigit(prev) && Character.isDigit(next)) continue;
            if (cn(prev) || cn(next)) a[i] = rep;
        }
        return new String(a);
    }

    /** 行首缩进换算成两空格一级，最多三级。 */
    private static String indentOf(String raw) {
        int lead = 0;
        while (lead < raw.length() && (raw.charAt(lead) == ' ' || raw.charAt(lead) == '\t')) lead++;
        int level = Math.min(3, lead / 2);
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < level; k++) sb.append("  ");
        return sb.toString();
    }

    private static boolean cn(char c) {
        return c >= 0x4e00 && c <= 0x9fa5;
    }

    /** 中文和英文、数字之间留一个空格，读起来透气。 */
    private static String fixSpacing(String s) {
        if (s.contains("://")) return s;
        // 只在中英文之间留空，中文和数字之间不硬拆（"第2章" 保持原样）
        String r = s.replaceAll("([\\u4e00-\\u9fa5])([A-Za-z])", "$1 $2");
        r = r.replaceAll("([A-Za-z])([\\u4e00-\\u9fa5])", "$1 $2");
        return r;
    }

    // ---------------- 大纲 ----------------

    /** 从标题行抽一份目录，供长文开篇用。 */
    public static String outline(String md) {
        if (md == null) return "";
        StringBuilder sb = new StringBuilder();
        boolean inCode = false;
        for (String raw : md.replace("\r\n", "\n").split("\n", -1)) {
            String t = raw.trim();
            if (t.startsWith("```")) {
                inCode = !inCode;
                continue;
            }
            if (inCode) continue;
            Matcher h = HEADING.matcher(t);
            if (!h.matches()) continue;
            int level = h.group(1).length();
            String name = h.group(2).trim();
            if (name.isEmpty()) continue;
            for (int i = 1; i < level; i++) sb.append("  ");
            sb.append("- ").append(name).append('\n');
        }
        return sb.toString().trim();
    }

    // ---------------- 编辑区高亮 ----------------

    /**
     * 给 EditText 里的 Markdown 上色：标题变粗变色，引用、列表、代码各有各的样子。
     * 只加 span 不改字，光标不会乱跳。返回处理的行数。
     */
    public static int highlight(Editable e, Context ctx, List<Object> marks) {
        if (e == null) return 0;
        for (Object o : marks) {
            try {
                e.removeSpan(o);
            } catch (Exception ignored) {
            }
        }
        marks.clear();
        String s = e.toString();
        if (s.isEmpty()) return 0;
        if (s.length() > 20000) return 0; // 太长了就别每条都重画

        int brand = Skin.brand(ctx);
        int soft = Skin.inkSoft(ctx);
        int plain = Skin.ink(ctx);
        int codeBg = 0x142B3A55;

        int lines = 0;
        int i = 0;
        boolean inCode = false;
        while (i <= s.length()) {
            int nl = s.indexOf('\n', i);
            int end = nl < 0 ? s.length() : nl;
            String line = s.substring(i, end);
            String t = line.trim();
            if (t.startsWith("```")) {
                inCode = !inCode;
                mark(e, marks, new ForegroundColorSpan(soft), i, end);
                lines++;
            } else if (inCode) {
                mark(e, marks, new TypefaceSpan("monospace"), i, end);
                mark(e, marks, new BackgroundColorSpan(codeBg), i, end);
                mark(e, marks, new ForegroundColorSpan(plain), i, end);
                lines++;
            } else if (!t.isEmpty()) {
                Matcher h = HEADING.matcher(t);
                Matcher q = QUOTE.matcher(t);
                Matcher it = ITEM.matcher(t);
                if (h.matches()) {
                    int level = h.group(1).length();
                    float scale = 1f + Math.max(0, 4 - level) * 0.07f;
                    mark(e, marks, new StyleSpan(Typeface.BOLD), i, end);
                    mark(e, marks, new RelativeSizeSpan(scale), i, end);
                    mark(e, marks, new ForegroundColorSpan(brand), i, end);
                    lines++;
                } else if (q.matches()) {
                    mark(e, marks, new StyleSpan(Typeface.ITALIC), i, end);
                    mark(e, marks, new ForegroundColorSpan(soft), i, end);
                } else if (it.matches()) {
                    int dot = line.indexOf(it.group(1));
                    if (dot >= 0) mark(e, marks, new ForegroundColorSpan(brand), i + dot, i + dot + 1);
                }
            }
            if (nl < 0) break;
            i = nl + 1;
        }

        Matcher b = BOLD.matcher(s);
        while (b.find()) {
            mark(e, marks, new StyleSpan(Typeface.BOLD), b.start(), b.end());
        }
        Matcher c = CODE.matcher(s);
        while (c.find()) {
            if (c.start() > 0 && s.charAt(c.start() - 1) == '`') continue;
            mark(e, marks, new TypefaceSpan("monospace"), c.start(), c.end());
            mark(e, marks, new BackgroundColorSpan(codeBg), c.start(), c.end());
        }
        return lines;
    }

    private static void mark(Editable e, List<Object> marks, Object span, int start, int end) {
        if (start < 0 || end > e.length() || start >= end) return;
        try {
            e.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            marks.add(span);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 预览渲染 ----------------

    /** 把 Markdown 画成能直接读的富文本，供预览弹窗用。 */
    public static CharSequence render(String md, Context ctx) {
        if (md == null) return "";
        int cBrand = Skin.brand(ctx);
        int cInk = Skin.ink(ctx);
        int cSoft = Skin.inkSoft(ctx);

        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean inCode = false;
        boolean prevEmpty = true;
        String[] lines = md.replace("\r\n", "\n").split("\n", -1);

        for (String raw : lines) {
            String t = raw.trim();
            if (t.startsWith("```")) {
                inCode = !inCode;
                continue;
            }
            if (inCode) {
                int st = out.length();
                out.append(raw.trim()).append('\n');
                out.setSpan(new TypefaceSpan("monospace"), st, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(0x142B3A55), st, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(cSoft), st, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                prevEmpty = false;
                continue;
            }
            if (t.isEmpty()) {
                if (!prevEmpty && out.length() > 0) out.append('\n');
                prevEmpty = true;
                continue;
            }

            Matcher h = HEADING.matcher(t);
            Matcher q = QUOTE.matcher(t);
            Matcher it = ITEM.matcher(t);

            if (h.matches()) {
                int level = h.group(1).length();
                float scale = level == 1 ? 1.5f : level == 2 ? 1.3f : level == 3 ? 1.15f : 1.05f;
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
                int st = out.length();
                out.append(h.group(2));
                out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(scale), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(cBrand), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                inline(out, st, out.length());
                out.append('\n');
                prevEmpty = false;
                continue;
            }
            if (it.matches()) {
                int st = out.length();
                out.append("· ");
                out.setSpan(new ForegroundColorSpan(cBrand), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                int bs = out.length();
                out.append(it.group(2));
                inline(out, bs, out.length());
                out.append('\n');
                prevEmpty = false;
                continue;
            }
            if (q.matches()) {
                int st = out.length();
                out.append(q.group(1));
                out.setSpan(new StyleSpan(Typeface.ITALIC), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(cSoft), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                inline(out, st, out.length());
                out.append('\n');
                prevEmpty = false;
                continue;
            }
            int st = out.length();
            out.append(t);
            inline(out, st, out.length());
            out.append('\n');
            prevEmpty = false;
        }
        return out;
    }

    /** 行内处理：加粗、行内代码、链接，只在这段范围内动。 */
    private static void inline(SpannableStringBuilder out, int start, int end) {
        if (end <= start) return;
        String seg = out.subSequence(start, end).toString();
        Matcher b = BOLD.matcher(seg);
        while (b.find()) {
            out.setSpan(new StyleSpan(Typeface.BOLD), start + b.start(), start + b.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        Matcher c = CODE.matcher(seg);
        while (c.find()) {
            out.setSpan(new TypefaceSpan("monospace"), start + c.start(), start + c.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new BackgroundColorSpan(0x142B3A55), start + c.start(), start + c.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        Matcher l = LINK.matcher(seg);
        while (l.find()) {
            out.setSpan(new ForegroundColorSpan(0xFF3F6FA8), start + l.start(), start + l.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    // ---------------- 模板 ----------------

    public static final String[] TEMPLATE_NAMES = {"技术长文", "随笔杂记", "读书笔记"};

    public static String template(int which) {
        if (which == 1) {
            return "# 标题\n\n"
                    + "## 起\n\n"
                    + "先说清楚今天为什么写这一篇，一两句就够。\n\n"
                    + "## 承\n\n"
                    + "把事情的来龙去脉铺开，遇到的人、说的话、当时的天气都可以写。\n\n"
                    + "## 转\n\n"
                    + "写那个让你改变想法的瞬间。\n\n"
                    + "## 合\n\n"
                    + "落到一句能记住的话上，不必总结全文。\n";
        }
        if (which == 2) {
            return "# 书名\n\n"
                    + "> 作者 · 版本 · 读到第几章\n\n"
                    + "## 一句话\n\n"
                    + "这本书想解决的问题是什么。\n\n"
                    + "## 记得住的几处\n\n"
                    + "- 观点一：\n"
                    + "- 观点二：\n"
                    + "- 观点三：\n\n"
                    + "## 和我的关系\n\n"
                    + "它改了我哪些做法或看法。\n\n"
                    + "## 摘抄\n\n"
                    + "> 原句，注明页码。\n";
        }
        return "# 标题\n\n"
                + "## 为什么要写这篇\n\n"
                + "问题是什么，读者看完能拿到什么。\n\n"
                + "## 环境与前提\n\n"
                + "- 版本、平台、相关配置\n\n"
                + "## 步骤\n\n"
                + "1. 第一步\n"
                + "2. 第二步\n"
                + "3. 第三步\n\n"
                + "```\n代码或命令放这里\n```\n\n"
                + "## 踩到的坑\n\n"
                + "报错原文、原因、怎么绕过去。\n\n"
                + "## 小结\n\n"
                + "三句话以内。\n";
    }

    /** 给模板起个顺手的默认标题，省得空着。 */
    public static String templateTitle(int which) {
        if (which == 1) return "今天这一篇";
        if (which == 2) return "读《》";
        return "把这件事写清楚";
    }
}

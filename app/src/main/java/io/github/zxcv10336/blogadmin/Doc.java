package io.github.zxcv10336.blogadmin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** DayOne 风格的 front-matter 读写，足够处理本站的文章头。 */
public final class Doc {
    public final LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
    public String body = "";

    public static Doc parse(String raw) {
        Doc d = new Doc();
        if (raw == null) return d;
        String s = raw.replace("\r\n", "\n").replace("\r", "\n");
        if (!s.startsWith("---")) {
            d.body = s.trim();
            return d;
        }
        String[] lines = s.split("\n", -1);
        int end = -1;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].trim().equals("---")) {
                end = i;
                break;
            }
        }
        if (end < 0) {
            d.body = s;
            return d;
        }
        String lastKey = null;
        for (int i = 1; i < end; i++) {
            String line = lines[i];
            if (line.trim().isEmpty()) continue;
            String t = line.trim();
            if (t.startsWith("- ") && lastKey != null) {
                Object v = d.fields.get(lastKey);
                List<String> list;
                if (v instanceof List) list = (List<String>) v;
                else {
                    list = new ArrayList<>();
                    String old = v == null ? "" : String.valueOf(v).trim();
                    if (!old.isEmpty()) list.add(unquote(old));
                    d.fields.put(lastKey, list);
                }
                list.add(unquote(t.substring(2).trim()));
                continue;
            }
            int idx = line.indexOf(':');
            if (idx <= 0) continue;
            String key = line.substring(0, idx).trim();
            String val = line.substring(idx + 1).trim();
            lastKey = key;
            if (val.startsWith("[") && val.endsWith("]")) {
                List<String> list = new ArrayList<>();
                for (String p : val.substring(1, val.length() - 1).split(",")) {
                    if (!p.trim().isEmpty()) list.add(unquote(p.trim()));
                }
                d.fields.put(key, list);
            } else {
                d.fields.put(key, unquote(val));
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = end + 1; i < lines.length; i++) {
            sb.append(lines[i]);
            if (i < lines.length - 1) sb.append("\n");
        }
        d.body = sb.toString().replaceAll("^\\n+", "");
        return d;
    }

    private static String unquote(String v) {
        if (v.length() >= 2) {
            char a = v.charAt(0), b = v.charAt(v.length() - 1);
            if ((a == '"' && b == '"') || (a == '\'' && b == '\'')) {
                return v.substring(1, v.length() - 1).replace("\\\"", "\"");
            }
        }
        return v;
    }

    private static String escape(String v) {
        String s = String.valueOf(v);
        if (s.contains(": ") || s.contains("#") || s.startsWith("{") || s.startsWith("[")) {
            return "\"" + s.replace("\"", "\\\"") + "\"";
        }
        return s;
    }

    /** date / order / published 这类值必须保持裸值，否则 Hexo 会把日期当字符串。 */
    private static String escapeFor(String key, String v) {
        if ("date".equals(key) || "updated".equals(key) || "order".equals(key)
                || "published".equals(key) || "comments".equals(key) || "permalink".equals(key)) {
            return v;
        }
        return escape(v);
    }

    public String str(String key) {
        Object v = fields.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    public List<String> list(String key) {
        Object v = fields.get(key);
        List<String> out = new ArrayList<>();
        if (v instanceof List) {
            for (Object o : (List<?>) v) out.add(String.valueOf(o));
        } else if (v != null) {
            for (String p : String.valueOf(v).split(",")) {
                if (!p.trim().isEmpty()) out.add(p.trim());
            }
        }
        return out;
    }

    public Doc set(String key, Object value) {
        fields.put(key, value);
        return this;
    }

    public String render() {
        StringBuilder sb = new StringBuilder("---\n");
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            Object v = e.getValue();
            if (v instanceof List) {
                List<?> l = (List<?>) v;
                if (l.isEmpty()) continue;
                sb.append(e.getKey()).append(":\n");
                for (Object o : l) sb.append("  - ").append(escape(String.valueOf(o))).append("\n");
            } else {
                String s = String.valueOf(v);
                if (s.isEmpty()) continue;
                sb.append(e.getKey()).append(": ").append(escapeFor(e.getKey(), s)).append("\n");
            }
        }
        sb.append("---\n\n");
        String b = body == null ? "" : body.trim();
        sb.append(b).append("\n");
        return sb.toString();
    }

    /** 按固定顺序重建：常用字段在前，其余原样带上。 */
    public Doc ordered(String title, String date, String permalink, List<String> tags, String desc) {
        LinkedHashMap<String, Object> old = new LinkedHashMap<>(fields);
        fields.clear();
        if (!title.isEmpty()) fields.put("title", title);
        if (!date.isEmpty()) fields.put("date", date);
        if (!permalink.isEmpty()) fields.put("permalink", permalink);
        if (tags != null && !tags.isEmpty()) fields.put("tags", new ArrayList<>(tags));
        if (desc != null && !desc.isEmpty()) fields.put("description", desc);
        for (Map.Entry<String, Object> e : old.entrySet()) {
            String k = e.getKey();
            if (k.equals("title") || k.equals("date") || k.equals("permalink")
                    || k.equals("tags") || k.equals("description")) continue;
            if (!fields.containsKey(k)) fields.put(k, e.getValue());
        }
        return this;
    }
}

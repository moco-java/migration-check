package demo.migration;

import java.util.List;
import java.util.stream.Collectors;

final class Report {

    static String summary(List<TableResult> results) {
        StringBuilder sb = new StringBuilder();
        for (TableResult r : results) {
            sb.append(r.status()).append("  ").append(r.table).append("：").append(counts(r)).append('\n');
            r.problems.forEach(p -> sb.append("    问题：").append(p).append('\n'));
            if (!r.changedByColumn.isEmpty()) {
                sb.append("    哪些列不同：").append(byColumn(r)).append('\n');
            }
            r.notes.forEach(n -> sb.append("    说明：").append(n).append('\n'));
        }
        long bad = results.stream().filter(r -> !r.same()).count();
        sb.append("共 ").append(results.size()).append(" 张表，").append(bad == 0 ? "没有发现问题" : bad + " 张有问题").append('\n');
        return sb.toString();
    }

    private static String counts(TableResult r) {
        String s = "旧库 " + r.oldRows + " 行，新库 " + r.newRows + " 行";
        s += r.missing > 0 ? "，缺 " + r.missing : "";
        s += r.extra > 0 ? "，多 " + r.extra : "";
        s += r.duplicated > 0 ? "，主键重复 " + r.duplicated : "";
        return s + (r.changed > 0 ? "，内容不同 " + r.changed : "");
    }

    private static String byColumn(TableResult r) {
        return r.changedByColumn.entrySet().stream().map(e -> e.getKey() + " " + e.getValue() + " 行").collect(Collectors.joining("，"));
    }

    static String html(List<TableResult> results) {
        StringBuilder sb = new StringBuilder("""
                <!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8"><title>迁移核对报告</title>
                <meta name="viewport" content="width=device-width,initial-scale=1"><style>
                body{font:15px/1.6 -apple-system,"PingFang SC","Microsoft YaHei",sans-serif;margin:24px auto;max-width:1000px;padding:0 16px;color:#222}
                h1{font-size:22px}h2{font-size:17px;margin:28px 0 4px}small{font-size:13px;font-weight:normal}.ok{color:#15803d}.bad{color:#b91c1c}
                p{margin:2px 0}.n{color:#666}.t{overflow-x:auto;margin-top:8px}table{border-collapse:collapse;width:100%}
                th,td{border-bottom:1px solid #e5e7eb;padding:7px 10px;text-align:left;vertical-align:top}th{background:#f6f7f9;white-space:nowrap}
                </style></head><body><h1>迁移核对报告</h1>
                """);
        long bad = results.stream().filter(r -> !r.same()).count();
        sb.append("<p>共 ").append(results.size()).append(" 张表，").append(bad == 0 ? "没有发现问题" : bad + " 张有问题")
                .append("。每种差异最多列几条样例，总数以每张表的小结为准。报告里有真实数据，别往外发。</p>\n");
        for (TableResult r : results) {
            sb.append("<h2>").append(esc(r.table)).append(" <small class=\"").append(r.notCompared ? "n" : r.same() ? "ok" : "bad").append("\">").append(r.status()).append("</small>")
                    .append("</h2><p>").append(counts(r)).append("</p>");
            r.problems.forEach(p -> sb.append("<p class=\"bad\">").append(esc(p)).append("</p>"));
            if (!r.changedByColumn.isEmpty()) {
                sb.append("<p>哪些列不同：").append(esc(byColumn(r))).append("</p>");
            }
            r.notes.forEach(n -> sb.append("<p class=\"n\">").append(esc(n)).append("</p>"));
            if (!r.samples.isEmpty()) {
                sb.append("<div class=\"t\"><table><tr><th>差异</th><th>主键</th><th>列</th><th>旧库</th><th>新库</th></tr>");
                for (TableResult.Sample s : r.samples) {
                    boolean cell = s.column() != null;
                    sb.append("<tr><td>").append(esc(s.kind())).append("</td><td>").append(esc(s.key())).append("</td><td>")
                            .append(cell ? esc(s.column()) : "").append("</td><td>").append(cell ? esc(show(s.oldValue(), s.newValue())) : "")
                            .append("</td><td>").append(cell ? esc(show(s.newValue(), s.oldValue())) : "").append("</td></tr>\n");
                }
                sb.append("</table></div>\n");
            }
        }
        return sb.append("</body></html>\n").toString();
    }

    /** NULL、空字符串、末尾空格光看是分不清的，都写明白。太长的只截不一样的那一段。 */
    static String show(String v, String other) {
        if (v == null) {
            return "NULL";
        }
        if (v.isEmpty()) {
            return "（空字符串）";
        }
        if (v.length() <= 60) {
            return "「" + v + "」";
        }
        int at = 0;
        while (other != null && at < v.length() && at < other.length() && v.charAt(at) == other.charAt(at)) {
            at++;
        }
        int from = Math.max(0, Math.min(at, v.length()) - 15);
        int to = Math.min(v.length(), from + 60);
        return (from > 0 ? "…" : "") + "「" + v.substring(from, to) + "」" + (to < v.length() ? "…" : "") + "（共 " + v.length() + " 字，第 " + (at + 1) + " 字起不同）";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}

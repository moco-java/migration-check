package demo.migration;

import java.util.List;
import java.util.Objects;

/** 两边都按主键排好序，像合拉链一样往下走。同时只留两行在内存里，表再大也不怕。 */
final class Comparer {

    private final List<String> columns;
    private final List<Integer> keyColumns;
    private final int maxSamples;
    private final TableResult r;

    /** @param keyColumns 主键是 columns 里的第几列，写报告时用 */
    Comparer(TableResult r, List<String> columns, List<Integer> keyColumns, int maxSamples) {
        this.r = r;
        this.columns = columns;
        this.keyColumns = keyColumns;
        this.maxSamples = maxSamples;
    }

    void run(Row.Source oldSource, Row.Source newSource) throws Exception {
        Side oldSide = new Side(oldSource, "旧库");
        Side newSide = new Side(newSource, "新库");
        Row o = oldSide.next();
        Row n = newSide.next();
        while (o != null || n != null) {
            int c = o == null ? 1 : n == null ? -1 : o.compareKey(n);
            if (c < 0) {
                r.missing++;
                sample("新库缺这一行", o, null, null, null);
                o = oldSide.next();
            } else if (c > 0) {
                r.extra++;
                sample("新库多这一行", n, null, null, null);
                n = newSide.next();
            } else {
                compareValues(o, n);
                o = oldSide.next();
                n = newSide.next();
            }
        }
        r.oldRows = oldSide.count;
        r.newRows = newSide.count;
    }

    private void compareValues(Row o, Row n) {
        boolean changed = false;
        for (int i = 0; i < columns.size(); i++) {
            if (!Objects.equals(o.values()[i], n.values()[i])) {
                changed = true;
                r.changedByColumn.merge(columns.get(i), 1L, Long::sum);
                sample("内容不同", o, columns.get(i), o.values()[i], n.values()[i]);
            }
        }
        r.changed += changed ? 1 : 0;
    }

    private void sample(String kind, Row row, String column, String oldValue, String newValue) {
        // 每种差异各留几条，免得一种太多把别的挤没了
        long already = r.samples.stream().filter(s -> s.kind().equals(kind) && Objects.equals(s.column(), column)).count();
        if (already < maxSamples) {
            String key = String.join(" / ", keyColumns.stream().map(i -> row.values()[i]).toList());
            r.samples.add(new TableResult.Sample(kind, key, column, oldValue, newValue));
        }
    }

    /** 边读边检查顺序。顺序一乱，结果就全是错的，所以宁可停下。 */
    private final class Side {
        private final Row.Source source;
        private final String name;
        private Row last;
        private long count;

        Side(Row.Source source, String name) {
            this.source = source;
            this.name = name;
        }

        Row next() throws Exception {
            while (true) {
                Row row = source.next();
                if (row == null) {
                    return null;
                }
                count++;
                int c = last == null ? -1 : last.compareKey(row);
                if (c > 0) {
                    throw new IllegalStateException(r.table + "：" + name + "给出的行没有按主键排好，结果不可信，已停止");
                }
                if (c < 0) {
                    last = row;
                    return row;
                }
                r.duplicated++;
                sample(name + "主键重复", row, null, null, null);
            }
        }
    }
}

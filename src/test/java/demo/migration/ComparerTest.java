package demo.migration;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** 只测配对和比较，不用数据库。 */
class ComparerTest {

    private static Row row(int id, String v) {
        return new Row(new Comparable<?>[]{id}, new String[]{String.valueOf(id), v});
    }

    private static TableResult compare(List<Row> o, List<Row> n, int samples) throws Exception {
        TableResult r = new TableResult("t");
        new Comparer(r, List.of("id", "v"), List.of(0), samples).run(source(o), source(n));
        return r;
    }

    private static Row.Source source(List<Row> rows) {
        Iterator<Row> it = rows.iterator();
        return () -> it.hasNext() ? it.next() : null;
    }

    @Test
    void 缺行_多行_内容不同() throws Exception {
        TableResult r = compare(List.of(row(1, "a"), row(2, "b"), row(3, "c")), List.of(row(2, "x"), row(3, "c"), row(4, "d")), 10);
        assertEquals("1 1 1", r.missing + " " + r.extra + " " + r.changed);
        assertEquals(Map.of("v", 1L), r.changedByColumn);
        assertEquals("3 3", r.oldRows + " " + r.newRows);
        assertFalse(r.same());
    }

    @Test
    void NULL和空字符串不一样_和NULL一样() throws Exception {
        assertEquals(1, compare(List.of(row(1, null)), List.of(row(1, "")), 10).changed);
        assertTrue(compare(List.of(row(1, null)), List.of(row(1, null)), 10).same());
    }

    @Test
    void 顺序乱了就停下() {
        assertThrows(IllegalStateException.class, () -> compare(List.of(row(2, "a"), row(1, "b")), List.of(), 10));
    }

    @Test
    void 样例只留几条_总数照数_每种差异各留各的() throws Exception {
        List<Row> many = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            many.add(row(i, "a"));
        }
        many.add(row(200, "old"));
        TableResult r = compare(many, List.of(row(200, "new")), 3);
        assertEquals(100, r.missing);
        assertEquals(List.of("新库缺这一行", "新库缺这一行", "新库缺这一行", "内容不同"), r.samples.stream().map(TableResult.Sample::kind).toList());
    }

    /** 随机造 3000 对表，换成「全放进内存再逐个找」重算一遍，结果要一样。 */
    @Test
    void 和笨办法算的一致() throws Exception {
        Random rnd = new Random(20261227);
        for (int round = 0; round < 3000; round++) {
            List<Row> o = random(rnd);
            List<Row> n = random(rnd);
            TreeMap<Integer, String> om = new TreeMap<>();
            TreeMap<Integer, String> nm = new TreeMap<>();
            keepFirst(o, om);
            keepFirst(n, nm);
            TableResult r = compare(o, n, 2);
            assertEquals(om.keySet().stream().filter(k -> !nm.containsKey(k)).count(), r.missing);
            assertEquals(nm.keySet().stream().filter(k -> !om.containsKey(k)).count(), r.extra);
            assertEquals(om.keySet().stream().filter(k -> nm.containsKey(k) && !Objects.equals(om.get(k), nm.get(k))).count(), r.changed);
            assertEquals(o.size() - om.size() + n.size() - nm.size(), r.duplicated);
            assertEquals(o.size() + " " + n.size(), r.oldRows + " " + r.newRows);
        }
    }

    /** 主键重复时留第一行。不能用 putIfAbsent，它会把 null 当成没有。 */
    private static void keepFirst(List<Row> rows, Map<Integer, String> into) {
        for (Row x : rows) {
            Integer id = (Integer) x.key()[0];
            if (!into.containsKey(id)) {
                into.put(id, x.values()[1]);
            }
        }
    }

    private static List<Row> random(Random rnd) {
        int[] ids = rnd.ints(rnd.nextInt(8), 0, 8).sorted().toArray();
        return Arrays.stream(ids).mapToObj(id -> row(id, new String[]{null, "", "a"}[rnd.nextInt(3)])).toList();
    }

    @Test
    void 同一个值的不同写法算一样() {
        assertEquals("1.5", Table.normalize("decimal", "1.500"));
        assertEquals("0", Table.normalize("decimal", "0.00"));
        assertEquals("100", Table.normalize("int", "100"));
        assertEquals("2026-12-25 10:00:00", Table.normalize("datetime", "2026-12-25 10:00:00.000"));
        assertEquals("2026-12-25 10:00:00.12", Table.normalize("datetime", "2026-12-25 10:00:00.120"));
        assertEquals("2026-12-25 10:00:00", Table.normalize("datetime", "2026-12-25 10:00:00"));
        assertEquals("1.500", Table.normalize("varchar", "1.500"));
        assertNull(Table.normalize("int", null));
    }

    @Test
    void 数据里的网页代码不会被执行() throws Exception {
        assertFalse(Report.html(List.of(compare(List.of(row(1, "<script>")), List.of(row(1, "x")), 1))).contains("<script>"));
    }

    @Test
    void 长文字只截不同的那一段() {
        String a = "x".repeat(100);
        assertEquals("…「" + "x".repeat(15) + "Y" + "x".repeat(19) + "」（共 100 字，第 66 字起不同）", Report.show("x".repeat(65) + "Y" + "x".repeat(34), a).replaceAll("x{19}x+", "x".repeat(19)));
        assertEquals("「老王 」", Report.show("老王 ", "老王"));
        assertEquals("NULL", Report.show(null, ""));
        assertEquals("（空字符串）", Report.show("", null));
    }
}

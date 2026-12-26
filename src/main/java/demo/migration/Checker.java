package demo.migration;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** 拿两个连接，逐表核对。只读，不改任何数据。 */
final class Checker {

    private final Connection oldDb;
    private final Connection newDb;
    private final int maxSamples;

    Checker(Connection oldDb, Connection newDb, int maxSamples) throws SQLException {
        this.oldDb = oldDb;
        this.newDb = newDb;
        this.maxSamples = maxSamples;
        for (Connection c : List.of(oldDb, newDb)) {
            try (Statement st = c.createStatement()) {
                st.execute("SET time_zone = '+08:00'");   // 两台服务器时区可能不同；用北京时间，timestamp 改成 datetime 也对得上
                st.execute("SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ");
                st.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY");  // 每一边都看同一个时刻的数据
            }
        }
    }

    /** @param only 只核对这些表，空表示全部 @param ignore 表名 → 不比的列 */
    List<TableResult> run(List<String> only, Map<String, Set<String>> ignore) throws Exception {
        Set<String> oldTables = new TreeSet<>(Table.listNames(oldDb));
        Set<String> newTables = new TreeSet<>(Table.listNames(newDb));
        Set<String> all = new TreeSet<>(oldTables);
        all.addAll(newTables);
        for (String t : only) {
            if (!all.contains(t)) {
                throw new IllegalArgumentException("两个库里都没有「" + t + "」这张表，检查一下 tables 的写法");
            }
        }
        for (String t : ignore.keySet()) {
            if (!all.contains(t)) {
                throw new IllegalArgumentException("ignore." + t + "：两个库里都没有这张表");
            }
        }
        List<TableResult> results = new ArrayList<>();
        for (String t : only.isEmpty() ? all : only) {
            results.add(check(t, ignore.getOrDefault(t, Set.of())));
        }
        return results;
    }

    private TableResult check(String name, Set<String> ignore) throws Exception {
        TableResult r = new TableResult(name);
        Table o = Table.load(oldDb, name);
        Table n = Table.load(newDb, name);
        if (n == null) {
            r.problems.add("新库没有这张表");
            r.oldRows = count(oldDb, name);
            return r;
        }
        if (o == null) {
            r.notes.add("旧库没有这张表，是新加的");
            r.notCompared = true;
            r.newRows = count(newDb, name);
            return r;
        }
        for (String col : ignore) {
            if (!o.columns().containsKey(col) && !n.columns().containsKey(col)) {
                throw new IllegalArgumentException("ignore." + name + "：没有「" + col + "」这一列");
            }
        }
        List<String> compare = new ArrayList<>();
        for (Map.Entry<String, Table.Column> e : o.columns().entrySet()) {
            String col = e.getKey();
            Table.Column nc = n.columns().get(col);
            if (ignore.contains(col)) {
                r.notes.add("「" + col + "」按配置没有比");
            } else if (nc == null) {
                r.problems.add("新库少了「" + col + "」这一列");
            } else {
                compare.add(col);
                if (!nc.fullType().equalsIgnoreCase(e.getValue().fullType())) {
                    r.notes.add("「" + col + "」类型变了：" + e.getValue().fullType() + " → " + nc.fullType());
                }
            }
        }
        for (String col : n.columns().keySet()) {
            if (!o.columns().containsKey(col)) {
                r.notes.add("新库多了「" + col + "」这一列，没有比");
            }
        }
        List<String> key = o.primaryKey();
        if (key.isEmpty()) {
            r.problems.add("旧库这张表没有主键，没法逐行配对，只数了行数");
        } else if (!compare.containsAll(key)) {
            r.problems.add("主键（" + String.join("、", key) + "）在新库里不全，或者被设成了不比，只数了行数");
        }
        if (!r.problems.isEmpty() && (key.isEmpty() || !compare.containsAll(key))) {
            r.oldRows = count(oldDb, name);
            r.newRows = count(newDb, name);
            return r;
        }
        if (!n.primaryKey().equals(key)) {
            r.problems.add("新库的主键不一样：旧库是（" + String.join("、", key) + "），新库"
                    + (n.primaryKey().isEmpty() ? "没有主键" : "是（" + String.join("、", n.primaryKey()) + "）"));
        }
        List<Boolean> numeric = key.stream().map(k -> o.columns().get(k).isNumber() && n.columns().get(k).isNumber()).toList();
        try (Table.Reader a = o.open(oldDb, key, numeric, compare); Table.Reader b = n.open(newDb, key, numeric, compare)) {
            new Comparer(r, compare, key.stream().map(compare::indexOf).toList(), maxSamples).run(a, b);
        }
        return r;
    }

    private static long count(Connection c, String table) throws SQLException {
        try (Statement st = c.createStatement(); var rs = st.executeQuery("SELECT COUNT(*) FROM `" + table.replace("`", "``") + "`")) {
            rs.next();
            return rs.getLong(1);
        }
    }
}

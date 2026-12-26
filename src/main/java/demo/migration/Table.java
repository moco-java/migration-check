package demo.migration;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 一张 MySQL 表：有哪些列、主键是什么、怎么按主键顺序一行一行读。列名统一成小写。 */
record Table(String name, Map<String, Column> columns, List<String> primaryKey) {

    private static final Set<String> NUMBER = Set.of("tinyint", "smallint", "mediumint", "int", "bigint", "decimal", "year");
    private static final Set<String> TIME = Set.of("date", "datetime", "timestamp", "time");
    private static final Set<String> BINARY = Set.of("binary", "varbinary", "tinyblob", "blob", "mediumblob", "longblob");

    /** @param fullType 带长度的写法，比如 varchar(20) */
    record Column(String type, String fullType) {
        boolean isNumber() {
            return NUMBER.contains(type);
        }
    }

    /** 表不存在返回 null。 */
    static Table load(Connection c, String table) throws SQLException {
        Map<String, Column> columns = new LinkedHashMap<>();
        for (String[] row : query(c, "SELECT column_name, data_type, column_type FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = ? ORDER BY ordinal_position", 3, table)) {
            columns.put(row[0].toLowerCase(), new Column(row[1].toLowerCase(), row[2]));
        }
        List<String> pk = new ArrayList<>();
        for (String[] row : query(c, "SELECT column_name FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = ? AND index_name = 'PRIMARY' ORDER BY seq_in_index", 1, table)) {
            pk.add(row[0].toLowerCase());
        }
        return columns.isEmpty() ? null : new Table(table, columns, pk);
    }

    static List<String> listNames(Connection c) throws SQLException {
        return query(c, "SELECT table_name FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' ORDER BY table_name", 1).stream().map(r -> r[0]).toList();
    }

    private static List<String[]> query(Connection c, String sql, int width, String... args) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                st.setString(i + 1, args[i]);
            }
            List<String[]> rows = new ArrayList<>();
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    String[] row = new String[width];
                    for (int i = 0; i < width; i++) {
                        row[i] = rs.getString(i + 1);
                    }
                    rows.add(row);
                }
            }
            return rows;
        }
    }

    /** @param numericKey 主键每一列在两边是不是都是数字；两边要用同一种排法 */
    Reader open(Connection c, List<String> key, List<Boolean> numericKey, List<String> compare) throws SQLException {
        List<String> select = new ArrayList<>();
        for (int i = 0; i < key.size(); i++) {
            select.add(numericKey.get(i) ? quote(key.get(i)) : sortable(key.get(i)));
        }
        for (String col : compare) {
            select.add(readable(col));
        }
        List<String> order = new ArrayList<>();
        for (int i = 1; i <= key.size(); i++) {
            order.add(numericKey.get(i - 1) ? quote(key.get(i - 1)) : String.valueOf(i));
        }
        Statement st = c.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
        st.setFetchSize(Integer.MIN_VALUE);   // MySQL 驱动要这么写才会一行一行读，否则整张表先进内存
        ResultSet rs = st.executeQuery("SELECT " + String.join(", ", select) + " FROM " + quote(name)
                + " ORDER BY " + String.join(", ", order));
        return new Reader(st, rs, numericKey, compare.stream().map(x -> columns.get(x).type).toList());
    }

    /**
     * 文字主键按 UTF-8 字节的十六进制来排。两个库的排序规则常常不一样（大小写、重音、末尾空格），
     * 直接 ORDER BY 顺序会对不上。代价是用不上索引，大表会慢一些。
     */
    private String sortable(String col) {
        String q = quote(col);
        return BINARY.contains(columns.get(col).type) ? "HEX(" + q + ")" : "HEX(CONVERT(CAST(" + q + " AS CHAR) USING utf8mb4))";
    }

    private String readable(String col) {
        String q = quote(col);
        String type = columns.get(col).type;
        if (BINARY.contains(type)) {
            return "SHA2(" + q + ", 256)";
        }
        return type.equals("bit") ? q + " + 0" : q;   // 不加的话 bit(64) 的大数会读成负数
    }

    private static String quote(String name) {
        return "`" + name.replace("`", "``") + "`";
    }

    /** 同一个值的不同写法统一一下：1.50 和 1.5、10:00:00 和 10:00:00.000 都算一样。 */
    static String normalize(String type, String v) {
        if (v == null) {
            return null;
        }
        if (NUMBER.contains(type)) {
            BigDecimal d = new BigDecimal(v);
            return d.signum() == 0 ? "0" : d.stripTrailingZeros().toPlainString();
        }
        return TIME.contains(type) && v.contains(".") ? v.replaceAll("\\.?0+$", "") : v;
    }

    static final class Reader implements Row.Source, AutoCloseable {
        private final Statement st;
        private final ResultSet rs;
        private final List<Boolean> numericKey;
        private final List<String> types;

        Reader(Statement st, ResultSet rs, List<Boolean> numericKey, List<String> types) {
            this.st = st;
            this.rs = rs;
            this.numericKey = numericKey;
            this.types = types;
        }

        @Override
        public Row next() throws SQLException {
            if (!rs.next()) {
                return null;
            }
            Comparable<?>[] key = new Comparable<?>[numericKey.size()];
            for (int i = 0; i < key.length; i++) {
                key[i] = numericKey.get(i) ? rs.getBigDecimal(i + 1) : rs.getString(i + 1);
            }
            String[] values = new String[types.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = normalize(types.get(i), rs.getString(key.length + i + 1));
            }
            return new Row(key, values);
        }

        @Override
        public void close() throws SQLException {
            rs.close();
            st.close();
        }
    }
}

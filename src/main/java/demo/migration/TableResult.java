package demo.migration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 一张表的核对结果。 */
final class TableResult {

    /** 一条样例。column 为 null 表示整行缺失、多出或重复。 */
    record Sample(String kind, String key, String column, String oldValue, String newValue) {
    }

    final String table;
    long oldRows;
    long newRows;
    long missing;
    long extra;
    long changed;
    long duplicated;
    final Map<String, Long> changedByColumn = new TreeMap<>();
    final List<Sample> samples = new ArrayList<>();
    /** 要处理的问题，比如少了一列、没有主键。 */
    final List<String> problems = new ArrayList<>();
    /** 只是告诉你一声，比如字段类型变了。 */
    final List<String> notes = new ArrayList<>();

    /** 新库新加的表，没有东西可比。 */
    boolean notCompared;

    TableResult(String table) {
        this.table = table;
    }

    boolean same() {
        return missing + extra + changed + duplicated == 0 && problems.isEmpty();
    }

    String status() {
        return notCompared ? "没比" : same() ? "一致" : "有问题";
    }
}

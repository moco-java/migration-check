package demo.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 连真的 MySQL 跑。先执行 demo/准备数据.sql，再设 DEMO_DB=1；没设就跳过。 */
@EnabledIfEnvironmentVariable(named = "DEMO_DB", matches = "1")
class MySqlTest {

    private static final Map<String, String> ENV = Map.of("OLD_DB_PASSWORD", "demo-only", "NEW_DB_PASSWORD", "demo-only");

    @TempDir
    Path dir;
    private String out;
    private String err;
    private String html;

    private int run(String config, Map<String, String> env) throws Exception {
        Path report = dir.resolve("r.html");
        Files.deleteIfExists(report);
        Files.writeString(dir.resolve("c.properties"), config);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        int code = Main.run(new String[]{dir.resolve("c.properties").toString(), report.toString()}, env,
                new PrintStream(o, true, StandardCharsets.UTF_8), new PrintStream(e, true, StandardCharsets.UTF_8));
        out = o.toString(StandardCharsets.UTF_8);
        err = e.toString(StandardCharsets.UTF_8);
        html = Files.exists(report) ? Files.readString(report) : null;
        return code;
    }

    private static String config(String oldDb, String newDb, String more) {
        String u = "jdbc:mysql://127.0.0.1:3306/";
        return "old.url=" + u + oldDb + "\nold.user=checker\nnew.url=" + u + newDb + "\nnew.user=checker\n" + more;
    }

    @Test
    void 迁坏的地方都查出来() throws Exception {
        assertEquals(1, run(config("shop_old", "shop_new", "ignore.users=updated_at"), ENV), err);
        for (String expect : new String[]{
                "有问题  coupons：旧库 1 行，新库 0 行", "问题：新库没有这张表",
                "没比  feature_flags",
                "有问题  op_log：旧库 2 行，新库 1 行", "旧库这张表没有主键",
                "有问题  order_items：旧库 4 行，新库 5 行，主键重复 1\n", "新库没有主键",
                "有问题  orders：旧库 4 行，新库 4 行，内容不同 1\n", "问题：新库少了「remark」这一列", "哪些列不同：amount 1 行",
                "一致  odd_types：旧库 3 行，新库 3 行\n", "一致  regions",
                "有问题  users：旧库 5 行，新库 5 行，缺 1，多 1，内容不同 3\n",
                "哪些列不同：created_at 1 行，email 1 行，nick 3 行，vip 1 行",
                "共 8 张表，5 张有问题"}) {
            assertTrue(out.contains(expect), "没找到：" + expect + "\n" + out);
        }
        assertTrue(html.contains("<td>3</td><td>vip</td><td>「2」</td><td>「1」</td>"), html);
        assertTrue(html.contains("「阿笠🍉」") && html.contains("（空字符串）") && html.contains("「老王 」"), html);
    }

    @Test
    void 自己和自己比_除了没主键的表都一致() throws Exception {
        assertEquals(1, run(config("shop_old", "shop_old", ""), ENV), err);
        assertTrue(out.contains("共 7 张表，1 张有问题") && out.contains("有问题  op_log"), out);
        assertEquals(0, run(config("shop_old", "shop_old", "tables=users, orders,order_items,regions"), ENV), err);
    }

    @Test
    void 两台服务器时区不同也不误报() throws Exception {
        String newYork = "?sessionVariables=time_zone='-05:00'";
        assertEquals(0, run(config("shop_old" + newYork, "shop_new", "tables=regions"), ENV), out + err);
        assertEquals(0, run(config("shop_old", "shop_old" + newYork, "tables=regions"), ENV), out + err);
    }

    @Test
    void 没跑成就没有报告() throws Exception {
        assertEquals(2, run(config("shop_old", "shop_new", ""), Map.of("OLD_DB_PASSWORD", "x", "NEW_DB_PASSWORD", "x")));
        assertTrue(err.contains("数据库出错"), err);
        assertNull(html);
        assertEquals(2, run(config("shop_old", "shop_new", ""), Map.of()));
        assertTrue(err.contains("OLD_DB_PASSWORD"), err);
    }

    @Test
    void 配置写错会说出来() throws Exception {
        assertEquals(2, run(config("shop_old", "shop_new", "tables=userz"), ENV));
        assertTrue(err.contains("「userz」"), err);
        assertEquals(2, run(config("shop_old", "shop_new", "ignore.users=updatedat"), ENV));
        assertTrue(err.contains("「updatedat」"), err);
        assertEquals(2, run(config("shop_old", "shop_new", "table=users"), ENV));
        assertTrue(err.contains("不认识「table」"), err);
    }
}

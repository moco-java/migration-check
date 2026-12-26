package demo.migration;

import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

public final class Main {

    private static final Set<String> KEYS = Set.of("old.url", "old.user", "new.url", "new.user", "tables", "samples");

    public static void main(String[] args) {
        System.exit(run(args, System.getenv(), new PrintStream(System.out, true, StandardCharsets.UTF_8), new PrintStream(System.err, true, StandardCharsets.UTF_8)));
    }

    /** 退出码：0 全部一致，1 有问题，2 没跑成（没有结论）。 */
    static int run(String[] args, Map<String, String> env, PrintStream out, PrintStream err) {
        if (args.length != 2) {
            err.println("用法：OLD_DB_PASSWORD=… NEW_DB_PASSWORD=… java -jar migration-check.jar 配置文件 报告.html");
            return 2;
        }
        try {
            Properties p = new Properties();
            try (Reader in = Files.newBufferedReader(Path.of(args[0]))) {
                p.load(in);
            }
            Map<String, Set<String>> ignore = new HashMap<>();
            for (String k : p.stringPropertyNames()) {
                if (k.startsWith("ignore.")) {
                    ignore.put(k.substring(7), new LinkedHashSet<>(split(p.getProperty(k).toLowerCase())));
                } else if (!KEYS.contains(k)) {
                    throw new IllegalArgumentException("配置里不认识「" + k + "」");
                }
            }
            int samples = Integer.parseInt(p.getProperty("samples", "10").strip());
            try (Connection o = connect(p, "old", env); Connection n = connect(p, "new", env)) {
                List<TableResult> results = new Checker(o, n, samples).run(split(p.getProperty("tables", "")), ignore);
                Files.writeString(Path.of(args[1]), Report.html(results));
                out.print(Report.summary(results));
                out.println("报告：" + args[1]);
                return results.stream().allMatch(TableResult::same) ? 0 : 1;
            }
        } catch (IOException e) {
            err.println("文件打不开：" + e);
        } catch (SQLException e) {
            err.println("数据库出错，没有核对完：" + e.getMessage());
        } catch (Exception e) {
            err.println("没有核对完：" + e.getMessage());
        }
        return 2;
    }

    private static Connection connect(Properties p, String side, Map<String, String> env) throws SQLException {
        String url = p.getProperty(side + ".url");
        String user = p.getProperty(side + ".user");
        String password = env.get(side.toUpperCase() + "_DB_PASSWORD");
        if (url == null || user == null || password == null) {
            throw new IllegalArgumentException("要在配置里写 " + side + ".url 和 " + side + ".user，密码放环境变量 " + side.toUpperCase() + "_DB_PASSWORD");
        }
        Properties c = new Properties();
        c.setProperty("user", user);
        c.setProperty("password", password);
        c.setProperty("yearIsDateType", "false");   // 不然年份 2026 会被读成 2026-01-01
        return DriverManager.getConnection(url, c);
    }

    private static List<String> split(String s) {
        return Arrays.stream(s.split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList();
    }
}

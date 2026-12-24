package com.getjobs.application.init;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据库自动初始化：全新克隆（db/getjobs.db 不存在）或缺表时，
 * 启动时自动建齐全部表，并写入必要种子数据（config 键、各平台下拉选项字典），
 * 不再要求用户手动下载模板库。
 * <p>
 * 对已有数据库是无操作：建表全部 IF NOT EXISTS，config 只补缺失的键，
 * 选项字典只在对应表为空时写入，绝不覆盖用户已有数据。
 * 必须排在 {@link DefaultPageConfigInitializer} 之前运行。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class DatabaseInitializer implements CommandLineRunner {

    /** config 表的必要键：值一律为空/关闭，密钥类配置由用户自己在页面上填。 */
    private static final List<String[]> CONFIG_SEEDS = List.of(
            new String[]{"BASE_URL", "", "string", "ai", "AI 接口地址，填任意兼容 OpenAI 格式的 base url"},
            new String[]{"API_KEY", "", "string", "ai", "AI 接口密钥"},
            new String[]{"MODEL", "", "string", "ai", "使用的模型名称，例如 gpt-5-nano"},
            new String[]{"HOOK_URL", "", "string", "bot", "企业微信机器人 webhook 地址，留空则不推送"},
            new String[]{"BOT_IS_SEND", "false", "boolean", "bot", "是否启用企业微信推送，true/1 为启用"});

    /** 老版本数据库可能缺的后加列：表 -> 列名 -> 列定义，缺了就 ALTER 补上。 */
    private static final Map<String, Map<String, String>> EXTRA_COLUMNS = Map.of(
            "boss_config", Map.of(
                    "allow_repeat_chat", "INTEGER NOT NULL DEFAULT 0",
                    "repeat_chat_messages", "TEXT"),
            "boss_option", Map.of("sort_order", "INTEGER"),
            "liepin_option", Map.of("sort_order", "INTEGER"));

    private static final Set<String> OPTION_TABLES =
            Set.of("boss_option", "liepin_option", "job51_option", "zhilian_option");

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void run(String... args) throws Exception {
        createTables();
        ensureExtraColumns();
        seedConfigKeys();
        seedOptions();
    }

    private void createTables() throws IOException {
        String schema;
        try (var input = new ClassPathResource("schema.sql").getInputStream()) {
            schema = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String statement : schema.split(";")) {
            String sql = statement.strip();
            // 去掉纯注释片段，剩下的才是真正的 DDL
            String ddl = sql.lines()
                    .filter(line -> !line.strip().startsWith("--"))
                    .reduce("", (a, b) -> a + "\n" + b)
                    .strip();
            if (!ddl.isEmpty()) {
                jdbc.execute(ddl);
            }
        }
        log.info("数据库表结构已确认（缺失的表已自动创建）");
    }

    private void ensureExtraColumns() {
        EXTRA_COLUMNS.forEach((table, columns) -> {
            Set<String> existing = Set.copyOf(jdbc.query("PRAGMA table_info(" + table + ")",
                    (rs, index) -> rs.getString("name")));
            columns.forEach((column, definition) -> {
                if (!existing.contains(column)) {
                    jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
                    log.info("已为老数据库补列 {}.{}", table, column);
                }
            });
        });
    }

    private void seedConfigKeys() {
        for (String[] seed : CONFIG_SEEDS) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM config WHERE config_key = ?", Integer.class, seed[0]);
            if (count == null || count == 0) {
                jdbc.update("INSERT INTO config (config_key, config_value, config_type, category, description)"
                        + " VALUES (?, ?, ?, ?, ?)", seed[0], seed[1], seed[2], seed[3], seed[4]);
                log.info("已补齐缺失的配置键: {}", seed[0]);
            }
        }
    }

    private void seedOptions() throws IOException {
        Map<String, List<Map<String, Object>>> options;
        try (var input = new ClassPathResource("defaults/option-data.json").getInputStream()) {
            options = objectMapper.readValue(input, new TypeReference<>() {});
        }
        for (var entry : options.entrySet()) {
            String table = entry.getKey();
            if (!OPTION_TABLES.contains(table)) {
                throw new IllegalStateException("选项字典包含未知表: " + table);
            }
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            if (count != null && count > 0) {
                continue; // 已有字典数据（模板库/用户维护），不覆盖
            }
            jdbc.batchUpdate("INSERT INTO " + table + " (type, name, code, sort_order) VALUES (?, ?, ?, ?)",
                    entry.getValue().stream()
                            .map(row -> new Object[]{row.get("type"), row.get("name"),
                                    row.get("code"), row.get("sort_order")})
                            .toList());
            log.info("已写入 {} 选项字典种子 {} 条", table, entry.getValue().size());
        }
    }

    /**
     * 数据源初始化之前先把数据库文件的父目录建好。
     * 全新克隆时 db/ 目录不存在，SQLite 打不开文件，Hikari 会直接让应用启动失败，
     * 所以这一步必须在 Spring 容器启动前（main 里）做。
     *
     * @param jdbcUrl 形如 jdbc:sqlite:./db/getjobs.db；内存库或非 sqlite 直接跳过
     */
    public static void ensureDatabaseDirectory(String jdbcUrl) {
        if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:sqlite:")) {
            return;
        }
        String path = jdbcUrl.substring("jdbc:sqlite:".length());
        int queryStart = path.indexOf('?');
        if (queryStart >= 0) {
            path = path.substring(0, queryStart);
        }
        if (path.isBlank() || path.contains(":memory:")) {
            return;
        }
        Path parent = Paths.get(path).toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new IllegalStateException("无法创建数据库目录: " + parent, e);
            }
        }
    }
}

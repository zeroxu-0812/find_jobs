package com.getjobs.application.init;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseInitializerTest {
    @TempDir Path directory;
    private JdbcTemplate jdbc;
    private DatabaseInitializer initializer;

    @BeforeEach
    void setup() {
        SQLiteDataSource source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite:" + directory.resolve("fresh.db"));
        jdbc = new JdbcTemplate(source);
        initializer = new DatabaseInitializer(jdbc, new ObjectMapper());
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void createsAllTablesAndSeedsOnFreshDatabase() throws Exception {
        initializer.run();

        List<String> tables = jdbc.queryForList(
                "SELECT name FROM sqlite_master WHERE type='table'", String.class);
        for (String table : List.of("ai", "boss_blacklist", "boss_config", "boss_data",
                "boss_industry", "boss_option", "config", "cookie", "job51_config", "job51_data",
                "job51_option", "liepin_config", "liepin_data", "liepin_option",
                "zhilian_config", "zhilian_data", "zhilian_option")) {
            assertTrue(tables.contains(table), "缺表: " + table);
        }
        // config 必要键齐全且默认关闭推送、密钥为空
        assertEquals(5, count("SELECT COUNT(*) FROM config"));
        assertEquals("false", jdbc.queryForObject(
                "SELECT config_value FROM config WHERE config_key='BOT_IS_SEND'", String.class));
        assertEquals("", jdbc.queryForObject(
                "SELECT config_value FROM config WHERE config_key='API_KEY'", String.class));
        // 选项字典种子已写入
        assertTrue(count("SELECT COUNT(*) FROM boss_option") > 100);
        assertTrue(count("SELECT COUNT(*) FROM liepin_option") > 0);
        assertTrue(count("SELECT COUNT(*) FROM job51_option") > 0);
        assertTrue(count("SELECT COUNT(*) FROM zhilian_option") > 0);
    }

    @Test
    void rerunDoesNotDuplicateSeedsOrOverwriteUserData() throws Exception {
        initializer.run();
        int bossOptions = count("SELECT COUNT(*) FROM boss_option");
        jdbc.update("UPDATE config SET config_value='user-key' WHERE config_key='API_KEY'");
        jdbc.update("INSERT INTO boss_data (company_name) VALUES ('用户数据')");

        initializer.run();

        assertEquals(5, count("SELECT COUNT(*) FROM config"));
        assertEquals(bossOptions, count("SELECT COUNT(*) FROM boss_option"));
        assertEquals("user-key", jdbc.queryForObject(
                "SELECT config_value FROM config WHERE config_key='API_KEY'", String.class));
        assertEquals(1, count("SELECT COUNT(*) FROM boss_data"));
    }

    @Test
    void recreatesMissingTablesAndAddsMissingColumns() throws Exception {
        initializer.run();
        jdbc.execute("DROP TABLE liepin_data");
        // 模拟老版本 boss_config：没有 allow_repeat_chat / repeat_chat_messages 列
        jdbc.execute("DROP TABLE boss_config");
        jdbc.execute("CREATE TABLE boss_config (id INTEGER PRIMARY KEY, keywords VARCHAR(500))");
        jdbc.update("INSERT INTO boss_config (keywords) VALUES ('用户关键词')");

        initializer.run();

        assertEquals(1, count("SELECT COUNT(*) FROM sqlite_master"
                + " WHERE type='table' AND name='liepin_data'"));
        List<String> columns = jdbc.query("PRAGMA table_info(boss_config)",
                (rs, i) -> rs.getString("name"));
        assertTrue(columns.contains("allow_repeat_chat"));
        assertTrue(columns.contains("repeat_chat_messages"));
        assertEquals("用户关键词", jdbc.queryForObject(
                "SELECT keywords FROM boss_config", String.class));
        assertEquals(0, count("SELECT allow_repeat_chat FROM boss_config"));
    }

    @Test
    void ensureDatabaseDirectoryCreatesParentAndSkipsMemory() {
        Path nested = directory.resolve("a/b/getjobs.db");
        DatabaseInitializer.ensureDatabaseDirectory("jdbc:sqlite:" + nested);
        assertTrue(Files.isDirectory(nested.getParent()));

        // 内存库和非 sqlite 不应抛异常
        DatabaseInitializer.ensureDatabaseDirectory("jdbc:sqlite::memory:");
        DatabaseInitializer.ensureDatabaseDirectory(null);
    }
}

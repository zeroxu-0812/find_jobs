package com.getjobs.application.init;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DefaultPageConfigInitializerTest {
    @TempDir Path directory;
    private JdbcTemplate jdbc;
    private DefaultPageConfigInitializer initializer;

    @BeforeEach
    void setup() throws Exception {
        SQLiteDataSource source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite:" + directory.resolve("test.db"));
        jdbc = new JdbcTemplate(source);
        ObjectMapper mapper = new ObjectMapper();
        // 用真实的自动建表流程搭测试库（全新克隆的实际路径）
        new DatabaseInitializer(jdbc, mapper).run();
        jdbc.update("INSERT INTO cookie (platform, cookie_value) VALUES ('boss', 'existing-session')");
        initializer = new DefaultPageConfigInitializer(jdbc, mapper);
    }

    @Test
    void seedsFreshDatabaseWithoutSessionsAndDoesNotRepeatOnRestart() throws Exception {
        initializer.run();
        // 中性默认：不预置维护者的城市/岗位/技能，会产生外部动作的开关默认关闭
        assertEquals("", jdbc.queryForObject("SELECT city_code FROM boss_config", String.class));
        assertEquals("[]", jdbc.queryForObject("SELECT keywords FROM boss_config", String.class));
        assertEquals("", jdbc.queryForObject("SELECT say_hi FROM boss_config", String.class));
        assertEquals(0, jdbc.queryForObject("SELECT enable_ai FROM boss_config", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT send_img_resume FROM boss_config", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT allow_repeat_chat FROM boss_config", Integer.class));
        assertEquals("", jdbc.queryForObject("SELECT city FROM liepin_config", String.class));
        assertEquals("", jdbc.queryForObject("SELECT introduce FROM ai", String.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM boss_blacklist", Integer.class));
        assertEquals(5, jdbc.queryForObject("SELECT prompt FROM ai", String.class).split("%s", -1).length - 1);
        assertEquals("existing-session", jdbc.queryForObject(
                "SELECT cookie_value FROM cookie WHERE platform='boss'", String.class));
        jdbc.update("UPDATE boss_config SET city_code='用户修改的城市'");
        jdbc.update("DELETE FROM boss_blacklist");
        initializer.run();
        assertEquals("用户修改的城市", jdbc.queryForObject("SELECT city_code FROM boss_config", String.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM boss_blacklist", Integer.class));
    }

    @Test
    void upgradesPreserveExistingSettingsAndEmptyBlacklist() throws Exception {
        jdbc.update("INSERT INTO ai (introduce,prompt) VALUES ('自己的技能','自己的提示词')");
        initializer.run();
        assertEquals("自己的提示词", jdbc.queryForObject("SELECT prompt FROM ai", String.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM boss_config", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM boss_blacklist", Integer.class));
    }
}

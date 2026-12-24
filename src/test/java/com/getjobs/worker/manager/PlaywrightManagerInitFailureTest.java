package com.getjobs.worker.manager;

import com.getjobs.application.config.BrowserProperties;
import com.getjobs.application.service.CookieService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class PlaywrightManagerInitFailureTest {

    @Test
    void browserDefaultsKeepLocalChromeHeadedBehavior() {
        BrowserProperties properties = new BrowserProperties();
        assertTrue(properties.isAutoInit());
        assertEquals("chrome", properties.getChannel());
        assertEquals("", properties.getExecutablePath());
        assertFalse(properties.isHeadless());
        assertTrue(properties.isSandbox());
    }

    @Test
    void initFailureIsReportedClearlyAndLeavesManagerUninitialized(@TempDir Path directory) {
        BrowserProperties properties = new BrowserProperties();
        properties.setExecutablePath(directory.resolve("no-such-chrome").toString());
        properties.setHeadless(true);
        properties.setSandbox(false);
        properties.setUserDataDir(directory.resolve("browser-data").toString());

        PlaywrightManager manager = new PlaywrightManager(mock(CookieService.class), properties);
        RuntimeException failure = assertThrows(RuntimeException.class, manager::init);

        // 错误要可操作：说明管理页面不受影响，并给出配置入口
        assertTrue(failure.getMessage().contains("管理页面和接口不受影响"), failure.getMessage());
        assertTrue(failure.getMessage().contains("BROWSER_EXECUTABLE_PATH"), failure.getMessage());
        assertFalse(manager.isInitialized());
        assertNotNull(manager.getLastInitError());
        manager.destroy();
    }
}

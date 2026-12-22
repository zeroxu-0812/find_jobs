package com.getjobs.worker.service;

import com.getjobs.application.service.ConfigService;
import com.getjobs.worker.boss.Boss;
import com.getjobs.worker.boss.BossConfig;
import com.getjobs.worker.dto.JobProgressMessage;
import com.getjobs.worker.manager.PlaywrightManager;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BossJobServiceTest {
    private final PlaywrightManager manager = mock(PlaywrightManager.class);
    private final ConfigService configs = mock(ConfigService.class);
    private final Boss boss = mock(Boss.class);
    private final AtomicReference<Boss.ProgressCallback> callback = new AtomicReference<>();
    private final List<JobProgressMessage> messages = new ArrayList<>();
    private BossJobService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<Boss> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(boss);
        service = new BossJobService(manager, configs, provider);
        when(manager.getBossPage()).thenReturn(mock(Page.class));
        when(manager.isLoggedIn("boss")).thenReturn(true);
        when(configs.getBossConfig()).thenReturn(new BossConfig());
        doAnswer(invocation -> {
            callback.set(invocation.getArgument(0));
            return null;
        }).when(boss).setProgressCallback(any());
        when(manager.callOnPlaywright(any())).thenAnswer(invocation ->
                ((Callable<?>) invocation.getArgument(0)).call());
    }

    @Test
    void cancellationDuringReadinessDoesNotStartDelivery() {
        doAnswer(invocation -> {
            service.stopDelivery();
            return null;
        }).when(manager).ensureReady();

        service.executeDelivery(messages::add);

        verify(boss, never()).execute();
        assertThat(service.getStatus()).containsEntry("phase", "cancelled");
    }

    @Test
    void retainsStartupFailureAsTerminalReason() {
        doThrow(new IllegalStateException("浏览器连接已断开")).when(manager).ensureReady();

        service.executeDelivery(messages::add);

        assertThat(service.getStatus()).containsEntry("phase", "failed")
                .containsEntry("isRunning", false).containsEntry("messageType", "error");
        assertThat(service.getStatus().get("message").toString()).contains("浏览器连接已断开");
    }

    @Test
    void reportsMissingPageAsFailed() {
        when(manager.getBossPage()).thenReturn(null);

        service.executeDelivery(messages::add);

        assertThat(service.getStatus()).containsEntry("phase", "failed")
                .containsEntry("message", "Boss页面未初始化");
    }

    @Test
    void exposesElapsedTimeAndWaitingWithoutInventingProgress() {
        assertThat(service.getStatus()).containsEntry("phase", "idle")
                .containsEntry("runningSeconds", 0L).containsEntry("idleSeconds", 0L);
        when(boss.execute()).thenAnswer(invocation -> {
            callback.get().accept("等待AI响应", 1, 3);
            long lastUpdate = System.currentTimeMillis() - 45_000;
            ReflectionTestUtils.setField(service, "runningSince", lastUpdate - 10_000);
            ReflectionTestUtils.setField(service, "lastProgressAt", lastUpdate);
            Map<String, Object> status = service.getStatus();
            assertThat((Long) status.get("runningSeconds")).isGreaterThanOrEqualTo(55L);
            assertThat((Long) status.get("idleSeconds")).isGreaterThanOrEqualTo(45L);
            assertThat(status.get("message").toString()).contains("等待AI响应", "等待", "进度");
            assertThat(status).containsEntry("lastProgressAt", lastUpdate)
                    .containsEntry("phase", "running");
            return 0;
        });

        service.executeDelivery(messages::add);

        assertThat(service.getStatus()).containsEntry("phase", "completed");
    }

    @Test
    void remainsStoppingUntilBlockedWorkerActuallyExits() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(boss.execute()).thenAnswer(invocation -> {
            entered.countDown();
            assertThat(release.await(25, TimeUnit.SECONDS)).isTrue();
            return 0;
        });
        Thread worker = new Thread(() -> service.executeDelivery(messages::add));
        worker.start();
        try {
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            service.stopDelivery();
            Thread.sleep(16_000);
            assertThat(service.isRunning()).isTrue();
            assertThat(service.shouldStop()).isTrue();
            assertThat(service.getStatus()).containsEntry("phase", "stopping");
            assertThat(service.getStatus().get("message").toString()).contains("等待");
            verify(manager, never()).resumeBossMonitoring();
        } finally {
            release.countDown();
            worker.join(5_000);
        }
        assertThat(worker.isAlive()).isFalse();
        assertThat(service.getStatus()).containsEntry("isRunning", false)
                .containsEntry("phase", "cancelled").containsEntry("messageType", "warning");
    }

    @Test
    void reservesTaskBeforeBrowserReadiness() {
        doAnswer(invocation -> {
            assertThat(service.isRunning()).isTrue();
            assertThat(service.getStatus()).containsEntry("phase", "running");
            List<JobProgressMessage> rejected = new ArrayList<>();
            service.executeDelivery(rejected::add);
            assertThat(rejected.getFirst().getType()).isEqualTo("warning");
            return null;
        }).when(manager).ensureReady();

        service.executeDelivery(messages::add);

        verify(manager, times(1)).ensureReady();
        assertThat(service.getStatus()).containsEntry("phase", "completed");
    }

    @Test
    void reportsKeywordFailureReasonInsteadOfSuccess() {
        when(boss.execute()).thenAnswer(invocation -> {
            callback.get().accept("关键词[Java]失败已跳过：Conversion = '%'", 0, 0);
            callback.get().accept("本轮结束", null, null);
            return 0;
        });

        service.executeDelivery(messages::add);

        assertThat(messages.getLast().getType()).isEqualTo("error");
        assertThat(messages.getLast().getMessage()).contains("Java", "Conversion", "0个聊天");
        assertThat(service.getStatus()).containsEntry("phase", "failed");
    }

    @Test
    void retainsLatestProgressForPollingAfterCompletion() {
        when(boss.execute()).thenAnswer(invocation -> {
            callback.get().accept("正在处理职位", 2, 5);
            Map<String, Object> status = service.getStatus();
            assertThat(status).containsEntry("message", "正在处理职位")
                    .containsEntry("messageType", "progress")
                    .containsEntry("current", 2).containsEntry("total", 5);
            assertThat((Long) status.get("lastProgressAt")).isPositive();
            return 2;
        });

        service.executeDelivery(messages::add);

        assertThat(service.getStatus()).containsEntry("isRunning", false)
                .containsEntry("messageType", "success")
                .containsEntry("current", 2).containsEntry("total", 5);
        assertThat(service.getStatus().get("message")).isEqualTo(messages.getLast().getMessage());
    }
}

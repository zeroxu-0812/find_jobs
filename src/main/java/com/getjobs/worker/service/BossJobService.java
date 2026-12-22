package com.getjobs.worker.service;

import com.getjobs.application.service.ConfigService;
import com.getjobs.worker.boss.Boss;
import com.getjobs.worker.boss.BossConfig;
import com.getjobs.worker.dto.JobProgressMessage;
import com.getjobs.worker.manager.PlaywrightManager;
import com.microsoft.playwright.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Boss直聘任务服务
 * 管理Boss平台的投递任务执行和状态
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BossJobService implements JobPlatformService {
    private static final String PLATFORM = "boss";

    private final PlaywrightManager playwrightManager;
    private final ConfigService configService;
    private final ObjectProvider<Boss> bossProvider;

    private String message = "尚未开始投递任务";
    private String messageType = "info";
    private long lastProgressAt;
    private Integer current;
    private Integer total;
    private volatile String phase = "idle";

    // 任务运行状态
    private volatile boolean isRunning = false;
    // 停止标志
    private volatile boolean shouldStop = false;
    // 本次任务的开始时间（毫秒），用于判断任务是不是卡死了
    private volatile long runningSince = 0L;

    @Override
    public void executeDelivery(Consumer<JobProgressMessage> callback) {
        synchronized (this) {
            if (isRunning) {
                callback.accept(JobProgressMessage.warning(PLATFORM, "任务已在运行中"));
                return;
            }
            isRunning = true;
            shouldStop = false;
            runningSince = System.currentTimeMillis();
            phase = "running";
            current = null;
            total = null;
        }
        List<String> failures = new ArrayList<>();
        Consumer<JobProgressMessage> progressCallback = update -> {
            synchronized (this) {
                message = update.getMessage();
                messageType = update.getType();
                lastProgressAt = update.getTimestamp();
                if ("error".equals(update.getType())) phase = "failed";
                if (update.getCurrent() != null) current = update.getCurrent();
                if (update.getTotal() != null) total = update.getTotal();
            }
            callback.accept(update);
        };
        try {
            // 浏览器可能已经被关掉（手动关窗口 / Chrome 崩溃），这时各字段仍非空，
            // 但每个操作都会抛 TargetClosedError。先确保浏览器可用，必要时重新拉起。
            progressCallback.accept(JobProgressMessage.info(PLATFORM, "检查浏览器状态..."));
            playwrightManager.ensureReady();
            if (shouldStop) {
                phase = "cancelled";
                progressCallback.accept(JobProgressMessage.warning(PLATFORM, "投递任务已取消，尚未开始投递"));
                return;
            }

            // 获取Boss页面实例
            Page page = playwrightManager.getBossPage();
            if (page == null) {
                progressCallback.accept(JobProgressMessage.error(PLATFORM, "Boss页面未初始化"));
                return;
            }

            // 检查是否已登录
            if (!playwrightManager.isLoggedIn(PLATFORM)) {
                progressCallback.accept(JobProgressMessage.error(PLATFORM, "请先登录Boss直聘"));
                return;
            }

            // 暂停后台登录监控，避免与投递流程并发访问同一Page
            playwrightManager.pauseBossMonitoring();

            // 加载配置（统一从 boss_config 专表读取）
            BossConfig config = configService.getBossConfig();
            progressCallback.accept(JobProgressMessage.info(PLATFORM, "配置加载成功"));

            progressCallback.accept(JobProgressMessage.info(PLATFORM, "开始投递任务..."));

            // 创建Boss实例并执行投递
            Boss.ProgressCallback bossCallback = (message, current, total) -> {
                if (message != null && message.startsWith("关键词[") && message.contains("失败")) {
                    failures.add(message);
                }
                if (current != null && total != null) {
                    progressCallback.accept(JobProgressMessage.progress(PLATFORM, message, current, total));
                } else {
                    progressCallback.accept(JobProgressMessage.info(PLATFORM, message));
                }
            };

            Boss boss = bossProvider.getObject();
            boss.setPage(page);
            boss.setConfig(config);
            boss.setProgressCallback(bossCallback);
            boss.setShouldStopCallback(this::shouldStop);
            boss.prepare();

            // 整个投递流程必须跑在 Playwright 专用线程上。
            // 原来跑在 ForkJoinPool 上，会和 scheduling-1 的登录监控同时操作同一条
            // Playwright 连接，导航被打断报 net::ERR_ABORTED，整个任务直接挂掉。
            int deliveredCount = playwrightManager.callOnPlaywright(boss::execute);

            if (shouldStop) {
                phase = "cancelled";
                progressCallback.accept(JobProgressMessage.warning(PLATFORM,
                        "投递任务已取消，共发起" + deliveredCount + "个聊天"
                                + (failures.isEmpty() ? "" : "；" + String.join("；", failures))));
            } else if (!failures.isEmpty()) {
                phase = "failed";
                progressCallback.accept(JobProgressMessage.error(PLATFORM,
                        "投递任务存在失败，共发起" + deliveredCount + "个聊天；" + String.join("；", failures)));
            } else {
                phase = "completed";
                progressCallback.accept(JobProgressMessage.success(PLATFORM,
                    String.format("投递任务完成，共发起%d个聊天", deliveredCount)));
            }
        } catch (Exception e) {
            log.error("Boss投递任务执行失败", e);
            progressCallback.accept(JobProgressMessage.error(PLATFORM, "投递失败: " + e.getMessage()));
        } finally {
            // 恢复后台登录监控
            try {
                playwrightManager.resumeBossMonitoring();
            } catch (Exception ignored) {}
            synchronized (this) {
                isRunning = false;
                shouldStop = false;
                runningSince = 0L;
            }
        }
    }

    @Override
    public synchronized void stopDelivery() {
        if (!isRunning) {
            return;
        }
        log.info("收到停止Boss投递任务的请求");
        shouldStop = true;
        phase = "stopping";
        message = "已请求停止，等待当前浏览器或AI操作返回后取消任务";
        messageType = "warning";
    }

    /** 任务已经跑了多久（毫秒）；没在跑返回 0 */
    public long runningForMillis() {
        long since = runningSince;
        return since == 0L ? 0L : System.currentTimeMillis() - since;
    }

    @Override
    public synchronized Map<String, Object> getStatus() {
        Map<String, Object> status = new HashMap<>();
        long idleSeconds = isRunning && lastProgressAt > 0
                ? Math.max(0L, System.currentTimeMillis() - lastProgressAt) / 1000 : 0L;
        String displayMessage = message;
        if (isRunning && idleSeconds >= 30) {
            displayMessage += "（已有" + idleSeconds + "秒无新进度，"
                    + (shouldStop ? "等待当前操作返回后取消" : "正在等待浏览器或AI操作返回") + "）";
        }
        status.put("message", displayMessage);
        status.put("runningSeconds", runningForMillis() / 1000);
        status.put("idleSeconds", idleSeconds);
        status.put("phase", phase);
        status.put("messageType", messageType);
        status.put("lastProgressAt", lastProgressAt);
        status.put("current", current);
        status.put("total", total);
        status.put("platform", PLATFORM);
        status.put("isRunning", isRunning);
        status.put("isLoggedIn", playwrightManager.isLoggedIn(PLATFORM));
        return status;
    }

    @Override
    public String getPlatformName() {
        return PLATFORM;
    }

    @Override
    public boolean isRunning() {
        return isRunning;
    }

    /**
     * 检查是否应该停止
     * 供Boss.java调用
     */
    public boolean shouldStop() {
        return shouldStop;
    }

    
}

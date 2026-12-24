package com.getjobs.application.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 浏览器自动化配置（application.yaml 的 browser.*，也可用同名环境变量覆盖，
 * 例如 BROWSER_HEADLESS=true、BROWSER_EXECUTABLE_PATH=/usr/bin/chromium）。
 * 默认值保持原有本地行为：启动时自动初始化、用本机 Chrome、有头模式。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "browser")
public class BrowserProperties {

    /** 启动时是否自动初始化浏览器；false 时等真正启动自动化任务再拉起。 */
    private boolean autoInit = true;

    /** 浏览器 channel，默认本机真实 Chrome；设为空字符串则用 Playwright 自带 Chromium。 */
    private String channel = "chrome";

    /** 浏览器可执行文件路径；设置后优先于 channel。 */
    private String executablePath = "";

    /** 无头模式。默认有头（无头更容易被招聘平台检测），无 DISPLAY 的环境可设为 true。 */
    private boolean headless = false;

    /** Chromium 沙箱。以 root 运行等场景起不来时可设为 false（会多一个自动化特征）。 */
    private boolean sandbox = true;

    /** 持久化浏览器 profile 目录（登录态落在这里），相对路径相对于工作目录。 */
    private String userDataDir = "browser-data";
}

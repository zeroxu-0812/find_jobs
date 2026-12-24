package com.getjobs.worker.manager;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 定位 patchright driver 目录（判定标准：里面有 package/cli.js）。
 * <p>
 * 查找顺序：
 * 1. 工作目录下的 build/patchright-driver（gradle bootRun / IDE 直接跑 main）；
 * 2. 工作目录下的 patchright-driver（用户手动放置）；
 * 3. bootJar 内置的 driver（BOOT-INF/classes/patchright-driver），
 *    首次使用时解压到 ~/.cache/getjobs/patchright-driver。
 * 这样直接 java -jar 也能用上 patchright，不再退回官方 driver-bundle。
 */
@Slf4j
final class PatchrightDriverLocator {

    static final String JAR_ENTRY_PREFIX = "BOOT-INF/classes/patchright-driver/";

    private PatchrightDriverLocator() {
    }

    static boolean isDriverDir(Path dir) {
        return dir != null && Files.isRegularFile(dir.resolve("package").resolve("cli.js"));
    }

    /** 在工作目录附近找现成的 driver 目录，找不到返回 null。 */
    static Path locateLocalDriver(Path projectDir) {
        List<Path> candidates = List.of(
                projectDir.resolve("build").resolve("patchright-driver"),
                projectDir.resolve("patchright-driver"),
                // 从子目录启动时往上找一级
                projectDir.getParent() == null ? projectDir
                        : projectDir.getParent().resolve("build").resolve("patchright-driver"));
        for (Path candidate : candidates) {
            if (isDriverDir(candidate)) {
                return candidate.toAbsolutePath();
            }
        }
        return null;
    }

    /**
     * 从当前运行的 bootJar 里解压内置 driver。
     * 不在 jar 里运行（IDE / bootRun）或 jar 里没打包 driver 时返回 null。
     */
    static Path extractBundledDriver() {
        try {
            var codeSource = PatchrightDriverLocator.class.getProtectionDomain().getCodeSource();
            if (codeSource == null) {
                return null;
            }
            Path location = resolveJarPath(codeSource.getLocation().toString());
            if (location == null || !Files.isRegularFile(location)) {
                return null; // classes 目录，不是 jar
            }
            Path target = Paths.get(System.getProperty("user.home"),
                    ".cache", "getjobs", "patchright-driver");
            return extractFromJar(location, target);
        } catch (Exception e) {
            log.warn("解压内置 patchright driver 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 从 code source URL 里解析出 jar 文件路径。
     * Spring Boot 的 nested jar 格式是 jar:nested:/path/app.jar/!BOOT-INF/classes/!，
     * 普通 jar 是 jar:file:/path/app.jar!/，IDE 运行时是 file:/path/classes/（返回 null）。
     */
    static Path resolveJarPath(String locationUrl) {
        if (locationUrl == null) {
            return null;
        }
        String url = locationUrl;
        if (url.startsWith("jar:")) {
            url = url.substring(4);
        }
        if (url.startsWith("nested:")) {
            url = url.substring("nested:".length());
        }
        int bang = url.indexOf('!');
        if (bang < 0) {
            return null; // 不是 jar 里的类
        }
        url = url.substring(0, bang);
        try {
            return Paths.get(new java.net.URI(url));
        } catch (Exception e) {
            // 路径里有空格等未编码字符时退回字符串处理
            String path = url.startsWith("file:") ? url.substring(5) : url;
            return Paths.get(java.net.URLDecoder.decode(path, java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    /**
     * 把 jar 里 {@link #JAR_ENTRY_PREFIX} 下的文件解压到 targetDir。
     * 已解压且版本一致时直接复用；jar 里没有内置 driver 时返回 null。
     */
    static Path extractFromJar(Path jarPath, Path targetDir) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry versionEntry = jar.getJarEntry(JAR_ENTRY_PREFIX + ".version");
            JarEntry cliEntry = jar.getJarEntry(JAR_ENTRY_PREFIX + "package/cli.js");
            if (cliEntry == null) {
                return null;
            }
            String bundledVersion = versionEntry == null ? ""
                    : new String(jar.getInputStream(versionEntry).readAllBytes()).strip();
            Path marker = targetDir.resolve(".version");
            if (isDriverDir(targetDir) && Files.isRegularFile(marker)
                    && Files.readString(marker).strip().equals(bundledVersion)) {
                return targetDir;
            }
            log.info("正在解压内置 patchright driver 到 {} ...", targetDir);
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith(JAR_ENTRY_PREFIX)) {
                    continue;
                }
                Path destination = targetDir.resolve(name.substring(JAR_ENTRY_PREFIX.length()))
                        .normalize();
                if (!destination.startsWith(targetDir.normalize())) {
                    continue; // 防 zip-slip
                }
                Files.createDirectories(destination.getParent());
                try (InputStream input = jar.getInputStream(entry)) {
                    Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return isDriverDir(targetDir) ? targetDir : null;
    }
}

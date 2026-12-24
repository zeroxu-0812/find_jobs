package com.getjobs.worker.manager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PatchrightDriverLocatorTest {

    private Path makeJar(Path directory, boolean withDriver) throws Exception {
        Path jar = directory.resolve("app.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            if (withDriver) {
                out.putNextEntry(new JarEntry(PatchrightDriverLocator.JAR_ENTRY_PREFIX + ".version"));
                out.write("1.62.1".getBytes());
                out.closeEntry();
                out.putNextEntry(new JarEntry(
                        PatchrightDriverLocator.JAR_ENTRY_PREFIX + "package/cli.js"));
                out.write("// cli".getBytes());
                out.closeEntry();
                out.putNextEntry(new JarEntry(
                        PatchrightDriverLocator.JAR_ENTRY_PREFIX + "package/lib/server.js"));
                out.write("// server".getBytes());
                out.closeEntry();
            } else {
                out.putNextEntry(new JarEntry("BOOT-INF/classes/application.yaml"));
                out.write("x".getBytes());
                out.closeEntry();
            }
        }
        return jar;
    }

    @Test
    void extractsBundledDriverFromJarAndReusesIt(@TempDir Path directory) throws Exception {
        Path jar = makeJar(directory, true);
        Path target = directory.resolve("cache/patchright-driver");

        Path extracted = PatchrightDriverLocator.extractFromJar(jar, target);
        assertEquals(target, extracted);
        assertTrue(Files.isRegularFile(target.resolve("package/cli.js")));
        assertTrue(Files.isRegularFile(target.resolve("package/lib/server.js")));
        assertEquals("1.62.1", Files.readString(target.resolve(".version")));

        // 版本一致时复用已解压目录，不重复解压
        Files.writeString(target.resolve("package/cli.js"), "modified");
        assertEquals(target, PatchrightDriverLocator.extractFromJar(jar, target));
        assertEquals("modified", Files.readString(target.resolve("package/cli.js")));
    }

    @Test
    void returnsNullWhenJarHasNoBundledDriver(@TempDir Path directory) throws Exception {
        Path jar = makeJar(directory, false);
        assertNull(PatchrightDriverLocator.extractFromJar(jar, directory.resolve("cache")));
    }

    @Test
    void resolvesJarPathFromNestedAndPlainJarUrls() {
        assertEquals(Path.of("/tmp/app.jar"), PatchrightDriverLocator.resolveJarPath(
                "jar:nested:/tmp/app.jar/!BOOT-INF/classes/!"));
        assertEquals(Path.of("/tmp/app.jar"), PatchrightDriverLocator.resolveJarPath(
                "jar:file:/tmp/app.jar!/BOOT-INF/classes/"));
        assertNull(PatchrightDriverLocator.resolveJarPath("file:/tmp/classes/"));
    }

    @Test
    void locatesLocalDriverDirectory(@TempDir Path directory) throws Exception {
        assertNull(PatchrightDriverLocator.locateLocalDriver(directory));
        Path driver = directory.resolve("build/patchright-driver");
        Files.createDirectories(driver.resolve("package"));
        Files.writeString(driver.resolve("package/cli.js"), "// cli");
        assertEquals(driver.toAbsolutePath(), PatchrightDriverLocator.locateLocalDriver(directory));
    }
}

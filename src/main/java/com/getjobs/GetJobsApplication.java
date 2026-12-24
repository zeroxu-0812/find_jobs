package com.getjobs;

import com.getjobs.application.init.DatabaseInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * GetJobs应用程序启动类
 * 自动化求职平台的主入口
 *
 * @author GetJobs
 * @version 0.0.1-SNAPSHOT
 */
@SpringBootApplication(scanBasePackages = "com.getjobs")
@EnableScheduling
@EnableAsync
public class GetJobsApplication {
    public static void main(String[] args) {
        // 全新克隆时 db/ 目录不存在，先建好父目录，否则 SQLite 打不开文件、应用起不来。
        // 表结构和种子数据由 DatabaseInitializer 在启动时自动补齐。
        String dbUrl = System.getenv().getOrDefault("DB_URL", "jdbc:sqlite:./db/getjobs.db");
        DatabaseInitializer.ensureDatabaseDirectory(dbUrl);
        SpringApplication.run(GetJobsApplication.class, args);
    }
}
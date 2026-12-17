package com.staffhub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

/**
 * StaffHub 企業內部員工系統後端主啟動類別。
 */
@SpringBootApplication
public class StaffhubBackendApplication {

    /**
     * 啟動 Spring Boot 應用程式，並鎖定 JVM 預設時區為 {@code Asia/Taipei}（對齊 ADR-004）。
     *
     * @param args 命令列啟動參數
     */
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Taipei"));
        SpringApplication.run(StaffhubBackendApplication.class, args);
    }
}

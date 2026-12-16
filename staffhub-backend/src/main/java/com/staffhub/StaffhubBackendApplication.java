package com.staffhub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * StaffHub 企業內部員工系統後端主啟動類別。
 */
@SpringBootApplication
public class StaffhubBackendApplication {

    /**
     * 啟動 Spring Boot 應用程式。
     *
     * @param args 命令列啟動參數
     */
    public static void main(String[] args) {
        SpringApplication.run(StaffhubBackendApplication.class, args);
    }
}

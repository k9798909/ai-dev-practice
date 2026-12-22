package com.staffhub.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * OpenAPI 3 文件組態（僅於 {@code dev} 與 {@code test} Profile 啟用，{@code prod} 環境強制關閉）。
 */
@Configuration
@Profile({"dev", "test"})
public class OpenApiConfig {

    @Bean
    public OpenAPI staffHubOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("StaffHub API")
                        .version("v1")
                        .description("StaffHub 企業內部員工系統 REST API 規格（供開發除錯與前端 sync:api 自動生成型別使用）"));
    }
}

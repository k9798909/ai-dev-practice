package com.staffhub.notification.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 啟用排程以定期發送 SSE 心跳並清理死連線。
 */
@Configuration
@EnableScheduling
public class NotificationSchedulingConfig {}

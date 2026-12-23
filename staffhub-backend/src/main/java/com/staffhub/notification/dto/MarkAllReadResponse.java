package com.staffhub.notification.dto;

/**
 * 全部標記已讀回應 DTO。
 *
 * @param updatedCount 本次實際標記為已讀之筆數
 */
public record MarkAllReadResponse(int updatedCount) {}

package com.staffhub.leave.mapper;

import com.staffhub.leave.dto.LeaveRequestResponse;
import com.staffhub.leave.entity.LeaveRequest;
import com.staffhub.leave.enums.LeaveStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 請假單資料存取介面（對應 {@code mapper/leave/LeaveRequestMapper.xml}）。
 *
 * <p>所有 SQL 一律採 {@code #{param}} 參數綁定，嚴禁字串拼接或 {@code ${param}}。
 */
@Mapper
public interface LeaveRequestMapper {

    /**
     * 新增一筆請假單（成功後自動回填 {@code entity.id}）。
     */
    int insert(LeaveRequest entity);

    /**
     * 依主鍵查詢單筆請假單實體。
     */
    Optional<LeaveRequest> findById(@Param("id") Long id);

    /**
     * 依主鍵查詢含關聯顯示名稱之請假單回應 DTO。
     */
    Optional<LeaveRequestResponse> findResponseById(@Param("id") Long id);

    /**
     * 查詢指定員工於指定日期區間內之有效請假單（{@code PENDING} 或 {@code APPROVED}），供半日層級重疊防呆檢核。
     */
    List<LeaveRequest> findActiveByEmployeeAndDateRange(
            @Param("employeeId") Long employeeId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * 取得交易層級 PostgreSQL Advisory Lock（於當前交易結束自動釋放，用於序列化單號產生與同一員工重疊檢核）。
     */
    void acquireTransactionLock(@Param("lockKey") String lockKey);

    /**
     * 查詢指定單號前綴之目前最大單號（用於產生 {@code LV-YYYYMMDD-0001} 流水號）。
     */
    String findMaxRequestNoByPrefix(@Param("prefix") String prefix);

    /**
     * 透過樂觀鎖原子更新待審核請假單狀態（僅 {@code status = 'PENDING' AND version = #{expectedVersion}} 可更新）。
     */
    int updateStatusWithOptimisticLock(
            @Param("id") Long id,
            @Param("expectedVersion") Integer expectedVersion,
            @Param("targetStatus") LeaveStatus targetStatus,
            @Param("reviewerEmployeeId") Long reviewerEmployeeId,
            @Param("reviewedAt") LocalDateTime reviewedAt,
            @Param("reviewComment") String reviewComment,
            @Param("updatedBy") Long updatedBy);

    /**
     * 依條件與資料範圍分頁查詢請假單清單。
     */
    List<LeaveRequestResponse> findList(
            @Param("employeeId") Long employeeId,
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("excludeEmployeeId") Long excludeEmployeeId,
            @Param("status") LeaveStatus status,
            @Param("leaveType") String leaveType,
            @Param("keyword") String keyword,
            @Param("startDateFrom") LocalDate startDateFrom,
            @Param("endDateTo") LocalDate endDateTo,
            @Param("offset") int offset,
            @Param("limit") int limit);

    /**
     * 查詢與目標日期區間重疊之有效請假單（{@code PENDING} 或 {@code APPROVED}），供 HR 請假月報即時聚合。
     */
    List<LeaveRequest> findOverlappingActiveForReport(
            @Param("rangeStart") LocalDate rangeStart, @Param("rangeEnd") LocalDate rangeEnd);

    /**
     * 依條件與資料範圍統計符合之請假單總筆數。
     */
    long countList(
            @Param("employeeId") Long employeeId,
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("excludeEmployeeId") Long excludeEmployeeId,
            @Param("status") LeaveStatus status,
            @Param("leaveType") String leaveType,
            @Param("keyword") String keyword,
            @Param("startDateFrom") LocalDate startDateFrom,
            @Param("endDateTo") LocalDate endDateTo);
}

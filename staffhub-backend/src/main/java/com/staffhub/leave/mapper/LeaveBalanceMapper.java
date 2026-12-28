package com.staffhub.leave.mapper;

import com.staffhub.leave.dto.LeaveBalanceLogResponse;
import com.staffhub.leave.dto.LeaveBalanceResponse;
import com.staffhub.leave.entity.LeaveBalance;
import com.staffhub.leave.entity.LeaveBalanceLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 假別額度主表與異動流水 MyBatis Mapper。
 */
@Mapper
public interface LeaveBalanceMapper {

    int insert(LeaveBalance balance);

    int insertLog(LeaveBalanceLog log);

    Optional<LeaveBalance> findById(@Param("id") Long id);

    Optional<LeaveBalance> findByEmployeeYearAndType(
            @Param("employeeId") Long employeeId,
            @Param("year") Integer year,
            @Param("leaveType") String leaveType);

    int updateAmountsWithOptimisticLock(
            @Param("id") Long id,
            @Param("expectedVersion") Integer expectedVersion,
            @Param("entitledDays") BigDecimal entitledDays,
            @Param("pendingDays") BigDecimal pendingDays,
            @Param("usedDays") BigDecimal usedDays,
            @Param("updatedBy") Long updatedBy);

    List<LeaveBalanceResponse> findMyBalances(
            @Param("employeeId") Long employeeId,
            @Param("year") Integer year);

    List<LeaveBalanceResponse> findList(
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("year") Integer year,
            @Param("leaveType") String leaveType,
            @Param("keyword") String keyword,
            @Param("offset") long offset,
            @Param("limit") int limit);

    long countList(
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("year") Integer year,
            @Param("leaveType") String leaveType,
            @Param("keyword") String keyword);

    List<LeaveBalanceLogResponse> findLogsByBalanceId(
            @Param("balanceId") Long balanceId,
            @Param("offset") long offset,
            @Param("limit") int limit);

    long countLogsByBalanceId(@Param("balanceId") Long balanceId);

    List<LeaveBalanceLogResponse> findLogsByEmployeeAndYear(
            @Param("employeeId") Long employeeId,
            @Param("year") Integer year,
            @Param("offset") long offset,
            @Param("limit") int limit);

    long countLogsByEmployeeAndYear(
            @Param("employeeId") Long employeeId,
            @Param("year") Integer year);

    Optional<LeaveBalanceResponse> findResponseById(@Param("id") Long id);
}

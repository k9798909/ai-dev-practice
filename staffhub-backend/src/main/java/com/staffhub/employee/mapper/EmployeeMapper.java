package com.staffhub.employee.mapper;

import com.staffhub.auth.dto.AvailableEmployeeOptionResponse;
import com.staffhub.employee.dto.AvailableUserOptionResponse;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 員工主檔資料存取介面（對應 {@code mapper/employee/EmployeeMapper.xml}）。
 *
 * <p>所有 SQL 皆採 {@code #{param}} 綁定參數，並支援依階層 Data Scope 部門集合與本人 ID 進行安全篩選。
 */
@Mapper
public interface EmployeeMapper {

    /**
     * 依主鍵 ID 查詢單一員工實體。
     *
     * @param id 員工主鍵 ID
     * @return 符合的員工實體
     */
    Optional<Employee> findById(@Param("id") Long id);

    /**
     * 依員工編號（大寫正規化後）查詢單一員工實體。
     *
     * @param employeeNo 員工編號
     * @return 符合的員工實體
     */
    Optional<Employee> findByEmployeeNo(@Param("employeeNo") String employeeNo);

    /**
     * 依公司信箱（小寫正規化後）查詢單一員工實體。
     *
     * @param email 公司電子信箱
     * @return 符合的員工實體
     */
    Optional<Employee> findByEmail(@Param("email") String email);

    /**
     * 依綁定之登入帳號 ID 查詢單一員工實體。
     *
     * @param userId 登入帳號主鍵 ID
     * @return 符合的員工實體
     */
    Optional<Employee> findByUserId(@Param("userId") Long userId);

    /**
     * 依主鍵 ID 查詢單一員工詳情（含部門代碼／名稱與登入帳號名稱）。
     *
     * @param id 員工主鍵 ID
     * @return 員工列表／詳情基礎檢視 DTO
     */
    Optional<EmployeeListItemResponse> findDetailById(@Param("id") Long id);

    /**
     * 查詢 HR 請假月報納入統計之員工清單（非離職員工，加上當月有有效請假紀錄之已離職員工），
     * 依 {@code employee_no ASC, id ASC} 穩定排序。
     */
    List<EmployeeListItemResponse> findForLeaveMonthlyReport(
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("keyword") String keyword,
            @Param("extraEmployeeIds") Collection<Long> extraEmployeeIds);

    /**
     * 依條件統計符合範圍之員工總筆數（與 {@link #findPage} 共用相同條件片段）。
     *
     * @param keyword          關鍵字（比對員工編號、姓名、信箱、職稱）
     * @param departmentIds    允許查詢的部門 ID 集合（為空且 {@code restrictByScope} 為 {@code true} 時僅看本人）
     * @param selfEmployeeId   本人穩定員工 ID（範圍查詢時一律包含本人）
     * @param restrictByScope  是否啟用階層 Data Scope 範圍過濾
     * @param employmentStatus 在職狀態篩選條件（選填）
     * @return 總筆數
     */
    long countByFilter(
            @Param("keyword") String keyword,
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("selfEmployeeId") Long selfEmployeeId,
            @Param("restrictByScope") boolean restrictByScope,
            @Param("employmentStatus") EmploymentStatus employmentStatus);

    /**
     * 依條件分頁查詢員工清單（依 {@code employee_no ASC, id ASC} 穩定排序）。
     *
     * @param keyword          關鍵字
     * @param departmentIds    允許查詢的部門 ID 集合
     * @param selfEmployeeId   本人穩定員工 ID
     * @param restrictByScope  是否啟用階層 Data Scope 範圍過濾
     * @param employmentStatus 在職狀態篩選條件（選填）
     * @param limit            每頁筆數
     * @param offset           分頁偏移量
     * @return 員工清單項目 DTO 清單
     */
    List<EmployeeListItemResponse> findPage(
            @Param("keyword") String keyword,
            @Param("departmentIds") Collection<Long> departmentIds,
            @Param("selfEmployeeId") Long selfEmployeeId,
            @Param("restrictByScope") boolean restrictByScope,
            @Param("employmentStatus") EmploymentStatus employmentStatus,
            @Param("limit") int limit,
            @Param("offset") int offset);

    /**
     * 查詢尚未綁定任何員工主檔的登入帳號清單（僅回傳安全欄位，嚴禁暴露 {@code password_hash}）。
     *
     * @return 未綁定帳號下拉選項清單
     */
    List<AvailableUserOptionResponse> findAvailableUsers();

    /**
     * 統計指定組織單位底下狀態為 {@code ACTIVE} 或 {@code ON_LEAVE} 的員工數量（用於停用部門前防呆）。
     *
     * @param departmentId 組織單位主鍵 ID
     * @return 在職或留職停薪員工筆數
     */
    long countActiveOrOnLeaveByDepartmentId(@Param("departmentId") Long departmentId);

    /**
     * 新增一筆員工主檔紀錄（成功後自動回填 {@code employee.id}）。
     *
     * @param employee 待新增之員工實體
     * @return 受影響筆數
     */
    int insert(Employee employee);

    /**
     * 透過樂觀鎖更新員工主檔資料（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param employee 含主鍵、更新欄位、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updateWithOptimisticLock(Employee employee);

    /**
     * 透過樂觀鎖更新員工在職狀態與離職日期（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param employee 含主鍵、目標 {@code employmentStatus}、{@code resignDate}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updateStatusWithOptimisticLock(Employee employee);

    /**
     * 查詢尚未綁定任何系統帳號的員工清單（供系統管理員開通帳號時選填綁定）。
     *
     * @return 未綁定員工安全選項清單
     */
    List<AvailableEmployeeOptionResponse> findAvailableEmployees();

    /**
     * 於員工尚未綁定帳號時原子寫入 {@code user_id}（同時遞增 {@code version} 並留存修改者）。
     *
     * @param employeeId 員工主鍵 ID
     * @param userId     待綁定之帳號主鍵 ID
     * @param updatedBy  操作者帳號 ID
     * @return 受影響筆數（{@code 0} 表示員工不存在或已被其他帳號綁定）
     */
    int bindUserIfUnbound(
            @Param("employeeId") Long employeeId,
            @Param("userId") Long userId,
            @Param("updatedBy") Long updatedBy);
}

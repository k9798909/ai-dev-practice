package com.staffhub.department.mapper;

import com.staffhub.department.dto.DepartmentManagerResponse;
import com.staffhub.department.entity.DepartmentManager;
import com.staffhub.employee.dto.ManagedDepartmentSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 組織單位多主管關聯表資料存取介面（對應 {@code mapper/department/DepartmentManagerMapper.xml}）。
 */
@Mapper
public interface DepartmentManagerMapper {

    /**
     * 查詢指定組織單位所有主管清單（含員工姓名、編號、職稱與在職狀態）。
     *
     * @param departmentId 組織單位主鍵 ID
     * @return 主管清單（正主管優先，再依員工編號升冪）
     */
    List<DepartmentManagerResponse> findManagersByDepartmentId(@Param("departmentId") Long departmentId);

    /**
     * 查詢指定員工擔任主管之所有組織單位摘要清單（用於個人資料與員工詳情）。
     *
     * @param employeeId 員工主鍵 ID
     * @return 管轄組織單位摘要清單
     */
    List<ManagedDepartmentSummary> findManagedDepartmentsByEmployeeId(@Param("employeeId") Long employeeId);

    /**
     * 查詢指定員工擔任主管之所有組織單位 ID（用於階層 Data Scope 計算）。
     *
     * @param employeeId 員工主鍵 ID
     * @return 組織單位 ID 清單
     */
    List<Long> findManagedDepartmentIdsByEmployeeId(@Param("employeeId") Long employeeId);

    /**
     * 查詢指定組織單位目前有效主管之登入帳號 ID（需在職且帳號啟用，供站內通知接收者解析）。
     *
     * @param departmentId 組織單位主鍵 ID
     * @return 有效主管之 {@code users.id} 清單
     */
    List<Long> findActiveManagerUserIdsByDepartmentId(@Param("departmentId") Long departmentId);

    /**
     * 查詢單一組織單位與員工的主管指派關聯。
     *
     * @param departmentId 組織單位主鍵 ID
     * @param employeeId   員工主鍵 ID
     * @return 關聯紀錄，未指派時回傳 {@link Optional#empty()}
     */
    Optional<DepartmentManager> findByDepartmentIdAndEmployeeId(
            @Param("departmentId") Long departmentId, @Param("employeeId") Long employeeId);

    /**
     * 統計指定組織單位目前掛載的主管指派筆數（用於停用部門前防呆）。
     *
     * @param departmentId 組織單位主鍵 ID
     * @return 主管指派筆數
     */
    long countByDepartmentId(@Param("departmentId") Long departmentId);

    /**
     * 新增一筆組織單位主管指派紀錄（成功後自動回填 {@code manager.id}）。
     *
     * @param manager 待新增之主管關聯實體
     * @return 受影響筆數
     */
    int insert(DepartmentManager manager);

    /**
     * 解除指定組織單位的單一主管指派紀錄。
     *
     * @param departmentId 組織單位主鍵 ID
     * @param employeeId   員工主鍵 ID
     * @return 受影響筆數
     */
    int deleteByDepartmentIdAndEmployeeId(
            @Param("departmentId") Long departmentId, @Param("employeeId") Long employeeId);

    /**
     * 刪除指定員工的所有主管指派紀錄（用於員工離職時同交易自動解除，防範幽靈主管）。
     *
     * @param employeeId 員工主鍵 ID
     * @return 受影響筆數
     */
    int deleteByEmployeeId(@Param("employeeId") Long employeeId);
}

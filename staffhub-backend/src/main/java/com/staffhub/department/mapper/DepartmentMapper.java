package com.staffhub.department.mapper;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 組織單位主表資料存取介面（對應 {@code mapper/department/DepartmentMapper.xml}）。
 *
 * <p>依專案 MyBatis 混合折衷派規範，本介面負責 {@code departments} 主表所有 CRUD 與樂觀鎖更新 SQL，
 * 所有參數皆採 {@code #{param}} 綁定。
 */
@Mapper
public interface DepartmentMapper {

    /**
     * 查詢全表所有組織單位（含已停用，依 {@code code ASC, id ASC} 排序）。
     *
     * @return 組織單位平面清單
     */
    List<Department> findAll();

    /**
     * 依業務狀態查詢組織單位（依 {@code code ASC, id ASC} 排序）。
     *
     * @param status 組織狀態
     * @return 符合狀態之組織單位平面清單
     */
    List<Department> findByStatus(@Param("status") DepartmentStatus status);

    /**
     * 依主鍵 ID 查詢單一組織單位。
     *
     * @param id 組織單位主鍵 ID
     * @return 符合的組織單位，查無時回傳 {@link Optional#empty()}
     */
    Optional<Department> findById(@Param("id") Long id);

    /**
     * 依組織代碼（大寫正規化後）查詢單一組織單位。
     *
     * @param code 組織代碼
     * @return 符合的組織單位，查無時回傳 {@link Optional#empty()}
     */
    Optional<Department> findByCode(@Param("code") String code);

    /**
     * 統計指定組織單位底下狀態為 {@code ACTIVE} 的直屬子單位數量（用於停用前防呆）。
     *
     * @param parentId 上層組織單位 ID
     * @return 運作中之直屬子單位筆數
     */
    long countActiveChildrenByParentId(@Param("parentId") Long parentId);

    /**
     * 新增一筆組織單位紀錄（成功後自動回填 {@code department.id}）。
     *
     * @param department 待新增之組織單位實體（須設定 {@code code}、{@code name}、{@code unitType}、{@code parentId}、{@code status}、{@code createdBy}、{@code updatedBy}）
     * @return 受影響筆數
     */
    int insert(Department department);

    /**
     * 透過樂觀鎖更新組織單位之代碼、名稱與上層歸屬（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param department 含目標主鍵、更新欄位、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updateWithOptimisticLock(Department department);

    /**
     * 透過樂觀鎖更新組織單位之業務狀態（同時遞增 {@code version} 並更新 {@code updated_at}／{@code updated_by}）。
     *
     * @param department 含目標主鍵、目標 {@code status}、預期 {@code version} 與 {@code updatedBy} 之實體
     * @return 受影響筆數（{@code 0} 表示樂觀鎖衝突或資料不存在）
     */
    int updateStatusWithOptimisticLock(Department department);
}

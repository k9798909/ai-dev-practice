package com.staffhub.system.mapper;

import com.staffhub.system.entity.SysMenuRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 動態選單樹資料存取介面（對應 {@code mapper/system/MenuMapper.xml}）。
 *
 * <p>所有 SQL 一律採 {@code #{param}} 參數綁定，嚴禁字串拼接或 {@code ${param}}。
 */
@Mapper
public interface MenuMapper {

    /**
     * 查詢全系統所有選單節點（依 {@code sort_order ASC, id ASC} 排序，供組樹與管理端維護）。
     *
     * @return 全部選單節點清單
     */
    List<SysMenuRecord> findAllOrdered();

    /**
     * 查詢所有啟用且顯示中的選單節點（依 {@code sort_order ASC, id ASC} 排序）。
     *
     * @return 啟用且可見之選單節點清單
     */
    List<SysMenuRecord> findEnabledVisibleOrdered();

    /**
     * 依主鍵查詢單筆選單節點。
     *
     * @param id 選單主鍵 ID
     * @return 選單實體，查無時回傳 {@link Optional#empty()}
     */
    Optional<SysMenuRecord> findById(@Param("id") Long id);

    /**
     * 依唯一選單代碼查詢單筆節點（用於唯一性檢核）。
     *
     * @param code 選單代碼
     * @return 選單實體，查無時回傳 {@link Optional#empty()}
     */
    Optional<SysMenuRecord> findByCode(@Param("code") String code);

    /**
     * 統計指定父節點底下的子節點數量（不論啟停狀態，用於刪前防呆與類型切換檢核）。
     *
     * @param parentId 父節點主鍵 ID
     * @return 子節點筆數
     */
    long countByParentId(@Param("parentId") Long parentId);

    /**
     * 新增一筆自訂選單節點（由後端強制 {@code is_system = FALSE}）。
     *
     * @param record 欲寫入之選單實體
     * @return 受影響筆數
     */
    int insert(SysMenuRecord record);

    /**
     * 依主鍵與樂觀鎖版本號更新選單節點內容。
     *
     * @param record 含目標欄位與預期 {@code version} 之實體
     * @return 受影響筆數（為 0 代表版本不符或資料已不存在）
     */
    int updateWithVersion(SysMenuRecord record);

    /**
     * 依主鍵與樂觀鎖版本號更新啟用與顯示狀態。
     *
     * @param id        選單主鍵 ID
     * @param enabled   目標啟用狀態
     * @param visible   目標顯示狀態
     * @param version   預期樂觀鎖版本號
     * @param updatedBy 操作者帳號 ID
     * @return 受影響筆數（為 0 代表版本不符或資料已不存在）
     */
    int updateStatusWithVersion(
            @Param("id") Long id,
            @Param("enabled") boolean enabled,
            @Param("visible") boolean visible,
            @Param("version") int version,
            @Param("updatedBy") Long updatedBy);

    /**
     * 依主鍵刪除自訂選單節點（SQL 層額外加上 {@code is_system = FALSE} 防線）。
     *
     * @param id 選單主鍵 ID
     * @return 受影響筆數
     */
    int deleteNonSystemById(@Param("id") Long id);
}

package com.staffhub.system.mapper;

import com.staffhub.system.entity.SysParamRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 系統參數字典資料存取介面（對應 {@code mapper/system/SysParamMapper.xml}）。
 *
 * <p>所有 SQL 一律採 {@code #{param}} 參數綁定，嚴禁字串拼接或 {@code ${param}}。
 */
@Mapper
public interface SysParamMapper {

    /**
     * 依多個群組代碼查詢啟用中之參數項目（依群組、{@code sort_order ASC, id ASC} 排序）。
     *
     * @param groupCodes 群組代碼清單（不可為空）
     * @return 啟用中之參數清單
     */
    List<SysParamRecord> findEnabledByGroupCodes(@Param("groupCodes") List<String> groupCodes);

    /**
     * 依主鍵查詢單筆系統參數。
     *
     * @param id 參數主鍵 ID
     * @return 參數實體，查無時回傳 {@link Optional#empty()}
     */
    Optional<SysParamRecord> findById(@Param("id") Long id);

    /**
     * 依群組代碼與參數鍵值查詢單筆資料（用於唯一性檢核）。
     *
     * @param groupCode 群組代碼
     * @param paramKey  參數鍵值
     * @return 參數實體，查無時回傳 {@link Optional#empty()}
     */
    Optional<SysParamRecord> findByGroupAndKey(
            @Param("groupCode") String groupCode, @Param("paramKey") String paramKey);

    /**
     * 依篩選條件查詢分頁清單。
     *
     * @param groupCode 精確篩選群組代碼（選填）
     * @param keyword   模糊比對鍵值、顯示名稱或說明（選填）
     * @param enabled   啟用狀態篩選（選填）
     * @param offset    分頁位移量
     * @param limit     每頁筆數上限
     * @return 參數清單
     */
    List<SysParamRecord> findAdminList(
            @Param("groupCode") String groupCode,
            @Param("keyword") String keyword,
            @Param("enabled") Boolean enabled,
            @Param("offset") int offset,
            @Param("limit") int limit);

    /**
     * 依篩選條件統計符合筆數。
     *
     * @param groupCode 精確篩選群組代碼（選填）
     * @param keyword   模糊比對鍵值、顯示名稱或說明（選填）
     * @param enabled   啟用狀態篩選（選填）
     * @return 總筆數
     */
    long countAdminList(
            @Param("groupCode") String groupCode,
            @Param("keyword") String keyword,
            @Param("enabled") Boolean enabled);

    /**
     * 查詢全表所有不重複的群組代碼（升冪排序，供管理頁篩選下拉使用）。
     *
     * @return 群組代碼清單
     */
    List<String> findAllGroupCodes();

    /**
     * 新增一筆系統參數（由後端強制 {@code is_system = FALSE}）。
     *
     * @param record 欲寫入之參數實體
     * @return 受影響筆數
     */
    int insert(SysParamRecord record);

    /**
     * 依主鍵與樂觀鎖版本號更新參數內容。
     *
     * @param record 含目標欄位與預期 {@code version} 之實體
     * @return 受影響筆數（為 0 代表版本不符或資料已不存在）
     */
    int updateWithVersion(SysParamRecord record);

    /**
     * 依主鍵與樂觀鎖版本號更新啟用狀態。
     *
     * @param id        參數主鍵 ID
     * @param enabled   目標啟用狀態
     * @param version   預期樂觀鎖版本號
     * @param updatedBy 操作者帳號 ID
     * @return 受影響筆數（為 0 代表版本不符或資料已不存在）
     */
    int updateStatusWithVersion(
            @Param("id") Long id,
            @Param("enabled") boolean enabled,
            @Param("version") int version,
            @Param("updatedBy") Long updatedBy);

    /**
     * 依主鍵刪除自訂系統參數（SQL 層額外加上 {@code is_system = FALSE} 防線）。
     *
     * @param id 參數主鍵 ID
     * @return 受影響筆數
     */
    int deleteNonSystemById(@Param("id") Long id);
}

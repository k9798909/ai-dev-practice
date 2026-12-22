package com.staffhub.notification.mapper;

import com.staffhub.notification.entity.Notification;
import com.staffhub.notification.enums.NotificationCategory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 站內通知資料存取介面（對應 {@code mapper/notification/NotificationMapper.xml}）。
 */
@Mapper
public interface NotificationMapper {

    int insert(Notification notification);

    Optional<Notification> findById(@Param("id") Long id);

    long countUnread(@Param("recipientUserId") Long recipientUserId);

    long countPendingActions(@Param("recipientUserId") Long recipientUserId);

    long countUnreadInfos(@Param("recipientUserId") Long recipientUserId);

    List<Notification> findRecent(@Param("recipientUserId") Long recipientUserId, @Param("limit") int limit);

    long countList(
            @Param("recipientUserId") Long recipientUserId,
            @Param("unreadOnly") boolean unreadOnly,
            @Param("category") NotificationCategory category);

    List<Notification> findList(
            @Param("recipientUserId") Long recipientUserId,
            @Param("unreadOnly") boolean unreadOnly,
            @Param("category") NotificationCategory category,
            @Param("offset") int offset,
            @Param("limit") int limit);

    int markReadByIdAndRecipient(@Param("id") Long id, @Param("recipientUserId") Long recipientUserId);

    int markAllReadByRecipient(@Param("recipientUserId") Long recipientUserId);

    List<Long> findUnresolvedActionRecipientIdsBySource(
            @Param("sourceType") String sourceType, @Param("sourceId") Long sourceId);

    int resolveActionsBySource(@Param("sourceType") String sourceType, @Param("sourceId") Long sourceId);
}

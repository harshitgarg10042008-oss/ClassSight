package com.classsight.repository;

import com.classsight.entity.NotificationDispatch;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationDispatchRepository extends JpaRepository<NotificationDispatch, Long> {
    boolean existsByStudentIdAndNotificationTypeAndDeliveryDate(Long studentId, String type, LocalDate date);
    boolean existsByRecipientUserIdAndNotificationTypeAndDeliveryDate(Long userId, String type, LocalDate date);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO public.notification_dispatches
                (tenant_id, student_id, recipient_user_id, notification_type, delivery_date)
            VALUES (:tenantId, :studentId, NULL, :type, :deliveryDate)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int claimStudent(@Param("tenantId") Long tenantId, @Param("studentId") Long studentId,
                     @Param("type") String type, @Param("deliveryDate") LocalDate deliveryDate);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO public.notification_dispatches
                (tenant_id, student_id, recipient_user_id, notification_type, delivery_date)
            VALUES (:tenantId, NULL, :userId, :type, :deliveryDate)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int claimRecipient(@Param("tenantId") Long tenantId, @Param("userId") Long userId,
                       @Param("type") String type, @Param("deliveryDate") LocalDate deliveryDate);
}

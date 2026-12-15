package com.classsight.repository;

import com.classsight.entity.TrashItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface TrashItemRepository extends JpaRepository<TrashItem, Long> {

    List<TrashItem> findByStatusOrderByDeletedAtDesc(String status);

    @Query("SELECT t FROM TrashItem t WHERE t.status = 'TRASHED' AND t.purgeAfter <= :now")
    List<TrashItem> findDueForPurge(@Param("now") LocalDateTime now);

    @Query("SELECT t FROM TrashItem t WHERE t.groupKey = :groupKey AND t.status = 'TRASHED'")
    List<TrashItem> findTrashedByGroup(@Param("groupKey") String groupKey);
}

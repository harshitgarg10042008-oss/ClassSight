package com.classsight.repository;

import com.classsight.entity.CapturePhotoWarning;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CapturePhotoWarningRepository extends JpaRepository<CapturePhotoWarning, Long> {

    List<CapturePhotoWarning> findByTenantIdAndAcknowledgedFalseOrderByCreatedAtDesc(Long tenantId);

    List<CapturePhotoWarning> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    boolean existsByTenantIdAndFileSha256AndAttendanceSessionIdNot(Long tenantId, String sha256, Long sessionId);

    boolean existsByTenantIdAndFileSha256AndAttendanceSessionIdIsNull(Long tenantId, String sha256);
}

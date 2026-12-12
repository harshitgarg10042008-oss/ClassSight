package com.classsight.repository;

import com.classsight.entity.AttendanceSession;
import com.classsight.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

@Repository
public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, Long> {

    long countBySessionTypeAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            AttendanceSession.SessionType sessionType, LocalDateTime from, LocalDateTime to);

    long countByFaculty_IdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            Long facultyId, LocalDateTime from, LocalDateTime to);

    List<AttendanceSession> findByFacultyOrderByCreatedAtDesc(User faculty);

    Optional<AttendanceSession> findFirstByFacultyOrderByCreatedAtDesc(User faculty);

    Optional<AttendanceSession> findFirstByCaptureFingerprintAndCreatedAtAfterOrderByCreatedAtDesc(String captureFingerprint, LocalDateTime cutoff);

    List<AttendanceSession> findByStatus(AttendanceSession.SessionStatus status);

    List<AttendanceSession> findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(LocalDateTime cutoff);

    List<AttendanceSession> findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(LocalDateTime cutoff);

    List<AttendanceSession> findByClassSectionIdAndSubjectIdAndStatusAndStartedAtBetween(
            Long classSectionId,
            Long subjectId,
            AttendanceSession.SessionStatus status,
            LocalDateTime from,
            LocalDateTime to);

    boolean existsByTenantIdAndFileSha256AndIdNot(Long tenantId, String fileSha256, Long id);

    List<AttendanceSession> findByClassSectionIdAndStatusAndStartedAtBetweenOrderByStartedAtAsc(
            Long classSectionId, AttendanceSession.SessionStatus status,
            LocalDateTime from, LocalDateTime to);
}

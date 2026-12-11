package com.classsight.repository;

import com.classsight.entity.ClassSection;
import com.classsight.entity.Student;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByRollNumber(String rollNumber);
    Optional<Student> findByUserIdAndTenantId(Long userId, Long tenantId);
    boolean existsByRollNumber(String rollNumber);
    List<Student> findByClassSectionAndActiveTrue(ClassSection classSection);
    /** Used by StudentController list endpoint to filter by section. */
    List<Student> findByClassSectionId(Long classSectionId);

    /** Students whose legacy primary embedding is still plaintext — used by the B3 backfill. */
    @Query("select s from Student s "
            + "where s.faceEmbedding is not null and s.faceEmbeddingCiphertext is null "
            + "order by s.id asc")
    List<Student> findPendingPrimaryEncryption(Pageable pageable);
}


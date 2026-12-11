package com.classsight.repository;

import com.classsight.entity.StudentFaceEmbedding;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StudentFaceEmbeddingRepository extends JpaRepository<StudentFaceEmbedding, Long> {

    /** Rows still holding plaintext and not yet encrypted — used by the B3 backfill. */
    @Query("select e from StudentFaceEmbedding e "
            + "where e.embedding is not null and e.embeddingCiphertext is null "
            + "order by e.id asc")
    List<StudentFaceEmbedding> findPendingEncryption(Pageable pageable);

    long deleteByStudent_Id(Long studentId);
}

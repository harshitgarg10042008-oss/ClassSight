package com.classsight.repository;

import com.classsight.entity.ClassRosterEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClassRosterEntryRepository extends JpaRepository<ClassRosterEntry, Long> {

    List<ClassRosterEntry> findByClassSection_IdAndActiveTrue(Long classSectionId);

    List<ClassRosterEntry> findByClassSection_Id(Long classSectionId);

    Optional<ClassRosterEntry> findByClassSection_IdAndStudent_Id(Long classSectionId, Long studentId);

    long deleteByClassSection_IdAndStudent_Id(Long classSectionId, Long studentId);
}

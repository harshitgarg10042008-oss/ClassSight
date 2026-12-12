package com.classsight.repository;

import com.classsight.entity.InstitutionSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InstitutionSettingsRepository extends JpaRepository<InstitutionSettings, Long> {
}

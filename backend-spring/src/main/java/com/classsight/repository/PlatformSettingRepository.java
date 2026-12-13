package com.classsight.repository;

import com.classsight.entity.PlatformSetting;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {
    Optional<PlatformSetting> findBySettingKey(String key);
}

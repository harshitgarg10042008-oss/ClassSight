package com.classsight.repository;

import com.classsight.entity.PlanChangeEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanChangeEventRepository extends JpaRepository<PlanChangeEvent, Long> {
}

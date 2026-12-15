package com.classsight.repository;

import com.classsight.entity.OwnerCost;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OwnerCostRepository extends JpaRepository<OwnerCost, Long> {
    List<OwnerCost> findAllByOrderByStartDateDescIdDesc();
}

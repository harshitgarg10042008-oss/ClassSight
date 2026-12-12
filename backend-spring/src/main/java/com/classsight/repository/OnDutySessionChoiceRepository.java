package com.classsight.repository;

import com.classsight.entity.OnDutySessionChoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OnDutySessionChoiceRepository extends JpaRepository<OnDutySessionChoice, OnDutySessionChoice.Pk> {

    List<OnDutySessionChoice> findByEventId(Long eventId);

    boolean existsByEventIdAndClassSessionId(Long eventId, Long classSessionId);

    void deleteByEventIdAndClassSessionId(Long eventId, Long classSessionId);
}

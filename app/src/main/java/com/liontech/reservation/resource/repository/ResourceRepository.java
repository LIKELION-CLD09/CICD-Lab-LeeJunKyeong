package com.liontech.reservation.resource.repository;

import com.liontech.reservation.resource.domain.Resource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ResourceRepository extends JpaRepository<Resource, Long> {

    /** 직원용 상세 조회: 비활성 자원은 없는 것으로 취급 (404) */
    Optional<Resource> findByIdAndActiveTrue(Long id);
}
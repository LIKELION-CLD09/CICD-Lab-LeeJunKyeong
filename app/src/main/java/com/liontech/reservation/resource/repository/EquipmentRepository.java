package com.liontech.reservation.resource.repository;

import com.liontech.reservation.resource.domain.Equipment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    boolean existsByAssetNumber(String assetNumber);

    /** 수정 시 자기 자신을 제외하고 관리번호 중복 확인 */
    boolean existsByAssetNumberAndIdNot(String assetNumber, Long id);
}
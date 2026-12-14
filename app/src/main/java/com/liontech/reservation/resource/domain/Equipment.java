package com.liontech.reservation.resource.domain;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공용 장비. 개체 단위로 관리한다(노트북-01, 노트북-02 각각이 하나의 자원). (requirements 6.3) */
@Entity
@Table(name = "equipments")
@DiscriminatorValue("EQUIPMENT")
@PrimaryKeyJoinColumn(name = "resource_id")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Equipment extends Resource {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EquipmentCategory category;

    @Column(nullable = false, length = 100)
    private String modelName;

    /** 관리번호/시리얼. 중복 시 409 DUPLICATE_ASSET_NUMBER */
    @Column(nullable = false, unique = true, length = 50)
    private String assetNumber;

    @Builder
    private Equipment(String name, String description, String location, Boolean approvalRequired,
                      EquipmentCategory category, String modelName, String assetNumber) {
        // 장비는 기본 관리자 승인 필요 (requirements 6.2)
        super(name, description, location, approvalRequired == null || approvalRequired);
        this.category = category;
        this.modelName = modelName;
        this.assetNumber = assetNumber;
    }

    /** 전체 교체 방식 수정 (PUT) */
    public void update(String name, String description, String location, Boolean approvalRequired,
                       EquipmentCategory category, String modelName, String assetNumber) {
        updateCommon(name, description, location, approvalRequired == null || approvalRequired);
        this.category = category;
        this.modelName = modelName;
        this.assetNumber = assetNumber;
    }
}
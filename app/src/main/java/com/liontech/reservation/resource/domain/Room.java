package com.liontech.reservation.resource.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.LinkedHashSet;
import java.util.Set;

/** 회의실. 수용 인원과 비품 목록을 가진다. */
@Entity
@Table(name = "rooms")
@DiscriminatorValue("ROOM")
@PrimaryKeyJoinColumn(name = "resource_id")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Room extends Resource {

    @Column(nullable = false)
    private int capacity;

    /**
     * 비품 목록 (room_amenities 테이블).
     * Set으로 두어 같은 비품이 중복 저장되지 않게 한다. (PK: room_id + amenity)
     */
    @ElementCollection
    @CollectionTable(name = "room_amenities", joinColumns = @JoinColumn(name = "room_id"))
    @Column(name = "amenity", nullable = false, length = 50)
    private Set<String> amenities = new LinkedHashSet<>();

    @Builder
    private Room(String name, String description, String location,
                 Boolean approvalRequired, int capacity, Set<String> amenities) {
        // 회의실은 기본 즉시 확정 (requirements 6.2)
        super(name, description, location, approvalRequired != null && approvalRequired);
        this.capacity = capacity;
        replaceAmenities(amenities);
    }

    /** 전체 교체 방식 수정 (PUT) */
    public void update(String name, String description, String location,
                       Boolean approvalRequired, int capacity, Set<String> amenities) {
        updateCommon(name, description, location, approvalRequired != null && approvalRequired);
        this.capacity = capacity;
        replaceAmenities(amenities);
    }

    // 컬렉션 참조를 바꾸지 않고 내용만 교체해야 Hibernate가 변경을 올바르게 추적한다.
    private void replaceAmenities(Set<String> newAmenities) {
        this.amenities.clear();
        if (newAmenities != null) {
            this.amenities.addAll(newAmenities);
        }
    }
}
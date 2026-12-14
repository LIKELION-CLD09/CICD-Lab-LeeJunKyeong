package com.liontech.reservation.resource.domain;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 예약 대상 자원의 공통 정보 (회의실·장비의 부모).
 *
 * <p>JOINED 상속: resources 테이블에 공통 컬럼, rooms/equipments 테이블에 유형별 컬럼을 둔다.
 * 예약(reservations)은 유형과 관계없이 resources.id 하나만 참조하면 된다.
 */
@Entity
@Table(name = "resources",
        indexes = @Index(name = "idx_resources_active_type_status", columnList = "active, type, status"))
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "type", length = 20)   // ROOM / EQUIPMENT
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class Resource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false, length = 100)
    private String location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ResourceStatus status;

    /** true면 예약 신청 시 PENDING(관리자 승인 필요), false면 즉시 CONFIRMED. (requirements 6.2) */
    @Column(nullable = false)
    private boolean approvalRequired;

    /** 소프트 삭제 플래그. false면 직원 조회·예약 대상에서 제외된다. */
    @Column(nullable = false)
    private boolean active;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    /** 신규 자원은 항상 사용 가능·활성 상태로 시작한다. 상태 변경은 changeStatus()로만 한다. */
    protected Resource(String name, String description, String location, boolean approvalRequired) {
        this.name = name;
        this.description = description;
        this.location = location;
        this.approvalRequired = approvalRequired;
        this.status = ResourceStatus.AVAILABLE;
        this.active = true;
    }

    /** 공통 정보 수정. type·status·active는 이 메서드로 바꿀 수 없다. (api.md AR5/AR6) */
    protected void updateCommon(String name, String description, String location, boolean approvalRequired) {
        this.name = name;
        this.description = description;
        this.location = location;
        this.approvalRequired = approvalRequired;
    }

    public void changeStatus(ResourceStatus status) {
        this.status = status;
    }

    /** 소프트 삭제. 이미 비활성이어도 예외 없이 그대로 둔다(멱등). */
    public void deactivate() {
        this.active = false;
    }

    /** 예약 가능 여부: 활성 + AVAILABLE */
    public boolean isReservable() {
        return active && status == ResourceStatus.AVAILABLE;
    }
}
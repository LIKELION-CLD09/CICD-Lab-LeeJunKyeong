package com.liontech.reservation.resource.domain;

/**
 * 자원 운영 상태.
 * AVAILABLE일 때만 예약 신청·승인이 가능하다. (requirements FR-RSV-04)
 */
public enum ResourceStatus {
    AVAILABLE,      // 사용 가능
    MAINTENANCE,    // 점검 중
    UNAVAILABLE     // 사용 불가
}
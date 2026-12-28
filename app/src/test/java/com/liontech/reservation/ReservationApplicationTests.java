package com.liontech.reservation;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** 애플리케이션 전체가 정상적으로 뜨는지 확인하는 테스트 */
@SpringBootTest
@ActiveProfiles("test") // application-test.yaml을 적용해 MySQL 대신 H2를 사용
class ReservationApplicationTests {

    /** 본문이 비어 있어도, 설정이나 빈 생성에 문제가 있으면 실패함 */
    @Test
    void contextLoads() {
    }
}
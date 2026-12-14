# 요구사항 정의서 — 사내 회의실 · 공용 장비 예약 관리 시스템

| 항목 | 내용 |
|---|---|
| 발주처 | (주)라이온테크 경영지원팀 / 총무팀 |
| 기술 환경 | Java 21 · Spring Boot 3.x · MySQL 8.x · Docker Compose · Spring Data JPA |
| 개발 기간 | 2026-12-04 (금) ~ 2026-12-11 (금) 18:00 KST (main 브랜치 push 기준) |
| 문서 버전 | v0.5 (초안, 관리자 예약 불가 결정) |

---

## 1. 개요

### 1.1 배경
직원 수가 120명을 넘어서면서 회의실 6개(소·중·대형)와 공용 장비 20여 종을 메신저·엑셀로 관리하는 데 한계가 생겼다. 다음 네 가지 문제를 해결하는 백엔드 시스템을 구축한다.

| 문제 | 해결 방향 |
|---|---|
| 이중 예약 충돌 | 동일 자원의 시간 중복 예약을 서버에서 원천 차단 (트랜잭션 + 락) |
| 상태 불투명 | 자원 상태(사용가능/점검중/사용불가)를 관리하고, 사용가능이 아니면 예약 거부 |
| 노쇼 · 미반납 | 관리자가 반납 완료 / 노쇼를 처리하고 이력으로 남김 |
| 권한 없는 수정/취소 | 인증 · 역할 기반 인가 · 본인 소유 검증 |

### 1.2 범위
- **포함**: REST API 백엔드, 인증/인가, 자원 관리, 예약 생애주기, Swagger 문서, Docker Compose 패키징, 시드 데이터
- **제외(이번 버전)**: 프론트엔드 화면, 외부 알림(메일/메신저), SSO 연동, 반복 예약

### 1.3 우선순위 표기
| 표기 | 의미 | 의뢰서 대응 |
|---|---|---|
| **P0** | 필수. 누락 시 납품 불가 | 3. 필수 요구사항 |
| **P1** | 권장. 마감 전 구현 목표 | 4. 권장 요구사항 |
| **P2** | 선택. 여유 시 구현 | 6. 선택 확장 |

---

## 2. 사용자 역할

| 역할 | 코드 | 대상 | 주요 권한 |
|---|---|---|---|
| 일반 직원 | `ROLE_USER` | 사내 임직원 | 회원가입/로그인, 자원 조회, 예약 신청, 본인 예약 조회·취소 |
| 총무 관리자 | `ROLE_ADMIN` | 총무팀 담당자 | 자원 등록·수정·상태 변경·비활성화, 예약 승인/반려, 반납/노쇼 처리, 전체 예약 조회. **예약 신청은 불가** |

- 회원가입 API로는 항상 `ROLE_USER`만 생성된다. 요청 본문에 역할 필드가 와도 무시한다.
- 관리자 계정은 시드 데이터(환경변수)로만 생성한다. (§6.5)
- 관리자는 예약을 신청할 수 없다. 예약을 처리하는 사람이 직접 예약하면 승인·노쇼 처리의 공정성이 흐려지므로 역할을 분리한다. 관리자가 개인적으로 자원을 써야 하면 일반 직원 계정을 따로 쓴다. (FR-RSV-10)
- 역할 계층은 두지 않는다. `ROLE_ADMIN`은 `ROLE_USER` 권한을 포함하지 않는다.

---

## 3. 기능 요구사항

### 3.1 회원 · 인증 · 접근 제어 (AUTH)

| ID | 우선순위 | 요구사항 | 수용 기준 |
|---|---|---|---|
| FR-AUTH-01 | P0 | 이메일 · 비밀번호 · 이름 · 사번으로 회원가입한다. 사번은 **선택 입력**이며, 입력하면 중복될 수 없다. | 성공 시 `201`. 이미 등록된 사번이면 `409 DUPLICATE_EMPLOYEE_NO`. 응답에 비밀번호/해시가 포함되지 않는다. |
| FR-AUTH-02 | P0 | 회원가입 시 관리자 권한을 취득할 수 없다. | 요청에 `role: ADMIN`을 넣어도 생성된 계정은 `ROLE_USER`이다. |
| FR-AUTH-03 | P0 | 비밀번호는 BCrypt 단방향 해시로 저장한다. | DB의 비밀번호 컬럼이 `$2a$`/`$2b$`로 시작하고 평문이 존재하지 않는다. |
| FR-AUTH-04 | P0 | 이메일(사번) 중복 가입을 차단한다. | 이미 존재하는 이메일로 가입하면 `409 DUPLICATE_EMAIL`. DB에도 UNIQUE 제약이 있다. |
| FR-AUTH-05 | P0 | 이메일 · 비밀번호로 로그인하면 서버 세션을 생성하고 세션 쿠키(`JSESSIONID`)를 발급한다. | 성공 시 `200` + 내 정보, `Set-Cookie`(HttpOnly, SameSite=Strict). 로그인 시 세션 ID를 새로 발급한다(세션 고정 공격 방지). 잘못된 자격 증명은 `401 INVALID_CREDENTIALS` (이메일/비밀번호 중 어느 쪽이 틀렸는지 구분하지 않음). |
| FR-AUTH-06 | P0 | 회원가입·로그인·Swagger를 제외한 모든 API는 인증이 필요하다. | 세션 없음 / 만료 / 무효 시 `401` 공통 에러 형식으로 응답한다. (로그인 페이지 리다이렉트 없이 JSON 응답) |
| FR-AUTH-07 | P0 | 일반 직원이 관리자 API를 호출하면 차단한다. | `/api/admin/**` 호출 시 `403 ACCESS_DENIED`. |
| FR-AUTH-08 | P1 | 내 정보 조회 API를 제공한다. | `GET /api/users/me` → 이메일, 이름, 역할. |
| FR-AUTH-09 | P0 | 로그아웃하면 서버 세션을 즉시 무효화한다. | `POST /api/auth/logout` → `204`. 이후 같은 쿠키로 호출하면 `401`. |

### 3.2 자원 관리 (RES)

| ID | 우선순위 | 요구사항 | 수용 기준 |
|---|---|---|---|
| FR-RES-01 | P0 | 관리자는 회의실을 등록한다. | 공통 정보 + 수용 인원(1 이상) + 구비 비품 목록. `approvalRequired`는 생략 가능하며 생략 시 `false`. 등록 시 상태는 항상 `AVAILABLE`(요청으로 지정 불가). 성공 시 `201`. |
| FR-RES-02 | P0 | 관리자는 공용 장비를 등록한다. | 공통 정보 + 장비 분류 + 모델명 + 관리번호(시리얼, UNIQUE). 장비 분류는 `LAPTOP`(노트북), `PROJECTOR`(빔프로젝터), `CAMERA`(카메라), `TEST_DEVICE`(테스트 단말기), `MICROPHONE`(마이크), `ETC`(기타) 중 하나이며, 그 외 값은 `400`. `approvalRequired`는 생략 가능하며 생략 시 `true`. 등록 시 상태는 항상 `AVAILABLE`(요청으로 지정 불가). 성공 시 `201`. |
| FR-RES-03 | P0 | 자원 공통 정보: 이름, 유형(`ROOM`/`EQUIPMENT`), 설명, 위치(층/호실), 상태, 승인 필요 여부, 활성 여부. | 필수값 누락 시 `400`. |
| FR-RES-04 | P0 | 관리자는 자원 정보를 수정한다. | 유형(`ROOM`↔`EQUIPMENT`)은 변경할 수 없다. 상태·활성 여부는 이 기능으로 바꿀 수 없다(FR-RES-05/06 사용). `approvalRequired`를 바꿔도 이미 신청된 예약의 상태는 바뀌지 않는다. 존재하지 않는 자원은 `404`. |
| FR-RES-05 | P0 | 관리자는 자원 상태를 `AVAILABLE`/`MAINTENANCE`/`UNAVAILABLE`로 변경한다. | 기존 예약 처리는 §6.6 정책을 따른다. |
| FR-RES-06 | P0 | 관리자는 자원을 비활성화(소프트 삭제)한다. | `active=false`로만 표시하며 DB 행은 삭제하지 않는다. 과거 예약 이력 조회가 깨지지 않는다. 시작 전 활성 예약이 남아 있으면 상태 변경과 같은 §6.6 규칙(기본 `409`, `force`+사유 시 일괄 취소)을 적용한다. |
| FR-RES-07 | P0 | 직원용 자원 목록/상세 조회. | 비활성 자원은 목록에 나오지 않는다(상세는 `404`). 점검중/사용불가 자원은 목록에 상태와 함께 노출되어 "예약 불가"임을 알 수 있다. |
| FR-RES-08 | P1 | 자원 검색 · 필터. | 유형, 상태, 최소 수용 인원, 이름/위치 키워드. 페이징(`page`, `size`, `sort`) 지원. |
| FR-RES-09 | P1 | 관리자용 자원 목록은 비활성 자원 포함 여부를 선택할 수 있다. | `includeInactive=true`. |

### 3.3 예약 신청 및 시간 중복 차단 (RSV)

| ID | 우선순위 | 요구사항 | 수용 기준 |
|---|---|---|---|
| FR-RSV-01 | P0 | 직원은 자원 · 시작 일시 · 종료 일시 · 사용 목적을 입력해 예약을 신청한다. | 성공 시 `201`, 초기 상태는 §6.2 정책에 따라 `PENDING` 또는 `CONFIRMED`. |
| FR-RSV-02 | P0 | 과거 시각으로는 신청할 수 없다. | `startAt <= now` 이면 `400 INVALID_RESERVATION_TIME`. |
| FR-RSV-03 | P0 | 종료는 시작보다 나중이어야 한다. | `startAt >= endAt` 이면 `400 INVALID_RESERVATION_TIME`. |
| FR-RSV-04 | P0 | 사용가능이 아니거나 비활성화된 자원은 예약할 수 없다. | 상태가 `AVAILABLE`이 아니면 `409 RESOURCE_NOT_AVAILABLE`, 비활성이면 `404 RESOURCE_NOT_FOUND`. |
| FR-RSV-05 | P0 | **동일 자원 시간 중복 차단.** 유효 예약(`PENDING`, `CONFIRMED`)과 1분이라도 겹치면 차단한다. | 판정식: `기존.startAt < 신규.endAt AND 기존.endAt > 신규.startAt`. 부분 겹침 / 포함 / 감싸기 모두 `409 RESERVATION_TIME_CONFLICT`. |
| FR-RSV-06 | P0 | 맞닿는 연속 예약은 허용한다. | 10:00~11:00 예약이 있을 때 11:00~12:00, 09:00~10:00 신청은 성공한다. |
| FR-RSV-07 | P0 | 종료된 예약은 중복 비교에서 제외한다. | `CANCELED`, `REJECTED`, `COMPLETED`, `NO_SHOW` 예약과 겹치는 시간은 신청 가능하다. |
| FR-RSV-08 | P0 | 동시 요청에도 중복 예약이 생기지 않는다. | 예약 생성 트랜잭션에서 대상 자원 행을 비관적 락(`SELECT ... FOR UPDATE`)으로 잠근 뒤 중복 검사 → 저장한다. |
| FR-RSV-09 | P1 | 예약 제한 정책을 검증한다. | §6.4의 최대 이용 시간, 예약 가능 기간, 1인 활성 예약 수를 넘으면 `400`/`409`. |
| FR-RSV-10 | P0 | 관리자는 예약을 신청할 수 없다. | 관리자 계정으로 예약 신청·내 예약 목록·예약 취소 API를 호출하면 `403 ACCESS_DENIED`. |

### 3.4 예약 조회 · 취소 · 상태 전이 (FLOW)

| ID | 우선순위 | 요구사항 | 수용 기준 |
|---|---|---|---|
| FR-FLOW-01 | P0 | 직원은 본인 예약 목록과 상세를 조회한다. | 목록은 본인 예약만 반환한다. |
| FR-FLOW-02 | P0 | 타인 예약 상세 조회를 차단한다. | 다른 직원의 예약 ID로 조회 시 `403 ACCESS_DENIED`. |
| FR-FLOW-03 | P0 | 직원은 본인 예약을 이용 시작 전에 취소한다. | 취소 사유는 **선택 입력**(최대 500자). 타인 예약 취소 시 `403`. 시작 시각 이후 취소 시 `409 INVALID_STATUS_TRANSITION`. |
| FR-FLOW-04 | P0 | 관리자는 `PENDING` 예약을 승인한다. | `PENDING → CONFIRMED`. 다른 상태에서 승인 시 `409`. |
| FR-FLOW-05 | P0 | 관리자는 `PENDING` 예약을 반려한다. | 반려 사유 필수(공백 불가, 최대 500자). 누락 시 `400`. `PENDING → REJECTED`, 사유 저장. |
| FR-FLOW-06 | P0 | 관리자는 반납/이용 완료를 처리한다. | `CONFIRMED` 이고 `startAt <= now` 일 때만 `COMPLETED`. 처리 시각 기록. |
| FR-FLOW-07 | P0 | 관리자는 노쇼를 처리한다. | `CONFIRMED` 이고 `startAt <= now` 일 때만 `NO_SHOW`. |
| FR-FLOW-08 | P0 | 잘못된 상태 전이는 거부한다. | §4 전이표에 없는 전이는 모두 `409 INVALID_STATUS_TRANSITION`. |
| FR-FLOW-09 | P0 | 관리자는 전체 예약 현황을 조회한다. | 모든 사용자의 예약을 조회할 수 있다. |
| FR-FLOW-10 | P1 | 예약 목록 필터 · 페이징. | 상태, 기간(`from`~`to`), 자원 ID로 필터. 페이징 지원. |
| FR-FLOW-11 | P1 | 관리자 대시보드. | 승인 대기 목록, 오늘의 예약 목록, 반납 지연 목록(`CONFIRMED` 이면서 `endAt < now`). |

### 3.5 공통 · 운영 (COM)

| ID | 우선순위 | 요구사항 | 수용 기준 |
|---|---|---|---|
| FR-COM-01 | P1 | 입력값 검증. | 필수값 누락, 날짜 형식 오류, 음수 수용 인원, 정의되지 않은 enum 값 → 모두 `400`. 어떤 잘못된 입력도 `500`을 내지 않는다. |
| FR-COM-02 | P1 | 일관된 에러 응답 형식. | 모든 에러가 §5.2 형식으로 응답한다(`@RestControllerAdvice` + Security 핸들러 포함). |
| FR-COM-03 | P1 | Swagger UI 제공. | `/swagger-ui/index.html`에서 모든 API 확인. Swagger에서 로그인 API를 먼저 호출하면 발급된 세션 쿠키가 이후 요청에 자동으로 실려 보호 API를 실행할 수 있다. |
| FR-COM-04 | P1 | Docker Compose 원클릭 실행. | `cp .env.example .env && docker compose up -d --build` 만으로 app + MySQL 기동. 로컬 Java/MySQL 불필요. MySQL healthcheck 후 app 기동. |
| FR-COM-05 | P1 | 민감 정보 분리. | DB 비밀번호, 초기 관리자 비밀번호 등은 환경변수. `.env`는 `.gitignore`, `.env.example` 제공. |
| FR-COM-06 | P1 | 시드 데이터. | 첫 기동 시 관리자 1, 직원 2, 회의실 6, 장비 여러 개가 자동 생성된다(§6.5). |

### 3.6 선택 확장 (EXT)

| ID | 우선순위 | 요구사항 | 비고 |
|---|---|---|---|
| FR-EXT-01 | P2 (**권장 채택**) | 핵심 규칙 테스트: 시간 겹침 경계값, 타인 조회/취소 차단(IDOR), 잘못된 상태 전이, 동시 신청 경쟁 | 비용 대비 효과가 커서 마감 내 포함을 목표로 함 |
| FR-EXT-02 | P2 | 특정 날짜 기준 자원의 예약된 시간대 / 빈 시간 슬롯 조회 | |
| FR-EXT-03 | P2 | 감사 로그: 자원 상태 변경, 승인/반려/반납/노쇼 처리 이력 테이블 | 누가 · 언제 · 무엇을 · 이전→이후 |
| FR-EXT-04 | P2 | 최소 테스트 화면(정적 HTML/JS) | 시간 남을 때만 |
| FR-EXT-05 | P2 | 즐겨찾기, 반복 예약 | 이번 범위 제외 예정 |

---

## 4. 예약 상태 전이

### 4.1 상태 정의

| 상태 | 코드 | 유효 예약(중복 비교 대상) | 종료 상태 |
|---|---|---|---|
| 승인 대기 | `PENDING` | O | |
| 예약 확정 | `CONFIRMED` | O | |
| 반려됨 | `REJECTED` | | O |
| 취소됨 | `CANCELED` | | O |
| 이용/반납 완료 | `COMPLETED` | | O |
| 노쇼 | `NO_SHOW` | | O |

### 4.2 전이표

| 현재 상태 | 행위 | 행위자 | 조건 | 다음 상태 |
|---|---|---|---|---|
| (없음) | 신청 | 직원 | 자원 `approvalRequired=true` | `PENDING` |
| (없음) | 신청 | 직원 | 자원 `approvalRequired=false` | `CONFIRMED` |
| `PENDING` | 승인 | 관리자 | `startAt > now`, 자원 `AVAILABLE` · 활성 | `CONFIRMED` |
| `PENDING` | 반려 | 관리자 | 사유 필수 | `REJECTED` |
| `PENDING` | 취소 | 본인 | `startAt > now` | `CANCELED` |
| `CONFIRMED` | 취소 | 본인 | `startAt > now` | `CANCELED` |
| `CONFIRMED` | 반납/이용 완료 | 관리자 | `startAt <= now` | `COMPLETED` |
| `CONFIRMED` | 노쇼 처리 | 관리자 | `startAt <= now` | `NO_SHOW` |
| `PENDING` / `CONFIRMED` | 관리자 취소 | 관리자 | 자원 상태 변경 시 강제 처리(§6.6), 사유 필수 | `CANCELED` |

- 위 표에 없는 전이는 모두 `409 INVALID_STATUS_TRANSITION`.
- 종료 상태(`REJECTED`, `CANCELED`, `COMPLETED`, `NO_SHOW`)에서는 어떤 전이도 허용하지 않는다.
- 시작 시각이 지난 `PENDING` 예약은 승인할 수 없고 반려만 가능하다. (자동 만료 배치는 범위 외)
- 상태 전이 로직은 `Reservation` 엔티티 메서드(`approve()`, `reject(reason)`, `cancel()` 등)에 모아 검증한다.

```
          ┌─ approvalRequired=true ─▶ PENDING ──승인──▶ CONFIRMED ──반납──▶ COMPLETED
 신청 ────┤                            │  │               │  │
          └─ approvalRequired=false ───┼──┼──────────────▶┘  └──노쇼──▶ NO_SHOW
                                       │  └──반려──▶ REJECTED
                                       └────취소(시작 전)──▶ CANCELED ◀── 취소(시작 전)
```

---

## 5. API 공통 규약

### 5.1 HTTP 상태 코드

| 코드 | 사용 상황 |
|---|---|
| `200 OK` | 조회, 수정, 상태 변경 성공 (본문 있음) |
| `201 Created` | 회원가입, 자원 등록, 예약 신청 성공 (`Location` 헤더 포함) |
| `204 No Content` | 본문 없는 성공 (예: 자원 비활성화) |
| `400 Bad Request` | 입력값 검증 실패, 날짜 형식 오류, 시간 규칙 위반, 반려 사유 누락 |
| `401 Unauthorized` | 세션 없음/만료, 로그인 실패 |
| `403 Forbidden` | 역할 권한 부족, 타인 예약 접근 |
| `404 Not Found` | 존재하지 않거나 비활성화된 자원/예약 |
| `409 Conflict` | 시간 중복, 잘못된 상태 전이, 이메일 중복, 예약 불가 상태 자원, 예약 걸린 자원 상태 변경 |
| `500` | 예상하지 못한 서버 오류만 (내부 메시지는 응답에 노출하지 않음) |

### 5.2 에러 응답 형식

```json
{
  "status": 409,
  "code": "RESERVATION_TIME_CONFLICT",
  "message": "해당 시간대에 이미 유효한 예약이 존재합니다.",
  "path": "/api/reservations",
  "timestamp": "2026-12-08T10:15:30",
  "errors": [
    { "field": "endAt", "reason": "종료 일시는 시작 일시보다 나중이어야 합니다." }
  ]
}
```
`errors`는 필드 검증 실패(400)일 때만 채운다.
`details`는 **선택 확장 필드**로, 추가 정보가 필요한 에러에만 넣는다. 예: `RESOURCE_HAS_ACTIVE_RESERVATIONS` 응답의 `details.affectedReservationIds`(영향받는 예약 ID 목록). 일시는 §5.4와 같이 오프셋 없는 KST 형식이다.

### 5.3 에러 코드

| code | HTTP | 설명 |
|---|---|---|
| `INVALID_INPUT` | 400 | 필수값 누락·형식 오류·범위 위반 |
| `INVALID_RESERVATION_TIME` | 400 | 과거 시각, 시작 ≥ 종료, 최대 이용 시간 초과, 예약 가능 기간 초과 |
| `UNAUTHORIZED` | 401 | 인증 필요 / 세션 만료 |
| `INVALID_CREDENTIALS` | 401 | 로그인 실패 |
| `ACCESS_DENIED` | 403 | 권한 부족, 타인 데이터 접근, 관리자의 예약 신청 |
| `RESOURCE_NOT_FOUND` | 404 | 자원 없음/비활성 |
| `RESERVATION_NOT_FOUND` | 404 | 예약 없음 |
| `DUPLICATE_EMAIL` | 409 | 이메일 중복 |
| `DUPLICATE_EMPLOYEE_NO` | 409 | 사번 중복 |
| `DUPLICATE_ASSET_NUMBER` | 409 | 장비 관리번호 중복 |
| `RESOURCE_NOT_AVAILABLE` | 409 | 사용가능 상태가 아닌 자원에 예약 신청/승인 |
| `RESERVATION_TIME_CONFLICT` | 409 | 시간 중복 |
| `INVALID_STATUS_TRANSITION` | 409 | 허용되지 않는 상태 전이 |
| `RESERVATION_LIMIT_EXCEEDED` | 409 | 1인 활성 예약 수 초과 |
| `RESOURCE_HAS_ACTIVE_RESERVATIONS` | 409 | 활성 예약이 남은 자원의 상태 변경/비활성화 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |

### 5.4 기타 규약
- 시간대: 모든 일시는 **KST(Asia/Seoul)** 기준. 요청/응답 형식은 ISO-8601 `2026-12-08T10:00:00`. JVM·MySQL 타임존을 `Asia/Seoul`로 고정한다.
- 시간 단위: 예약 시작/종료는 **분 단위**. 초·나노초가 들어오면 `400`.
- 페이징: Spring `Pageable` (`page`는 0부터, `size` 기본 20 최대 100).
- URL 규칙: 직원용 `/api/...`, 관리자용 `/api/admin/...` (Security 설정에서 경로 단위로 `ROLE_ADMIN` 요구).

### 5.5 입력값 길이 · 범위 제한

| 대상 | 필드 | 제한 |
|---|---|---|
| 회원 | 이메일 | 필수, 이메일 형식, 최대 100자 |
| 회원 | 비밀번호 | 필수, 8~64자 |
| 회원 | 이름 | 필수, 최대 50자 |
| 회원 | 사번 | 선택, 최대 20자 |
| 자원 | 이름 | 필수, 최대 100자 |
| 자원 | 설명 | 선택, 최대 1,000자 |
| 자원 | 위치 | 필수, 최대 100자 |
| 회의실 | 수용 인원 | 필수, 1 이상 정수 |
| 회의실 | 비품 | 선택, 항목당 최대 50자 (자유 입력) |
| 장비 | 모델명 | 필수, 최대 100자 |
| 장비 | 관리번호 | 필수, 최대 50자 |
| 예약 | 사용 목적 | 필수, 최대 200자 |
| 예약 | 반려 사유 | 반려 시 필수, 공백 불가, 최대 500자 |
| 예약 | 취소 사유 | 본인 취소 시 선택, 관리자 강제 취소 시 필수, 최대 500자 |

- 위반 시 모두 `400 INVALID_INPUT` (`errors`에 필드별 사유). DB 컬럼 길이(`docs/erd.md`)와 같은 값을 쓴다.
- 비밀번호 길이(8~64자)는 ERD와 무관한 신규 결정이다(추정).

### 5.6 API 초안 (상세는 `docs/api.md`, Swagger)

권한 표기: `공개` = 비로그인 가능, `로그인` = 직원·관리자 모두, `USER` = 일반 직원만, `ADMIN` = 관리자만.

| 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|
| POST | `/api/auth/signup` | 공개 | 회원가입 |
| POST | `/api/auth/login` | 공개 | 로그인(세션 생성, 쿠키 발급) |
| POST | `/api/auth/logout` | 로그인 | 로그아웃(세션 무효화) |
| GET | `/api/users/me` | 로그인 | 내 정보 |
| GET | `/api/resources` | 로그인 | 자원 목록/검색 |
| GET | `/api/resources/{id}` | 로그인 | 자원 상세 |
| GET | `/api/resources/{id}/reservations?date=` | 로그인 | (P2) 해당 일자 예약된 시간대 |
| POST | `/api/reservations` | USER | 예약 신청 (관리자 불가) |
| GET | `/api/reservations/me` | USER | 내 예약 목록 |
| GET | `/api/reservations/{id}` | USER(본인) / ADMIN | 예약 상세 |
| PATCH | `/api/reservations/{id}/cancel` | USER(본인) | 예약 취소 |
| GET | `/api/admin/resources` | ADMIN | 관리자용 자원 목록 (`includeInactive`로 비활성 포함) |
| GET | `/api/admin/resources/{id}` | ADMIN | 관리자용 자원 상세 (비활성 포함) |
| POST | `/api/admin/resources/rooms` | ADMIN | 회의실 등록 |
| POST | `/api/admin/resources/equipments` | ADMIN | 장비 등록 |
| PUT | `/api/admin/resources/rooms/{id}` | ADMIN | 회의실 정보 수정 |
| PUT | `/api/admin/resources/equipments/{id}` | ADMIN | 장비 정보 수정 |
| PATCH | `/api/admin/resources/{id}/status` | ADMIN | 자원 상태 변경 (`force`, `reason`으로 강제 처리, §6.6) |
| DELETE | `/api/admin/resources/{id}` | ADMIN | 자원 비활성화(소프트 삭제, `force`·`reason` 쿼리 파라미터, §6.6) |
| GET | `/api/admin/reservations` | ADMIN | 전체 예약 조회/필터 |
| PATCH | `/api/admin/reservations/{id}/approve` | ADMIN | 승인 |
| PATCH | `/api/admin/reservations/{id}/reject` | ADMIN | 반려(사유) |
| PATCH | `/api/admin/reservations/{id}/complete` | ADMIN | 반납/이용 완료 |
| PATCH | `/api/admin/reservations/{id}/no-show` | ADMIN | 노쇼 |
| GET | `/api/admin/dashboard` | ADMIN | (P1) 승인 대기·오늘 예약·반납 지연 |

---

## 6. 운영 정책 (개발자 결정 사항)

> 아래는 **제안안**이다. 각 항목의 "결정"을 바꾸면 해당 요구사항(FR)과 구현을 함께 수정한다.

### 6.1 인증 방식 — **세션 기반 인증 (Spring Security 폼 로그인 대신 JSON 로그인 API)**
- **결정**: `POST /api/auth/login`에서 자격 증명을 확인하면 서버 세션(`HttpSession`)에 인증 정보(`SecurityContext`)를 저장하고 세션 쿠키 `JSESSIONID`를 내려준다. 이후 요청은 쿠키로 인증한다. 세션 만료는 비활동 30분(`server.servlet.session.timeout`).
- **이유**
  - 직원 120명 규모의 사내 시스템이고 서버 1대(app 컨테이너 1개)로 운영하므로, 세션 저장으로 인한 확장성 부담이 없다.
  - 로그아웃이나 권한 변경 시 서버에서 세션을 지우면 **즉시 무효화**된다. JWT는 발급된 토큰을 만료 전까지 회수하기 어렵다.
  - Spring Security 기본 세션 기능을 그대로 쓰므로 토큰 발급·서명·필터 구현이 필요 없어 설정이 단순하고, 마감 일정에 유리하다.
  - 서명 시크릿 같은 추가 민감 정보가 필요 없다.
- **쿠키 · CSRF 설정**
  - 세션 쿠키는 `HttpOnly`(스크립트 접근 차단), `SameSite=Strict`(다른 사이트에서 시작된 요청에 쿠키 미전송)로 설정한다. HTTPS 배포 시 `Secure`도 켠다.
  - **CSRF 토큰은 비활성화한다.** 이 서버는 화면 없이 API만 제공하고(같은 출처의 Swagger UI 포함), `SameSite=Strict` 쿠키가 외부 사이트발 요청에 실리지 않아 CSRF 공격 경로가 막히기 때문이다. 향후 다른 도메인의 웹 화면을 붙이면 CSRF 토큰(`CookieCsrfTokenRepository`) 적용을 다시 검토한다.
- **보안 세부**
  - 로그인 성공 시 세션 ID를 재발급한다(세션 고정 공격 방지, Spring Security 기본값).
  - 인증 실패 시 로그인 페이지로 리다이렉트하지 않고 `401` JSON을, 권한 부족 시 `403` JSON을 반환한다(`AuthenticationEntryPoint`, `AccessDeniedHandler`).
- **Swagger 테스트 방법**: Swagger UI에서 `POST /api/auth/login`을 먼저 실행하면 브라우저에 세션 쿠키가 저장되고, 같은 출처이므로 이후 보호 API 호출에 자동으로 포함된다. 시드 계정은 README에 적는다.
- **확장 시**: 서버를 여러 대로 늘리면 **Spring Session + Redis로 전환**해 세션을 공유 저장소에 둔다. 의존성과 설정만 추가하면 되고 인증 코드는 바꾸지 않아도 된다.

### 6.2 예약 승인 방식 — **자원별 승인 필요 여부(`approvalRequired`)로 분리**
- **결정**: 자원마다 `approvalRequired` 플래그를 둔다. 기본값은 **회의실 = false(즉시 확정)**, **장비 = true(관리자 승인 필요)**. 관리자는 자원 수정 시 이 값을 바꿀 수 있다.
- **이유**
  - 회의실은 사용 빈도가 높아 전부 승인을 거치면 총무팀 업무가 병목이 된다. 시간 중복만 막으면 충분하다.
  - 장비는 분실·파손 위험이 있고 반출이 따르므로 승인이 필요하다.
  - 정책이 컬럼 하나로 표현되어 구현이 단순하고, 승인/즉시 확정 두 흐름을 모두 시연할 수 있다.
- 승인 대기(`PENDING`)도 유효 예약으로 보아 같은 시간대 신규 신청을 막는다.

### 6.3 수량 관리 범위 — **개별 개체 단위 관리**
- **결정**: 장비를 품목이 아닌 **개체 단위**(예: `노트북-01`, `노트북-02`)로 등록한다. 각 개체는 고유 관리번호(시리얼)를 가진다. 같은 종류는 `category`(예: `LAPTOP`)와 `modelName`으로 묶어 검색한다.
- **이유**
  - 회의실과 똑같은 "자원 1개 = 시간대당 예약 1건" 규칙으로 중복을 판정할 수 있어 핵심 로직이 하나로 통일된다. 재고 수량 방식은 시간대별 잔여 수량 계산이 필요해 복잡도와 동시성 위험이 커진다.
  - 고장·점검 상태를 개체별로 관리할 수 있다 (노트북 1대만 수리 중인 경우).
  - 누가 어떤 개체를 가져갔는지 추적되어 미반납 이력 관리 목적에 맞는다.
- **트레이드오프**: 직원이 "아무 노트북이나 1대"를 예약하는 편의는 없다. 대신 분류(`category`) 필터와 (P2) 빈 시간 조회로 보완한다.

### 6.4 취소 및 예약 제한 정책
| 항목 | 결정 | 이유 |
|---|---|---|
| 취소 가능 시점 | 이용 **시작 시각 전까지** (`now < startAt`) | 의뢰서 권장 기준과 동일하고 규칙이 단순하다. 시작 후에는 반납/노쇼로만 종료한다. |
| 1회 최대 이용 시간 | 회의실 **4시간**, 장비 **72시간(3일)** | 회의실은 반나절 독점을 막고, 장비는 출장·촬영 등 며칠 대여 수요를 반영한다. |
| 예약 가능 기간 | 오늘부터 **30일 이내** 시작 | 장기 선점 방지 |
| 1인 활성 예약 수 | `PENDING` + `CONFIRMED` 중 미래 예약 **최대 5건** | 무분별한 선점 방지. 하루 건수 제한보다 구현과 설명이 단순하다. |
| 최소 시간 단위 | 분 단위 (별도 30분 슬롯 강제 없음) | 의뢰서의 "1분이라도 겹치면" 규칙과 일치 |

- 위 수치는 `application.yml` 설정값(`reservation.policy.*`)으로 두어 코드 수정 없이 조정 가능하게 한다.

### 6.5 테스트/초기 시드 데이터 전략 — **애플리케이션 기동 시 `ApplicationRunner`로 조건부 삽입**
- **결정**: `local`/`docker` 프로필에서 `DataInitializer`(ApplicationRunner)가 실행되어, **사용자 테이블이 비어 있을 때만** 시드를 넣는다. 비밀번호는 `PasswordEncoder`로 해시해 저장한다.
- **이유**
  - `data.sql`은 BCrypt 해시를 미리 계산해 넣어야 하고 재기동 시 중복 삽입 위험이 있다. 코드로 넣으면 해시 생성과 "이미 있으면 건너뛰기"를 자연스럽게 처리할 수 있다.
  - 관리자 초기 비밀번호를 환경변수(`ADMIN_EMAIL`, `ADMIN_PASSWORD`)로 받아 코드에 하드코딩하지 않는다.
  - 운영(`prod`) 프로필에서는 비활성화할 수 있다.
- **시드 내용**
  - 관리자 1명 (환경변수), 직원 2명 (`user1@liontech.com`, `user2@liontech.com`, 비밀번호는 `.env.example`에 시연용 값 명시)
  - 회의실 6개: 소형 2(4인), 중형 2(8인), 대형 2(16인), 비품 다양화
  - 장비 약 10개: 노트북 3, 빔프로젝터 2, DSLR 1, 테스트 단말기 2, 마이크 2. 이 중 1개는 `MAINTENANCE`, 1개는 `UNAVAILABLE`로 두어 예약 거부를 시연한다.
  - (선택) 샘플 예약 몇 건: 미래 `CONFIRMED`, `PENDING` 1건씩
- 스키마는 JPA `ddl-auto: update`(개발/시연)로 생성한다. 시간이 허락하면 Flyway로 전환한다.

### 6.6 자원 상태 변경 시 기존 예약 처리 — **기본 차단 + 관리자 강제 처리 옵션**
- **결정**
  1. 관리자가 자원을 `MAINTENANCE`/`UNAVAILABLE`로 바꾸거나 비활성화할 때, 아직 시작하지 않은 활성 예약(`PENDING`/`CONFIRMED`, `startAt > now`)이 있으면 **기본적으로 `409 RESOURCE_HAS_ACTIVE_RESERVATIONS`로 차단**하고, 응답에 영향받는 예약 수/ID를 함께 준다.
  2. 관리자가 `force=true`와 `reason`(필수)을 함께 보내면 상태를 변경하고, 해당 예약들을 **일괄 `CANCELED`(관리자 취소)** 처리하며 사유를 각 예약에 기록한다.
  3. 이미 이용 중인 예약(`CONFIRMED`, `startAt <= now < endAt`)은 건드리지 않는다. 이용이 끝나면 관리자가 반납/노쇼로 처리한다.
  4. `AVAILABLE`로 되돌리는 변경은 항상 허용한다.
- **이유**
  - "유지 및 안내"만 하면 점검 중인 자원을 예약자가 그대로 쓰러 오는 의뢰서의 '상태 불투명' 문제가 그대로 남는다.
  - "무조건 일괄 취소"는 관리자의 실수 한 번에 여러 직원의 예약이 사라질 수 있다.
  - 기본 차단으로 실수를 막고, 의도가 분명할 때만 사유와 함께 일괄 처리하게 해 이력도 남는다. 직원은 내 예약 조회에서 취소 사유를 확인할 수 있다.

---

## 7. 비기능 요구사항

| ID | 분류 | 요구사항 | 확인 방법 |
|---|---|---|---|
| NFR-01 | 정합성 | 예약 생성 · 승인 · 상태 변경은 하나의 트랜잭션에서 처리한다. 예약 생성 시 자원 행에 비관적 락을 걸어 동시 요청에도 중복 예약이 생기지 않는다. | 동시 신청 통합 테스트(2개 스레드 → 1건 성공, 1건 409) |
| NFR-02 | 정합성 | 상태 전이 검증은 엔티티 메서드에서 수행해 서비스 어디서 호출해도 같은 규칙이 적용된다. | 상태 전이 단위 테스트 |
| NFR-03 | 보안 | 비밀번호 평문 저장 및 응답 노출 금지. 응답은 DTO로만 반환하고 엔티티를 직접 노출하지 않는다. | 응답 스키마 검토 |
| NFR-04 | 보안 | 관리자 API는 경로 + 역할로 분리하고, 예약 상세/취소는 서비스 계층에서 소유자를 검증한다. | IDOR 테스트 |
| NFR-05 | 보안 | `.env`와 실제 비밀번호는 Git에 커밋하지 않는다. `.env.example`만 커밋한다. | `.gitignore` 확인 |
| NFR-06 | 예측 가능성 | §5.1 상태 코드 규약을 모든 API에 일관되게 적용한다. 잘못된 입력은 절대 500이 아니다. | 에러 케이스 테스트 |
| NFR-07 | 이식성 | `docker compose up -d --build` 한 번으로 기동. 멀티 스테이지 Dockerfile로 이미지 안에서 빌드한다. | 깨끗한 환경에서 실행 확인 |
| NFR-08 | 성능 | 중복 검사 쿼리를 위해 `reservation(resource_id, status, start_at, end_at)` 인덱스를 둔다. | 실행 계획 확인(선택) |
| NFR-09 | 문서화 | README에 실행 방법, 시드 계정, Swagger 주소, 주요 정책 요약을 적는다. | README 확인 |

---

## 8. 데이터 모델 요약

| 엔티티 | 주요 필드 |
|---|---|
| `User` | id, email(UNIQUE), password(BCrypt), name, employeeNo(UNIQUE, 선택), role, createdAt |
| `Resource` (상속: JOINED, `docs/erd.md` §2.1) | id, type, name, description, location, status, approvalRequired, active, createdAt, updatedAt |
| └ `Room` | capacity, amenities(문자열 목록) |
| └ `Equipment` | category, modelName, assetNumber(UNIQUE) |
| `Reservation` | id, resource_id(FK), user_id(FK), startAt, endAt, purpose, status, rejectReason, cancelReason, canceledBy(USER/ADMIN), processedBy(FK, 마지막 처리 관리자), processedAt(마지막 처리 시각), createdAt, updatedAt |
| `AuditLog` (P2) | id, actorId, targetType, targetId, action, beforeValue, afterValue, reason, createdAt |

- 예약 처리(승인·반려·반납·노쇼·강제 취소)는 `processedBy` / `processedAt` 한 쌍으로 마지막 처리만 기록한다. 승인 후 반납되면 승인 시각은 덮어써진다. 단계별 이력이 필요하면 `AuditLog`(P2)로 남긴다.
- 상세 테이블 정의는 `docs/erd.md` 참고.
- 자원은 물리 삭제하지 않으므로 `Reservation → Resource` FK가 항상 유효하다.

---

## 9. 일정 및 범위 계획

| 날짜 | 목표 |
|---|---|
| 12/07 (월) | 요구사항 확정, ERD/API 설계, 프로젝트 골격, Docker Compose, 인증(세션 로그인) |
| 12/08 (화) | 자원 CRUD · 상태 변경 · 검색, 시드 데이터 |
| 12/09 (수) | 예약 신청 · 중복 차단 · 락, 취소/승인/반려/반납/노쇼 |
| 12/10 (목) | 공통 에러 처리, 검증, 필터/페이징, Swagger, 대시보드, 핵심 규칙 테스트 |
| 12/11 (금) | 버그 수정, README/문서 정리, 깨끗한 환경에서 compose 기동 확인, **18:00 전 main push** |

- P2 중에서는 **FR-EXT-01(핵심 규칙 테스트)** 만 우선 포함하고, 나머지는 12/10 저녁 기준 여유가 있을 때 진행한다.

---

## 10. 가정 및 제약
- 모든 사용자는 같은 시간대(KST)에서 사용한다.
- 이메일 인증, 비밀번호 찾기, 알림 발송은 범위 외다.
- 시작 시각이 지난 `PENDING`/`CONFIRMED` 예약을 자동으로 만료·노쇼 처리하는 배치는 두지 않고 관리자가 수동 처리한다.
- 관리자 계정 추가는 이번 버전에서 시드(환경변수)로만 가능하다.

## 11. 용어
| 용어 | 정의 |
|---|---|
| 자원 | 예약 대상인 회의실 또는 공용 장비 개체 |
| 유효 예약 | 중복 판정 대상인 `PENDING`, `CONFIRMED` 예약 |
| 소프트 삭제 | 행을 지우지 않고 `active=false`로 표시하는 비활성화 |
| 노쇼 | 확정된 예약 시간에 나타나지 않은 경우 |
| IDOR | 다른 사용자의 리소스 ID로 무단 접근하는 취약점 |

## 12. 변경 이력
| 버전 | 날짜 | 내용 |
|---|---|---|
| v0.1 | 2026-12-07 | 의뢰서 기반 초안 작성, 운영 정책 제안안 포함 |
| v0.2 | 2026-12-07 | 인증 방식을 JWT에서 세션 기반으로 변경, 로그아웃 API 추가, 쿠키·CSRF 정책 명시 |
| v0.5 | 2026-12-07 | 관리자 예약 불가 결정(FR-RSV-10), 역할 계층 없음 명시, API 권한 표기에 `로그인` 추가 |
| v0.4 | 2026-12-07 | API 명세 검토 반영: 관리자 자원 목록·상세 API 추가, 자원 수정 URL 유형별 분리, 에러 `details` 확장 필드, 비활성화 시 §6.6 적용, `approvalRequired` 기본값·변경 규칙, 등록 시 상태 `AVAILABLE` 고정, timestamp 형식 통일 |
| v0.3 | 2026-12-07 | ERD 검토 반영: 처리 시각 컬럼 통합, 장비 분류 목록, 사번 선택 입력, 입력값 길이 제한, 본인 취소 사유 선택 |

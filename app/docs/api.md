# API 명세서 초안 — 사내 회의실 · 공용 장비 예약 관리 시스템

| 항목 | 내용 |
|---|---|
| 기준 문서 | `docs/requirements.md` v0.5, `docs/erd.md` v0.2 |
| Base URL | `http://localhost:8080` (Docker Compose 기준) |
| 인증 | 세션 쿠키 `JSESSIONID` (requirements §6.1) |
| 형식 | 요청·응답 모두 `application/json; charset=UTF-8` |
| 실행 가능한 명세 | Swagger UI `/swagger-ui/index.html` (이 문서와 내용이 다르면 이 문서를 먼저 고친다) |
| 문서 버전 | v0.3 (초안) |

> **ERD와의 관계**: API는 테이블을 그대로 노출하지 않고 **DTO**로 주고받는다. 필드 이름·길이·enum 값은 ERD와 맞추되, 비밀번호 해시는 절대 응답에 넣지 않고, 예약 응답에는 자원 이름·유형과 신청자 이름을 함께 넣어 클라이언트가 추가 조회를 하지 않아도 되게 한다.
> **(추정)** 표시는 의뢰서·요구사항에 근거 없이 제가 정한 값입니다.

---

## 1. 공통 규약

### 1.1 권한 표기

| 표기 | 의미 |
|---|---|
| **비로그인** | 세션 없이 호출 가능 |
| **로그인** | 로그인한 사용자 누구나 (일반 직원 · 관리자 모두) |
| **USER** | 일반 직원(`ROLE_USER`)만. 관리자가 호출하면 `403 ACCESS_DENIED` |
| **USER(본인)** | 일반 직원 + 해당 데이터의 소유자만. 관리자는 예외로 허용되는 경우 따로 표시 |
| **ADMIN** | `ROLE_ADMIN`만. 일반 직원이 호출하면 `403 ACCESS_DENIED` |

- 관리자 전용 API는 모두 `/api/admin/**` 아래에 둔다 (Security 설정에서 경로 단위로 차단).
- 세션이 없거나 만료된 상태로 비로그인 외 API를 호출하면 `401 UNAUTHORIZED`.

### 1.2 인증 흐름 (세션)
1. `POST /api/auth/login` → 응답 헤더 `Set-Cookie: JSESSIONID=...; Path=/; HttpOnly; SameSite=Strict`
2. 이후 요청은 브라우저/클라이언트가 쿠키를 자동으로 보낸다. (curl: `-c cookie.txt` 로 저장, `-b cookie.txt` 로 전송)
3. Swagger UI: 로그인 API를 먼저 실행하면 같은 출처라서 이후 호출에 쿠키가 자동으로 실린다.
4. `POST /api/auth/logout` → 세션 즉시 무효화.

### 1.3 일시 · 페이징
- 일시: KST 기준 ISO-8601, 오프셋 없이 `2026-12-08T10:00:00`. 예약 시작/종료는 **분 단위**(초가 0이 아니면 `400`).
- 페이징 요청: `page`(0부터, 기본 0), `size`(기본 20, 최대 100), `sort`(예: `startAt,desc`).
- 페이징 응답 형식 **(추정: Spring `Page`를 그대로 쓰지 않고 감싼 DTO)**:
```json
{
  "content": [ ... ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3,
  "hasNext": true
}
```

### 1.4 HTTP 상태 코드 규칙

| 코드 | 사용 상황 |
|---|---|
| `200 OK` | 조회, 수정, 상태 변경 성공 (본문 있음) |
| `201 Created` | 회원가입, 자원 등록, 예약 신청 성공. `Location` 헤더에 생성된 리소스 URL |
| `204 No Content` | 본문 없는 성공 (로그아웃, 자원 비활성화) |
| `400 Bad Request` | 입력값 검증 실패, JSON/날짜 형식 오류, 정의되지 않은 enum, 시간 규칙 위반 |
| `401 Unauthorized` | 세션 없음/만료, 로그인 실패 |
| `403 Forbidden` | 역할 권한 부족, 타인 예약 접근 |
| `404 Not Found` | 존재하지 않거나 비활성화된 자원, 존재하지 않는 예약 |
| `409 Conflict` | 중복(이메일·사번·관리번호), 시간 중복, 잘못된 상태 전이, 예약 불가 자원, 예약 한도 초과 |
| `500 Internal Server Error` | 예상하지 못한 서버 오류만. 내부 메시지·스택트레이스는 응답에 넣지 않는다 |

판단 순서: **401 → 403(역할) → 400(입력 형식) → 404 → 403(소유자) → 409(비즈니스 규칙)**.
예) 다른 직원의 예약을 취소하려는데 그 예약이 이미 취소된 상태라면 `409`가 아니라 `403`.

### 1.5 공통 에러 응답 형식

```json
{
  "status": 409,
  "code": "RESERVATION_TIME_CONFLICT",
  "message": "해당 시간대에 이미 유효한 예약이 존재합니다.",
  "path": "/api/reservations",
  "timestamp": "2026-12-08T10:15:30",
  "errors": []
}
```

| 필드 | 설명 |
|---|---|
| `status` | HTTP 상태 코드 |
| `code` | 에러 식별 코드 (§1.6). 클라이언트는 메시지가 아니라 이 값으로 분기한다 |
| `message` | 사람이 읽을 수 있는 설명 (한국어) |
| `path` | 요청 경로 |
| `timestamp` | 발생 시각 (KST) |
| `errors` | 필드 검증 실패(`INVALID_INPUT`)일 때만 채움. 그 외에는 빈 배열 |

필드 검증 실패 예시:
```json
{
  "status": 400,
  "code": "INVALID_INPUT",
  "message": "입력값이 올바르지 않습니다.",
  "path": "/api/admin/resources/rooms",
  "timestamp": "2026-12-08T10:15:30",
  "errors": [
    { "field": "capacity", "rejectedValue": -3, "reason": "수용 인원은 1 이상이어야 합니다." },
    { "field": "name", "rejectedValue": null, "reason": "자원 이름은 필수입니다." }
  ]
}
```

401/403도 같은 형식으로 응답한다 (Spring Security의 `AuthenticationEntryPoint`, `AccessDeniedHandler`에서 직접 작성).

### 1.6 에러 코드 목록

| code | HTTP | 발생 상황 | 관련 FR |
|---|---|---|---|
| `INVALID_INPUT` | 400 | 필수값 누락, 길이·범위 위반, 형식 오류, 정의되지 않은 enum, 본문 JSON 파싱 실패 | FR-COM-01 |
| `INVALID_RESERVATION_TIME` | 400 | 과거 시각, 시작 ≥ 종료, 분 단위 아님, 최대 이용 시간 초과, 30일 이후 시작 | FR-RSV-02/03/09 |
| `UNAUTHORIZED` | 401 | 세션 없음/만료 | FR-AUTH-06 |
| `INVALID_CREDENTIALS` | 401 | 로그인 실패 (이메일·비밀번호 중 무엇이 틀렸는지 구분 안 함) | FR-AUTH-05 |
| `ACCESS_DENIED` | 403 | 관리자 API 호출, 타인 예약 조회·취소, 관리자의 예약 신청 | FR-AUTH-07, FR-FLOW-02/03, FR-RSV-10 |
| `RESOURCE_NOT_FOUND` | 404 | 자원 없음, 비활성 자원(직원 API) | FR-RES-07, FR-RSV-04 |
| `RESERVATION_NOT_FOUND` | 404 | 예약 없음 | FR-FLOW-01 |
| `DUPLICATE_EMAIL` | 409 | 이메일 중복 가입 | FR-AUTH-04 |
| `DUPLICATE_EMPLOYEE_NO` | 409 | 사번 중복 가입 | FR-AUTH-01 |
| `DUPLICATE_ASSET_NUMBER` | 409 | 장비 관리번호 중복 | FR-RES-02 |
| `RESOURCE_NOT_AVAILABLE` | 409 | `AVAILABLE`이 아닌 자원에 예약 신청 또는 승인 | FR-RSV-04 |
| `RESERVATION_TIME_CONFLICT` | 409 | 유효 예약과 시간 중복 | FR-RSV-05 |
| `RESERVATION_LIMIT_EXCEEDED` | 409 | 1인 활성 예약 5건 초과 | FR-RSV-09 |
| `INVALID_STATUS_TRANSITION` | 409 | 상태 전이표에 없는 전이 (시작 후 취소, 이미 취소된 예약 승인 등) | FR-FLOW-08 |
| `RESOURCE_HAS_ACTIVE_RESERVATIONS` | 409 | 시작 전 활성 예약이 남은 자원의 상태 변경·비활성화 (`force` 없이) | FR-RES-05/06, §6.6 |
| `INTERNAL_ERROR` | 500 | 서버 오류 | — |

---

## 2. 엔드포인트 목록

| # | Method | URL | 권한 | 설명 | 요구사항 ID |
|---|---|---|---|---|---|
| A1 | POST | `/api/auth/signup` | 비로그인 | 회원가입 (항상 USER 역할) | FR-AUTH-01~04 |
| A2 | POST | `/api/auth/login` | 비로그인 | 로그인, 세션 쿠키 발급 | FR-AUTH-05 |
| A3 | POST | `/api/auth/logout` | 로그인 | 로그아웃, 세션 무효화 | FR-AUTH-09 |
| U1 | GET | `/api/users/me` | 로그인 | 내 정보 조회 | FR-AUTH-08 |
| R1 | GET | `/api/resources` | 로그인 | 자원 목록·검색 (활성 자원만) | FR-RES-07, FR-RES-08 |
| R2 | GET | `/api/resources/{resourceId}` | 로그인 | 자원 상세 (비활성이면 404) | FR-RES-07 |
| R3 | GET | `/api/resources/{resourceId}/reservations?date=` | 로그인 | (P2) 특정 날짜의 예약된 시간대 | FR-EXT-02 |
| V1 | POST | `/api/reservations` | USER | 예약 신청 (관리자 불가) | FR-RSV-01~10 |
| V2 | GET | `/api/reservations/me` | USER | 내 예약 목록 (필터·페이징, 관리자 불가) | FR-FLOW-01, FR-FLOW-10 |
| V3 | GET | `/api/reservations/{reservationId}` | USER(본인) / ADMIN | 예약 상세 | FR-FLOW-01, FR-FLOW-02 |
| V4 | PATCH | `/api/reservations/{reservationId}/cancel` | USER(본인) | 예약 취소 (시작 전) | FR-FLOW-03 |
| AR1 | GET | `/api/admin/resources` | ADMIN | 관리자용 자원 목록 (비활성 포함 선택) | FR-RES-09 |
| AR2 | GET | `/api/admin/resources/{resourceId}` | ADMIN | 관리자용 자원 상세 (비활성도 조회) | FR-RES-09 |
| AR3 | POST | `/api/admin/resources/rooms` | ADMIN | 회의실 등록 | FR-RES-01, FR-RES-03 |
| AR4 | POST | `/api/admin/resources/equipments` | ADMIN | 장비 등록 | FR-RES-02, FR-RES-03 |
| AR5 | PUT | `/api/admin/resources/rooms/{resourceId}` | ADMIN | 회의실 정보 수정 | FR-RES-04 |
| AR6 | PUT | `/api/admin/resources/equipments/{resourceId}` | ADMIN | 장비 정보 수정 | FR-RES-04 |
| AR7 | PATCH | `/api/admin/resources/{resourceId}/status` | ADMIN | 자원 상태 변경 (강제 처리 옵션) | FR-RES-05, §6.6 |
| AR8 | DELETE | `/api/admin/resources/{resourceId}` | ADMIN | 자원 비활성화 (소프트 삭제) | FR-RES-06, §6.6 |
| AV1 | GET | `/api/admin/reservations` | ADMIN | 전체 예약 조회 (필터·페이징) | FR-FLOW-09, FR-FLOW-10 |
| AV2 | PATCH | `/api/admin/reservations/{reservationId}/approve` | ADMIN | 승인 | FR-FLOW-04 |
| AV3 | PATCH | `/api/admin/reservations/{reservationId}/reject` | ADMIN | 반려 (사유 필수) | FR-FLOW-05 |
| AV4 | PATCH | `/api/admin/reservations/{reservationId}/complete` | ADMIN | 반납/이용 완료 | FR-FLOW-06 |
| AV5 | PATCH | `/api/admin/reservations/{reservationId}/no-show` | ADMIN | 노쇼 처리 | FR-FLOW-07 |
| AD1 | GET | `/api/admin/dashboard` | ADMIN | (P1) 승인 대기 · 오늘 예약 · 반납 지연 | FR-FLOW-11 |

설계 메모
- 상태 변경은 `PATCH /{id}/{행위}` 형태로 둔다. `PATCH /{id}` + `{"status": "CONFIRMED"}`처럼 상태값을 직접 받으면 "취소된 예약을 승인" 같은 잘못된 전이를 막는 검증이 흩어지기 쉽기 때문이다. 행위별 URL은 상태 전이표(requirements §4.2)의 한 줄과 1:1로 대응한다.
- 수정 API는 유형별로 나눴다(AR5/AR6). 유형마다 필수 필드가 달라 DTO 검증(`@Valid`)을 단순하게 하기 위해서다. URL 유형과 실제 자원 유형이 다르면 `404 RESOURCE_NOT_FOUND`.
- **관리자는 예약을 신청할 수 없다** (requirements FR-RSV-10). 예약 신청·내 예약 목록·취소(V1, V2, V4)는 `ROLE_USER`만 호출할 수 있다. 역할 계층(`ADMIN`이 `USER`를 포함)은 두지 않으므로 Security 설정의 `hasRole("USER")`만으로 관리자가 차단된다.

---

## 3. 응답 DTO 정의

### 3.1 `UserResponse`
```json
{
  "id": 3,
  "email": "user1@liontech.com",
  "name": "김라이언",
  "employeeNo": "LT2024001",
  "role": "USER",
  "createdAt": "2026-12-07T09:00:00"
}
```
`password`는 어떤 응답에도 포함하지 않는다.

### 3.2 `ResourceResponse` (목록·상세 공통)
회의실:
```json
{
  "id": 1,
  "type": "ROOM",
  "name": "대회의실 A",
  "description": "16인 대회의실, 화상회의 가능",
  "location": "5층 501호",
  "status": "AVAILABLE",
  "reservable": true,
  "approvalRequired": false,
  "active": true,
  "room": {
    "capacity": 16,
    "amenities": ["화이트보드", "대형 모니터", "화상회의 카메라"]
  },
  "equipment": null
}
```
장비:
```json
{
  "id": 9,
  "type": "EQUIPMENT",
  "name": "노트북-01",
  "description": "개발·발표용 노트북",
  "location": "3층 총무팀",
  "status": "MAINTENANCE",
  "reservable": false,
  "approvalRequired": true,
  "active": true,
  "room": null,
  "equipment": {
    "category": "LAPTOP",
    "modelName": "MacBook Pro 14",
    "assetNumber": "LT-NB-001"
  }
}
```
- `reservable` = `active && status == AVAILABLE`. 직원이 "예약 불가" 안내를 바로 보여줄 수 있도록 서버가 계산해 준다 (FR-RES-07).
- 직원 API(R1, R2)는 `active=false` 자원을 반환하지 않으므로 `active`는 관리자 API에서만 의미가 있다.

### 3.3 `ReservationResponse`
```json
{
  "id": 101,
  "resource": {
    "id": 1,
    "name": "대회의실 A",
    "type": "ROOM",
    "location": "5층 501호"
  },
  "user": {
    "id": 3,
    "name": "김라이언",
    "email": "user1@liontech.com"
  },
  "startAt": "2026-12-08T10:00:00",
  "endAt": "2026-12-08T11:00:00",
  "purpose": "주간 스프린트 회의",
  "status": "CONFIRMED",
  "rejectReason": null,
  "cancelReason": null,
  "canceledBy": null,
  "processedAt": null,
  "createdAt": "2026-12-07T16:20:00"
}
```
- `resource`에는 비활성 자원이어도 이름이 나온다 (과거 이력 보존, FR-RES-06).
- `processedBy`(처리 관리자 ID)는 관리자 API 응답에서만 `"processedBy": { "id": 1, "name": "총무관리자" }`로 추가한다 **(추정)**.

---

## 4. 엔드포인트 상세

### A1. 회원가입 — `POST /api/auth/signup`
권한: 비로그인 · FR-AUTH-01~04

요청
```json
{
  "email": "user3@liontech.com",
  "password": "Passw0rd!",
  "name": "박사자",
  "employeeNo": "LT2024003"
}
```
| 필드 | 필수 | 규칙 |
|---|---|---|
| `email` | O | 이메일 형식, 최대 100자 |
| `password` | O | 8~64자 |
| `name` | O | 최대 50자 |
| `employeeNo` | X | 최대 20자, 입력 시 중복 불가 |

- 요청에 `role` 필드가 있어도 **무시**하고 항상 `USER`로 생성한다 (FR-AUTH-02). DTO에 `role` 필드를 두지 않는 방식으로 구현한다.

응답 `201 Created`, `Location: /api/users/me` → `UserResponse`

에러: `400 INVALID_INPUT`, `409 DUPLICATE_EMAIL`, `409 DUPLICATE_EMPLOYEE_NO`

### A2. 로그인 — `POST /api/auth/login`
권한: 비로그인 · FR-AUTH-05

요청
```json
{ "email": "user1@liontech.com", "password": "Passw0rd!" }
```
응답 `200 OK`
```
Set-Cookie: JSESSIONID=8F2C...; Path=/; HttpOnly; SameSite=Strict
```
본문: `UserResponse`

에러: `400 INVALID_INPUT`, `401 INVALID_CREDENTIALS`

### A3. 로그아웃 — `POST /api/auth/logout`
권한: 로그인 · FR-AUTH-09
응답 `204 No Content`. 이후 같은 쿠키로 호출하면 `401 UNAUTHORIZED`.

### U1. 내 정보 — `GET /api/users/me`
권한: 로그인 · FR-AUTH-08 · 응답 `200 OK` → `UserResponse`

### R1. 자원 목록 · 검색 — `GET /api/resources`
권한: 로그인 · FR-RES-07, FR-RES-08

| 쿼리 파라미터 | 타입 | 설명 |
|---|---|---|
| `type` | `ROOM` \| `EQUIPMENT` | 유형 |
| `status` | `AVAILABLE` \| `MAINTENANCE` \| `UNAVAILABLE` | 상태 |
| `minCapacity` | int ≥ 1 | 최소 수용 인원 (회의실만 해당. 지정하면 장비는 결과에서 빠짐) |
| `category` | 장비 분류 enum | 장비 분류 |
| `keyword` | string | 이름 또는 위치 부분 일치 |
| `page`, `size`, `sort` | | 기본 정렬 `name,asc` |

예) `GET /api/resources?type=ROOM&minCapacity=8&keyword=5층&page=0&size=10`

응답 `200 OK` → `ResourceResponse` 페이지. 비활성 자원은 포함하지 않는다.

에러: `400 INVALID_INPUT` (예: `type=CAR`, `minCapacity=-1`)

### R2. 자원 상세 — `GET /api/resources/{resourceId}`
권한: 로그인 · 응답 `200 OK` → `ResourceResponse` · 에러: `404 RESOURCE_NOT_FOUND`(없음 또는 비활성)

### R3. (P2) 날짜별 예약된 시간대 — `GET /api/resources/{resourceId}/reservations?date=2026-12-08`
권한: 로그인 · FR-EXT-02
응답 `200 OK` — 개인정보 없이 시간만 반환
```json
{
  "resourceId": 1,
  "date": "2026-12-08",
  "reservedSlots": [
    { "startAt": "2026-12-08T10:00:00", "endAt": "2026-12-08T11:00:00", "status": "CONFIRMED" },
    { "startAt": "2026-12-08T14:00:00", "endAt": "2026-12-08T15:30:00", "status": "PENDING" }
  ]
}
```

### V1. 예약 신청 — `POST /api/reservations`
권한: USER (관리자 호출 시 `403 ACCESS_DENIED`) · FR-RSV-01~10

요청
```json
{
  "resourceId": 1,
  "startAt": "2026-12-08T10:00:00",
  "endAt": "2026-12-08T11:00:00",
  "purpose": "주간 스프린트 회의"
}
```
| 필드 | 필수 | 규칙 |
|---|---|---|
| `resourceId` | O | 존재하는 활성 자원 |
| `startAt` | O | 현재보다 미래, 분 단위, 30일 이내 |
| `endAt` | O | `startAt`보다 나중, 회의실 최대 4시간 / 장비 최대 72시간 |
| `purpose` | O | 최대 200자 |

처리 순서 (한 트랜잭션)
1. 입력 형식 검증 → `400 INVALID_INPUT`
2. 시간 규칙 검증 → `400 INVALID_RESERVATION_TIME`
3. 자원 행 비관적 락 조회 → 없음/비활성 `404 RESOURCE_NOT_FOUND`, `AVAILABLE` 아님 `409 RESOURCE_NOT_AVAILABLE`
4. 1인 활성 예약 수 확인 → `409 RESERVATION_LIMIT_EXCEEDED`
5. 시간 중복 검사 → `409 RESERVATION_TIME_CONFLICT`
6. 저장. 자원의 `approvalRequired`가 true면 `PENDING`, false면 `CONFIRMED`

응답 `201 Created`, `Location: /api/reservations/101` → `ReservationResponse`
```json
{ "id": 101, "resource": { "id": 1, "name": "대회의실 A", "type": "ROOM", "location": "5층 501호" },
  "startAt": "2026-12-08T10:00:00", "endAt": "2026-12-08T11:00:00",
  "purpose": "주간 스프린트 회의", "status": "CONFIRMED", "...": "..." }
```

시간 중복 예시 (기존 예약 10:00~11:00 `CONFIRMED`)
| 신청 시간 | 결과 |
|---|---|
| 10:30 ~ 11:30 (부분 겹침) | `409 RESERVATION_TIME_CONFLICT` |
| 10:15 ~ 10:45 (포함) | `409` |
| 09:00 ~ 12:00 (감쌈) | `409` |
| 11:00 ~ 12:00 (맞닿음) | `201` |
| 09:00 ~ 10:00 (맞닿음) | `201` |

### V2. 내 예약 목록 — `GET /api/reservations/me`
권한: USER · FR-FLOW-01, FR-FLOW-10

| 쿼리 파라미터 | 설명 |
|---|---|
| `status` | 예약 상태 (여러 개는 `status=PENDING&status=CONFIRMED`) |
| `from`, `to` | 기간 (`startAt`이 `from` 이상, `to` 미만). 형식 `2026-12-01T00:00:00` |
| `resourceId` | 자원 |
| `page`, `size`, `sort` | 기본 정렬 `startAt,desc` |

응답 `200 OK` → `ReservationResponse` 페이지 (본인 것만)

### V3. 예약 상세 — `GET /api/reservations/{reservationId}`
권한: USER(본인) / ADMIN · FR-FLOW-01, FR-FLOW-02
응답 `200 OK` → `ReservationResponse`
에러: `404 RESERVATION_NOT_FOUND`, `403 ACCESS_DENIED`(다른 직원의 예약)

### V4. 예약 취소 — `PATCH /api/reservations/{reservationId}/cancel`
권한: USER(본인) · FR-FLOW-03

요청 (본문 생략 가능)
```json
{ "reason": "회의 일정 변경" }
```
응답 `200 OK` → `ReservationResponse` (`status: "CANCELED"`, `canceledBy: "USER"`)

에러
| 상황 | 응답 |
|---|---|
| 다른 직원의 예약 | `403 ACCESS_DENIED` |
| 이미 시작된 예약, 종료 상태(`CANCELED`/`REJECTED`/`COMPLETED`/`NO_SHOW`) | `409 INVALID_STATUS_TRANSITION` |
| 사유 500자 초과 | `400 INVALID_INPUT` |

### AR1. 관리자 자원 목록 — `GET /api/admin/resources`
권한: ADMIN · FR-RES-09
R1의 파라미터 + `includeInactive`(boolean, 기본 false). 응답은 `ResourceResponse` 페이지.

### AR2. 관리자 자원 상세 — `GET /api/admin/resources/{resourceId}`
권한: ADMIN · 비활성 자원도 조회된다.

### AR3. 회의실 등록 — `POST /api/admin/resources/rooms`
권한: ADMIN · FR-RES-01, FR-RES-03

요청
```json
{
  "name": "중회의실 B",
  "description": "8인 회의실",
  "location": "4층 402호",
  "capacity": 8,
  "amenities": ["화이트보드", "TV"],
  "approvalRequired": false
}
```
| 필드 | 필수 | 규칙 |
|---|---|---|
| `name` | O | 최대 100자 |
| `description` | X | 최대 1,000자 |
| `location` | O | 최대 100자 |
| `capacity` | O | 1 이상 |
| `amenities` | X | 항목당 최대 50자, 중복 항목은 하나로 합침 |
| `approvalRequired` | X | 생략 시 `false` |

- `status`는 받지 않는다. 등록 시 항상 `AVAILABLE`, 변경은 AR7로만 한다.

응답 `201 Created`, `Location: /api/admin/resources/7` → `ResourceResponse`
에러: `400 INVALID_INPUT`

### AR4. 장비 등록 — `POST /api/admin/resources/equipments`
권한: ADMIN · FR-RES-02, FR-RES-03

요청
```json
{
  "name": "노트북-04",
  "description": "발표용",
  "location": "3층 총무팀",
  "category": "LAPTOP",
  "modelName": "MacBook Air 13",
  "assetNumber": "LT-NB-004",
  "approvalRequired": true
}
```
`category`: `LAPTOP` | `PROJECTOR` | `CAMERA` | `TEST_DEVICE` | `MICROPHONE` | `ETC`. `approvalRequired` 생략 시 `true`.

응답 `201 Created` → `ResourceResponse`
에러: `400 INVALID_INPUT`(예: `category: "CAR"`), `409 DUPLICATE_ASSET_NUMBER`

### AR5 / AR6. 자원 수정 — `PUT /api/admin/resources/rooms/{id}`, `PUT /api/admin/resources/equipments/{id}`
권한: ADMIN · FR-RES-04
요청 본문은 AR3/AR4와 같다 (전체 교체). `type`·`status`·`active`는 이 API로 바꿀 수 없다.
응답 `200 OK` → `ResourceResponse`
에러: `400`, `404 RESOURCE_NOT_FOUND`(없음, 또는 URL 유형과 자원 유형 불일치), `409 DUPLICATE_ASSET_NUMBER`

- `approvalRequired`를 바꿔도 **이미 신청된 예약의 상태는 바뀌지 않는다** **(추정)**.

### AR7. 자원 상태 변경 — `PATCH /api/admin/resources/{resourceId}/status`
권한: ADMIN · FR-RES-05, requirements §6.6

요청
```json
{ "status": "MAINTENANCE", "force": false, "reason": "프로젝터 램프 교체" }
```
| 필드 | 필수 | 규칙 |
|---|---|---|
| `status` | O | `AVAILABLE` \| `MAINTENANCE` \| `UNAVAILABLE` |
| `force` | X | 기본 `false` |
| `reason` | `force=true`일 때 필수 | 최대 500자. 강제 취소되는 예약의 `cancelReason`으로 저장 |

동작
| 경우 | 결과 |
|---|---|
| `AVAILABLE`로 변경 | 항상 `200` |
| 시작 전 활성 예약(`PENDING`/`CONFIRMED`, `startAt > now`) 없음 | `200` |
| 시작 전 활성 예약 있음, `force=false` | `409 RESOURCE_HAS_ACTIVE_RESERVATIONS` + 영향 예약 목록 |
| 시작 전 활성 예약 있음, `force=true` + `reason` | `200`, 해당 예약들을 `CANCELED`(`canceledBy: ADMIN`) 처리 |
| 이미 이용 중인 예약 | 건드리지 않음 |

409 응답 예시 (공통 형식 + `details` 확장 **(추정)**)
```json
{
  "status": 409,
  "code": "RESOURCE_HAS_ACTIVE_RESERVATIONS",
  "message": "시작 전 예약 2건이 있어 상태를 변경할 수 없습니다. force=true와 사유를 함께 보내면 일괄 취소됩니다.",
  "path": "/api/admin/resources/1/status",
  "timestamp": "2026-12-08T09:00:00",
  "errors": [],
  "details": { "affectedReservationIds": [101, 105] }
}
```
200 응답 예시
```json
{
  "resource": { "id": 1, "name": "대회의실 A", "status": "MAINTENANCE", "reservable": false, "...": "..." },
  "canceledReservationIds": [101, 105]
}
```

### AR8. 자원 비활성화 — `DELETE /api/admin/resources/{resourceId}?force=false&reason=`
권한: ADMIN · FR-RES-06, §6.6
- `active=false`로만 바꾼다(물리 삭제 없음). 시작 전 활성 예약 처리 규칙은 AR7과 같다.
- 응답 `204 No Content`. 이미 비활성이면 `204` (멱등).
- 에러: `404 RESOURCE_NOT_FOUND`, `409 RESOURCE_HAS_ACTIVE_RESERVATIONS`
- DELETE 본문은 클라이언트에 따라 무시되므로 `force`, `reason`은 쿼리 파라미터로 받는다.

### AV1. 전체 예약 조회 — `GET /api/admin/reservations`
권한: ADMIN · FR-FLOW-09, FR-FLOW-10
V2의 파라미터 + `userId`. 응답 `ReservationResponse` 페이지 (`processedBy` 포함).

### AV2. 승인 — `PATCH /api/admin/reservations/{reservationId}/approve`
권한: ADMIN · FR-FLOW-04
본문 없음. 응답 `200 OK` → `ReservationResponse` (`status: "CONFIRMED"`)
에러
| 상황 | 응답 |
|---|---|
| `PENDING`이 아님 | `409 INVALID_STATUS_TRANSITION` |
| 시작 시각이 이미 지남 | `409 INVALID_STATUS_TRANSITION` |
| 자원이 `AVAILABLE`이 아니거나 비활성 | `409 RESOURCE_NOT_AVAILABLE` |

### AV3. 반려 — `PATCH /api/admin/reservations/{reservationId}/reject`
권한: ADMIN · FR-FLOW-05
요청
```json
{ "reason": "해당 장비는 외부 행사용으로 이미 반출 예정입니다." }
```
응답 `200 OK` → `ReservationResponse` (`status: "REJECTED"`, `rejectReason` 포함)
에러: `400 INVALID_INPUT`(사유 누락·공백·500자 초과), `409 INVALID_STATUS_TRANSITION`(`PENDING` 아님)

### AV4. 반납/이용 완료 — `PATCH /api/admin/reservations/{reservationId}/complete`
권한: ADMIN · FR-FLOW-06
본문 없음. 응답 `200 OK` (`status: "COMPLETED"`, `processedAt` = 처리 시각)
에러: `409 INVALID_STATUS_TRANSITION` (`CONFIRMED`가 아니거나 아직 시작 전)

### AV5. 노쇼 — `PATCH /api/admin/reservations/{reservationId}/no-show`
권한: ADMIN · FR-FLOW-07
본문 없음. 응답 `200 OK` (`status: "NO_SHOW"`)
에러: `409 INVALID_STATUS_TRANSITION` (`CONFIRMED`가 아니거나 아직 시작 전)

### AD1. (P1) 관리자 대시보드 — `GET /api/admin/dashboard`
권한: ADMIN · FR-FLOW-11
응답 `200 OK`
```json
{
  "date": "2026-12-08",
  "pendingCount": 3,
  "pendingReservations": [ { "id": 110, "resource": { "name": "DSLR-01" }, "user": { "name": "박사자" }, "startAt": "2026-12-09T13:00:00", "...": "..." } ],
  "todayReservations": [ "...ReservationResponse (오늘 시작, PENDING/CONFIRMED)" ],
  "overdueReservations": [ "...ReservationResponse (CONFIRMED 이면서 endAt < now, 반납 지연)" ]
}
```
목록은 각각 최대 20건 **(추정)**. 더 보려면 AV1 필터를 쓴다.

---

## 5. 요구사항 ID 매핑 (역방향)

| 요구사항 ID | 엔드포인트 |
|---|---|
| FR-AUTH-01~04 | A1 |
| FR-AUTH-05 | A2 |
| FR-AUTH-06 | 비로그인 외 전체 (401) |
| FR-AUTH-07 | `/api/admin/**` 전체 (403) |
| FR-AUTH-08 | U1 |
| FR-AUTH-09 | A3 |
| FR-RES-01 | AR3 |
| FR-RES-02 | AR4 |
| FR-RES-03 | AR3, AR4 |
| FR-RES-04 | AR5, AR6 |
| FR-RES-05 | AR7 |
| FR-RES-06 | AR8 |
| FR-RES-07 | R1, R2 |
| FR-RES-08 | R1 |
| FR-RES-09 | AR1, AR2 |
| FR-RSV-01~10 | V1 |
| FR-FLOW-01 | V2, V3 |
| FR-FLOW-02 | V3 |
| FR-FLOW-03 | V4 |
| FR-FLOW-04 | AV2 |
| FR-FLOW-05 | AV3 |
| FR-FLOW-06 | AV4 |
| FR-FLOW-07 | AV5 |
| FR-FLOW-08 | V4, AV2~AV5 |
| FR-FLOW-09 | AV1 |
| FR-FLOW-10 | V2, AV1 |
| FR-FLOW-11 | AD1 |
| FR-COM-01, 02 | 전체 (§1.5, §1.6) |
| FR-COM-03 | Swagger UI |
| FR-EXT-02 | R3 |

---

## 6. requirements.md와 맞춰 볼 점

API를 정리하면서 생긴 차이입니다. **8개 모두 requirements.md에 반영했습니다 (1~3, 5~8번은 v0.4, 4번은 v0.5).**

| # | 내용 | 제안 |
|---|---|---|
| 1 | requirements §5.6 API 초안에 관리자 자원 목록·상세(AR1, AR2)가 없습니다. FR-RES-09(비활성 포함 조회)를 처리할 곳이 필요합니다. | §5.6에 AR1, AR2 추가 |
| 2 | requirements §5.6은 자원 수정을 `PUT /api/admin/resources/{id}` 하나로 적었지만, API 명세는 유형별로 나눴습니다(AR5, AR6). | §5.6을 유형별 URL로 수정 |
| 3 | 자원 상태 변경 API의 `force`, `reason` 필드와 409 응답의 `details`(영향 예약 ID) 확장이 requirements §5.2 에러 형식에 없습니다. | §5.2에 "`details`는 선택 확장 필드" 문구 추가 |
| 4 | 관리자도 예약을 신청할 수 있는지 정해져 있지 않습니다. | **결정: 관리자 예약 불가.** requirements v0.5 FR-RSV-10으로 반영 |
| 5 | 자원 비활성화(DELETE)에도 §6.6 강제 처리 규칙을 적용한다고 requirements FR-RES-06에 명시돼 있지 않습니다. | FR-RES-06 수용 기준에 §6.6 적용 추가 |
| 6 | `approvalRequired` 변경 시 기존 예약 상태를 바꾸지 않는다는 규칙이 없습니다. | FR-RES-04에 추가 |
| 7 | 회의실 등록 시 `approvalRequired` 기본값(회의실 false, 장비 true)을 요청에서 생략할 수 있다는 점, 등록 시 상태는 항상 `AVAILABLE`이라는 점이 요구사항에 없습니다. | FR-RES-01/02에 추가 |
| 8 | requirements §5.2 에러 예시의 `timestamp`는 `+09:00` 오프셋이 붙어 있지만, §5.4는 오프셋 없는 형식입니다. | 오프셋 없는 형식으로 통일 (이 문서 기준) |

## 7. 변경 이력
| 버전 | 날짜 | 내용 |
|---|---|---|
| v0.1 | 2026-12-07 | requirements v0.3, erd v0.2 기준 초안 |
| v0.2 | 2026-12-07 | 6절 1~3, 5~8번 requirements v0.4 반영 완료 표시, 4번 보류 |
| v0.3 | 2026-12-07 | 관리자 예약 불가 결정 반영: 권한 표기에 `로그인` 추가, V1·V2·V4는 `ROLE_USER` 전용 |

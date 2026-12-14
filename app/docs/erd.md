# ERD 초안 — 사내 회의실 · 공용 장비 예약 관리 시스템

| 항목 | 내용 |
|---|---|
| 기준 문서 | `docs/requirements.md` v0.3 (세션 인증, 자원별 승인 여부, 장비 개체 단위, 소프트 삭제) |
| DB | MySQL 8.x, InnoDB, `utf8mb4`, 타임존 `Asia/Seoul` |
| ORM | Spring Data JPA (Hibernate) |
| 문서 버전 | v0.2 (초안) |

> 표시 규칙: **(추정)** 은 의뢰서·요구사항에 근거가 없어 제가 정한 값입니다. 길이 제한 등은 바꿔도 됩니다.

---

## 1. 한눈에 보기

```mermaid
erDiagram
    users ||--o{ reservations : "신청한다"
    users ||--o{ reservations : "처리한다(관리자)"
    resources ||--o{ reservations : "예약된다"
    resources ||--o| rooms : "회의실 상세"
    resources ||--o| equipments : "장비 상세"
    rooms ||--o{ room_amenities : "비품을 가진다"

    users {
        BIGINT id PK
        VARCHAR email UK
        VARCHAR password
        VARCHAR name
        VARCHAR employee_no UK
        VARCHAR role
        DATETIME created_at
        DATETIME updated_at
    }
    resources {
        BIGINT id PK
        VARCHAR type
        VARCHAR name
        VARCHAR description
        VARCHAR location
        VARCHAR status
        BOOLEAN approval_required
        BOOLEAN active
        DATETIME created_at
        DATETIME updated_at
    }
    rooms {
        BIGINT resource_id PK,FK
        INT capacity
    }
    room_amenities {
        BIGINT room_id FK
        VARCHAR amenity
    }
    equipments {
        BIGINT resource_id PK,FK
        VARCHAR category
        VARCHAR model_name
        VARCHAR asset_number UK
    }
    reservations {
        BIGINT id PK
        BIGINT resource_id FK
        BIGINT user_id FK
        DATETIME start_at
        DATETIME end_at
        VARCHAR purpose
        VARCHAR status
        VARCHAR reject_reason
        VARCHAR cancel_reason
        VARCHAR canceled_by
        BIGINT processed_by FK
        DATETIME processed_at
        DATETIME created_at
        DATETIME updated_at
    }
```

- 관계 요약
  - 직원 1명은 예약을 여러 건 가진다 (`users 1 : N reservations`).
  - 자원 1개는 예약을 여러 건 가진다 (`resources 1 : N reservations`).
  - 자원 1개는 회의실 상세 **또는** 장비 상세 중 하나만 가진다 (`resources 1 : 0..1 rooms / equipments`).
  - 회의실 1개는 비품을 여러 개 가진다 (`rooms 1 : N room_amenities`).
- 세션은 **DB 테이블이 없습니다.** 세션 인증은 톰캣 메모리에 저장합니다(requirements §6.1). 나중에 Spring Session + Redis로 전환하더라도 세션은 Redis에 저장되므로 MySQL 스키마는 바뀌지 않습니다.

---

## 2. 핵심 설계 결정

### 2.1 자원 상속 구조 — **JOINED (공통 테이블 + 유형별 테이블)**
회의실과 장비는 "예약 대상"이라는 공통점이 있지만 고유 속성이 다릅니다. JPA에서 이것을 표현하는 방법은 세 가지입니다.

| 방식 | 구조 | 장점 | 단점 |
|---|---|---|---|
| SINGLE_TABLE | `resources` 한 테이블에 모든 컬럼 | 조인이 없어 단순·빠름 | `capacity`, `asset_number` 등이 다른 유형에서는 항상 NULL → **NOT NULL 제약을 걸 수 없음** |
| **JOINED (채택)** | `resources` + `rooms` + `equipments` | 유형별 컬럼에 NOT NULL·UNIQUE 제약을 걸 수 있고 테이블이 정규화됨 | 상세 조회 시 조인 1번 |
| TABLE_PER_CLASS | `rooms`, `equipments`만 따로 | 테이블이 독립적 | 예약이 "어느 테이블의 자원인지" 하나의 FK로 가리킬 수 없음 → 예약 FK 설계가 깨짐 |

**JOINED를 고른 이유**
1. 예약(`reservations.resource_id`)이 회의실이든 장비든 **하나의 FK로 `resources`를 가리킬 수 있습니다.** 중복 검사 쿼리도 한 테이블 기준으로 단순해집니다.
2. 회의실의 수용 인원, 장비의 관리번호에 **DB 레벨 NOT NULL / UNIQUE**를 걸 수 있어 데이터 정합성을 DB가 한 번 더 지켜 줍니다.
3. 자원 수가 30개 안팎이라 조인 비용은 의미가 없습니다.

JPA 매핑: `@Entity @Inheritance(strategy = JOINED) abstract class Resource`, `Room extends Resource`, `Equipment extends Resource`. 자식 테이블의 PK가 곧 부모 FK(`resource_id`)입니다. `resources.type` 컬럼은 `@DiscriminatorColumn`으로 사용합니다.

### 2.2 회의실 비품 — 별도 테이블 `room_amenities`
비품(화이트보드, 대형 모니터 등)은 개수가 정해져 있지 않은 목록입니다. 한 컬럼에 `"화이트보드,모니터"`처럼 넣으면 검색·수정이 어렵고 정규화 규칙(1정규형)에도 어긋나므로 별도 테이블로 뺍니다. JPA에서는 `@ElementCollection` 한 줄로 매핑됩니다.

### 2.3 장비는 개체 단위 (requirements §6.3)
`노트북-01`, `노트북-02`가 각각 `resources` 행 하나입니다. 재고 수량 컬럼이 없으므로 **회의실과 똑같은 중복 검사 쿼리**를 씁니다. 같은 종류끼리 묶어 검색할 때는 `equipments.category`를 씁니다.

### 2.4 소프트 삭제 — `resources.active`
자원을 DELETE 하지 않고 `active = false`로 바꿉니다. 예약이 자원을 FK로 참조하므로, 물리 삭제를 하면 FK 제약 때문에 삭제가 실패하거나(또는 CASCADE 시) 과거 예약 이력이 사라집니다. 사용자(`users`)는 이번 범위에 탈퇴 기능이 없으므로 삭제 플래그를 두지 않았습니다 **(추정)**.

### 2.5 상태값은 문자열(enum)로 저장
`role`, `type`, `status` 등은 `VARCHAR` + JPA `@Enumerated(EnumType.STRING)`으로 저장합니다. 숫자(ORDINAL)로 저장하면 enum 순서를 바꿀 때 기존 데이터의 의미가 바뀌는 사고가 나기 때문입니다. MySQL `ENUM` 타입은 값 추가 시 ALTER가 필요해 쓰지 않습니다.

### 2.6 시간 중복 검사와 인덱스
중복 검사 쿼리(requirements FR-RSV-05):
```sql
SELECT COUNT(*) FROM reservations
WHERE resource_id = :resourceId
  AND status IN ('PENDING', 'CONFIRMED')
  AND start_at < :newEndAt
  AND end_at   > :newStartAt;
```
이 쿼리가 빠르도록 `(resource_id, status, start_at, end_at)` 복합 인덱스를 둡니다. 동시 요청 방어는 이 쿼리 전에 **`resources` 행을 `SELECT ... FOR UPDATE`로 잠그는 방식**입니다(JPA `@Lock(PESSIMISTIC_WRITE)`). 같은 자원에 대한 신청이 줄을 서게 되어 두 요청이 동시에 "겹치는 예약 없음"을 보고 둘 다 저장하는 문제를 막습니다.

> 참고: MySQL에는 "시간 범위가 겹치면 안 된다"는 제약(PostgreSQL의 EXCLUDE 같은 것)이 없어서, 중복 방지는 애플리케이션의 락 + 검사로 보장합니다.

### 2.7 날짜 타입은 `DATETIME`
`TIMESTAMP`는 2038년 한계가 있고 세션 타임존에 따라 값이 변환됩니다. 시스템이 KST 단일 시간대이므로(requirements §5.4) `DATETIME` + Java `LocalDateTime`을 씁니다.

---

## 3. 테이블 정의

### 3.1 `users` — 회원

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `email` | VARCHAR(100) | NOT NULL, **UNIQUE** | 로그인 ID. 중복 가입 차단(FR-AUTH-04) |
| `password` | VARCHAR(100) | NOT NULL | BCrypt 해시(60자). 여유 있게 100 |
| `name` | VARCHAR(50) | NOT NULL | |
| `employee_no` | VARCHAR(20) | NULL, **UNIQUE** | 사번. 선택 입력 **(추정)** |
| `role` | VARCHAR(20) | NOT NULL, DEFAULT `'USER'` | `USER` / `ADMIN` |
| `created_at` | DATETIME(6) | NOT NULL | |
| `updated_at` | DATETIME(6) | NOT NULL | |

- MySQL UNIQUE 인덱스는 NULL 여러 개를 허용하므로 사번을 비워 둔 직원이 여럿이어도 됩니다.

### 3.2 `resources` — 자원 공통

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `type` | VARCHAR(20) | NOT NULL | `ROOM` / `EQUIPMENT` (상속 구분 컬럼) |
| `name` | VARCHAR(100) | NOT NULL | 예: `대회의실 A`, `노트북-01` |
| `description` | VARCHAR(1000) | NULL | |
| `location` | VARCHAR(100) | NOT NULL | 예: `5층 501호` |
| `status` | VARCHAR(20) | NOT NULL, DEFAULT `'AVAILABLE'` | `AVAILABLE` / `MAINTENANCE` / `UNAVAILABLE` |
| `approval_required` | BOOLEAN | NOT NULL | 회의실 기본 false, 장비 기본 true (§6.2) |
| `active` | BOOLEAN | NOT NULL, DEFAULT TRUE | false = 소프트 삭제 |
| `created_at` | DATETIME(6) | NOT NULL | |
| `updated_at` | DATETIME(6) | NOT NULL | |

인덱스: `idx_resources_active_type_status (active, type, status)` — 직원용 목록/필터 조회용.
자원 이름은 UNIQUE로 두지 않았습니다 **(추정)**. 비활성화된 자원과 같은 이름으로 새 자원을 등록하는 경우가 있기 때문입니다.

### 3.3 `rooms` — 회의실 상세

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `resource_id` | BIGINT | PK, FK → `resources.id` | 부모와 같은 ID |
| `capacity` | INT | NOT NULL, CHECK (`capacity` > 0) | 수용 인원 |

### 3.4 `room_amenities` — 회의실 비품

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `room_id` | BIGINT | NOT NULL, FK → `rooms.resource_id` | |
| `amenity` | VARCHAR(50) | NOT NULL | 예: `화이트보드`, `대형 모니터` |

PK: (`room_id`, `amenity`) — 같은 회의실에 같은 비품이 중복 등록되지 않음.

### 3.5 `equipments` — 장비 상세

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `resource_id` | BIGINT | PK, FK → `resources.id` | |
| `category` | VARCHAR(30) | NOT NULL | `LAPTOP`, `PROJECTOR`, `CAMERA`, `TEST_DEVICE`, `MICROPHONE`, `ETC` **(추정: enum 목록)** |
| `model_name` | VARCHAR(100) | NOT NULL | 예: `MacBook Pro 14 M3` |
| `asset_number` | VARCHAR(50) | NOT NULL, **UNIQUE** | 관리번호/시리얼. 중복 시 `409 DUPLICATE_ASSET_NUMBER` |

### 3.6 `reservations` — 예약

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `resource_id` | BIGINT | NOT NULL, FK → `resources.id` | |
| `user_id` | BIGINT | NOT NULL, FK → `users.id` | 신청자 |
| `start_at` | DATETIME | NOT NULL | 분 단위 |
| `end_at` | DATETIME | NOT NULL, CHECK (`end_at` > `start_at`) | DB 차원의 2차 방어 |
| `purpose` | VARCHAR(200) | NOT NULL | 사용 목적 |
| `status` | VARCHAR(20) | NOT NULL | `PENDING` / `CONFIRMED` / `REJECTED` / `CANCELED` / `COMPLETED` / `NO_SHOW` |
| `reject_reason` | VARCHAR(500) | NULL | 반려 시 필수(애플리케이션에서 검증) |
| `cancel_reason` | VARCHAR(500) | NULL | 관리자 강제 취소 시 필수, 본인 취소 시 선택 |
| `canceled_by` | VARCHAR(10) | NULL | `USER` / `ADMIN` |
| `processed_by` | BIGINT | NULL, FK → `users.id` | 마지막으로 승인/반려/반납/노쇼/강제취소를 처리한 관리자 |
| `processed_at` | DATETIME(6) | NULL | 위 처리 시각 (반납 완료 시각 포함) |
| `created_at` | DATETIME(6) | NOT NULL | 신청 시각 |
| `updated_at` | DATETIME(6) | NOT NULL | |

인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `idx_rsv_overlap` | (`resource_id`, `status`, `start_at`, `end_at`) | 중복 검사, 자원별 예약 조회 |
| `idx_rsv_user_start` | (`user_id`, `start_at`) | 내 예약 목록, 1인 활성 예약 수 |
| `idx_rsv_status_start` | (`status`, `start_at`) | 관리자 승인 대기·오늘 예약·반납 지연 |

FK는 모두 `ON DELETE RESTRICT`(기본값). 자원·회원을 물리 삭제하지 않으므로 CASCADE를 쓰지 않습니다.

### 3.7 `audit_logs` — 감사 로그 (P2, 선택)

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `actor_id` | BIGINT | NOT NULL, FK → `users.id` | 행위자 |
| `target_type` | VARCHAR(20) | NOT NULL | `RESOURCE` / `RESERVATION` |
| `target_id` | BIGINT | NOT NULL | FK 없음(대상 테이블이 둘이라) |
| `action` | VARCHAR(30) | NOT NULL | `STATUS_CHANGE`, `APPROVE`, `REJECT`, `COMPLETE`, `NO_SHOW`, `FORCE_CANCEL` 등 |
| `before_value` | VARCHAR(50) | NULL | 예: `AVAILABLE` |
| `after_value` | VARCHAR(50) | NULL | 예: `MAINTENANCE` |
| `reason` | VARCHAR(500) | NULL | |
| `created_at` | DATETIME(6) | NOT NULL | |

시간이 없으면 생략합니다. 위 `reservations.processed_by / processed_at`만으로도 "마지막 처리자"는 남습니다.

---

## 4. dbdiagram.io DBML (erd.png 만들기용)

1. https://dbdiagram.io/d 에 접속해 왼쪽 편집기에 아래 코드를 붙여 넣습니다.
2. 오른쪽에 다이어그램이 그려지면 상단 **Export → PNG**로 저장해 `docs/erd.png`로 커밋합니다.

```dbml
Project reservation_system {
  database_type: 'MySQL'
  Note: '사내 회의실 · 공용 장비 예약 관리 시스템'
}

Table users {
  id bigint [pk, increment]
  email varchar(100) [not null, unique]
  password varchar(100) [not null, note: 'BCrypt hash']
  name varchar(50) [not null]
  employee_no varchar(20) [unique, note: '사번(선택)']
  role varchar(20) [not null, default: 'USER', note: 'USER | ADMIN']
  created_at datetime [not null]
  updated_at datetime [not null]
}

Table resources {
  id bigint [pk, increment]
  type varchar(20) [not null, note: 'ROOM | EQUIPMENT']
  name varchar(100) [not null]
  description varchar(1000)
  location varchar(100) [not null]
  status varchar(20) [not null, default: 'AVAILABLE', note: 'AVAILABLE | MAINTENANCE | UNAVAILABLE']
  approval_required boolean [not null]
  active boolean [not null, default: true, note: 'false = soft delete']
  created_at datetime [not null]
  updated_at datetime [not null]

  indexes {
    (active, type, status) [name: 'idx_resources_active_type_status']
  }
}

Table rooms {
  resource_id bigint [pk]
  capacity int [not null, note: '> 0']
}

Table room_amenities {
  room_id bigint [not null]
  amenity varchar(50) [not null]

  indexes {
    (room_id, amenity) [pk]
  }
}

Table equipments {
  resource_id bigint [pk]
  category varchar(30) [not null, note: 'LAPTOP | PROJECTOR | CAMERA | TEST_DEVICE | MICROPHONE | ETC']
  model_name varchar(100) [not null]
  asset_number varchar(50) [not null, unique]
}

Table reservations {
  id bigint [pk, increment]
  resource_id bigint [not null]
  user_id bigint [not null]
  start_at datetime [not null]
  end_at datetime [not null, note: 'end_at > start_at']
  purpose varchar(200) [not null]
  status varchar(20) [not null, note: 'PENDING | CONFIRMED | REJECTED | CANCELED | COMPLETED | NO_SHOW']
  reject_reason varchar(500)
  cancel_reason varchar(500)
  canceled_by varchar(10) [note: 'USER | ADMIN']
  processed_by bigint
  processed_at datetime
  created_at datetime [not null]
  updated_at datetime [not null]

  indexes {
    (resource_id, status, start_at, end_at) [name: 'idx_rsv_overlap']
    (user_id, start_at) [name: 'idx_rsv_user_start']
    (status, start_at) [name: 'idx_rsv_status_start']
  }
}

Table audit_logs {
  id bigint [pk, increment]
  actor_id bigint [not null]
  target_type varchar(20) [not null]
  target_id bigint [not null]
  action varchar(30) [not null]
  before_value varchar(50)
  after_value varchar(50)
  reason varchar(500)
  created_at datetime [not null]
  Note: 'P2 (선택)'
}

Ref: rooms.resource_id - resources.id
Ref: equipments.resource_id - resources.id
Ref: room_amenities.room_id > rooms.resource_id
Ref: reservations.resource_id > resources.id
Ref: reservations.user_id > users.id
Ref: reservations.processed_by > users.id
Ref: audit_logs.actor_id > users.id
```

---

## 5. requirements.md와 맞춰 볼 점

| # | 내용 | 제안 |
|---|---|---|
| 1 | requirements §8은 `approvedAt`, `completedAt`, `processedBy`를 따로 적었지만, ERD는 `processed_by` + `processed_at` 하나로 합쳤습니다. 한 예약은 승인 → 반납처럼 최대 두 번 처리되므로 승인 시각이 덮어써집니다. | 승인 시각 이력이 필요하면 `audit_logs`(P2)로 남기거나 `approved_at` 컬럼을 추가. 지금은 단순화안 유지 추천 |
| 2 | requirements에 장비 분류(`category`) 값 목록이 정해져 있지 않습니다. | 위 enum 목록을 requirements §3.2에 추가 |
| 3 | 사번(`employee_no`)이 필수인지 정해져 있지 않습니다. | 선택 입력 + UNIQUE로 명시 (중복 시 `409 DUPLICATE_EMPLOYEE_NO`) |
| 4 | 문자열 최대 길이(이름 50, 목적 200, 사유 500 등)가 requirements에 없습니다. 입력값 검증(FR-COM-01)과 맞춰야 합니다. | requirements에 길이 제한 표 추가 |
| 5 | 본인 취소 시 사유 입력 여부가 정해져 있지 않습니다. | 선택 입력으로 명시 |

## 6. 변경 이력
| 버전 | 날짜 | 내용 |
|---|---|---|
| v0.1 | 2026-12-07 | requirements v0.2 기준 초안 |
| v0.2 | 2026-12-07 | 5절 항목을 requirements v0.3에 반영 완료로 표시, 기준 문서 버전 갱신 |

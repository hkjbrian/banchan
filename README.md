# 동네 반찬가게 당일 픽업 예약

> 가게에 가기 전에 **오늘 남은 반찬을 확인하고**, 몇 시에 찾으러 갈지 정해 **가입 없이 예약**합니다.

![Java](https://img.shields.io/badge/Java-25-007396) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F) ![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1) ![Tests](https://img.shields.io/badge/tests-202%20passed-brightgreen)

## 어떤 문제를 푸나

```mermaid
flowchart LR
    subgraph before["지금: 전화 예약"]
        direction TB
        a1["남은 반찬을 알 수 없음"] --> a2["영업시간에 전화해야 예약"] --> a3["헛걸음하거나 아예 안 감"]
    end
    subgraph after["이 서비스"]
        direction TB
        b1["링크에서 오늘 메뉴·품절 확인"] --> b2["픽업 시간 골라 예약"] --> b3["사장님 확인 후 찾아감"]
    end
    before ==> after
```

핵심 원칙은 **확인된 예약은 반드시 있다**입니다. 시스템은 남은 수량을 모르기 때문에, 사장님이 반찬을 빼 두고 "확인"을 눌러야 예약이 확정됩니다.

## 지금 어디까지 만들었나

| 영역 | 상태 |
|---|---|
| 서버 API (메뉴, 예약, 로그인, 시간 규칙) | ✅ 구현 |
| 알림 내용 만들기·DB에 쌓기 | ✅ 구현 |
| 문자·웹 푸시 **실제 발송** | ⬜ 예정 |
| 손님·사장님 화면 (`web/`, React PWA) | ⬜ 예정 |
| 배포 | ⬜ 예정 |

## 예약 한 건의 흐름

```mermaid
sequenceDiagram
    autonumber
    actor C as 손님
    participant S as 서버
    actor O as 사장님

    O->>S: 어제 메뉴 불러오기 → 오늘 메뉴 공개
    C->>S: 오늘 메뉴·품절·픽업 가능 시간 조회
    C->>S: 반찬, 수량, 픽업 시간, 연락처로 예약
    S-->>C: 접수 안내 + 예약 확인·취소 링크
    S-->>O: 새 예약 알림
    O->>S: 확인 (일부만 확인, 거절도 가능)
    S-->>C: 확인 안내 (바뀐 내용 포함)
    C->>O: 가게 방문, 현장 결제
    O->>S: 수령 완료
```

점선 화살표(알림)는 현재 보낼 내용을 DB에 저장하는 단계까지 구현돼 있습니다.

## 기능

```mermaid
flowchart TB
    subgraph customer["🧺 손님 (가입 없음)"]
        c1["오늘 메뉴·품절 보기"]
        c2["픽업 시간 골라 예약"]
        c3["비밀 링크로 조회·취소"]
    end
    subgraph owner["👩‍🍳 사장님 (카카오 로그인)"]
        o1["반찬 목록 관리"]
        o2["오늘 메뉴 공개·품절 표시"]
        o3["예약 확인·일부 확인·거절"]
        o4["수령 완료·안 옴 처리"]
    end
    subgraph system["⏱️ 자동 처리"]
        s1["확인 지연 안내"]
        s2["미확인 예약 만료"]
        s3["마감 후 안 옴 처리"]
        s4["90일 지난 개인정보 파기"]
    end
    subgraph operator["🛠️ 운영자"]
        p1["사장님 초대 링크 발급"]
    end
    operator --> owner
    customer <--> owner
    system -.-> customer
    system -.-> owner
```

### 일부 확인: 없는 반찬만 빼고 확정

전화로 "그건 다 나갔는데 나머지는 드릴게요" 하는 상황을 버튼 몇 번으로 처리합니다. 아무것도 바꾸지 않으면 **확인 한 번**으로 끝납니다.

```
┌──────────────────────────────────────────┐
│ 김OO · 오후 6:00 픽업         접수 3분 전   │
├──────────────────────────────────────────┤
│ 멸치볶음    4,000    [−]  2  [+]   [없음]   │
│ 소불고기   12,000    [−]  0  [+]   [없음] ✓ │
│ 잡채        6,000    [−]  1  [+]   [없음]   │
├──────────────────────────────────────────┤
│   [ 거절 ]        [ 일부 확인 · 14,000원 ]   │
└──────────────────────────────────────────┘
```

<sub>화면 구상입니다(화면은 아직 구현 전). 서버는 요청 수량과 확인 수량을 따로 저장하고, 뺀 반찬을 오늘 메뉴에서 바로 품절 처리할 수 있습니다.</sub>

## 예약 상태

```mermaid
stateDiagram-v2
    direction LR
    state "접수됨" as REQUESTED
    state "확인됨" as CONFIRMED
    state "수령함" as PICKED_UP
    state "거절됨" as REJECTED
    state "취소됨" as CANCELLED
    state "만료됨" as EXPIRED
    state "안 옴" as NO_SHOW

    [*] --> REQUESTED
    REQUESTED --> CONFIRMED: 사장님 확인
    REQUESTED --> REJECTED: 사장님 거절
    REQUESTED --> CANCELLED: 손님 취소
    REQUESTED --> EXPIRED: 시간 초과
    CONFIRMED --> PICKED_UP: 수령 완료
    CONFIRMED --> CANCELLED: 손님 취소
    CONFIRMED --> NO_SHOW: 마감 또는 사장님 처리
```

모든 상태 변경은 누가, 언제, 무엇에서 무엇으로 바꿨는지 이력으로 남습니다.

## 시간 규칙

오전 10:00에 접수하고 오후 6:00 픽업으로 예약했는데 사장님이 확인하지 못한 경우:

```mermaid
flowchart LR
    t0["10:00<br/>예약 접수"] -->|10분| t1["10:10<br/>확인 지연 안내<br/>(손님·사장님)"] -->|20분| t2["10:30<br/>자동 만료<br/>(손님에게 안내)"]
```

| 규칙 | 기본값 |
|---|---|
| 픽업 시간 선택 | 30분 뒤부터 마감 30분 전까지, 30분 단위, 당일만 |
| 확인 지연 안내 | 접수 후 10분 |
| 자동 만료 | 접수 후 30분과 픽업 15분 전 중 **빠른 쪽** |
| 손님 취소 | 픽업 시각 전까지 |
| 동시 예약 제한 | 전화번호당 가게별 2건 |
| 개인정보 보관 | 90일 |

값은 `application.yml`의 `app.reservation`에서 바꿉니다.

## 구조

```mermaid
flowchart LR
    web["손님·사장님 화면<br/>React PWA (예정)"]
    subgraph server["Spring Boot 서버"]
        api["REST API"]
        sch["스케줄러<br/>1분 주기 · 매일 03:00"]
        domain["도메인<br/>store · menu · reservation"]
    end
    db[("MySQL<br/>데이터 + 알림 outbox")]
    kakao["카카오 로그인"]
    sender["문자·웹 푸시 발송기<br/>(예정)"]

    web -.-> api
    api --> domain
    sch --> domain
    domain --> db
    api --> kakao
    db -.-> sender
```

### 설계에서 신경 쓴 것

| 상황 | 처리 |
|---|---|
| 손님 취소와 사장님 확인이 동시에 들어옴 | 예약 행을 잠그고, 진 쪽에는 `409` 응답 |
| 같은 번호가 동시에 여러 건 예약 | 가게 행을 잠근 뒤 진행 중 예약 수를 셈 |
| 상태는 바뀌었는데 알림이 누락 | 상태 변경과 같은 트랜잭션에서 outbox에 저장 |
| 같은 알림이 두 번 생성 | 예약·종류별 중복 방지 키 |
| 서버 시간대가 UTC | `Clock`(Asia/Seoul)을 주입하고, UTC 환경에서 테스트 |
| 예약 링크 유출 | 토큰 원문 대신 SHA-256 해시만 저장 |

Redis, Kafka, PG 결제는 지금 규모에 필요하지 않아 넣지 않았습니다. 다시 꺼낼 조건은 [설계 문서](docs/specs/2026-11-26-banchan-pickup-design.md)에 정리했습니다.

## 실행하기

Java 25와 Docker가 필요합니다.

```bash
cd server
docker compose up -d mysql
./gradlew bootRun --args='--spring.profiles.active=local'
```

샘플 가게와 반찬을 넣는 방법은 [시드 안내](server/scripts/seed/README.md)를 참고하세요. 테스트는 Testcontainers로 MySQL을 띄워 실행합니다.

```bash
./gradlew test
```

<details>
<summary>API 목록</summary>

| 대상 | 메서드 · 경로 | 설명 |
|---|---|---|
| 손님 | `GET /api/stores/{slug}/today` | 오늘 메뉴, 품절, 픽업 가능 시간 |
| 손님 | `POST /api/stores/{slug}/reservations` | 예약 |
| 손님 | `GET /api/reservations/{token}` | 예약 조회 |
| 손님 | `POST /api/reservations/{token}/cancel` | 예약 취소 |
| 사장님 | `GET·POST /api/owner/menu-items`, `PATCH /api/owner/menu-items/{id}` | 반찬 목록 |
| 사장님 | `GET·POST /api/owner/daily-menus/today` | 오늘 메뉴 조회·만들기 |
| 사장님 | `POST /api/owner/daily-menus/today/copy-previous` | 지난 메뉴 불러오기 |
| 사장님 | `PUT /api/owner/daily-menus/today/items` | 오늘 메뉴 구성 변경 |
| 사장님 | `POST /api/owner/daily-menus/today/publish` | 공개 |
| 사장님 | `PATCH /api/owner/daily-menu-items/{id}` | 품절 표시 등 |
| 사장님 | `GET /api/owner/reservations`, `GET /api/owner/reservations/{id}` | 예약 목록·상세 |
| 사장님 | `POST /api/owner/reservations/{id}/confirm` · `reject` · `pickup` · `no-show` | 예약 처리 |
| 로그인 | `POST /api/auth/kakao` · `refresh` · `logout` | 인증 |
| 운영자 | `POST /api/admin/stores/{storeId}/invites` | 사장님 초대 |

</details>

## 문서

- [설계 문서](docs/specs/2026-11-26-banchan-pickup-design.md)
- [서버 핵심 구현 계획](docs/plans/2026-12-09-banchan-server-core.md)

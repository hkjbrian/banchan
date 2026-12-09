# 반찬 픽업 예약 — 서버 핵심 Implementation Plan (1차 배포 계획 1/4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 가게·반찬·오늘 메뉴·예약(일부 확인 포함)·시간 규칙·사장님 인증을 갖춘 서버를 만들고, 손님/사장님 API를 테스트로 증명한다. 알림은 "보낼 알림" 테이블에 쌓는 데까지만 한다.

**Architecture:** 새 저장소 `~/projects/banchan`의 `server/`에 Spring Boot 3-Layered + Rich Domain Model(기존 공구와 같은 규칙: 엔티티 public setter 금지, 상태 변경은 엔티티 메서드, 서비스는 유스케이스 조율). 모든 시간은 주입한 `Clock`(Asia/Seoul)로 계산한다. 예약 상태를 바꾸는 모든 경로는 예약 행을 비관적 락으로 잡는다.

**Tech Stack:** Java 25, Spring Boot 3.5.x 최신 정식 릴리스(SNAPSHOT 금지), Spring Data JPA, Spring Security, jjwt 0.12.6, MySQL 8.0, Flyway, JUnit 5, Testcontainers(MySQL), Lombok.

**Spec:** `docs/specs/2026-11-26-banchan-pickup-design.md` (Task 1에서 gongu 저장소 `server/docs/superpowers/specs/`에서 복사)

### 1차 배포를 나눈 계획 4개

| 계획 | 내용 | 이 문서 |
|---|---|---|
| 1. 서버 핵심 | 가게·메뉴·예약·시간 규칙·인증, 알림은 저장까지 | ✅ |
| 2. 알림 발송 | 보낼 알림 발송기, 문자 업체 연동, 웹 푸시(VAPID), 구독 API | |
| 3. 화면 | React PWA — 손님 `/s/{slug}`, `/r/{token}` / 사장님 `/owner` (6-5 확인 화면 포함) | |
| 4. 배포 | Docker Compose, HTTPS, GitHub Actions, 운영 서버 | |

## Global Constraints

- 저장소: `~/projects/banchan` (서버는 `server/`, 화면은 계획 3에서 `web/`). 베이스 패키지 `com.banchan.server`.
- 서비스 이름 미정. 코드·문구에 서비스 이름을 넣지 않는다.
- 커밋 메시지: `type: 작업 내용` (GitHub 저장소·이슈가 생기면 `(#이슈번호)`를 붙인다). **`Co-Authored-By` 줄 금지.** 커밋은 작은 단위.
- GitHub 원격 저장소 생성·push는 사용자 확인 후에만 한다.
- 시간대: 모든 날짜·시각은 `Asia/Seoul`. `LocalDateTime.now()`를 직접 부르지 않고 `LocalDateTime.now(clock)`을 쓴다.
- Redis, Kafka, PG 결제, Resilience4j, Prometheus는 넣지 않는다 (spec 5장).
- 사장님 화면 응답에는 손님 전화번호 전체를 준다. 손님용 응답·로그·예외 메시지에는 전체 번호를 넣지 않는다 (`010-****-5678` 형식).
- 시간 규칙 값 (spec 7-2): 픽업 30분 단위 / 지금부터 30분 뒤 ~ 마감 30분 전 / 오늘만 / 확인 지연 안내 10분 / 자동 만료 = min(접수+30분, 픽업−15분) / 마감 시각에 확인됨 → 안 옴 / 동시 진행 예약 전화번호당 가게별 2건 / 전화번호 보관 90일.
- 값은 `application.yml`의 `app.reservation.*`로 둔다 (가게 현실에 맞게 바꿀 수 있게).
- 응답 형식은 기존 공구의 `ApiResponse<T>` / `ErrorResponse`를 그대로 가져온다.

## Review Focus

1. **서버가 UTC로 돌 때 시간 계산이 9시간 밀리는 것** — 컨테이너 기본 시간대와 무관하게 슬롯·만료·마감이 한국 시간이어야 한다. → Task 1 `clockUsesSeoulZone`, Task 6 테스트가 고정 Clock(Asia/Seoul)로 계산.
2. **다른 가게 사장님이 예약 ID만 바꿔서 남의 예약을 조회·확인** — 404여야 한다. → Task 10 `ownerCannotAccessOtherStoreReservation`.
3. **사장님이 "확인"을 두 번 누름(네트워크 재시도)** — 두 번째는 409, 손님 확인 문자는 한 통. → Task 10 `confirmTwiceReturnsConflictAndEnqueuesOnce`.
4. **어제 메뉴·공개 전 메뉴·다른 가게 메뉴 항목으로 예약** — 400. → Task 9 `rejectsItemNotInTodaysPublishedMenu`.
5. **전화번호를 `010-1234-5678`, `010 1234 5678`로 입력** — 같은 번호로 취급해 동시 2건 제한이 우회되지 않아야 한다. → Task 9 `activeLimitCountsNormalizedPhone`.

---

## File Structure

```
banchan/
├── CLAUDE.md                         # 커밋 규칙·코딩 규칙 (Task 1)
├── docs/specs/…-banchan-pickup-design.md, docs/plans/(이 문서)
└── server/
    ├── build.gradle, settings.gradle, docker-compose.yml(로컬 MySQL)
    ├── scripts/seed/sample-store.sql            # Task 13
    └── src/main/java/com/banchan/server/
        ├── common/      ApiResponse, ErrorResponse, ErrorCode, BusinessException,
        │                GlobalExceptionHandler, BaseTimeEntity, ClockConfig, PhoneNumber
        ├── store/       Store, StoreHoliday, StoreRepository
        ├── auth/        Owner, OwnerInvite, RefreshToken, KakaoApiClient, JwtProvider,
        │                JwtAuthenticationFilter, SecurityConfig, AuthService, AuthController,
        │                InviteController(운영자), OwnerPrincipal
        ├── menu/        MenuItem, MenuCategory, DailyMenu, DailyMenuItem, 리포지토리,
        │                OwnerMenuService, OwnerMenuController
        ├── reservation/ Reservation, ReservationItem, ReservationStatus, ReservationStatusHistory,
        │                RejectReason, ActorType, PickupSlotPolicy, ReservationProperties,
        │                CustomerReservationService/Controller, OwnerReservationService/Controller,
        │                ReservationRuleScheduler, ReservationRuleService, PrivacyPurgeScheduler
        └── notification/ NotificationOutbox, NotificationType, NotificationStatus,
                          NotificationEnqueuer, MessageTemplates
    └── src/main/resources/db/migration/V1__init.sql … (Task별 V2, V3 …)
```

테스트 기반: `IntegrationTestSupport`(Testcontainers MySQL + `MutableClock` 빈 주입) 하나를 모든 통합 테스트가 상속한다.

---

### Task 1: 프로젝트 뼈대

**Files:**
- Create: `~/projects/banchan/CLAUDE.md`, `docs/specs/2026-11-26-banchan-pickup-design.md`(복사), `docs/plans/2026-12-09-banchan-server-core.md`(복사)
- Create: `server/build.gradle`, `server/settings.gradle`, `server/docker-compose.yml`, `server/src/main/resources/application.yml`, `application-local.yml`, `db/migration/V1__init.sql`(빈 기준선)
- Create: `server/src/main/java/com/banchan/server/BanchanApplication.java`, `common/*` (아래)
- Test: `server/src/test/java/com/banchan/server/support/IntegrationTestSupport.java`, `support/MutableClock.java`, `common/ClockConfigTest.java`, `common/PhoneNumberTest.java`, `common/GlobalExceptionHandlerTest.java`

**Interfaces:**
- Produces:
  - `common.ClockConfig` — `@Bean Clock clock()` = `Clock.system(ZoneId.of("Asia/Seoul"))`
  - `common.ApiResponse<T>`, `common.ErrorResponse`, `common.ErrorCode`(인터페이스: `HttpStatus status()`, `String code()`, `String message()`), `common.BusinessException(ErrorCode)` — gongu `global/common`, `global/exception`에서 가져와 패키지만 바꾼다. `GonguException` 계층은 `BusinessException` 하나로 합친다.
  - `common.CommonErrorCode` — `INVALID_INPUT(400)`, `NOT_FOUND(404)`, `UNAUTHORIZED(401)`, `FORBIDDEN(403)`, `INTERNAL_ERROR(500)`
  - `common.BaseTimeEntity` — `createdAt`, `updatedAt` (JPA auditing, Clock 기반 `DateTimeProvider`)
  - `common.PhoneNumber` — `static String normalize(String raw)` (숫자만 남김, `^01[016789]\d{7,8}$` 아니면 `BusinessException(INVALID_PHONE)`), `static String mask(String normalized)` → `"010-****-5678"` / 10자리면 `"011-***-5678"`
  - 테스트: `IntegrationTestSupport`(abstract, `@SpringBootTest`, `@Testcontainers`, MySQL 8.0 컨테이너, `@Autowired MutableClock clock`), `MutableClock`(`setNow(LocalDateTime)`, zone Asia/Seoul) — 테스트 설정에서 `@Primary Clock` 빈으로 등록

- [ ] **Step 1: 저장소와 문서**
  `~/projects/banchan` 생성, `git init`. spec과 이 계획을 `docs/`로 복사. `CLAUDE.md`에 Global Constraints의 커밋 규칙과 "엔티티 public setter 금지, 상태 변경은 엔티티 메서드, 서비스는 조율만"을 적는다.

- [ ] **Step 2: Gradle 설정**
  의존성: web, data-jpa, validation, security, actuator, flyway-core, flyway-mysql, mysql-connector-j, jjwt 0.12.6(api/impl/jackson), lombok, test: spring-boot-starter-test, spring-security-test, testcontainers(junit-jupiter, mysql). Spring Boot는 3.5.x 최신 정식 릴리스. `docker-compose.yml`은 MySQL 8.0 하나(`banchan-mysql`, 포트 3307).
  `application.yml`: `spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, `app.base-url`, `app.web-origin`, `app.reservation.*`(Task 6에서 채움).

- [ ] **Step 3: 실패하는 테스트 작성**

```java
// ClockConfigTest (순수 단위)
@Test void clockUsesSeoulZone() {
    assertThat(new ClockConfig().clock().getZone()).isEqualTo(ZoneId.of("Asia/Seoul"));
}
// PhoneNumberTest
@ParameterizedTest @ValueSource(strings = {"010-1234-5678", "010 1234 5678", "01012345678"})
void normalizesFormats(String raw) { assertThat(PhoneNumber.normalize(raw)).isEqualTo("01012345678"); }
@Test void rejectsNonMobile() { assertThatThrownBy(() -> PhoneNumber.normalize("02-123-4567")).isInstanceOf(BusinessException.class); }
@Test void masksMiddle() { assertThat(PhoneNumber.mask("01012345678")).isEqualTo("010-****-5678"); }
// GlobalExceptionHandlerTest — BusinessException → 해당 status와 {"code","message"} 본문, @Valid 실패 → 400 INVALID_INPUT
```

- [ ] **Step 4: 실패 확인** — Run: `./gradlew test` / Expected: 컴파일 실패 또는 FAIL
- [ ] **Step 5: 구현** — 위 Interfaces대로. `IntegrationTestSupport`로 컨텍스트가 뜨는 `contextLoads` 테스트 하나 포함.
- [ ] **Step 6: 통과 확인** — Run: `./gradlew test` / Expected: PASS
- [ ] **Step 7: 커밋** — `chore: 프로젝트 뼈대와 공통 응답·예외·시간 설정 추가`

---

### Task 2: 가게와 영업일

**Files:**
- Create: `store/Store.java`, `store/StoreHoliday.java`, `store/StoreRepository.java`, `store/StoreErrorCode.java`, `db/migration/V2__store.sql`
- Test: `store/StoreTest.java`, `store/StoreRepositoryTest.java`

**Interfaces:**
- Produces:
  - `Store` 필드: `id`, `name`, `slug`(unique, `^[a-z0-9-]{3,40}$`), `phone`, `openTime`(LocalTime), `closeTime`(LocalTime), `businessDays`(Set<DayOfWeek>, 컬럼은 `"MON,TUE,WED,THU,FRI"` 문자열 컨버터), `holidays`(@OneToMany StoreHoliday: `date`)
  - `boolean Store.isOpenOn(LocalDate date)` — 영업 요일이고 휴무일이 아니면 true
  - `LocalDateTime Store.closingAt(LocalDate date)` — `date.atTime(closeTime)`
  - `StoreRepository.findBySlug(String slug): Optional<Store>`
  - `StoreErrorCode.STORE_NOT_FOUND(404)`

- [ ] **Step 1: 실패하는 테스트**

```java
// 가게: 평일 09:00~19:30, 2026-12-25(금) 휴무
@Test void openOnWeekday()        { assertThat(store.isOpenOn(LocalDate.of(2026,12,10))).isTrue(); }  // 목
@Test void closedOnWeekend()      { assertThat(store.isOpenOn(LocalDate.of(2026,12,12))).isFalse(); } // 토
@Test void closedOnHoliday()      { assertThat(store.isOpenOn(LocalDate.of(2026,12,25))).isFalse(); }
@Test void closingAtUsesCloseTime(){ assertThat(store.closingAt(LocalDate.of(2026,12,10))).isEqualTo(LocalDateTime.of(2026,12,10,19,30)); }
// StoreRepositoryTest extends IntegrationTestSupport: findBySlug 저장·조회, 휴무일·영업요일 왕복
```

- [ ] **Step 2: 실패 확인** — `./gradlew test --tests '*Store*'` / FAIL
- [ ] **Step 3: 구현** (`V2__store.sql`: `store`, `store_holiday(store_id, holiday_date, unique)`)
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 가게와 영업일 판단 추가`

---

### Task 3: 반찬 목록과 오늘 메뉴 (도메인)

**Files:**
- Create: `menu/MenuItem.java`, `menu/MenuCategory.java`, `menu/DailyMenu.java`, `menu/DailyMenuItem.java`, `menu/MenuItemRepository.java`, `menu/DailyMenuRepository.java`, `menu/DailyMenuItemRepository.java`, `menu/MenuErrorCode.java`, `db/migration/V3__menu.sql`
- Test: `menu/DailyMenuTest.java`, `menu/DailyMenuRepositoryTest.java`

**Interfaces:**
- Consumes: `Store` (Task 2)
- Produces:
  - `MenuCategory` enum: `TODAY_SPECIAL("오늘의 메뉴")`, `SOUP("국·찌개")`, `MAIN("요리")`, `FISH("생선 조림·구이")`, `NAMUL("나물")`, `STIR_FRIED("볶음·조림")`, `DRIED("마른반찬")`, `PICKLED("젓갈·절임")`, `FRIED("튀김")` — 순서가 화면 표시 순서
  - `MenuItem`: `store`, `name`(1~30자), `price`(Long, 0 초과), `category`, `displayOrder`(int), `active`(boolean). 메서드 `update(name, price, category, displayOrder)`, `activate()`, `deactivate()`
  - `DailyMenu`: `store`, `menuDate`(LocalDate, store+date unique), `published`(boolean), `items`(@OneToMany cascade ALL, orphanRemoval). 메서드:
    - `static DailyMenu create(Store, LocalDate, List<MenuItem>)` — 비활성 반찬은 제외, 가격은 그 시점 `MenuItem.price` 복사, `soldOut=false`
    - `static DailyMenu copyOf(DailyMenu previous, LocalDate date)` — 이전 메뉴의 반찬 중 **지금 활성인 것만**, 가격은 현재 `MenuItem.price`
    - `void publish()`
    - `void replaceItems(List<MenuItem> menuItems, Set<Long> menuItemIdsInUse)` — 목록에 없는 기존 항목은 제거하되, `menuItemIdsInUse`에 든 반찬을 빼려 하면 `BusinessException(DAILY_MENU_ITEM_IN_USE)`
    - `Optional<DailyMenuItem> findItem(Long dailyMenuItemId)`
  - `DailyMenuItem`: `dailyMenu`, `menuItem`, `price`, `soldOut`. 메서드 `markSoldOut()`, `markAvailable()`, **`boolean isAvailable()` = `dailyMenu.isPublished() && !soldOut`** ← spec 9장 "팔 수 있는지 판단은 한 곳"
  - `DailyMenuRepository.findByStoreIdAndMenuDate(Long, LocalDate)`, `findFirstByStoreIdAndMenuDateBeforeOrderByMenuDateDesc(Long, LocalDate)`
  - `MenuErrorCode`: `MENU_ITEM_NOT_FOUND(404)`, `DAILY_MENU_NOT_FOUND(404)`, `DAILY_MENU_ALREADY_EXISTS(409)`, `NO_PREVIOUS_DAILY_MENU(404)`, `DAILY_MENU_ITEM_IN_USE(409)`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void createSkipsInactiveAndSnapshotsPrice()    // 활성 2·비활성 1 → 항목 2개, price == 당시 MenuItem.price
@Test void copyOfUsesCurrentPriceAndActiveOnly()     // 이전 메뉴 3개 중 1개 비활성화, 1개 가격 10,000→10,500 → 항목 2개, 가격 10,500
@Test void unpublishedItemIsNotAvailable()           // publish 전 isAvailable() == false
@Test void soldOutItemIsNotAvailable()               // publish 후 markSoldOut → false, markAvailable → true
@Test void replaceItemsRejectsRemovingItemInUse()    // DAILY_MENU_ITEM_IN_USE
// DailyMenuRepositoryTest: 같은 가게·같은 날짜 두 번 저장 → DataIntegrityViolationException
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 반찬 목록과 오늘 메뉴 도메인 추가`

---

### Task 4: 사장님 인증 (카카오 로그인·초대·JWT)

**Files:**
- Create: `auth/Owner.java`, `auth/OwnerInvite.java`, `auth/RefreshToken.java`, 각 리포지토리, `auth/KakaoApiClient.java`(gongu `domain/auth/client` 가져옴), `auth/JwtProvider.java`, `auth/JwtAuthenticationFilter.java`, `auth/OwnerPrincipal.java`, `auth/Role.java`, `auth/SecurityConfig.java`, `auth/AuthService.java`, `auth/AuthController.java`, `auth/InviteService.java`, `auth/InviteController.java`, `auth/AuthErrorCode.java`, `auth/AuthProperties.java`, `db/migration/V4__auth.sql`
- Test: `auth/AuthServiceTest.java`, `auth/AuthControllerTest.java`, `auth/SecurityRulesTest.java`

**Interfaces:**
- Consumes: `Store`, `StoreRepository` (Task 2)
- Produces:
  - `Role` enum: `OWNER`, `OPERATOR`
  - `Owner`: `kakaoId`(unique), `nickname`, `store`(nullable). `void joinStore(Store)` — 이미 다른 가게면 `ALREADY_JOINED_OTHER_STORE(409)`, 같은 가게면 그대로
  - `OwnerInvite`: `store`, `codeHash`(SHA-256 hex, unique), `expiresAt`(발급 + 7일), `usedAt`, `usedBy`. `void use(Owner, LocalDateTime now)` — 만료면 `INVITE_EXPIRED(410)`, 사용됨이면 `INVITE_ALREADY_USED(409)`
  - `RefreshToken`: `owner`, `tokenHash`, `expiresAt`(발급 + 30일). 재발급 시 기존 행 삭제 후 새로 저장(회전)
  - `AuthProperties` (`app.auth`): `jwtSecret`, `accessTokenMinutes=30`, `refreshTokenDays=30`, `operatorKakaoIds: Set<Long>`
  - `OwnerPrincipal(Long ownerId, Role role, Long storeId)` — `@AuthenticationPrincipal`로 받음
  - `AuthService`:
    - `TokenResponse login(String kakaoAccessToken, @Nullable String inviteCode)` — 카카오 사용자 조회 → `operatorKakaoIds`에 있으면 `OPERATOR` 토큰. 아니면 초대 코드가 유효할 때만 `Owner`를 만들거나 찾고 가게에 연결. 초대 없이 가게 없는 사용자는 `OWNER_NOT_INVITED(403)` (Owner 행을 만들지 않음)
    - `TokenResponse refresh(String refreshToken)`, `void logout(Long ownerId)`
  - `TokenResponse(String accessToken, String refreshToken, String role, Long storeId)`
  - `InviteService.InviteResponse issue(Long storeId)` → `InviteResponse(String inviteUrl, LocalDateTime expiresAt)`, URL = `{app.base-url}/owner/join?code={원문 코드}` (코드: SecureRandom 24바이트 base64url, 저장은 해시만)
  - API: `POST /api/auth/kakao {kakaoAccessToken, inviteCode?}`, `POST /api/auth/refresh {refreshToken}`, `POST /api/auth/logout`, `POST /api/admin/stores/{storeId}/invites` (OPERATOR)
  - 보안 규칙: `/api/stores/**`, `/api/reservations/**`, `/api/auth/kakao`, `/api/auth/refresh`, `/actuator/health` 공개 / `/api/owner/**` OWNER / `/api/admin/**` OPERATOR. CORS 허용 origin = `app.web-origin`.

- [ ] **Step 1: 실패하는 테스트** (`KakaoApiClient`는 `@MockitoBean`)

```java
@Test void loginWithValidInviteJoinsStore()          // role OWNER, storeId == 초대 가게, invite.usedAt != null
@Test void loginWithoutInviteAndNoStoreIsRejected()  // OWNER_NOT_INVITED, ownerRepository.count() == 0
@Test void returningOwnerLogsInWithoutInvite()
@Test void expiredInviteIsRejected()                 // clock을 발급 + 7일 + 1분으로 → INVITE_EXPIRED
@Test void usedInviteIsRejected()                    // 다른 카카오 사용자가 같은 코드 → INVITE_ALREADY_USED
@Test void operatorKakaoIdGetsOperatorRole()
@Test void refreshRotatesToken()                     // 이전 refreshToken 재사용 → UNAUTHORIZED
// SecurityRulesTest: 토큰 없이 /api/owner/** → 401, OWNER 토큰으로 /api/admin/** → 403, /api/stores/x/today → 401 아님
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현** — `JwtProvider`는 gongu `global/security/jwt/JwtProvider`를 가져와 claim에 `storeId` 추가. Redis 기반 `RefreshTokenStore`는 가져오지 않고 `RefreshToken` 테이블로 대체.
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — 두 개로 나눈다: `feat: 사장님 계정·초대·리프레시 토큰 엔티티 추가` / `feat: 카카오 로그인과 JWT 인증, 운영자 초대 API 추가`

---

### Task 5: 사장님 메뉴 관리 API

**Files:**
- Create: `menu/OwnerMenuService.java`, `menu/OwnerMenuController.java`, `menu/dto/*`
- Test: `menu/OwnerMenuControllerTest.java` (IntegrationTestSupport + MockMvc)

**Interfaces:**
- Consumes: Task 3 도메인, `OwnerPrincipal` (Task 4)
- Produces (모두 `principal.storeId()` 가게로 한정, 다른 가게 리소스는 404):
  - `GET /api/owner/menu-items` → 분류 순서 → `displayOrder` 순
  - `POST /api/owner/menu-items {name, price, category, displayOrder}` → 201
  - `PATCH /api/owner/menu-items/{id} {name?, price?, category?, displayOrder?, active?}`
  - `GET /api/owner/daily-menus/today` → 없으면 404 `DAILY_MENU_NOT_FOUND`
  - `POST /api/owner/daily-menus/today {menuItemIds}` → 오늘 메뉴 새로 만들기 (있으면 409)
  - `POST /api/owner/daily-menus/today/copy-previous` → 가장 최근 이전 메뉴 복사 (없으면 404 `NO_PREVIOUS_DAILY_MENU`, 오늘 것이 있으면 409)
  - `PUT /api/owner/daily-menus/today/items {menuItemIds}` → `replaceItems`, 사용 중 판단은 오늘 예약 항목이 참조하는 반찬 ID (Task 7 이후 실제 조회. 이 Task에서는 `ReservationItemQuery` 인터페이스 대신 **빈 집합**을 넘기고, Task 10에서 실제 조회로 교체)
  - `POST /api/owner/daily-menus/today/publish`
  - `PATCH /api/owner/daily-menu-items/{id} {soldOut: boolean}`
  - 오늘 = `LocalDate.now(clock)`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void copyPreviousCreatesTodayFromYesterday()   // 어제 메뉴 3개 → 오늘 3개, published=false
@Test void copyPreviousWhenTodayExistsIsConflict()   // 409 DAILY_MENU_ALREADY_EXISTS
@Test void toggleSoldOut()                            // PATCH soldOut=true → GET today 항목 soldOut=true
@Test void ownerCannotEditOtherStoreMenuItem()        // 404
@Test void menuItemsSortedByCategoryThenOrder()
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 사장님 반찬 목록·오늘 메뉴 관리 API 추가`

---

### Task 6: 픽업 시간 정책

**Files:**
- Create: `reservation/ReservationProperties.java`, `reservation/PickupSlotPolicy.java`, `reservation/ReservationErrorCode.java`
- Modify: `application.yml` (`app.reservation`)
- Test: `reservation/PickupSlotPolicyTest.java` (순수 단위, 고정 Clock)

**Interfaces:**
- Consumes: `Store` (Task 2)
- Produces:
  - `ReservationProperties` (`app.reservation`): `slotMinutes=30`, `leadMinutes=30`, `lastSlotBeforeCloseMinutes=30`, `delayAlertMinutes=10`, `expireAfterMinutes=30`, `expireBeforePickupMinutes=15`, `maxActivePerPhone=2`, `phoneRetentionDays=90`
  - `List<LocalTime> PickupSlotPolicy.availableSlots(Store store, LocalDateTime now)` — 오늘 영업일 아니면 빈 목록. 시작 = max(`now + lead`를 30분 단위로 올림, `openTime`), 끝 = `closeTime − lastSlotBeforeClose`, 30분 간격 포함
  - `void PickupSlotPolicy.validate(Store store, LocalDateTime now, LocalTime pickupTime)` — 목록에 없으면 `BusinessException(INVALID_PICKUP_TIME)` (400)
  - `LocalDateTime PickupSlotPolicy.expiresAt(LocalDateTime requestedAt, LocalDateTime pickupAt)` = min(requestedAt + 30분, pickupAt − 15분)
  - `ReservationErrorCode` (전체 목록, 이후 Task가 사용): `INVALID_PICKUP_TIME(400)`, `STORE_CLOSED_TODAY(409)`, `DAILY_MENU_NOT_PUBLISHED(409)`, `ITEM_NOT_AVAILABLE(400)`, `TOO_MANY_ACTIVE_RESERVATIONS(409)`, `PRIVACY_CONSENT_REQUIRED(400)`, `RESERVATION_NOT_FOUND(404)`, `INVALID_STATUS_TRANSITION(409)`, `ALL_ITEMS_REMOVED(400)`, `INVALID_CONFIRMED_QUANTITY(400)`, `CANCEL_TOO_LATE(409)`

- [ ] **Step 1: 실패하는 테스트** (가게 평일 09:00~19:30, 2026-12-10 목요일)

```java
@Test void slotsStartThirtyMinutesLaterRoundedUp()  // now 10:05 → 첫 슬롯 11:00, 마지막 19:00
@Test void slotsOnExactBoundary()                   // now 10:00 → 첫 슬롯 10:30
@Test void slotsNotBeforeOpening()                  // now 07:00 → 첫 슬롯 09:00
@Test void noSlotsNearClosing()                     // now 18:40 → 빈 목록
@Test void noSlotsOnClosedDay()                     // 2026-12-12 토 → 빈 목록
@Test void validateRejectsOffGridTime()             // 11:15 → INVALID_PICKUP_TIME
@Test void expiresAtTakesEarlier()                  // 접수 10:05, 픽업 11:00 → 10:35 / 접수 10:05, 픽업 10:30(가정) → 10:15
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 픽업 시간 정책 추가`

---

### Task 7: 예약 도메인 (상태·일부 확인·이력)

**Files:**
- Create: `reservation/Reservation.java`, `reservation/ReservationItem.java`, `reservation/ReservationStatus.java`, `reservation/ReservationStatusHistory.java`, `reservation/RejectReason.java`, `reservation/ActorType.java`, `reservation/ReservationRepository.java`, `db/migration/V5__reservation.sql`
- Test: `reservation/ReservationTest.java` (순수 단위), `reservation/ReservationRepositoryTest.java`

**Interfaces:**
- Consumes: `Store`, `DailyMenuItem`, `PickupSlotPolicy.expiresAt`
- Produces:
  - `ReservationStatus`: `REQUESTED`(접수됨), `CONFIRMED`(확인됨), `PICKED_UP`(수령함), `REJECTED`(거절됨), `CANCELLED`(취소됨), `EXPIRED`(만료됨), `NO_SHOW`(안 옴). `boolean isActive()` = REQUESTED 또는 CONFIRMED
  - `RejectReason`: `SOLD_OUT("품절")`, `TIME_UNAVAILABLE("그 시간에는 어려워요")`, `OTHER("기타")`
  - `ActorType`: `OWNER`, `CUSTOMER`, `SYSTEM`
  - `Reservation` 필드: `store`, `reservationDate`, `pickupAt`, `customerName`, `phone`(정규화된 숫자, 파기 후 null), `status`, `rejectReason`, `accessTokenHash`(unique), `requestedAt`, `confirmedAt`, `delayAlertAt`(= requestedAt + 10분), `delayAlertSentAt`, `expiresAt`, `closesAt`(= `store.closingAt(date)`), `privacyConsentedAt`, `items`, `histories`
  - `static Reservation request(Store, LocalDate, LocalDateTime pickupAt, String customerName, String normalizedPhone, List<ReservationItem>, String accessTokenHash, LocalDateTime now, LocalDateTime expiresAt)` — 이력 `null → REQUESTED (CUSTOMER)`
  - `ReservationItem`: `dailyMenuItem`, `menuName`(스냅샷), `unitPrice`(스냅샷), `requestedQuantity`(1~20), `confirmedQuantity`(nullable). `boolean isReduced()` = confirmed < requested
  - `ConfirmResult Reservation.confirm(Map<Long, Integer> confirmedQuantityByItemId, LocalDateTime now)` — REQUESTED만. 모든 항목의 값이 있어야 하고 0 ≤ 값 ≤ 요청 수량 (아니면 `INVALID_CONFIRMED_QUANTITY`), 전부 0이면 `ALL_ITEMS_REMOVED`. 상태 CONFIRMED, 이력 `REQUESTED → CONFIRMED (OWNER)`, 이력 메모에 바뀐 항목(`"잡채 2→1, 멸치볶음 1→0"`)
  - `record ConfirmResult(boolean partial, List<ItemChange> changes)`, `record ItemChange(String menuName, int requested, int confirmed)`
  - `void reject(RejectReason, LocalDateTime now)` — REQUESTED만
  - `void cancelByCustomer(LocalDateTime now)` — REQUESTED/CONFIRMED이고 `now < pickupAt`, 아니면 `CANCEL_TOO_LATE`(시간) / `INVALID_STATUS_TRANSITION`(상태)
  - `void markPickedUp(LocalDateTime now)` — CONFIRMED만
  - `void expire(LocalDateTime now)` — REQUESTED만, SYSTEM
  - `void markNoShow(ActorType, LocalDateTime now)` — CONFIRMED만 (사장님 수동 OWNER, 마감 자동 SYSTEM)
  - `void markDelayAlertSent(LocalDateTime now)`
  - `long totalPrice()` — CONFIRMED 이후엔 확인 수량 기준, 그 전엔 요청 수량 기준
  - `void erasePersonalInfo()` — `phone = null`, `customerName = "(삭제됨)"`
  - 잘못된 전이는 모두 `BusinessException(INVALID_STATUS_TRANSITION)`
  - `ReservationRepository`: `@Lock(PESSIMISTIC_WRITE) findByIdAndStoreId(Long id, Long storeId)`, `@Lock(PESSIMISTIC_WRITE) findByAccessTokenHash(String)`, `countByStoreIdAndPhoneAndStatusIn(Long, String, Collection<ReservationStatus>)`, `countByStoreIdAndPhoneAndStatus(Long, String, ReservationStatus)`(안 옴 횟수), 스케줄러용 ID 조회 3개(Task 11에서 시그니처 정의)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void requestStartsRequestedWithHistory()
@Test void confirmAllAsRequestedIsNotPartial()               // partial == false, totalPrice == 요청 합계
@Test void confirmWithReducedQuantityIsPartial()             // 잡채 2→1: partial, changes == [("잡채",2,1)], totalPrice 반영
@Test void confirmRemovingOneItemIsPartial()                 // 멸치볶음 1→0
@Test void confirmRemovingAllItemsFails()                    // ALL_ITEMS_REMOVED, 상태 REQUESTED 유지
@Test void confirmAboveRequestedFails()                      // INVALID_CONFIRMED_QUANTITY
@Test void confirmMissingItemFails()                         // 항목 하나 값 누락 → INVALID_CONFIRMED_QUANTITY
@Test void confirmTwiceFails()                               // INVALID_STATUS_TRANSITION
@Test void cannotConfirmExpired()
@Test void customerCancelAfterPickupTimeFails()              // CANCEL_TOO_LATE
@Test void pickedUpIsTerminal()                              // markPickedUp 후 cancel/noShow → INVALID_STATUS_TRANSITION
@Test void eraseKeepsStatusButRemovesPhone()
// ReservationRepositoryTest: 저장 왕복, countByStoreIdAndPhoneAndStatusIn
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현** — 이력은 `Reservation`이 `histories`에 직접 추가(cascade PERSIST). 이력 필드: `fromStatus`, `toStatus`, `actor`, `memo`, `changedAt`
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 예약 도메인과 일부 확인·상태 이력 추가`

---

### Task 8: 보낼 알림 저장과 문구

**Files:**
- Create: `notification/NotificationOutbox.java`, `notification/NotificationType.java`, `notification/NotificationStatus.java`, `notification/NotificationChannel.java`, `notification/NotificationOutboxRepository.java`, `notification/NotificationEnqueuer.java`, `notification/MessageTemplates.java`, `db/migration/V6__notification.sql`
- Test: `notification/MessageTemplatesTest.java`, `notification/NotificationEnqueuerTest.java`

**Interfaces:**
- Consumes: `Reservation`, `ConfirmResult` (Task 7)
- Produces:
  - `NotificationChannel`: `SMS`(손님), `OWNER_PUSH`(사장님)
  - `NotificationType`: `CUSTOMER_RECEIVED`, `CUSTOMER_CONFIRMED`, `CUSTOMER_PARTIALLY_CONFIRMED`, `CUSTOMER_REJECTED`, `CUSTOMER_DELAYED`, `CUSTOMER_EXPIRED`, `OWNER_NEW_RESERVATION`, `OWNER_DELAY_REMINDER`, `OWNER_CONFIRMED_CANCELLED`
  - `NotificationStatus`: `PENDING`, `SENT`, `FAILED` (발송은 계획 2)
  - `NotificationOutbox`: `type`, `channel`, `storeId`, `reservationId`, `recipient`(SMS면 전화번호, 사장님 푸시면 storeId 문자열), `title`(푸시만), `body`, `status=PENDING`, `attempts=0`, `nextAttemptAt`, `dedupKey`(unique: `"{type}:{reservationId}"`)
  - `NotificationEnqueuer` (호출한 트랜잭션 안에서 저장):
    `received(Reservation, String accessToken)`, `confirmed(Reservation, ConfirmResult)`, `rejected(Reservation)`, `delayed(Reservation)`, `expired(Reservation)`, `ownerNewReservation(Reservation)`, `ownerDelayReminder(Reservation)`, `ownerConfirmedCancelled(Reservation)`
    → 손님 링크는 `{app.base-url}/r/{accessToken}`. 원문 토큰은 접수 때만 알 수 있으므로 **접수 문자를 만들 때 링크를 `Reservation`이 아닌 인자로 받는다.** 이후 문자(확인·지연)에는 링크를 넣지 않고 "처음 받은 문자의 링크로 확인·취소할 수 있어요"라고 쓴다.
  - 같은 `dedupKey`가 이미 있으면 저장하지 않는다 (확인 두 번 → 문자 한 통의 마지막 방어선)
  - `MessageTemplates` — 아래 문구를 **그대로** 만든다. 손님 문자는 모두 끝에 공통 꼬리말이 붙는다.

```
[꼬리말] \n문의는 가게로 연락 주세요 ({storePhone})

CUSTOMER_RECEIVED:            [{store}] 예약을 받았어요. 가게에서 확인하면 다시 알려 드릴게요.\n예약 보기·취소: {link}
CUSTOMER_CONFIRMED:           [{store}] 예약이 확인됐어요. 오늘 {HH:mm}에 찾으러 와 주세요.
CUSTOMER_PARTIALLY_CONFIRMED: [{store}] 예약이 일부만 확인됐어요. {changes}\n오늘 {HH:mm}에 찾으러 와 주세요. 원하지 않으시면 처음 받은 문자의 링크로 취소해 주세요.
                              {changes}: 항목마다 "{반찬} 품절로 빠졌어요" (확인 0) 또는 "{반찬} {요청}개 → {확인}개" , ", "로 연결
CUSTOMER_REJECTED:            [{store}] 죄송해요, 예약을 받지 못했어요. ({사유 라벨})
CUSTOMER_DELAYED:             [{store}] 가게가 바빠 확인이 늦어지고 있어요. 조금만 기다려 주세요.
CUSTOMER_EXPIRED:             [{store}] 가게에서 확인하지 못해 예약이 취소됐어요. 죄송해요.

OWNER_NEW_RESERVATION:        title "새 예약"                 body "{이름} · {HH:mm} 픽업 · 반찬 {항목수}가지"
OWNER_DELAY_REMINDER:         title "확인을 기다리는 예약"     body "{이름} · {HH:mm} 픽업"
OWNER_CONFIRMED_CANCELLED:    title "확인한 예약이 취소됐어요"  body "{이름} · {HH:mm} 픽업. 빼 둔 반찬을 다시 파셔도 돼요."
```

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void receivedContainsLinkAndFooter()   // "예약 보기·취소: https://x/r/tok" 포함, "\n문의는 가게로 연락 주세요 (02-000-0000)"로 끝남
@Test void partialDescribesRemovedAndReduced() // "멸치볶음 품절로 빠졌어요, 잡채 2개 → 1개"
@Test void rejectedShowsReasonLabel()        // "(품절)"
@Test void ownerNewReservationBody()         // "김OO · 18:00 픽업 · 반찬 3가지"
@Test void duplicateDedupKeyIsIgnored()      // 같은 예약 confirmed 두 번 enqueue → 행 1개
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 보낼 알림 저장과 문자·푸시 문구 추가`

---

### Task 9: 손님 API (오늘 메뉴 보기·예약·조회·취소)

**Files:**
- Create: `reservation/CustomerReservationService.java`, `reservation/CustomerReservationController.java`, `reservation/AccessTokens.java`, `reservation/dto/*`
- Test: `reservation/CustomerReservationControllerTest.java`

**Interfaces:**
- Consumes: Task 2·3·6·7·8
- Produces:
  - `AccessTokens.generate(): String` (SecureRandom 24바이트 base64url), `AccessTokens.hash(String): String` (SHA-256 hex)
  - `GET /api/stores/{slug}/today` →
    `{store:{name, phone, openTime, closeTime}, openToday:boolean, menuPublished:boolean, categories:[{category, label, items:[{dailyMenuItemId, name, price, soldOut}]}], pickupSlots:["11:00", …]}` — 영업일 아님 → `openToday=false`, 빈 목록 / 공개 전 → `menuPublished=false`, 빈 목록
  - `POST /api/stores/{slug}/reservations {customerName(1~20자), phone, pickupTime:"HH:mm", items:[{dailyMenuItemId, quantity(1~20)}](1~20줄, ID 중복 불가), privacyConsent:true}` → 201 `{reservationToken, status:"REQUESTED", pickupAt}`
    검증 순서: 동의(`PRIVACY_CONSENT_REQUIRED`) → 영업일(`STORE_CLOSED_TODAY`) → 메뉴 공개(`DAILY_MENU_NOT_PUBLISHED`) → 각 항목이 **이 가게의 오늘 메뉴**에 있고 `isAvailable()`(`ITEM_NOT_AVAILABLE`) → 픽업 시간(`INVALID_PICKUP_TIME`) → 동시 진행 2건(`TOO_MANY_ACTIVE_RESERVATIONS`)
    같은 트랜잭션에서 `received`, `ownerNewReservation` enqueue
  - `GET /api/reservations/{token}` → `{storeName, storePhone, status, pickupAt, items:[{name, requestedQuantity, confirmedQuantity, unitPrice}], totalPrice, phoneMasked, cancellable}`
  - `POST /api/reservations/{token}/cancel` → 확인됐던 예약이면 `ownerConfirmedCancelled` enqueue
  - 없는 토큰 → 404 `RESERVATION_NOT_FOUND`

- [ ] **Step 1: 실패하는 테스트** (clock 2026-12-10 10:05, 메뉴 공개됨)

```java
@Test void todayShowsPublishedMenuAndSlots()           // pickupSlots[0] == "11:00", 품절 항목 soldOut=true
@Test void todayOnWeekendIsClosed()                    // clock 12-12 → openToday=false
@Test void createReservationEnqueuesTwoNotifications() // 201, outbox 타입 {CUSTOMER_RECEIVED, OWNER_NEW_RESERVATION}
@Test void rejectsItemNotInTodaysPublishedMenu()       // 어제 메뉴 항목 / 다른 가게 항목 / 공개 전 → 400 ITEM_NOT_AVAILABLE 또는 409 DAILY_MENU_NOT_PUBLISHED
@Test void rejectsSoldOutItem()                        // 400 ITEM_NOT_AVAILABLE
@Test void activeLimitCountsNormalizedPhone()          // "010-1234-5678"로 2건 후 "01012345678"로 3번째 → 409
@Test void requiresPrivacyConsent()                    // privacyConsent=false → 400
@Test void customerViewMasksPhone()                    // phoneMasked == "010-****-5678", 응답 어디에도 "01012345678" 없음
@Test void cancelConfirmedReservationNotifiesOwner()   // OWNER_CONFIRMED_CANCELLED 저장
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 손님 오늘 메뉴 조회·예약·취소 API 추가`

---

### Task 10: 사장님 예약 API (목록·확인·일부 확인·거절·수령)

**Files:**
- Create: `reservation/OwnerReservationService.java`, `reservation/OwnerReservationController.java`, `reservation/dto/*`
- Modify: `menu/OwnerMenuService.java` — `replaceItems`에 넘기는 "사용 중" 집합을 오늘 활성 예약 항목이 참조하는 반찬 ID 조회로 교체 (Task 5 메모)
- Test: `reservation/OwnerReservationControllerTest.java`, `reservation/ReservationConcurrencyTest.java`

**Interfaces:**
- Consumes: Task 3·4·7·8
- Produces:
  - `GET /api/owner/reservations?date=yyyy-MM-dd` (기본 오늘) → 정렬: REQUESTED(접수 오래된 순) → CONFIRMED(픽업 이른 순) → 나머지(최근 변경 순). 항목: `{id, status, customerName, phone(전체), pickupAt, requestedAt, itemCount, totalPrice, containsSoldOutItem, noShowCount}`
    - `containsSoldOutItem`: REQUESTED이고 항목 중 `isAvailable()==false`가 있으면 true (spec 7-3)
    - `noShowCount`: 같은 가게·같은 번호의 NO_SHOW 수 (spec 7-4)
  - `GET /api/owner/reservations/{id}` → 위 + `items:[{reservationItemId, name, unitPrice, requestedQuantity, confirmedQuantity, soldOutNow}]`
  - `POST /api/owner/reservations/{id}/confirm {items:[{reservationItemId, confirmedQuantity}], markSoldOutDailyMenuItemIds:[…]}` → 같은 트랜잭션에서: 예약 락 → `confirm` → 넘겨받은 오늘 메뉴 항목 품절 처리(이 가게 오늘 메뉴가 아니면 400) → `confirmed` enqueue(일부면 PARTIALLY)
  - `POST /api/owner/reservations/{id}/reject {reason}` → `rejected` enqueue
  - `POST /api/owner/reservations/{id}/pickup`
  - `POST /api/owner/reservations/{id}/no-show`
  - 모든 조회·변경은 `findByIdAndStoreId(id, principal.storeId())` — 없으면 404

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void listOrdersRequestedFirst()
@Test void listFlagsSoldOutAndNoShowCount()
@Test void confirmPartialEnqueuesPartialMessageAndMarksSoldOut()  // 멸치볶음 0 + markSoldOut → 메뉴 품절, CUSTOMER_PARTIALLY_CONFIRMED
@Test void confirmTwiceReturnsConflictAndEnqueuesOnce()          // 두 번째 409, CUSTOMER_CONFIRMED 행 1개
@Test void ownerCannotAccessOtherStoreReservation()               // GET/confirm 모두 404
@Test void ownerSeesFullPhone()                                   // phone == "01012345678"
@Test void removingTodayMenuItemWithActiveReservationIsConflict() // PUT items → 409 DAILY_MENU_ITEM_IN_USE
// ReservationConcurrencyTest: 같은 예약에 사장님 confirm과 손님 cancel을 두 스레드로 동시에(CountDownLatch) 10회 반복
//   → 매번 둘 중 정확히 하나만 성공, 최종 상태는 CONFIRMED 또는 CANCELLED, 이력 행 2개(접수 + 하나)
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — 두 개로: `feat: 사장님 예약 목록·확인·일부 확인·거절·수령 API 추가` / `test: 사장님 확인과 손님 취소 동시 요청 테스트 추가`

---

### Task 11: 시간 규칙 스케줄러 (확인 지연·자동 만료·안 옴)

**Files:**
- Create: `reservation/ReservationRuleScheduler.java`, `reservation/ReservationRuleService.java`
- Modify: `reservation/ReservationRepository.java`
- Test: `reservation/ReservationRuleServiceTest.java` (IntegrationTestSupport, clock 이동)

**Interfaces:**
- Consumes: Task 7·8
- Produces:
  - `ReservationRepository`:
    - `List<Long> findIdsForDelayAlert(ReservationStatus REQUESTED, LocalDateTime now, Pageable)` — `delayAlertAt <= now and delayAlertSentAt is null`
    - `List<Long> findIdsToExpire(ReservationStatus REQUESTED, LocalDateTime now, Pageable)` — `expiresAt <= now`
    - `List<Long> findIdsForNoShow(ReservationStatus CONFIRMED, LocalDateTime now, Pageable)` — `closesAt <= now`
  - `ReservationRuleService` — 예약 **하나당 트랜잭션 하나**(`@Transactional(propagation = REQUIRES_NEW)`), 락으로 다시 읽어 상태가 이미 바뀌었으면 건너뜀:
    - `void sendDelayAlert(Long id)` → `markDelayAlertSent` + `delayed` + `ownerDelayReminder`
    - `void expire(Long id)` → `expire` + `expired`
    - `void markNoShow(Long id)` → `markNoShow(SYSTEM)` (문자 없음)
  - `ReservationRuleScheduler` — `@Scheduled(fixedDelay = 60_000)` 하나에서 세 조회를 100건씩 돌림. 한 건 실패는 로그(예약 ID만)를 남기고 다음 건 진행. 서버는 한 대라 중복 실행 방지 없음 (spec 11장)

- [ ] **Step 1: 실패하는 테스트** (접수 10:05, 픽업 11:00 → expiresAt 10:35, delayAlertAt 10:15, 가게 마감 19:30)

```java
@Test void delayAlertAtTenMinutes()        // clock 10:15 → CUSTOMER_DELAYED + OWNER_DELAY_REMINDER, 10:16 다시 돌려도 추가 없음
@Test void noDelayAlertIfConfirmed()       // 10:10 확인 → 10:15 실행 → 알림 없음
@Test void expiresAtExpiresAt()            // 10:35 → EXPIRED + CUSTOMER_EXPIRED
@Test void confirmedIsNotExpired()
@Test void noShowAtClosing()               // 확인 후 clock 19:30 → NO_SHOW, 손님 문자 없음
@Test void pickedUpIsNotMarkedNoShow()
@Test void oneFailureDoesNotStopOthers()   // 예약 3건 중 1건 처리에서 예외 → 나머지 2건 처리됨
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현** — gongu `OrderExpiryScheduler`의 "ID 조회 → 건별 트랜잭션" 구조를 따르되 메트릭(Counter/Timer)은 넣지 않는다.
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 확인 지연 안내·자동 만료·안 옴 처리 스케줄러 추가`

---

### Task 12: 개인정보 보관 기간 파기

**Files:**
- Create: `reservation/PrivacyPurgeScheduler.java`
- Modify: `reservation/ReservationRepository.java`, `notification/NotificationOutboxRepository.java`
- Test: `reservation/PrivacyPurgeSchedulerTest.java`

**Interfaces:**
- Consumes: `Reservation.erasePersonalInfo()` (Task 7), `ReservationProperties.phoneRetentionDays` (Task 6)
- Produces:
  - `void PrivacyPurgeScheduler.purge()` — `@Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")`. `reservationDate < 오늘 − 90일`이고 `phone is not null`인 예약을 `erasePersonalInfo()`. 같은 예약의 `NotificationOutbox` 행은 `recipient`를 `"(삭제됨)"`, `body`를 `"(삭제됨)"`으로 바꾼다. 1,000건씩 반복
  - 예약 행·상태 이력·금액은 남긴다 (12장 숫자 집계용)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void purgesOlderThanRetention()    // 오늘 2026-12-10: 2026-09-10 예약 → phone null, 2026-09-11 예약 → 유지
@Test void purgeAlsoClearsOutbox()
@Test void purgeKeepsStatusAndPrice()
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — PASS
- [ ] **Step 5: 커밋** — `feat: 손님 전화번호 90일 보관 후 파기 추가`

---

### Task 13: 첫 가게 시드와 전체 흐름 확인

**Files:**
- Create: `server/scripts/seed/sample-store.sql`, `server/scripts/seed/README.md`
- Test: `support/SeedScriptTest.java`, `support/EndToEndFlowTest.java`

**Interfaces:**
- Consumes: 전체
- Produces:
  - 시드: 샘플 가게 `샘플반찬`, slug `sample-banchan`, 전화 `02-000-0000`, 평일 09:00~20:00. 반찬은 분류별 샘플 2개씩. 스크립트는 여러 번 돌려도 중복되지 않게(`slug` 기준).
  - README: 시드 실행 → 운영자 토큰으로 `POST /api/admin/stores/{id}/invites` → 초대 링크를 사장님께 전달하는 순서

- [ ] **Step 1: 실패하는 테스트**

```java
// SeedScriptTest: 시드 두 번 실행 → store 1개, menu_item 수 동일
// EndToEndFlowTest (clock 2026-12-10 09:00 → 진행):
//   사장님 초대 로그인 → 오늘 메뉴 만들기(POST today, 시드 반찬 중 3개) → 공개
//   → 손님 today 조회 → 예약(멸치볶음 2, 잡채 1) → 사장님 목록에 REQUESTED
//   → 잡채 0으로 일부 확인 + 품절 → 손님 조회 status CONFIRMED, 잡채 confirmedQuantity 0
//   → 손님 today에서 잡채 soldOut=true → 사장님 pickup → PICKED_UP
//   → outbox 타입 순서: CUSTOMER_RECEIVED, OWNER_NEW_RESERVATION, CUSTOMER_PARTIALLY_CONFIRMED
```

- [ ] **Step 2: 실패 확인** — FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 전체 테스트** — Run: `./gradlew clean test` / Expected: 전체 PASS
- [ ] **Step 5: 커밋** — `chore: 첫 가게 시드와 전체 흐름 테스트 추가`

---

## 이 계획에서 하지 않는 것 (다음 계획)

- 알림 실제 발송, 문자 업체 연동, 웹 푸시 구독 API, 사장님 문자 대체 발송 → 계획 2
- "이거 만들어 주세요" 요청(spec 6-3)과 숫자 집계(12장) → 2차 배포
- 화면 전부, API 문서(REST Docs) → 계획 3 (화면이 API를 쓰기 시작할 때 만든다)
- Dockerfile·HTTPS·CI·서버 → 계획 4

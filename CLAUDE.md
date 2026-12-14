# Banchan

동네 반찬가게 당일 메뉴·픽업 예약 서비스. 서버는 `server/`(Spring Boot, Java 25), 화면은 이후 `web/`.
설계: `docs/specs/`, 구현 계획: `docs/plans/`.

## 커밋 규칙

- 메시지 형식: `type: 작업 내용` (한국어). GitHub 저장소·이슈가 생기면 `(#이슈번호)`를 붙인다.
- `Co-Authored-By` 줄과 AI attribution 금지.
- 커밋은 작은 단위로 나눈다.
- GitHub 원격 저장소 생성·push는 사용자 확인 후에만 한다.

## 코드 규칙

- 엔티티에 public setter 금지. 상태 변경은 엔티티 메서드로 한다.
- 서비스는 유스케이스 조율만 한다. 규칙은 도메인(엔티티)에 둔다.
- 시간은 주입한 `Clock`(Asia/Seoul)으로 계산한다. `LocalDateTime.now()` 직접 호출 금지, `LocalDateTime.now(clock)` 사용.
- 서비스 이름은 미정이므로 코드·문구에 넣지 않는다.
- 손님용 응답·로그·예외 메시지에는 전화번호 전체를 넣지 않는다(`010-****-5678`).

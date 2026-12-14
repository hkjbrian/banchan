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
- 공개 저장소다. 실제 가게의 상호·위치·연락처·메뉴·인터뷰 내용과 개인 사정은 올리지 않는다. 예시는 샘플 값을 쓴다.

## 브랜치·PR 규칙

티켓 번호 대신 `docs/plans/`의 계획 번호(P)와 Task 번호(T)를 쓴다.

- 브랜치: `type/p<계획>-t<Task>-<요약>`. 예: `feat/p1-t04-owner-auth`
  - `type`은 `feat`, `fix`, `docs`, `chore` 중 하나.
  - Task 여러 개를 묶으면 `t06-07`, 계획에 없는 작업은 Task 번호를 뺀다(`docs/p1-readme-convention`).
- PR 제목: `type(scope): 설명 (P1-T04)`
- PR 본문: `.github/pull_request_template.md` 형식.
- 관련 작업끼리 묶어 리뷰할 수 있는 크기로 나눈다. 앞 작업에 의존하면 base를 앞 브랜치로 잡는다.
- 머지는 순서대로 **Create a merge commit**. 머지한 브랜치는 삭제해 다음 PR의 base가 `main`이 되게 한다.

# 샘플 가게 시드

`sample-store.sql`은 샘플 가게 `샘플반찬`(slug `sample-banchan`)과 샘플 반찬 18개를 넣는다. 실제 가게 정보는 저장소에 올리지 않는다.

- 가게는 `slug` 기준으로 한 번만 만들어진다. 몇 번을 돌려도 1개다.
- 반찬은 그 가게에 반찬이 하나도 없을 때만 들어간다. 사장님이 이미 고친 반찬을 다시 돌려서 덮어쓰지 않는다.
- 테이블은 Flyway가 만든다. 서버를 한 번 띄워 마이그레이션이 끝난 DB에 돌린다.

## 1. 시드 실행 (로컬 docker-compose MySQL, 포트 3307)

```bash
cd server
docker compose up -d mysql
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3307 -u root -p banchan < scripts/seed/sample-store.sql
```

비밀번호는 `MYSQL_PASSWORD`(기본값은 compose 파일 참고)를 입력한다. 한글이 깨지지 않게 `--default-character-set=utf8mb4`를 꼭 붙인다.

확인:

```bash
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3307 -u root -p banchan \
  -e "select id, name, slug from store; select count(*) from menu_item;"
```

## 2. 사장님 초대 보내기

1. 운영자 카카오 계정으로 로그인해 운영자 토큰을 받는다. 서버의 `app.auth.operator-kakao-ids`에 그 카카오 ID가 들어 있어야 한다.
   `POST /api/auth/kakao` 본문 `{"kakaoAccessToken": "<카카오 액세스 토큰>"}` → 응답의 `data.accessToken`이 운영자 토큰이다.
2. 위에서 확인한 가게 `id`로 초대를 만든다.

   ```bash
   curl -X POST "http://localhost:8080/api/admin/stores/<가게 id>/invites" \
     -H "Authorization: Bearer <운영자 토큰>"
   ```

3. 응답의 `data.inviteUrl`(`.../owner/join?code=...`)을 사장님께 카카오톡이나 문자로 보낸다. 링크는 한 번만 쓸 수 있고 만료 시각(`expiresAt`)이 있다. 사장님이 링크를 열어 카카오로 로그인하면 이 가게의 사장님 계정이 된다.

# 운영 서버 배포 (CD)

`main`의 CI가 성공하면 `.github/workflows/deploy.yml`이 CI가 GHCR에 올린 이미지(`ghcr.io/tail-friends/tail-server:sha-<커밋 7자리>`)를 운영 서버에 배포한다.
이 문서는 **처음 한 번** 해 둘 서버·GitHub 설정과, 배포 뒤 확인·롤백 방법을 정리한다.

## 배포가 하는 일

1. `docker-compose.prod.yml`을 서버의 `/opt/tail-server/docker-compose.yml`로, `monitoring/`·`caddy/` 폴더를 `/opt/tail-server/` 아래로 올린다. (`caddy/`는 caddy를 켠 서버에서만 쓰인다)
2. `deploy-remote.sh`를 서버에서 실행한다: GHCR 로그인 → `docker compose pull app` → `.env`의 `IMAGE_TAG`를 이번 태그로 적음 → `up -d` → `/api/v1/health-check`를 최대 3분 확인.
3. 성공하면 프로메테우스에 SIGHUP을 보내 바뀐 수집 설정을 다시 읽게 한다. caddy가 떠 있으면 `caddy reload`로 바뀐 프록시 설정도 다시 읽게 한다.
4. 실패하면 `/opt/tail-server/current_tag`에 적힌 이전 태그로 되돌리고(`.env`의 `IMAGE_TAG`도 되돌린다), 이번 배포는 실패로 끝낸다.
5. 결과를 Discord로 알린다. 성공은 알림만, 실패·롤백은 배포한 사람을 태그한다(아래 "배포 알림").

서버에는 DB(PostgreSQL), 앱 컨테이너, 사진 볼륨, 모니터링(프로메테우스·그라파나)이 docker compose로 함께 뜬다. DB·프로메테우스·관리 포트(8081)는 열지 않고, 그라파나는 서버의 127.0.0.1:3000에만 연다.

HTTPS는 두 구성 중 하나를 쓴다.

| 구성 | HTTPS | API(8080) | 설정 |
|---|---|---|---|
| **GSMSV (지금 운영, 기본)** | GSMSV가 `https://tail-api.https.gsmsv.site`를 받아 서버의 8080으로 넘긴다 | 밖에 연다 | 따로 넣을 것 없음 |
| caddy (선택) | 서버의 caddy가 80·443을 받고 인증서를 직접 발급한다 | 서버의 127.0.0.1에만 연다 | 1-6 |

## 1. 서버 준비

아래는 Ubuntu 기준이다. 서버에 SSH로 들어가서 한다.

### 1-1. Docker 설치

```bash
curl -fsSL https://get.docker.com | sudo sh
docker compose version      # Compose v2 플러그인이 보여야 한다
```

### 1-2. 배포용 사용자

배포 전용 사용자를 따로 두는 것을 권장한다. 이미 쓰는 사용자가 있으면 `docker` 그룹에만 넣으면 된다.

```bash
sudo adduser --disabled-password --gecos "" deploy
sudo usermod -aG docker deploy
```

`docker` 그룹은 사실상 서버 관리자 권한이므로, 이 사용자의 SSH 키는 GitHub 시크릿 외에는 공유하지 않는다.

### 1-3. 배포 폴더

```bash
sudo mkdir -p /opt/tail-server
sudo chown deploy:deploy /opt/tail-server
```

### 1-4. 운영 환경 변수 (`/opt/tail-server/.env`)

`deploy` 사용자로 `.env.example`을 참고해 만든다. 이 파일은 저장소에 올리지 않는다.

```bash
sudo -u deploy nano /opt/tail-server/.env
sudo chmod 600 /opt/tail-server/.env
```

운영에서 반드시 확인할 값:

| 변수 | 운영 값 |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `POSTGRES_PASSWORD`, `DB_PASSWORD` | 같은 값. 강한 비밀번호 |
| `DB_USERNAME`, `POSTGRES_USER` | 같은 값 |
| `JWT_SECRET` | `openssl rand -base64 64` 로 만든 값 |
| `KAKAO_*`, `GOOGLE_*`, `APPLE_*` | 소셜 로그인 키. 리다이렉트 URI도 운영 도메인으로 등록 |
| `OAUTH_TOKEN_ENCRYPTION_KEY` | `openssl rand -base64 32`. **바꾸면 저장된 애플 토큰을 풀 수 없다** |
| `STORAGE_PUBLIC_URL` | `https://<API 주소>/files`. GSMSV면 `https://tail-api.https.gsmsv.site/files` |
| `CORS_ALLOWED_ORIGINS` | 관리자 웹의 https origin (웹 리프레시 토큰 쿠키를 쓰므로 `*`는 안 된다) |
| `COMPOSE_PROFILES`, `APP_PORT`, `API_DOMAIN`, `ADMIN_DOMAIN`, `ADMIN_UPSTREAM` | caddy를 켤 때만 넣는다 (1-6). GSMSV 구성에서는 넣지 않는다 |
| `AI_API_KEY` | Gemini API 키 |
| `FCM_CREDENTIALS` | Firebase 서비스 계정 키 JSON을 Base64로 한 줄. 비우면 푸시를 보내지 않는다 |
| `GRAFANA_ADMIN_PASSWORD` | 그라파나 admin 비밀번호. 강한 값. **없으면 `docker compose`가 실패해 배포가 되지 않는다** |
| `ALERT_DISCORD_WEBHOOK_URL` | 그라파나 알림을 보낼 Discord 웹훅 주소(6. 모니터링). 비우면 알림이 나가지 않는다 |
| `DEV_LOGIN_ENABLED` | **넣지 않는다.** 켜면 서버가 시작되지 않는다 |
| `SWAGGER_SERVER_URL` | 넣지 않아도 된다. 운영 Swagger의 서버 주소로 기본 `https://tail-api.https.gsmsv.site`. API 주소를 바꿀 때만 넣는다 |

`DB_URL`과 `STORAGE_LOCAL_PATH`는 `docker-compose.prod.yml`이 덮어쓰므로 적지 않아도 된다.

### 1-5. 방화벽

- GSMSV 구성: SSH 포트와 8080을 연다. GSMSV가 8080으로 붙는다.
- caddy 구성: SSH 포트와 80·443(TCP, 443은 HTTP/3용 UDP도)만 연다. 80은 인증서 발급(HTTP-01)과 https로 넘기는 데 쓴다. 8080은 `APP_PORT=127.0.0.1:8080`로 서버 안에만 게시한다.
- 3001(관리자 웹)도 열지 않는다. 다만 도커가 게시한 포트는 ufw 규칙을 우회하므로, 관리자 웹 쪽 compose에서 게시를 막아야 한다(1-6).
- 5432(DB)는 열지 않는다. compose가 이미 포트를 게시하지 않는다.
- 8081(관리 포트), 9090(프로메테우스), 3000(그라파나)도 열지 않는다. compose가 앞의 둘은 게시하지 않고, 그라파나는 127.0.0.1에만 게시한다.

### 1-6. 자체 도메인과 HTTPS (caddy, 선택)

지금 운영은 GSMSV HTTPS를 쓰므로 caddy는 꺼져 있다. caddy는 compose의 `https` 프로필에 있어 `.env`에 `COMPOSE_PROFILES=https`가 있을 때만 뜬다.

caddy가 `API_DOMAIN`은 앱(`app:8080`)으로, `ADMIN_DOMAIN`은 관리자 웹(`ADMIN_UPSTREAM`)으로 넘기고, 인증서는 Let's Encrypt로 자동 발급·갱신한다. 설정은 `caddy/Caddyfile`.

1. DNS에 `API_DOMAIN`, `ADMIN_DOMAIN`의 A 레코드를 서버 IP로 만든다. 전파된 뒤 배포해야 인증서가 발급된다.
2. 방화벽에서 80·443을 연다(1-5).
3. `.env`에 아래를 넣고 배포한다. `API_DOMAIN`이나 `ADMIN_DOMAIN`이 비어 있으면 caddy 컨테이너가 시작하지 않는다(`docker compose logs caddy`).
   - `COMPOSE_PROFILES=https`
   - `APP_PORT=127.0.0.1:8080` (8080을 밖에 열지 않는다)
   - `API_DOMAIN`, `ADMIN_DOMAIN`, 필요하면 `ADMIN_UPSTREAM`
   - 위 표의 `STORAGE_PUBLIC_URL`, `CORS_ALLOWED_ORIGINS`를 새 도메인으로
4. 확인: `curl -i https://<API_DOMAIN>/api/v1/health-check`
5. 관리자 웹: 지금처럼 서버의 3001에 떠 있으면 기본값(`host.docker.internal:3001`)으로 넘어간다. 3001이 밖에 열리지 않게 하려면 관리자 웹 컨테이너를 이 compose의 네트워크(`tail-server_default`)에 붙이고 포트 게시를 지운 뒤 `ADMIN_UPSTREAM=<관리자 웹 컨테이너 이름>:<포트>`로 바꾼다.

- API 도메인과 관리자 웹 도메인은 같은 상위 도메인 아래에 둔다(`api.<도메인>`, `admin.<도메인>`). 웹 리프레시 토큰 쿠키가 `SameSite=Lax`라 서로 다른 사이트면 쿠키가 전송되지 않는다.
- 소셜 로그인 리다이렉트 URI(카카오·구글), 애플 Services ID의 도메인·Return URL을 https 주소로 등록한다.
- 앱의 API 주소, 관리자 웹(Vercel rewrite)의 API 주소를 `https://<API_DOMAIN>`으로 바꾼다. `APP_PORT=127.0.0.1:8080`로 바꾸면 GSMSV 주소와 `http://<IP>:8080`은 더 이상 연결되지 않으므로 앱·웹 배포 일정과 맞춘다.
- caddy를 다시 끄려면 먼저 `docker compose stop caddy && docker compose rm -f caddy`로 내리고(프로필을 지운 뒤에는 compose가 caddy를 찾지 못한다), `.env`에서 `COMPOSE_PROFILES`와 `APP_PORT`를 지운 뒤 배포한다.
- `caddy-data` 볼륨에 인증서가 있다. 지우면 다시 발급받는데, Let's Encrypt는 같은 도메인 발급 횟수를 제한한다.

## 2. SSH 키

배포 전용 키를 새로 만든다. 개인 키는 GitHub 시크릿에만 넣는다.

```bash
# 내 PC에서
ssh-keygen -t ed25519 -f tail-deploy -N "" -C "tail-server-deploy"

# 공개 키를 서버의 deploy 사용자에게 등록
ssh-copy-id -i tail-deploy.pub deploy@<서버 주소>
```

서버 호스트 키(`SSH_KNOWN_HOSTS` 값)는 내 PC에서 받아 **지문을 서버 콘솔과 대조한 뒤** 쓴다.

```bash
ssh-keyscan -p <포트> <서버 주소>
```

시크릿에 넣은 뒤 PC에 남은 `tail-deploy` 개인 키 파일은 지운다.

## 3. GitHub 설정

저장소 Settings → Environments → **New environment** → 이름 `prod`.
(권장) Deployment protection rules에서 `main` 브랜치만 허용한다.

`prod` environment의 **Secrets**에 등록한다.

| 이름 | 값 |
|---|---|
| `SSH_HOST` | 서버 주소 |
| `SSH_PORT` | SSH 포트 (보통 22) |
| `SSH_USER` | `deploy` |
| `SSH_PRIVATE_KEY` | `tail-deploy` 개인 키 전체 (BEGIN/END 줄 포함) |
| `SSH_KNOWN_HOSTS` | `ssh-keyscan` 결과. 비워 두면 접속 시점의 키를 그대로 신뢰해 경고가 뜬다 |

배포 알림은 PR 알림과 같은 저장소 시크릿 `DISCORD_WEBHOOK_URL`과 변수 `DISCORD_USER_MAP`을 쓴다. 따로 등록할 것이 없다.

GHCR 로그인은 워크플로의 `GITHUB_TOKEN`(`packages: read`)으로 하므로 따로 등록할 것이 없다.
패키지가 다른 저장소에 연결돼 있으면 Packages → tail-server → Package settings에서 이 저장소에 읽기 권한을 준다.

## 4. 첫 배포

1. 준비가 끝나면 `main`에 반영한다(릴리즈 PR). CI가 성공하면 Deploy가 자동으로 시작된다.
2. 또는 Actions → Deploy → **Run workflow**. `image_tag`를 비우면 `main` 최신 커밋을 배포한다.
3. 로그에 `OK: sha-xxxxxxx 배포 완료`가 나오면 성공이다.

첫 배포는 `current_tag`가 없어서 실패해도 롤백할 이전 버전이 없다. 실패하면 로그의 컨테이너 로그를 보고 `.env`부터 확인한다.

## 5. 확인

```bash
ssh deploy@<서버 주소>
cd /opt/tail-server
cat current_tag                          # 지금 떠 있는 태그
docker compose ps                        # postgres, app, prometheus, grafana 모두 running (postgres는 healthy)
docker compose logs --tail 100 app
curl -i http://localhost:8080/api/v1/health-check
```

- `docker-compose.prod.yml`은 이미지 태그를 `IMAGE_TAG`로 받는다. 배포 스크립트가 `.env`에 적어 두므로 서버에서 `docker compose`를 그대로 쓰면 된다. `.env`의 `IMAGE_TAG`는 직접 고치지 않는다. 다른 버전은 Deploy로 띄운다.
- `.env`는 `deploy` 사용자만 읽을 수 있다(600). 다른 계정(예: `ubuntu`)으로 접속했다면 `sudo -u deploy docker compose ps`처럼 `deploy`로 실행한다.
- `required variable IMAGE_TAG is missing a value`가 나오면 이 방식이 들어간 뒤 아직 배포한 적이 없는 것이다. Deploy를 한 번 실행하거나, 그 전까지는 `IMAGE_TAG=$(cat current_tag) docker compose ps`로 쓴다.

## 배포 알림

Deploy가 끝나면 Discord(PR 알림과 같은 채널)로 결과를 보낸다. 취소된 실행은 보내지 않는다.

| 알림 | 뜻 | 할 일 |
|---|---|---|
| 🚀 배포했어요 | 헬스 체크 통과 | 없음 |
| ⚠️ 이전 버전으로 되돌렸어요 | 새 버전이 헬스 체크 실패, 직전 태그로 복구됨 | 실행 로그의 컨테이너 로그로 원인을 고치고 다시 배포 |
| 🚨 이전 버전으로도 되돌리지 못했어요 | 서버가 내려가 있을 수 있음 | 서버에 접속해 `docker compose ps`, `logs app`을 바로 확인 |
| 🚨 배포가 실패했어요 | 컨테이너를 바꾸기 전 단계에서 실패 (`.env` 누락, SSH, pull 등) | 실행 로그에서 실패한 단계 확인. 서버는 이전 버전 그대로일 가능성이 높다 |

## 6. 모니터링

그라파나는 밖으로 열지 않으므로 SSH 터널로 접속한다.

```bash
# 내 PC에서. 접속해 둔 동안 http://localhost:3000 이 서버의 그라파나다
ssh -N -L 3000:127.0.0.1:3000 deploy@<서버 주소>
```

- 로그인: `admin` / `.env`의 `GRAFANA_ADMIN_PASSWORD`
- 대시보드 → 꼬리친구 → **꼬리친구 서버**
- 프로메테우스를 직접 보려면 서버에서 `docker compose exec prometheus wget -qO- localhost:9090/api/v1/targets`
- 지표는 15일 또는 2GB까지 보관한다(`docker-compose.prod.yml`의 `--storage.tsdb.retention.*`).
- 대시보드 JSON은 배포 뒤 30초 안에 다시 불러온다. 데이터소스 설정(`monitoring/grafana/provisioning/datasources`)을 바꿨다면 `docker compose restart grafana`가 필요하다.
- `GRAFANA_ADMIN_PASSWORD`는 그라파나를 처음 만들 때만 적용된다(볼륨에 저장). 나중에 바꾸려면 `docker compose exec grafana grafana cli admin reset-admin-password <새 비밀번호>`.

### 알림

`monitoring/grafana/provisioning/alerting/tail-server.yml`의 규칙을 1분마다 평가해 `.env`의 `ALERT_DISCORD_WEBHOOK_URL`로 보낸다. 같은 알림은 4시간마다 다시 보내고, 풀리면 해결 메시지를 보낸다.

| 알림 | 조건 |
|---|---|
| 서버 응답 없음 | 프로메테우스가 `app:8081`을 2분 넘게 수집하지 못함 (배포 재시작은 1분 안에 끝나 울리지 않는다) |
| 5xx 비율 높음 | 5분 동안 5xx가 5건 이상이고 전체의 5% 초과, 5분 지속 |
| 응답 지연 | p95가 2초 초과, 10분 지속 (10분 요청 20건 이상일 때만. 사진 AI 분석·리포트·내보내기 제외) |
| DB 커넥션 대기 | 커넥션을 기다리는 요청이 5분 넘게 있음 |
| 힙 메모리 부족 | 힙 사용률 90% 초과, 15분 지속 |

- 그라파나는 알림 규칙을 시작할 때만 읽는다. 규칙을 바꾼 PR이 배포되면 서버에서 `docker compose restart grafana`로 다시 불러온다. 웹훅 주소를 바꿨을 때는 `docker compose up -d grafana`.
- 프로비저닝으로 넣은 규칙은 그라파나 화면에서 고칠 수 없다. 이 파일을 고쳐 PR로 반영한다.
- 웹훅이 비면 연결되지 않는 주소(`127.0.0.1:9`)로 대신 채운다. 주소가 비면 그라파나가 시작하지 못하기 때문이다. 이때 알림은 그라파나 로그에 전송 실패로만 남는다.
- 알림이 오는지 보려면 그라파나 → Alerting → Contact points → discord → **Test**.

## 7. 롤백·재배포

- 이전 버전으로 되돌리기: Actions → Deploy → Run workflow → `image_tag`에 이전 태그(예: `sha-1a2b3c4`). 태그는 GHCR 패키지 목록이나 이전 Deploy 실행 로그에서 찾는다.
- 배포가 헬스 체크에 실패하면 스크립트가 직전 태그로 자동 복구한다. 이 경우에도 Deploy 실행은 실패로 표시되니 원인을 고친 뒤 다시 배포한다.
- DB 마이그레이션은 앱이 뜰 때 자동 적용된다. 롤백해도 이미 적용된 마이그레이션은 되돌아가지 않으므로, 컬럼 삭제 같은 변경은 한 번에 올리지 않는다.
- 데이터를 되돌려야 하면 백업에서 복원한다. 백업 주기·확인·복원은 [backup.md](backup.md).

## 문제 해결

| 증상 | 확인할 것 |
|---|---|
| `Permission denied (publickey)` | 공개 키가 `deploy` 사용자의 `~/.ssh/authorized_keys`에 있는지, 시크릿의 개인 키가 짝이 맞는지 |
| `Host key verification failed` | `SSH_KNOWN_HOSTS`가 현재 서버의 호스트 키와 같은지(서버를 새로 만들었다면 다시 받는다) |
| `permission denied ... docker.sock` | `deploy` 사용자가 `docker` 그룹인지 (그룹 추가 후 재접속 필요) |
| `pull access denied` / `denied` | 패키지 읽기 권한, Deploy 잡의 `packages: read` |
| 헬스 체크 실패, 서버가 안 뜸 | `docker compose logs app`. 대부분 `.env`의 누락·오타, DB 비밀번호 불일치, `DEV_LOGIN_ENABLED=true` |
| `GRAFANA_ADMIN_PASSWORD is required` | 서버 `.env`에 `GRAFANA_ADMIN_PASSWORD`를 넣는다. `.env`는 `deploy` 소유라 `echo "..." \| sudo -u deploy tee -a .env`로 추가한다 |
| `IMAGE_TAG is required` (서버에서 직접 실행할 때) | 위 "5. 확인" 참고 |
| 그라파나 대시보드에 데이터가 없음 | 프로메테우스 타깃(`app:8081`)이 UP인지. 서버가 관리 포트 8081을 열었는지(`docker compose logs app`의 `Tomcat started on port 8081`) |
| DB 비밀번호를 바꿨는데 접속 실패 | Postgres는 처음 만들 때의 비밀번호를 볼륨에 저장한다. `.env`만 바꾸면 반영되지 않는다 |

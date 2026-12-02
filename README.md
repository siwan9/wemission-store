# 위미션 캠프 매점

Spring Boot / Thymeleaf / PostgreSQL 기반의 모바일 주문 기록 앱입니다. 결제는 외부에서 처리합니다.

## 로컬 실행

Java 21 이상을 준비하고 프로젝트 루트의 `.env.supabase`에 접속 정보를 설정합니다. 앱 실행에 로컬 DB나 Docker는 필요하지 않습니다.

```sh
./gradlew bootRun
```

http://localhost:8080 접속 후 설정한 PIN으로 입장합니다. 연도와 여름·겨울 계절을 선택해 캠프를 만들면 1~3차 캠프와 각 차수의 1~3일차 영업 카드가 시작 전 상태로 자동 생성됩니다.
캠프·차수·일차를 선택해 원하는 영업을 독립적으로 시작할 수 있습니다. 시작하면 주문 화면으로 이동하고, 영업을 마감하면 선택 화면으로 돌아옵니다. `+` 버튼으로 차수를 더 추가할 수 있고 차수 번호만 수정할 수
있습니다. 휴지통 버튼으로 삭제하면 해당 항목의 하위 영업과 주문 기록도 영구 삭제됩니다. 예시 PIN은 운영에 사용하지 마세요. 기본 메뉴는 샘플입니다.

진행 중인 영업이 있으면 로그인 후 바로 주문 화면이 열립니다. 좌측 상단 메뉴에서 캠프·차수 선택, 매출 확인, 메뉴 관리, 조리 화면, 번호 안내 화면으로 이동합니다. 메뉴 관리에서 카테고리를 만들고 캠프별로
사용할 메뉴를 선택합니다. 메뉴의 이름·가격·카테고리와 전체 판매 중지 상태는 공통이며, 캠프별 사용 여부는 따로 저장됩니다. 카테고리를 삭제하면 속한 메뉴도 모든 캠프의 목록과 새 주문에서 제외됩니다. 과거 주문
기록은 유지됩니다. 조리 화면에는 실제 주문이 표시되며 `조리 중`, `조리 완료`, `취소` 상태로 관리합니다. 조리 중에는 고객 요청에 따라 기존 메뉴의 수량 변경·제거와 새 메뉴 추가가 가능하며, 주문 전체를
영구 삭제할 수도 있습니다. `취소`는 기록을 남기고 매출에서 제외하며, `영구 삭제`는 주문과 항목을 DB에서 제거합니다. 새 주문 자동 새로고침은 아직 연결하지 않았으므로 화면을 다시 열어 확인합니다. 번호 안내
화면은 여전히 예시 데이터 시안입니다.

```sh
./gradlew test
```

DB 통합 테스트는 Docker의 PostgreSQL Testcontainers를 사용합니다. Docker 데몬이 실행 중이어야 테스트할 수 있습니다.

설계와 운영 방법: [구현 설명](docs/implementation.md)

## Supabase 연결 (Render / Cloudtype)

Spring의 기존 JPA와 Flyway로 Supabase PostgreSQL에 접속합니다. Supabase SDK나 Edge Function은 필요하지 않습니다.

1. Supabase 프로젝트의 **Connect → Session pooler → JDBC**에서 호스트와 사용자명을 확인합니다. IPv4에서도 가능한 **5432** 포트의 Session pooler를
   사용합니다. Transaction pooler(6543)는 선택하지 마세요.
2. 배포 플랫폼의 환경변수에 [.env.supabase.example](.env.supabase.example)의 항목을 입력하고 실제 값으로 교체합니다. `DB_URL`에는 JDBC 호스트/포트/DB 이름만 넣고
   사용자와 비밀번호는 각각 `DB_USERNAME`, `DB_PASSWORD`에 넣습니다. Supabase API 키가 아닌 DB 비밀번호입니다.
3. 별도 프로필 없이 실행하면 SSL 연결과 기본 5개의 커넥션 풀을 사용합니다. 최초 DB 초기화 때는 `STORE_PIN` 환경변수에 6~12자리 PIN을 설정합니다. 앱은 이를 Argon2id
   해시로 `camp_store.staff_credential`에 한 번 저장하며, 이후 로그인은 DB의 해시를 확인합니다. 기존 BCrypt 해시는 로그인 성공 시 Argon2id로 자동 갱신됩니다. 초기화
   후 `STORE_PIN` 환경변수는 제거해도 됩니다. Dockerfile로 앱을 배포하고 `/actuator/health`로 상태를 확인합니다.

앱 테이블과 Flyway 적용 이력은 모두 `camp_store` 스키마에 저장합니다. Flyway가 최초 실행 시 스키마와 테이블, 샘플 메뉴를 생성합니다. V7은 기존 날짜별 주문을 `기존 기록 → 기존 영업`
아래로 이전합니다. JPA와 네이티브 SQL도 같은 스키마를 사용합니다. Supabase Table Editor에서 `camp_store`를 선택하면 테이블을 확인할 수 있습니다. DB 계정에는 스키마 생성/변경
권한이 필요합니다. `camp_store`를 Supabase Data API의 exposed schemas에 추가하지 마세요. 기존 로컬 DB 데이터는 자동 이관되지 않습니다.

모든 실행 프로필에서 Supabase 연결 설정을 사용합니다. 로컬에서는 `.env.supabase.example`을 프로젝트 루트의 `.env.supabase`로 복사하고 실제 값을 입력한
뒤 `./gradlew bootRun` 또는 IDE에서 실행합니다. 실행 작업 디렉터리는 프로젝트 루트로 설정하세요. HTTP localhost에서는 파일의 `COOKIE_SECURE=false`를 설정합니다. 배포
환경에서는 `true`를 사용합니다.

앱이 `.env.supabase`를 Java properties 형식으로 자동으로 읽습니다. 따옴표나 `export`를 붙이지 않으며, 값에 역슬래시가 있으면 properties 문법에 맞게 이스케이프해야 합니다.
배포 플랫폼 환경변수가 파일 값보다 우선합니다. DB 설정이 없으면 실패하며 localhost로 대체하지 않습니다. 실제 비밀번호 파일은 Git과 Docker 빌드에서 제외됩니다.

앱 재배포 후에도 DB 데이터와 PIN 해시는 유지됩니다. PIN을 바꾸려면 `staff_credential.password_hash`를 새 Argon2id 해시로 갱신해야 합니다. 무료 DB의 휴면 정책과 백업은
별도 관리가 필요합니다. 실제 Supabase 접속은 계정별 연결 정보를 설정한 뒤 검증해야 합니다.

공식 가이드: https://supabase.com/docs/guides/getting-started/quickstarts/spring-boot

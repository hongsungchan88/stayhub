# stayhub

중소형 숙박업소가 **객실·예약 관리(PMS)**와 **홈페이지 콘텐츠 관리(CMS)**를 한곳에서 하도록 만든 통합 관리 시스템입니다.

- **기간** 2026.09 ~ 2026.12
- **팀** 창업 동아리 4명 (총괄 1, 기능 담당 3)
- **결과** 관리자·게스트 화면 29개 구현, 교내 시제품 전시회 시연(2026.12.1~3)
- **기술** Java 21 · Spring Boot 3.5 · Spring Data JPA · MySQL 8.4 · Thymeleaf · AdminLTE · GitHub Actions

학습·시연용 프로젝트이며 실제로 운영한 서비스는 아닙니다. 결제는 상태만 처리하고(PG 연동 없음), 외부 예약 채널은 모의 데이터, 이메일·알림은 서버 로그로 대신합니다.

## 화면

화면 속 예약자와 숙소는 모두 시연용 가상 데이터입니다.

| 게스트 숙소 소개 | 게스트 예약하기 |
| --- | --- |
| ![게스트 숙소 소개 화면](docs/images/screens/guest-home.jpg) | ![날짜와 인원으로 빈 객실을 조회하는 화면](docs/images/screens/guest-booking.jpg) |

| 관리자 대시보드 | 예약 목록 |
| --- | --- |
| ![가동률, 채널별 예약, 매출 그래프가 있는 대시보드](docs/images/screens/admin-dashboard.jpg) | ![예약 검색과 예약 목록 화면](docs/images/screens/admin-reservations.jpg) |

| 객실 현황 보드 | 결제 / 환불 내역 |
| --- | --- |
| ![객실별 상태를 보여 주는 현황 보드](docs/images/screens/admin-rooms.jpg) | ![결제 상태와 환불 요청 버튼이 있는 결제 내역 화면](docs/images/screens/admin-payments.jpg) |

## 주요 기능

- **예약** 등록·변경·취소·노쇼, 체크인/체크아웃, 특별 요청, 모의 채널 예약 가져오기
- **객실** 현황 보드, 상태 이력, 청소 일정 배정
- **결제** 결제·환불, 추가 요금 정산, 세금계산서·영수증 상태 관리, 채널 수수료
- **콘텐츠** 숙소 소개·사진, 가이드북, 게스트 예약 페이지, 통합 인박스
- **통계·계정** 가동률·채널·매출 대시보드와 CSV, 직원 계정과 역할별 접근 제어

## 역할

| 담당 | 맡은 부분 |
| --- | --- |
| **총괄 ([hongsungchan88](https://github.com/hongsungchan88))** | 설계 규칙·참고 구현, 로그인·세션, 예약 중복 방지와 결제 상태 전이의 기본 구조, 게스트 화면·공개 API, 통합 인박스, CI, PR 검토 |
| 팀원 A | 회원가입·직원 계정, 통계 대시보드, 숙소 소개 편집 |
| 팀원 B | 예약 기능과 화면, 체크인/체크아웃, 모의 채널, 내 예약 조회 |
| 팀원 C | 객실·청소, 결제·환불, 추가 요금, 세금계산서 |

구현과 검토에 AI 도구(Claude)를 사용했습니다. 설계 규칙을 먼저 정해 두었고, PR 본문에는 작성자가 동작을 본인 말로 설명하도록 했습니다.

## 문제 해결

### 1. 같은 객실의 동시 예약

두 요청이 동시에 겹침 검사를 통과하면 같은 날짜에 예약이 두 건 생깁니다. 새 예약끼리는 서로 충돌할 행이 없어서, 예약에 `@Version`을 붙이는 것만으로는 막을 수 없습니다.

그래서 두 요청이 함께 보는 **객실**의 버전을 예약할 때 강제로 올렸습니다. 먼저 커밋한 요청만 성공하고 나머지는 409를 받습니다.

```java
// RoomRepository
@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
Optional<Room> findForReservationById(Long id);
```

- **검증** 두 요청이 모두 겹침 검사를 통과한 상황을 만들어 하나만 커밋되는지 확인합니다. ([ReservationConcurrencyTest](src/test/java/com/stayhub/reservation/ReservationConcurrencyTest.java))
- **한계** 날짜가 겹치지 않아도 같은 객실에 동시에 예약하면 한쪽이 실패합니다. 자동 재시도는 없습니다.

### 2. 흩어지기 쉬운 결제 상태 검사

환불이 끝난 결제가 다시 바뀌지 않도록, 허용하는 상태 변화를 [`PaymentStatus.canChangeTo`](src/main/java/com/stayhub/payment/entity/PaymentStatus.java) 한 곳에서만 정했습니다. 환불과 환불 거절이 동시에 들어오면 `@Version`으로 하나만 반영합니다. ([PaymentConcurrencyTest](src/test/java/com/stayhub/payment/PaymentConcurrencyTest.java))

### 3. 공통 설정 덮어쓰기 사고

한 PR이 공통 설정 파일을 예전 버전으로 덮어써 관리자 화면의 로그인 확인이 빠진 채 머지됐습니다. [#38](https://github.com/hongsungchan88/stayhub/pull/38)에서 복구하고, 공통 파일은 줄만 추가하는 규칙을 세웠습니다. 이후 모든 PR에서 전체 테스트를 돌리고 통과해야 머지되도록 [CI](.github/workflows/test.yml)를 걸었습니다.

## 설계에서 정한 것

- **인증** 세션과 인터셉터로 처리하고, 로그인할 때 세션을 새로 발급하며 계정당 1세션만 유지합니다. 서버가 여러 대가 되면 공용 세션 저장소가 필요합니다.
- **연관관계** 다른 테이블은 `Long` ID로만 참조하고 조인은 JPQL로 씁니다. 도메인끼리 엔티티가 얽히는 것과 지연 로딩 예외를 피하려는 선택입니다.
- **팀 규약** 가이드북 기능 하나를 먼저 완성해 참고 구현으로 두고, 나머지 기능은 같은 구조로 만들었습니다.

## 실행 방법

JDK 21과 MySQL 8.4가 필요합니다.

1. 데이터베이스를 만듭니다. 테이블은 실행할 때 자동으로 생깁니다.

   ```sql
   CREATE DATABASE stayhub DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```

2. `src/main/resources/application-local.yml.example`을 같은 폴더에 `application-local.yml`로 복사하고 DB 비밀번호를 채웁니다. 이 파일은 커밋되지 않습니다.

3. 실행한 뒤 <http://localhost:8080> 을 엽니다. Windows 명령 프롬프트에서는 `gradlew bootRun`입니다.

   ```bash
   ./gradlew bootRun
   ```

처음에는 "준비 중인 숙소입니다."가 나오는 것이 정상입니다. 화면을 데이터가 있는 상태로 보려면 [시연 데이터 안내](docs/demo/README.md)를 따라 하세요. 실행이 안 되면 [문제 해결 문서](docs/troubleshooting.md)를 보세요.

## 문서

- [API 명세서](docs/api-spec.md)
- [새 기능 작성 가이드](docs/how-to-new-feature.md) · [새 화면 작성 가이드](docs/how-to-new-screen.md)
- [팀 개발 규칙](docs/team-guide.md)

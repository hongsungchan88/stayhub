# 팀 개발 규칙

2026년 9~12월 팀 개발 때 쓴 규칙입니다.

## 담당

| 담당 | 영역 | 브랜치 코드 |
| --- | --- | --- |
| 팀원 A | 계정·통계·시스템 | `acc` `sta` `sys` |
| 팀원 B | 예약·채널 | `rsv` `chn` `gst` |
| 팀원 C | 객실·결제 | `rom` `pay` |
| 총괄 | 콘텐츠·커뮤니케이션 | `cms` `com` `gst` |

> `gst`는 게스트 영역 화면(SCR-GST-01~05)입니다. 팀원 B·총괄이 나눠 맡습니다.

## 개발 규칙

- **브랜치** `main` / `feature-{코드}-{작업명}` — 예: `feature-rsv-checkin`
- **커밋** `[도메인] 작업내용` — 예: `[RSV] 예약 목록 검색 조건 추가`
- **병합** main 직접 push 금지. feature → PR → **자동 테스트(gradle-test) 통과** → 총괄 승인 → Squash merge → 브랜치 삭제
- 머지 전에 PR 화면의 **[Update branch]** 를 눌러 최신 main을 반영하세요(누르면 테스트가 다시 돕니다). 실패하면 [PR 테스트(CI)](troubleshooting.md#pr-테스트ci) 참고
- **PR 본문** 무엇을 / 왜 / 확인한 것 / 관련 기능ID 4항목 필수. 변경 파일 20개 이하
- PR 본문에 본인 말로 동작을 설명하지 못하면 머지하지 않습니다
- **금지** main 직접 push · `git push -f` · 남의 도메인 파일 임의 수정
- **커밋 제외** DB 접속정보, `application-local.yml`, 빌드 결과물, 10MB 초과 파일

## 막혔을 때

먼저 [troubleshooting.md](troubleshooting.md)에서 같은 에러가 있는지 찾아보세요.

같은 문제로 **30분**을 넘겼으면 바로 총괄에게 연락하세요. 혼자 세 시간 붙잡는 것이 팀에 더 손해입니다. 연락할 때 아래 세 가지를 함께 보내주세요.

1. 실행한 명령어
2. 에러 메시지 전문 (스크린샷보다 텍스트)
3. `git status` 출력

## 가이드

- 팀 Git 매뉴얼 — [첫 PR 연습 순서](practice/README.md) · [Git 문제 해결](troubleshooting.md#git)
- API 명세서 — [api-spec.md](api-spec.md)

## 기술 스택

**JDK 21 / Spring Boot 3.5.16 / Gradle 8.14.5 / MySQL 8.4** · JPA · Thymeleaf

버전은 고정입니다. 다른 버전을 설치하거나, IntelliJ가 띄우는 Gradle·플러그인
업그레이드 제안을 수락하지 마세요. 한 명만 올려도 그 사람 빌드가 깨집니다.
변경이 필요하면 정기 회의 안건으로 올려주세요.

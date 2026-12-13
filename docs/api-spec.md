# StayHub API 명세서

- 기준 커밋: `d6f58c2` (main)
- 작성일: 2026-12-11
- 이 문서는 컨트롤러·DTO·인터셉터 코드에서 읽은 내용만 적었습니다. 코드가 바뀌면 이 문서도 함께 고쳐 주세요.

## 목차

1. [공통](#1-공통)
2. [도메인별 API](#2-도메인별-api) — account, content, room, reservation, payment, channel, message, statistics
3. [게스트용 API (/api/public/**)](#3-게스트용-api-apipublic)
4. [화면 주소](#4-화면-주소)
5. [1차에 없는 것 (v2)](#5-1차에-없는-것-v2)

---

## 1. 공통

### 1.1 응답 형식 (`ApiResponse`)

성공이든 실패든 아래 세 필드로 응답합니다. (예외: `GET /api/statistics/export` 는 성공 시 CSV 파일)

| 필드 | 타입 | 설명 |
|---|---|---|
| `success` | boolean | 성공 여부. 실패면 false |
| `data` | T | 실제 데이터. 실패했거나 돌려줄 데이터가 없으면 null |
| `message` | String | 안내 메시지. 없으면 null. 실패한 경우 사유가 담깁니다 |

```json
{ "success": true,  "data": { }, "message": null }
{ "success": false, "data": null, "message": "예약을 찾을 수 없습니다." }
```

### 1.2 페이지 응답 (`PageResponse`)

목록 API 의 `data` 자리에 들어갑니다. 한 페이지는 20건 고정이고(`DEFAULT_PAGE_SIZE = 20`), `page` 쿼리는 0부터 시작합니다.

| 필드 | 타입 | 설명 |
|---|---|---|
| `content` | List&lt;T&gt; | 이번 페이지의 항목들 |
| `page` | int | 현재 페이지 번호 (0부터) |
| `size` | int | 한 페이지 크기 |
| `totalElements` | long | 전체 항목 수 |
| `totalPages` | int | 전체 페이지 수 |

### 1.3 상태 코드 (`GlobalExceptionHandler`)

| 코드 | 언제 | 응답 message |
|---|---|---|
| 200 | 성공 | (대부분 null) |
| 400 | 업무 규칙 위반 (`BusinessException`). **"찾을 수 없습니다" 도 404 가 아니라 400** 입니다 | 서비스가 던진 문구 그대로 |
| 400 | `@Valid` 검증 실패 | `필드명: 검증 문구` 를 `, ` 로 이어 붙임. 예) `email: 이메일 형식이 올바르지 않습니다.` |
| 400 | 주소·쿼리 값의 타입 오류 (enum 에 없는 값, 숫자 자리에 글자) | `{파라미터명} 값이 올바르지 않습니다.` |
| 400 | 요청 본문(JSON)을 읽을 수 없음 (문법 오류, enum 에 없는 값, 타입 불일치, 본문 없음) | `요청 내용을 읽을 수 없습니다. 입력 형식을 확인해 주세요.` |
| 400 | 필수 쿼리 파라미터 누락 | `{파라미터명} 값이 필요합니다.` |
| 400 | 업로드 파일이 제한 크기(10MB) 초과 | `파일은 10MB 이하만 올릴 수 있습니다.` |
| 401 | 로그인하지 않고 `/api/**` 호출 (`UnauthorizedException`) | `로그인이 필요합니다.` |
| 403 | 로그인은 했지만 권한 없음 (`ForbiddenException`) | `권한이 없습니다.` (일부 컨트롤러는 다른 문구 — 각 표 참고) |
| 404 | 없는 주소 (`NoResourceFoundException`) | `요청한 주소를 찾을 수 없습니다.` |
| 405 | 주소는 맞지만 받지 않는 요청 방식 | `지원하지 않는 요청 방식입니다.` |
| 409 | `@Version` 충돌 — 두 사람이 거의 동시에 같은 데이터를 바꿈 (`ObjectOptimisticLockingFailureException`) | `다른 담당자가 먼저 이 정보를 바꿨습니다. 새로고침 후 다시 시도해 주세요.` |
| 415 | 요청 본문의 Content-Type 을 받지 않음 (JSON API 에 `application/json` 누락 등) | `요청 형식이 올바르지 않습니다. Content-Type: application/json 을 확인해 주세요.` |
| 500 | 위에 해당하지 않는 나머지 예외 | `서버 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.` |

### 1.4 로그인 규칙 (`WebConfig`, `LoginCheckInterceptor`)

- 로그인은 세션 방식입니다. `POST /api/auth/login` 성공 시 `JSESSIONID` 쿠키가 발급됩니다. 세션 만료 시간은 30분(`application.yml` `timeout: 30m`).
- `/api/**` 는 로그인 필수입니다. 세션에 로그인 사용자가 없으면 401 `로그인이 필요합니다.`
- 로그인 없이 부를 수 있는 주소(인터셉터 제외):

| 제외 주소 | 비고 |
|---|---|
| `/api/auth/login` | |
| `/api/signup/**` | `/api/signup` 자체 포함 |
| `/api/password-reset/**` | |
| `/api/public/**` | 게스트용 — [3절](#3-게스트용-api-apipublic) |

- **STAFF 역할**은 주소가 `/api/auth/` 또는 `/api/statistics` 로 시작하는 API 만 부를 수 있습니다. 그 밖의 `/api/**` 는 인터셉터가 403 `권한이 없습니다.` 로 막습니다. (위 제외 주소는 인터셉터를 거치지 않으므로 해당 없음)
- 역할 값(`UserRole`): `HOST`, `FRONT`, `CLEANING`, `STAFF`
- 아래 표의 **허용 역할**이 "로그인한 사용자(STAFF 제외)" 인 API 는 컨트롤러에 역할 확인 코드가 없는 것입니다. HOST·FRONT·CLEANING 모두 부를 수 있습니다.

### 1.5 표 읽는 법

- **요청** 칸의 검증 조건은 DTO 의 어노테이션을 그대로 옮겼습니다. 어노테이션이 없는 필드는 "선택" 으로 적었습니다.
- **응답 data** 칸의 타입 이름은 각 도메인 끝의 "응답 타입" 표에서 필드를 볼 수 있습니다. `Page<X>` 는 `PageResponse<X>` 입니다.
- **주요 오류 문구**는 400 으로 나가는 서비스의 문구입니다. 1.3 의 공통 오류(401·403·검증 실패 등)는 반복해 적지 않았습니다.
- `{id}` 에 숫자가 아닌 값을 넣으면 400 `id 값이 올바르지 않습니다.`

---

## 2. 도메인별 API

## 2.1 account

### 인증 (AuthController) — `/api/auth`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| POST | `/api/auth/login` | 로그인. 성공하면 새 세션 발급 | 로그인 없음 | 본문 `LoginRequest`<br>`loginId` String `@NotBlank`<br>`password` String `@NotBlank` | `LoginUser` | `아이디 또는 비밀번호가 올바르지 않습니다.`<br>`N분 후 다시 시도해 주세요.` (5회 실패 시 30분 잠금) |
| POST | `/api/auth/logout` | 로그아웃. 세션 무효화 + `JSESSIONID` 쿠키 삭제(Max-Age 0) | 로그인한 사용자(STAFF 포함) | 없음 | null | |
| GET | `/api/auth/me` | 현재 로그인 사용자 | 로그인한 사용자(STAFF 포함) | 없음 | `LoginUser` | |

### 회원가입 (SignupController) — `/api/signup`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/signup/check-login-id` | 아이디 중복 확인. 중복이면 400 | 로그인 없음 | 쿼리 `loginId` String (필수) | null | `이미 사용 중인 아이디입니다.` |
| POST | `/api/signup/email-code` | 인증코드 발송·재전송 (코드는 서버 로그에 출력) | 로그인 없음 | 본문 `EmailCodeSendRequest`<br>`email` String `@NotBlank` `@Email` `@Size(max = 100)` | null | `이미 사용 중인 이메일입니다.` |
| POST | `/api/signup/email-code/verify` | 인증코드 확인 | 로그인 없음 | 본문 `EmailCodeVerifyRequest`<br>`email` String `@NotBlank` `@Email` `@Size(max = 100)`<br>`code` String `@NotBlank` | null | `인증코드를 먼저 요청해 주세요.`<br>`이미 인증이 완료된 코드입니다.`<br>`인증코드가 만료되었습니다. 다시 요청해 주세요.`<br>`인증코드가 일치하지 않습니다.`<br>`인증코드를 5번 틀렸습니다. 인증코드를 다시 요청해 주세요.` |
| POST | `/api/signup` | 회원가입 (인증 완료된 이메일만) | 로그인 없음 | 본문 `SignupRequest`<br>`loginId` String `@NotBlank` `@Pattern(regexp = "^[A-Za-z0-9]{4,20}$")`<br>`password` String `@NotBlank` `@Size(min = 8)` `@Pattern(regexp = ".*[^A-Za-z0-9].*")`<br>`name` String `@NotBlank` `@Size(max = 50)`<br>`phoneNumber` String `@NotBlank` `@Size(max = 20)`<br>`email` String `@NotBlank` `@Email` `@Size(max = 100)` | `SignupResponse` | `이미 사용 중인 아이디입니다.`<br>`이미 사용 중인 이메일입니다.`<br>`이메일 인증을 먼저 완료해 주세요.` |

### 비밀번호 재설정 (PasswordResetController) — `/api/password-reset`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| POST | `/api/password-reset/request` | 재설정 링크 요청 (토큰은 서버 로그에 출력). 성공 message: `가입하신 이메일로 재설정 링크를 보냈습니다. 30분 안에 비밀번호를 바꿔 주세요.` | 로그인 없음 | 본문 `PasswordResetRequest`<br>`loginIdOrEmail` String `@NotBlank` | null | `등록되지 않은 아이디 또는 이메일입니다.` |
| POST | `/api/password-reset/confirm` | 새 비밀번호 저장 + 그 사용자의 기존 세션 만료. 성공 message: `비밀번호가 재설정되었습니다. 새 비밀번호로 로그인해 주세요.` | 로그인 없음 | 본문 `PasswordResetConfirmRequest`<br>`token` String `@NotBlank`<br>`newPassword` String `@NotBlank` `@Size(min = 8)` `@Pattern(regexp = ".*[^A-Za-z0-9].*")` | null | `유효하지 않은 재설정 링크입니다. 다시 요청해 주세요.`<br>`이미 사용된 재설정 링크입니다. 다시 요청해 주세요.`<br>`재설정 링크가 만료되었습니다(30분). 다시 요청해 주세요.` |

### 직원 계정 (UserController) — `/api/users`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/users` | 목록 (ACTIVE 만) | HOST | 쿼리 `page` int (기본 0) | `Page<UserResponse>` | |
| GET | `/api/users/{id}` | 상세 | HOST | | `UserResponse` | `직원 계정을 찾을 수 없습니다.` |
| POST | `/api/users` | 직원 계정 등록 | HOST | 본문 `UserCreateRequest`<br>`loginId` String `@NotBlank` `@Pattern(regexp = "^[A-Za-z0-9]{4,20}$")`<br>`password` String `@NotBlank` `@Size(min = 8)` `@Pattern(regexp = ".*[^A-Za-z0-9].*")`<br>`name` String `@NotBlank` `@Size(max = 50)`<br>`phoneNumber` String `@NotBlank` `@Size(max = 20)`<br>`email` String `@NotBlank` `@Email` `@Size(max = 100)`<br>`role` UserRole `@NotNull` | `UserResponse` | `이미 사용 중인 아이디입니다.`<br>`이미 사용 중인 이메일입니다.`<br>`직원 역할은 프런트·청소·스태프 중에서 선택해 주세요.` |
| PUT | `/api/users/{id}` | 수정(이름·역할). 역할이 바뀌면 그 직원 세션을 끊음 | HOST | 본문 `UserUpdateRequest`<br>`name` String `@NotBlank` `@Size(max = 50)`<br>`role` UserRole `@NotNull` | `UserResponse` | `본인 계정은 수정·삭제할 수 없습니다.`<br>`호스트 계정은 수정·삭제할 수 없습니다.`<br>`직원 역할은 프런트·청소·스태프 중에서 선택해 주세요.` |
| DELETE | `/api/users/{id}` | 삭제(소프트 삭제). 그 직원 세션을 끊음 | HOST | | null | `본인 계정은 수정·삭제할 수 없습니다.`<br>`호스트 계정은 수정·삭제할 수 없습니다.` |

### account 응답 타입

| 타입 | 필드 |
|---|---|
| `LoginUser` | `userId` Long, `loginId` String, `name` String, `role` UserRole |
| `SignupResponse` | `id` Long, `loginId` String, `name` String, `phoneNumber` String, `email` String, `role` UserRole, `verified` boolean, `createdAt` LocalDateTime |
| `UserResponse` | `id` Long, `loginId` String, `name` String, `phoneNumber` String, `email` String, `role` UserRole, `verified` boolean, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |

---

## 2.2 content

`GuidebookCategory`: `PARKING`, `WIFI`, `CHECKIN`, `ETC` / `PropertyStatus`: `DRAFT`, `PUBLISHED`

### 가이드북 (GuidebookController) — `/api/guidebooks`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/guidebooks` | 목록 | 로그인한 사용자(STAFF 제외) | 쿼리 `category` GuidebookCategory (선택), `page` int (기본 0) | `Page<GuidebookResponse>` | |
| GET | `/api/guidebooks/{id}` | 상세 | 로그인한 사용자(STAFF 제외) | | `GuidebookResponse` | `가이드북을 찾을 수 없습니다.` |
| POST | `/api/guidebooks` | 등록. 같은 카테고리에 같은 제목이 있어도 등록되고, 성공 message 로 `같은 카테고리에 같은 제목이 이미 있습니다.` 가 나갑니다 | 로그인한 사용자(STAFF 제외) | 본문 `GuidebookCreateRequest`<br>`category` GuidebookCategory `@NotNull`<br>`title` String `@NotBlank` `@Size(max = 50)`<br>`content` String `@NotBlank` `@Size(max = 1000)`<br>`sortOrder` Integer (선택, 비우면 0) | `GuidebookResponse` | |
| PUT | `/api/guidebooks/{id}` | 수정 | 로그인한 사용자(STAFF 제외) | 본문 `GuidebookUpdateRequest` — 필드·검증은 등록과 같음 | `GuidebookResponse` | `가이드북을 찾을 수 없습니다.` |
| DELETE | `/api/guidebooks/{id}` | 삭제 (소프트 삭제) | 로그인한 사용자(STAFF 제외) | | null | `가이드북을 찾을 수 없습니다.` |

### 시설 코드 (FacilityController) — `/api/facilities`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/facilities` | 체크박스 목록 (use_yn = true 만, sort_order 순) | 로그인한 사용자(STAFF 제외) | 쿼리 `page` int (기본 0) | `Page<FacilityResponse>` | |
| GET | `/api/facilities/{id}` | 상세. id 는 시설 코드 문자열 (예: `PARKING`) | 로그인한 사용자(STAFF 제외) | | `FacilityResponse` | `시설을 찾을 수 없습니다.` |

### 숙소 (PropertyController) — `/api/properties`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/properties` | 목록 | 로그인한 사용자(STAFF 제외) | 쿼리 `page` int (기본 0) | `Page<PropertyResponse>` | |
| GET | `/api/properties/{id}` | 상세 | 로그인한 사용자(STAFF 제외) | | `PropertyResponse` | `숙소를 찾을 수 없습니다.` |
| POST | `/api/properties` | 등록 (DRAFT 로 시작) | 로그인한 사용자(STAFF 제외) | 본문 `PropertyCreateRequest`<br>`propertyName` String `@NotBlank` `@Size(max = 50)`<br>`description` String `@NotBlank` `@Size(max = 2000)` | `PropertyResponse` | |
| PUT | `/api/properties/{id}` | 수정 (게시 상태 변경·시설 체크 저장 포함) | 로그인한 사용자(STAFF 제외) | 본문 `PropertyUpdateRequest`<br>`propertyName` String `@NotBlank` `@Size(max = 50)`<br>`description` String `@NotBlank` `@Size(max = 2000)`<br>`status` PropertyStatus `@NotNull`<br>`facilityCodes` List&lt;String&gt; `@NotNull` (해제는 `[]`) | `PropertyResponse` | `숙소를 찾을 수 없습니다.`<br>`게시하려면 사진을 1장 이상 등록해 주세요.`<br>`사용할 수 없는 시설 코드입니다: {코드}` |

### 숙소-시설 (PropertyFacilityController) — `/api/property-facilities`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/property-facilities` | 숙소에 체크된 시설 코드 목록 (예: `["PARKING","WIFI"]`). 저장은 `PUT /api/properties/{id}` 의 `facilityCodes` 로 | 로그인한 사용자(STAFF 제외) | 없음 | List&lt;String&gt; | |

### 숙소 이미지 (PropertyImageController) — `/api/property-images`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/property-images` | 목록 | 로그인한 사용자(STAFF 제외) | 쿼리 `page` int (기본 0) | `Page<PropertyImageResponse>` | |
| GET | `/api/property-images/{id}` | 상세 | 로그인한 사용자(STAFF 제외) | | `PropertyImageResponse` | `숙소 이미지를 찾을 수 없습니다.` |
| POST | `/api/property-images` | 등록 (경로 정보만, 최대 10장) | 로그인한 사용자(STAFF 제외) | 본문 `PropertyImageCreateRequest`<br>`filePath` String `@NotBlank` `@Size(max = 255)`<br>`fileSize` Integer `@NotNull` `@Max(value = 10_485_760)`<br>`fileExt` String `@NotBlank` `@Pattern(regexp = "jpg\|png")`<br>`isMain` Boolean (선택, 비우면 false)<br>`sortOrder` Integer (선택, 비우면 0) | `PropertyImageResponse` | `사진은 최대 10장까지 등록할 수 있습니다.` |
| POST | `/api/property-images/upload` | 사진 파일 업로드. `multipart/form-data` 만 받음 (다른 형식은 415) | 로그인한 사용자(STAFF 제외) | 폼 칸 `file` (파일) | `PropertyImageResponse` | `업로드할 사진을 선택해 주세요.`<br>`파일은 10MB 이하만 올릴 수 있습니다.`<br>`jpg, png 파일만 업로드할 수 있습니다.`<br>`사진은 최대 10장까지 등록할 수 있습니다.` |
| PUT | `/api/property-images/{id}` | 수정 | 로그인한 사용자(STAFF 제외) | 본문 `PropertyImageUpdateRequest` — 필드·검증은 등록과 같음 | `PropertyImageResponse` | `숙소 이미지를 찾을 수 없습니다.` |
| DELETE | `/api/property-images/{id}` | 삭제 (행 + 파일). 파일 삭제가 실패해도 성공으로 응답 | 로그인한 사용자(STAFF 제외) | | null | `숙소 이미지를 찾을 수 없습니다.`<br>`게시 중에는 마지막 사진을 삭제할 수 없습니다. 게시 상태를 바꾸거나 다른 사진을 먼저 등록해 주세요.` |

업로드한 사진은 `/uploads/**` 주소로 열립니다(로그인 없음).

### content 응답 타입

| 타입 | 필드 |
|---|---|
| `GuidebookResponse` | `id` Long, `category` GuidebookCategory, `title` String, `content` String, `sortOrder` int, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `FacilityResponse` | `id` String, `facilityName` String, `sortOrder` int, `useYn` boolean, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `PropertyResponse` | `id` Long, `propertyName` String, `description` String, `status` PropertyStatus, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `PropertyImageResponse` | `id` Long, `filePath` String, `fileSize` int, `fileExt` String, `isMain` boolean, `sortOrder` int, `createdAt` LocalDateTime |

---

## 2.3 room

`RoomStatus`: `VACANT`, `CLEANING_NEEDED`, `CLEANING`, `OCCUPIED` / `HousekeepingTaskType`: `CLEANING`, `INSPECTION` / `HousekeepingTaskStatus`: `SCHEDULED`, `IN_PROGRESS`, `COMPLETED`

### 객실 (RoomController) — `/api/rooms`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/rooms` | 목록 | HOST, FRONT, CLEANING | 쿼리 `page` int (기본 0) | `Page<RoomResponse>` | |
| GET | `/api/rooms/{id}` | 상세 | HOST, FRONT, CLEANING | | `RoomResponse` | `객실을 찾을 수 없습니다.` |
| POST | `/api/rooms` | 등록 | HOST, FRONT, CLEANING | 본문 `RoomCreateRequest`<br>`roomNumber` String `@NotBlank` `@Size(max = 20)`<br>`roomType` String `@NotBlank` `@Size(max = 20)`<br>`basePrice` BigDecimal `@NotNull` `@DecimalMin(value = "0.00")` `@Digits(integer = 8, fraction = 2)`<br>`maxOccupancy` Integer `@Min(value = 1)` (선택, 비우면 1) | `RoomResponse` | `이미 등록된 객실 번호입니다.` |
| PUT | `/api/rooms/{id}` | 수정 | HOST, FRONT, CLEANING | 본문 `RoomUpdateRequest` — 필드·검증은 등록과 같음 | `RoomResponse` | `객실을 찾을 수 없습니다.`<br>`이미 등록된 객실 번호입니다.` |
| PUT | `/api/rooms/{id}/status` | 상태 변경. 이력이 room_status_logs 에 남음 | HOST, FRONT, CLEANING | 본문 `RoomStatusChangeRequest`<br>`previousStatus` RoomStatus `@NotNull`<br>`newStatus` RoomStatus `@NotNull`<br>`changeReason` String `@NotBlank` `@Size(max = 30)` | `RoomResponse` | `다른 담당자가 먼저 객실 상태를 바꿨습니다. 새로고침 후 다시 시도해 주세요.` (400)<br>`이미 같은 상태입니다.`<br>`@Version` 충돌 시 409 |

### 청소/점검 작업 (HousekeepingTaskController) — `/api/housekeeping-tasks`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/housekeeping-tasks` | 목록 | HOST, CLEANING, FRONT | 쿼리 `page` int (기본 0) | `Page<HousekeepingTaskResponse>` | |
| GET | `/api/housekeeping-tasks/staff` | 청소 담당 목록 (담당 스태프 선택용, 이름순) | HOST, CLEANING, FRONT | 없음 | List&lt;`HousekeepingStaffResponse`&gt; | |
| GET | `/api/housekeeping-tasks/{id}` | 상세 | HOST, CLEANING, FRONT | | `HousekeepingTaskResponse` | `청소/점검 작업을 찾을 수 없습니다.` |
| POST | `/api/housekeeping-tasks` | 등록 | HOST, CLEANING, FRONT | 본문 `HousekeepingTaskCreateRequest`<br>`roomId` Long `@NotNull`<br>`taskType` HousekeepingTaskType (선택, 비우면 CLEANING)<br>`checkoutTime` LocalDateTime `@NotNull`<br>`assignedStaffId` Long (선택)<br>`isReassigned` Boolean (선택, 비우면 false)<br>`scheduledAt` LocalDateTime `@NotNull` | `HousekeepingTaskResponse` | `객실을 찾을 수 없습니다.`<br>`담당 스태프를 찾을 수 없습니다.`<br>`청소 담당 계정에만 작업을 배정할 수 있습니다.` |
| PUT | `/api/housekeeping-tasks/{id}` | 수정 (배정됨 작업만) | HOST, CLEANING, FRONT | 본문 `HousekeepingTaskUpdateRequest` — 필드·검증은 등록과 같음 | `HousekeepingTaskResponse` | 등록과 같음 + `청소/점검 작업을 찾을 수 없습니다.`<br>`배정됨 상태의 작업만 수정할 수 있습니다.` |
| PUT | `/api/housekeeping-tasks/{id}/status` | 작업 상태 변경. 객실 상태도 함께 바뀜(진행 중 → 객실 CLEANING, 완료 → 객실 VACANT) | HOST, CLEANING, FRONT | 본문 `HousekeepingTaskStatusChangeRequest`<br>`newStatus` HousekeepingTaskStatus `@NotNull` | `HousekeepingTaskResponse` | `작업 상태는 배정됨 → 진행 중 → 완료 순서로만 바꿀 수 있습니다.`<br>`객실이 청소 필요 상태가 아니라 청소를 시작할 수 없습니다.`<br>`객실이 청소 중 상태가 아니라 청소를 완료할 수 없습니다.` |

### 객실 상태 변경 이력 (RoomStatusLogController) — `/api/room-status-logs`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/room-status-logs` | 목록 | HOST, FRONT, CLEANING | 쿼리 `page` int (기본 0) | `Page<RoomStatusLogResponse>` | |
| GET | `/api/room-status-logs/{id}` | 상세 | HOST, FRONT, CLEANING | | `RoomStatusLogResponse` | `객실 상태 변경 이력을 찾을 수 없습니다.` |

### room 응답 타입

| 타입 | 필드 |
|---|---|
| `RoomResponse` | `id` Long, `roomNumber` String, `roomType` String, `basePrice` BigDecimal, `status` RoomStatus, `statusUpdatedBy` Long, `statusUpdatedAt` LocalDateTime, `maxOccupancy` int, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `HousekeepingTaskResponse` | `id` Long, `roomId` Long, `taskType` HousekeepingTaskType, `checkoutTime` LocalDateTime, `assignedStaffId` Long, `status` HousekeepingTaskStatus, `isReassigned` boolean, `scheduledAt` LocalDateTime, `completedAt` LocalDateTime, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `HousekeepingStaffResponse` | `id` Long, `name` String |
| `RoomStatusLogResponse` | `id` Long, `roomId` Long, `previousStatus` RoomStatus, `newStatus` RoomStatus, `changeReason` String, `changedBy` Long, `isConflict` boolean, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |

---

## 2.4 reservation

`ReservationStatus`: `CONFIRMED`, `CANCELLED`, `NOSHOW`, `CHECKED_IN`, `CHECKED_OUT` / `SpecialRequestStatus`: `RECEIVED`, `IN_PROGRESS`, `COMPLETED`, `REJECTED`

### 예약 (ReservationController) — `/api/reservations`

역할 확인이 있는 세 API(cancel·no-show·no-show-candidates)의 403 문구는 `예약 관리 권한이 없습니다.` 입니다.

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/reservations` | 목록·통합 검색 (최신 예약부터) | 로그인한 사용자(STAFF 제외) | 쿼리 `searchType` String (기본 `guestName`. `guestName`·`guestPhone`·`reservationCode`·`channelName` 중 하나), `keyword` String (기본 빈 값, 100자 이내), `page` int (기본 0) | `Page<ReservationResponse>` | `페이지 번호는 0 이상이어야 합니다.`<br>`검색 항목이 올바르지 않습니다.`<br>`검색어는 100자 이내로 입력해 주세요.` |
| GET | `/api/reservations/{id}` | 상세 | 로그인한 사용자(STAFF 제외) | | `ReservationResponse` | `예약을 찾을 수 없습니다.` |
| POST | `/api/reservations` | 등록 | 로그인한 사용자(STAFF 제외) | 본문 `ReservationCreateRequest`<br>`guestName` String `@NotBlank` `@Size(max = 50)`<br>`guestPhone` String `@NotBlank` `@Size(max = 20)`<br>`roomId` Long `@NotNull` `@Positive`<br>`channelId` Long `@Positive` (선택)<br>`checkInDate` LocalDate `@NotNull`<br>`checkOutDate` LocalDate `@NotNull`<br>`guestCount` Integer `@NotNull` `@Min(value = 1)` | `ReservationResponse` | `체크아웃 날짜는 체크인 날짜보다 뒤여야 합니다.`<br>`checkInDate: 체크인 날짜는 오늘 또는 이후여야 합니다.`<br>`객실을 찾을 수 없습니다.`<br>`선택한 날짜에 이미 예약된 객실입니다.`<br>`guestCount: 투숙 인원은 1명 이상, 객실 최대 인원 N명 이하여야 합니다.`<br>`channelId: 예약 채널을 찾을 수 없습니다.` |
| PUT | `/api/reservations/{id}` | 날짜·객실 변경 | 로그인한 사용자(STAFF 제외) | 본문 `ReservationUpdateRequest`<br>`roomId` Long `@NotNull` `@Positive`<br>`checkInDate` LocalDate `@NotNull`<br>`checkOutDate` LocalDate `@NotNull` | `ReservationResponse` | `예약을 찾을 수 없습니다.`<br>`예약 확정 상태에서만 날짜와 객실을 변경할 수 있습니다.`<br>`체크인 당일 또는 지난 예약은 변경할 수 없습니다.`<br>`checkOutDate: 체크아웃 날짜는 체크인 날짜보다 뒤여야 합니다.`<br>`checkInDate: 변경할 체크인 날짜는 오늘 또는 이후여야 합니다.`<br>`roomId: 객실을 찾을 수 없습니다.`<br>`roomId: 예약 인원이 선택한 객실의 최대 인원 N명을 초과합니다.`<br>`선택한 날짜에 이미 예약된 객실입니다.` |
| POST | `/api/reservations/{id}/cancel` | 예약 취소 및 결제 완료 건 환불 | HOST, FRONT | 본문 `ReservationCancelRequest`<br>`cancelReason` String `@Size(max = 255)` (선택) | `ReservationResponse` | `예약을 찾을 수 없습니다.`<br>`예약 확정 상태에서만 취소할 수 있습니다.`<br>`체크인 당일 또는 지난 예약은 취소할 수 없습니다.` |
| POST | `/api/reservations/{id}/no-show` | 선택한 예약의 수동 노쇼 처리 | HOST, FRONT | 없음 | `ReservationResponse` | `예약을 찾을 수 없습니다.`<br>`예약 확정 상태에서만 노쇼 처리할 수 있습니다.`<br>`체크인 예정일이 오늘이거나 지난 예약만 노쇼 처리할 수 있습니다.` |
| GET | `/api/reservations/no-show-candidates` | 수동으로 처리할 노쇼 대상 목록 | HOST, FRONT | 쿼리 `page` int (기본 0) | `Page<ReservationResponse>` | `페이지 번호는 0 이상이어야 합니다.` |

### 체크인/체크아웃 (CheckInOutController)

403 문구는 `예약 관리 권한이 없습니다.` 입니다. 이 컨트롤러에는 화면 주소(`/admin/check-in-out`)도 하나 있습니다([4절](#4-화면-주소)).

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/reservations/check-in-out` | 체크인·체크아웃 대상 목록 | HOST, FRONT | 쿼리 `page` int (기본 0) | `Page<DeskRow>` | `페이지 번호가 올바르지 않습니다.` |
| POST | `/api/reservations/{id}/check-in` | 체크인 (키 번호 기록) | HOST, FRONT | 본문 `CheckInRequest`<br>`keyCode` String `@NotBlank` `@Size(max = 50)` | null | `예약을 찾을 수 없습니다.`<br>`예약 확정 상태에서만 체크인할 수 있습니다.`<br>`예약된 숙박 기간 안에서만 체크인할 수 있습니다.`<br>`키 번호를 1~50자로 입력해 주세요.`<br>`빈 객실만 체크인할 수 있습니다.` |
| POST | `/api/reservations/{id}/check-out` | 체크아웃 | HOST, FRONT | 없음 | null | `예약을 찾을 수 없습니다.`<br>`투숙 중인 예약만 체크아웃할 수 있습니다.`<br>`입실 기록이 없습니다.`<br>`정산되지 않은 추가 요금이 있어 체크아웃할 수 없습니다. 추가 요금을 먼저 정산해 주세요.` |

### 특별 요청사항 (SpecialRequestController) — `/api/special-requests`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/special-requests` | 목록 | 로그인한 사용자(STAFF 제외) | 쿼리 `reservationId` Long (선택), `page` int (기본 0) | `Page<SpecialRequestResponse>` | `페이지 번호는 0 이상이어야 합니다.` |
| GET | `/api/special-requests/{id}` | 상세 | 로그인한 사용자(STAFF 제외) | | `SpecialRequestResponse` | `요청사항 번호가 올바르지 않습니다.`<br>`특별 요청사항을 찾을 수 없습니다.` |
| POST | `/api/special-requests` | 등록 | 로그인한 사용자(STAFF 제외) | 본문 `SpecialRequestCreateRequest`<br>`reservationId` Long `@NotNull` `@Positive`<br>`requestContent` String `@NotBlank` | `SpecialRequestResponse` | `requestContent: 요청 내용을 입력해 주세요.`<br>`reservationId: 예약을 찾을 수 없습니다.` |
| PUT | `/api/special-requests/{id}` | 처리 정보 변경 (상태·거절 사유·담당자) | 로그인한 사용자(STAFF 제외) | 본문 `SpecialRequestUpdateRequest`<br>`status` SpecialRequestStatus `@NotNull`<br>`rejectReason` String `@Size(max = 255)` (선택)<br>`assignedStaffId` Long `@Positive` (선택) | `SpecialRequestResponse` | `특별 요청사항을 찾을 수 없습니다.`<br>`rejectReason: 거절 사유를 입력해 주세요.`<br>`assignedStaffId: 사용 중인 담당자 계정을 찾을 수 없습니다.` |

### reservation 응답 타입

| 타입 | 필드 |
|---|---|
| `ReservationResponse` | `id` Long, `reservationCode` String, `guestName` String, `guestPhone` String, `roomId` Long, `roomNumber` String, `channelId` Long, `channelName` String, `checkInDate` LocalDate, `checkOutDate` LocalDate, `guestCount` int, `status` ReservationStatus, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `DeskRow` (`CheckInOutService.DeskRow`) | `id` Long, `bookingCode` String, `guestName` String, `roomNumber` String, `arrival` LocalDate, `departure` LocalDate, `inHouse` boolean, `vacant` boolean, `unpaid` boolean |
| `SpecialRequestResponse` | `id` Long, `reservationId` Long, `requestContent` String, `status` SpecialRequestStatus, `rejectReason` String, `assignedStaffId` Long, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |

---

## 2.5 payment

`PaymentStatus`: `COMPLETED`, `FAILED`, `REFUND_REQUESTED`, `REFUNDED`, `PARTIALLY_REFUNDED` / `PaymentRefundRule`: `FULL`, `PARTIAL`, `NONE` / `AdditionalChargeType`: `MINIBAR`, `EARLY_CHECKIN`, `LATE_CHECKOUT`, `SERVICE` / `TaxInvoiceIssueType`: `TAX_INVOICE`, `CASH_RECEIPT` / `TaxInvoiceIssueStatus`: `REQUESTED`, `ISSUED`, `FAILED`

### 결제/환불 (PaymentController) — `/api/payments`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/payments` | 목록 | HOST, FRONT | 쿼리 `page` int (기본 0) | `Page<PaymentResponse>` | |
| GET | `/api/payments/refund-preview` | 예약 취소 환불 미리보기 | HOST, FRONT | 쿼리 `reservationId` Long (필수) | `CancelRefundResponse` | `예약을 찾을 수 없습니다.` |
| GET | `/api/payments/{id}` | 상세 | HOST, FRONT | | `PaymentResponse` | `결제 내역을 찾을 수 없습니다.` |
| GET | `/api/payments/{id}/total` | 결제 합계 (결제 금액 + 합산된 추가 요금) | HOST, FRONT | | `PaymentTotalResponse` | `결제 내역을 찾을 수 없습니다.` |
| POST | `/api/payments` | 등록 | HOST, FRONT | 본문 `PaymentCreateRequest`<br>`reservationId` Long `@NotNull`<br>`channelId` Long `@NotNull`<br>`paymentMethod` String `@NotBlank` `@Pattern(regexp = "사전 결제\|현장 결제")`<br>`paymentAmount` BigDecimal `@NotNull` `@DecimalMin(value = "0.00")` `@Digits(integer = 8, fraction = 2)`<br>`errorNote` String `@Size(max = 255)` (선택) | `PaymentResponse` | `예약을 찾을 수 없습니다.`<br>`예약 채널을 찾을 수 없습니다.` |
| PUT | `/api/payments/{id}` | 수정 (결제 완료 결제만) | HOST, FRONT | 본문 `PaymentUpdateRequest` — 필드·검증은 등록과 같음 | `PaymentResponse` | 등록과 같음 + `결제 내역을 찾을 수 없습니다.`<br>`결제 완료 상태의 결제만 수정할 수 있습니다.` |
| PUT | `/api/payments/{id}/refund-request` | 환불 요청 (요청일 = 오늘) | HOST, FRONT | 본문 없음 | `PaymentResponse` | `결제 상태를 {현재}에서 {다음}(으)로 바꿀 수 없습니다.` |
| PUT | `/api/payments/{id}/refund` | 환불 처리 (규정 자동 적용) | HOST, FRONT | 본문 없음 | `PaymentResponse` | `환불 요청 상태의 결제만 환불할 수 있습니다.`<br>`결제의 예약을 찾을 수 없습니다.` |
| PUT | `/api/payments/{id}/refund-rejection` | 환불 거절 | HOST, FRONT | 본문 `PaymentRefundRejectRequest`<br>`reason` String `@NotBlank` `@Size(max = 255)` | `PaymentResponse` | `결제 상태를 {현재}에서 {다음}(으)로 바꿀 수 없습니다.` |
| PUT | `/api/payments/{id}/duplicate-refund` | 중복 결제 환불 (규정과 상관없이 전액) | HOST | 본문 `PaymentDuplicateRefundRequest`<br>`errorNote` String `@NotBlank` `@Size(max = 255)` | `PaymentResponse` | `결제 상태를 {현재}에서 {다음}(으)로 바꿀 수 없습니다.` |

### 추가 요금 (AdditionalChargeController) — `/api/additional-charges`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/additional-charges` | 목록 | HOST, FRONT | 쿼리 `page` int (기본 0) | `Page<AdditionalChargeResponse>` | |
| GET | `/api/additional-charges/{id}` | 상세 | HOST, FRONT | | `AdditionalChargeResponse` | `추가 요금을 찾을 수 없습니다.` |
| POST | `/api/additional-charges` | 등록 | HOST, FRONT | 본문 `AdditionalChargeCreateRequest`<br>`reservationId` Long `@NotNull`<br>`chargeType` AdditionalChargeType `@NotNull`<br>`description` String `@Size(max = 255)` (선택)<br>`amount` BigDecimal `@NotNull` `@DecimalMin(value = "0.00")` `@Digits(integer = 8, fraction = 2)`<br>`isMerged` Boolean (선택, 비우면 false)<br>`paymentId` Long (선택, 기존 결제에 합산할 때만)<br>`isSettled` Boolean (선택, 비우면 false) | `AdditionalChargeResponse` | `예약을 찾을 수 없습니다.`<br>`취소되거나 노쇼 처리된 예약에는 추가 요금을 등록할 수 없습니다.`<br>`합산하지 않는 추가 요금에는 결제를 지정할 수 없습니다.`<br>`합산할 결제를 선택해 주세요.`<br>`합산할 결제 내역을 찾을 수 없습니다.`<br>`같은 예약의 결제에만 합산할 수 있습니다.`<br>`결제 완료 상태의 결제에만 합산할 수 있습니다.` |
| PUT | `/api/additional-charges/{id}` | 수정. 정산된 건은 정산 취소(`isSettled`만 false, 나머지 값은 그대로)만 받음 | HOST, FRONT | 본문 `AdditionalChargeUpdateRequest` — 필드·검증은 등록과 같음 | `AdditionalChargeResponse` | 등록과 같음 + `추가 요금을 찾을 수 없습니다.`<br>`정산된 추가 요금은 수정할 수 없습니다. 정산을 취소한 뒤 수정해 주세요.` |

### 채널 수수료 (ChannelCommissionController) — `/api/channel-commissions`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| PUT | `/api/channel-commissions/{id}` | 채널 id 의 수수료율·기본 수수료율 수정. 목록은 `GET /api/channels` | HOST | 본문 `ChannelCommissionUpdateRequest`<br>`commissionRate` BigDecimal `@NotNull` `@DecimalMin(value = "0.00")` `@DecimalMax(value = "100.00")` `@Digits(integer = 3, fraction = 2)`<br>`defaultCommissionRate` BigDecimal `@NotNull` `@DecimalMin(value = "0.00")` `@DecimalMax(value = "100.00")` `@Digits(integer = 3, fraction = 2)` | `ChannelResponse` ([2.6](#26-channel)) | `예약 채널을 찾을 수 없습니다.` |

### 세금 계산서/현금 영수증 (TaxInvoiceController) — `/api/tax-invoices`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/tax-invoices` | 목록 | HOST, FRONT | 쿼리 `page` int (기본 0) | `Page<TaxInvoiceResponse>` | |
| GET | `/api/tax-invoices/{id}` | 상세 | HOST, FRONT | | `TaxInvoiceResponse` | `세금 계산서/현금 영수증을 찾을 수 없습니다.` |
| POST | `/api/tax-invoices` | 등록 (발행 요청) | HOST, FRONT | 본문 `TaxInvoiceCreateRequest`<br>`paymentId` Long `@NotNull`<br>`issueType` TaxInvoiceIssueType `@NotNull`<br>`businessNumber` String `@Size(max = 20)` (세금 계산서는 필수 — 서비스에서 확인)<br>`businessName` String `@Size(max = 100)` (선택)<br>`customerIdNumber` String `@Size(max = 20)` (선택)<br>`errorNote` String `@Size(max = 255)` (선택) | `TaxInvoiceResponse` | `발행할 결제 내역을 찾을 수 없습니다.`<br>`결제 완료 상태에서만 발행할 수 있습니다.`<br>`세금 계산서는 사업자 등록 번호를 입력해야 합니다.` |
| PUT | `/api/tax-invoices/{id}` | 수정 | HOST, FRONT | 본문 `TaxInvoiceUpdateRequest` — 필드·검증은 등록과 같음 | `TaxInvoiceResponse` | `발행 완료된 문서는 수정할 수 없습니다.`<br>`결제 내역을 찾을 수 없습니다.`<br>`세금 계산서는 사업자 등록 번호를 입력해야 합니다.` |
| PUT | `/api/tax-invoices/{id}/status` | 발행 상태 변경 | HOST, FRONT | 본문 `TaxInvoiceStatusChangeRequest`<br>`newStatus` TaxInvoiceIssueStatus `@NotNull`<br>`errorNote` String `@Size(max = 255)` (선택) | `TaxInvoiceResponse` | `발행 실패 사유를 입력해 주세요.`<br>`발행 상태를 바꿀 수 없습니다. 요청 → 발행 완료 또는 실패, 실패 → 재요청만 가능합니다.` |

### payment 응답 타입

| 타입 | 필드 |
|---|---|
| `PaymentResponse` | `id` Long, `reservationId` Long, `channelId` Long, `paymentMethod` String, `paymentAmount` BigDecimal, `commissionAmount` BigDecimal, `netRevenue` BigDecimal, `paymentStatus` PaymentStatus, `refundRequestDate` LocalDate, `refundAmount` BigDecimal, `refundRuleApplied` PaymentRefundRule, `errorNote` String, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `PaymentTotalResponse` | `paymentId` Long, `paymentAmount` BigDecimal, `mergedChargeAmount` BigDecimal, `totalAmount` BigDecimal |
| `CancelRefundResponse` | `reservationId` Long, `checkInDate` LocalDate, `refundRule` PaymentRefundRule, `paymentTotal` BigDecimal, `refundTotal` BigDecimal, `payments` List&lt;Item&gt; — Item: `paymentId` Long, `paymentAmount` BigDecimal, `refundAmount` BigDecimal |
| `AdditionalChargeResponse` | `id` Long, `reservationId` Long, `reservationCode` String, `guestName` String, `chargeType` AdditionalChargeType, `description` String, `amount` BigDecimal, `isMerged` boolean, `paymentId` Long, `isSettled` boolean, `chargedAt` LocalDateTime, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `TaxInvoiceResponse` | `id` Long, `paymentId` Long, `issueType` TaxInvoiceIssueType, `businessNumber` String, `businessName` String, `customerIdNumber` String, `issueStatus` TaxInvoiceIssueStatus, `errorNote` String, `issuedAt` LocalDateTime, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |

---

## 2.6 channel

`ChannelSyncStatus`: `SUCCESS`, `FAIL`, `CONFLICT`

### 채널 (ChannelController) — `/api/channels`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/channels` | 채널 목록 (페이지 없음) | 로그인한 사용자(STAFF 제외) | 없음 | List&lt;`ChannelResponse`&gt; | |

### 채널 동기화 (ChannelSyncController) — `/api/channel-sync`

403 문구는 `호스트만 채널 연동 기능을 사용할 수 있습니다.` 입니다.

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/channel-sync/mock-a/preview` | 모의 채널 A 의 예약 목록 미리보기 | HOST | 없음 | List&lt;`MockChannelFeed.Booking`&gt; | `모의 채널 A의 예약 목록 형식이 올바르지 않습니다.`<br>`모의 채널 A의 예약 목록을 불러오지 못했습니다.` |
| POST | `/api/channel-sync/mock-a/import/{externalId}` | 모의 채널 A 의 확정 예약 한 건 가져오기. 실패하면 동기화 로그에 실패를 남기고 오류 응답 | HOST | 주소의 `externalId` String | `Result` (`MockReservationImportService.Result`) | `외부 예약번호를 확인해 주세요.`<br>`채널 A 응답에서 해당 외부 예약이 정확히 한 건이어야 합니다.`<br>`외부 예약 버전은 1 이상이어야 합니다.`<br>`외부 예약이 변경됐습니다. 이 최초 등록 기능에서는 변경·취소를 반영하지 않습니다.`<br>`확정 시각이 있는 확정 예약만 새로 등록할 수 있습니다.`<br>`외부 예약에 객실 번호가 없습니다.`<br>`StayHub에 해당 객실 번호가 없습니다.`<br>`같은 객실·날짜에 먼저 확정된 채널 예약이 있습니다.`<br>`모의 채널 A(3번)가 없거나 등록 상태가 아닙니다.` |
| GET | `/api/channel-sync/logs` | 동기화 로그 목록 | HOST | 쿼리 `page` int (기본 0) | `Page<ChannelSyncLogResponse>` | `페이지 번호는 0 이상이어야 합니다.` |

### channel 응답 타입

| 타입 | 필드 |
|---|---|
| `ChannelResponse` | `id` Long, `channelName` String, `commissionRate` BigDecimal, `isRegistered` boolean, `defaultCommissionRate` BigDecimal, `createdAt` LocalDateTime, `updatedAt` LocalDateTime |
| `MockChannelFeed.Booking` | `channelCode` String, `externalReservationId` String, `revision` Integer, `status` String, `roomNumber` String, `guestName` String, `guestPhone` String, `checkInDate` LocalDate, `checkOutDate` LocalDate, `guestCount` Integer, `confirmedAt` OffsetDateTime |
| `Result` | `outcome` String, `createdCount` int, `externalReservationId` String, `reservationId` Long, `appliedRevision` int |
| `ChannelSyncLogResponse` | `channelName` String, `syncEvent` String, `syncStatus` ChannelSyncStatus, `errorMessage` String, `priorityRule` String, `syncedAt` LocalDateTime |

---

## 2.7 message

`MessageDirection`: `IN`, `OUT` / `SendStatus`: `SUCCESS`, `FAILED`

### 통합 인박스 (MessageThreadController) — `/api/message-threads`

요청 DTO 에 검증 어노테이션이 없고(`@Valid` 도 없음), 서비스에서 확인해 400 으로 응답합니다.

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/message-threads` | 스레드 목록 | 로그인한 사용자(STAFF 제외) | 쿼리 `channelId` Long (선택), `page` int (기본 0) | `Page<MessageThreadSummaryResponse>` | `페이지 번호는 0 이상이어야 합니다.` |
| GET | `/api/message-threads/{id}/messages` | 스레드 상세 + 메시지 목록 | 로그인한 사용자(STAFF 제외) | | `MessageThreadDetailResponse` | `메시지 스레드를 찾을 수 없습니다.` |
| PUT | `/api/message-threads/{id}/read` | 읽음 처리 | 로그인한 사용자(STAFF 제외) | 없음 | null | `메시지 스레드를 찾을 수 없습니다.` |
| POST | `/api/message-threads/{id}/messages` | 답장 (1차는 서버 콘솔 발송) | 로그인한 사용자(STAFF 제외) | 본문 `MessageReplyRequest`<br>`content` String (어노테이션 없음. 서비스에서 공백·1,000자 초과 확인) | `MessageResponse` | `content: 답장 내용을 입력해 주세요.`<br>`content: 답장은 1,000자 이내로 입력해 주세요.`<br>`메시지 스레드를 찾을 수 없습니다.` |
| POST | `/api/message-threads/inbound` | 게스트 메시지 모의 수신 (시연용. v2 에서 채널 수집 배치로 대체) | 로그인한 사용자(STAFF 제외) | 본문 `InboundMessageRequest`<br>`channelId` Long<br>`guestName` String<br>`content` String<br>(모두 어노테이션 없음. 서비스에서 확인) | `MessageThreadDetailResponse` | `channelId: 채널을 선택해 주세요.`<br>`채널을 찾을 수 없습니다.`<br>`guestName: 게스트 이름을 입력해 주세요.`<br>`guestName: 게스트 이름은 50자 이내로 입력해 주세요.`<br>`content: 메시지 내용을 입력해 주세요.` |

### message 응답 타입

| 타입 | 필드 |
|---|---|
| `MessageThreadSummaryResponse` | `threadId` Long, `channelId` Long, `channelName` String, `guestName` String, `reservationId` Long, `isRead` boolean, `lastMessageAt` LocalDateTime, `lastMessagePreview` String, `needsReply` boolean |
| `MessageThreadDetailResponse` | `threadId` Long, `channelId` Long, `channelName` String, `guestName` String, `reservationId` Long, `reservationCode` String, `isRead` boolean, `lastMessageAt` LocalDateTime, `messages` List&lt;`MessageResponse`&gt; |
| `MessageResponse` | `messageId` Long, `direction` MessageDirection, `content` String, `sendStatus` SendStatus, `sentBy` Long, `createdAt` LocalDateTime |

---

## 2.8 statistics

`StatisticsUnit`: `DAY`, `WEEK`, `MONTH` / `ExportType`: `OCCUPANCY`, `CHANNEL`, `REVENUE`

### 통계·대시보드 (StatisticsController) — `/api/statistics`

날짜는 `2026-11-01` 형식(`@DateTimeFormat(iso = ISO.DATE)`)이고 `from`·`to` 둘 다 포함입니다. 공통 오류: `조회 시작일은 종료일보다 늦을 수 없습니다.`, `조회 기간은 1년 이내로 선택해 주세요.`

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/statistics/occupancy` | 객실 가동률 | HOST, STAFF | 쿼리 `from` LocalDate (필수), `to` LocalDate (필수), `unit` StatisticsUnit (기본 `DAY`) | `OccupancyResponse` | 위 공통 오류 |
| GET | `/api/statistics/channels` | 채널별 예약 건수·매출 | HOST, STAFF | 쿼리 `from` LocalDate (필수), `to` LocalDate (필수), `channelId` Long (선택, 생략 시 전체) | `ChannelStatisticsResponse` | 위 공통 오류<br>`채널을 찾을 수 없습니다.` |
| GET | `/api/statistics/revenue` | 매출 합계·전월 대비 증감률 | HOST, STAFF | 쿼리 `from` LocalDate (필수), `to` LocalDate (필수), `unit` StatisticsUnit (기본 `DAY`) | `RevenueResponse` | 위 공통 오류 |
| GET | `/api/statistics/export` | CSV 다운로드. 성공 시 `ApiResponse` 가 아니라 파일(`text/csv; charset=UTF-8`, `Content-Disposition: attachment`, 파일명 `statistics-{type 소문자}-{from}-{to}.csv`). 실패는 다른 API 와 같은 JSON | HOST, STAFF | 쿼리 `type` ExportType (필수), `from` LocalDate (필수), `to` LocalDate (필수), `unit` StatisticsUnit (기본 `DAY`) | CSV 파일 | 위 공통 오류 |

### statistics 응답 타입

| 타입 | 필드 |
|---|---|
| `OccupancyResponse` | `totalRooms` long, `hasData` boolean, `items` List&lt;Item&gt; — Item: `startDate` LocalDate, `endDate` LocalDate, `soldRoomNights` long, `availableRoomNights` long, `occupancyRate` BigDecimal |
| `ChannelStatisticsResponse` | `items` List&lt;Item&gt; — Item: `channelId` Long, `channelName` String, `bookingCount` long, `salesAmount` BigDecimal |
| `RevenueResponse` | `totalRevenue` BigDecimal, `previousStartDate` LocalDate, `previousEndDate` LocalDate, `previousRevenue` BigDecimal, `growthRate` BigDecimal, `items` List&lt;Item&gt; — Item: `startDate` LocalDate, `endDate` LocalDate, `revenue` BigDecimal |

---

## 3. 게스트용 API (/api/public/**)

- 로그인 확인을 하지 않습니다(`WebConfig` 의 제외 주소). 역할과 상관없이 누구나 부를 수 있습니다.
- 숙소 소개·가이드북·빈 객실 조회·예약 생성은 **숙소가 `PUBLISHED` 일 때만** 응답합니다. 아니면(DRAFT 이거나 없으면) 400 `준비 중인 숙소입니다.` — 예약 관련 두 API 의 이 확인은 `PublicReservationService` 에 있습니다.
- `/api/public` 아래 쓰기 API 는 예약 생성(`POST /api/public/reservations`)과 내 예약 조회의 본인 확인(`POST /api/public/reservations/lookup`, 예약 상태는 바꾸지 않음) 둘입니다.

### 콘텐츠 조회 (PublicContentController)

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/public/property` | 숙소 소개 | 로그인 없음 | 없음 | `PublicPropertyResponse` | `준비 중인 숙소입니다.` |
| GET | `/api/public/guidebooks` | 가이드북 (ACTIVE 만, sort_order 순, **첫 페이지 20건만**) | 로그인 없음 | 쿼리 `category` GuidebookCategory (선택) | List&lt;`PublicGuidebookResponse`&gt; | `준비 중인 숙소입니다.` |

### 예약 (PublicReservationController)

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| GET | `/api/public/rooms/available` | 빈 객실 + 대체 날짜 | 로그인 없음 | 쿼리 `checkIn` LocalDate (필수, `2026-12-01` 형식), `checkOut` LocalDate (필수), `guests` Integer (필수) | `PublicAvailabilityResponse` | `준비 중인 숙소입니다.`<br>`checkIn: 체크인 날짜는 오늘 이후로 선택해 주세요.`<br>`checkOut: 체크아웃 날짜는 체크인 날짜보다 뒤여야 합니다.`<br>`checkOut: 최대 30박까지 예약할 수 있습니다.`<br>`guestCount: 투숙 인원은 1명 이상이어야 합니다.` |
| POST | `/api/public/reservations` | 예약 생성. 가격 = 객실 기본 요금 × 박수 | 로그인 없음 | 본문 `PublicReservationRequest`<br>`roomId` Long `@NotNull` `@Positive`<br>`checkIn` LocalDate `@NotNull`<br>`checkOut` LocalDate `@NotNull`<br>`guestCount` Integer `@NotNull` `@Min(value = 1)`<br>`guestName` String `@NotBlank` `@Size(max = 50)`<br>`guestPhone` String `@NotBlank` `@Size(max = 20)` | `PublicReservationResponse` | `준비 중인 숙소입니다.`<br>빈 객실 조회와 같은 날짜·인원 오류<br>`객실을 찾을 수 없습니다.`<br>`선택한 날짜에 이미 예약된 객실입니다.`<br>`guestCount: 투숙 인원은 1명 이상, 객실 최대 인원 N명 이하여야 합니다.` |

### 내 예약 조회 (GuestReservationLookupController) — `/api/public/reservations/lookup`

두 API 모두 응답에 `Cache-Control: no-store` 를 붙입니다.

| 메서드 | 주소 | 하는 일 | 허용 역할 | 요청 | 응답 data | 주요 오류 문구 |
|---|---|---|---|---|---|---|
| POST | `/api/public/reservations/lookup` | 예약번호 + 연락처로 본인 확인. 성공하면 세션에 30분짜리 조회 권한을 넣음 | 로그인 없음 | 본문 `GuestReservationLookupRequest`<br>`reservationCode` String `@NotBlank` `@Size(max = 50)`<br>`guestPhone` String `@NotBlank` `@Size(max = 20)` | `GuestReservationLookupResponse` | `예약번호와 연락처를 다시 확인해 주세요.` |
| GET | `/api/public/reservations/lookup` | 방금 확인한 예약을 다시 조회. 조회 권한이 없거나 만료됐으면 `data: null` (성공 응답) | 로그인 없음 | 없음 | `GuestReservationLookupResponse` 또는 null | |

### 게스트 API 응답 타입

| 타입 | 필드 |
|---|---|
| `PublicPropertyResponse` | `propertyName` String, `description` String, `facilities` List&lt;String&gt;, `images` List&lt;String&gt; |
| `PublicGuidebookResponse` | `category` GuidebookCategory, `title` String, `content` String, `sortOrder` int |
| `PublicAvailabilityResponse` | `rooms` List&lt;AvailableRoom&gt; — `roomId` Long, `roomNumber` String, `roomType` String, `maxOccupancy` int, `pricePerNight` BigDecimal, `totalPrice` BigDecimal<br>`alternativeDates` List&lt;AlternativeDate&gt; — `checkIn` LocalDate, `checkOut` LocalDate |
| `PublicReservationResponse` | `reservationCode` String, `roomNumber` String, `checkIn` LocalDate, `checkOut` LocalDate, `guestCount` int, `totalPrice` BigDecimal |
| `GuestReservationLookupResponse` | `reservationCode` String, `roomNumber` String, `checkIn` LocalDate, `checkOut` LocalDate, `guestCount` int, `status` ReservationStatus |

---

## 4. 화면 주소

- `/admin/**` 는 `AdminPageInterceptor` 가 맡습니다. 로그인하지 않았으면 `/login?expired` 로 이동, 역할이 볼 수 없는 주소면 403 입니다.
- 접근 역할은 `AdminMenu` 기준입니다. **HOST 는 모든 `/admin/**` 주소를 볼 수 있고**, `/admin`(대시보드)은 모든 역할이 볼 수 있습니다. 메뉴 주소의 아래 주소(`/admin/reservations/5` 등)는 그 메뉴의 역할을 따르고, 어느 메뉴에도 안 걸리는 주소는 HOST 만 볼 수 있습니다.
- 화면 ID 가 "—" 인 칸은 코드(AdminMenu·컨트롤러 주석)에 화면 ID 가 적혀 있지 않은 주소입니다.

| 주소 | 화면 ID | 접근 역할 | 컨트롤러 |
|---|---|---|---|
| `/login` | SCR-ACC-01 | 로그인 없음 | AdminController |
| `/403` | — (권한 없음 안내, 응답 코드 403) | 로그인 없음 | AdminController |
| `/signup` | SCR-ACC-02 | 로그인 없음 | AccountPageController |
| `/password-reset` | SCR-ACC-03 | 로그인 없음 | AccountPageController |
| `/admin` | SCR-STA-01 | 모든 역할 (메뉴 노출은 HOST, STAFF) | AdminController |
| `/admin/**` (아래에 없는 주소) | — ("준비 중" 화면) | AdminMenu 에 걸리면 그 메뉴 역할, 아니면 HOST | AdminController |
| `/admin/reservations` | SCR-RSV-01 | HOST, FRONT | ReservationPageController |
| `/admin/reservations/new` | SCR-RSV-03 | HOST, FRONT | ReservationPageController |
| `/admin/reservations/{id}` | SCR-RSV-02 | HOST, FRONT | ReservationPageController |
| `/admin/reservations/{id}/edit` | — | HOST, FRONT | ReservationPageController |
| `/admin/check-in-out` | SCR-RSV-05 | HOST, FRONT | CheckInOutController |
| `/admin/special-requests` | SCR-RSV-07 | HOST, FRONT | SpecialRequestPageController |
| `/admin/rooms` | SCR-ROM-01 | HOST, FRONT, CLEANING | RoomPageController |
| `/admin/housekeeping-tasks` | SCR-ROM-05 | HOST, CLEANING, FRONT | HousekeepingTaskPageController |
| `/admin/payments` | SCR-PAY-01 | HOST, FRONT | PaymentPageController |
| `/admin/additional-charges` | SCR-PAY-02 | HOST, FRONT | AdditionalChargePageController |
| `/admin/channel-commissions` | SCR-PAY-03 | HOST | ChannelCommissionPageController |
| `/admin/tax-invoices` | SCR-PAY-04 | HOST, FRONT | TaxInvoicePageController |
| `/admin/channel-sync-logs` | SCR-CHN-02 | HOST | ChannelSyncLogPageController |
| `/admin/properties` | SCR-CMS-01 | HOST | PropertyPageController |
| `/admin/guidebooks` | SCR-CMS-02 | HOST, FRONT | GuidebookPageController |
| `/admin/guidebooks/new` | SCR-CMS-03 | HOST, FRONT | GuidebookPageController |
| `/admin/guidebooks/{id}/edit` | SCR-CMS-03 | HOST, FRONT | GuidebookPageController |
| `/admin/messages` | SCR-COM-01 | HOST, FRONT | MessagePageController |
| `/admin/users` | SCR-ACC-04 | HOST | UserPageController |
| `/` | SCR-GST-01 | 로그인 없음 | HomeController |
| `/guidebook` | SCR-GST-02 | 로그인 없음 | HomeController |
| `/reserve` | SCR-GST-03 | 로그인 없음 | HomeController |
| `/my-reservation` | — (내 예약 조회) | 로그인 없음 | GuestReservationLookupPageController |

`AdminMenu` 에는 `/admin/channels`(SCR-CHN-01 채널 연동 설정, HOST)도 있지만 전용 컨트롤러가 없어 "준비 중" 화면이 뜹니다.

---

## 5. 1차에 없는 것 (v2)

코드 주석과 기능 정의서·화면목록 정의서에서 "v2" 로 확인된 것만 적었습니다.

### 코드 주석에서 확인

| 항목 | 근거 |
|---|---|
| 동적 요금(ROM-002) — `price_rules`, `daily_room_rates` 는 테이블·엔티티·리포지토리만 있고 서비스·API 없음. 게스트 예약 가격은 기본 요금 × 박수 | `PriceRule`, `DailyRoomRate`, `PublicReservationService` |
| 청소 작업 자동 배정, 화면 알림 (1차는 수동 배정 + 서버 로그) | `HousekeepingTaskService` |
| 채널 메시지 수집 배치 — 1차는 `POST /api/message-threads/inbound` 모의 수신 | `MessageThreadController`, `SyncStatus` |
| 채널 API 로 실제 답장 발송, 발송 실패(`FAILED`)·재전송 — 1차는 콘솔 발송이라 항상 `SUCCESS` | `MessageSender`, `SendStatus`, `Message` |
| 콘텐츠 게시 승인(CMS-004) — `PropertyStatus.PENDING` 없음 | `PropertyStatus` |
| SEO 설정(CMS-006) — `isMain`(대표 사진) 필드만 미리 있음 | `PropertyImage` |
| 게스트 예약의 반복 예약 횟수 제한 (연락처·IP 기준) | `PublicReservationService` |
| 게스트 예약의 결제 (1차는 체크인 때 현장 결제) | `PublicReservationService` |

### 정의서에서 확인 (기능 정의서 "1차 개발 범위 = v2 이관", 화면목록 정의서 "★v2 이관")

| 기능 ID | 기능 | 화면 |
|---|---|---|
| SYS-001·002·003 | 감사 로그 기록·조회, 로그 보관 정책 | SCR-SYS-01, SCR-SYS-02 |
| ROM-002 | 동적 가격 관리 | SCR-ROM-03, SCR-ROM-04 |
| CMS-003 | 프로모션/공지사항 관리 | SCR-CMS-04 |
| CMS-004 | 콘텐츠 게시 승인 절차 | SCR-CMS-05 |
| CMS-005 | 게스트 리뷰 관리 | SCR-CMS-06 |
| CMS-006 | SEO 기본 설정 | SCR-CMS-07 |
| CMS-007 | 다국어 콘텐츠 지원 | SCR-CMS-08 |
| COM-002 | 메시지 자동화 | SCR-COM-02, SCR-COM-03 |
| COM-003 | AI 문의 자동 응답 | (SCR-COM-01 안의 AI 초안 영역) |
| CHN-001 일부 | 타 채널 캘린더 자동 블록, 동기화 실패 즉시 알림, iCal/API Key 설정 | SCR-CHN-01 |
| — | 게스트 문의하기 | SCR-GST-05 |

1차 포함 기능 안에서 v2 로 미룬 부분(기능 정의서): 가입 계정의 HOST 승인 후 로그인(ACC-001), 노쇼 자동 전환(RSV-003), 매출 통계에 합산 추가 요금 포함(STA-003), 관리자·고객 화면 알림(PAY-001·002·004 — 1차는 서버 로그), 미등록 채널 기본 수수료율 적용 확인 화면(PAY-003).

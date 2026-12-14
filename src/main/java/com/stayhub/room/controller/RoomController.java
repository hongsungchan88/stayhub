package com.stayhub.room.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.room.dto.RoomCreateRequest;
import com.stayhub.room.dto.RoomResponse;
import com.stayhub.room.dto.RoomStatusChangeRequest;
import com.stayhub.room.dto.RoomUpdateRequest;
import com.stayhub.room.service.RoomService;
import jakarta.validation.Valid;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

/**
 * 객실 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/rooms?page=0   목록 (page 는 생략 가능)
 * GET    /api/rooms/{id}     상세
 * POST   /api/rooms          등록
 * PUT    /api/rooms/{id}     수정
 * PUT    /api/rooms/{id}/status   상태 변경 (ROM-001. 이력이 room_status_logs 에 남음)
 * </pre>
 * 유형 ②(업무 상태 있음) 테이블이라 DELETE API 는 없습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 객실 현황 보드(SCR-ROM-01: 호스트·프런트·청소)·청소 스케줄(SCR-ROM-05: 청소·프런트)·예약 등록(SCR-RSV-03: 호스트·프런트)입니다. 화면목록정의서의 접근 권한을 합쳐 호스트·프런트·청소만 허용하고, 아니면 403입니다.
 * 등록·수정은 호스트·프런트만 할 수 있습니다. 청소 담당은 조회와 상태 변경만 합니다(총괄 결정 12/14).
 * 기능 정의서 권한에 있는 관리 스태프는 대시보드만 쓰기로 정해서(11/10 결정, {@code AdminMenu}) 뺍니다.
 */
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT, UserRole.CLEANING);

	/** 객실을 등록·수정할 수 있는 역할. 청소 담당은 조회와 상태 변경만 합니다(총괄 결정 12/14). */
	private static final Set<UserRole> EDIT_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT);

	private final RoomService roomService;

	public RoomController(RoomService roomService) {
		this.roomService = roomService;
	}

	@GetMapping
	public ApiResponse<PageResponse<RoomResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser, ALLOWED_ROLES);
		return ApiResponse.success(roomService.getList(page));
	}

	@GetMapping("/{id}")
	public ApiResponse<RoomResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser, ALLOWED_ROLES);
		return ApiResponse.success(roomService.getDetail(id));
	}

	@PostMapping
	public ApiResponse<RoomResponse> create(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@Valid @RequestBody RoomCreateRequest request
	) {
		requireRole(loginUser, EDIT_ROLES);
		RoomResponse response = roomService.create(request);
		return ApiResponse.success(response);
	}

	@PutMapping("/{id}")
	public ApiResponse<RoomResponse> update(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody RoomUpdateRequest request
	) {
		requireRole(loginUser, EDIT_ROLES);
		return ApiResponse.success(roomService.update(id, request));
	}

	@PutMapping("/{id}/status")
	public ApiResponse<RoomResponse> changeStatus(
			@PathVariable Long id,
			@Valid @RequestBody RoomStatusChangeRequest request,
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser
	) {
		requireRole(loginUser, ALLOWED_ROLES);
		return ApiResponse.success(roomService.changeStatus(id, request, loginUser.userId()));
	}

	/** 넘겨받은 역할 목록에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser, Set<UserRole> allowedRoles) {
		if (!allowedRoles.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

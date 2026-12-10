package com.stayhub.room.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.room.dto.RoomStatusLogResponse;
import com.stayhub.room.service.RoomStatusLogService;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

/**
 * 객실 상태 변경 이력 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/room-status-logs?page=0   목록 (page 는 생략 가능)
 * GET    /api/room-status-logs/{id}     상세
 * </pre>
 * 이력은 상태 변경({@code RoomService.changeStatus})이 서버에서 자동으로 남기므로 조회 API 만 있습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 아직 없어서 객실 API({@link RoomController})와 같게 호스트·프런트·청소만 허용하고, 아니면 403입니다.
 */
@RestController
@RequestMapping("/api/room-status-logs")
public class RoomStatusLogController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT, UserRole.CLEANING);

	private final RoomStatusLogService roomStatusLogService;

	public RoomStatusLogController(RoomStatusLogService roomStatusLogService) {
		this.roomStatusLogService = roomStatusLogService;
	}

	@GetMapping
	public ApiResponse<PageResponse<RoomStatusLogResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser);
		return ApiResponse.success(roomStatusLogService.getList(page));
	}

	@GetMapping("/{id}")
	public ApiResponse<RoomStatusLogResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(roomStatusLogService.getDetail(id));
	}

	/** {@link #ALLOWED_ROLES}에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser) {
		if (!ALLOWED_ROLES.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

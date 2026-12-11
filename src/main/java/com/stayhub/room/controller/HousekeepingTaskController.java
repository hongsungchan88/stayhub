package com.stayhub.room.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.room.dto.HousekeepingStaffResponse;
import com.stayhub.room.dto.HousekeepingTaskCreateRequest;
import com.stayhub.room.dto.HousekeepingTaskResponse;
import com.stayhub.room.dto.HousekeepingTaskStatusChangeRequest;
import com.stayhub.room.dto.HousekeepingTaskUpdateRequest;
import com.stayhub.room.service.HousekeepingTaskService;
import jakarta.validation.Valid;
import java.util.EnumSet;
import java.util.List;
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
 * 청소/점검 작업 스케줄 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/housekeeping-tasks?page=0   목록 (page 는 생략 가능)
 * GET    /api/housekeeping-tasks/staff    청소 담당 목록 (담당 스태프 선택용, 이름순)
 * GET    /api/housekeeping-tasks/{id}     상세
 * POST   /api/housekeeping-tasks          등록
 * PUT    /api/housekeeping-tasks/{id}     수정
 * PUT    /api/housekeeping-tasks/{id}/status  작업 상태 변경
 * </pre>
 * 유형 ②(업무 상태 있음) 테이블이라 DELETE API 는 없습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 청소 스케줄(SCR-ROM-05: 청소·프런트)입니다. 여기에 기능 정의서 ROM-003의 권한과
 * 정책정의서의 "호스트는 전체 메뉴 접근"에 따라 호스트를 더해 호스트·청소·프런트만 허용하고, 아니면 403입니다.
 * 기능 정의서 권한에 있는 관리 스태프는 대시보드만 쓰기로 정해서(11/10 결정, {@code AdminMenu}) 뺍니다.
 */
@RestController
@RequestMapping("/api/housekeeping-tasks")
public class HousekeepingTaskController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.CLEANING, UserRole.FRONT);

	private final HousekeepingTaskService housekeepingTaskService;

	public HousekeepingTaskController(HousekeepingTaskService housekeepingTaskService) {
		this.housekeepingTaskService = housekeepingTaskService;
	}

	@GetMapping
	public ApiResponse<PageResponse<HousekeepingTaskResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser);
		return ApiResponse.success(housekeepingTaskService.getList(page));
	}

	/** 고정 경로라 {@code /{id}}보다 먼저 매칭됩니다. */
	@GetMapping("/staff")
	public ApiResponse<List<HousekeepingStaffResponse>> getAssignableStaff(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser
	) {
		requireRole(loginUser);
		return ApiResponse.success(housekeepingTaskService.getAssignableStaff());
	}

	@GetMapping("/{id}")
	public ApiResponse<HousekeepingTaskResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(housekeepingTaskService.getDetail(id));
	}

	@PostMapping
	public ApiResponse<HousekeepingTaskResponse> create(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@Valid @RequestBody HousekeepingTaskCreateRequest request
	) {
		requireRole(loginUser);
		HousekeepingTaskResponse response = housekeepingTaskService.create(request);
		return ApiResponse.success(response);
	}

	@PutMapping("/{id}")
	public ApiResponse<HousekeepingTaskResponse> update(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody HousekeepingTaskUpdateRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(housekeepingTaskService.update(id, request));
	}

	@PutMapping("/{id}/status")
	public ApiResponse<HousekeepingTaskResponse> changeStatus(
			@PathVariable Long id,
			@Valid @RequestBody HousekeepingTaskStatusChangeRequest request,
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser
	) {
		requireRole(loginUser);
		return ApiResponse.success(housekeepingTaskService.changeStatus(id, request, loginUser.userId()));
	}

	/** {@link #ALLOWED_ROLES}에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser) {
		if (!ALLOWED_ROLES.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

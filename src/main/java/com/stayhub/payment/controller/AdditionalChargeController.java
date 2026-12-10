package com.stayhub.payment.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.payment.dto.AdditionalChargeCreateRequest;
import com.stayhub.payment.dto.AdditionalChargeResponse;
import com.stayhub.payment.dto.AdditionalChargeUpdateRequest;
import com.stayhub.payment.service.AdditionalChargeService;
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
 * 추가 요금 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/additional-charges?page=0   목록 (page 는 생략 가능)
 * GET    /api/additional-charges/{id}     상세
 * POST   /api/additional-charges          등록
 * PUT    /api/additional-charges/{id}     수정
 * </pre>
 * 삭제 기능이 없는 테이블이라 DELETE API 는 없습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 추가 요금 등록(SCR-PAY-02: 프런트)입니다. 여기에 기능 정의서 PAY-002의 권한과
 * 정책정의서의 "호스트는 전체 메뉴 접근"에 따라 호스트를 더해 호스트·프런트만 허용하고, 아니면 403입니다.
 */
@RestController
@RequestMapping("/api/additional-charges")
public class AdditionalChargeController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT);

	private final AdditionalChargeService additionalChargeService;

	public AdditionalChargeController(AdditionalChargeService additionalChargeService) {
		this.additionalChargeService = additionalChargeService;
	}

	@GetMapping
	public ApiResponse<PageResponse<AdditionalChargeResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser);
		return ApiResponse.success(additionalChargeService.getList(page));
	}

	@GetMapping("/{id}")
	public ApiResponse<AdditionalChargeResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(additionalChargeService.getDetail(id));
	}

	@PostMapping
	public ApiResponse<AdditionalChargeResponse> create(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@Valid @RequestBody AdditionalChargeCreateRequest request
	) {
		requireRole(loginUser);
		AdditionalChargeResponse response = additionalChargeService.create(request);
		return ApiResponse.success(response);
	}

	@PutMapping("/{id}")
	public ApiResponse<AdditionalChargeResponse> update(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody AdditionalChargeUpdateRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(additionalChargeService.update(id, request));
	}

	/** {@link #ALLOWED_ROLES}에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser) {
		if (!ALLOWED_ROLES.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

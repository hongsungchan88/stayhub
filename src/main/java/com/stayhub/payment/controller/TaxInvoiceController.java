package com.stayhub.payment.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.payment.dto.TaxInvoiceCreateRequest;
import com.stayhub.payment.dto.TaxInvoiceResponse;
import com.stayhub.payment.dto.TaxInvoiceStatusChangeRequest;
import com.stayhub.payment.dto.TaxInvoiceUpdateRequest;
import com.stayhub.payment.service.TaxInvoiceService;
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
 * 세금 계산서/현금 영수증 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/tax-invoices?page=0   목록 (page 는 생략 가능)
 * GET    /api/tax-invoices/{id}     상세
 * POST   /api/tax-invoices          등록
 * PUT    /api/tax-invoices/{id}     수정
 * PUT    /api/tax-invoices/{id}/status  발행 상태 변경
 * </pre>
 * 삭제 기능이 없는 테이블이라 DELETE API 는 없습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 영수증/세금계산서(SCR-PAY-04)뿐이라 화면목록정의서의 접근 권한대로 호스트·프런트만 허용하고, 아니면 403입니다.
 */
@RestController
@RequestMapping("/api/tax-invoices")
public class TaxInvoiceController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT);

	private final TaxInvoiceService taxInvoiceService;

	public TaxInvoiceController(TaxInvoiceService taxInvoiceService) {
		this.taxInvoiceService = taxInvoiceService;
	}

	@GetMapping
	public ApiResponse<PageResponse<TaxInvoiceResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser);
		return ApiResponse.success(taxInvoiceService.getList(page));
	}

	@GetMapping("/{id}")
	public ApiResponse<TaxInvoiceResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(taxInvoiceService.getDetail(id));
	}

	@PostMapping
	public ApiResponse<TaxInvoiceResponse> create(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@Valid @RequestBody TaxInvoiceCreateRequest request
	) {
		requireRole(loginUser);
		TaxInvoiceResponse response = taxInvoiceService.create(request);
		return ApiResponse.success(response);
	}

	@PutMapping("/{id}")
	public ApiResponse<TaxInvoiceResponse> update(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody TaxInvoiceUpdateRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(taxInvoiceService.update(id, request));
	}

	@PutMapping("/{id}/status")
	public ApiResponse<TaxInvoiceResponse> changeStatus(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody TaxInvoiceStatusChangeRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(taxInvoiceService.changeStatus(id, request));
	}

	/** {@link #ALLOWED_ROLES}에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser) {
		if (!ALLOWED_ROLES.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

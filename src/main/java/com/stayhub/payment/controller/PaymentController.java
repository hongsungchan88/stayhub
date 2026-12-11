package com.stayhub.payment.controller;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.ApiResponse;
import com.stayhub.common.ForbiddenException;
import com.stayhub.common.PageResponse;
import com.stayhub.payment.dto.CancelRefundResponse;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.dto.PaymentDuplicateRefundRequest;
import com.stayhub.payment.dto.PaymentRefundRejectRequest;
import com.stayhub.payment.dto.PaymentResponse;
import com.stayhub.payment.dto.PaymentTotalResponse;
import com.stayhub.payment.dto.PaymentUpdateRequest;
import com.stayhub.payment.service.PaymentService;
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
 * 결제/환불 API.
 *
 * <p>HTTP 요청을 받아 서비스에 넘기고, 결과를 {@link ApiResponse} 로 감싸서 돌려줍니다.
 *
 * <pre>
 * GET    /api/payments?page=0   목록 (page 는 생략 가능)
 * GET    /api/payments/{id}     상세
 * GET    /api/payments/{id}/total  결제 합계 (결제 금액 + 합산된 추가 요금)
 * GET    /api/payments/refund-preview?reservationId=  예약 취소 환불 미리보기 (RSV-002, 취소 팝업 SCR-RSV-04)
 * POST   /api/payments          등록
 * PUT    /api/payments/{id}     수정
 * PUT    /api/payments/{id}/refund-request    환불 요청 (본문 없음, 요청일 = 오늘)
 * PUT    /api/payments/{id}/refund            환불 처리 (본문 없음, 규정 자동 적용)
 * PUT    /api/payments/{id}/refund-rejection  환불 거절 (본문: reason)
 * PUT    /api/payments/{id}/duplicate-refund  중복 결제 환불 (본문: errorNote, 호스트만, 규정과 상관없이 전액)
 * </pre>
 * 삭제 기능이 없는 테이블이라 DELETE API 는 없습니다.
 *
 * <p><b>역할 확인</b> — 이 API를 부르는 화면은 결제/환불 내역(SCR-PAY-01)·추가 요금 등록(SCR-PAY-02: 프런트)·영수증/세금계산서(SCR-PAY-04)·예약 상세(SCR-RSV-02)입니다. 화면목록정의서의 접근 권한을 합쳐 호스트·프런트만 허용하고, 아니면 403입니다.
 * 중복 결제 환불은 총괄 결정(2026-12-10)대로 호스트만 허용합니다.
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

	/** 이 API를 부를 수 있는 역할. 클래스 설명의 화면들 접근 권한을 합친 것입니다. */
	private static final Set<UserRole> ALLOWED_ROLES = EnumSet.of(UserRole.HOST, UserRole.FRONT);

	private final PaymentService paymentService;

	public PaymentController(PaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@GetMapping
	public ApiResponse<PageResponse<PaymentResponse>> getList(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam(defaultValue = "0") int page
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.getList(page));
	}

	/** 고정 경로라 {@code /{id}} 보다 먼저 매칭됩니다. */
	@GetMapping("/refund-preview")
	public ApiResponse<CancelRefundResponse> previewCancelRefund(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@RequestParam Long reservationId
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.previewCancelRefund(reservationId));
	}

	@GetMapping("/{id}")
	public ApiResponse<PaymentResponse> getDetail(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.getDetail(id));
	}

	@GetMapping("/{id}/total")
	public ApiResponse<PaymentTotalResponse> getTotal(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.getTotal(id));
	}

	@PostMapping
	public ApiResponse<PaymentResponse> create(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@Valid @RequestBody PaymentCreateRequest request
	) {
		requireRole(loginUser);
		PaymentResponse response = paymentService.create(request);
		return ApiResponse.success(response);
	}

	@PutMapping("/{id}")
	public ApiResponse<PaymentResponse> update(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody PaymentUpdateRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.update(id, request));
	}

	@PutMapping("/{id}/refund-request")
	public ApiResponse<PaymentResponse> requestRefund(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.requestRefund(id));
	}

	@PutMapping("/{id}/refund")
	public ApiResponse<PaymentResponse> refund(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.refund(id));
	}

	@PutMapping("/{id}/refund-rejection")
	public ApiResponse<PaymentResponse> rejectRefund(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody PaymentRefundRejectRequest request
	) {
		requireRole(loginUser);
		return ApiResponse.success(paymentService.rejectRefund(id, request));
	}

	@PutMapping("/{id}/duplicate-refund")
	public ApiResponse<PaymentResponse> refundDuplicate(
			@SessionAttribute(LoginUser.SESSION_KEY) LoginUser loginUser,
			@PathVariable Long id,
			@Valid @RequestBody PaymentDuplicateRefundRequest request
	) {
		requireHost(loginUser);
		return ApiResponse.success(paymentService.refundDuplicate(id, request));
	}

	/** 호스트가 아니면 403 "권한이 없습니다." */
	private void requireHost(LoginUser loginUser) {
		if (loginUser.role() != UserRole.HOST) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}

	/** {@link #ALLOWED_ROLES}에 없는 역할이면 403 "권한이 없습니다." */
	private void requireRole(LoginUser loginUser) {
		if (!ALLOWED_ROLES.contains(loginUser.role())) {
			throw new ForbiddenException("권한이 없습니다.");
		}
	}
}

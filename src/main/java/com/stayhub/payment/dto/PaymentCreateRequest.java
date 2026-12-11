package com.stayhub.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 결제 등록 요청 (POST /api/payments 의 본문).
 *
 * <p>여기 없는 컬럼 — {@code payment_id}, {@code commission_amount}, {@code net_revenue}, {@code payment_status},
 * {@code refund_request_date}, {@code refund_amount}, {@code refund_rule_applied}, {@code created_at}, {@code updated_at}
 * — 은 요청에서 받지 않습니다. 수수료·실매출은 서버가 채널 수수료율로 계산하고(PAY-003),
 * 결제 상태는 COMPLETED 로 시작하고, 환불 값은 환불 처리 기능에서 채웁니다.
 */
public record PaymentCreateRequest(

		@NotNull(message = "예약을 선택해 주세요.")
		Long reservationId,

		@NotNull(message = "예약 채널을 선택해 주세요.")
		Long channelId,

		// 정의서 PAY-001의 두 값만 받습니다.
		@NotBlank(message = "결제 수단을 입력해 주세요.")
		@Pattern(regexp = "사전 결제|현장 결제", message = "결제 수단은 사전 결제 또는 현장 결제만 입력할 수 있습니다.")
		String paymentMethod,

		@NotNull(message = "결제 금액을 입력해 주세요.")
		// 금액 칼럼이 DECIMAL(10,2)라 1억 원 미만, 소수 둘째 자리까지만 저장됩니다. 넘으면 DB 오류(500) 대신 400으로 안내합니다.
		@DecimalMin(value = "0.00", message = "결제 금액은 0 이상으로 입력해 주세요.")
		@Digits(integer = 8, fraction = 2, message = "결제 금액은 1억 원 미만, 소수 둘째 자리까지 입력해 주세요.")
		BigDecimal paymentAmount,

		// 선택 입력.
		@Size(max = 255, message = "오류 내역은 255자 이내로 입력해 주세요.")
		String errorNote
) {
}

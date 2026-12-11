package com.stayhub.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 결제 수정 요청 (PUT /api/payments/{id} 의 본문).
 *
 * <p>등록 요청과 같은 모양입니다. PUT 은 "통째로 바꾸기" 라서 모든 값을 다시 보냅니다.
 * 수수료·실매출은 받지 않고 서버가 결제 금액과 채널 수수료율로 다시 계산합니다(PAY-003).
 * 결제 상태(paymentStatus)와 환불 값은 이 요청으로 바꾸지 않습니다.
 */
public record PaymentUpdateRequest(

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

package com.stayhub.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 중복 결제 환불 요청 (PUT /api/payments/{id}/duplicate-refund의 본문). PAY-001
 *
 * <p>중복 결제 내용은 결제의 {@code error_note}에 저장됩니다. 비어 있으면 400입니다.
 */
public record PaymentDuplicateRefundRequest(

		@NotBlank(message = "중복 결제 내용을 오류 내역에 입력해 주세요.")
		@Size(max = 255, message = "오류 내역은 255자 이내로 입력해 주세요.")
		String errorNote
) {
}

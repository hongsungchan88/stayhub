package com.stayhub.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.channel.repository.ChannelRepository;
import com.stayhub.common.BusinessException;
import com.stayhub.payment.dto.AdditionalChargeCreateRequest;
import com.stayhub.payment.dto.AdditionalChargeResponse;
import com.stayhub.payment.dto.AdditionalChargeUpdateRequest;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.dto.PaymentResponse;
import com.stayhub.payment.dto.PaymentUpdateRequest;
import com.stayhub.payment.entity.AdditionalChargeType;
import com.stayhub.payment.entity.PaymentStatus;
import com.stayhub.payment.repository.PaymentRepository;
import com.stayhub.payment.service.AdditionalChargeService;
import com.stayhub.payment.service.PaymentService;
import com.stayhub.reservation.repository.ReservationRepository;
import com.stayhub.room.repository.RoomRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제·추가 요금 수정 제한 테스트 (PAY-001·002, 총괄 결정 2026-12-11).
 *
 * <p>영수증의 "발행 완료 후 수정 불가"처럼 서버에서 막습니다.
 * 결제는 결제 완료(COMPLETED) 상태일 때만 고칠 수 있고, 정산된 추가 요금은 정산 취소만 받습니다.
 * {@code @Transactional}이라 테스트가 끝나면 넣은 객실·예약·결제·추가 요금이 전부 되돌려집니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentEditLockTest {

	private static final String PAYMENT_LOCKED = "결제 완료 상태의 결제만 수정할 수 있습니다.";
	private static final String CHARGE_LOCKED = "정산된 추가 요금은 수정할 수 없습니다. 정산을 취소한 뒤 수정해 주세요.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PaymentService paymentService;

	@Autowired
	private AdditionalChargeService additionalChargeService;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private ReservationRepository reservationRepository;

	@Autowired
	private ChannelRepository channelRepository;

	private Long reservationId;
	private Long channelId;

	@BeforeEach
	void setUp() {
		reservationId = ReservationFixture.save(roomRepository, reservationRepository, "EDITLOCK");
		channelId = ChannelFixture.save(channelRepository, "10.00", true).getId();
	}

	@Test
	@DisplayName("결제 완료 상태의 결제는 수정된다")
	void completedPaymentCanBeUpdated() {
		Long paymentId = savePayment();

		PaymentResponse updated = paymentService.update(paymentId, paymentUpdate("120000.00"));

		assertThat(updated.paymentAmount()).isEqualByComparingTo("120000.00");
	}

	@ParameterizedTest(name = "{0} 상태면 반려")
	@EnumSource(value = PaymentStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
	@DisplayName("결제 완료가 아닌 결제(환불 요청·환불·부분 환불·실패)는 수정이 반려되고 금액은 그대로다")
	void otherStatusesRejected(PaymentStatus paymentStatus) {
		Long paymentId = savePayment();
		ReflectionTestUtils.setField(paymentRepository.findById(paymentId).orElseThrow(), "paymentStatus", paymentStatus);

		assertThatThrownBy(() -> paymentService.update(paymentId, paymentUpdate("120000.00")))
				.isInstanceOf(BusinessException.class)
				.hasMessage(PAYMENT_LOCKED);

		assertThat(paymentService.getDetail(paymentId).paymentAmount()).isEqualByComparingTo("100000.00");
	}

	@Test
	@DisplayName("API: 환불 요청된 결제를 수정하면 400과 반려 사유")
	void refundRequestedPaymentIs400() throws Exception {
		Long paymentId = savePayment();
		paymentService.requestRefund(paymentId);

		mockMvc.perform(put("/api/payments/{id}", paymentId).session(hostSession())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"reservationId\":" + reservationId + ",\"channelId\":" + channelId
								+ ",\"paymentMethod\":\"현장 결제\",\"paymentAmount\":120000}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(PAYMENT_LOCKED));
	}

	@Test
	@DisplayName("정산된 추가 요금은 금액 수정이 반려되고 값은 그대로다")
	void settledChargeUpdateRejected() {
		Long chargeId = saveCharge(true);

		assertThatThrownBy(() -> additionalChargeService.update(chargeId, chargeUpdate("20000.00", true)))
				.isInstanceOf(BusinessException.class)
				.hasMessage(CHARGE_LOCKED);

		AdditionalChargeResponse found = additionalChargeService.getDetail(chargeId);
		assertThat(found.amount()).isEqualByComparingTo("10000.00");
		assertThat(found.isSettled()).isTrue();
	}

	@Test
	@DisplayName("정산 취소와 함께 다른 값을 바꾸면 반려되고 정산은 그대로다")
	void cancelWithOtherChangesRejected() {
		Long chargeId = saveCharge(true);

		assertThatThrownBy(() -> additionalChargeService.update(chargeId, chargeUpdate("20000.00", false)))
				.isInstanceOf(BusinessException.class)
				.hasMessage(CHARGE_LOCKED);

		assertThat(additionalChargeService.getDetail(chargeId).isSettled()).isTrue();
	}

	@Test
	@DisplayName("정산 취소(정산만 풀기)는 되고, 취소한 뒤에는 수정된다")
	void cancelSettlementThenUpdate() {
		Long chargeId = saveCharge(true);

		AdditionalChargeResponse cancelled = additionalChargeService.update(chargeId, chargeUpdate("10000.00", false));
		assertThat(cancelled.isSettled()).isFalse();
		assertThat(cancelled.amount()).isEqualByComparingTo("10000.00");

		AdditionalChargeResponse updated = additionalChargeService.update(chargeId, chargeUpdate("20000.00", false));
		assertThat(updated.amount()).isEqualByComparingTo("20000.00");
	}

	@Test
	@DisplayName("API: 정산된 추가 요금을 수정하면 400과 반려 사유")
	void settledChargeIs400() throws Exception {
		Long chargeId = saveCharge(true);

		mockMvc.perform(put("/api/additional-charges/{id}", chargeId).session(hostSession())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"reservationId\":" + reservationId
								+ ",\"chargeType\":\"MINIBAR\",\"amount\":20000,\"isSettled\":true}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(CHARGE_LOCKED));
	}

	/** 예약에 100,000원 결제를 등록해 결제 ID를 돌려줍니다. */
	private Long savePayment() {
		return paymentService.create(new PaymentCreateRequest(
				reservationId, channelId, "현장 결제", new BigDecimal("100000.00"), null)).id();
	}

	private PaymentUpdateRequest paymentUpdate(String amount) {
		return new PaymentUpdateRequest(reservationId, channelId, "현장 결제", new BigDecimal(amount), null);
	}

	/** 예약에 10,000원 미니바 요금(별도 청구)을 등록해 추가 요금 ID를 돌려줍니다. */
	private Long saveCharge(boolean isSettled) {
		return additionalChargeService.create(new AdditionalChargeCreateRequest(
				reservationId, AdditionalChargeType.MINIBAR, null, new BigDecimal("10000.00"), false, null, isSettled)).id();
	}

	private AdditionalChargeUpdateRequest chargeUpdate(String amount, boolean isSettled) {
		return new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, null, new BigDecimal(amount), false, null, isSettled);
	}

	private MockHttpSession hostSession() {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", UserRole.HOST));
		return session;
	}
}

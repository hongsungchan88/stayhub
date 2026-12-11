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
import com.stayhub.common.PropertyScope;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.dto.PaymentDuplicateRefundRequest;
import com.stayhub.payment.dto.PaymentResponse;
import com.stayhub.payment.entity.PaymentRefundRule;
import com.stayhub.payment.entity.PaymentStatus;
import com.stayhub.payment.service.PaymentService;
import com.stayhub.reservation.service.ReservationService;
import com.stayhub.room.entity.Room;
import com.stayhub.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 중복 결제 환불 테스트 (PAY-001 예외 "중복 결제", 총괄 결정 2026-12-10).
 *
 * <p>중복 결제는 환불 규정과 상관없이 전액 환불하고, 호스트만 부를 수 있으며, 오류 내역(error_note)이 꼭 있어야 합니다.
 * {@code @Transactional}이라 테스트가 끝나면 넣은 객실·예약·결제가 전부 되돌려집니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentDuplicateRefundTest {

	private static final LocalDate TODAY = LocalDate.now();
	private static final String NOTE = "중복 결제(같은 카드로 두 번 승인)";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PaymentService paymentService;

	@Autowired
	private ReservationService reservationService;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private ChannelRepository channelRepository;

	private Long roomId;
	private Long channelId;

	@BeforeEach
	void setUp() {
		channelId = ChannelFixture.save(channelRepository, "10.00", true).getId();
		roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, "DUPREFUND-101", "STANDARD", new BigDecimal("100000.00"), 2)).getId();
	}

	@Test
	@DisplayName("체크인 당일 중복 결제도 전액 환불되고 오류 내역이 남는다")
	void fullRefundOnCheckInDay() {
		Long paymentId = paidFor(TODAY);

		PaymentResponse refunded = paymentService.refundDuplicate(paymentId, new PaymentDuplicateRefundRequest(NOTE));

		assertThat(refunded.paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
		assertThat(refunded.refundRuleApplied()).isEqualTo(PaymentRefundRule.FULL);
		assertThat(refunded.refundAmount()).isEqualByComparingTo("100000.00");
		assertThat(refunded.refundRequestDate()).isEqualTo(TODAY);
		assertThat(refunded.errorNote()).isEqualTo(NOTE);
	}

	@Test
	@DisplayName("이미 환불 요청된 결제도 중복 결제면 전액 환불되고 요청일은 그대로다")
	void fullRefundFromRefundRequested() {
		Long paymentId = paidFor(TODAY.plusDays(1));
		paymentService.requestRefund(paymentId);

		PaymentResponse refunded = paymentService.refundDuplicate(paymentId, new PaymentDuplicateRefundRequest(NOTE));

		assertThat(refunded.paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
		assertThat(refunded.refundAmount()).isEqualByComparingTo("100000.00");
		assertThat(refunded.refundRequestDate()).isEqualTo(TODAY);
	}

	@Test
	@DisplayName("이미 환불된 결제는 중복 결제 환불도 반려된다")
	void refundedPaymentRejected() {
		Long paymentId = paidFor(TODAY);
		paymentService.refundDuplicate(paymentId, new PaymentDuplicateRefundRequest(NOTE));

		assertThatThrownBy(() -> paymentService.refundDuplicate(paymentId, new PaymentDuplicateRefundRequest(NOTE)))
				.isInstanceOf(BusinessException.class)
				.hasMessageContaining("결제 상태를 REFUNDED에서");
	}

	@Test
	@DisplayName("API: 호스트가 부르면 200과 전액 환불 결과")
	void hostCanRefundDuplicate() throws Exception {
		Long paymentId = paidFor(TODAY);

		mockMvc.perform(put("/api/payments/{id}/duplicate-refund", paymentId).session(sessionOf(UserRole.HOST))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"errorNote\":\"" + NOTE + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"))
				.andExpect(jsonPath("$.data.refundRuleApplied").value("FULL"))
				.andExpect(jsonPath("$.data.refundAmount").value(100000.00))
				.andExpect(jsonPath("$.data.errorNote").value(NOTE));
	}

	@ParameterizedTest(name = "{0} 역할이면 403")
	@EnumSource(value = UserRole.class, names = "HOST", mode = EnumSource.Mode.EXCLUDE)
	@DisplayName("API: 호스트가 아니면 403이고 결제는 결제 완료 그대로다")
	void otherRolesForbidden(UserRole role) throws Exception {
		Long paymentId = paidFor(TODAY);

		mockMvc.perform(put("/api/payments/{id}/duplicate-refund", paymentId).session(sessionOf(role))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"errorNote\":\"" + NOTE + "\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("권한이 없습니다."));

		assertThat(paymentService.getDetail(paymentId).paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
	}

	@Test
	@DisplayName("API: 오류 내역을 비우면 400이고 결제는 결제 완료 그대로다")
	void blankErrorNoteIs400() throws Exception {
		Long paymentId = paidFor(TODAY);

		mockMvc.perform(put("/api/payments/{id}/duplicate-refund", paymentId).session(sessionOf(UserRole.HOST))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"errorNote\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false));

		assertThat(paymentService.getDetail(paymentId).paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
	}

	/** 체크인 날짜가 checkIn인 예약을 만들고, 그 예약에 100,000원 결제를 등록해 결제 ID를 돌려줍니다. */
	private Long paidFor(LocalDate checkIn) {
		Long reservationId = reservationService.create(
				null, "중복결제테스트", "010-0000-0000", roomId, null, checkIn, checkIn.plusDays(1), null).getId();
		return paymentService.create(new PaymentCreateRequest(
				reservationId, channelId, "현장 결제", new BigDecimal("100000.00"), null)).id();
	}

	private MockHttpSession sessionOf(UserRole role) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", role));
		return session;
	}
}

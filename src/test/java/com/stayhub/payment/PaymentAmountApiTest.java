package com.stayhub.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.entity.User;
import com.stayhub.account.entity.UserRole;
import com.stayhub.account.repository.UserRepository;
import com.stayhub.channel.repository.ChannelRepository;
import com.stayhub.common.PropertyScope;
import com.stayhub.payment.dto.AdditionalChargeCreateRequest;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.entity.AdditionalChargeType;
import com.stayhub.payment.repository.AdditionalChargeRepository;
import com.stayhub.payment.repository.PaymentRepository;
import com.stayhub.payment.service.AdditionalChargeService;
import com.stayhub.payment.service.PaymentService;
import com.stayhub.reservation.service.ReservationService;
import com.stayhub.room.entity.Room;
import com.stayhub.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 금액 범위 검증 API 테스트 (PAY-001·002). 결제 금액과 추가 요금 금액은 0 이상, 1억 원 미만, 소수 둘째 자리까지만 받습니다.
 * 금액 칼럼이 DECIMAL(10,2)라서, 확인하지 않으면 음수가 그대로 저장되거나 DB 오류(500)가 납니다.
 * 검증은 요청 DTO에 있어서 서비스가 아니라 실제 URL로 요청해 확인합니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentAmountApiTest {

	private static final String LOGIN_ID = "payamount01";
	private static final String PASSWORD = "pass1234!";
	private static final String PAYMENT_MIN_MESSAGE = "paymentAmount: 결제 금액은 0 이상으로 입력해 주세요.";
	private static final String PAYMENT_DIGITS_MESSAGE = "paymentAmount: 결제 금액은 1억 원 미만, 소수 둘째 자리까지 입력해 주세요.";
	private static final String CHARGE_MIN_MESSAGE = "amount: 추가 요금 금액은 0 이상으로 입력해 주세요.";
	private static final String CHARGE_DIGITS_MESSAGE = "amount: 추가 요금 금액은 1억 원 미만, 소수 둘째 자리까지 입력해 주세요.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private ChannelRepository channelRepository;

	@Autowired
	private ReservationService reservationService;

	@Autowired
	private PaymentService paymentService;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private AdditionalChargeService additionalChargeService;

	@Autowired
	private AdditionalChargeRepository additionalChargeRepository;

	private MockHttpSession session;
	private Long reservationId;
	private Long channelId;

	@BeforeEach
	void setUp() throws Exception {
		userRepository.save(User.create(
				LOGIN_ID, passwordEncoder.encode(PASSWORD), "금액테스터", "010-0000-0000",
				"payamount01@test.com", UserRole.HOST));
		session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"loginId\":\"" + LOGIN_ID + "\",\"password\":\"" + PASSWORD + "\"}"))
				.andExpect(status().isOk())
				.andReturn().getRequest().getSession(false);

		channelId = ChannelFixture.save(channelRepository, "10.00", true).getId();
		Long roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, "PAYAMOUNT-101", "STANDARD", new BigDecimal("100000.00"), 2)).getId();
		LocalDate checkIn = LocalDate.now().plusDays(10);
		reservationId = reservationService.create(
				null, "금액테스트", "010-0000-0000", roomId, null, checkIn, checkIn.plusDays(1), null).getId();
	}

	@Test
	@DisplayName("결제 등록: 0원과 99,999,999.99원은 받는다")
	void paymentBoundaryAccepted() throws Exception {
		long before = paymentRepository.count();
		for (String amount : new String[] {"0", "99999999.99"}) {
			mockMvc.perform(post("/api/payments").session(session)
							.contentType(MediaType.APPLICATION_JSON)
							.content(paymentBody(amount)))
					.andExpect(status().isOk());
		}
		assertThat(paymentRepository.count()).isEqualTo(before + 2);
	}

	@Test
	@DisplayName("결제 등록: 음수·1억 원 이상·소수 셋째 자리는 400과 안내 문구, 결제가 생기지 않는다")
	void paymentOutOfRangeIs400() throws Exception {
		long before = paymentRepository.count();
		expectPaymentCreate400("-1", PAYMENT_MIN_MESSAGE);
		expectPaymentCreate400("100000000", PAYMENT_DIGITS_MESSAGE);
		expectPaymentCreate400("1000.001", PAYMENT_DIGITS_MESSAGE);
		assertThat(paymentRepository.count()).isEqualTo(before);
	}

	@Test
	@DisplayName("결제 수정: 범위를 벗어나면 400이고 결제 금액은 그대로다")
	void paymentUpdateOutOfRangeIs400() throws Exception {
		Long paymentId = paymentService.create(new PaymentCreateRequest(
				reservationId, channelId, "사전 결제", new BigDecimal("100000.00"), null)).id();

		mockMvc.perform(put("/api/payments/{id}", paymentId).session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentBody("-100000")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(PAYMENT_MIN_MESSAGE));
		assertThat(paymentService.getDetail(paymentId).paymentAmount()).isEqualByComparingTo("100000.00");
	}

	@Test
	@DisplayName("추가 요금 등록·수정: 범위를 벗어나면 400과 안내 문구, 추가 요금은 생기거나 바뀌지 않는다")
	void chargeOutOfRangeIs400() throws Exception {
		long before = additionalChargeRepository.count();
		for (String[] c : new String[][] {
				{"-4000", CHARGE_MIN_MESSAGE}, {"100000000", CHARGE_DIGITS_MESSAGE}, {"4000.005", CHARGE_DIGITS_MESSAGE}}) {
			mockMvc.perform(post("/api/additional-charges").session(session)
							.contentType(MediaType.APPLICATION_JSON)
							.content(chargeBody(c[0])))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value(c[1]));
		}
		assertThat(additionalChargeRepository.count()).isEqualTo(before);

		Long chargeId = additionalChargeService.create(new AdditionalChargeCreateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), null, null, null)).id();
		mockMvc.perform(put("/api/additional-charges/{id}", chargeId).session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(chargeBody("-4000")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(CHARGE_MIN_MESSAGE));
		assertThat(additionalChargeService.getDetail(chargeId).amount()).isEqualByComparingTo("4000.00");

		mockMvc.perform(put("/api/additional-charges/{id}", chargeId).session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(chargeBody("0")))
				.andExpect(status().isOk());
	}

	private void expectPaymentCreate400(String amount, String message) throws Exception {
		mockMvc.perform(post("/api/payments").session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentBody(amount)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value(message));
	}

	private String paymentBody(String amount) {
		return "{\"reservationId\":" + reservationId + ",\"channelId\":" + channelId
				+ ",\"paymentMethod\":\"사전 결제\",\"paymentAmount\":" + amount + "}";
	}

	private String chargeBody(String amount) {
		return "{\"reservationId\":" + reservationId + ",\"chargeType\":\"MINIBAR\",\"description\":\"생수 2병\",\"amount\":" + amount + "}";
	}
}

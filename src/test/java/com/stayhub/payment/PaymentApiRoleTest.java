package com.stayhub.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.channel.repository.ChannelRepository;
import com.stayhub.common.PropertyScope;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.entity.PaymentStatus;
import com.stayhub.payment.repository.AdditionalChargeRepository;
import com.stayhub.payment.repository.PaymentRepository;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 결제·추가 요금·영수증/세금계산서 API의 역할 확인 테스트.
 *
 * <p>화면목록정의서에서 그 API를 부르는 화면의 접근 권한을 합친 역할만 통과하고, 나머지는 403입니다.
 * 막힌 요청은 데이터를 바꾸지 않아야 합니다. 본문 검증(400)이 역할 확인보다 먼저라 본문은 올바른 값으로 보냅니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentApiRoleTest {

	private static final String FORBIDDEN_MESSAGE = "권한이 없습니다.";

	@Autowired
	private MockMvc mockMvc;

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
	private AdditionalChargeRepository additionalChargeRepository;

	private Long channelId;
	private Long reservationId;
	private Long paymentId;

	@BeforeEach
	void setUp() {
		channelId = ChannelFixture.save(channelRepository, "10.00", true).getId();
		Long roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, "PAYROLE-101", "STANDARD", new BigDecimal("100000.00"), 2)).getId();
		LocalDate checkIn = LocalDate.now().plusDays(10);
		reservationId = reservationService.create(
				null, "역할테스트", "010-0000-0000", roomId, null, checkIn, checkIn.plusDays(1), null).getId();
		paymentId = paymentService.create(new PaymentCreateRequest(
				reservationId, channelId, "사전 결제", new BigDecimal("100000.00"), null)).id();
	}

	@ParameterizedTest(name = "{0} 역할로 GET {1} → {2}")
	@CsvSource({
			"HOST,     /api/payments,            200",
			"FRONT,    /api/payments,            200",
			"CLEANING, /api/payments,            403",
			"STAFF,    /api/payments,            403",
			"FRONT,    /api/additional-charges,  200",
			"HOST,     /api/additional-charges,  200",
			"CLEANING, /api/additional-charges,  403",
			"STAFF,    /api/additional-charges,  403",
			"HOST,     /api/tax-invoices,        200",
			"FRONT,    /api/tax-invoices,        200",
			"CLEANING, /api/tax-invoices,        403",
			"STAFF,    /api/tax-invoices,        403",
	})
	@DisplayName("목록 API는 정해진 역할만 통과한다")
	void listByRole(UserRole role, String path, int expectedStatus) throws Exception {
		var result = mockMvc.perform(get(path).session(sessionOf(role)))
				.andExpect(status().is(expectedStatus));
		if (expectedStatus == 403) {
			result.andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));
		}
	}

	@Test
	@DisplayName("청소 담당은 환불을 요청할 수 없고, 결제는 결제 완료 그대로다")
	void cleaningCannotRequestRefund() throws Exception {
		mockMvc.perform(put("/api/payments/{id}/refund-request", paymentId).session(sessionOf(UserRole.CLEANING)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));

		assertThat(paymentService.getDetail(paymentId).paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
	}

	@Test
	@DisplayName("청소 담당은 예약 취소 환불 미리보기를 볼 수 없다")
	void cleaningCannotPreviewRefund() throws Exception {
		mockMvc.perform(get("/api/payments/refund-preview").param("reservationId", reservationId.toString())
						.session(sessionOf(UserRole.CLEANING)))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("관리 스태프는 결제를 등록할 수 없고, 결제 수도 그대로다")
	void staffCannotCreatePayment() throws Exception {
		long before = paymentRepository.count();

		mockMvc.perform(post("/api/payments").session(sessionOf(UserRole.STAFF))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"reservationId":%d,"channelId":%d,"paymentMethod":"현장 결제","paymentAmount":50000}
								""".formatted(reservationId, channelId)))
				.andExpect(status().isForbidden());

		assertThat(paymentRepository.count()).isEqualTo(before);
	}

	@Test
	@DisplayName("추가 요금은 프런트가 등록할 수 있고, 청소 담당은 403이며 아무것도 남지 않는다")
	void additionalChargeByRole() throws Exception {
		String body = """
				{"reservationId":%d,"chargeType":"MINIBAR","description":"미니바","amount":20000,"isMerged":false,"isSettled":false}
				""".formatted(reservationId);
		long before = additionalChargeRepository.count();

		mockMvc.perform(post("/api/additional-charges").session(sessionOf(UserRole.CLEANING))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden());
		assertThat(additionalChargeRepository.count()).isEqualTo(before);

		mockMvc.perform(post("/api/additional-charges").session(sessionOf(UserRole.FRONT))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk());
		assertThat(additionalChargeRepository.count()).isEqualTo(before + 1);
	}

	@Test
	@DisplayName("호스트는 결제 등록·환불 요청·추가 요금 등록을 모두 할 수 있다")
	void hostCanChangeEverything() throws Exception {
		MockHttpSession host = sessionOf(UserRole.HOST);
		long paymentsBefore = paymentRepository.count();
		long chargesBefore = additionalChargeRepository.count();

		mockMvc.perform(post("/api/payments").session(host)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"reservationId":%d,"channelId":%d,"paymentMethod":"현장 결제","paymentAmount":50000}
								""".formatted(reservationId, channelId)))
				.andExpect(status().isOk());
		assertThat(paymentRepository.count()).isEqualTo(paymentsBefore + 1);

		mockMvc.perform(put("/api/payments/{id}/refund-request", paymentId).session(host))
				.andExpect(status().isOk());
		assertThat(paymentService.getDetail(paymentId).paymentStatus()).isEqualTo(PaymentStatus.REFUND_REQUESTED);

		mockMvc.perform(post("/api/additional-charges").session(host)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"reservationId":%d,"chargeType":"MINIBAR","description":"미니바","amount":20000,"isMerged":false,"isSettled":false}
								""".formatted(reservationId)))
				.andExpect(status().isOk());
		assertThat(additionalChargeRepository.count()).isEqualTo(chargesBefore + 1);
	}

	private MockHttpSession sessionOf(UserRole role) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", role));
		return session;
	}
}

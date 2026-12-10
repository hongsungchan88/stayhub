package com.stayhub.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.room.dto.RoomCreateRequest;
import com.stayhub.room.dto.RoomResponse;
import com.stayhub.room.repository.RoomRepository;
import com.stayhub.room.service.RoomService;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 객실 입력값 범위 API 테스트 (ROM-001). 기본 요금은 0 이상, 1억 원 미만, 소수 둘째 자리까지, 최대 인원은 1명 이상만 받습니다.
 * 기본 요금 칼럼이 DECIMAL(10,2)라서, 확인하지 않으면 음수가 그대로 저장되거나 DB 오류(500)가 납니다.
 * 검증은 요청 DTO에 있어서 서비스가 아니라 실제 URL로 요청해 확인합니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomInputApiTest {

	private static final String PRICE_MIN_MESSAGE = "basePrice: 기본 요금은 0 이상으로 입력해 주세요.";
	private static final String PRICE_DIGITS_MESSAGE = "basePrice: 기본 요금은 1억 원 미만, 소수 둘째 자리까지 입력해 주세요.";
	private static final String OCCUPANCY_MESSAGE = "maxOccupancy: 최대 인원은 1명 이상으로 입력해 주세요.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private RoomService roomService;

	@Autowired
	private RoomRepository roomRepository;

	private MockHttpSession session;

	@BeforeEach
	void setUp() {
		session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", UserRole.HOST));
	}

	@Test
	@DisplayName("등록: 기본 요금 0원·99,999,999.99원, 최대 인원 1명과 빈칸(기본 1명)은 받는다")
	void boundaryAccepted() throws Exception {
		long before = roomRepository.count();
		create("RINPUT-101", "0", "1").andExpect(status().isOk());
		create("RINPUT-102", "99999999.99", null).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.maxOccupancy").value(1));
		assertThat(roomRepository.count()).isEqualTo(before + 2);
	}

	@Test
	@DisplayName("등록: 기본 요금 음수·1억 원 이상·소수 셋째 자리, 최대 인원 0명 이하는 400과 안내 문구, 객실이 생기지 않는다")
	void outOfRangeIs400() throws Exception {
		long before = roomRepository.count();
		expect400(create("RINPUT-201", "-1", "2"), PRICE_MIN_MESSAGE);
		expect400(create("RINPUT-202", "100000000", "2"), PRICE_DIGITS_MESSAGE);
		expect400(create("RINPUT-203", "50000.001", "2"), PRICE_DIGITS_MESSAGE);
		expect400(create("RINPUT-204", "50000", "0"), OCCUPANCY_MESSAGE);
		expect400(create("RINPUT-205", "50000", "-2"), OCCUPANCY_MESSAGE);
		assertThat(roomRepository.count()).isEqualTo(before);
	}

	@Test
	@DisplayName("수정: 범위를 벗어나면 400이고 객실은 그대로다")
	void updateOutOfRangeIs400() throws Exception {
		RoomResponse room = roomService.create(new RoomCreateRequest("RINPUT-301", "STANDARD", new BigDecimal("100000.00"), 2));

		expect400(mockMvc.perform(put("/api/rooms/{id}", room.id()).session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body("RINPUT-301", "-100000", "2"))), PRICE_MIN_MESSAGE);
		expect400(mockMvc.perform(put("/api/rooms/{id}", room.id()).session(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body("RINPUT-301", "100000", "0"))), OCCUPANCY_MESSAGE);

		RoomResponse after = roomService.getDetail(room.id());
		assertThat(after.basePrice()).isEqualByComparingTo("100000.00");
		assertThat(after.maxOccupancy()).isEqualTo(2);
	}

	private ResultActions create(String roomNumber, String basePrice, String maxOccupancy)
			throws Exception {
		return mockMvc.perform(post("/api/rooms").session(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body(roomNumber, basePrice, maxOccupancy)));
	}

	private static void expect400(ResultActions result, String message) throws Exception {
		result.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value(message));
	}

	private static String body(String roomNumber, String basePrice, String maxOccupancy) {
		return "{\"roomNumber\":\"" + roomNumber + "\",\"roomType\":\"STANDARD\",\"basePrice\":" + basePrice
				+ (maxOccupancy == null ? "" : ",\"maxOccupancy\":" + maxOccupancy) + "}";
	}
}

package com.stayhub.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.room.dto.HousekeepingTaskCreateRequest;
import com.stayhub.room.dto.RoomCreateRequest;
import com.stayhub.room.dto.RoomResponse;
import com.stayhub.room.dto.RoomStatusChangeRequest;
import com.stayhub.room.entity.HousekeepingTaskStatus;
import com.stayhub.room.entity.RoomStatus;
import com.stayhub.room.repository.RoomRepository;
import com.stayhub.room.repository.RoomStatusLogRepository;
import com.stayhub.room.service.HousekeepingTaskService;
import com.stayhub.room.service.RoomService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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
 * 객실·청소 작업·객실 상태 이력 API의 역할 확인 테스트.
 *
 * <p>화면목록정의서에서 그 API를 부르는 화면의 접근 권한을 합친 역할만 통과하고, 나머지는 403입니다.
 * 막힌 요청은 데이터를 바꾸지 않아야 합니다. 본문 검증(400)이 역할 확인보다 먼저라 본문은 올바른 값으로 보냅니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomApiRoleTest {

	private static final String FORBIDDEN_MESSAGE = "권한이 없습니다.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private RoomService roomService;

	@Autowired
	private HousekeepingTaskService housekeepingTaskService;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private RoomStatusLogRepository roomStatusLogRepository;

	@ParameterizedTest(name = "{0} 역할로 GET {1} → {2}")
	@CsvSource({
			"HOST,     /api/rooms,               200",
			"FRONT,    /api/rooms,               200",
			"CLEANING, /api/rooms,               200",
			"STAFF,    /api/rooms,               403",
			"CLEANING, /api/housekeeping-tasks,  200",
			"FRONT,    /api/housekeeping-tasks,  200",
			"HOST,     /api/housekeeping-tasks,  200",
			"STAFF,    /api/housekeeping-tasks,  403",
			"HOST,     /api/room-status-logs,    200",
			"FRONT,    /api/room-status-logs,    200",
			"CLEANING, /api/room-status-logs,    200",
			"STAFF,    /api/room-status-logs,    403",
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
	@DisplayName("관리 스태프는 객실을 등록할 수 없고, 객실 수도 그대로다")
	void staffCannotCreateRoom() throws Exception {
		long before = roomRepository.count();

		mockMvc.perform(post("/api/rooms").session(sessionOf(UserRole.STAFF))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomNumber":"ROLE-101","roomType":"싱글","basePrice":50000,"maxOccupancy":1}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));

		assertThat(roomRepository.count()).isEqualTo(before);
	}

	@Test
	@DisplayName("청소 담당은 객실을 등록할 수 없고, 객실 수도 그대로다")
	void cleaningCannotCreateRoom() throws Exception {
		long before = roomRepository.count();

		mockMvc.perform(post("/api/rooms").session(sessionOf(UserRole.CLEANING))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomNumber":"ROLE-102","roomType":"싱글","basePrice":50000,"maxOccupancy":1}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));

		assertThat(roomRepository.count()).isEqualTo(before);
	}

	@Test
	@DisplayName("청소 담당은 객실을 수정할 수 없고, 값도 그대로다")
	void cleaningCannotUpdateRoom() throws Exception {
		Long roomId = createRoom();
		RoomResponse before = roomService.getDetail(roomId);

		mockMvc.perform(put("/api/rooms/{id}", roomId).session(sessionOf(UserRole.CLEANING))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomNumber":"ROLE-999","roomType":"스위트","basePrice":99000,"maxOccupancy":4}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));

		assertThat(roomService.getDetail(roomId)).isEqualTo(before);
	}

	@Test
	@DisplayName("청소 담당은 객실 상태는 바꿀 수 있고, 프런트는 객실을 수정할 수 있다")
	void cleaningCanChangeStatusAndFrontCanUpdate() throws Exception {
		Long roomId = createRoom();

		mockMvc.perform(put("/api/rooms/{id}/status", roomId).session(sessionOf(UserRole.CLEANING))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"previousStatus":"VACANT","newStatus":"CLEANING_NEEDED","changeReason":"체크아웃"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CLEANING_NEEDED"));

		mockMvc.perform(put("/api/rooms/{id}", roomId).session(sessionOf(UserRole.FRONT))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomNumber":"ROLE-201","roomType":"더블","basePrice":60000,"maxOccupancy":2}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.roomType").value("더블"));
	}

	@Test
	@DisplayName("관리 스태프는 객실 상태를 바꿀 수 없고, 상태와 이력도 그대로다")
	void staffCannotChangeRoomStatus() throws Exception {
		Long roomId = createRoom();
		long logsBefore = roomStatusLogRepository.count();

		mockMvc.perform(put("/api/rooms/{id}/status", roomId).session(sessionOf(UserRole.STAFF))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"previousStatus":"VACANT","newStatus":"OCCUPIED","changeReason":"체크인"}
								"""))
				.andExpect(status().isForbidden());

		assertThat(roomService.getDetail(roomId).status()).isEqualTo(RoomStatus.VACANT);
		assertThat(roomStatusLogRepository.count()).isEqualTo(logsBefore);
	}

	@Test
	@DisplayName("청소 작업 상태는 청소 담당은 바꿀 수 있고, 관리 스태프는 403이며 상태가 그대로다")
	void housekeepingStatusByRole() throws Exception {
		Long taskId = createTask(createRoom());
		String body = """
				{"newStatus":"IN_PROGRESS"}
				""";

		mockMvc.perform(put("/api/housekeeping-tasks/{id}/status", taskId).session(sessionOf(UserRole.STAFF))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden());
		assertThat(housekeepingTaskService.getDetail(taskId).status()).isEqualTo(HousekeepingTaskStatus.SCHEDULED);

		mockMvc.perform(put("/api/housekeeping-tasks/{id}/status", taskId).session(sessionOf(UserRole.CLEANING))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
	}

	@Test
	@DisplayName("관리 스태프는 청소 작업을 등록할 수 없다")
	void staffCannotCreateTask() throws Exception {
		Long roomId = createRoom();

		mockMvc.perform(post("/api/housekeeping-tasks").session(sessionOf(UserRole.STAFF))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomId":%d,"taskType":"CLEANING","checkoutTime":"2026-11-30T11:00:00","scheduledAt":"2026-11-30T12:00:00"}
								""".formatted(roomId)))
				.andExpect(status().isForbidden());

		assertThat(housekeepingTaskService.getList(0).content())
				.noneMatch(task -> task.roomId().equals(roomId));
	}

	@Test
	@DisplayName("호스트는 객실 등록·상태 변경·청소 작업 등록을 모두 할 수 있다")
	void hostCanChangeEverything() throws Exception {
		MockHttpSession host = sessionOf(UserRole.HOST);
		long roomsBefore = roomRepository.count();

		mockMvc.perform(post("/api/rooms").session(host)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomNumber":"ROLE-301","roomType":"싱글","basePrice":50000,"maxOccupancy":1}
								"""))
				.andExpect(status().isOk());
		assertThat(roomRepository.count()).isEqualTo(roomsBefore + 1);

		Long roomId = createRoom();
		mockMvc.perform(put("/api/rooms/{id}/status", roomId).session(host)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"previousStatus":"VACANT","newStatus":"OCCUPIED","changeReason":"체크인"}
								"""))
				.andExpect(status().isOk());
		assertThat(roomService.getDetail(roomId).status()).isEqualTo(RoomStatus.OCCUPIED);

		Long otherRoomId = roomService.create(new RoomCreateRequest("ROLE-302", "싱글", new BigDecimal("50000.00"), 1)).id();
		mockMvc.perform(post("/api/housekeeping-tasks").session(host)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"roomId":%d,"taskType":"CLEANING","checkoutTime":"2026-11-30T11:00:00","scheduledAt":"2026-11-30T12:00:00"}
								""".formatted(otherRoomId)))
				.andExpect(status().isOk());
		assertThat(housekeepingTaskService.getList(0).content())
				.anyMatch(task -> task.roomId().equals(otherRoomId));
	}

	private MockHttpSession sessionOf(UserRole role) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", role));
		return session;
	}

	private Long createRoom() {
		return roomService.create(new RoomCreateRequest("ROLE-201", "싱글", new BigDecimal("50000.00"), 1)).id();
	}

	private Long createTask(Long roomId) {
		roomService.changeStatus(roomId, new RoomStatusChangeRequest(
				RoomStatus.VACANT, RoomStatus.CLEANING_NEEDED, "체크아웃"), 1L);
		return housekeepingTaskService.create(new HousekeepingTaskCreateRequest(
				roomId, null, LocalDateTime.of(2026, 11, 30, 11, 0), null, null,
				LocalDateTime.of(2026, 11, 30, 12, 0))).id();
	}
}

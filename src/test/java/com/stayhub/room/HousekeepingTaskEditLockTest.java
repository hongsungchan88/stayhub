package com.stayhub.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import com.stayhub.common.BusinessException;
import com.stayhub.common.PropertyScope;
import com.stayhub.room.dto.HousekeepingTaskCreateRequest;
import com.stayhub.room.dto.HousekeepingTaskResponse;
import com.stayhub.room.dto.HousekeepingTaskStatusChangeRequest;
import com.stayhub.room.dto.HousekeepingTaskUpdateRequest;
import com.stayhub.room.entity.HousekeepingTaskStatus;
import com.stayhub.room.entity.HousekeepingTaskType;
import com.stayhub.room.entity.Room;
import com.stayhub.room.repository.RoomRepository;
import com.stayhub.room.service.HousekeepingTaskService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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
 * 청소/점검 작업 수정 제한 테스트 (ROM-003, 총괄 결정 2026-12-11).
 *
 * <p>배정됨(SCHEDULED) 상태의 작업만 고칠 수 있고, 진행 중·완료 작업은 서버가 수정을 반려합니다.
 * 점검 작업은 상태를 바꿔도 객실 상태가 바뀌지 않아서, 객실 상태를 맞추지 않고 진행 중·완료 작업을 만듭니다.
 * {@code @Transactional}이라 테스트가 끝나면 넣은 객실·작업이 전부 되돌려집니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HousekeepingTaskEditLockTest {

	private static final String TASK_LOCKED = "배정됨 상태의 작업만 수정할 수 있습니다.";
	private static final LocalDateTime CHECKOUT_TIME = LocalDateTime.of(2026, 12, 11, 11, 0);
	private static final LocalDateTime SCHEDULED_AT = LocalDateTime.of(2026, 12, 11, 12, 0);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private HousekeepingTaskService housekeepingTaskService;

	@Autowired
	private RoomRepository roomRepository;

	private Long roomId;

	@BeforeEach
	void setUp() {
		roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, "EDITLOCK-101", "STANDARD", new BigDecimal("100000.00"), 2)).getId();
	}

	@Test
	@DisplayName("배정됨 상태의 작업은 수정된다")
	void scheduledTaskCanBeUpdated() {
		Long taskId = saveTaskIn(HousekeepingTaskStatus.SCHEDULED);

		HousekeepingTaskResponse updated = housekeepingTaskService.update(taskId, update(SCHEDULED_AT.plusHours(1)));

		assertThat(updated.scheduledAt()).isEqualTo(SCHEDULED_AT.plusHours(1));
	}

	@ParameterizedTest(name = "{0} 상태면 반려")
	@EnumSource(value = HousekeepingTaskStatus.class, names = "SCHEDULED", mode = EnumSource.Mode.EXCLUDE)
	@DisplayName("진행 중·완료 작업은 수정이 반려되고 배정 일시는 그대로다")
	void startedTaskRejected(HousekeepingTaskStatus taskStatus) {
		Long taskId = saveTaskIn(taskStatus);

		assertThatThrownBy(() -> housekeepingTaskService.update(taskId, update(SCHEDULED_AT.plusHours(1))))
				.isInstanceOf(BusinessException.class)
				.hasMessage(TASK_LOCKED);

		assertThat(housekeepingTaskService.getDetail(taskId).scheduledAt()).isEqualTo(SCHEDULED_AT);
	}

	@Test
	@DisplayName("API: 진행 중인 작업을 재배정하면 400과 반려 사유")
	void inProgressTaskIs400() throws Exception {
		Long taskId = saveTaskIn(HousekeepingTaskStatus.IN_PROGRESS);

		mockMvc.perform(put("/api/housekeeping-tasks/{id}", taskId).session(hostSession())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"roomId\":" + roomId + ",\"taskType\":\"INSPECTION\",\"checkoutTime\":\"2026-12-11T11:00:00\""
								+ ",\"isReassigned\":true,\"scheduledAt\":\"2026-12-11T13:00:00\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(TASK_LOCKED));
	}

	/** 점검 작업을 등록하고, {@code taskStatus}까지 배정됨 → 진행 중 → 완료 순서로 상태를 바꿔 작업 ID를 돌려줍니다. */
	private Long saveTaskIn(HousekeepingTaskStatus taskStatus) {
		Long taskId = housekeepingTaskService.create(new HousekeepingTaskCreateRequest(
				roomId, HousekeepingTaskType.INSPECTION, CHECKOUT_TIME, null, null, SCHEDULED_AT)).id();
		if (taskStatus != HousekeepingTaskStatus.SCHEDULED) {
			housekeepingTaskService.changeStatus(taskId, new HousekeepingTaskStatusChangeRequest(HousekeepingTaskStatus.IN_PROGRESS), 42L);
		}
		if (taskStatus == HousekeepingTaskStatus.COMPLETED) {
			housekeepingTaskService.changeStatus(taskId, new HousekeepingTaskStatusChangeRequest(HousekeepingTaskStatus.COMPLETED), 42L);
		}
		return taskId;
	}

	private HousekeepingTaskUpdateRequest update(LocalDateTime scheduledAt) {
		return new HousekeepingTaskUpdateRequest(roomId, HousekeepingTaskType.INSPECTION, CHECKOUT_TIME, null, true, scheduledAt);
	}

	private MockHttpSession hostSession() {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", UserRole.HOST));
		return session;
	}
}

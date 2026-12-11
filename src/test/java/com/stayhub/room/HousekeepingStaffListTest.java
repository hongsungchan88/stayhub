package com.stayhub.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.User;
import com.stayhub.account.entity.UserRole;
import com.stayhub.account.repository.UserRepository;
import com.stayhub.room.dto.HousekeepingStaffResponse;
import com.stayhub.room.service.HousekeepingTaskService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 청소 담당 목록 테스트 (ROM-003, 총괄 결정 2026-12-10).
 *
 * <p>청소 스케줄에서 담당을 이름으로 고르는 데 쓰는 목록입니다. 배정할 수 있는 계정(삭제되지 않은 청소 담당)만 이름순으로 나와야 합니다.
 * 로컬 DB에 다른 계정이 있을 수 있어서, 이 테스트가 만든 계정만 골라 확인합니다.
 * {@code @Transactional}이라 테스트가 끝나면 만든 계정이 되돌려집니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HousekeepingStaffListTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private HousekeepingTaskService housekeepingTaskService;

	@Autowired
	private UserRepository userRepository;

	private User cleaningB;
	private User cleaningA;
	private User front;
	private User deletedCleaning;

	@BeforeEach
	void setUp() {
		cleaningB = saveUser("hkstaff01", "청소테스트나", UserRole.CLEANING);
		cleaningA = saveUser("hkstaff02", "청소테스트가", UserRole.CLEANING);
		front = saveUser("hkstaff03", "프런트테스트", UserRole.FRONT);
		deletedCleaning = saveUser("hkstaff04", "청소테스트다", UserRole.CLEANING);
		deletedCleaning.delete();
		userRepository.flush();
	}

	@Test
	@DisplayName("삭제되지 않은 청소 담당만 이름순으로 나온다")
	void onlyActiveCleaningStaffByName() {
		List<HousekeepingStaffResponse> staff = housekeepingTaskService.getAssignableStaff();
		List<Long> ids = staff.stream().map(HousekeepingStaffResponse::id).toList();

		assertThat(ids).contains(cleaningA.getId(), cleaningB.getId());
		assertThat(ids.indexOf(cleaningA.getId())).isLessThan(ids.indexOf(cleaningB.getId()));
		assertThat(ids).doesNotContain(front.getId(), deletedCleaning.getId());
		assertThat(staff).filteredOn(s -> s.id().equals(cleaningA.getId()))
				.containsExactly(new HousekeepingStaffResponse(cleaningA.getId(), "청소테스트가"));
	}

	@ParameterizedTest(name = "{0} 역할이면 {1}")
	@CsvSource({
			"HOST,     200",
			"FRONT,    200",
			"CLEANING, 200",
			"STAFF,    403",
	})
	@DisplayName("API: 청소 스케줄을 쓰는 역할(호스트·프런트·청소 담당)만 부를 수 있다")
	void apiByRole(UserRole role, int expectedStatus) throws Exception {
		var result = mockMvc.perform(get("/api/housekeeping-tasks/staff").session(sessionOf(role)))
				.andExpect(status().is(expectedStatus));
		if (expectedStatus == 200) {
			result.andExpect(jsonPath("$.data[?(@.id == %d)].name".formatted(cleaningA.getId())).value("청소테스트가"))
					.andExpect(jsonPath("$.data[?(@.id == %d)]".formatted(front.getId())).isEmpty());
		} else {
			result.andExpect(jsonPath("$.message").value("권한이 없습니다."));
		}
	}

	@Test
	@DisplayName("API: 로그인 없이 부르면 401")
	void withoutLoginIs401() throws Exception {
		mockMvc.perform(get("/api/housekeeping-tasks/staff"))
				.andExpect(status().isUnauthorized());
	}

	private User saveUser(String loginId, String name, UserRole role) {
		return userRepository.save(User.create(
				loginId, "encoded-password", name, "010-0000-0000", loginId + "@test.com", role));
	}

	private MockHttpSession sessionOf(UserRole role) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(42L, "tester", "테스터", role));
		return session;
	}
}

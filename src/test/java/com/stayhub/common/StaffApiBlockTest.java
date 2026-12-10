package com.stayhub.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stayhub.account.dto.LoginUser;
import com.stayhub.account.entity.UserRole;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리 스태프(STAFF)는 통계·로그인 관련 API 만 부를 수 있는지 (정책 E13).
 *
 * <p>회원가입한 계정이 STAFF 라서, {@link LoginCheckInterceptor} 한 곳에서 나머지 API 를 막습니다.
 * 로그인은 AdminPageTest 처럼 세션에 {@link LoginUser} 를 직접 넣습니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StaffApiBlockTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	@DisplayName("STAFF 가 통계·로그인 외 API 를 부르면 403 \"권한이 없습니다.\"")
	void staffIsForbidden() throws Exception {
		for (String url : new String[] {"/api/guidebooks", "/api/reservations"}) {
			mockMvc.perform(get(url).session(sessionOf(UserRole.STAFF)))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.success").value(false))
					.andExpect(jsonPath("$.message").value("권한이 없습니다."));
		}
	}

	@Test
	@DisplayName("STAFF 도 통계 조회와 로그아웃은 된다")
	void staffCanUseStatisticsAndAuth() throws Exception {
		String today = LocalDate.now().toString();
		mockMvc.perform(get("/api/statistics/occupancy").param("from", today).param("to", today)
						.session(sessionOf(UserRole.STAFF)))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/auth/logout").session(sessionOf(UserRole.STAFF)))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("다른 역할은 그대로 — HOST 는 가이드북 조회 200")
	void hostIsNotAffected() throws Exception {
		mockMvc.perform(get("/api/guidebooks").session(sessionOf(UserRole.HOST)))
				.andExpect(status().isOk());
	}

	private MockHttpSession sessionOf(UserRole role) {
		MockHttpSession session = new MockHttpSession();
		session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(1L, "tester", "테스트사용자", role));
		return session;
	}
}

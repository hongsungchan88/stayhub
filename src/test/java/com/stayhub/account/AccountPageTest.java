package com.stayhub.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 로그인 전 계정 화면 테스트 — 회원가입 SCR-ACC-02, 비밀번호 찾기 SCR-ACC-03.
 *
 * <p><b>이 파일이 하는 일</b>
 * <br>로그인 없이 화면이 열리는지, 회원가입 화면에 필요한 칸과 꺼진 [가입하기] 버튼이 있는지,
 * 비밀번호 찾기 화면에서 주소에 token 이 있고 없음에 따라 알맞은 폼이 나오는지,
 * 로그인 화면에 [회원가입]·[비밀번호 찾기] 링크가 있는지(화면 흐름도 FLW-01) 확인합니다.
 * API 동작은 SignupServiceTest·PasswordResetServiceTest 가 확인합니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountPageTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	@DisplayName("로그인 없이 /signup 은 200, 가입 칸이 다 있고 [가입하기] 는 꺼진 채로 시작한다")
	void signupPageWithoutLogin() throws Exception {
		mockMvc.perform(get("/signup"))
				.andExpect(status().isOk())
				.andExpect(view().name("signup"))
				.andExpect(content().string(Matchers.containsString("name=\"loginId\"")))
				.andExpect(content().string(Matchers.containsString("name=\"email\"")))
				.andExpect(content().string(Matchers.containsString("name=\"code\"")))
				.andExpect(content().string(Matchers.containsString("name=\"name\"")))
				.andExpect(content().string(Matchers.containsString("name=\"phoneNumber\"")))
				.andExpect(content().string(Matchers.containsString("name=\"password\"")))
				.andExpect(content().string(Matchers.containsString("id=\"passwordConfirm\"")))
				.andExpect(content().string(Matchers.containsString("id=\"signupButton\" disabled")));
	}

	@Test
	@DisplayName("로그인 없이 /password-reset 은 200, 아이디 또는 이메일 입력 폼만 보인다")
	void requestFormWithoutToken() throws Exception {
		mockMvc.perform(get("/password-reset"))
				.andExpect(status().isOk())
				.andExpect(view().name("password-reset"))
				.andExpect(content().string(Matchers.containsString("name=\"loginIdOrEmail\"")))
				.andExpect(content().string(Matchers.not(Matchers.containsString("name=\"newPassword\""))));
	}

	@Test
	@DisplayName("재설정 링크(?token=...)로 들어오면 새 비밀번호 폼만 보인다")
	void confirmFormWithToken() throws Exception {
		mockMvc.perform(get("/password-reset").param("token", "any-token"))
				.andExpect(status().isOk())
				.andExpect(content().string(Matchers.containsString("name=\"newPassword\"")))
				.andExpect(content().string(Matchers.containsString("id=\"newPasswordConfirm\"")))
				.andExpect(content().string(Matchers.not(Matchers.containsString("name=\"loginIdOrEmail\""))));
	}

	@Test
	@DisplayName("로그인 화면에 [회원가입]·[비밀번호 찾기] 링크가 있다 (FLW-01)")
	void loginPageLinksToSignupAndPasswordReset() throws Exception {
		mockMvc.perform(get("/login"))
				.andExpect(status().isOk())
				.andExpect(content().string(Matchers.containsString("href=\"/signup\"")))
				.andExpect(content().string(Matchers.containsString("href=\"/password-reset\"")));
	}
}

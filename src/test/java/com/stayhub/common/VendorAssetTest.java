package com.stayhub.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 화면 라이브러리를 저장소 안({@code static/vendor})에서 불러오는지 확인합니다.
 *
 * <p>인터넷 없이도 화면이 떠야 하므로 템플릿에 CDN 주소가 다시 들어오면 실패합니다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class VendorAssetTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	@DisplayName("templates 아래 html 에 cdn.jsdelivr.net 이 없다")
	void templatesDoNotUseCdn() throws Exception {
		try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
			List<Path> usingCdn = files
					.filter(path -> path.toString().endsWith(".html"))
					.filter(VendorAssetTest::containsCdn)
					.toList();
			assertThat(usingCdn).isEmpty();
		}
	}

	@ParameterizedTest(name = "로그인 없이 GET {0} 은 200")
	@ValueSource(strings = {
			"/vendor/admin-lte/3.2.0/dist/css/adminlte.min.css",
			"/vendor/jquery/3.6.0/dist/jquery.min.js",
			"/vendor/chart.js/2.9.4/dist/Chart.min.js",
			"/vendor/fontawesome-free/5.15.4/css/all.min.css",
			"/vendor/fontawesome-free/5.15.4/webfonts/fa-solid-900.woff2"
	})
	void vendorFileIsOpenWithoutLogin(String url) throws Exception {
		mockMvc.perform(get(url)).andExpect(status().isOk());
	}

	private static boolean containsCdn(Path path) {
		try {
			return Files.readString(path).contains("cdn.jsdelivr.net");
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}
}

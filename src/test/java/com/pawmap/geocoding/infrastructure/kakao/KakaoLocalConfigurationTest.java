package com.pawmap.geocoding.infrastructure.kakao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

import com.pawmap.geocoding.application.LocationSearcher;

class KakaoLocalConfigurationTest {

	private final RestClient.Builder bootBuilder = mock(RestClient.Builder.class);

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
				HttpMessageConvertersAutoConfiguration.class))
		.withUserConfiguration(KakaoLocalConfiguration.class)
		.withBean(RestClient.Builder.class, () -> bootBuilder)
		.withPropertyValues("pawmap.kakao.base-url=https://kakao.test", "pawmap.kakao.rest-api-key=top-secret");

	@Test
	void LocationSearcher_빈이_생기고_Boot의_RestClient_Builder_빈을_쓰지_않는다() {
		runner.run(context -> {
			assertThat(context).hasSingleBean(LocationSearcher.class);
			assertThat(context.getBean(LocationSearcher.class).isAvailable()).isTrue();
			verifyNoInteractions(bootBuilder);
		});
	}

	@Test
	void 설정_toString에_키가_없다() {
		runner.run(context -> {
			KakaoLocalProperties properties = context.getBean(KakaoLocalProperties.class);
			assertThat(properties.toString()).doesNotContain("top-secret").contains("https://kakao.test");
			assertThat(properties.restApiKey()).isEqualTo("top-secret");
		});
	}

}

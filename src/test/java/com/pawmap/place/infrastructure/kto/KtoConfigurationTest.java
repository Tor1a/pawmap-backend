package com.pawmap.place.infrastructure.kto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

class KtoConfigurationTest {

	@Test
	void toString은_서비스키를_가린다() {
		String text = new KtoProperties("secret", "https://api.test").toString();

		assertThat(text).doesNotContain("secret").contains("https://api.test");
	}

	@Test
	void Boot의_RestClient_Builder_빈을_쓰지_않고_import_설정이_있어도_바인딩된다() {
		RestClient.Builder bootBuilder = mock(RestClient.Builder.class);
		new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
					HttpMessageConvertersAutoConfiguration.class))
			.withUserConfiguration(KtoConfiguration.class)
			.withBean(RestClient.Builder.class, () -> bootBuilder)
			.withPropertyValues("pawmap.kto.service-key=k", "pawmap.kto.base-url=https://api.test",
					"pawmap.kto.import.enabled=true", "pawmap.kto.import.cron=0 30 4 * * *")
			.run(context -> {
				assertThat(context).hasSingleBean(KtoApiClient.class);
				assertThat(context.getBean(KtoProperties.class).baseUrl()).isEqualTo("https://api.test");
				verifyNoInteractions(bootBuilder);
			});
	}
}

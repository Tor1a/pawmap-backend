package com.pawmap.place.infrastructure.mfds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

class MfdsConfigurationTest {

	@Test
	void toStringHidesKey() {
		String text = new MfdsProperties("secret", "https://api.test", "https://list.test", Duration.ofMinutes(40), 90)
				.toString();

		assertThat(text).doesNotContain("secret").contains("https://api.test");
	}

	@Test
	void doesNotUseBootRestClientBuilderAndBindsImportSettings() {
		RestClient.Builder bootBuilder = mock(RestClient.Builder.class);
		new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
					HttpMessageConvertersAutoConfiguration.class))
			.withUserConfiguration(MfdsConfiguration.class)
			.withBean(RestClient.Builder.class, () -> bootBuilder)
			.withPropertyValues("pawmap.mfds.api-key=k", "pawmap.mfds.base-url=https://api.test",
					"pawmap.mfds.list-url=https://list.test", "pawmap.mfds.lookup-budget=PT40M", "pawmap.mfds.lookups-per-run=90",
					"pawmap.mfds.import.enabled=true", "pawmap.mfds.import.cron=0 0 5 * * *")
			.run(context -> {
				assertThat(context).hasSingleBean(MfdsListClient.class).hasSingleBean(MfdsBusinessClient.class);
				assertThat(context.getBean(MfdsProperties.class).lookupBudget()).isEqualTo(Duration.ofMinutes(40));
				assertThat(context.getBean(MfdsProperties.class).lookupsPerRun()).isEqualTo(90);
				verifyNoInteractions(bootBuilder);
			});
	}
}

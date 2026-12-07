package com.pawmap.place.infrastructure.kcisa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KcisaConfigurationTest {

	private final RestClient.Builder bootBuilder = mock(RestClient.Builder.class);

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
				HttpMessageConvertersAutoConfiguration.class))
		.withUserConfiguration(KcisaConfiguration.class)
		.withBean(RestClient.Builder.class, () -> bootBuilder)
		.withPropertyValues("pawmap.kcisa.base-url=https://api.test", "pawmap.kcisa.path=/api/x",
				"pawmap.kcisa.page-size=2");

	@Test
	void Boot의_RestClient_Builder_빈을_쓰지_않는다() {
		runner.run(context -> {
			assertThat(context).hasSingleBean(KcisaApiClient.class);
			verifyNoInteractions(bootBuilder);
		});
	}

	@Test
	void Boot_JSON_변환기로_한글_키_응답을_읽는다() {
		runner.run(context -> {
			List<ClientHttpMessageConvertersCustomizer> customizers = context
				.getBeanProvider(ClientHttpMessageConvertersCustomizer.class)
				.orderedStream()
				.toList();
			assertThat(customizers).isNotEmpty();
			RestClient.Builder builder = KcisaConfiguration.restClientBuilder(customizers);
			MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
			server.expect(queryParam("page", "1"))
				.andRespond(withSuccess("""
						{"page":1,"perPage":2,"totalCount":1,"currentCount":1,"matchCount":1,
						 "data":[{"시설명":"남이섬","카테고리3":"여행지","최종작성일":"2025-03-24","모르는키":"x"}]}
						""", MediaType.APPLICATION_JSON));

			List<KcisaFacilityRow> rows = new KcisaApiClient(builder, new KcisaProperties("k", "https://api.test",
					"/api/x", 2)).fetchAll();

			assertThat(rows).singleElement().satisfies(row -> {
				assertThat(row.name()).isEqualTo("남이섬");
				assertThat(row.category()).isEqualTo("여행지");
				assertThat(row.writtenOn()).isEqualTo("2025-03-24");
			});
			server.verify();
		});
	}

}

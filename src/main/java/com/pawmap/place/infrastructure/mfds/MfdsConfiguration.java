package com.pawmap.place.infrastructure.mfds;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.boot.restclient.autoconfigure.HttpMessageConvertersRestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * I1200 요청 URL 경로에 인증키가 들어가므로 Boot의 RestClient.Builder 빈(관측 태그에 URI 노출)을 쓰지 않고 새로 만든다.
 */
@Configuration
@EnableConfigurationProperties(MfdsProperties.class)
class MfdsConfiguration {

	@Bean
	MfdsListClient mfdsListClient(ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers,
			MfdsProperties properties) {
		return new MfdsListClient(builder(converterCustomizers), properties);
	}

	@Bean
	MfdsBusinessClient mfdsBusinessClient(ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers,
			MfdsProperties properties) {
		return new MfdsBusinessClient(builder(converterCustomizers), properties);
	}

	private static RestClient.Builder builder(ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(10));
		factory.setReadTimeout(Duration.ofSeconds(60));
		return restClientBuilder(converterCustomizers.orderedStream().toList()).requestFactory(factory);
	}

	/** JSON 변환기만 Boot 설정(Jackson 3 JsonMapper)을 그대로 쓴다. */
	static RestClient.Builder restClientBuilder(List<ClientHttpMessageConvertersCustomizer> converterCustomizers) {
		RestClient.Builder builder = RestClient.builder();
		new HttpMessageConvertersRestClientCustomizer(converterCustomizers).customize(builder);
		return builder;
	}
}

package com.pawmap.geocoding.infrastructure.kakao;

import java.time.Duration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.boot.restclient.autoconfigure.HttpMessageConvertersRestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(KakaoLocalProperties.class)
class KakaoLocalConfiguration {

	@Bean
	KakaoLocalLocationSearcher kakaoLocalLocationSearcher(
			ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers,
			KakaoLocalProperties properties) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(2));
		factory.setReadTimeout(Duration.ofSeconds(3));
		// 요청 헤더에 인증키가 들어가므로 Boot의 RestClient.Builder 빈(관측)을 쓰지 않고 새로 만든다.
		// JSON 변환기만 Boot 설정(Jackson 3 JsonMapper)을 그대로 쓴다.
		RestClient.Builder builder = RestClient.builder().requestFactory(factory);
		new HttpMessageConvertersRestClientCustomizer(converterCustomizers.orderedStream().toList())
			.customize(builder);
		return new KakaoLocalLocationSearcher(builder, properties);
	}
}

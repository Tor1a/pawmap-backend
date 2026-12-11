package com.pawmap.member.infrastructure;

import java.time.Duration;
import java.util.List;

import com.pawmap.member.application.RedirectUriPolicy;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.boot.restclient.autoconfigure.HttpMessageConvertersRestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class OAuthClientConfiguration {

	@Bean
	KakaoOAuthClient kakaoOAuthClient(ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers,
			AuthProperties properties) {
		return new KakaoOAuthClient(restClientBuilder(converterCustomizers.orderedStream().toList()),
				properties.kakao());
	}

	@Bean
	NaverOAuthClient naverOAuthClient(ObjectProvider<ClientHttpMessageConvertersCustomizer> converterCustomizers,
			AuthProperties properties) {
		return new NaverOAuthClient(restClientBuilder(converterCustomizers.orderedStream().toList()),
				properties.naver());
	}

	@Bean
	RedirectUriPolicy redirectUriPolicy(AuthProperties properties) {
		List<String> allowed = properties.allowedRedirectUris();
		return allowed::contains;
	}

	/**
	 * 요청에 인가 코드·시크릿이 들어가므로 Boot의 RestClient.Builder 빈(관측: URI 태그)을 쓰지 않고 새로 만든다.
	 */
	static RestClient.Builder restClientBuilder(List<ClientHttpMessageConvertersCustomizer> converterCustomizers) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(10));
		RestClient.Builder builder = RestClient.builder().requestFactory(factory);
		new HttpMessageConvertersRestClientCustomizer(converterCustomizers).customize(builder);
		return builder;
	}

}

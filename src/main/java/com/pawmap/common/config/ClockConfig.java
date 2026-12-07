package com.pawmap.common.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각을 주입받아 쓰게 한다. 테스트에서 시각을 바꿀 수 있도록 {@code Instant.now()} 를 직접 부르지 않는다.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

	@Bean
	Clock systemClock() {
		return Clock.systemUTC();
	}

}

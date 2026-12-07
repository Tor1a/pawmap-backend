package com.pawmap.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 스케줄링을 켠다. 특정 기능의 설정에 의존하지 않는다. 기능별 스케줄을 끄는 조건은 각 스케줄러 빈에 둔다.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfig {

}

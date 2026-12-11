package com.pawmap.place.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import com.pawmap.TestcontainersConfiguration;
import com.pawmap.place.application.KakaoPlaceLinkService;

/**
 * 실제 컨텍스트에서 스케줄링이 켜진 채로 기동되는지 확인한다 (TaskExecutor 후보가 둘 이상이어도 기동 가능해야 한다).
 * service-key 가 비어 있어(build.gradle) 실제 API 는 호출되지 않는다.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "pawmap.kcisa.import.enabled=true", "pawmap.kto.import.enabled=true",
		"pawmap.mfds.import.enabled=true" })
class PlaceImportWiringIntegrationTest {

	@Autowired
	ApplicationContext context;

	@Test
	void 가져오기가_켜진_실제_컨텍스트가_기동된다() {
		assertThat(context.getBeansOfType(PlaceImportScheduler.class)).hasSize(1);
		assertThat(context.getBeansOfType(PlaceImportStartupListener.class)).hasSize(1);
	}

	@Test
	void 카카오_키가_없으면_장소_연결을_건너뛴다() {
		assertThat(context.getBean(KakaoPlaceLinkService.class).linkUnchecked().skipped()).isTrue();
	}

}

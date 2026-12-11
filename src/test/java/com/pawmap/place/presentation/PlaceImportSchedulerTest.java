package com.pawmap.place.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.support.CronExpression;

import com.pawmap.common.config.SchedulingConfig;
import com.pawmap.place.application.KakaoPlaceLinkService;
import com.pawmap.place.application.PlaceImportService;

class PlaceImportSchedulerTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(SchedulingConfig.class, PlaceImportScheduler.class, PlaceImportStartupListener.class)
		.withBean(PlaceImportService.class, () -> mock(PlaceImportService.class))
		.withBean(KakaoPlaceLinkService.class, () -> mock(KakaoPlaceLinkService.class))
		.withBean("applicationTaskExecutor", TaskExecutor.class, SyncTaskExecutor::new)
		.withPropertyValues("pawmap.kcisa.import.enabled=true", "pawmap.kcisa.import.cron=0 0 4 * * MON",
				"pawmap.kto.import.enabled=true", "pawmap.kto.import.cron=0 30 4 * * *",
				"pawmap.mfds.import.enabled=true", "pawmap.mfds.import.cron=0 5 * * * *");

	@Test
	void 켜고_끄는_것과_무관하게_스케줄러와_기동_리스너가_등록된다() {
		runner.withPropertyValues("pawmap.kcisa.import.enabled=false", "pawmap.kto.import.enabled=false",
				"pawmap.mfds.import.enabled=false")
			.run(context -> {
				assertThat(context).hasSingleBean(PlaceImportScheduler.class);
				assertThat(context).hasSingleBean(PlaceImportStartupListener.class);
			});
	}

	@Test
	void 스케줄러는_KCISA를_가져온_뒤_카카오_장소를_연결한다() {
		runner.run(context -> {
			PlaceImportService importService = context.getBean(PlaceImportService.class);
			KakaoPlaceLinkService linkService = context.getBean(KakaoPlaceLinkService.class);

			context.getBean(PlaceImportScheduler.class).importKcisa();

			InOrder order = inOrder(importService, linkService);
			order.verify(importService).runScheduledKcisaImport();
			order.verify(linkService).linkUnchecked();
		});
	}

	@Test
	void 스케줄러는_KTO를_가져온_뒤_카카오_장소를_연결한다() {
		runner.run(context -> {
			PlaceImportService importService = context.getBean(PlaceImportService.class);
			KakaoPlaceLinkService linkService = context.getBean(KakaoPlaceLinkService.class);

			context.getBean(PlaceImportScheduler.class).importKto();

			InOrder order = inOrder(importService, linkService);
			order.verify(importService).runScheduledKtoImport();
			order.verify(linkService).linkUnchecked();
		});
	}

	@Test
	void 스케줄러는_MFDS를_가져온_뒤_카카오_장소를_연결한다() {
		runner.run(context -> {
			PlaceImportService importService = context.getBean(PlaceImportService.class);
			KakaoPlaceLinkService linkService = context.getBean(KakaoPlaceLinkService.class);

			context.getBean(PlaceImportScheduler.class).importMfds();

			InOrder order = inOrder(importService, linkService);
			order.verify(importService).runScheduledMfdsImport();
			order.verify(linkService).linkUnchecked();
		});
	}

	@Test
	void 기동_리스너는_MFDS만_켜져_있으면_MFDS만_실행한다() {
		PlaceImportService service = mock(PlaceImportService.class);
		KakaoPlaceLinkService linkService = mock(KakaoPlaceLinkService.class);

		new PlaceImportStartupListener(service, linkService, new SyncTaskExecutor(), false, false, true)
			.onApplicationReady();

		verify(service, never()).runInitialKcisaImportIfNoEvidence();
		verify(service, never()).runInitialKtoImportIfNoEvidence();
		verify(service).runInitialMfdsImportIfNoEvidence();
		verify(linkService).linkUnchecked();
	}

	@Test
	void 꺼진_출처의_스케줄은_아무것도_하지_않는다() {
		runner.withPropertyValues("pawmap.kcisa.import.enabled=false", "pawmap.kto.import.enabled=false",
				"pawmap.mfds.import.enabled=false")
			.run(context -> {
				PlaceImportService importService = context.getBean(PlaceImportService.class);
				KakaoPlaceLinkService linkService = context.getBean(KakaoPlaceLinkService.class);

				context.getBean(PlaceImportScheduler.class).importKcisa();
				context.getBean(PlaceImportScheduler.class).importKto();
				context.getBean(PlaceImportScheduler.class).importMfds();

				verifyNoInteractions(importService, linkService);
			});
	}

	@Test
	void 스케줄러는_가져오기가_실패해도_연결하고_예외를_던지지_않는다() {
		PlaceImportService importService = mock(PlaceImportService.class);
		KakaoPlaceLinkService linkService = mock(KakaoPlaceLinkService.class);
		when(importService.runScheduledImport(any())).thenThrow(new IllegalStateException("boom"));
		when(linkService.linkUnchecked()).thenThrow(new IllegalStateException("boom"));
		PlaceImportScheduler scheduler = new PlaceImportScheduler(importService, linkService, true, true, true);

		scheduler.importKcisa();
		scheduler.importKto();
		scheduler.importMfds();

		verify(linkService, times(3)).linkUnchecked();
	}

	@Test
	void 기동_리스너는_KCISA_KTO_MFDS_연결_순서로_실행한다() {
		runner.run(context -> {
			PlaceImportService importService = context.getBean(PlaceImportService.class);
			KakaoPlaceLinkService linkService = context.getBean(KakaoPlaceLinkService.class);

			context.getBean(PlaceImportStartupListener.class).onApplicationReady();

			InOrder order = inOrder(importService, linkService);
			order.verify(importService).runInitialKcisaImportIfNoEvidence();
			order.verify(importService).runInitialKtoImportIfNoEvidence();
			order.verify(importService).runInitialMfdsImportIfNoEvidence();
			order.verify(linkService).linkUnchecked();
		});
	}

	@Test
	void 기동_리스너는_KCISA가_실패해도_KTO와_연결을_실행한다() {
		PlaceImportService service = mock(PlaceImportService.class);
		KakaoPlaceLinkService linkService = mock(KakaoPlaceLinkService.class);
		when(service.runInitialKcisaImportIfNoEvidence()).thenThrow(new IllegalStateException("boom"));
		when(linkService.linkUnchecked()).thenThrow(new IllegalStateException("boom"));

		new PlaceImportStartupListener(service, linkService, new SyncTaskExecutor(), true, true, true)
			.onApplicationReady();

		verify(service).runInitialKtoImportIfNoEvidence();
		verify(service).runInitialMfdsImportIfNoEvidence();
		verify(linkService).linkUnchecked();
	}

	@Test
	void 기동_리스너는_모두_꺼져_있으면_아무것도_하지_않는다() {
		PlaceImportService service = mock(PlaceImportService.class);
		KakaoPlaceLinkService linkService = mock(KakaoPlaceLinkService.class);

		new PlaceImportStartupListener(service, linkService, new SyncTaskExecutor(), false, false, false)
			.onApplicationReady();

		verifyNoInteractions(service, linkService);
	}

	@Test
	void 기동_리스너는_켜진_출처만_실행한다() {
		PlaceImportService service = mock(PlaceImportService.class);
		KakaoPlaceLinkService linkService = mock(KakaoPlaceLinkService.class);

		new PlaceImportStartupListener(service, linkService, new SyncTaskExecutor(), false, true, false)
			.onApplicationReady();

		verify(service, never()).runInitialKcisaImportIfNoEvidence();
		verify(service).runInitialKtoImportIfNoEvidence();
		verify(service, never()).runInitialMfdsImportIfNoEvidence();
		verify(linkService).linkUnchecked();
	}

	@Test
	void 기동_리스너는_TaskExecutor가_여럿이어도_applicationTaskExecutor를_쓴다() {
		TaskExecutor application = mock(TaskExecutor.class);
		TaskExecutor scheduler = mock(TaskExecutor.class);
		new ApplicationContextRunner()
			.withUserConfiguration(PlaceImportStartupListener.class)
			.withBean(PlaceImportService.class, () -> mock(PlaceImportService.class))
			.withBean(KakaoPlaceLinkService.class, () -> mock(KakaoPlaceLinkService.class))
			.withBean("applicationTaskExecutor", TaskExecutor.class, () -> application)
			.withBean("taskScheduler", TaskExecutor.class, () -> scheduler)
			.withPropertyValues("pawmap.kcisa.import.enabled=true")
			.run(context -> {
				context.getBean(PlaceImportStartupListener.class).onApplicationReady();
				verify(application).execute(any(Runnable.class));
				verifyNoInteractions(scheduler);
			});
	}

	@Test
	void application_properties의_cron_표현식이_유효하다() throws IOException {
		Properties properties = PropertiesLoaderUtils
			.loadProperties(new EncodedResource(new ClassPathResource("application.properties"), StandardCharsets.UTF_8));

		for (String key : new String[] { "pawmap.kcisa.import.cron", "pawmap.kto.import.cron", "pawmap.mfds.import.cron" }) {
			String cron = properties.getProperty(key);
			assertThat(cron).isNotBlank();
			assertThat(CronExpression.parse(cron)).isNotNull();
		}
	}

}

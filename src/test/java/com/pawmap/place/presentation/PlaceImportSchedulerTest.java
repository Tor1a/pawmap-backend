package com.pawmap.place.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.support.CronExpression;

import com.pawmap.common.config.SchedulingConfig;
import com.pawmap.place.application.PlaceImportService;

class PlaceImportSchedulerTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(SchedulingConfig.class, PlaceImportScheduler.class, PlaceImportStartupListener.class)
		.withBean(PlaceImportService.class, () -> mock(PlaceImportService.class))
		.withBean("applicationTaskExecutor", TaskExecutor.class, SyncTaskExecutor::new)
		.withPropertyValues("pawmap.kcisa.import.enabled=true", "pawmap.kcisa.import.cron=0 0 4 * * MON");

	@Test
	void 기본으로_스케줄러와_기동_리스너가_등록된다() {
		runner.run(context -> {
			assertThat(context).hasSingleBean(PlaceImportScheduler.class);
			assertThat(context).hasSingleBean(PlaceImportStartupListener.class);
		});
	}

	@Test
	void 꺼져_있으면_등록되지_않는다() {
		runner.withPropertyValues("pawmap.kcisa.import.enabled=false").run(context -> {
			assertThat(context).doesNotHaveBean(PlaceImportScheduler.class);
			assertThat(context).doesNotHaveBean(PlaceImportStartupListener.class);
		});
	}

	@Test
	void 스케줄러는_KCISA를_SCHEDULED로_가져온다() {
		runner.run(context -> {
			context.getBean(PlaceImportScheduler.class).importKcisa();
			verify(context.getBean(PlaceImportService.class)).runScheduledKcisaImport();
		});
	}

	@Test
	void 기동_리스너는_빈_DB_가져오기를_요청한다() {
		runner.run(context -> {
			context.getBean(PlaceImportStartupListener.class).onApplicationReady();
			verify(context.getBean(PlaceImportService.class)).runInitialKcisaImportIfEmpty();
		});
	}

	@Test
	void 기동_리스너는_예외를_던지지_않는다() {
		PlaceImportService service = mock(PlaceImportService.class);
		when(service.runInitialKcisaImportIfEmpty()).thenThrow(new IllegalStateException("boom"));
		new PlaceImportStartupListener(service, new SyncTaskExecutor()).onApplicationReady();
		verify(service).runInitialKcisaImportIfEmpty();
	}

	@Test
	void 기동_리스너는_TaskExecutor가_여럿이어도_applicationTaskExecutor를_쓴다() {
		TaskExecutor application = mock(TaskExecutor.class);
		TaskExecutor scheduler = mock(TaskExecutor.class);
		new ApplicationContextRunner()
			.withUserConfiguration(PlaceImportStartupListener.class)
			.withBean(PlaceImportService.class, () -> mock(PlaceImportService.class))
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
		String cron = properties.getProperty("pawmap.kcisa.import.cron");

		assertThat(cron).isNotBlank();
		assertThat(CronExpression.parse(cron)).isNotNull();
	}

	@Test
	void 가져오기를_꺼도_스케줄링_설정은_남는다() {
		runner.withPropertyValues("pawmap.kcisa.import.enabled=false")
			.run(context -> assertThat(context).hasSingleBean(SchedulingConfig.class));
	}

}

package by.bsuir.docflow.docflow_backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** включает выполнение фоновых задач по расписанию. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
package by.bsuir.docflow.docflow_backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** проверяет запуск контекста Spring Boot. */
@SpringBootTest(properties = "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class DocflowBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}

package fr.evalio.backend;

import java.time.Clock;
import java.time.ZoneId;

import fr.evalio.backend.config.EvalioProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("test")
class BackendApplicationTests {

	@Autowired
	private Clock clock;

	@Autowired
	private EvalioProperties evalioProperties;

	@Test
	void contextLoads() {
		assertEquals(ZoneId.of("Europe/Paris"), clock.getZone());
		assertNotNull(evalioProperties.scodoc());
		assertEquals("INFO", evalioProperties.scodoc().dept());
	}

}

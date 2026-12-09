plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	jacoco
}

group = "fr.evalio"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-restclient")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.security:spring-security-cas")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("com.configcat:configcat-java-client:10.1.0")
	// Limitation de débit (VEN-295) : seaux Bucket4j (variante JDK 17+) rangés dans un cache Caffeine qui les expire.
	implementation("com.bucket4j:bucket4j_jdk17-core:8.23.0")
	implementation("com.github.ben-manes.caffeine:caffeine")
	// Documentation OpenAPI (VEN-296). La série 3.x est celle de Spring Boot 4 (Spring Framework 7, Jackson 3) ;
	// la 2.x ne démarre pas. Coupée par défaut, active en dev seulement (voir application*.yml).
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.1")
	implementation("org.flywaydb:flyway-database-postgresql")
	// Bouncy Castle arrive par spring-security-cas -> cas-client-core -> bcpkix 1.84, touchée par CVE-2026-8763
	// (critique) et CVE-2026-13506 (haute), corrigées en 1.85 (VEN-301, scan Trivy). Montée de patch dans la même
	// série 1.x ; à retirer quand cas-client-core la tirera lui-même.
	constraints {
		listOf("bcprov", "bcpkix", "bcutil").forEach {
			implementation("org.bouncycastle:$it-jdk18on:1.87") {
				because("CVE-2026-8763 et CVE-2026-13506 (corrigées en 1.85)")
			}
		}
	}
	compileOnly("org.projectlombok:lombok")
	developmentOnly("org.springframework.boot:spring-boot-docker-compose")
	runtimeOnly("org.postgresql:postgresql")
	runtimeOnly("io.micrometer:micrometer-registry-prometheus")
	annotationProcessor("org.projectlombok:lombok")
	annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.awaitility:awaitility")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testImplementation("org.wiremock.integrations:wiremock-spring-boot:4.4.3")
	testCompileOnly("org.projectlombok:lombok")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor("org.projectlombok:lombok")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// Couverture : rapport HTML/XML après les tests, seuil de 90 % imposé au seul package de calcul des moyennes (VEN-285).
jacoco {
	toolVersion = "0.8.14"
}

tasks.jacocoTestReport {
	dependsOn(tasks.test)
	reports {
		xml.required = true
		html.required = true
	}
}

tasks.jacocoTestCoverageVerification {
	dependsOn(tasks.test)
	violationRules {
		rule {
			element = "PACKAGE"
			includes = listOf("fr.evalio.backend.features.grades.calc")
			limit {
				counter = "INSTRUCTION"
				minimum = "0.90".toBigDecimal()
			}
		}
	}
}

tasks.test {
	finalizedBy(tasks.jacocoTestReport)
}

tasks.check {
	dependsOn(tasks.jacocoTestCoverageVerification)
}

// Profil « dev » par défaut pour bootRun / bootTestRun uniquement (confort local). Il n'est plus défini dans
// application.yml : un JAR ou une image lancés sans profil ne doivent jamais activer le faux login de dev.
// SPRING_PROFILES_ACTIVE ou --args='--spring.profiles.active=...' restent prioritaires.
tasks.withType<org.springframework.boot.gradle.tasks.run.BootRun>().configureEach {
	if (!providers.environmentVariable("SPRING_PROFILES_ACTIVE").isPresent) {
		systemProperty("spring.profiles.active", "dev")
	}
}

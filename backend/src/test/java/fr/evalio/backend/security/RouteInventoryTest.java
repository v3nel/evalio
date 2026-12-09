package fr.evalio.backend.security;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import fr.evalio.backend.security.CoveredRoutes.Presence;
import fr.evalio.backend.security.CoveredRoutes.Route;
import fr.evalio.backend.support.AbstractMeIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garde-fou de l'issue 28 : échoue quand une route {@code /api/**} n'est pas dans {@link CoveredRoutes}, donc pas
 * soumise aux tests d'accès ({@link AccessRulesIT}) ni, pour les données d'étudiant, d'isolation
 * ({@link IsolationIT}).
 *
 * <p>
 * <strong>Pourquoi c'est un garde-fou pour les issues à venir :</strong> les tests d'isolation ne protègent que les
 * routes qu'ils connaissent. Une route ajoutée plus tard (nouvelle ressource, nouveau paramètre d'id) peut oublier de
 * filtrer par {@code studentId} ; sans ce test, rien ne l'obligerait à passer sous les tests A contre B, et la faille
 * ne serait vue qu'en production. Ce test transforme l'oubli en échec de la CI : le développeur doit déclarer la route
 * dans {@link CoveredRoutes} (avec son niveau d'accès), ce qui la fait jouer par {@link AccessRulesIT} et le conduit à
 * écrire son cas d'isolation.
 *
 * <p>
 * Deux inventaires, car une route peut ne pas exister dans le contexte de test :
 * <ul>
 * <li>les routes <em>réellement enregistrées</em> ({@link RequestMappingHandlerMapping}) ;</li>
 * <li>les routes <em>écrites dans le code</em> : analyse des classes {@code @Controller} de l'application, y compris
 * celles qu'une condition écarte du contexte de test (login CAS, faux login de dev).</li>
 * </ul>
 * La déconnexion {@code POST /api/auth/logout} est servie par un filtre de sécurité (aucun contrôleur) : elle est
 * déclarée dans {@link CoveredRoutes} à partir de {@code SecurityConfig.LOGOUT_PATH}.
 *
 * <p>
 * Partage le contexte Spring de {@link AbstractMeIT} (pas de contexte de plus).
 */
class RouteInventoryTest extends AbstractMeIT {

	@Autowired
	private ApplicationContext context;

	@Test
	void everyApiRouteIsCoveredBySecurityTests() {
		Set<String> actual = registeredApiRoutes();
		Set<String> covered = coveredKeys();

		Set<String> uncovered = new TreeSet<>(actual);
		uncovered.removeAll(covered);
		assertThat(uncovered)
			.as("routes /api/** enregistrées mais absentes de CoveredRoutes (donc sans test d'accès ni d'isolation) :"
					+ " déclare-les dans CoveredRoutes.ALL avec leur niveau d'accès")
			.isEmpty();
	}

	@Test
	void everyControllerRouteWrittenInTheCodeIsCovered() {
		Set<String> inCode = apiRoutesWrittenInTheCode();
		Set<String> uncovered = new TreeSet<>(inCode);
		uncovered.removeAll(coveredKeys());
		assertThat(uncovered)
			.as("routes /api/** déclarées par un contrôleur (même conditionnel) et absentes de CoveredRoutes")
			.isEmpty();
	}

	@Test
	void coveredRoutesAreStillDeclared() {
		// L'inverse : une route retirée du code ne doit pas rester dans la liste, qui deviendrait un faux inventaire.
		Set<String> actual = registeredApiRoutes();
		Set<String> inCode = apiRoutesWrittenInTheCode();
		Set<String> stale = new TreeSet<>();
		for (Route route : CoveredRoutes.ALL) {
			boolean found = switch (route.presence()) {
				// Enregistrée dans le contexte de test : visible par l'inventaire réel.
				case MAPPED, TEST_ONLY -> actual.contains(route.key());
				// Contrôleur conditionnel : écrit dans le code, mais absent du contexte de test.
				case CONDITIONAL -> inCode.contains(route.key()) && !actual.contains(route.key());
				// Filtre de sécurité : ni contrôleur ni mapping.
				case FILTER -> !inCode.contains(route.key()) && !actual.contains(route.key());
			};
			if (!found) {
				stale.add(route.key() + " (" + route.presence() + ")");
			}
		}
		assertThat(stale).as("entrées de CoveredRoutes qui ne correspondent plus à une route").isEmpty();
	}

	@Test
	void inventoryIsNotVacuouslyEmpty() {
		// Si le mapping ne rendait rien, les tests ci-dessus passeraient sans rien prouver.
		assertThat(registeredApiRoutes()).contains("GET /api/me", "GET /api/me/ues/{id}", "GET /api/me/export",
				"GET /api/admin/sync/runs/{id}", "POST /api/admin/sync", "GET /api/auth/csrf");
		assertThat(apiRoutesWrittenInTheCode()).contains("GET /api/me", "GET /api/auth/cas/login",
				"GET /api/dev/login", "GET /api/me/search");
		// Les routes des sources de test sont vues par le premier inventaire et pas par le second (code de l'application).
		assertThat(registeredApiRoutes()).contains("GET /api/me/test-principal");
		assertThat(apiRoutesWrittenInTheCode()).doesNotContain("GET /api/me/test-principal");
		assertThat(CoveredRoutes.ALL).filteredOn(r -> r.presence() == Presence.TEST_ONLY).isNotEmpty();
	}

	// --- inventaires -----------------------------------------------------------------------------------------------

	private static Set<String> coveredKeys() {
		Set<String> keys = new TreeSet<>();
		CoveredRoutes.ALL.forEach(r -> keys.add(r.key()));
		return keys;
	}

	/**
	 * Routes réellement enregistrées. Plusieurs beans {@code RequestMappingHandlerMapping} peuvent exister (celui de
	 * Spring MVC, {@code requestMappingHandlerMapping}, et d'éventuels autres) : on prend l'union de tous.
	 */
	private Set<String> registeredApiRoutes() {
		Set<String> routes = new TreeSet<>();
		Map<String, RequestMappingHandlerMapping> mappings = context.getBeansOfType(RequestMappingHandlerMapping.class);
		assertThat(mappings).containsKey("requestMappingHandlerMapping");
		for (RequestMappingHandlerMapping mapping : mappings.values()) {
			for (RequestMappingInfo info : mapping.getHandlerMethods().keySet()) {
				Set<String> methods = new TreeSet<>();
				info.getMethodsCondition().getMethods().forEach(m -> methods.add(m.name()));
				// Aucune méthode déclarée = toutes : « ANY », qui n'est dans aucune liste et fait donc échouer le test.
				if (methods.isEmpty()) {
					methods.add("ANY");
				}
				for (String pattern : info.getPatternValues()) {
					if (pattern.startsWith("/api/") || pattern.equals("/api")) {
						methods.forEach(m -> routes.add(CoveredRoutes.key(m, pattern)));
					}
				}
			}
		}
		return routes;
	}

	/**
	 * Routes écrites dans les contrôleurs de l'application (sources principales, pas celles de test), que le contexte
	 * de test les enregistre ou non : {@code @RequestMapping} de classe + de méthode, par réflexion.
	 */
	private static Set<String> apiRoutesWrittenInTheCode() {
		Set<String> routes = new TreeSet<>();
		String testRoot = String.valueOf(AbstractMeIT.class.getProtectionDomain().getCodeSource().getLocation());
		for (Class<?> type : controllersOfTheApplication()) {
			if (String.valueOf(type.getProtectionDomain().getCodeSource().getLocation()).equals(testRoot)) {
				continue; // contrôleur des sources de test : vu par l'inventaire réel
			}
			RequestMapping typeMapping = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
			String[] prefixes = typeMapping == null || typeMapping.path().length == 0 ? new String[] { "" }
					: typeMapping.path();
			ReflectionUtils.doWithMethods(type, method -> {
				RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
				if (mapping == null) {
					return;
				}
				String[] paths = mapping.path().length == 0 ? new String[] { "" } : mapping.path();
				String[] methods = mapping.method().length == 0 ? new String[] { "ANY" }
						: Arrays.stream(mapping.method()).map(Enum::name).toArray(String[]::new);
				for (String prefix : prefixes) {
					for (String path : paths) {
						String full = prefix + path;
						if (full.startsWith("/api/") || full.equals("/api")) {
							for (String m : methods) {
								routes.add(CoveredRoutes.key(m, full));
							}
						}
					}
				}
			}, method -> !method.isSynthetic() && !method.isBridge());
		}
		return routes;
	}

	/**
	 * Classes {@code @Controller} / {@code @RestController} du package de l'application, lues dans les fichiers
	 * {@code .class} <em>sans</em> évaluer {@code @Profile} ni {@code @ConditionalOn...} (un scanner de composants
	 * Spring les écarterait, et c'est précisément le login CAS et le faux login de dev qu'on veut voir).
	 */
	private static Set<Class<?>> controllersOfTheApplication() {
		Set<Class<?>> controllers = new LinkedHashSet<>();
		PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
		SimpleMetadataReaderFactory readers = new SimpleMetadataReaderFactory(resolver);
		try {
			for (Resource resource : resolver.getResources("classpath*:fr/evalio/backend/**/*.class")) {
				MetadataReader reader = readers.getMetadataReader(resource);
				if (reader.getAnnotationMetadata().isAnnotated(Controller.class.getName())
						&& reader.getClassMetadata().isConcrete()) {
					controllers.add(ClassUtils.forName(reader.getClassMetadata().getClassName(),
							RouteInventoryTest.class.getClassLoader()));
				}
			}
		}
		catch (IOException | ClassNotFoundException ex) {
			throw new IllegalStateException("Inventaire des contrôleurs impossible", ex);
		}
		return controllers;
	}

}

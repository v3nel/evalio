package fr.evalio.backend.features.auth.cas;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;

import fr.evalio.backend.TestcontainersConfiguration;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.features.auth.EvalioPrincipal;
import org.apereo.cas.client.validation.AssertionImpl;
import org.apereo.cas.client.validation.TicketValidationException;
import org.apereo.cas.client.validation.TicketValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Flux CAS complet (login → retour avec ticket → session) avec un faux {@link TicketValidator} : aucun appel au
 * vrai CAS.
 */
@Import({ TestcontainersConfiguration.class, CasLoginIT.WhoAmIController.class })
@SpringBootTest(properties = {
		"evalio.cas.enabled=true",
		"evalio.cas.server-url=" + CasLoginIT.CAS_SERVER_URL,
		"evalio.cas.service-url=" + CasLoginIT.SERVICE_URL
})
// Pas d'impression des échanges MockMvc : elle contiendrait le ticket et fausserait la vérification des logs.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class CasLoginIT {

	static final String CAS_SERVER_URL = "https://cas.example.org/cas";

	static final String SERVICE_URL = "https://evalio.example.org/login/cas";

	private static final String TICKET = "ST-1-c2VjcmV0LXRpY2tldA";

	/** Retour après déconnexion de l'ENT : la racine d'Evalio (même origine que l'URL de service). */
	private static final String ENT_LOGOUT_URL = CAS_SERVER_URL + "/logout?service="
			+ URLEncoder.encode("https://evalio.example.org/", StandardCharsets.UTF_8);

	private static final String CAS_UID = "cmartin";

	/**
	 * Route de test simplement authentifiée : {@code /api/me/**} exige un étudiant lié (voir {@link FirstLoginIT}),
	 * ces tests portent sur la session, pas sur le rattachement.
	 */
	static final String WHOAMI = "/api/test/whoami";

	@MockitoBean
	private TicketValidator ticketValidator;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ApplicationContext context;

	@Autowired
	private CasSessionMappingStorage sessionMappingStorage;

	@Test
	void validTicketOpensSessionAndRedirects(CapturedOutput output) throws Exception {
		when(ticketValidator.validate(eq(TICKET), anyString())).thenReturn(new AssertionImpl(CAS_UID));

		MockHttpSession session = startLogin("/ue/1");
		String before = session.getId();

		mockMvc.perform(callback(TICKET).session(session).with(request -> {
			// Simule le cookie EVALIO_SESSION envoyé par le navigateur.
			request.setRequestedSessionId(before);
			return request;
		}))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl("/ue/1"));

		// Le ticket est validé avec exactement la même URL de service que celle envoyée au CAS.
		verify(ticketValidator).validate(TICKET, SERVICE_URL);
		// Protection contre la fixation : nouvel identifiant de session à la connexion.
		assertThat(session.getId()).isNotEqualTo(before);
		assertThat(session.getAttribute(CasLoginController.REDIRECT_SESSION_KEY)).isNull();

		mockMvc.perform(get(WHOAMI).session(session))
			.andExpect(status().isOk())
			// Principal Evalio : l'id technique du compte, jamais le cas_uid ; aucun étudiant lié ici, donc aucun rôle
			.andExpect(jsonPath("$.name").value(not(CAS_UID)))
			.andExpect(jsonPath("$.casUidHash").value(LogHashes.shortSha256(CAS_UID)))
			// (Spring Security ajoute seulement l'autorité de facteur FACTOR_CAS.)
			.andExpect(jsonPath("$.roles").value(not(hasItem("ROLE_STUDENT"))))
			.andExpect(jsonPath("$.roles").value(not(hasItem("ROLE_ADMIN"))));

		assertThat(output)
			.doesNotContain(TICKET)
			.doesNotContain(CAS_UID)
			.contains("casUidHash=" + LogHashes.shortSha256(CAS_UID));
	}

	@Test
	void invalidTicketRedirectsToErrorPage(CapturedOutput output) throws Exception {
		when(ticketValidator.validate(anyString(), anyString()))
			.thenThrow(new TicketValidationException("Ticket '" + TICKET + "' not recognized"));

		MockHttpSession session = startLogin("/ue/1");

		mockMvc.perform(callback(TICKET).session(session))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl("/connexion?error=cas"));

		mockMvc.perform(get(WHOAMI).session(session))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

		assertThat(output).doesNotContain(TICKET).contains("Échec de connexion CAS");
	}

	@Test
	void loginRedirectsToCasWithExactlyTheEncodedServiceUrl() throws Exception {
		mockMvc.perform(get("/api/auth/cas/login"))
			.andExpect(status().isFound())
			.andExpect(header().string("Location",
					CAS_SERVER_URL + "/login?service=" + URLEncoder.encode(SERVICE_URL, StandardCharsets.UTF_8)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "https://evil.tld", "//evil.tld", "/\\evil.tld" })
	void externalRedirectIsRejected(String redirect) throws Exception {
		mockMvc.perform(get("/api/auth/cas/login").param("redirect", redirect))
			.andExpect(status().isBadRequest())
			.andExpect(header().doesNotExist("Location"))
			.andExpect(jsonPath("$.code").value("INVALID_REDIRECT"));
	}

	@Test
	void callbackWithoutPriorLoginRedirectsToRoot() throws Exception {
		when(ticketValidator.validate(eq(TICKET), anyString())).thenReturn(new AssertionImpl(CAS_UID));

		mockMvc.perform(callback(TICKET))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl("/"));
	}

	@Test
	void singleLogoutFromTheEntClosesTheEvalioSession() throws Exception {
		when(ticketValidator.validate(eq(TICKET), anyString())).thenReturn(new AssertionImpl(CAS_UID));
		MockHttpSession session = startLogin("/");
		mockMvc.perform(callback(TICKET).session(session))
			.andExpect(status().isFound());
		mockMvc.perform(get(WHOAMI).session(session)).andExpect(status().isOk());

		// Requête envoyée par le serveur CAS (serveur à serveur, sans cookie ni jeton CSRF).
		mockMvc.perform(post("/login/cas").param("logoutRequest", logoutRequest(TICKET)))
			.andExpect(status().isOk());

		assertThat(session.isInvalid()).isTrue();
		mockMvc.perform(get(WHOAMI).session(session)).andExpect(status().isUnauthorized());
	}

	@Test
	void localLogoutForgetsTheCasTicketAndGivesTheEntLogoutUrl() throws Exception {
		String ticket = "ST-2-bG9jYWwtbG9nb3V0";
		when(ticketValidator.validate(eq(ticket), anyString())).thenReturn(new AssertionImpl(CAS_UID));
		MockHttpSession session = startLogin("/");
		int before = sessionMappingStorage.size();
		mockMvc.perform(callback(ticket).session(session))
			.andExpect(status().isFound());
		assertThat(sessionMappingStorage.size()).isEqualTo(before + 1);

		mockMvc.perform(post("/api/auth/logout").session(session).with(csrf()))
			.andExpect(status().isNoContent())
			.andExpect(header().string(CasLogoutHandler.LOGOUT_URL_HEADER, ENT_LOGOUT_URL));

		assertThat(session.isInvalid()).isTrue();
		// Pas de fuite : l'entrée ticket → session du Single Logout a été retirée.
		assertThat(sessionMappingStorage.size()).isEqualTo(before);
		assertThat(sessionMappingStorage.removeSessionByMappingId(ticket)).isNull();
		mockMvc.perform(get(WHOAMI).session(session)).andExpect(status().isUnauthorized());
	}

	@Test
	void anonymousLogoutAlsoGivesTheEntLogoutUrl() throws Exception {
		// La session ENT peut survivre à celle d'Evalio (expirée) : le front doit pouvoir la fermer quand même.
		mockMvc.perform(post("/api/auth/logout").with(csrf()))
			.andExpect(status().isNoContent())
			.andExpect(header().string(CasLogoutHandler.LOGOUT_URL_HEADER, ENT_LOGOUT_URL));
	}

	@Test
	void casProviderIsNotAGlobalBeanSoActuatorBasicAuthKeepsWorking() {
		// Un bean AuthenticationProvider désactiverait l'utilisateur en mémoire de Boot utilisé par l'Actuator.
		assertThat(context.getBeanNamesForType(AuthenticationProvider.class)).isEmpty();
		assertThat(context.getBeanNamesForType(UserDetailsService.class)).isNotEmpty();
	}

	private MockHttpSession startLogin(String redirect) throws Exception {
		MockHttpSession session = (MockHttpSession) mockMvc
			.perform(get("/api/auth/cas/login").param("redirect", redirect))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl(CAS_SERVER_URL + "/login?service="
					+ URLEncoder.encode(SERVICE_URL, StandardCharsets.UTF_8)))
			.andReturn()
			.getRequest()
			.getSession(false);
		assertThat(session).isNotNull();
		assertThat(session.getAttribute(CasLoginController.REDIRECT_SESSION_KEY)).isEqualTo(redirect);
		return session;
	}

	/** Retour du CAS : le ticket est dans la query string, comme avec un vrai navigateur. */
	private static MockHttpServletRequestBuilder callback(String ticket) {
		return get(CasLoginConfigurer.CALLBACK_PATH).queryParam("ticket", ticket);
	}

	private static String logoutRequest(String ticket) {
		return """
				<samlp:LogoutRequest xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol" \
				ID="LR-1" Version="2.0" IssueInstant="2026-12-04T10:00:00Z">\
				<saml:NameID xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion">@NOT_USED@</saml:NameID>\
				<samlp:SessionIndex>%s</samlp:SessionIndex></samlp:LogoutRequest>""".formatted(ticket);
	}

	@RestController
	static class WhoAmIController {

		@GetMapping(WHOAMI)
		Me me(Principal principal) {
			Authentication authentication = (Authentication) principal;
			List<String> roles = authentication.getAuthorities()
				.stream()
				.map(GrantedAuthority::getAuthority)
				.toList();
			String casUidHash = (authentication.getPrincipal() instanceof EvalioPrincipal evalio)
					? evalio.casUidHash() : null;
			return new Me(principal.getName(), casUidHash, roles);
		}

		record Me(String name, String casUidHash, List<String> roles) {
		}

	}

}

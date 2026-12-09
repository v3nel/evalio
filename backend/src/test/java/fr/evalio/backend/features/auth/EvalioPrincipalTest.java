package fr.evalio.backend.features.auth;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import java.util.UUID;

import fr.evalio.backend.common.error.ApiException;
import fr.evalio.backend.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvalioPrincipalTest {

	private final UUID userId = UUID.randomUUID();

	private final UUID studentId = UUID.randomUUID();

	@Test
	void studentRoleOnlyWithALinkedStudent() {
		assertThat(roles(EvalioPrincipal.of(userId, studentId, "abcd1234", false))).containsExactly("ROLE_STUDENT");
		assertThat(roles(EvalioPrincipal.of(userId, null, "abcd1234", false))).isEmpty();
		assertThat(roles(EvalioPrincipal.of(userId, null, "abcd1234", true))).containsExactly("ROLE_ADMIN");
		assertThat(roles(EvalioPrincipal.of(userId, studentId, "abcd1234", true)))
			.containsExactly("ROLE_STUDENT", "ROLE_ADMIN");
	}

	@Test
	void hasStudentAndRequireStudentId() {
		EvalioPrincipal linked = EvalioPrincipal.of(userId, studentId, "abcd1234", false);
		EvalioPrincipal unlinked = EvalioPrincipal.of(userId, null, "abcd1234", true);

		assertThat(linked.hasStudent()).isTrue();
		assertThat(linked.requireStudentId()).isEqualTo(studentId);
		assertThat(unlinked.hasStudent()).isFalse();
		assertThat(unlinked.isAdmin()).isTrue();
		assertThatThrownBy(unlinked::requireStudentId)
			.isInstanceOfSatisfying(ApiException.class, ex -> {
				assertThat(ex.errorCode()).isEqualTo(ErrorCode.STUDENT_NOT_FOUND);
				assertThat(ex.status()).isEqualTo(HttpStatus.FORBIDDEN);
			});
	}

	@Test
	void usernameIsTheTechnicalUserId() {
		EvalioPrincipal principal = EvalioPrincipal.of(userId, studentId, "abcd1234", false);

		assertThat(principal.getUsername()).isEqualTo(userId.toString());
		assertThat(principal.getPassword()).isEmpty();
	}

	@Test
	void survivesSessionSerialization() throws Exception {
		EvalioPrincipal principal = EvalioPrincipal.of(userId, studentId, "abcd1234", true);

		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(principal);
		}
		Object copy;
		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			copy = in.readObject();
		}

		assertThat(copy).isInstanceOfSatisfying(EvalioPrincipal.class, p -> {
			assertThat(p.userId()).isEqualTo(userId);
			assertThat(p.studentId()).isEqualTo(studentId);
			assertThat(p.casUidHash()).isEqualTo("abcd1234");
			assertThat(roles(p)).containsExactly("ROLE_STUDENT", "ROLE_ADMIN");
		});
	}

	@Test
	void sameAccountIsTheSamePrincipalEvenIfRolesChanged() {
		// Le SessionRegistry (une session par utilisateur) range les sessions par principal.
		EvalioPrincipal before = EvalioPrincipal.of(userId, null, "abcd1234", false);
		EvalioPrincipal after = EvalioPrincipal.of(userId, studentId, "abcd1234", true);

		assertThat(after).isEqualTo(before).hasSameHashCodeAs(before);
		assertThat(EvalioPrincipal.of(UUID.randomUUID(), null, "abcd1234", false)).isNotEqualTo(before);
	}

	private static List<String> roles(EvalioPrincipal principal) {
		return principal.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
	}

}

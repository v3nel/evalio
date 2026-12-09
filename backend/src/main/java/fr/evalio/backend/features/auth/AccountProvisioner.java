package fr.evalio.backend.features.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import fr.evalio.backend.common.audit.AuditLogger;
import fr.evalio.backend.common.logging.LogHashes;
import fr.evalio.backend.config.EvalioProperties;
import fr.evalio.backend.features.user.AppUser;
import fr.evalio.backend.features.user.AppUserRepository;
import fr.evalio.backend.features.user.Role;
import fr.evalio.backend.features.user.StudentLinker;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ce qui se passe à chaque connexion réussie, CAS ({@code CasUserDetailsService}) ou faux login de dev : compte,
 * lien vers l'étudiant, rôles, dates de connexion.
 *
 * <ol>
 * <li>Compte Evalio retrouvé par {@code cas_uid}, ou créé au premier login.</li>
 * <li>Si aucun étudiant n'est lié : {@link StudentLinker} (NIP puis e-mail, voir sa documentation). Le lien n'est
 * créé que si l'étudiant trouvé n'est pas déjà lié à un autre compte. Une fois posé, il n'est jamais modifié par un
 * login ni par une requête HTTP : seule une suppression (purge annuelle, cascade SQL) le retire.</li>
 * <li>{@code previous_login_at = last_login_at ; last_login_at = maintenant}.</li>
 * <li>Rôles : {@code ROLE_ADMIN} si le {@code cas_uid} figure dans {@code evalio.security.admin-cas-uids},
 * {@code ROLE_STUDENT} si un étudiant est lié ; les deux sont cumulables.</li>
 * </ol>
 *
 * <p>
 * <b>Colonne {@code app_user.role}</b> (une seule valeur, STUDENT | ADMIN) : elle vaut {@code ADMIN} si le compte est
 * administrateur, {@code STUDENT} sinon, et est resynchronisée à chaque connexion avec la configuration. Un admin
 * peut donc aussi avoir un {@code student_id} : c'est {@code student_id}, et non {@code role}, qui donne
 * {@code ROLE_STUDENT}. Un compte {@code STUDENT} sans {@code student_id} est un compte authentifié sans aucun rôle
 * (403 {@code STUDENT_NOT_FOUND} sur {@code /api/me/**}).
 */
@Service
public class AccountProvisioner {

	private static final Logger log = LoggerFactory.getLogger(AccountProvisioner.class);

	private final AppUserRepository users;

	private final StudentLinker linker;

	private final AuditLogger audit;

	private final EvalioProperties props;

	private final Clock clock;

	public AccountProvisioner(AppUserRepository users, StudentLinker linker, AuditLogger audit,
			EvalioProperties props, Clock clock) {
		this.users = users;
		this.linker = linker;
		this.audit = audit;
		this.props = props;
		this.clock = clock;
	}

	/**
	 * @param casUid identifiant CAS validé (jamais une valeur venue du navigateur, sauf faux login de dev)
	 * @param nip valeur de l'attribut CAS NIP, ou {@code null}
	 * @param email valeur de l'attribut CAS e-mail, ou {@code null}
	 */
	@Transactional
	public EvalioPrincipal login(String casUid, @Nullable String nip, @Nullable String email) {
		if (casUid == null || casUid.isBlank()) {
			throw new IllegalArgumentException("cas_uid vide");
		}
		Instant now = clock.instant();
		String casUidHash = LogHashes.shortSha256(casUid);
		boolean admin = props.security().isAdmin(casUid);
		Role role = admin ? Role.ADMIN : Role.STUDENT;

		Optional<AppUser> existing = users.findByCasUid(casUid);
		AppUser user;
		if (existing.isPresent()) {
			user = existing.get();
			// Horloge recalée en arrière : on respecte chk_app_user_login_order (previous <= last).
			user.recordLogin(now.isBefore(user.getLastLoginAt()) ? user.getLastLoginAt() : now);
			if (user.getRole() != role) {
				audit.record(user.getId(), AuditLogger.ROLE_CHANGED, AuditLogger.userTarget(user.getId()),
						Map.of("from", user.getRole().name(), "to", role.name()));
				log.info("Rôle du compte modifié casUidHash={} {} -> {}", casUidHash, user.getRole(), role);
				user.changeRole(role);
			}
		}
		else {
			user = users.saveAndFlush(new AppUser(casUid, null, role, now));
			audit.record(user.getId(), AuditLogger.ACCOUNT_CREATED, AuditLogger.userTarget(user.getId()),
					Map.of("role", role.name()));
			log.info("Compte Evalio créé casUidHash={} role={}", casUidHash, role);
		}

		if (user.getStudentId() == null) {
			tryLink(user, nip, email, casUidHash);
		}

		return EvalioPrincipal.of(user.getId(), user.getStudentId(), casUidHash, admin);
	}

	private void tryLink(AppUser user, @Nullable String nip, @Nullable String email, String casUidHash) {
		Optional<StudentLinker.Match> match = linker.match(nip, email);
		if (match.isEmpty()) {
			return;
		}
		UUID studentId = match.get().studentId();
		if (users.existsByStudentId(studentId)) {
			// Deux identités CAS pour la même fiche : anomalie à traiter par un admin, on ne « vole » jamais un lien.
			log.warn("Étudiant déjà lié à un autre compte, aucun lien créé casUidHash={} studentId={}", casUidHash,
					studentId);
			return;
		}
		user.linkStudent(studentId);
		audit.record(user.getId(), AuditLogger.LINK, AuditLogger.studentTarget(studentId),
				Map.of("key", match.get().key().name()));
		log.info("Compte lié à un étudiant casUidHash={} studentId={} key={}", casUidHash, studentId,
				match.get().key());
	}

}

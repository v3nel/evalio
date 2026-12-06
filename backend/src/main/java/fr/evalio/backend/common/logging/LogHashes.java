package fr.evalio.backend.common.logging;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Empreintes courtes à écrire dans les logs à la place d'un identifiant personnel (ex. {@code cas_uid}).
 *
 * <p>
 * Le préfixe permet de corréler les lignes d'un même utilisateur sans que les logs contiennent son identifiant.
 * Ce n'est pas une pseudonymisation forte (l'espace des identifiants est petit) : ne jamais l'exposer hors des logs.
 */
public final class LogHashes {

	/** Nombre de caractères hexadécimaux conservés (32 bits). */
	public static final int PREFIX_LENGTH = 8;

	private LogHashes() {
	}

	/**
	 * @return les {@value #PREFIX_LENGTH} premiers caractères hexadécimaux du SHA-256 de {@code value}, ou
	 * {@code "-"} si {@code value} est {@code null}
	 */
	public static String shortSha256(String value) {
		if (value == null) {
			return "-";
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest).substring(0, PREFIX_LENGTH);
		}
		catch (NoSuchAlgorithmException ex) {
			// SHA-256 fait partie des algorithmes que toute JVM doit fournir.
			throw new IllegalStateException(ex);
		}
	}

}

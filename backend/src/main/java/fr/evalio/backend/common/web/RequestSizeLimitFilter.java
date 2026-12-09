package fr.evalio.backend.common.web;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import fr.evalio.backend.common.error.ErrorCode;
import fr.evalio.backend.common.error.ProblemDetails;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Corps de requête limité à {@code evalio.request-limits.max-body-size} (64 Ko) : au-delà, 413
 * {@code PAYLOAD_TOO_LARGE}.
 *
 * <p>
 * Pourquoi un filtre : Tomcat ne plafonne pas un corps JSON. {@code server.tomcat.max-http-form-post-size} ne
 * s'applique qu'aux formulaires {@code application/x-www-form-urlencoded} et {@code max-swallow-size} à la quantité de
 * corps que Tomcat veut bien « avaler » après une réponse d'erreur, pas à ce que l'application lit.
 *
 * <p>
 * Deux cas : un {@code Content-Length} déclaré trop grand est refusé tout de suite, sans lire le corps ; sans
 * {@code Content-Length} (corps « chunked »), le flux est compté à la lecture et la lecture échoue au-delà de la
 * limite, ce qui remplace la réponse par le 413.
 *
 * <p>
 * Placé juste après {@link SessionMaxAgeFilter} et donc avant Spring Security : un corps énorme n'atteint ni
 * l'authentification ni les contrôleurs.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(RequestSizeLimitFilter.class);

	private final long maxBytes;

	private final JsonMapper jsonMapper;

	public RequestSizeLimitFilter(
			@Value("${evalio.request-limits.max-body-size:64KB}") DataSize maxBodySize,
			JsonMapper jsonMapper) {
		if (maxBodySize.toBytes() <= 0) {
			throw new IllegalArgumentException("evalio.request-limits.max-body-size doit être strictement positif");
		}
		this.maxBytes = maxBodySize.toBytes();
		this.jsonMapper = jsonMapper;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (request.getContentLengthLong() > maxBytes) {
			reject(request, response);
			return;
		}
		Overflow overflow = new Overflow();
		LimitedRequest limitedRequest = new LimitedRequest(request, maxBytes, overflow);
		MutedResponse mutedResponse = new MutedResponse(response, overflow);
		try {
			chain.doFilter(limitedRequest, mutedResponse);
		}
		catch (IOException | ServletException | RuntimeException ex) {
			// La lecture interrompue remonte souvent enveloppée : on répond 413 à la place.
			if (!overflow.exceeded) {
				throw ex;
			}
		}
		if (overflow.exceeded) {
			// Tout ce que l'application a tenté d'écrire depuis l'interruption (le 400 du convertisseur JSON, par
			// exemple) a été ignoré par MutedResponse : la vraie réponse est intacte.
			reject(request, response);
		}
	}

	private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
		log.info("Requête refusée : corps supérieur à {} octets", maxBytes);
		ProblemDetail problem = ProblemDetails.of(ErrorCode.PAYLOAD_TOO_LARGE, null,
				ProblemDetails.instanceOf(request));
		// Le corps restant ne sera pas lu : on ferme la connexion plutôt que de la réutiliser.
		response.setHeader("Connection", "close");
		ProblemDetails.write(response, problem, jsonMapper);
	}

	/** Lecture au-delà de la limite. */
	static final class RequestTooLargeException extends IOException {

		RequestTooLargeException(long maxBytes) {
			super("Corps de requête supérieur à " + maxBytes + " octets");
		}

	}

	/** État partagé : la limite a été franchie pendant la lecture du corps. */
	private static final class Overflow {

		private volatile boolean exceeded;

	}

	private static final class LimitedRequest extends HttpServletRequestWrapper {

		private final long maxBytes;

		private final Overflow overflow;

		private @Nullable LimitedInputStream stream;

		LimitedRequest(HttpServletRequest request, long maxBytes, Overflow overflow) {
			super(request);
			this.maxBytes = maxBytes;
			this.overflow = overflow;
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			if (stream == null) {
				stream = new LimitedInputStream(super.getInputStream(), maxBytes, overflow);
			}
			return stream;
		}

		@Override
		public BufferedReader getReader() throws IOException {
			String encoding = getCharacterEncoding();
			Charset charset = encoding != null ? Charset.forName(encoding) : StandardCharsets.UTF_8;
			return new BufferedReader(new InputStreamReader(getInputStream(), charset));
		}

	}

	private static final class LimitedInputStream extends ServletInputStream {

		private final ServletInputStream delegate;

		private final long maxBytes;

		private final Overflow overflow;

		private long count;

		LimitedInputStream(ServletInputStream delegate, long maxBytes, Overflow overflow) {
			this.delegate = delegate;
			this.maxBytes = maxBytes;
			this.overflow = overflow;
		}

		@Override
		public int read() throws IOException {
			int b = delegate.read();
			if (b >= 0) {
				count(1);
			}
			return b;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int n = delegate.read(buffer, offset, length);
			if (n > 0) {
				count(n);
			}
			return n;
		}

		private void count(int n) throws IOException {
			count += n;
			if (count > maxBytes) {
				overflow.exceeded = true;
				throw new RequestTooLargeException(maxBytes);
			}
		}

		@Override
		public boolean isFinished() {
			return delegate.isFinished();
		}

		@Override
		public boolean isReady() {
			return delegate.isReady();
		}

		@Override
		public void setReadListener(ReadListener readListener) {
			delegate.setReadListener(readListener);
		}

	}

	/**
	 * Réponse transmise à l'application : dès que la limite est franchie, tout ce qu'elle écrit (statut, en-têtes,
	 * corps, {@code sendError}) est ignoré. Sans cela, le 400 « corps illisible » du convertisseur JSON serait déjà
	 * envoyé (il vide son tampon) quand le filtre reprend la main.
	 */
	private static final class MutedResponse extends HttpServletResponseWrapper {

		private final Overflow overflow;

		MutedResponse(HttpServletResponse response, Overflow overflow) {
			super(response);
			this.overflow = overflow;
		}

		@Override
		public void setStatus(int sc) {
			if (!overflow.exceeded) {
				super.setStatus(sc);
			}
		}

		@Override
		public void sendError(int sc) throws IOException {
			if (!overflow.exceeded) {
				super.sendError(sc);
			}
		}

		@Override
		public void sendError(int sc, String msg) throws IOException {
			if (!overflow.exceeded) {
				super.sendError(sc, msg);
			}
		}

		@Override
		public void setHeader(String name, String value) {
			if (!overflow.exceeded) {
				super.setHeader(name, value);
			}
		}

		@Override
		public void addHeader(String name, String value) {
			if (!overflow.exceeded) {
				super.addHeader(name, value);
			}
		}

		@Override
		public void setContentType(String type) {
			if (!overflow.exceeded) {
				super.setContentType(type);
			}
		}

		@Override
		public void setContentLength(int len) {
			if (!overflow.exceeded) {
				super.setContentLength(len);
			}
		}

		@Override
		public void setContentLengthLong(long len) {
			if (!overflow.exceeded) {
				super.setContentLengthLong(len);
			}
		}

		@Override
		public void flushBuffer() throws IOException {
			if (!overflow.exceeded) {
				super.flushBuffer();
			}
		}

		@Override
		public ServletOutputStream getOutputStream() throws IOException {
			ServletOutputStream delegate = super.getOutputStream();
			return new ServletOutputStream() {
				@Override
				public void write(int b) throws IOException {
					if (!overflow.exceeded) {
						delegate.write(b);
					}
				}

				@Override
				public void write(byte[] buffer, int offset, int length) throws IOException {
					if (!overflow.exceeded) {
						delegate.write(buffer, offset, length);
					}
				}

				@Override
				public void flush() throws IOException {
					if (!overflow.exceeded) {
						delegate.flush();
					}
				}

				@Override
				public boolean isReady() {
					return delegate.isReady();
				}

				@Override
				public void setWriteListener(WriteListener writeListener) {
					delegate.setWriteListener(writeListener);
				}
			};
		}

		@Override
		public PrintWriter getWriter() throws IOException {
			return new PrintWriter(new OutputStreamWriter(getOutputStream(), getCharacterEncoding()));
		}

	}

}

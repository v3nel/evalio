# syntax=docker/dockerfile:1
#
# Image de production du backend Evalio.
#   docker build -t evalio-backend:dev backend/
#
# Étape 1 (JDK + Gradle) compile le JAR, étape 2 assemble un JRE 25 minimal, étape 3 ne reçoit que ce JRE et le
# JAR découpé en couches. L'image finale ne contient ni Gradle, ni code source, ni JDK.

# --- Étape 1 : build ---
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

# Wrapper et scripts de build d'abord : tant qu'ils ne changent pas, la couche qui télécharge Gradle et résout les
# dépendances reste en cache et un simple changement de code ne la rejoue pas.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src src
# bootJar seul (pas « build ») : les tests tournent en CI, et la tâche jar « -plain » n'est pas produite.
RUN ./gradlew --no-daemon bootJar -x test \
	&& java -Djarmode=tools -jar build/libs/*.jar extract --layers --launcher --destination extracted

# --- Étape 2 : JRE 25 minimal (jlink) ---
# Le JRE Temurin complet pèse ~190 Mo et l'image finale dépassait 300 Mo décompressée. On assemble un runtime qui ne
# contient que les modules utilisés : ceux trouvés par jdeps dans le code et les dépendances, plus ceux chargés par
# réflexion que jdeps ne voit pas (métriques JVM, DNS JNDI, locales fr, charsets, TLS). Même libc (musl) que l'étape
# finale, d'où la variante Alpine du JDK.
FROM eclipse-temurin:25-jdk-alpine AS jre
COPY --from=build /app/extracted /app
RUN set -eu; \
	detected="$(jdeps --ignore-missing-deps -q --recursive --multi-release 25 --print-module-deps \
		--class-path '/app/dependencies/BOOT-INF/lib/*:/app/snapshot-dependencies/BOOT-INF/lib/*' \
		/app/application/BOOT-INF/classes)"; \
	extra="jdk.crypto.ec,jdk.crypto.cryptoki,jdk.management,jdk.naming.dns,jdk.localedata,jdk.charsets,jdk.zipfs,jdk.net"; \
	echo "Modules : ${detected},${extra}"; \
	jlink --add-modules "${detected},${extra}" --include-locales=fr,en \
		--strip-debug --no-man-pages --no-header-files --compress=zip-6 --output /opt/jre

# --- Étape 3 : run ---
FROM alpine:3.24

ENV JAVA_HOME=/opt/java/openjdk \
	PATH="/opt/java/openjdk/bin:${PATH}" \
	LANG=C.UTF-8
COPY --from=jre /opt/jre /opt/java/openjdk

# Utilisateur système sans shell de connexion ni home ; UID/GID numériques fixes pour que l'orchestrateur puisse
# vérifier « non root » (runAsNonRoot) et pour des droits prévisibles sur d'éventuels volumes.
RUN addgroup -S -g 10001 evalio \
	&& adduser -S -D -H -u 10001 -G evalio -s /sbin/nologin evalio

WORKDIR /app

# Couches de la moins à la plus changeante : une nouvelle version ne pousse en général que « application ».
COPY --from=build --chown=10001:10001 /app/extracted/dependencies/ ./
COPY --from=build --chown=10001:10001 /app/extracted/spring-boot-loader/ ./
COPY --from=build --chown=10001:10001 /app/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=10001:10001 /app/extracted/application/ ./

USER 10001:10001

# Profil prod par défaut : un « docker run » sans variable ne peut pas activer le faux login de dev.
ENV SPRING_PROFILES_ACTIVE=prod \
	JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# 8080 : API (derrière le proxy). 8081 : management/Actuator, interne uniquement (jamais publié).
EXPOSE 8080 8081

# Actuator est servi sur le port de management (8081), pas sur 8080. Alpine fournit wget (BusyBox), pas curl.
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
	CMD wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/liveness || exit 1

# Forme « exec » : java est le PID 1 et reçoit directement SIGTERM (arrêt gracieux).
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]

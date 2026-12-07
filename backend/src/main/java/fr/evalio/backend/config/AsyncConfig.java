package fr.evalio.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * Méthodes {@code @Async} (lancement manuel de la synchronisation, {@code AdminSyncLauncher}) et sécurité par méthode
 * ({@code @PreAuthorize} sur les contrôleurs admin, en plus de la règle d'URL de {@link SecurityConfig} : défense en
 * profondeur).
 *
 * <p>Pas d'{@code Executor} déclaré ici : {@code @Async} utilise l'{@code applicationTaskExecutor} auto-configuré
 * par Spring Boot (déclarer un {@code Executor} le ferait disparaître), réglé par {@code spring.task.execution.*}
 * (l'arrêt gracieux, {@code shutdown.await-termination}, est configuré avec l'exploitation, issue 30+ : à l'arrêt,
 * une synchronisation manuelle en cours doit avoir le temps de finir). Le verrou de {@code SyncService} garantit qu'au plus une synchronisation tourne : la file
 * de l'exécuteur ne peut pas se remplir de runs.
 *
 * <p>Rappels : {@code @Async} passe par un proxy (un appel depuis la même classe reste synchrone) ; ni le MDC ni le
 * {@code SecurityContext} ne sont propagés au thread de l'exécuteur, d'où les paramètres explicites de
 * {@code AdminSyncLauncher#launch}.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableMethodSecurity
public class AsyncConfig {

}

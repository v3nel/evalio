package fr.evalio.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les méthodes {@code @Scheduled} (job de synchronisation, issue 12).
 *
 * <p>Volontairement aucun {@code TaskScheduler} déclaré ici : on garde celui auto-configuré par Spring Boot
 * ({@code TaskSchedulingAutoConfiguration}), seul à appliquer les propriétés {@code spring.task.scheduling.*}, dont
 * {@code shutdown.await-termination} en prod (la sync en cours peut finir à l'arrêt). Ce planificateur a un seul
 * thread par défaut ({@code spring.task.scheduling.pool.size=1}) : les tâches planifiées s'exécutent l'une après
 * l'autre.
 *
 * <p>Pas de chevauchement de deux syncs planifiées : pour un cron, Spring ne calcule la prochaine échéance qu'à la
 * fin de l'exécution en cours (une échéance manquée pendant un run long est sautée, pas rattrapée). Un run manuel
 * (admin, issue 26) en parallèle est refusé par le verrou de {@code SyncService} (run {@code RUNNING} en base, index
 * unique partiel), qui vaut aussi entre plusieurs instances : ShedLock est inutile tant qu'Evalio tourne sur une
 * seule instance.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfig {

}

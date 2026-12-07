package br.uepb.filasus.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Liga as tarefas com @Scheduled, como o heartbeat do canal em tempo real (US-17 - SCRUM-192). */
@Configuration
@EnableScheduling
public class AgendamentoConfig {
}

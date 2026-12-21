package br.uepb.filasus.auditoria;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Liga o log de acessos em todas as rotas (US20 - SCRUM-211). */
@Configuration
public class AuditoriaWebConfig implements WebMvcConfigurer {

    private final AuditoriaInterceptor auditoria;

    public AuditoriaWebConfig(AuditoriaInterceptor auditoria) {
        this.auditoria = auditoria;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // O canal em tempo real fica de fora: só o próprio paciente acessa e a conexão é longa.
        registry.addInterceptor(auditoria).excludePathPatterns("/api/paciente/senhas/*/eventos");
    }
}

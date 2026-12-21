package br.uepb.filasus.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.DispatcherType;

/** Matriz de autorização das APIs do FilaSUS (SCRUM-96). */
@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint authenticationEntryPoint;
    private final JwtAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          JwtAuthenticationEntryPoint authenticationEntryPoint,
                          JwtAccessDeniedHandler accessDeniedHandler) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler))
            .authorizeHttpRequests(auth -> auth
                // Canal SSE (US-17): o acesso é conferido no pedido original; as escritas seguintes
                // do canal voltam como despacho ASYNC, sem o token, e não podem ser barradas.
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                .requestMatchers("/auth/**", "/api/auth/**").permitAll()
                // Health check (SCRUM-176): só o status, sem login, para conferir se a API está no
                // ar (homologacao.txt). Só esse caminho exato; o resto do /actuator exige login.
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                // Autocadastro (US-04): quem está se cadastrando ainda não tem login.
                .requestMatchers(HttpMethod.POST, "/pacientes/autocadastro").permitAll()
                .requestMatchers("/api/recepcao/**").hasRole("RECEPCIONISTA")
                .requestMatchers("/api/gestor/servicos/**").hasRole("GESTOR")
                // Cadastro de funcionários (US-03): só o gestor cria recepcionista e profissional.
                .requestMatchers("/api/gestor/funcionarios/**").hasRole("GESTOR")
                // Log de acessos (US-20): só o gestor consulta.
                .requestMatchers("/api/gestor/auditoria/**").hasRole("GESTOR")
                // Chamada do próximo (US-13) e início/fim do atendimento (US-14): só o profissional de saúde.
                .requestMatchers("/api/profissional/**").hasRole("PROFISSIONAL")
                // Entrada na fila (US-06): só o próprio paciente tira a senha.
                .requestMatchers("/api/paciente/**").hasRole("PACIENTE")
                .anyRequest().authenticated())
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** Senhas sempre com hash bcrypt (DA-SEG-I3-01). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

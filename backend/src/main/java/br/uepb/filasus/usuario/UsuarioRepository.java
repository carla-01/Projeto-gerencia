package br.uepb.filasus.usuario;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acesso à tabela "usuario". O Spring cria a implementação sozinho
 * a partir do nome dos métodos.
 */
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    /** Usado no login por CPF: recebe o hash do CPF (ProtecaoCpf.hash), nunca o CPF. */
    Optional<Usuario> findByCpfHash(String cpfHash);

    /** Usado no login por e-mail. */
    Optional<Usuario> findByEmail(String email);

    boolean existsByEmail(String email);

    /**
     * Lista de usuários da UBS (US03): já traz o setor junto, sem consulta extra por usuário.
     * Quem foi removido pelo gestor (US25) fica inativo e sai da lista.
     */
    @EntityGraph(attributePaths = "setores")
    List<Usuario> findByPerfilInAndAtivoTrueOrderByNomeAsc(Collection<Perfil> perfis);

    /** Usado no filtro do JWT (US25): o token de quem foi removido deixa de valer. */
    boolean existsByIdAndAtivoFalse(Long id);
}

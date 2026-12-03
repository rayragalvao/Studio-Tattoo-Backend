package hub.orcana.tables.repository;

import hub.orcana.tables.DispositivoPush;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DispositivoPushRepository extends JpaRepository<DispositivoPush, String> {

    @Query("SELECT d FROM DispositivoPush d JOIN FETCH d.usuario u WHERE u.isAdmin = true AND d.ativo = true")
    List<DispositivoPush> findDispositivosAtivosDosAdministradores();

    @Query("SELECT d FROM DispositivoPush d JOIN FETCH d.usuario WHERE d.usuario.id = :usuarioId AND d.ativo = true")
    List<DispositivoPush> findDispositivosAtivosDoUsuario(@Param("usuarioId") Long usuarioId);

    void deleteByTokenAndUsuarioEmail(String token, String email);
}

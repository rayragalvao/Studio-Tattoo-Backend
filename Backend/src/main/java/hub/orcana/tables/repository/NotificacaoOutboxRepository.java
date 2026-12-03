package hub.orcana.tables.repository;

import hub.orcana.tables.NotificacaoOutbox;
import hub.orcana.tables.StatusNotificacao;
import hub.orcana.tables.TipoNotificacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificacaoOutboxRepository extends JpaRepository<NotificacaoOutbox, Long> {

    boolean existsByChaveEvento(String chaveEvento);

    List<NotificacaoOutbox> findByTipoAndAgregadoIdAndStatusIn(
            TipoNotificacao tipo, String agregadoId, List<StatusNotificacao> status
    );

    @Query(value = "SELECT * FROM notificacao_outbox " +
            "WHERE (status = 'PENDENTE' AND disponivel_em <= :agora) " +
            "OR (status = 'PROCESSANDO' AND bloqueado_ate <= :agora) " +
            "ORDER BY disponivel_em LIMIT 50 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<NotificacaoOutbox> buscarParaProcessar(@Param("agora") LocalDateTime agora);
}

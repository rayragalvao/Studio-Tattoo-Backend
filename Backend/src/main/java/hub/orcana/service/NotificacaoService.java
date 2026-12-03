package hub.orcana.service;

import hub.orcana.tables.AudienciaNotificacao;
import hub.orcana.tables.DispositivoPush;
import hub.orcana.tables.Estoque;
import hub.orcana.tables.NotificacaoOutbox;
import hub.orcana.tables.StatusAgendamento;
import hub.orcana.tables.StatusNotificacao;
import hub.orcana.tables.TipoNotificacao;
import hub.orcana.tables.Agendamento;
import hub.orcana.tables.Orcamento;
import hub.orcana.tables.Usuario;
import hub.orcana.tables.repository.AgendamentoRepository;
import hub.orcana.tables.repository.DispositivoPushRepository;
import hub.orcana.tables.repository.EstoqueRepository;
import hub.orcana.tables.repository.NotificacaoOutboxRepository;
import hub.orcana.tables.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class NotificacaoService {

    private static final Logger log = LoggerFactory.getLogger(NotificacaoService.class);
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final int LIMITE_CORPO = 800;

    private final EstoqueRepository estoqueRepository;
    private final NotificacaoOutboxRepository outboxRepository;
    private final DispositivoPushRepository dispositivoRepository;
    private final UsuarioRepository usuarioRepository;
    private final AgendamentoRepository agendamentoRepository;
    private final ZoneId zona;

    public NotificacaoService(
            EstoqueRepository estoqueRepository,
            NotificacaoOutboxRepository outboxRepository,
            DispositivoPushRepository dispositivoRepository,
            UsuarioRepository usuarioRepository,
            AgendamentoRepository agendamentoRepository,
            @Value("${notifications.time-zone:America/Sao_Paulo}") String timeZone) {
        this.estoqueRepository = estoqueRepository;
        this.outboxRepository = outboxRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.usuarioRepository = usuarioRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.zona = ZoneId.of(timeZone);
    }

    @Transactional
    public void registrarDispositivo(String email, String token) {
        Usuario usuario = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));
        LocalDateTime agora = agora();

        DispositivoPush dispositivo = dispositivoRepository.findById(token)
                .orElseGet(() -> new DispositivoPush(token, usuario, agora));
        dispositivo.setUsuario(usuario);
        dispositivo.setAtivo(true);
        dispositivo.setAtualizadoEm(agora);
        dispositivoRepository.save(dispositivo);
    }

    @Transactional
    public void removerDispositivo(String email, String token) {
        dispositivoRepository.deleteByTokenAndUsuarioEmail(token, email);
    }

    @Transactional
    public void enfileirarResumoEstoqueBaixo() {
        List<Estoque> materiais = estoqueRepository.findAllByQuantidadeLessThanMinAviso();
        if (materiais.isEmpty()) {
            log.info("Verificação de estoque concluída: nenhum material atingiu o mínimo");
            return;
        }
        log.info("Verificação de estoque encontrou {} material(is) no mínimo", materiais.size());

        String corpo = materiais.stream()
                .map(material -> "%s: %s %s (mínimo %s)".formatted(
                        material.getNome(), material.getQuantidade(),
                        material.getUnidadeMedida(), material.getMinAviso()))
                .reduce((a, b) -> a + "; " + b)
                .orElse("");
        if (corpo.length() > LIMITE_CORPO) {
            String sufixo = "… Confira a lista completa no estoque.";
            corpo = corpo.substring(0, LIMITE_CORPO - sufixo.length()) + sufixo;
        }

        LocalDate hoje = LocalDate.now(zona);
        enfileirar("estoque-minimo:" + hoje,
                TipoNotificacao.ESTOQUE_BAIXO, hoje.toString(),
                AudienciaNotificacao.ADMINISTRADORES, null,
                "Materiais no mínimo de estoque", corpo, "/estoque", null, agora());
    }

    @Transactional
    public void notificarNovoAgendamento(Agendamento agendamento) {
        enfileirar("agendamento:" + agendamento.getId() + ":criado",
                TipoNotificacao.AGENDAMENTO_CRIADO, agendamento.getId().toString(),
                AudienciaNotificacao.ADMINISTRADORES, null,
                "Novo agendamento",
                "%s para %s".formatted(agendamento.getUsuario().getNome(),
                        agendamento.getDataHora().format(DATA_HORA)),
                "/agendamentos", null, agora());
    }

    @Transactional
    public void notificarNovoOrcamento(Orcamento orcamento) {
        enfileirar("orcamento:" + orcamento.getCodigoOrcamento() + ":criado",
                TipoNotificacao.ORCAMENTO_CRIADO, orcamento.getCodigoOrcamento(),
                AudienciaNotificacao.ADMINISTRADORES, null,
                "Novo orçamento", "%s (%s)".formatted(
                        orcamento.getNome(), orcamento.getCodigoOrcamento()),
                "/orcamentos", null, agora());
    }

    @Transactional
    public void sincronizarLembrete(Agendamento agendamento) {
        cancelarLembretes(agendamento.getId());
        if (agendamento.getStatus() != StatusAgendamento.CONFIRMADO) {
            return;
        }

        LocalDateTime enviarEm = agendamento.getDataHora().minus(Duration.ofHours(1));
        LocalDateTime agora = agora();
        if (!enviarEm.isAfter(agora)) {
            return;
        }

        enfileirar("agendamento:" + agendamento.getId() + ":lembrete:" + agendamento.getDataHora(),
                TipoNotificacao.LEMBRETE_AGENDAMENTO, agendamento.getId().toString(),
                AudienciaNotificacao.ADMINISTRADORES, null,
                "Lembrete de atendimento", "Atendimento daqui a 1 hora, às "
                        + agendamento.getDataHora().format(DateTimeFormatter.ofPattern("HH:mm")) + ".",
                "/agendamentos", agendamento.getDataHora(), enviarEm);
    }

    @Transactional
    public void cancelarLembretes(Long agendamentoId) {
        List<NotificacaoOutbox> pendentes = outboxRepository.findByTipoAndAgregadoIdAndStatusIn(
                TipoNotificacao.LEMBRETE_AGENDAMENTO, agendamentoId.toString(),
                List.of(StatusNotificacao.PENDENTE, StatusNotificacao.PROCESSANDO));
        pendentes.forEach(NotificacaoOutbox::cancelar);
        outboxRepository.saveAll(pendentes);
    }

    @Transactional
    public void cancelarNotificacao(Long notificacaoId) {
        outboxRepository.findById(notificacaoId).ifPresent(notificacao -> {
            notificacao.cancelar();
            outboxRepository.save(notificacao);
        });
    }

    @Transactional(readOnly = true)
    public boolean lembreteAindaValido(NotificacaoOutbox notificacao) {
        if (notificacao.getTipo() != TipoNotificacao.LEMBRETE_AGENDAMENTO
                || notificacao.getDataAgendamento() == null) {
            return true;
        }
        return agendamentoRepository.findById(Long.parseLong(notificacao.getAgregadoId()))
                .filter(agendamento -> agendamento.getStatus() == StatusAgendamento.CONFIRMADO)
                .filter(agendamento -> agendamento.getDataHora().equals(notificacao.getDataAgendamento()))
                .isPresent();
    }

    @Transactional
    public List<NotificacaoOutbox> reservarPendentes() {
        LocalDateTime agora = agora();
        List<NotificacaoOutbox> notificacoes = outboxRepository.buscarParaProcessar(agora);
        notificacoes.forEach(notificacao -> notificacao.reservar(agora.plusMinutes(5)));
        return outboxRepository.saveAll(notificacoes);
    }

    @Transactional
    public void marcarEnviada(Long id) {
        outboxRepository.findById(id).ifPresent(notificacao -> notificacao.marcarEnviado(agora()));
    }

    @Transactional
    public void reagendarFalha(Long id, Exception erro) {
        outboxRepository.findById(id).ifPresent(notificacao -> {
            long atraso = Math.min(3600L, 30L * (1L << Math.min(notificacao.getTentativas() - 1, 7)));
            notificacao.reagendar(agora().plusSeconds(atraso), erro.getMessage());
        });
    }

    @Transactional
    public void desativarDispositivo(String token) {
        dispositivoRepository.findById(token).ifPresent(dispositivo -> {
            dispositivo.setAtivo(false);
            dispositivoRepository.save(dispositivo);
        });
    }

    private void enfileirar(String chave, TipoNotificacao tipo, String agregadoId,
                            AudienciaNotificacao audiencia, Long usuarioDestino,
                            String titulo, String corpo, String rota,
                            LocalDateTime dataAgendamento, LocalDateTime disponivelEm) {
        if (outboxRepository.existsByChaveEvento(chave)) {
            return;
        }
        outboxRepository.save(new NotificacaoOutbox(chave, tipo, agregadoId,
                audiencia, usuarioDestino, titulo, corpo, rota,
                dataAgendamento, disponivelEm, agora()));
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(zona);
    }
}

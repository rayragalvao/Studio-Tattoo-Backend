package hub.orcana.service;

import hub.orcana.dto.agendamento.*;
import hub.orcana.observer.AgendamentoObserver;
import hub.orcana.observer.AgendamentoSubject;
import hub.orcana.tables.*;
import hub.orcana.tables.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class AgendamentoService implements AgendamentoSubject {

    private static final Logger log = LoggerFactory.getLogger(AgendamentoService.class);

    private final AgendamentoRepository repository;
    private final UsuarioRepository usuarioRepository;
    private final OrcamentoRepository orcamentoRepository;
    private final EmailService emailService;
    private final List<AgendamentoObserver> observers = new ArrayList<>();
    private final RelatorioRepository relatorioRepository;
    private final EquipamentoUsoRepository equipamentoUsoRepository;
    private final EstoqueRepository estoqueRepository;
    private final NotificacaoService notificacaoService;


    public AgendamentoService(

            AgendamentoRepository repository,
            UsuarioRepository usuarioRepository,
            OrcamentoRepository orcamentoRepository,
            EmailService emailService,
            RelatorioRepository relatorioRepository,
            EquipamentoUsoRepository equipamentoUsoRepository,
            EstoqueRepository estoqueRepository,
            NotificacaoService notificacaoService) {
        this.repository = repository;
        this.usuarioRepository = usuarioRepository;
        this.orcamentoRepository = orcamentoRepository;
        this.emailService = emailService;
        this.relatorioRepository = relatorioRepository;
        this.equipamentoUsoRepository = equipamentoUsoRepository;
        this.estoqueRepository = estoqueRepository;
        this.notificacaoService = notificacaoService;
        this.attach(emailService);
    }

    @Override
    public void attach(AgendamentoObserver observer) {
        if (!observers.contains(observer)) {
            observers.add(observer);
        }
    }

    @Override
    public void detach(AgendamentoObserver observer) {
        observers.remove(observer);
    }

    @Override
    public void notifyObservers(Agendamento agendamento) {
        for (AgendamentoObserver observer : observers) {
            try {
                observer.updateAgendamento(agendamento);
            } catch (Exception e) {
                log.error("Falha ao notificar observer: {}", e.getMessage());
            }
        }
    }

    // ------------------ CRUD BÁSICO ------------------

    public List<DetalhesAgendamentoOutput> getAgendamentos() {
        return repository.findAll().stream().map(AgendamentoMapper::of).toList();
    }

    public DetalhesAgendamentoOutput getAgendamentoPorId(Long id) {
        Agendamento agendamento = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));
        return AgendamentoMapper.of(agendamento);
    }

    public List<DetalhesAgendamentoOutput> getAgendamentosByStatus(String status) {
        return repository.findAll()
                .stream()
                .filter(atual -> atual.getStatus().name().equalsIgnoreCase(status))
                .map(AgendamentoMapper::of)
                .toList();
    }

    @Transactional
    public DetalhesAgendamentoOutput postAgendamento(CadastroAgendamentoInput agendamento) {
        Usuario usuario = usuarioRepository.findByEmail(agendamento.emailUsuario())
                .orElseThrow(() -> new IllegalArgumentException("Usuário é obrigatório."));

        Orcamento orcamento = orcamentoRepository.findByCodigoOrcamento(agendamento.codigoOrcamento())
                .orElseThrow(() -> new IllegalArgumentException("Orçamento não encontrado."));

        Optional<Agendamento> agendamentoExistente = repository.findByOrcamentoCodigoOrcamento(agendamento.codigoOrcamento());
        if (agendamentoExistente.isPresent()) {
            throw new IllegalArgumentException("Já existe um agendamento para este código de orçamento.");
        }

        Agendamento novoAgendamento = AgendamentoMapper.of(agendamento, usuario, orcamento);
        novoAgendamento.setStatus(StatusAgendamento.PENDENTE);
        Agendamento salvo = repository.save(novoAgendamento);
        notificacaoService.notificarNovoAgendamento(salvo);

        try {
            notifyObservers(salvo);
        } catch (Exception e) {
            log.error("Falha ao notificar Observers de novo agendamento ID {}: {}", salvo.getId(), e.getMessage());
        }

        return AgendamentoMapper.of(salvo);
    }

    @Transactional
    public DetalhesAgendamentoOutput putAgendamentoById(Long id, CadastroAgendamentoInput agendamento) {
        Agendamento existente = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));

        existente.setDataHora(agendamento.dataHora());
        existente.setStatus(agendamento.status());

        Usuario usuario = usuarioRepository.findByEmail(agendamento.emailUsuario())
                .orElseThrow(() -> new IllegalArgumentException("Usuário é obrigatório."));
        existente.setUsuario(usuario);

        Orcamento orcamento = orcamentoRepository.findByCodigoOrcamento(agendamento.codigoOrcamento())
                .orElseThrow(() -> new IllegalArgumentException("Orçamento não encontrado."));
        existente.setOrcamento(orcamento);

        // ATUALIZAR CAMPOS DE PAGAMENTO E TEMPO
        if (agendamento.tempoDuracao() != null) {
            existente.setTempoDuracao(agendamento.tempoDuracao());
        }
        if (agendamento.pagamentoFeito() != null) {
            existente.setPagamentoFeito(agendamento.pagamentoFeito());
        }
        if (agendamento.formaPagamento() != null) {
            existente.setFormaPagamento(agendamento.formaPagamento());
        }

        Agendamento salvo = repository.save(existente);
        notificacaoService.sincronizarLembrete(salvo);
        return AgendamentoMapper.of(salvo);
    }

    @Transactional
    public DetalhesAgendamentoOutput atualizarStatus(Long id, StatusAgendamento status) {
        Agendamento existente = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));

        existente.setStatus(status);
        Agendamento salvo = repository.save(existente);
        notificacaoService.sincronizarLembrete(salvo);
        return AgendamentoMapper.of(salvo);
    }

    @Transactional
    public void deleteAgendamentoById(Long id) {
        if (!repository.existsById(id)) {
            throw new IllegalArgumentException("Agendamento não encontrado.");
        }
        notificacaoService.cancelarLembretes(id);
        repository.deleteById(id);
        if (repository.existsById(id)) {
            throw new IllegalArgumentException("Erro ao excluir agendamento.");
        }
    }

    public boolean verificarCodigoOrcamento(String codigoOrcamento) {
        Optional<Orcamento> orcamento = orcamentoRepository.findByCodigoOrcamento(codigoOrcamento);
        if (orcamento.isEmpty()) {
            return false;
        }

        Optional<Agendamento> agendamento = repository.findByOrcamentoCodigoOrcamento(codigoOrcamento);
        return agendamento.isEmpty();
    }

    public List<String> getDatasOcupadas() {
        LocalDateTime hoje = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0);
        List<Agendamento> agendamentos = repository.findAll().stream()
                .filter(a -> a.getDataHora().isAfter(hoje) || a.getDataHora().isEqual(hoje))
                .toList();

        return agendamentos.stream()
                .map(a -> a.getDataHora().toLocalDate().toString())
                .distinct()
                .toList();
    }

    public DetalhesAgendamentoOutput getAgendamentoCompleto(Long id) {
        Agendamento agendamento = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));
        return AgendamentoMapper.of(agendamento);
    }

    public List<DetalhesAgendamentoOutput> getAgendamentosPorUsuario(Long usuarioId) {
        return repository.findByUsuarioId(usuarioId).stream().map(AgendamentoMapper::of).toList();
    }

    public DetalhesAgendamentoOutput atualizarOrcamento(Long agendamentoId, String codigoOrcamento) {
        Agendamento agendamento = repository.findById(agendamentoId)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));
        Orcamento orcamento = orcamentoRepository.findByCodigoOrcamento(codigoOrcamento)
                .orElseThrow(() -> new IllegalArgumentException("Orçamento não encontrado."));
        agendamento.setOrcamento(orcamento);
        Agendamento salvo = repository.save(agendamento);
        return AgendamentoMapper.of(salvo);
    }

    @Transactional
    public void adicionarMateriaisUsados(Long agendamentoId, AdicionarMateriaisRequest request) {
        log.info("Adicionando materiais usados ao agendamento ID: {}", agendamentoId);

        // 1. Buscar o agendamento
        Agendamento agendamento = repository.findById(agendamentoId)
                .orElseThrow(() -> new IllegalArgumentException("Agendamento não encontrado."));

        // 2. Buscar ou criar o relatório
        Relatorio relatorio = relatorioRepository.findByAgendamentoId(agendamentoId)
                .orElseGet(() -> {
                    log.info("Criando novo relatório para agendamento ID: {}", agendamentoId);
                    Relatorio novoRelatorio = new Relatorio();
                    novoRelatorio.setAgendamento(agendamento);
                    novoRelatorio.setUsuario(agendamento.getUsuario());
                    return relatorioRepository.save(novoRelatorio);
                });

        // 3. Remover materiais antigos (se existirem)
        equipamentoUsoRepository.deleteByRelatorioId(relatorio.getId());
        log.info("Materiais antigos removidos do relatório ID: {}", relatorio.getId());

        // 4. Adicionar novos materiais e atualizar estoque
        for (MaterialUsadoRequest material : request.materiais()) {
            Estoque equipamento = estoqueRepository.findById(material.materialId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Material não encontrado: " + material.materialId()));

            // Verificar se há estoque suficiente
            if (equipamento.getQuantidade() < material.quantidade()) {
                throw new IllegalArgumentException(
                        String.format("Estoque insuficiente para %s. Disponível: %.1f, Solicitado: %d",
                                equipamento.getNome(), equipamento.getQuantidade(), material.quantidade()));
            }

            // Criar registro de uso
            EquipamentoUso equipamentoUso = new EquipamentoUso();
            equipamentoUso.setEquipamento(equipamento);
            equipamentoUso.setQuantidade(material.quantidade());
            equipamentoUso.setRelatorio(relatorio);
            equipamentoUsoRepository.save(equipamentoUso);

            // Atualizar estoque (diminuir quantidade)
            equipamento.setQuantidade(equipamento.getQuantidade() - material.quantidade());
            estoqueRepository.save(equipamento);

            log.info("Material '{}' (qtd: {}) adicionado ao relatório ID: {}. Estoque atualizado: {}",
                    equipamento.getNome(), material.quantidade(), relatorio.getId(),
                    equipamento.getQuantidade());
        }
    }
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Transactional
    public DetalhesAgendamentoOutput finalizarAgendamento(
            Long id, FinalizarAgendamentoInput input) {

        Agendamento agendamento = entityManager.find(
                Agendamento.class, id,
                jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

        if (agendamento == null) {
            throw new IllegalArgumentException("Agendamento não encontrado.");
        }

        // Repetir a conclusão não desconta o estoque novamente.
        if (agendamento.getStatus() == StatusAgendamento.CONCLUIDO) {
            return AgendamentoMapper.of(agendamento);
        }

        if (agendamento.getStatus() != StatusAgendamento.CONFIRMADO
                && agendamento.getStatus() != StatusAgendamento.AGENDADO) {
            throw new IllegalArgumentException(
                    "Somente agendamentos confirmados podem ser concluídos.");
        }

        if (Boolean.TRUE.equals(input.pagamentoFeito())
                && (input.formaPagamento() == null
                || input.formaPagamento().isBlank())) {
            throw new IllegalArgumentException("Informe a forma de pagamento.");
        }

        var relatorioExistente = relatorioRepository.findByAgendamentoId(id);
        if (relatorioExistente.isPresent()
                && equipamentoUsoRepository.existsByRelatorioId(
                relatorioExistente.get().getId())) {
            throw new IllegalArgumentException(
                    "Esta sessão já possui materiais registrados. "
                            + "Confira o relatório antes de concluir para evitar baixa duplicada.");
        }

        java.util.Map<Long, Integer> totais = new java.util.TreeMap<>();
        for (MaterialUsadoRequest material : input.materiais()) {
            totais.merge(material.materialId(), material.quantidade(), Math::addExact);
        }

        // Bloqueia os materiais em ordem de ID para proteger o saldo concorrente.
        for (var entrada : totais.entrySet()) {
            Estoque material = entityManager.find(
                    Estoque.class, entrada.getKey(),
                    jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

            if (material == null) {
                throw new IllegalArgumentException(
                        "Material não encontrado: " + entrada.getKey());
            }

            if (material.getQuantidade() == null
                    || material.getQuantidade() < entrada.getValue()) {
                throw new IllegalArgumentException(
                        "Estoque insuficiente para " + material.getNome());
            }
        }

        var materiais = totais.entrySet().stream()
                .map(entrada -> new MaterialUsadoRequest(
                        entrada.getKey(), entrada.getValue()))
                .toList();

        adicionarMateriaisUsados(id, new AdicionarMateriaisRequest(materiais));

        agendamento.setTempoDuracao(input.tempoDuracao());
        agendamento.setPagamentoFeito(input.pagamentoFeito());
        agendamento.setFormaPagamento(
                Boolean.TRUE.equals(input.pagamentoFeito())
                        ? input.formaPagamento().trim() : null);
        agendamento.setStatus(StatusAgendamento.CONCLUIDO);
        notificacaoService.cancelarLembretes(id);

        repository.saveAndFlush(agendamento);
        return AgendamentoMapper.of(agendamento);
    }
}

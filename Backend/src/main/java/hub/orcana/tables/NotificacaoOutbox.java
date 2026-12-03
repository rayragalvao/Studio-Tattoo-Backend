package hub.orcana.tables;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

@Entity
@Table(name = "notificacao_outbox",
        uniqueConstraints = @UniqueConstraint(name = "uk_notificacao_chave_evento", columnNames = "chave_evento"),
        indexes = @Index(name = "idx_notificacao_status_disponivel", columnList = "status, disponivel_em"))
public class NotificacaoOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "chave_evento", nullable = false, length = 191)
    private String chaveEvento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private TipoNotificacao tipo;

    @Column(name = "agregado_id", nullable = false, length = 100)
    private String agregadoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AudienciaNotificacao audiencia;

    @Column(name = "usuario_destino")
    private Long usuarioDestino;

    @Column(nullable = false, length = 160)
    private String titulo;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String corpo;

    @Column(nullable = false, length = 255)
    private String rota;

    @Column(name = "data_agendamento")
    private LocalDateTime dataAgendamento;

    @Column(name = "disponivel_em", nullable = false)
    private LocalDateTime disponivelEm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusNotificacao status;

    @Column(nullable = false)
    private int tentativas;

    @Column(name = "bloqueado_ate")
    private LocalDateTime bloqueadoAte;

    @Column(name = "ultimo_erro", length = 1000)
    private String ultimoErro;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm;

    @Column(name = "enviado_em")
    private LocalDateTime enviadoEm;

    protected NotificacaoOutbox() {
    }

    public NotificacaoOutbox(String chaveEvento, TipoNotificacao tipo, String agregadoId,
                             AudienciaNotificacao audiencia, Long usuarioDestino, String titulo,
                             String corpo, String rota, LocalDateTime dataAgendamento,
                             LocalDateTime disponivelEm, LocalDateTime criadoEm) {
        this.chaveEvento = chaveEvento;
        this.tipo = tipo;
        this.agregadoId = agregadoId;
        this.audiencia = audiencia;
        this.usuarioDestino = usuarioDestino;
        this.titulo = titulo;
        this.corpo = corpo;
        this.rota = rota;
        this.dataAgendamento = dataAgendamento;
        this.disponivelEm = disponivelEm;
        this.criadoEm = criadoEm;
        this.status = StatusNotificacao.PENDENTE;
        this.tentativas = 0;
    }

    public Long getId() { return id; }
    public String getChaveEvento() { return chaveEvento; }
    public TipoNotificacao getTipo() { return tipo; }
    public String getAgregadoId() { return agregadoId; }
    public AudienciaNotificacao getAudiencia() { return audiencia; }
    public Long getUsuarioDestino() { return usuarioDestino; }
    public String getTitulo() { return titulo; }
    public String getCorpo() { return corpo; }
    public String getRota() { return rota; }
    public LocalDateTime getDataAgendamento() { return dataAgendamento; }
    public LocalDateTime getDisponivelEm() { return disponivelEm; }
    public StatusNotificacao getStatus() { return status; }
    public int getTentativas() { return tentativas; }
    public LocalDateTime getBloqueadoAte() { return bloqueadoAte; }

    public void reservar(LocalDateTime bloqueadoAte) {
        this.status = StatusNotificacao.PROCESSANDO;
        this.bloqueadoAte = bloqueadoAte;
        this.tentativas++;
    }

    public void marcarEnviado(LocalDateTime enviadoEm) {
        this.status = StatusNotificacao.ENVIADO;
        this.enviadoEm = enviadoEm;
        this.bloqueadoAte = null;
        this.ultimoErro = null;
    }

    public void reagendar(LocalDateTime disponivelEm, String erro) {
        this.status = this.tentativas >= 8 ? StatusNotificacao.FALHA : StatusNotificacao.PENDENTE;
        this.disponivelEm = disponivelEm;
        this.bloqueadoAte = null;
        this.ultimoErro = erro == null ? null : erro.substring(0, Math.min(erro.length(), 1000));
    }

    public void cancelar() {
        this.status = StatusNotificacao.CANCELADO;
        this.bloqueadoAte = null;
    }
}

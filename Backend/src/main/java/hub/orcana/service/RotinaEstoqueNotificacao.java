package hub.orcana.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
public class RotinaEstoqueNotificacao {

    private static final Logger log = LoggerFactory.getLogger(RotinaEstoqueNotificacao.class);

    private final NotificacaoService notificacaoService;

    public RotinaEstoqueNotificacao(NotificacaoService notificacaoService) {
        this.notificacaoService = notificacaoService;
    }

    @Scheduled(cron = "${notifications.stock.cron:0 30 20 * * *}",
            zone = "${notifications.time-zone:America/Sao_Paulo}")
    public void verificarEstoque() {
        log.info("Iniciando verificação diária de estoque baixo");
        notificacaoService.enfileirarResumoEstoqueBaixo();
    }
}

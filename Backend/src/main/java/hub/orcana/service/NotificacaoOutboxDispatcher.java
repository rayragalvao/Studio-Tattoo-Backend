package hub.orcana.service;

import hub.orcana.tables.NotificacaoOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "notifications.push.enabled", havingValue = "true")
public class NotificacaoOutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificacaoOutboxDispatcher.class);

    private final NotificacaoService notificacaoService;
    private final ExpoPushSender pushSender;

    public NotificacaoOutboxDispatcher(NotificacaoService notificacaoService, ExpoPushSender pushSender) {
        this.notificacaoService = notificacaoService;
        this.pushSender = pushSender;
    }

    @Scheduled(fixedDelayString = "${notifications.outbox.poll-ms:2000}")
    public void processar() {
        List<NotificacaoOutbox> lote = notificacaoService.reservarPendentes();
        for (NotificacaoOutbox notificacao : lote) {
            if (!notificacaoService.lembreteAindaValido(notificacao)) {
                notificacaoService.cancelarNotificacao(notificacao.getId());
                continue;
            }
            try {
                pushSender.enviar(notificacao);
                notificacaoService.marcarEnviada(notificacao.getId());
            } catch (RuntimeException erro) {
                log.error("Falha ao processar notificação {}", notificacao.getChaveEvento(), erro);
                notificacaoService.reagendarFalha(notificacao.getId(), erro);
            }
        }
    }
}

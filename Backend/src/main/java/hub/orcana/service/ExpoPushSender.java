package hub.orcana.service;

import com.fasterxml.jackson.databind.JsonNode;
import hub.orcana.tables.AudienciaNotificacao;
import hub.orcana.tables.DispositivoPush;
import hub.orcana.tables.NotificacaoOutbox;
import hub.orcana.tables.repository.DispositivoPushRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.net.http.HttpClient;
import java.time.Duration;

@Service
@ConditionalOnProperty(name = "notifications.push.enabled", havingValue = "true")
public class ExpoPushSender {

    private final RestClient restClient;
    private final String accessToken;
    private final DispositivoPushRepository dispositivoRepository;
    private final NotificacaoService notificacaoService;

    public ExpoPushSender(
            DispositivoPushRepository dispositivoRepository,
            NotificacaoService notificacaoService,
            @Value("${notifications.expo.access-token:}") String accessToken) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder()
                .baseUrl("https://exp.host")
                .requestFactory(requestFactory)
                .build();
        this.dispositivoRepository = dispositivoRepository;
        this.notificacaoService = notificacaoService;
        this.accessToken = accessToken;
    }

    public void enviar(NotificacaoOutbox notificacao) {
        List<DispositivoPush> dispositivos = notificacao.getAudiencia() == AudienciaNotificacao.ADMINISTRADORES
                ? dispositivoRepository.findDispositivosAtivosDosAdministradores()
                : dispositivoRepository.findDispositivosAtivosDoUsuario(notificacao.getUsuarioDestino());
        if (dispositivos.isEmpty()) {
            throw new IllegalStateException("Nenhum dispositivo push ativo encontrado para o destinatário.");
        }

        for (DispositivoPush dispositivo : dispositivos) {
            Map<String, Object> mensagem = Map.of(
                    "to", dispositivo.getToken(),
                    "title", notificacao.getTitulo(),
                    "body", notificacao.getCorpo(),
                    "sound", "default",
                    "data", Map.of(
                            "type", notificacao.getTipo().name(),
                            "entityId", notificacao.getAgregadoId(),
                            "route", notificacao.getRota(),
                            "eventId", notificacao.getChaveEvento()
                    )
            );

            var request = restClient.post()
                    .uri("/--/api/v2/push/send")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
            if (!accessToken.isBlank()) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
            }

            JsonNode resposta = request.body(mensagem).retrieve().body(JsonNode.class);
            if (resposta == null || resposta.has("errors")) {
                throw new IllegalStateException("Expo Push não retornou um ticket válido.");
            }
            JsonNode ticket = resposta.path("data");
            if (ticket != null && ticket.isArray()) {
                ticket = ticket.path(0);
            }
            String status = ticket.path("status").asText();
            if ("ok".equals(status)) {
                continue;
            }
            if (!"error".equals(status)) {
                throw new IllegalStateException("Expo Push retornou um ticket sem status.");
            }

            String codigoErro = ticket.path("details").path("error").asText();
            if ("DeviceNotRegistered".equals(codigoErro)) {
                notificacaoService.desativarDispositivo(dispositivo.getToken());
                continue;
            }
            throw new IllegalStateException("Expo Push recusou a mensagem: "
                    + ticket.path("message").asText("erro sem descrição"));
        }
    }
}

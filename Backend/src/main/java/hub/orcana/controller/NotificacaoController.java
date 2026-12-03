package hub.orcana.controller;

import hub.orcana.dto.notificacao.RegistrarDispositivoPushInput;
import hub.orcana.service.NotificacaoService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notificacoes")
public class NotificacaoController {

    private final NotificacaoService notificacaoService;

    public NotificacaoController(NotificacaoService notificacaoService) {
        this.notificacaoService = notificacaoService;
    }

    @PutMapping("/dispositivos")
    public ResponseEntity<Void> registrarDispositivo(
            @RequestBody @Valid RegistrarDispositivoPushInput input,
            Authentication authentication) {
        notificacaoService.registrarDispositivo(authentication.getName(), input.token());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/dispositivos")
    public ResponseEntity<Void> removerDispositivo(
            @RequestBody @Valid RegistrarDispositivoPushInput input,
            Authentication authentication) {
        notificacaoService.removerDispositivo(authentication.getName(), input.token());
        return ResponseEntity.noContent().build();
    }
}

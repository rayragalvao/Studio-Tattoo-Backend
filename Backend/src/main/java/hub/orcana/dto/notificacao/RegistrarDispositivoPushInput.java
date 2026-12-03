package hub.orcana.dto.notificacao;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrarDispositivoPushInput(
        @NotBlank @Size(max = 255) String token
) {
}

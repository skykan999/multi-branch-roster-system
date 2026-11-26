package tw.roster.app.controller;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tw.roster.app.service.LineNotifyService;

@RestController
@RequestMapping("/api/public/line")
public class LineWebhookController {
    private final LineNotifyService lineNotifyService;

    public LineWebhookController(LineNotifyService lineNotifyService) {
        this.lineNotifyService = lineNotifyService;
    }

    @PostMapping("/webhook")
    public ResponseEntity<String> webhook(@RequestBody(required = false) JsonNode payload) {
        if (payload != null && payload.has("events") && payload.get("events").isArray()) {
            for (JsonNode event : payload.get("events")) {
                JsonNode source = event.path("source");
                String type = source.path("type").asText("");
                if ("group".equals(type) && source.has("groupId")) {
                    lineNotifyService.recordWebhookGroup(source.get("groupId").asText(), "群組");
                } else if ("room".equals(type) && source.has("roomId")) {
                    lineNotifyService.recordWebhookGroup(source.get("roomId").asText(), "多人聊天室");
                } else if ("user".equals(type) && source.has("userId")) {
                    lineNotifyService.recordWebhookGroup(source.get("userId").asText(), "個人");
                }
            }
        }
        return ResponseEntity.ok("OK");
    }
}

package tw.roster.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tw.roster.app.domain.AppSetting;
import tw.roster.app.repository.AppSettingRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

@Service
public class LineNotifyService {
    private static final Logger log = LoggerFactory.getLogger(LineNotifyService.class);
    private static final String TOKEN_KEY = "LINE_CHANNEL_ACCESS_TOKEN";
    private static final String PUSH_URL = "https://api.line.me/v2/bot/message/push";

    private final AppSettingRepository settingRepository;
    private final BranchService branchService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Deque<DetectedGroup> recentGroups = new ConcurrentLinkedDeque<>();

    public LineNotifyService(AppSettingRepository settingRepository,
                             BranchService branchService,
                             ObjectMapper objectMapper) {
        this.settingRepository = settingRepository;
        this.branchService = branchService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Transactional(readOnly = true)
    public LineConfigStatus getConfigStatus() {
        String token = resolveToken();
        boolean configured = token != null && !token.isBlank();
        String masked = configured
                ? token.substring(0, Math.min(6, token.length())) + "••••" + token.substring(Math.max(0, token.length() - 4))
                : "";
        return new LineConfigStatus(configured, masked, new ArrayList<>(recentGroups));
    }

    @Transactional
    public void saveChannelAccessToken(String token) {
        String trimmed = token == null ? "" : token.trim();
        if (trimmed.isEmpty()) {
            settingRepository.deleteById(TOKEN_KEY);
            return;
        }
        if (trimmed.length() > 500) {
            throw new IllegalArgumentException("Channel Access Token 長度過長");
        }
        AppSetting setting = settingRepository.findById(TOKEN_KEY)
                .orElseGet(() -> new AppSetting(TOKEN_KEY, trimmed, LocalDateTime.now()));
        setting.updateValue(trimmed, LocalDateTime.now());
        settingRepository.save(setting);
    }

    public void recordWebhookGroup(String groupId, String sourceType) {
        if (groupId == null || groupId.isBlank()) return;
        recentGroups.removeIf(g -> g.groupId().equals(groupId));
        recentGroups.addFirst(new DetectedGroup(groupId, sourceType, LocalDateTime.now().toString()));
        while (recentGroups.size() > 15) {
            recentGroups.removeLast();
        }
    }

    public void pushToBranch(Long branchId, String message) {
        String token = resolveToken();
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("尚未設定 LINE Channel Access Token，請先至「班位與截止設定」完成 LINE 設定");
        }
        String targetId = branchService.findLineTargetId(branchId);
        if (targetId == null || targetId.isBlank()) {
            String branchName = branchService.findNameById(branchId);
            throw new IllegalArgumentException("分店「" + (branchName == null ? branchId : branchName)
                    + "」尚未綁定 LINE 群組 ID");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("推播訊息不可空白");
        }
        String text = message.length() > 4500 ? message.substring(0, 4490) + "\n…（內容過長已截斷）" : message;
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "to", targetId,
                    "messages", List.of(Map.of("type", "text", "text", text))
            ));
            HttpRequest request = HttpRequest.newBuilder(URI.create(PUSH_URL))
                    .timeout(Duration.ofSeconds(12))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalArgumentException("LINE 推播失敗（HTTP " + response.statusCode() + "）：" + response.body());
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("連線 LINE API 失敗：" + ex.getMessage());
        }
    }

    public void pushToBranchSilently(Long branchId, String message) {
        String token = resolveToken();
        String targetId = branchService.findLineTargetId(branchId);
        if (token == null || token.isBlank() || targetId == null || targetId.isBlank()) {
            return;
        }
        try {
            pushToBranch(branchId, message);
        } catch (Exception ex) {
            log.warn("LINE silent push failed for branch {}: {}", branchId, ex.getMessage());
        }
    }

    private String resolveToken() {
        return settingRepository.findById(TOKEN_KEY)
                .map(AppSetting::getSettingValue)
                .filter(v -> !v.isBlank())
                .orElseGet(() -> System.getenv("LINE_CHANNEL_ACCESS_TOKEN"));
    }

    public record DetectedGroup(String groupId, String sourceType, String detectedAt) { }

    public record LineConfigStatus(boolean configured, String maskedToken, List<DetectedGroup> recentGroups) { }
}

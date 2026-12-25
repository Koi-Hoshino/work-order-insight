package ticket.insight.workorder.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智谱 GLM OpenAI 兼容接口客户端（配置见 application.yml 中的 ai.base-url）。
 * 用 JDK 自带 HttpClient 发请求，不依赖 Spring 的 HTTP 客户端，换版本不会出兼容问题。
 */
@Component
public class SparkClient {

    @Value("${ai.base-url}")
    private String baseUrl;

    @Value("${ai.api-key}")
    private String apiKey;

    @Value("${ai.model}")
    private String model;

    @Value("${ai.enabled:true}")
    private boolean enabled;

    private final int timeoutSeconds;
    private final HttpClient httpClient;
    private final ObjectMapper mapper = new ObjectMapper();

    public SparkClient(@Value("${ai.timeout:60}") int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .build();
    }

    /** 未配置密钥时返回 false，上层据此走降级逻辑 */
    public boolean isEnabled() {
        return enabled && apiKey != null && !apiKey.trim().isEmpty() && !apiKey.contains("这里填");
    }

    public String getModel() {
        return model;
    }

    /** 一次对话调用，返回模型回复的纯文本 */
    public String chat(String systemPrompt, String userPrompt) {
        try {
            Map<String, Object> body = new HashMap<String, Object>();
            body.put("model", model);
            body.put("temperature", 0.1);
            body.put("max_tokens", 2000);

            List<Map<String, String>> messages = new ArrayList<Map<String, String>>();
            messages.add(message("system", systemPrompt));
            messages.add(message("user", userPrompt));
            body.put("messages", messages);

            String json = mapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            if (response.statusCode() != 200) {
                throw new RuntimeException("HTTP " + response.statusCode() + "：" + response.body());
            }

            JsonNode root = mapper.readTree(response.body());
            JsonNode error = root.path("error");
            if (!error.isMissingNode() && !error.isNull()) {
                throw new RuntimeException("模型返回错误：" + error.path("message").asText());
            }
            return root.path("choices").path(0).path("message").path("content").asText("");
        } catch (Exception e) {
            throw new RuntimeException("模型调用失败：" + e.getMessage(), e);
        }
    }

    private Map<String, String> message(String role, String content) {
        Map<String, String> m = new HashMap<String, String>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }
}

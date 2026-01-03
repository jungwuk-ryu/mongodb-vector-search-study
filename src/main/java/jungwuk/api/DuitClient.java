package jungwuk.api;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import jungwuk.model.Event;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public class DuitClient {
    private final String API_URL = System.getenv("DUIT_EVENTS_API_URL");
    private HttpClient client;

    public DuitClient() {
        if (API_URL == null) {
            throw new RuntimeException("DUIT_EVENTS_API_URL 환경 변수가 설정되지 않았습니다");
        }

        client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .build();
    }

    public List<Event> getAllEvents() throws RuntimeException, URISyntaxException, IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
        .uri(new URI(API_URL))
        .header("Content-Type", "application/json")
        .GET()
        .build();

        HttpResponse<String> response = client.send(req, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new RuntimeException("API 호출 실패");
        }

        ObjectMapper mapper = new ObjectMapper();
        JsonNode node = mapper.readTree(response.body());
        return mapper.readValue(
            node.get("content").toString(),
            new TypeReference<List<Event>>() {});
    }
}

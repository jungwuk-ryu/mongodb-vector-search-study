package jungwuk;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mongodb.client.AggregateIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.EmbeddingCreateParams;

import jungwuk.api.DuitClient;
import jungwuk.model.Event;

public class Application {
    private static Logger log = LoggerFactory.getLogger(Application.class);
    private static OpenAIClient openAIClient = OpenAIOkHttpClient.fromEnv();

    public static void main(String[] args) {
        String uri = System.getenv("MONGO_DRIVER_URI");
        if (uri == null) {
            throw new RuntimeException("MONGO_DRIVER_URI 환경 변수가 설정되지 않았습니다");
        }

        log.info("MongoDB에 연결 중...");
        try (MongoClient mongoClient = MongoClients.create(uri)) {
            log.info("MongoDB에 연결 성공");
            MongoDatabase database = mongoClient.getDatabase("data");
            MongoCollection<Document> collection = database.getCollection("event");

            if (collection.find().first() == null) {
                addEvents(collection);
            }

            try (Scanner sc = new Scanner(System.in)) {
                while (true) {
                    System.out.println("검색어 입력 : ");
                    String query = sc.nextLine();
                    List<String> titles = search(collection, query);
                    if (titles.isEmpty()) {
                        System.out.println("검색 결과가 없습니다");
                    } else {
                        System.out.println("검색 결과");
                        for (String title : titles) {
                            System.out.println("    - " + title);
                        }
                    }
                }
            } catch (Exception ex) {
                log.error("오류 발생 : {}", ex.toString());
            }
        } catch (Exception ex) {
            log.error("오류 발생 : {}", ex.toString());
        }
    }

    public static List<String> search(MongoCollection<Document> collection, String query) {
        List<Double> queryVector = makeEmbedding(query);

        Document vectorStage = new Document("$vectorSearch",
                new Document("index", "vector_index")
                        .append("path", "embedding")
                        .append("queryVector", queryVector)
                        .append("numCandidates", 100)
                        .append("limit", 5));

        Document projectStage = new Document("$project",
                new Document("title", 1)
                        .append("score", new Document("$meta", "vectorSearchScore")));

        AggregateIterable<Document> results = collection.aggregate(Arrays.asList(vectorStage, projectStage));

        return results.into(new ArrayList<>()).stream().map(e -> e.getString("title") + " { " + e.getDouble("score") + " }").toList();
    }

    public static void addEvents(MongoCollection<Document> collection)
            throws RuntimeException, URISyntaxException, IOException, InterruptedException {
        log.warn("{}에 행사 정보를 추가합니다", collection.getNamespace().toString());

        DuitClient duitClient = new DuitClient();
        log.info("행사 목록 받아오는 중");
        List<Event> events = duitClient.getAllEvents();

        if (events.isEmpty()) {
            throw new RuntimeException("행사 목록이 없습니다");
        }

        log.info("임베딩 생성 중");
        List<List<Double>> data = makeEmbedding(events.stream().map(e -> e.title + "\n\n행사 유형 : " + e.eventType).toList());

        log.info("DB에 데이터 추가 중");
        List<Document> documents = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            Event e = events.get(i);
            documents.add(new Document()
                    .append("id", e.id)
                    .append("title", e.title)
                    .append("eventType", e.eventType)
                    .append("embedding", data.get(i)));
        }

        collection.insertMany(documents);
        log.info("DB에 데이터 추가 완료");
    }

    public static List<Double> makeEmbedding(String content) {
        EmbeddingCreateParams params = EmbeddingCreateParams.builder()
                .model("text-embedding-3-small")
                .input(content)
                .build();

        CreateEmbeddingResponse res = openAIClient.embeddings().create(params);
        return res.data().get(0)
            .embedding().stream().map(Float::doubleValue).toList();
    }

    public static List<List<Double>> makeEmbedding(List<String> contents) {
        EmbeddingCreateParams params = EmbeddingCreateParams.builder()
                .model("text-embedding-3-small")
                .inputOfArrayOfStrings(contents)
                .build();

        CreateEmbeddingResponse res = openAIClient.embeddings().create(params);
        return res.data().stream()
            .map(d -> d.embedding().stream().map(Float::doubleValue).toList())
            .toList();
    }
}
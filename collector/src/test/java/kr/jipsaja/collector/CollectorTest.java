package kr.jipsaja.collector;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 아래 응답은 공개된 필드 이름으로 만든 시험용 자료다. 실제 거래가 아니다. */
class CollectorTest {
    HttpServer server;
    final ConcurrentLinkedQueue<String> queries = new ConcurrentLinkedQueue<>();
    volatile String body;
    volatile int failures;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            queries.add(exchange.getRequestURI().getRawQuery());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(failures-- > 0 ? 500 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    TradeApi api(String key) {
        return new TradeApi("http://127.0.0.1:" + server.getAddress().getPort() + "/", key, Duration.ZERO);
    }

    static String item(String apt, String price, int day, String extra) {
        return "<item><aptNm>" + apt + "</aptNm><umdNm>시험동</umdNm><jibun>1</jibun><excluUseAr>84.97</excluUseAr>"
                + "<buildYear>2010</buildYear><floor>7</floor><dealYear>2026</dealYear><dealMonth>12</dealMonth><dealDay>"
                + day + "</dealDay><dealAmount>" + price + "</dealAmount>" + extra + "</item>";
    }

    static String response(int total, String... items) {
        return "<response><header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header><body><items>"
                + String.join("", items) + "</items><totalCount>" + total + "</totalCount></body></response>";
    }

    @Test
    void 해제거래와_직거래는_빼고_읽는다() throws Exception {
        var page = TradeXml.parse(response(4,
                item("가", " 85,000", 3, "<cdealType> </cdealType><dealingGbn>중개거래</dealingGbn>"),
                item("나", "90,000", 4, "<cdealType>O</cdealType><cdealDay>26.12.20</cdealDay>"),
                item("다", "50,000", 5, "<dealingGbn>직거래</dealingGbn>")));
        assertEquals(1, page.trades().size());
        assertEquals(85_000, page.trades().getFirst().priceMan());
        assertEquals(LocalDate.of(2026, 12, 3), page.trades().getFirst().date());
    }

    @Test
    void 인증키_오류를_알려준다() {
        var e = assertThrows(IOException.class, () -> TradeXml.parse("<OpenAPI_ServiceResponse><cmmMsgHeader>"
                + "<returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg>"
                + "<returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"));
        assertTrue(e.getMessage().contains("30 SERVICE_KEY_IS_NOT_REGISTERED_ERROR"));
        assertThrows(IOException.class, () -> TradeXml.parse("Unauthorized"));
    }

    @Test
    void 같은_단지는_최근_거래로_묶어_저장한다(@TempDir Path out) throws Exception {
        body = response(2, item("시험\"아파트", "80,000", 1, ""), item("시험\"아파트", "82,000", 9, ""));
        failures = 1; // 첫 요청은 500이지만 다시 시도해 성공한다
        Main.collect(api("a+b/c=="), List.of(new Region("11680", "서울", "강남구", "REGULATED")),
                LocalDate.of(2027, 1, 5), out);

        String homes = Files.readString(out.resolve("11680.json"));
        assertTrue(homes.contains("{\"n\":\"시험\\\"아파트\",\"d\":\"시험동\",\"m\":84.97,\"y\":2010,\"f\":7,"
                + "\"t\":\"2026-12-09\",\"p\":82000,\"c\":8}"), homes);
        assertTrue(Files.readString(out.resolve("index.json")).contains("\"homes\":1"));
        assertEquals(5, queries.size());
        assertTrue(queries.peek().startsWith("serviceKey=a%2Bb%2Fc%3D%3D&LAWD_CD=11680&DEAL_YMD=202701"));
        assertTrue(queries.stream().anyMatch(q -> q.contains("DEAL_YMD=202610")));
    }

    @Test
    void 여러_쪽을_모두_읽는다() throws Exception {
        body = response(1500, item("가", "1,000", 1, ""));
        assertEquals(2, api("k").trades("11680", java.time.YearMonth.of(2026, 12)).size());
    }

    @Test
    void 거래가_하나도_없으면_실패한다(@TempDir Path out) {
        body = response(0);
        assertThrows(IOException.class, () -> Main.collect(api("k"),
                List.of(new Region("1", "가", "나", "LOCAL")), LocalDate.of(2027, 1, 5), out));
        assertFalse(Files.exists(out.resolve("index.json")));
    }

    @Test
    void 지역_목록() throws Exception {
        var regions = Region.loadAll();
        assertEquals(regions.size(), regions.stream().map(Region::code).distinct().count());
        assertTrue(regions.stream().allMatch(r -> r.code().matches("\\d{5}")));
        assertEquals(25, regions.stream().filter(r -> r.province().equals("서울")).count());
        assertEquals(15, regions.stream().filter(r -> r.province().equals("경기") && r.area().equals("REGULATED")).count());
        for (Region r : regions) assertTrue(List.of("REGULATED", "CAPITAL").contains(r.area()));
    }
}

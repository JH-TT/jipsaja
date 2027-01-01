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

    static Place place(Place.Kind kind, double lat, double lon, String name) {
        return new Place(kind, "11680", lat, lon, name);
    }

    static Trade trade(String dong, String apt) {
        return new Trade(dong, "1", apt, 84.9, 2010, 7, LocalDate.of(2026, 12, 1), 80_000);
    }

    @Test
    void 이름으로_단지_위치를_찾는다() {
        var locator = new Locator(List.of(
                place(Place.Kind.DONG, 37.50, 127.05, "대치동"), place(Place.Kind.DONG, 37.52, 127.10, "먼동"),
                place(Place.Kind.APT, 37.501, 127.051, "대치 시험마을 1단지"),
                place(Place.Kind.APT, 37.503, 127.052, "대치 시험마을 2단지"),
                place(Place.Kind.APT, 37.60, 127.05, "같은이름"),
                place(Place.Kind.APT, 37.500, 127.05, "둘"), place(Place.Kind.APT, 37.515, 127.05, "둘"),
                place(Place.Kind.APT, 37.500, 127.05, "101동")));
        assertEquals(37.503, locator.find("11680", trade("대치동", "시험마을(2단지)"), false).lat(), 1e-9);
        assertEquals(37.501, locator.find("11680", trade("대치동", "대치시험마을1"), false).lat(), 1e-9);
        assertEquals(37.502, locator.find("11680", trade("대치동", "시험마을"), false).lat(), 1e-9, "두 단지의 가운데");
        assertNull(locator.find("11680", trade("대치동", "시험마을(5단지)"), false));
        assertEquals("sk뷰", Locator.normalize("에스케이 VIEW 아파트 101동~103동"));
        assertEquals("은마", Locator.normalize("은마(103동)"));
        assertNull(locator.find("11680", trade("대치동", "시험마을3단지"), false), "단지 번호가 다르면 다른 곳이다");
        assertNull(locator.find("11680", trade("먼동", "시험마을1단지"), false), "다른 동의 같은 이름은 쓰지 않는다");
        assertNull(locator.find("11680", trade("대치동", "같은이름"), false), "동에서 너무 멀다");
        assertNull(locator.find("11680", trade("대치동", "둘"), false), "후보가 서로 떨어져 있으면 포기한다");
        assertEquals(37.501, locator.find("11680", trade("대치동", "대치1단지시험마을(12-3)"), false).lat(), 1e-9);
        assertNull(locator.find("11680", trade("대치동", "대치1단지시험마을(12-3)"), true), "지번만 다른 같은 이름이 있다");
        assertNull(locator.find("11740", trade("대치동", "시험마을1단지"), false));
    }

    @Test
    void 재건축_구역을_단지와_이름으로_맞춘다() {
        var projects = new Projects(List.of(new Projects.Project("11680", "대치우성1차아파트", 5),
                new Projects.Project("11680", "하안주공6,7단지", 2), new Projects.Project("11680", "1구역(시험삼성2차)", 3),
                new Projects.Project("11680", "현대아파트", 4), new Projects.Project("11680", "겹침아파트재건축정비사업", 4),
                new Projects.Project("11680", "새집아파트", 7), new Projects.Project("11740", "은마아파트", 4)));
        var trades = List.of(old("대치동", "우성1", 1984), old("하안동", "주공6", 1990), old("하안동", "주공7(고층)", 1990),
                old("시험동", "삼성2차", 1994), old("대치동", "현대", 1990), old("가동", "겹침", 1990), old("나동", "겹침", 1990),
                old("대치동", "새집", 2024), old("대치동", "은마", 1979));
        assertEquals(List.of("[\"대치동\",\"우성1\",5,\"대치우성1차아파트\"]", "[\"하안동\",\"주공6\",2,\"하안주공6,7단지\"]",
                "[\"하안동\",\"주공7(고층)\",2,\"하안주공6,7단지\"]", "[\"시험동\",\"삼성2차\",3,\"1구역(시험삼성2차)\"]"),
                projects.json(new Region("11680", "서울", "강남구", "REGULATED"), trades), "흔한 이름, 겹치는 이름, 새 단지, 다른 지역은 뺀다");
    }

    static Trade old(String dong, String apt, int year) {
        return new Trade(dong, "1", apt, 84.9, year, 7, LocalDate.of(2026, 12, 1), 80_000);
    }

    @Test
    void 가장_가까운_시설을_찾는다() {
        var home = place(Place.Kind.APT, 37.5, 127, "집");
        var near = new Surroundings(List.of(place(Place.Kind.PARK, 37.51, 127, "먼 공원"),
                place(Place.Kind.PARK, 37.5, 127.005, "가까운 공원"), place(Place.Kind.SUBWAY, 37.54, 127, "먼 역"))).nearest(home);
        assertEquals("가까운 공원", near.get(Place.Kind.PARK).name());
        assertFalse(near.containsKey(Place.Kind.SUBWAY), "3km보다 멀면 없는 것으로 본다");
        assertEquals(441, home.metersTo(near.get(Place.Kind.PARK)), 2);
    }

    @Test
    void 위치_자료를_시군구별로_읽는다() {
        var places = PlaceUpdater.read(Place.Kind.APT, java.util.Map.of("강남구", "11680", "강동구", "11740"), """
                37.49\t127.06\t\tadministrative\t강남구
                37.50\t127.06\t\t\t은마아파트
                37.50\t127.06\t\t\t101동
                37.49\t127.05\t\tadministrative\t대치1동
                37.53\t127.12\t\tadministrative\t강동구
                37.52\t127.13\tquarter\t\t둔촌동
                """);
        assertEquals(List.of("APT\t11680\t37.50000\t127.06000\t은마아파트", "DONG\t11680\t37.49000\t127.05000\t대치1동",
                "DONG\t11740\t37.52000\t127.13000\t둔촌동"), places.stream().map(Place::tsv).toList());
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
                List.of(place(Place.Kind.APT, 37.5, 127, "시험 아파트"), place(Place.Kind.SCHOOL, 37.501, 127, "시험초등학교")),
                new Parcels(List.of()), LocalDate.of(2027, 1, 5), out);

        String homes = Files.readString(out.resolve("11680.json"));
        assertTrue(homes.contains("{\"n\":\"시험\\\"아파트\",\"d\":\"시험동\",\"m\":84.97,\"y\":2010,"
                + "\"p\":82000,\"c\":8,\"h\":[[\"2026-12-09\",82000,7],"), homes);
        assertTrue(homes.contains("\"a\":[37.50000,127.00000],\"e\":[0,[111,\"시험초등학교\"],0,0,0]}"), homes);
        String index = Files.readString(out.resolve("index.json"));
        assertTrue(index.contains("\"homes\":1,\"mid\":[82000,0,82000,0],\"at\":[37.50000,127.00000]"), index);
        assertEquals(5, queries.size());
        assertTrue(queries.peek().startsWith("serviceKey=a%2Bb%2Fc%3D%3D&LAWD_CD=11680&DEAL_YMD=202701"));
        assertTrue(queries.stream().anyMatch(q -> q.contains("DEAL_YMD=202610")));
    }

    @Test
    void 지번으로_찾은_위치가_이름보다_먼저다(@TempDir Path out) throws Exception {
        body = response(1, item("시험아파트", "80,000", 1, ""));
        String jibun = api("k").trades("11680", java.time.YearMonth.of(2026, 12)).getFirst().jibun();
        Main.collect(api("k"), List.of(new Region("11680", "서울", "강남구", "REGULATED")),
                List.of(place(Place.Kind.APT, 37.5, 127, "시험아파트")),
                new Parcels(List.of("# 설명", "11680\t시험동\t" + jibun + "\t37.51000\t127.01000")),
                LocalDate.of(2027, 1, 5), out);
        assertTrue(Files.readString(out.resolve("11680.json")).contains("\"a\":[37.51000,127.01000]"));
    }

    @Test
    void 지적도의_동_이름과_좌표를_바꾼다() {
        assertEquals("청운동", ParcelUpdater.dong("서울특별시 종로구 청운동"));
        assertEquals("구미동", ParcelUpdater.dong("경기도 성남시 분당구 구미동"));
        assertEquals("조리읍 봉일천리", ParcelUpdater.dong("경기도 파주시 조리읍 봉일천리"));
        double[] origin = ParcelUpdater.toDegrees(200_000, 600_000);
        assertEquals(38, origin[0], 1e-7);
        assertEquals(127, origin[1], 1e-7);
    }

    @Test
    void 환승역은_한_점으로_합친다() {
        var stations = Stations.merge(List.of(place(Place.Kind.SUBWAY, 37.39437, 127.11115, "판교(판교테크노밸리)"),
                place(Place.Kind.SUBWAY, 37.39472, 127.11153, "판교"), place(Place.Kind.SUBWAY, 37.34904, 126.80887, "달미역"),
                place(Place.Kind.SUBWAY, 37.555, 126.937, "신촌"), place(Place.Kind.SUBWAY, 37.560, 126.943, "신촌"),
                place(Place.Kind.SCHOOL, 37.5, 127, "시험초등학교")));
        assertEquals(List.of("판교역", "달미역", "신촌역", "신촌역"), stations.stream().map(Place::name).toList());
        assertTrue(Stations.geoJson(List.of(place(Place.Kind.SUBWAY, 37.5, 127, "가")))
                .contains("\"coordinates\":[127.00000,37.50000]},\"properties\":{\"name\":\"가역\"}"));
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
                List.of(new Region("1", "가", "나", "LOCAL")), List.of(), new Parcels(List.of()),
                LocalDate.of(2027, 1, 5), out));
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

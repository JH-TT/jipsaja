package kr.jipsaja.collector;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import kr.jipsaja.collector.Place.Kind;

/**
 * 단지와 생활시설의 위치를 OpenStreetMap(Overpass API)에서 받아 places.tsv로 저장한다.
 * 위치는 자주 바뀌지 않으므로 매일 돌리지 않고, 몇 달에 한 번 직접 실행해 결과를 커밋한다.
 * 사용법: PlaceUpdater [저장할 파일]
 */
public final class PlaceUpdater {
    private static final String URL = "https://overpass-api.de/api/interpreter";
    private static final String BOX = "(36.85,125.9,38.35,127.9)"; // 수도권
    private static final Map<String, String> PROVINCES =
            Map.of("서울", "서울특별시", "경기", "경기도", "인천", "인천광역시");
    private static final Map<Kind, String> FACILITIES = Map.of(
            Kind.SUBWAY, "nwr[railway=station][station~\"subway|light_rail\"][name]BOX;nwr[railway=station][subway=yes][name]BOX;"
                    + "nwr[railway=station][train=yes][name]BOX;",
            Kind.SCHOOL, "nwr[amenity=school][name~\"초등학교|초교\"]BOX;",
            Kind.MART, "nwr[shop~\"^(supermarket|mall|department_store)$\"][name]BOX;",
            Kind.PARK, "nwr[leisure=park][name]BOX;",
            Kind.HOSPITAL, "nwr[amenity~\"^(hospital|clinic)$\"][name]BOX;");

    private final HttpClient http = HttpClient.newHttpClient();

    private PlaceUpdater() {}

    public static void main(String[] args) throws Exception {
        var updater = new PlaceUpdater();
        var lines = new TreeSet<String>();
        for (var facility : FACILITIES.entrySet()) {
            lines.addAll(updater.query(facility.getKey(), "", "(" + facility.getValue().replace("BOX", BOX) + ");"));
        }
        for (Region region : Region.loadAll()) {
            String name = region.name().substring(region.name().indexOf(' ') + 1);
            String area = "area[admin_level=4][name=\"" + PROVINCES.get(region.province()) + "\"]->.p;"
                    + "rel(area.p)[boundary=administrative][name=\"" + name + "\"];map_to_area->.a;";
            lines.addAll(updater.query(Kind.APT, region.code(), area
                    + "(wr(area.a)[building=apartments][name];nwr(area.a)[landuse=residential][name];"
                    + "nwr(area.a)[residential][name];"
                    + "rel(area.a)[boundary=administrative][admin_level~\"^(8|9|10)$\"][name];"
                    + "node(area.a)[place~\"^(suburb|quarter|neighbourhood|village|town)$\"][name];);"));
        }
        Path out = Path.of(args.length > 0 ? args[0] : "collector/src/main/resources/places.tsv");
        Files.writeString(out, "# (c) OpenStreetMap contributors, ODbL 1.0\n" + String.join("\n", lines) + "\n");
        System.out.println("저장 완료: " + lines.size() + "곳");
    }

    private List<String> query(Kind kind, String region, String body) throws IOException, InterruptedException {
        String ql = "[out:csv(::lat,::lon,place,boundary,name;false;\"\\t\")][timeout:180];" + body + "out center;";
        var request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofMinutes(4))
                .header("User-Agent", "jipsaja-place-updater")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("data=" + URLEncoder.encode(ql, StandardCharsets.UTF_8)))
                .build();
        for (int attempt = 1; ; attempt++) {
            String problem;
            String csv = null;
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                problem = "HTTP " + response.statusCode();
                if (response.statusCode() == 200 && !response.body().contains("runtime error")) csv = response.body();
            } catch (IOException e) {
                problem = e.toString();
            }
            if (csv != null) {
                List<String> found = csv.lines().map(line -> line.split("\t", 5))
                        .filter(c -> c.length == 5 && !c[0].isBlank() && !c[4].isBlank())
                        .filter(c -> !c[4].strip().matches("[0-9A-Za-z-]{1,4}동?")) // "101동" 같은 건물 번호
                        .map(c -> new Place(kind == Kind.APT && !(c[2] + c[3]).isBlank() ? Kind.DONG : kind, region,
                                Double.parseDouble(c[0]), Double.parseDouble(c[1]), c[4].strip()).tsv())
                        .toList();
                System.out.println(kind + " " + region + " " + found.size());
                Thread.sleep(1_000); // 무료 공용 서버라 천천히 묻는다
                return found;
            }
            System.out.println(kind + " " + region + " 다시 시도: " + problem);
            if (attempt == 6) throw new IOException("Overpass 요청 실패: " + problem);
            Thread.sleep(Duration.ofSeconds(20L * attempt));
        }
    }
}

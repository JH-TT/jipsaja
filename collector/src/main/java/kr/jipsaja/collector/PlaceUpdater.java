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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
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
        var places = new ArrayList<Place>();
        for (var facility : FACILITIES.entrySet()) {
            places.addAll(read(facility.getKey(), Map.of(),
                    updater.query("(" + facility.getValue().replace("BOX", BOX) + ");out center;")));
        }
        for (var province : PROVINCES.entrySet()) {
            Map<String, String> codes = Region.loadAll().stream().filter(r -> r.province().equals(province.getKey()))
                    .collect(Collectors.toMap(r -> r.name().substring(r.name().indexOf(' ') + 1), Region::code));
            // 시군구마다 그 경계(relation)를 먼저 쓰고 이어서 안에 있는 단지와 동을 쓴다
            List<Place> found = read(Kind.APT, codes, updater.query(
                    "area[admin_level=4][name=\"" + province.getValue() + "\"]->.p;"
                    + "rel(area.p)[boundary=administrative][name~\"^(" + String.join("|", codes.keySet()) + ")$\"]->.r;"
                    + "foreach.r->.x(.x out center;.x map_to_area->.a;"
                    + "(wr(area.a)[building=apartments][name];nwr(area.a)[landuse=residential][name];"
                    + "nwr(area.a)[residential][name];"
                    + "rel(area.a)[boundary=administrative][admin_level~\"^(8|9|10)$\"][name];"
                    + "node(area.a)[place~\"^(suburb|quarter|neighbourhood|village|town)$\"][name];);out center;);"));
            places.addAll(found);
            var seen = found.stream().map(Place::region).collect(Collectors.toSet());
            codes.forEach((name, code) -> { if (!seen.contains(code)) System.out.println("찾지 못한 시군구: " + name); });
        }
        var lines = places.stream().map(Place::tsv).collect(Collectors.toCollection(TreeSet::new));
        Path out = Path.of(args.length > 0 ? args[0] : "collector/src/main/resources/places.tsv");
        Files.writeString(out, "# (c) OpenStreetMap contributors, ODbL 1.0\n" + String.join("\n", lines) + "\n");
        System.out.println("저장 완료: " + lines.size() + "곳");
    }

    /** codes(시군구 이름 → 코드)가 있으면, 시군구 이름이 나온 줄부터는 그 시군구에 속한 것으로 읽는다. */
    static List<Place> read(Kind kind, Map<String, String> codes, String csv) {
        var places = new ArrayList<Place>();
        String region = "";
        for (String line : csv.lines().toList()) {
            String[] c = line.split("\t", 5);
            if (c.length < 5 || c[0].isBlank()) continue;
            String name = c[4].strip();
            boolean boundary = c[3].equals("administrative");
            if (boundary && codes.containsKey(name)) {
                region = codes.get(name);
            } else if (wanted(kind, name) && !name.matches("[0-9A-Za-z-]{0,4}동?|.*레일바이크.*")) { // "101동" 같은 건물 번호는 뺀다
                places.add(new Place(boundary || kind == Kind.APT && !c[2].isBlank() ? Kind.DONG : kind, region,
                        Double.parseDouble(c[0]), Double.parseDouble(c[1]), name));
            }
        }
        System.out.println(kind + " " + places.size());
        return places;
    }

    /** 의원은 지도에 일부만 올라 있어 거리를 재면 틀리므로 병원만 쓴다. 마트로 잘못 적힌 편의점도 뺀다. */
    private static boolean wanted(Kind kind, String name) {
        return switch (kind) {
            case HOSPITAL -> name.matches(".*(병원|의료원).*")
                    && !name.matches(".*(치과|한방|한의|동물|요양|정신|알콜|알코올|의원|약국|장례|주차).*");
            case MART -> !name.matches("(?i).*(GS ?25|CU|씨유|세븐 ?일레븐|7-?eleven|이마트 ?24|편의점|미니스톱|하이마트|귀금속|디지털프라자|베스트샵).*");
            default -> true;
        };
    }

    private String query(String body) throws IOException, InterruptedException {
        String ql = "[out:csv(::lat,::lon,place,boundary,name;false;\"\t\")][timeout:300];" + body;
        var request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofMinutes(6))
                .header("User-Agent", "jipsaja-place-updater")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("data=" + URLEncoder.encode(ql, StandardCharsets.UTF_8)))
                .build();
        for (int attempt = 1; ; attempt++) {
            Thread.sleep(Duration.ofSeconds(attempt == 1 ? 10 : 60)); // 무료 공용 서버라 천천히 묻는다
            String problem;
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200 && !response.body().contains("runtime error")) return response.body();
                problem = "HTTP " + response.statusCode() + " " + response.body().lines()
                        .filter(line -> line.contains("rror")).findFirst().orElse("");
            } catch (IOException e) {
                problem = e.toString();
            }
            System.out.println("다시 시도: " + problem);
            if (attempt == 3) throw new IOException("Overpass 요청 실패: " + problem);
        }
    }
}

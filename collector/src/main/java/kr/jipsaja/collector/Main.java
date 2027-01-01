package kr.jipsaja.collector;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 최근 실거래를 모아 앱이 읽는 JSON 파일로 저장한다. 사용법: Main [저장할 폴더] */
public final class Main {
    private static final int MONTHS = 4; // 신고 기한이 계약 후 30일이라 이번 달만으로는 부족하다

    private Main() {}

    public static void main(String[] args) throws Exception {
        String key = System.getenv("DATA_GO_KR_KEY");
        if (key == null || key.isBlank()) {
            System.err.println("환경 변수 DATA_GO_KR_KEY에 공공데이터포털 인증키를 넣어 주세요.");
            System.exit(2);
        }
        var api = new TradeApi(TradeApi.DEFAULT_URL, key.strip(), Duration.ofSeconds(2));
        collect(api, Region.loadAll(), Place.loadAll(), Parcels.load(),
                LocalDate.now(ZoneId.of("Asia/Seoul")), Path.of(args.length > 0 ? args[0] : "data"));
    }

    static void collect(TradeApi api, List<Region> regions, List<Place> places, Parcels parcels,
            LocalDate today, Path out) throws IOException, InterruptedException {
        Files.createDirectories(out);
        Files.writeString(out.resolve("stations.geojson"), Stations.geoJson(places));
        List<String> index = new ArrayList<>();
        var locator = new Locator(places);
        var surroundings = new Surroundings(places);
        var projects = Projects.loadAll();
        List<String> stages = new ArrayList<>();
        int total = 0;
        int located = 0;
        for (Region region : regions) {
            List<Trade> trades = new ArrayList<>();
            for (int back = 0; back < MONTHS; back++) {
                trades.addAll(api.trades(region.code(), YearMonth.from(today).minusMonths(back)));
            }
            List<Home> homes = Home.group(trades);
            if (homes.isEmpty()) System.out.println("거래 없음: " + region.name());
            total += homes.size();
            List<String> rebuilding = projects.json(region, homes.stream().map(Home::latest).toList());
            if (!rebuilding.isEmpty()) stages.add("\"" + region.code() + "\":[" + String.join(",", rebuilding) + "]");
            List<String> rows = new ArrayList<>();
            List<Place> spots = new ArrayList<>();
            Map<String, Long> names = homes.stream().map(Home::latest)
                    .collect(Collectors.groupingBy(Locator::twinKey, Collectors.mapping(Trade::apt,
                            Collectors.collectingAndThen(Collectors.toSet(), set -> (long) set.size()))));
            for (Home home : homes) {
                boolean twins = names.get(Locator.twinKey(home.latest())) > 1;
                Place at = parcels.find(region.code(), home.latest());
                if (at == null) at = locator.find(region.code(), home.latest(), twins);
                if (at != null) spots.add(at);
                rows.add(home.json(at, surroundings));
            }
            located += spots.size();
            Files.writeString(out.resolve(region.code() + ".json"), "[\n" + String.join(",\n", rows) + "\n]\n");
            index.add("{\"code\":\"" + region.code() + "\",\"province\":" + Json.string(region.province())
                    + ",\"name\":" + Json.string(region.name()) + ",\"area\":\"" + region.area()
                    + "\",\"homes\":" + homes.size()
                    + ",\"mid\":" + medians(homes) + area(spots) + "}");
        }
        // 전부 0건이면 지역 코드나 API가 바뀐 것이다. 빈 자료로 덮어쓰지 않도록 색인을 남기지 않고 실패시킨다.
        if (total == 0) throw new IOException("모든 지역에서 거래를 찾지 못했습니다");
        Files.writeString(out.resolve("projects.json"), "{\n" + String.join(",\n", stages) + "\n}\n");
        Files.writeString(out.resolve("index.json"), "{\"updated\":\"" + today + "\",\"months\":" + MONTHS
                + ",\"regions\":[\n" + String.join(",\n", index) + "\n]}\n");
        System.out.println("저장 완료: 지역 " + regions.size() + "곳, 단지·면적 " + total + "개, 위치를 찾은 것 " + located + "개");
    }

    /** 면적대별 거래가 중간값(만원): 전체, 60㎡ 이하, 60~85㎡, 85㎡ 초과. homes.js의 SIZES와 순서가 같다. */
    private static String medians(List<Home> homes) {
        double[][] sizes = {{0, 999}, {0, 60}, {60, 85}, {85, 999}};
        return Arrays.stream(sizes).map(size -> {
            long[] prices = homes.stream().map(Home::latest)
                    .filter(t -> t.areaM2() > size[0] && t.areaM2() <= size[1])
                    .mapToLong(Trade::priceMan).sorted().toArray();
            return String.valueOf(prices.length == 0 ? 0 : prices[prices.length / 2]);
        }).collect(Collectors.joining(",", "[", "]"));
    }

    /** 지도에 쓸 가운데 점(at)과 범위(box: 남, 서, 북, 동). 위치를 아는 단지가 없으면 비운다. */
    private static String area(List<Place> spots) {
        if (spots.isEmpty()) return "";
        DoubleSummaryStatistics lat = spots.stream().mapToDouble(Place::lat).summaryStatistics();
        DoubleSummaryStatistics lon = spots.stream().mapToDouble(Place::lon).summaryStatistics();
        return ",\"at\":[%.5f,%.5f],\"box\":[%.5f,%.5f,%.5f,%.5f]".formatted(lat.getAverage(), lon.getAverage(),
                lat.getMin(), lon.getMin(), lat.getMax(), lon.getMax());
    }
}

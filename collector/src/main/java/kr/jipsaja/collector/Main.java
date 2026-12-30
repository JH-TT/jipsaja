package kr.jipsaja.collector;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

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
        collect(api, Region.loadAll(), LocalDate.now(ZoneId.of("Asia/Seoul")), Path.of(args.length > 0 ? args[0] : "data"));
    }

    static void collect(TradeApi api, List<Region> regions, LocalDate today, Path out)
            throws IOException, InterruptedException {
        Files.createDirectories(out);
        List<String> index = new ArrayList<>();
        int total = 0;
        for (Region region : regions) {
            List<Trade> trades = new ArrayList<>();
            for (int back = 0; back < MONTHS; back++) {
                trades.addAll(api.trades(region.code(), YearMonth.from(today).minusMonths(back)));
            }
            List<Home> homes = Home.group(trades);
            if (homes.isEmpty()) System.out.println("거래 없음: " + region.name());
            total += homes.size();
            Files.writeString(out.resolve(region.code() + ".json"),
                    "[\n" + String.join(",\n", homes.stream().map(Home::json).toList()) + "\n]\n");
            index.add("{\"code\":\"" + region.code() + "\",\"province\":" + Json.string(region.province())
                    + ",\"name\":" + Json.string(region.name()) + ",\"area\":\"" + region.area()
                    + "\",\"homes\":" + homes.size() + "}");
        }
        // 전부 0건이면 지역 코드나 API가 바뀐 것이다. 빈 자료로 덮어쓰지 않도록 색인을 남기지 않고 실패시킨다.
        if (total == 0) throw new IOException("모든 지역에서 거래를 찾지 못했습니다");
        Files.writeString(out.resolve("index.json"), "{\"updated\":\"" + today + "\",\"months\":" + MONTHS
                + ",\"regions\":[\n" + String.join(",\n", index) + "\n]}\n");
        System.out.println("저장 완료: 지역 " + regions.size() + "곳, 단지·면적 " + total + "개");
    }
}

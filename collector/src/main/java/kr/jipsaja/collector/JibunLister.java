package kr.jipsaja.collector;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.TreeSet;

/** 최근 거래된 아파트의 지번을 모은다. ParcelUpdater가 이 지번의 위치를 뽑는다. 사용법: JibunLister [저장할 파일] [개월 수] */
public final class JibunLister {
    private JibunLister() {}

    public static void main(String[] args) throws Exception {
        var api = new TradeApi(TradeApi.DEFAULT_URL, System.getenv("DATA_GO_KR_KEY").strip(), Duration.ofSeconds(2));
        int months = Integer.parseInt(args[1]);
        YearMonth now = YearMonth.now(ZoneId.of("Asia/Seoul"));
        var lines = new TreeSet<String>();
        for (Region region : Region.loadAll()) {
            for (int back = 0; back < months; back++) {
                for (Trade t : api.trades(region.code(), now.minusMonths(back))) {
                    lines.add(Parcels.key(region.code(), t.dong(), t.jibun()) + "\t" + t.apt());
                }
            }
        }
        Files.writeString(Path.of(args[0]), String.join("\n", lines) + "\n");
        System.out.println("저장 완료: " + lines.size() + "곳");
    }
}

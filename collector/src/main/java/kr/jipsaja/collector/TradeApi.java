package kr.jipsaja.collector;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

final class TradeApi {
    static final String DEFAULT_URL =
            "https://apis.data.go.kr/1613000/RTMSDataSvcAptTrade/getRTMSDataSvcAptTrade";
    private static final int ROWS = 1000;
    private static final int ATTEMPTS = 3;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String url;
    private final String encodedKey;
    private final Duration retryDelay;

    TradeApi(String url, String key, Duration retryDelay) {
        this.url = url;
        // 포털은 인코딩된 키와 원본 키를 함께 준다. 어느 쪽을 넣어도 되게 한다.
        this.encodedKey = key.contains("%") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);
        this.retryDelay = retryDelay;
    }

    List<Trade> trades(String regionCode, YearMonth month) throws IOException, InterruptedException {
        List<Trade> all = new ArrayList<>();
        for (int page = 1; ; page++) {
            TradeXml.Page result = TradeXml.parse(get(regionCode, month, page));
            all.addAll(result.trades());
            if (page * ROWS >= result.totalCount()) return all;
        }
    }

    private String get(String regionCode, YearMonth month, int page) throws IOException, InterruptedException {
        URI uri = URI.create(url + "?serviceKey=" + encodedKey + "&LAWD_CD=" + regionCode
                + "&DEAL_YMD=" + month.format(DateTimeFormatter.ofPattern("yyyyMM"))
                + "&pageNo=" + page + "&numOfRows=" + ROWS);
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).build();
        for (int attempt = 1; ; attempt++) {
            String problem;
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) return response.body();
                problem = "HTTP " + response.statusCode();
                if (response.statusCode() == 401 || response.statusCode() == 403) attempt = ATTEMPTS;
            } catch (IOException e) {
                problem = e.getClass().getSimpleName(); // 메시지에 키가 든 주소가 섞일 수 있어 이름만 남긴다
            }
            if (attempt >= ATTEMPTS) throw new IOException("요청 실패: " + problem);
            Thread.sleep(retryDelay.multipliedBy(attempt));
        }
    }
}

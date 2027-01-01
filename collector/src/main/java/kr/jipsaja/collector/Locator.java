package kr.jipsaja.collector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import kr.jipsaja.collector.Place.Kind;

/**
 * 지번으로 위치를 찾지 못한 단지(Parcels)를 지도에 적힌 단지 이름과 맞춰 찾는다.
 * 틀린 위치를 보여 주는 것보다 못 찾는 편이 낫다. 후보가 서로 멀리 떨어져 있으면 포기한다.
 */
final class Locator {
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final String JIBUN = "\\d+(-\\d+)?";
    private static final double DONG_RADIUS = 2_000;
    private static final double SAME_SITE = 500;

    /** name은 숫자를 뺀 이름, numbers는 단지나 차수. "상계1차현대"와 "상계현대1차"가 같아진다. */
    private record Spot(Place place, String name, List<String> numbers) {}

    private final Map<String, List<Spot>> spots = new HashMap<>();
    private final Map<String, List<Place>> dongs = new HashMap<>();

    Locator(List<Place> places) {
        for (Place p : places) {
            if (p.kind() == Kind.DONG) {
                // 상계1동, 상계2동도 상계동의 일부로 본다
                dongs.computeIfAbsent(p.region() + p.name().replaceAll("\\d+동$", "동"), k -> new ArrayList<>()).add(p);
            } else if (p.kind() == Kind.APT) {
                String full = normalize(p.name()), name = letters(full);
                if (name.length() >= 2) {
                    spots.computeIfAbsent(p.region(), k -> new ArrayList<>()).add(new Spot(p, name, numbers(full)));
                }
            }
        }
    }

    /** 찾지 못하면 null. twins는 같은 동에 지번만 다른 같은 이름의 단지가 있다는 뜻이다. */
    Place find(String region, Trade trade, boolean twins) {
        // 괄호 안의 "6단지"나 "벽산"은 단지를 가리는 말이고, 지번이나 "103동"은 아니다
        String apt = trade.apt();
        String inside = apt.replaceAll("^[^(]*\\(?|\\).*$", "");
        if (inside.matches(JIBUN) && twins) return null;
        boolean part = inside.matches("\\d+(단지|차)|[^0-9]{2,}")
                && !inside.matches("주상복합|아파트|임대|도시형.*|고층|저층") && !trade.dong().contains(inside);
        String full = normalize(part ? apt.replaceAll("[()]", "") : apt);

        String dong = trade.dong().substring(trade.dong().lastIndexOf(' ') + 1);
        List<Place> centers = dongs.getOrDefault(region + dong.replaceAll("\\d+동$", "동"), List.of());
        String stem = dong.replaceAll("\\d*(동|읍|면|리|가)$", "");
        String name = letters(full), core = without(name, stem);
        List<String> numbers = numbers(full);
        if (core.length() < 2) return null;
        List<Spot> around = spots.getOrDefault(region, List.of()).stream().filter(s -> centers.isEmpty()
                || centers.stream().anyMatch(c -> s.place.metersTo(c) < DONG_RADIUS)).toList();
        List<Spot> near = around.stream().filter(s -> s.numbers.equals(numbers)).toList();
        Place found = agree(near.stream().filter(s -> s.name.equals(name)).toList());
        if (found == null) found = agree(near.stream().filter(s -> without(s.name, stem).equals(core)).toList());
        if (found == null && !centers.isEmpty()) {
            found = agree(near.stream().filter(s -> s.name.length() > name.length()
                    ? extended(name, s.name) : extended(s.name, name)).toList());
        }
        if (found == null && numbers.isEmpty()) {
            // 실거래에는 "가"인데 지도에는 "가 1단지", "가 2단지"로 나뉜 곳
            List<Spot> split = around.stream().filter(s -> without(s.name, stem).equals(core)).toList();
            if (split.stream().map(Spot::numbers).distinct().count() > 1) found = agree(split);
        }
        return found;
    }

    /** 지번만 다른 같은 이름의 단지가 있는지 견줄 이름. */
    static String twinKey(Trade trade) {
        return trade.dong() + "|" + trade.apt().replaceAll("\\(" + JIBUN + "\\)", "");
    }

    /** 긴 이름이 짧은 이름의 앞이나 뒤에 마을 이름 따위를 붙인 것인가. "늘푸른마을"과 "푸른마을"은 다르다. */
    private static boolean extended(String shorter, String longer) {
        int extra = longer.length() - shorter.length();
        return shorter.length() >= 4 && extra <= shorter.length() && extra != 1
                && (longer.startsWith(shorter) || longer.endsWith(shorter));
    }

    /** 후보가 모두 한 단지 안에 모여 있으면 그 가운데를 준다. */
    private static Place agree(List<Spot> spots) {
        if (spots.isEmpty()) return null;
        Place first = spots.getFirst().place;
        double lat = spots.stream().mapToDouble(s -> s.place.lat()).average().orElseThrow();
        double lon = spots.stream().mapToDouble(s -> s.place.lon()).average().orElseThrow();
        Place middle = new Place(Kind.APT, first.region(), lat, lon, first.name());
        return spots.stream().allMatch(s -> s.place.metersTo(middle) < SAME_SITE) ? middle : null;
    }

    static String normalize(String name) {
        return java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).toLowerCase()
                .replaceAll("\\([^)]*\\)", "")
                .replaceAll("[\\s,~]*(\\d+|(?<![가-힣])[a-z가-하])동([\\s,~]*\\d+동)*$", "") // 건물 번호
                .replace("에스케이", "sk").replace("엘에이치", "lh").replace("엘지", "lg").replace("케이씨씨", "kcc")
                .replaceAll("i['’ -]?park", "아이파크").replace("더샾", "더샵").replace("thefirst", "더퍼스트").replace("view", "뷰").replace("이편한세상", "e편한세상")
                .replace("이-편한세상", "e편한세상")
                .replaceAll("아파트|apt|[^0-9a-z가-힣]", "")
                .replaceAll("iii$", "3").replaceAll("ii$", "2").replaceAll("(?<=[가-힣])i$", "1")
                .replaceAll("(\\d)(단지|차)", "$1");
    }

    private static String without(String name, String stem) {
        return stem.length() < 2 ? name : name.replaceFirst("^" + stem + "동?(?=[^역])", "");
    }

    private static String letters(String name) {
        return name.replaceAll("\\d", "");
    }

    private static List<String> numbers(String name) {
        return Arrays.asList(DIGITS.matcher(name).results().map(r -> r.group()).toArray(String[]::new));
    }
}

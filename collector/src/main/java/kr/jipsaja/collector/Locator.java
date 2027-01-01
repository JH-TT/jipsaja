package kr.jipsaja.collector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import kr.jipsaja.collector.Place.Kind;

/**
 * 실거래 자료에는 좌표가 없어서, 지도에 적힌 단지 이름과 맞춰 위치를 찾는다.
 * 틀린 위치를 보여 주는 것보다 못 찾는 편이 낫다. 후보가 서로 멀리 떨어져 있으면 포기한다.
 */
final class Locator {
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final double DONG_RADIUS = 2_500;
    private static final double SAME_SITE = 500;

    private record Spot(Place place, String name, List<String> numbers) {}

    private final Map<String, List<Spot>> spots = new HashMap<>();
    private final Map<String, Place> dongs = new HashMap<>();

    Locator(List<Place> places) {
        for (Place p : places) {
            if (p.kind() == Kind.DONG) dongs.putIfAbsent(p.region() + p.name(), p);
            if (p.kind() != Kind.APT) continue;
            String name = normalize(p.name());
            if (name.length() >= 2 && !name.matches("\\d+동?")) {
                spots.computeIfAbsent(p.region(), k -> new ArrayList<>()).add(new Spot(p, name, numbers(name)));
            }
        }
    }

    /** 찾지 못하면 null. */
    Place find(String region, Trade trade) {
        String dong = trade.dong().substring(trade.dong().lastIndexOf(' ') + 1);
        Place center = dongs.get(region + dong);
        String stem = dong.replaceAll("\\d*(동|읍|면|리|가)$", "");
        String name = normalize(trade.apt());
        String core = without(name, stem);
        List<String> numbers = numbers(name);
        if (core.length() < 2) return null;
        List<Spot> near = spots.getOrDefault(region, List.of()).stream()
                .filter(s -> s.numbers.equals(numbers))
                .filter(s -> center == null || s.place.metersTo(center) < DONG_RADIUS).toList();
        Place found = agree(near.stream().filter(s -> s.name.equals(name)).toList());
        if (found == null) found = agree(near.stream().filter(s -> without(s.name, stem).equals(core)).toList());
        if (found == null && center != null && core.length() >= 4) {
            found = agree(near.stream().filter(s -> {
                String other = without(s.name, stem);
                return other.length() >= 4 && (other.contains(core) || core.contains(other));
            }).toList());
        }
        return found;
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
                .replaceAll("아파트|apt|[^0-9a-z가-힣]", "")
                .replaceAll("(\\d)(단지|차)", "$1");
    }

    private static String without(String name, String stem) {
        return stem.length() < 2 ? name : name.replaceFirst("^" + stem + "동?(?=.)", "");
    }

    private static List<String> numbers(String name) {
        return Arrays.asList(DIGITS.matcher(name).results().map(r -> r.group()).toArray(String[]::new));
    }
}

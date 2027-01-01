package kr.jipsaja.collector;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 국토교통부 정비사업 목록의 재건축 구역을 실거래 단지와 이름으로 맞춘다.
 * 목록에 주소가 없어서, 어느 단지인지 확실하지 않으면 맞추지 않는다.
 */
final class Projects {
    /** stage는 원본의 번호: 2 구역 지정, 3 추진위, 4 조합설립, 5 사업시행인가, 6 관리처분, 7 착공, 17 사업시행자 지정. */
    record Project(String region, String name, int stage) {}

    private record Apt(String dong, String name) {}

    private static final int NEWEST = 2002; // 이보다 새 단지는 이름이 같아도 재건축 대상이 아니다
    /** 한 지역에 여러 곳이 있는 이름. 동이나 차수가 붙지 않으면 어느 단지인지 알 수 없다. */
    private static final Set<String> COMMON = Set.of("현대", "벽산", "한양", "삼성", "신동아", "동신", "미성", "우성", "삼익",
            "대우", "극동", "한신", "럭키", "풍림", "남성", "목화", "삼호", "진흥", "주공", "한성", "동남", "진주", "수정", "광장");
    /** 2026년 7월에 나뉜 인천의 구. 목록은 옛 이름을 쓴다. */
    private static final Map<String, List<String>> RENAMED = Map.of("인천서구", List.of("서해구", "검단구"),
            "인천동구", List.of("제물포구"), "인천중구", List.of("제물포구", "영종구"));

    private final Map<String, List<Project>> byRegion;

    Projects(List<Project> projects) {
        byRegion = projects.stream().collect(Collectors.groupingBy(Project::region));
    }

    static Projects loadAll() throws IOException {
        try (var in = Projects.class.getResourceAsStream("/projects.tsv");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return new Projects(reader.lines().filter(line -> !line.startsWith("#")).map(line -> line.split("\t"))
                    .map(c -> new Project(c[0], c[1], Integer.parseInt(c[2]))).toList());
        }
    }

    /** 이 지역 단지의 사업 단계. 값은 [동, 단지 이름, 단계, 구역 이름] 꼴의 JSON이다. */
    List<String> json(Region region, Collection<Trade> trades) {
        Map<String, Set<Apt>> names = new HashMap<>();
        for (Trade t : trades) {
            if (t.builtYear() == 0 || t.builtYear() > NEWEST) continue;
            for (String key : keys(t)) names.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(new Apt(t.dong(), t.apt()));
        }
        Map<Apt, Project> found = new LinkedHashMap<>();
        for (Project p : byRegion.getOrDefault(region.code(), List.of())) {
            for (String alias : aliases(p.name())) {
                Set<Apt> same = names.getOrDefault(alias, Set.of());
                // 한 단지가 두 구역에 걸리면 더 나아간 단계를 적는다
                if (same.size() == 1) found.merge(same.iterator().next(), p, (a, b) -> a.stage() >= b.stage() ? a : b);
            }
        }
        return found.entrySet().stream().map(e -> "[" + Json.string(e.getKey().dong()) + "," + Json.string(e.getKey().name())
                + "," + e.getValue().stage() + "," + Json.string(e.getValue().name()) + "]").toList();
    }

    /** "대치동 우성1차"는 "우성1"로도 "대치우성1"로도 불린다. */
    private static Set<String> keys(Trade t) {
        String dong = t.dong().substring(t.dong().lastIndexOf(' ') + 1), stem = dong.replaceAll("\\d*(동|읍|면|리|가)$", "");
        String name = simple(t.apt());
        if (stem.length() < 2) return Set.of(name);
        String core = name.replaceFirst("^" + stem + "동?(?=.)", "");
        return Stream.of(name, core, stem + core).filter(k -> !COMMON.contains(k)).collect(Collectors.toSet());
    }

    static List<String> aliases(String project) {
        String text = project.replaceAll("(아파트)?(주택)?재건축(정비)?(구역|사업)?", "아파트");
        String inside = text.contains("(") ? text.replaceAll("^[^(]*\\(|\\).*$", "") : "";
        return Stream.of(text.replaceAll("\\([^)]*\\)?", ""), inside).flatMap(s -> expand(s).stream()).map(Projects::simple)
                .filter(s -> s.replaceAll("\\d", "").length() >= 2 && !COMMON.contains(s)).distinct().toList();
    }

    /** "하안주공6,7단지"를 "하안주공6"과 "하안주공7"로, "가·나빌라"를 "가"와 "나빌라"로 나눈다. */
    private static List<String> expand(String text) {
        Matcher m = Pattern.compile("^(\\D+)(\\d+(?:차?[,·]?\\d+)*(?:[,·]\\d+)+)(차|단지)?.*$").matcher(text);
        if (m.matches()) return Stream.of(m.group(2).split("[,·]")).map(n -> m.group(1) + n).toList();
        return new ArrayList<>(List.of(text.split("[,·]")));
    }

    private static String simple(String name) {
        return Locator.normalize(name).replace("맨숀", "맨션").replace("신시가지", "").replaceAll("맨션$", "").replaceAll("구역$", "");
    }

    /** 공공데이터포털에서 받은 원본(CSV)을 수도권 재건축만 남겨 projects.tsv로 바꾼다. 사용법: Projects 원본.csv 기준일 */
    public static void main(String[] args) throws IOException {
        List<String> out = new ArrayList<>(List.of("# 지역코드, 구역 이름, 단계. 국토교통부_전국 도시정비사업 통합 데이터 " + args[1]
                + " https://www.data.go.kr/data/15160169/fileData.do"));
        List<Region> regions = Region.loadAll();
        for (String line : Files.readAllLines(Path.of(args[0]), Charset.forName("x-windows-949"))) {
            String[] c = line.replaceAll(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", "\t").replace("\"", "").split("\t");
            if (!c[4].contains("재건축")) continue;
            String province = c[0].substring(0, 2);
            List<String> names = RENAMED.getOrDefault(province + c[1], List.of(c[1]));
            for (Region r : regions) {
                if (r.province().equals(province) && names.contains(r.name().replace(" ", ""))) {
                    out.add(r.code() + "\t" + c[2].strip() + "\t" + c[3].replaceAll("\\).*", ""));
                }
            }
        }
        Files.write(Path.of("collector/src/main/resources/projects.tsv"), out);
        System.out.println("재건축 구역 " + (out.size() - 1) + "곳");
    }
}

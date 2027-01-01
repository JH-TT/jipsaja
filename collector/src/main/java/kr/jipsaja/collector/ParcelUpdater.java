package kr.jipsaja.collector;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipFile;

/**
 * 국토교통부 연속지적도형정보(AL_D002_시도_날짜.zip, CC BY)에서 아파트가 있을 만한 땅의 가운데 점을 뽑는다.
 * 거래된 지번은 모두, 그 밖에는 1,000㎡가 넘는 대지만 남긴다. 거래된 지번이 지적도에 아직 없으면
 * 본번이 같은 땅들이 한곳에 모여 있을 때만 그 가운데를 쓴다. JDK만 있으면 이 파일 하나로 실행된다.
 * 사용법: java ParcelUpdater.java 저장할파일.tsv.gz 거래지번.tsv AL_D002_11_*.zip ...
 */
public final class ParcelUpdater {
    private static final Charset CP949 = Charset.forName("MS949");
    private static final double LARGE = 1_000;
    /** 본번이 같은 땅이 가운데에서 이보다 멀리 흩어져 있으면 위치로 쓰지 않는다(m). */
    private static final double SPREAD = 250;

    private ParcelUpdater() {}

    public static void main(String[] args) throws IOException {
        Set<String> traded = new HashSet<>();
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            String[] c = line.split("\t");
            if (c.length >= 3) traded.add(c[0] + "\t" + c[1] + "\t" + c[2]);
        }
        var lines = new TreeSet<String>();
        for (String zip : Arrays.copyOfRange(args, 2, args.length)) {
            int before = lines.size();
            try (var file = new ZipFile(zip, CP949)) {
                for (var entry : file.stream().filter(e -> e.getName().toLowerCase().endsWith(".dbf")).toList()) {
                    String base = entry.getName().substring(0, entry.getName().length() - 4);
                    Map<Integer, String> wanted, siblings = new HashMap<>();
                    try (var in = open(file, entry.getName())) {
                        wanted = lands(in, traded, siblings);
                    }
                    try (var in = open(file, base + ".shp")) {
                        points(in, wanted, siblings, traded, lines);
                    }
                }
            }
            System.out.println(Path.of(zip).getFileName() + " " + (lines.size() - before));
        }
        try (var out = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(Path.of(args[0]))),
                StandardCharsets.UTF_8)) {
            out.write("# 국토교통부 연속지적도형정보(CC BY)를 가공함\n" + String.join("\n", lines) + "\n");
        }
    }

    private static DataInputStream open(ZipFile file, String name) throws IOException {
        return new DataInputStream(new BufferedInputStream(file.getInputStream(file.getEntry(name)), 1 << 16));
    }

    /** DBF에서 거래된 지번과 대지의 줄 번호를 찾는다. A2 법정동코드(앞 다섯 자리가 시군구), A3 법정동 이름, A5 지번과 지목("1-3대"). */
    private static Map<Integer, String> lands(DataInputStream in, Set<String> traded,
            Map<Integer, String> siblings) throws IOException {
        ByteBuffer head = read(in, 32);
        int rows = head.getInt(4), headLength = head.getShort(8) & 0xffff, rowLength = head.getShort(10) & 0xffff;
        byte[] fields = read(in, headLength - 32).array();
        Map<String, int[]> columns = new LinkedHashMap<>();
        for (int i = 0, at = 1; fields[i] != 0x0d; i += 32) {
            int length = fields[i + 16] & 0xff;
            columns.put(new String(fields, i, 11, StandardCharsets.US_ASCII).split("\0")[0], new int[] {at, length});
            at += length;
        }
        var mains = new HashSet<String>();
        for (String key : traded) mains.add(main(key));
        Map<Integer, String> found = new HashMap<>();
        byte[] row = new byte[rowLength];
        for (int i = 0; i < rows; i++) {
            in.readFully(row);
            String land = text(row, columns.get("A5"));
            if (land.length() < 2) continue;
            String jibun = land.substring(0, land.length() - 1).strip();
            String region = text(row, columns.get("A2")).substring(0, 5), full = text(row, columns.get("A3"));
            String key = region + "\t" + dong(full) + "\t" + jibun;
            if (land.endsWith("대") || traded.contains(key)) found.put(i, key);
            if (mains.contains(main(key))) siblings.put(i, main(key));
        }
        return found;
    }

    /** 지번에서 부번을 뗀 본번까지. */
    private static String main(String key) {
        int dash = key.lastIndexOf('-');
        return dash < 0 ? key : key.substring(0, dash);
    }

    /** "경기도 파주시 조리읍 봉일천리"에서 시도와 시군구를 뺀 "조리읍 봉일천리". */
    static String dong(String full) {
        String[] words = full.split(" +");
        int from = 1;
        while (from < words.length - 1 && words[from].matches(".+[시군구]")) from++;
        return String.join(" ", Arrays.copyOfRange(words, from, words.length));
    }

    private static void points(DataInputStream in, Map<Integer, String> wanted, Map<Integer, String> siblings,
            Set<String> traded, Set<String> lines) throws IOException {
        read(in, 100);
        int last = Math.max(last(wanted), last(siblings));
        var exact = new HashSet<String>();
        Map<String, List<double[]>> groups = new HashMap<>();
        for (int i = 0; i <= last; i++) {
            in.readInt();
            ByteBuffer shape = read(in, in.readInt() * 2);
            String key = wanted.get(i), main = siblings.get(i);
            if (key == null && main == null || shape.getInt(0) != 5) continue;
            double[] c = center(shape);
            if (main != null) groups.computeIfAbsent(main, k -> new ArrayList<>()).add(c);
            if (key == null || c[2] < LARGE && !traded.contains(key)) continue;
            exact.add(key);
            lines.add(line(key, c[0], c[1]));
        }
        for (String key : traded) {
            List<double[]> group = groups.get(main(key));
            if (group == null || exact.contains(key)) continue;
            double area = 0, x = 0, y = 0;
            for (double[] c : group) {
                area += c[2];
                x += c[0] * c[2];
                y += c[1] * c[2];
            }
            double cx = x / area, cy = y / area;
            if (group.stream().allMatch(c -> Math.hypot(c[0] - cx, c[1] - cy) <= SPREAD)) lines.add(line(key, cx, cy));
        }
    }

    private static int last(Map<Integer, String> rows) {
        return rows.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1);
    }

    private static String line(String key, double x, double y) {
        double[] at = toDegrees(x, y);
        return key + String.format("\t%.5f\t%.5f", at[0], at[1]);
    }

    /** 가장 큰 고리의 무게중심과 넓이(㎡): {x, y, 넓이}. */
    private static double[] center(ByteBuffer shape) {
        int parts = shape.getInt(36), count = shape.getInt(40), start = 44 + parts * 4;
        double[] best = {shape.getDouble(4), shape.getDouble(12), 0};
        for (int p = 0; p < parts; p++) {
            int from = shape.getInt(44 + p * 4), to = p + 1 < parts ? shape.getInt(48 + p * 4) : count;
            double ox = shape.getDouble(start + from * 16), oy = shape.getDouble(start + from * 16 + 8);
            double area = 0, x = 0, y = 0;
            for (int i = from; i < to - 1; i++) {
                double ax = shape.getDouble(start + i * 16) - ox, ay = shape.getDouble(start + i * 16 + 8) - oy;
                double bx = shape.getDouble(start + i * 16 + 16) - ox, by = shape.getDouble(start + i * 16 + 24) - oy;
                double cross = ax * by - bx * ay;
                area += cross;
                x += (ax + bx) * cross;
                y += (ay + by) * cross;
            }
            if (Math.abs(area) / 2 > best[2]) {
                best = new double[] {ox + x / (3 * area), oy + y / (3 * area), Math.abs(area) / 2};
            }
        }
        return best;
    }

    /** EPSG:5186(중부원점, GRS80) 좌표를 위도와 경도로 바꾼다. 횡메르카토르 역변환 급수. */
    static double[] toDegrees(double x, double y) {
        double a = 6378137, f = 1 / 298.257222101, e2 = f * (2 - f), ep = e2 / (1 - e2);
        double e1 = (1 - Math.sqrt(1 - e2)) / (1 + Math.sqrt(1 - e2));
        double mu = (arc(Math.toRadians(38), a, e2) + y - 600_000)
                / (a * (1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256));
        double p = mu + (3 * e1 / 2 - 27 * Math.pow(e1, 3) / 32) * Math.sin(2 * mu)
                + (21 * e1 * e1 / 16 - 55 * Math.pow(e1, 4) / 32) * Math.sin(4 * mu)
                + 151 * Math.pow(e1, 3) / 96 * Math.sin(6 * mu);
        double s = Math.sin(p), t = Math.tan(p) * Math.tan(p), c = ep * Math.cos(p) * Math.cos(p);
        double n = a / Math.sqrt(1 - e2 * s * s), r = a * (1 - e2) / Math.pow(1 - e2 * s * s, 1.5);
        double d = (x - 200_000) / n;
        double lat = p - n * Math.tan(p) / r * (d * d / 2
                - (5 + 3 * t + 10 * c - 4 * c * c - 9 * ep) * Math.pow(d, 4) / 24);
        double lon = (d - (1 + 2 * t + c) * Math.pow(d, 3) / 6) / Math.cos(p);
        return new double[] {Math.toDegrees(lat), 127 + Math.toDegrees(lon)};
    }

    private static double arc(double p, double a, double e2) {
        return a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256) * p
                - (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2 * e2 * e2 / 1024) * Math.sin(2 * p)
                + (15 * e2 * e2 / 256 + 45 * e2 * e2 * e2 / 1024) * Math.sin(4 * p)
                - 35 * e2 * e2 * e2 / 3072 * Math.sin(6 * p));
    }

    private static String text(byte[] row, int[] column) {
        return new String(row, column[0], column[1], CP949).strip();
    }

    private static ByteBuffer read(DataInputStream in, int length) throws IOException {
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }
}

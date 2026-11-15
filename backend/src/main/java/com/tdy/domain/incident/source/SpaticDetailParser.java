package com.tdy.domain.incident.source;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

/**
 * SPATIC(서울경찰청 교통정보센터) "MM월 dd일 (요일) 행사 및 집회" 상세 페이지(assem/getInfoView.do?mgrSeq=N) 파서.
 * 네트워크·좌표 변환 없이 HTML → 항목 목록만 만들므로 저장한 HTML(src/test/resources/spatic/*.html)로 단위 테스트한다.
 *
 * 페이지 구조 (2026-11 기준, 매일 07:30 쯤 게시)
 *   li.notice_head  제목 "11월 09일 (월) 행사 및 집회" / 작성일 "2026-11-09 08:16:11"
 *   div.detail_contents
 *     "□ 행 사"  → 행사 블록들. 행사명 줄([…] 또는 【…】), "-일시: 2026.11.07.(토) 07:30~11:50", "-통제시간: 07:30~10:00",
 *                  "-코스: A → B → C" (다음 줄이 "→ D → E" 로 이어질 수 있음), "-통제구간: 청계북로 A→B", "-장소: X",
 *                  "ㅁ 소항목: 2026.11.09.(월) 11:30~13:00" 다음 줄에 경로만 오는 경우도 있음
 *     "□ 집 회"  → 표: 연번 | 시 간 | 장소 및 행진.  연번 셀이 "2~4" 처럼 rowspan 으로 합쳐지면 이어지는 행은 셀이 2개.
 *                  장소 셀: 첫 줄 장소("동화면세점 앞(인도)", "서울시의회∼숭례문(편도全차로)", "의사당역 2出 앞(1개차로)→청와대 사랑채"),
 *                  이어서 "※행진:A→B→C(12:30出, 9.5km, 1개차로)" (여러 개면 ※①②③, 다음 줄 "→D" 로 이어짐),
 *                  장소 셀 안에 【 사전 집회·행진 】 하위 표(① | "14:00∼15:00 장소 …")가 들어 있을 수 있음.
 * 이 파서는 글자를 "자르기"만 한다 — 좌표 변환·시간 보정은 SpaticProtestSource 가 한다.
 * 화면 HTML 만 쓰고 <!--[data-hwpjson]--> 주석은 보지 않는다 (내용이 다름).
 */
public final class SpaticDetailParser {

    /** "10:00~11:00", "10:00∼11:00", "10:00 ~ 11:00", "07:30~" (종료 없음도 허용) */
    static final Pattern TIME_RANGE = Pattern.compile(
            "(\\d{1,2})\\s*[:：]\\s*(\\d{2})\\s*[~\\-–—∼～]\\s*(?:(\\d{1,2})\\s*[:：]\\s*(\\d{2}))?");
    static final Pattern TIME_ONE = Pattern.compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})");
    /** "(12:30出, 9.5km, 1개차로)" 처럼 행진 뒤의 괄호 메모 */
    static final Pattern MARCH_NOTE = Pattern.compile("\\(([^()]*?(?:出|km|차로|인도)[^()]*)\\)\\s*$");
    /** 행진 출발 시각 "12:30出" / "14:00 출발" */
    static final Pattern DEPART = Pattern.compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})\\s*(?:出|출발)");
    /** 경로 구분자 (→ ⟶ ⇒ ➜ ⇄ ⇆ ↔ ->) */
    static final Pattern ARROW = Pattern.compile("\\s*(?:→|⟶|⇒|➜|⇄|⇆|↔|->|=>)\\s*");
    /** 구간 구분자 "A∼B" (시간 범위가 아닌 곳에서) */
    static final Pattern SEGMENT = Pattern.compile("\\s*[~∼～]\\s*");
    /** "(1개차로)", "(편도 全차로)", "(2개 차로)", "(이면도로)", "(인도)" 등 장소 뒤 괄호 */
    static final Pattern PAREN = Pattern.compile("\\(([^()]*)\\)");
    static final Pattern LANES = Pattern.compile("(편도\\s*)?(\\d+\\s*개?\\s*차로|全\\s*차로|전\\s*차로|하위\\s*\\d+\\s*개?\\s*차로)");
    /** 합쳐진 연번 "2~4", "2∼4", "2-4" */
    static final Pattern SEQ_RANGE = Pattern.compile("^(\\d{1,3})[~∼～\\-–](\\d{1,3})$");
    static final Pattern TITLE_DATE = Pattern.compile("(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일");
    static final Pattern WRITTEN_DATE = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})");
    static final Pattern EVENT_TITLE = Pattern.compile("^\\s*[\\[【]\\s*(.+?)\\s*[\\]】]\\s*$");
    static final Pattern SUB_ITEM = Pattern.compile("^\\s*[ㅁ□○◦•·ㆍ]\\s*(.+)$");

    private SpaticDetailParser() {}

    /** 행진(또는 행사 코스) 한 줄: 경유지 이름 목록과 출발 시각(없으면 null), 괄호 메모 */
    public record March(List<String> nodes, String departHHmm, String note) {}

    /**
     * 집회 1행 또는 행사 1건.
     *  kind      PROTEST(집회) | EVENT(행사)
     *  seqLabel  연번 ("1", "2~4", "①" …) 또는 행사명
     *  start/end HH:mm (end 는 없을 수 있음)
     *  placeRaw  장소 원문 (집회: 장소 첫 줄, 행사: 통제구간/장소 줄 또는 행사명)
     *  placeNodes 장소를 ∼/→ 로 쪼갠 지명 (괄호 제거). 1개면 지점, 2개 이상이면 구간/경로
     *  lanes     "(1개차로)" 등 통제 차로 메모 (없으면 null)
     *  marches   ※행진 / -코스 줄들
     */
    public record Item(String kind, String seqLabel, String start, String end, String placeRaw,
                       List<String> placeNodes, String lanes, List<March> marches) {}

    public record Post(int mgrSeq, String title, LocalDate date, List<Item> items) {}

    // ---------------------------------------------------------------- 진입점

    /** 상세 페이지 전체. 날짜는 제목(MM월 dd일, 연도는 작성일에서) → 없으면 작성일 */
    public static Post parse(Document doc, int mgrSeq) {
        String title = "", written = "";
        for (Element li : doc.select("li.notice_head")) {
            Elements spans = li.select("span");
            if (spans.size() < 2) continue;
            String k = clean(spans.first().text()), v = clean(spans.last().text());
            if (k.contains("제목")) title = v;
            else if (k.contains("작성일")) written = v;
        }
        LocalDate date = dateOf(title, written);
        Element content = doc.selectFirst("div.detail_contents");
        List<Item> items = content == null ? List.of() : parseContent(content);
        return new Post(mgrSeq, title, date, items);
    }

    /** 목록 페이지(assem.do)에 서버가 목록을 넣어 줬다면 (JS 로 채우는 페이지라 보통 비어 있다) */
    public record ListRow(int mgrSeq, String title, String date) {}

    public static List<ListRow> parseList(Document doc) {
        List<ListRow> out = new ArrayList<>();
        for (Element tr : doc.select("tbody.assem_content tr[key], table tr[key]")) {
            try {
                int seq = Integer.parseInt(tr.attr("key").trim());
                Elements tds = tr.select("td");
                String t = tds.size() > 1 ? clean(tds.get(1).text()) : clean(tr.text());
                String d = tds.size() > 2 ? clean(tds.get(2).text()) : "";
                out.add(new ListRow(seq, t, d));
            } catch (NumberFormatException ignore) { /* key 가 숫자가 아니면 건너뜀 */ }
        }
        return out;
    }

    public static boolean isTargetTitle(String title) {
        return title != null && title.replaceAll("\\s+", "").contains("행사및집회");
    }

    static LocalDate dateOf(String title, String written) {
        Matcher w = WRITTEN_DATE.matcher(written == null ? "" : written);
        LocalDate writtenDate = w.find()
                ? LocalDate.of(Integer.parseInt(w.group(1)), Integer.parseInt(w.group(2)), Integer.parseInt(w.group(3))) : null;
        Matcher t = TITLE_DATE.matcher(title == null ? "" : title);
        if (t.find()) {
            int year = writtenDate != null ? writtenDate.getYear() : LocalDate.now().getYear();
            try {
                LocalDate d = LocalDate.of(year, Integer.parseInt(t.group(1)), Integer.parseInt(t.group(2)));
                // 12월 31일에 1월 1일 글이 올라오는 경우 등 연도 경계 보정
                if (writtenDate != null && d.isBefore(writtenDate.minusDays(180))) d = d.plusYears(1);
                return d;
            } catch (Exception ignore) { /* 잘못된 날짜면 작성일로 */ }
        }
        return writtenDate;
    }

    // ---------------------------------------------------------------- 본문

    static List<Item> parseContent(Element content) {
        List<Item> out = new ArrayList<>();
        // 1) 집회 표: content 안의 모든 table 중 다른 table 안에 들어 있지 않은 것 (하위 표는 행 안에서 처리)
        for (Element table : content.select("table")) {
            if (closestTable(table) != null) continue; // 다른 표 안의 표(사전 집회 등)는 그 행에서 처리
            out.addAll(parseAssemblyTable(table));
        }
        // 2) 행사: "□ 행사" 와 "□ 집회" 사이의 글 줄
        out.addAll(parseEvents(eventLines(content)));
        return out;
    }

    /** 표 밖 텍스트를 블록 요소 단위의 줄로. 표(집회) 안의 글은 제외하고, "□ 행사" 뒤 ~ "□ 집회" 앞만 돌려준다 */
    static List<String> eventLines(Element content) {
        List<String> lines = new ArrayList<>();
        collectLines(content, lines);
        List<String> out = new ArrayList<>();
        boolean in = false;
        for (String l : lines) {
            String squeezed = l.replaceAll("\\s+", "");
            if (squeezed.startsWith("□행사") || squeezed.startsWith("■행사") || squeezed.equals("행사")) { in = true; continue; }
            if (squeezed.startsWith("□집회") || squeezed.startsWith("■집회") || squeezed.equals("집회")) { in = false; continue; }
            if (in && !l.isBlank()) out.add(l);
        }
        return out;
    }

    /** 블록 요소(p, div, li, h*)의 "자기 줄" 텍스트를 문서 순서로 모은다. table 은 건너뛴다 */
    private static void collectLines(Element el, List<String> out) {
        StringBuilder own = new StringBuilder();
        for (Node n : el.childNodes()) {
            if (n instanceof TextNode tn) {
                own.append(tn.text());
            } else if (n instanceof Element c) {
                String tag = c.tagName();
                if (tag.equals("table")) { flush(own, out); continue; }
                if (tag.equals("br")) { flush(own, out); continue; }
                if (isBlock(tag)) { flush(own, out); collectLines(c, out); }
                else own.append(c.text()); // span/b 등 인라인 — 한 단어가 여러 span 으로 쪼개져 있어 공백을 넣지 않는다
            }
        }
        flush(own, out);
    }

    private static void flush(StringBuilder sb, List<String> out) {
        String s = clean(sb.toString());
        if (!s.isEmpty()) out.add(s);
        sb.setLength(0);
    }

    private static boolean isBlock(String tag) {
        return switch (tag) {
            case "p", "div", "li", "ul", "ol", "h1", "h2", "h3", "h4", "h5", "h6", "section", "article", "tr", "td", "th", "tbody", "thead" -> true;
            default -> false;
        };
    }

    // ---------------------------------------------------------------- 집회 표

    static List<Item> parseAssemblyTable(Element table) {
        List<Item> out = new ArrayList<>();
        String lastSeq = "";
        // 연번 셀이 "2~4" 처럼 합쳐진(rowspan) 경우: 그 아래 행들에 2, 3, 4 를 차례로 나눠 준다
        int rangeNext = 0, rangeEnd = -1, overflow = 0;
        for (Element tr : table.select("tr")) {
            if (closestTable(tr) != table) continue; // 하위 표의 행은 장소 셀에서 처리
            List<Element> tds = new ArrayList<>();
            for (Element td : tr.children()) if (td.tagName().equals("td") || td.tagName().equals("th")) tds.add(td);
            if (tds.isEmpty()) continue;
            // 시간 셀 찾기: 자기 자신 텍스트(하위 표 제외)에 시간 범위가 있는 첫 셀
            int timeIdx = -1;
            for (int i = 0; i < tds.size(); i++) {
                String t = ownText(tds.get(i));
                if (TIME_RANGE.matcher(t).find() && !t.contains("※")) { timeIdx = i; break; }
            }
            if (timeIdx < 0) continue; // 머리글(연번·시간·장소) 등
            String seq;
            if (timeIdx > 0) {
                String label = clean(ownText(tds.get(timeIdx - 1))).replaceAll("\\s+", "");
                Matcher rm = SEQ_RANGE.matcher(label);
                if (rm.matches()) {
                    rangeNext = Integer.parseInt(rm.group(1));
                    rangeEnd = Integer.parseInt(rm.group(2));
                    overflow = 0;
                    seq = String.valueOf(rangeNext++);
                } else {
                    rangeNext = 0; rangeEnd = -1; overflow = 0;
                    seq = label;
                }
                if (!label.isEmpty()) lastSeq = rangeEnd >= 0 ? seq : label;
            } else if (rangeEnd >= 0 && rangeNext <= rangeEnd) {
                seq = String.valueOf(rangeNext++);             // 합쳐진 연번 범위 안의 다음 번호
                lastSeq = seq;
            } else {
                seq = lastSeq + "-" + (++overflow + 1);        // 범위보다 행이 많거나 연번 칸이 비면 "4-2" 식으로
            }
            Element placeTd = timeIdx + 1 < tds.size() ? tds.get(timeIdx + 1) : null;
            if (placeTd == null) continue;

            Matcher tm = TIME_RANGE.matcher(ownText(tds.get(timeIdx)));
            tm.find();
            String start = hhmm(tm.group(1), tm.group(2));
            String end = tm.group(3) == null ? null : hhmm(tm.group(3), tm.group(4));

            // 장소 셀 안의 하위 표(사전·사후 집회) 먼저
            Element placeCopy = placeTd.clone();
            for (Element inner : placeCopy.select("table")) {
                out.addAll(parseSubTable(inner, seq, start, end));
                inner.remove();
            }
            List<String> lines = new ArrayList<>();
            collectLines(placeCopy, lines);
            Item item = fromPlaceLines("PROTEST", seq, start, end, lines);
            if (item != null) out.add(item);
        }
        return out;
    }

    /** 【 사전 집회·행진 】 등: 행 = [①] [ "14:00∼15:00 장소…" + ※행진 줄들 ] */
    private static List<Item> parseSubTable(Element inner, String parentSeq, String pStart, String pEnd) {
        List<Item> out = new ArrayList<>();
        String label = "";
        for (Element tr : inner.select("tr")) {
            if (closestTable(tr) != inner) continue;
            List<Element> tds = tr.children().stream().filter(e -> e.tagName().equals("td")).toList();
            List<String> texts = tds.stream().map(SpaticDetailParser::ownTextAll).filter(s -> !s.isBlank()).toList();
            if (texts.size() == 1) { label = texts.get(0); continue; } // 【 사전 집회·행진 】
            if (tds.isEmpty()) continue;
            Element body = tds.get(tds.size() - 1);
            List<String> lines = new ArrayList<>();
            collectLines(body, lines);
            if (lines.isEmpty()) continue;
            String first = lines.get(0);
            Matcher tm = TIME_RANGE.matcher(first);
            String start = pStart, end = pEnd;
            if (tm.find()) {
                start = hhmm(tm.group(1), tm.group(2));
                end = tm.group(3) == null ? null : hhmm(tm.group(3), tm.group(4));
                lines.set(0, clean(first.substring(0, tm.start()) + " " + first.substring(tm.end())));
            }
            String mark = tds.size() > 1 ? clean(ownText(tds.get(0))) : "";
            String seq = parentSeq + (mark.isEmpty() ? "" : "-" + mark);
            Item it = fromPlaceLines("PROTEST", seq, start, end, lines);
            if (it != null) {
                // 사전 집회라는 표시를 placeRaw 앞에 남긴다 (제목용)
                String tag = label.replaceAll("[【】\\[\\]]", "").trim();
                out.add(new Item(it.kind(), seq, it.start(), it.end(), (tag.isEmpty() ? "" : tag + " · ") + it.placeRaw(),
                        it.placeNodes(), it.lanes(), it.marches()));
            }
        }
        return out;
    }

    /**
     * 장소 셀 줄들 → Item. 첫 줄(들) = 장소, "※…행진:" 으로 시작하는 줄 = 행진(다음 줄이 "→" 로 시작하거나 괄호만이면 이어짐).
     */
    static Item fromPlaceLines(String kind, String seq, String start, String end, List<String> lines) {
        StringBuilder place = new StringBuilder();
        List<String> marchTexts = new ArrayList<>();
        StringBuilder cur = null;
        for (String raw : lines) {
            String l = clean(raw);
            if (l.isEmpty()) continue;
            boolean marchStart = l.matches("^[※*＊]?\\s*[①②③④⑤⑥⑦⑧⑨⑩]?\\s*행\\s*진.*") || l.startsWith("※");
            if (marchStart) {
                if (cur != null) marchTexts.add(cur.toString());
                cur = new StringBuilder(l);
            } else if (cur != null) {
                cur.append(' ').append(l); // 이어지는 줄 ("→신교교차로(2.9km, 2개차로)", "(14:10出, 2.6km, 1개차로)")
            } else {
                if (place.length() > 0 && !l.startsWith("→") && !l.startsWith("∼")) place.append(' ');
                place.append(l);
            }
        }
        if (cur != null) marchTexts.add(cur.toString());
        String placeRaw = clean(place.toString());
        if (placeRaw.isEmpty()) return null;

        List<March> marches = new ArrayList<>();
        for (String m : marchTexts) {
            March mm = parseMarch(m);
            if (mm != null && mm.nodes().size() >= 2) marches.add(mm);
        }
        String lanes = lanesOf(placeRaw);
        // 행진이 따로 적혀 있으면 "A(1개차로)→B" 의 →B 는 행진 종점이므로 장소는 A(또는 A∼B 구간)만 본다
        List<String> nodes = splitPlace(marches.isEmpty() ? placeRaw : ARROW.split(placeRaw, 2)[0]);
        return new Item(kind, seq, start, end, placeRaw, nodes, lanes, marches);
    }

    /** "※①행진:서울시의회→세종대로사거리→…→신교교차로(2.9km, 2개차로)" → March */
    static March parseMarch(String text) {
        String t = clean(text).replaceFirst("^[※*＊]\\s*", "").replaceFirst("^[①②③④⑤⑥⑦⑧⑨⑩]\\s*", "")
                .replaceFirst("^행\\s*진\\s*(경로)?\\s*[:：]?\\s*", "");
        String note = null;
        Matcher nm = MARCH_NOTE.matcher(t);
        if (nm.find()) { note = nm.group(1).trim(); t = t.substring(0, nm.start()).trim(); }
        // 노트가 "(14:10出, 2.6km, 1개차로)" 처럼 줄이 바뀌어 괄호가 따로 온 경우도 위에서 이어 붙였으니 같은 규칙으로 잡힘
        String depart = null;
        if (note != null) {
            Matcher dm = DEPART.matcher(note);
            if (dm.find()) depart = hhmm(dm.group(1), dm.group(2));
        }
        List<String> nodes = new ArrayList<>();
        for (String n : ARROW.split(t)) {
            String s = cleanNode(n);
            if (s.length() >= 2 && (nodes.isEmpty() || !nodes.get(nodes.size() - 1).equals(s))) nodes.add(s);
        }
        return nodes.isEmpty() ? null : new March(nodes, depart, note);
    }

    /** "서울시의회∼숭례문(편도全차로)" → [서울시의회, 숭례문], "의사당역 2出 앞(1개차로)→청와대 사랑채" → [의사당역 2出 앞, 청와대 사랑채] */
    static List<String> splitPlace(String placeRaw) {
        String p = PAREN.matcher(placeRaw).replaceAll(" ");
        List<String> out = new ArrayList<>();
        for (String a : ARROW.split(p)) {
            for (String s : SEGMENT.split(a)) {
                String n = cleanNode(s);
                if (n.length() >= 2 && (out.isEmpty() || !out.get(out.size() - 1).equals(n))) out.add(n);
            }
        }
        return out;
    }

    static String lanesOf(String s) {
        Matcher m = LANES.matcher(s);
        return m.find() ? clean(m.group()).replaceAll("\\s+", "") : null;
    }

    // ---------------------------------------------------------------- 행사

    /**
     * "□ 행사" 블록 줄들 → 행사 Item 들. 행사명([…]/【…】)마다 1건 이상:
     *  - 코스/통제구간/통제 줄에 경로(→ 또는 A~B)가 있으면 경로마다 1건 (placeNodes = 경유지), 시간은 통제 시간 우선, 없으면 일시
     *  - 경로가 없고 "-장소: X" 가 있으면 지점 1건
     *  - 둘 다 없으면 행사명만으로 1건 (좌표는 못 찾을 가능성이 높아 Source 에서 버려질 수 있음)
     */
    static List<Item> parseEvents(List<String> lines) {
        List<Item> out = new ArrayList<>();
        List<List<String>> blocks = new ArrayList<>();
        for (String l : lines) {
            if (EVENT_TITLE.matcher(l).matches()) blocks.add(new ArrayList<>(List.of(l)));
            else if (!blocks.isEmpty()) blocks.get(blocks.size() - 1).add(l);
        }
        for (List<String> b : blocks) out.addAll(parseEventBlock(b));
        return out;
    }

    private static List<Item> parseEventBlock(List<String> block) {
        Matcher tm0 = EVENT_TITLE.matcher(block.get(0));
        String name = tm0.matches() ? clean(tm0.group(1)) : clean(block.get(0));
        List<Item> out = new ArrayList<>();

        String eventStart = null, eventEnd = null;   // -일시
        String ctrlStart = null, ctrlEnd = null;     // -통제시간 / -통제일시 / (교통통제: …)
        String place = null;                         // -장소
        List<String[]> routes = new ArrayList<>();   // [경로 텍스트, start, end, label]
        StringBuilder routeCur = null; String[] routeMeta = null;

        for (int i = 1; i < block.size(); i++) {
            String l = clean(block.get(i));
            if (l.isEmpty()) continue;
            String body = l.replaceFirst("^[-–—ㅁ□○◦•·ㆍ※]\\s*", "");
            String label = body.contains(":") ? body.substring(0, body.indexOf(':')).replaceAll("\\s+", "") : "";
            String after = body.contains(":") ? body.substring(body.indexOf(':') + 1).trim() : body;

            // 소항목 (ㅁ 당제 / ㅁ 장군출진: 날짜 시간) → 통제 시간 초기화해서 다음 경로가 이 시간을 쓰게
            if (SUB_ITEM.matcher(l).matches() && !label.contains("통제") && !label.contains("코스") && !label.contains("구간")) {
                ctrlStart = ctrlEnd = null;
            }

            // 시간: 통제 관련 줄이면 통제 시간, 아니면 일시. "(교통통제: 05:00~10:00)", "(통제: 07:20~09:00)" 가 일시 줄 뒤에 붙어 있을 수도 있음
            Matcher ctrlInline = Pattern.compile("(?:교통\\s*)?통제\\s*(?:시간)?\\s*[:：]?\\s*(\\d{1,2}\\s*[:：]\\s*\\d{2}\\s*[~\\-–∼～]\\s*\\d{1,2}\\s*[:：]\\s*\\d{2})").matcher(l);
            if (ctrlInline.find()) {
                Matcher t = TIME_RANGE.matcher(ctrlInline.group(1));
                if (t.find()) { ctrlStart = hhmm(t.group(1), t.group(2)); ctrlEnd = t.group(3) == null ? null : hhmm(t.group(3), t.group(4)); }
                String before = l.substring(0, ctrlInline.start());
                Matcher t2 = TIME_RANGE.matcher(before);
                if (t2.find()) { eventStart = hhmm(t2.group(1), t2.group(2)); eventEnd = t2.group(3) == null ? null : hhmm(t2.group(3), t2.group(4)); }
            } else {
                Matcher t = TIME_RANGE.matcher(l);
                if (t.find()) {
                    String s = hhmm(t.group(1), t.group(2)), e = t.group(3) == null ? null : hhmm(t.group(3), t.group(4));
                    if (label.contains("통제")) { ctrlStart = s; ctrlEnd = e; }
                    else if (SUB_ITEM.matcher(l).matches() || label.contains("일시") || eventStart == null) { eventStart = s; eventEnd = e; }
                }
            }

            boolean hasArrow = ARROW.matcher(after).find();
            boolean isRouteLabel = label.contains("코스") || label.contains("구간") || label.contains("경로") || label.equals("통제") || label.contains("통제구간");
            boolean startsWithArrow = ARROW.matcher(l).lookingAt();
            boolean prevOpen = routeCur != null && ARROW.matcher(routeCur.toString()).find()
                    && routeCur.toString().matches("(?s).*(→|⟶|⇒|➜|⇄|⇆|↔|->|=>)\\s*$");
            boolean continuation = routeCur != null && (startsWithArrow || prevOpen);
            boolean sibling = routeCur != null && !continuation && hasArrow && label.isEmpty() && !SUB_ITEM.matcher(l).matches();

            if (continuation) {
                routeCur.append(' ').append(after);
                continue;
            }
            if (routeCur != null) { routes.add(new String[] { routeCur.toString(), routeMeta[0], routeMeta[1], routeMeta[2] }); routeCur = null; }
            if (sibling) { // "-통제: 도로A X⟶Y" 다음 줄 "도로B Y⟶Z" 처럼 같은 항목의 다른 구간
                routeCur = new StringBuilder(after);
                continue;
            }

            if ((isRouteLabel && (hasArrow || SEGMENT.matcher(PAREN.matcher(after).replaceAll("")).find())) || (hasArrow && label.isEmpty() && !l.contains("일시"))) {
                routeCur = new StringBuilder(after);
                routeMeta = new String[] { firstNonNull(ctrlStart, eventStart), firstNonNull(ctrlStart != null ? ctrlEnd : null, eventEnd), label };
            } else if (label.contains("장소") && place == null) {
                place = after;
            }
        }
        if (routeCur != null) routes.add(new String[] { routeCur.toString(), routeMeta[0], routeMeta[1], routeMeta[2] });

        String start = firstNonNull(ctrlStart, eventStart), end = firstNonNull(ctrlStart != null ? ctrlEnd : null, eventEnd);
        int n = 0;
        for (String[] r : routes) {
            String text = r[0];
            // "청계북로 청계2가교차로→광교교차로" 처럼 도로명이 앞에 붙은 경우는 그대로 두고 노드로 쪼갠다
            List<String> nodes = splitRoute(text);
            if (nodes.size() < 2) continue;
            n++;
            String label = r[3] == null || r[3].isEmpty() ? "코스" : r[3];
            out.add(new Item("EVENT", name + (routes.size() > 1 ? " #" + n : ""), r[1] != null ? r[1] : start, r[2] != null ? r[2] : end,
                    name + " · " + label + ": " + text, nodes, lanesOf(text), List.of()));
        }
        if (out.isEmpty()) {
            String placeRaw = place != null ? place : name;
            out.add(new Item("EVENT", name, start, end, name + (place != null ? " · " + place : ""),
                    splitPlace(placeRaw), lanesOf(placeRaw), List.of()));
        }
        return out;
    }

    /** 한글 지명 사이의 하이픈도 경유지 구분으로 본다: "월드컵경기장 교차로-구룡사거리" (숫자 사이 "1-2차로", "358-27" 은 그대로) */
    static final Pattern HYPHEN_BETWEEN_NAMES = Pattern.compile("(?<=[가-힣])\\s*[-–—]\\s*(?=[가-힣])");

    /** 행사 코스/통제구간 문자열 → 경유지. "A → B →C", "남이장군사당(용문동107번지)~용문새마을금고구간", "올림픽로 몽촌토성역⟶성내유수지삼거리 하위2개차로 통제", "A~B-C" */
    static List<String> splitRoute(String text) {
        String t = PAREN.matcher(text).replaceAll(" ");
        t = t.replaceAll("(하위\\s*)?(\\d+\\s*개?|全|전)\\s*차로\\s*(통제)?", " ").replaceAll("전면\\s*통제|부분\\s*통제|양방향|진행방향", " ");
        t = HYPHEN_BETWEEN_NAMES.matcher(t).replaceAll("→");
        List<String> out = new ArrayList<>();
        for (String a : ARROW.split(t)) {
            for (String s : SEGMENT.split(a)) {
                String n = cleanNode(s);
                if (n.length() >= 2 && (out.isEmpty() || !out.get(out.size() - 1).equals(n))) out.add(n);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- 유틸

    /** 경유지 이름 정리: 괄호 제거, "(반환)" 등, 끝의 "구간" 제거, 앞뒤 기호 */
    static String cleanNode(String s) {
        String n = PAREN.matcher(s).replaceAll(" ");
        n = n.replaceAll("[※*＊①②③④⑤⑥⑦⑧⑨⑩]", " ");
        n = n.replaceAll("(?<=\\S)\\s*(구간|방면|방향)\\s*$", "");
        n = n.replaceAll("^\\s*[-–—:：,.]+|[-–—:：,.]+\\s*$", "");
        return clean(n);
    }

    /**
     * POI 검색어로 다듬기: 괄호, "앞/건너편/일대/동측/內/舊" 류 수식어 제거, "2出" → "2번출구".
     * "의사당역 2出 앞" → "의사당역 2번출구", "청와대 사랑채 동측 건너편" → "청와대 사랑채", "舊효자파출소 앞" → "효자파출소"
     */
    public static String searchable(String place) {
        String p = clean(place);
        p = PAREN.matcher(p).replaceAll(" ");
        p = p.replaceAll("(\\d+)\\s*出", "$1번출구").replaceAll("出", "출구");
        p = p.replaceAll("[舊內外]", " ").replaceAll("^\\s*구\\s+", "");
        p = p.replaceAll("(?<=\\S)\\s*(앞|옆|뒤|건너편|맞은편|일대|인근|부근|주변|방면|방향|하단|상단|사이|구간|좌측|우측|공터|광장\\s*內|入口)(?=\\s|$)", " ");
        p = p.replaceAll("(?<=\\S)\\s*(동|서|남|북)(측|쪽)(?=\\s|$)", " ");
        p = p.replaceAll("\\s*[~∼～\\-–]\\s*", " ");
        return p.replaceAll("\\s+", " ").trim();
    }

    static String clean(String s) {
        if (s == null) return "";
        return s.replace(' ', ' ').replace('​', ' ').replaceAll("[\\r\\n\\t]+", " ").replaceAll("\\s+", " ").trim();
    }

    static String hhmm(String h, String m) {
        return String.format("%02d:%s", Integer.parseInt(h), m);
    }

    private static String firstNonNull(String a, String b) { return a != null ? a : b; }

    private static Element closestTable(Element el) {
        for (Element p = el.parent(); p != null; p = p.parent()) if (p.tagName().equals("table")) return p;
        return null;
    }

    /** 셀의 텍스트 중 하위 table 을 제외한 부분 */
    private static String ownText(Element td) {
        Element c = td.clone();
        c.select("table").remove();
        return clean(c.text());
    }

    private static String ownTextAll(Element td) { return clean(td.text()); }
}

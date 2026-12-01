package com.tdy.domain.incident.source;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.source.SpaticDetailParser.Item;
import com.tdy.domain.incident.source.SpaticDetailParser.March;
import com.tdy.domain.incident.source.SpaticDetailParser.Post;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.search.dto.Place;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.PoiClient;
import com.tdy.infra.external.WalkRouteClient;

/**
 * 서울경찰청 교통정보센터(SPATIC) "오늘의 행사 및 집회" 크롤러 (EI-11, FR-11).
 *
 * 흐름 (IncidentCollectJob 이 기동 직후 + 매시 5분 + 07:45 에 호출)
 *  1) 오늘 글 찾기 — 글은 매일 07:30 쯤 "MM월 dd일 (요일) 행사 및 집회" 제목으로 올라온다 (같은 날 "서울시내도로공사" 글은 무시)
 *     a. 목록 페이지(assem.do)에 서버가 목록을 넣어 줬으면 거기서 (보통은 JS 로 채우는 페이지라 비어 있음)
 *     b. 아니면 마지막으로 처리한 글(DB 의 SPATIC source_ref 에 들어 있는 mgrSeq, 없으면 tdy.incident.spatic-seed-seq)에서 출발해
 *        상세 페이지의 "다음글" 링크를 따라 최신 글까지 올라가며 오늘 글을 찾는다. 다음글 링크가 없으면 번호를 몇 개 더 열어 본다
 *  2) 상세 페이지를 {@link SpaticDetailParser} 로 자르고
 *  3) 지명을 장소 검색(PoiClient — 카카오 또는 TMAP)으로 좌표로 바꿔 Incident 로 만든다
 *     - 집회 행: 장소가 지점이면 POINT, "A∼B" 구간이면 LINE. ※행진이 있으면 행진마다 LINE 1건을 따로 만든다 (출발 시각 "12:30出" 반영)
 *     - 행사: 코스/통제구간 경로마다 LINE 1건 (시간은 통제시간 우선, 없으면 일시). 통제구간·통제 줄은 kind CONTROL, 코스는 EVENT
 *     - 경유지가 2개 이상인 선은 카카오 도보 경로(WalkRouteClient)로 **도로를 따라** 잇고 반경 spatic-route-radius-m 을 쓴다.
 *       도보 경로를 못 받으면 경유지를 직선으로 잇고 반경 spatic-point-radius-m
 *     - 반경은 통제 수준(통제 없음 / n차선 / 전면통제)별로 다르다 (controlLevelOf)
 *     - 좌표를 하나도 못 찾으면 건너뜀 (영향 계산 불가)
 *  TLS: spatic.go.kr 인증서 체인 문제는 SpaticTls 참고 (spatic-ca-pem / spatic-insecure-tls)
 *  source SPATIC, sourceRef "spatic-<mgrSeq>-<n>[-m<k>]" 로 같은 글을 다시 읽어도 upsert 된다.
 *  오늘 글이 아직 없으면(07:30 전) 빈 목록 — 다음 회차에 다시 시도. TOPIS 에도 집회가 일부 들어오므로 겹칠 수 있다 (중복 정리는 추후).
 *  tdy.incident.spatic-enabled=false 로 끌 수 있다. 사이트 robots.txt 는 크롤링을 지양해 달라고 하므로 요청 간격을 두고 하루 몇 번만 읽는다.
 */
@Component
public class SpaticProtestSource implements IncidentSource {

    private static final Logger log = LoggerFactory.getLogger(SpaticProtestSource.class);
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
    private static final int TIMEOUT_MS = 12_000;
    private static final long REQUEST_GAP_MS = 1200;
    private static final int MAX_HOPS = 40;          // 다음글 링크를 최대 몇 번 따라갈지
    private static final int MAX_PROBE = 8;          // 다음글 링크가 없을 때 번호를 몇 개 더 열어 볼지
    private static final Pattern MGR_SEQ = Pattern.compile("mgrSeq=(\\d+)");
    /**
     * source_ref 에서 글 번호(mgrSeq) 꺼내기 — 5자리 이하만 글 번호로 본다 (2026-11 기준 2,300번대).
     * 예전 수집기가 남긴 "spatic-261109-01"(날짜 6자리)이나 저장 파일용 임시 번호(9000000대)를 글 번호로 읽으면
     * 없는 글에서 탐색을 시작해 오늘 글을 영영 못 찾는다.
     */
    private static final Pattern REF_SEQ = Pattern.compile("^spatic-(\\d{1,5})-");
    /** 서울 근방 좌표만 인정 (POI 가 엉뚱한 지역을 돌려주는 경우 걸러냄) */
    private static final double LAT_MIN = 37.35, LAT_MAX = 37.75, LNG_MIN = 126.70, LNG_MAX = 127.30;
    private static final double MAX_LEG_M = 8_000;   // 경로 안에서 인접 경유지 사이 최대 거리 (넘으면 엉뚱한 POI 로 보고 버림)
    private static final double SEOUL_LAT = 37.5665, SEOUL_LNG = 126.9780;

    private final TdyProperties props;
    private final PoiClient poiClient;
    private final WalkRouteClient walkRouteClient;
    private final IncidentMapper incidentMapper;
    /** 지명 → 좌표 캐시 (같은 지명이 매일 반복되므로). 실패도 기록해 재검색을 줄인다 */
    private final Map<String, Optional<PathPoint>> geoCache = new ConcurrentHashMap<>();
    /** 경유지 목록 → 도보 경로 캐시 (같은 글을 매시 다시 읽을 때 카카오 쿼터를 아끼기 위해) */
    private final Map<String, List<PathPoint>> walkCache = new ConcurrentHashMap<>();
    private volatile javax.net.ssl.SSLSocketFactory sslFactory;
    private volatile boolean sslInit;

    public SpaticProtestSource(TdyProperties props, PoiClient poiClient, WalkRouteClient walkRouteClient, IncidentMapper incidentMapper) {
        this.props = props;
        this.poiClient = poiClient;
        this.walkRouteClient = walkRouteClient;
        this.incidentMapper = incidentMapper;
    }

    @Override
    public String sourceCode() { return "SPATIC"; }

    @Override
    public boolean enabled() { return props.getIncident().isSpaticEnabled(); }

    @Override
    public List<Incident> fetch(LocalDate date) {
        try {
            Post post = null;
            try {
                post = findPost(date);
            } catch (Exception e) {
                log.warn("[SPATIC] 사이트 읽기 실패: {} — 대비용 파일을 찾아봅니다", e.toString());
            }
            if (post == null) post = fallbackPost(date); // 사이트에서 못 읽었을 때: 서버 폴더의 spatic_today.html → 내장 사본
            if (post == null) {
                log.info("[SPATIC] {} 자 '행사 및 집회' 글을 아직 찾지 못했습니다 (보통 07:30 쯤 게시) — 다음 회차에 다시 시도", date);
                return List.of();
            }
            List<Incident> out = toIncidents(post, date);
            log.info("[SPATIC] mgrSeq={} '{}' → 항목 {}개 → 이례상황 {}건 (좌표 확인된 것만)", post.mgrSeq(), post.title(), post.items().size(), out.size());
            return out;
        } catch (Exception e) {
            log.warn("[SPATIC] 수집 실패 (무시): {}", e.toString());
            return List.of();
        }
    }

    // ---------------------------------------------------------------- 1) 오늘 글 찾기

    Post findPost(LocalDate date) throws Exception {
        // 0. 시연·긴급용 우회: 저장해 둔 HTML 파일, 또는 지정한 글 번호를 바로 읽는다 (탐색 생략)
        Post forced = forcedPost(date);
        if (forced != null) return forced;

        // a. 목록 페이지
        try {
            Document list = get(props.getIncident().getSpaticUrl());
            for (SpaticDetailParser.ListRow r : SpaticDetailParser.parseList(list)) {
                if (!SpaticDetailParser.isTargetTitle(r.title())) continue;
                if (r.date().startsWith(date.toString()) || titleMatches(r.title(), date)) {
                    Post p = fetchPost(r.mgrSeq());
                    if (p != null && date.equals(p.date())) return p;
                }
            }
        } catch (Exception e) {
            log.debug("[SPATIC] 목록 페이지 읽기 실패 (상세 페이지 탐색으로 진행): {}", e.toString());
        }

        // b. 마지막 글에서 "다음글" 링크를 따라 올라가기
        int seq = Math.max(lastKnownSeq(), props.getIncident().getSpaticSeedSeq());
        if (seq <= 0) {
            log.warn("[SPATIC] 출발할 글 번호가 없습니다 — tdy.incident.spatic-seed-seq 를 최근 글의 mgrSeq 로 설정하세요");
            return null;
        }
        StringBuilder trail = new StringBuilder(); // 어떤 글을 열어 봤는지 (못 찾았을 때 원인 확인용 로그)
        Integer newest = null;
        for (int hop = 0; hop < MAX_HOPS; hop++) {
            Document doc = getDetail(seq);
            if (doc == null) { trail.append(seq).append("=없음 "); break; }
            Post p = SpaticDetailParser.parse(doc, seq);
            trail.append(seq).append("='").append(p.title()).append("'(").append(p.date()).append(") ");
            if (SpaticDetailParser.isTargetTitle(p.title()) && date.equals(p.date())) return p;
            newest = seq;
            if (p.date() != null && p.date().isAfter(date)) break; // 이미 내일 글 — 오늘 글은 없음
            Integer next = nextSeq(doc);
            if (next == null || next <= seq) { trail.append("(다음글 링크 없음) "); break; }
            seq = next;
        }
        // c. 다음글 링크가 없으면 번호를 몇 개 더 열어 본다 (글 번호는 순차 증가)
        int base = newest != null ? newest : seq;
        int misses = 0;
        for (int s = base + 1; s <= base + MAX_PROBE && misses < 4; s++) {
            Document doc = getDetail(s);
            if (doc == null) { misses++; trail.append(s).append("=없음 "); continue; }
            misses = 0;
            Post p = SpaticDetailParser.parse(doc, s);
            trail.append(s).append("='").append(p.title()).append("'(").append(p.date()).append(") ");
            if (SpaticDetailParser.isTargetTitle(p.title()) && date.equals(p.date())) return p;
        }
        log.info("[SPATIC] 탐색 기록 (출발 {}): {}", Math.max(lastKnownSeq(), props.getIncident().getSpaticSeedSeq()), trail.toString().trim());
        return null;
    }

    /** 서버 실행 폴더(backend)에 두면 설정 없이 바로 읽히는 파일 이름 */
    static final String TODAY_FILE = "spatic_today.html";

    /**
     * 사이트 탐색이 실패했을 때의 대비책 (설정 불필요, 순서대로):
     *  1) 서버를 실행한 폴더(backend)의 {@value #TODAY_FILE} — 브라우저에서 오늘 글을 "다른 이름으로 저장"해 두면 됨. 날짜가 달라도 오늘 것으로 씀
     *  2) jar 에 내장된 사본 classpath:spatic/today_yyyyMMdd.html — 그 날짜에만 사용
     */
    private Post fallbackPost(LocalDate date) {
        try {
            java.io.File f = new java.io.File(TODAY_FILE);
            if (f.isFile()) {
                Post p = SpaticDetailParser.parse(Jsoup.parse(f, null, props.getIncident().getSpaticDetailUrl()), 0);
                if (SpaticDetailParser.isTargetTitle(p.title())) {
                    int seq = seqFromHtml(Jsoup.parse(f, null, props.getIncident().getSpaticDetailUrl()));
                    log.info("[SPATIC] 사이트 대신 {} 파일을 읽습니다 ('{}', 글 날짜 {})", f.getAbsolutePath(), p.title(), p.date());
                    return new Post(seq > 0 ? seq : 9000000 + (int) (date.toEpochDay() % 1000000), p.title(), p.date(), p.items());
                }
                log.warn("[SPATIC] {} 는 '행사 및 집회' 글이 아닙니다: '{}'", f.getName(), p.title());
            }
            String res = "spatic/today_" + date.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) + ".html";
            try (java.io.InputStream in = getClass().getClassLoader().getResourceAsStream(res)) {
                if (in == null) return null;
                Document doc = Jsoup.parse(in, "UTF-8", props.getIncident().getSpaticDetailUrl());
                Post p = SpaticDetailParser.parse(doc, 0);
                int seq = seqFromHtml(doc);
                log.info("[SPATIC] 사이트 대신 내장 사본 {} 을 읽습니다 ('{}', 항목 {}개)", res, p.title(), p.items().size());
                return new Post(seq > 0 ? seq : 9000000 + (int) (date.toEpochDay() % 1000000), p.title(), p.date(), p.items());
            }
        } catch (Exception e) {
            log.warn("[SPATIC] 대비용 파일 읽기 실패: {}", e.toString());
            return null;
        }
    }

    /**
     * 시연·긴급용: 설정으로 글을 직접 지정한다.
     *  - spatic-local-html: 브라우저에서 "다른 이름으로 저장"한 상세 페이지 HTML 파일 경로 → 사이트 접속 없이 그 파일을 읽는다
     *  - spatic-fixed-seq: 글 번호(mgrSeq) → 탐색 없이 그 글을 바로 읽는다
     * 둘 다 제목에 '행사 및 집회'만 있으면 쓴다. 날짜가 오늘과 다르면 경고만 남기고 오늘 이례상황으로 넣는다 (시연 목적).
     * 어느 쪽도 설정되지 않았으면 null.
     */
    private Post forcedPost(LocalDate date) {
        String file = props.getIncident().getSpaticLocalHtml();
        int fixed = props.getIncident().getSpaticFixedSeq();
        if ((file == null || file.isBlank()) && fixed <= 0) return null;
        try {
            Document doc;
            int seq;
            if (file != null && !file.isBlank()) {
                java.io.File f = new java.io.File(file.trim());
                if (!f.isFile()) { log.warn("[SPATIC] spatic-local-html 파일이 없습니다: {}", f.getAbsolutePath()); return null; }
                doc = Jsoup.parse(f, null, props.getIncident().getSpaticDetailUrl()); // charset null: 파일의 meta charset 로 자동 판별 (브라우저 저장본은 UTF-8)
                seq = fixed > 0 ? fixed : seqFromHtml(doc);
                log.info("[SPATIC] 저장된 HTML 파일을 읽습니다: {} (mgrSeq {})", f.getName(), seq);
            } else {
                seq = fixed;
                doc = getDetail(seq);
                if (doc == null) {
                    // 페이지가 비어 보이면 무엇이 왔는지 앞부분을 남긴다 (차단 페이지·구조 변경 확인용)
                    Document raw = get(detailUrl(seq));
                    String body = raw.body() == null ? "" : raw.body().text();
                    log.warn("[SPATIC] spatic-fixed-seq={} 페이지에서 제목 칸을 찾지 못했습니다. 받은 내용 앞부분: {}", seq, body.substring(0, Math.min(200, body.length())));
                    return null;
                }
            }
            Post p = SpaticDetailParser.parse(doc, seq);
            if (!SpaticDetailParser.isTargetTitle(p.title())) {
                log.warn("[SPATIC] 지정한 글(mgrSeq {})의 제목이 '행사 및 집회' 글이 아닙니다: '{}'", seq, p.title());
                return null;
            }
            if (!date.equals(p.date())) log.warn("[SPATIC] 지정한 글(mgrSeq {}) 날짜 {} ≠ 오늘 {} — 시연용으로 오늘 이례상황에 넣습니다", seq, p.date(), date);
            return p;
        } catch (Exception e) {
            log.warn("[SPATIC] 지정한 글 읽기 실패: {}", e.toString());
            return null;
        }
    }

    /** 저장한 HTML 의 "이전글" 링크 번호 + 1 (= 이 글의 번호) 로 추정. 이전글이 없으면 "다음글" − 1, 그것도 없으면 0 */
    private static int seqFromHtml(Document doc) {
        Integer prev = siblingSeq(doc, "이전글"), next = siblingSeq(doc, "다음글");
        if (prev != null) return prev + 1;
        if (next != null) return next - 1;
        return 0;
    }

    private static Integer siblingSeq(Document doc, String labelText) {
        for (Element li : doc.select("ul.notice_siblings li, li")) {
            Element a = li.selectFirst("a[href*=mgrSeq]");
            if (a == null) continue;
            String label = li.text().replace(a.text(), "").replaceAll("\\s+", "");
            if (!label.contains(labelText)) continue;
            Matcher m = MGR_SEQ.matcher(a.attr("href"));
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        return null;
    }

    private Post fetchPost(int mgrSeq) throws Exception {
        Document doc = getDetail(mgrSeq);
        return doc == null ? null : SpaticDetailParser.parse(doc, mgrSeq);
    }

    /** 상세 페이지. 글이 없으면(제목 비어 있음) null */
    private Document getDetail(int mgrSeq) throws Exception {
        Document doc;
        try {
            doc = get(detailUrl(mgrSeq));
        } catch (org.jsoup.HttpStatusException e) {
            log.debug("[SPATIC] mgrSeq={} HTTP {} — 없는 글로 간주", mgrSeq, e.getStatusCode());
            return null;
        }
        Element title = doc.selectFirst("li.notice_head span.notice_contents");
        if (title == null || title.text().isBlank()) return null;
        return doc;
    }

    private String detailUrl(int mgrSeq) {
        return props.getIncident().getSpaticDetailUrl() + (props.getIncident().getSpaticDetailUrl().contains("?") ? "&" : "?") + "mgrSeq=" + mgrSeq;
    }

    /** "다음글" 링크의 mgrSeq (다음글 = 더 새 글) */
    public static Integer nextSeq(Document doc) {
        // <li><span>다음글</span><span><a href="…getInfoView.do?mgrSeq=2314">제목</a></span></li>
        for (Element li : doc.select("ul.notice_siblings li, li")) {
            Element a = li.selectFirst("a[href*=mgrSeq]");
            if (a == null) continue;
            String label = li.text().replace(a.text(), "").replaceAll("\\s+", "");
            if (!label.contains("다음글")) continue;
            Matcher m = MGR_SEQ.matcher(a.attr("href"));
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        return null;
    }

    private static boolean titleMatches(String title, LocalDate date) {
        return title != null && title.replaceAll("\\s+", "").contains(String.format("%02d월%02d일", date.getMonthValue(), date.getDayOfMonth()));
    }

    /** DB 에 저장된 SPATIC source_ref("spatic-<mgrSeq>-…") 중 가장 큰 글 번호. 없으면 0 */
    public int lastKnownSeq() {
        int max = 0;
        try {
            for (String ref : incidentMapper.findSourceRefsBySource("SPATIC")) {
                Matcher m = REF_SEQ.matcher(ref == null ? "" : ref);
                if (m.find()) max = Math.max(max, Integer.parseInt(m.group(1)));
            }
        } catch (Exception e) {
            log.debug("[SPATIC] 마지막 글 번호 조회 실패: {}", e.toString());
        }
        return max;
    }

    private Document get(String url) throws Exception {
        try { Thread.sleep(REQUEST_GAP_MS); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        org.jsoup.Connection c = Jsoup.connect(url).userAgent(UA).referrer("https://www.spatic.go.kr/spatic/main/assem.do").timeout(TIMEOUT_MS)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ko-KR,ko;q=0.9,en-US;q=0.8,en;q=0.7")
                .ignoreContentType(true);
        javax.net.ssl.SSLSocketFactory f = ssl();
        if (f != null) c.sslSocketFactory(f);
        return c.get();
    }

    private javax.net.ssl.SSLSocketFactory ssl() {
        if (!sslInit) {
            synchronized (this) {
                if (!sslInit) {
                    sslFactory = SpaticTls.socketFactory(props.getIncident().getSpaticCaPem(), props.getIncident().isSpaticInsecureTls());
                    sslInit = true;
                }
            }
        }
        return sslFactory;
    }

    // ---------------------------------------------------------------- 3) Item → Incident

    public List<Incident> toIncidents(Post post, LocalDate date) {
        List<Incident> out = new ArrayList<>();
        int n = 0;
        for (Item it : post.items()) {
            n++;
            String refBase = "spatic-" + post.mgrSeq() + "-" + n;
            OffsetDateTime start = at(date, it.start(), LocalTime.of(9, 0));
            OffsetDateTime end = at(date, it.end(), null);
            if (end == null || !end.isAfter(start)) end = start.plusHours(2);

            // 본 항목: 장소(지점 또는 구간/경로)
            List<PathPoint> pts = geocodeAll(it.placeNodes());
            String kind = kindOf(it);
            String level = controlLevelOf(it);
            int radius = props.getIncident().spaticPointRadius(level);
            if (!pts.isEmpty()) {
                Incident i = base(kind, it, start, end, refBase, radius);
                i.setMarch(isCourse(it, kind));
                i.setControlLevel(level);
                i.setTitle(cut(titleOf(it), 190));
                i.setGeometry(pts.size() >= 2 ? lineGeometry(pts, level) : Geometry.point(pts.get(0).getLat(), pts.get(0).getLng(), radius));
                out.add(i);
            } else {
                log.debug("[SPATIC] 좌표 없음 → 건너뜀: {}", it.placeRaw());
            }

            // 행진: 경로마다 LINE
            int k = 0;
            for (March m : it.marches()) {
                k++;
                List<PathPoint> line = geocodeAll(m.nodes());
                if (line.size() < 2) {
                    log.debug("[SPATIC] 행진 좌표 부족 → 건너뜀: {}", m.nodes());
                    continue;
                }
                OffsetDateTime ms = m.departHHmm() != null ? at(date, m.departHHmm(), null) : start;
                if (ms == null || ms.isBefore(start)) ms = start;
                OffsetDateTime me = end.isAfter(ms) ? end : ms.plusHours(2);
                Incident i = base("PROTEST", it, ms, me, refBase + "-m" + k, radius);
                String marchLevel = controlLevelOf(m.note() == null ? null : SpaticDetailParser.lanesOf(m.note()));
                i.setMarch(true);
                i.setControlLevel(marchLevel);
                String mt = "행진 " + String.join(" → ", m.nodes());
                i.setTitle(cut(mt, 190));
                i.setPlaceText(cut(mt + (m.note() != null ? " (" + m.note() + ")" : ""), 290));
                if (m.note() != null) {
                    String lanes = SpaticDetailParser.lanesOf(m.note());
                    i.setDetourText(lanes != null ? lanes + " 통제 신고 (행진)" : "행진 " + m.note());
                }
                i.setGeometry(lineGeometry(line, marchLevel));
                out.add(i);
            }
        }
        return out;
    }

    /**
     * 경유지(2개 이상) → LINE geometry. 카카오 도보 경로로 도로를 따라 잇고(반경 spatic-line-radius-m),
     * 못 받으면 경유지 직선(반경 spatic-point-radius-m). 반경은 통제 수준(level)별. 같은 경유지 조합은 캐시.
     */
    Geometry lineGeometry(List<PathPoint> waypoints, String level) {
        String key = waypoints.stream().map(p -> String.format(java.util.Locale.ROOT, "%.5f,%.5f", p.getLat(), p.getLng())).reduce((a, b) -> a + "|" + b).orElse("");
        List<PathPoint> routed = walkCache.computeIfAbsent(key, k -> {
            try {
                List<PathPoint> r = walkRouteClient.route(waypoints);
                return r == null ? List.of() : r;
            } catch (Exception e) {
                log.debug("[SPATIC] 도보 경로 실패, 직선 사용: {}", e.toString());
                return List.of();
            }
        });
        // 도보 API 가 경유지를 그대로 돌려준 경우(Mock·조각 실패)는 "도로를 따라간 선" 이 아니므로 넓은 반경을 쓴다
        boolean routedOk = routed.size() > waypoints.size();
        if (routedOk) return Geometry.line(routed, props.getIncident().spaticLineRadius(level));
        return Geometry.line(waypoints, props.getIncident().spaticPointRadius(level));
    }

    private Incident base(String kind, Item it, OffsetDateTime start, OffsetDateTime end, String ref, int radius) {
        Incident i = new Incident();
        i.setKind(kind);
        i.setPlaceText(cut(it.placeRaw(), 290));
        i.setStartsAt(start);
        i.setEndsAt(end);
        i.setSource("SPATIC");
        i.setSourceRef(cut(ref, 190));
        i.setConfidence("MEDIUM");
        i.setDetourText(it.lanes() == null ? null : it.lanes() + " 통제 신고");
        return i;
    }

    /** 집회 → PROTEST, 행사의 통제구간/통제 줄 → CONTROL, 코스 등 → EVENT */
    static String kindOf(Item it) {
        if ("PROTEST".equals(it.kind())) return "PROTEST";
        String p = it.placeRaw() == null ? "" : it.placeRaw();
        return (p.contains("· 통제구간") || p.contains("· 통제:") || p.contains("· 통제 :")) ? "CONTROL" : "EVENT";
    }

    // ---- 분류 (FR-11 지연 계산용): 행진 여부 × 통제 수준. 느려지는 정도·범위는 이 분류로 정한다 ----

    /**
     * 차로 메모("1개차로", "하위2개차로", "편도全차로") → 통제 수준 (Incident.CONTROL_*).
     * 全차로는 편도여도 전면통제로 본다(그 방향 버스는 못 지나간다). 메모가 없으면 통제 없음.
     */
    public static String controlLevelOf(String lanes) {
        if (lanes == null || lanes.isBlank()) return Incident.CONTROL_NONE;
        String s = lanes.replaceAll("\\s+", "");
        return s.contains("全차로") || s.contains("전차로") ? Incident.CONTROL_FULL : Incident.CONTROL_PARTIAL;
    }

    /**
     * 본 항목(집회 장소 / 행사의 코스·통제구간·장소)의 통제 수준.
     *  - 원문에 "전면통제" 가 있으면 전면통제
     *  - 차로 메모가 있으면 그 메모대로
     *  - 차로 메모 없이 코스·통제구간(경유지 2개 이상)만 적힌 행사는 도로를 막는 것으로 보고 전면통제
     *  - 그 밖(인도 집회, 장소만 적힌 행사)은 통제 없음
     */
    public static String controlLevelOf(Item it) {
        String raw = it.placeRaw() == null ? "" : it.placeRaw().replaceAll("\\s+", "");
        if (raw.contains("전면통제")) return Incident.CONTROL_FULL;
        if (it.lanes() != null) return controlLevelOf(it.lanes());
        return !"PROTEST".equals(it.kind()) && it.placeNodes().size() >= 2 ? Incident.CONTROL_FULL : Incident.CONTROL_NONE;
    }

    /** 본 항목이 "움직이는 행렬"인지: 행사의 코스(마라톤 등)만. 집회의 행진은 ※행진 줄마다 따로 만든다(toIncidents) */
    static boolean isCourse(Item it, String kind) {
        return "EVENT".equals(kind) && it.placeNodes().size() >= 2;
    }

    static String titleOf(Item it) {
        if ("PROTEST".equals(it.kind())) {
            String t = it.placeRaw().replaceAll("\\s*\\((?:[^()]*?(?:차로|인도|도로|번지)[^()]*)\\)", "").trim();
            return t.isEmpty() ? it.placeRaw() : t;
        }
        // 행사: "행사명 · 라벨: 경로" → "행사명 (라벨)"
        String raw = it.placeRaw();
        int sep = raw.indexOf(" · ");
        if (sep < 0) return raw;
        String name = raw.substring(0, sep);
        String rest = raw.substring(sep + 3);
        int colon = rest.indexOf(':');
        String label = colon > 0 ? rest.substring(0, colon).trim() : rest.trim();
        return name + " (" + label + ")";
    }

    // ---------------------------------------------------------------- 좌표

    /**
     * 지명 목록 → 좌표 목록. 못 찾은 것은 빼고, 앞뒤 두 칸 안의 이웃 어느 것과도 MAX_LEG_M 넘게 떨어진 점은
     * 엉뚱한 POI 로 보고 버린다. 인접 중복 제거.
     *  - 이웃과 비교하는 이유: 예전엔 전체의 중앙과 비교했는데, 마라톤처럼 긴 코스(광화문 → 잠실, 13km)는 끝 구간이 중앙에서 8km 를 넘어 잘려 나갔다
     *  - 두 칸까지 보는 이유: 바로 옆 지점이 틀렸더라도 그다음 지점과 가까우면 살린다 (틀린 점 하나 때문에 옆 점까지 버려지지 않게)
     */
    List<PathPoint> geocodeAll(List<String> names) {
        List<PathPoint> found = new ArrayList<>();
        List<String> foundNames = new ArrayList<>();
        for (String name : names) {
            geocode(name).ifPresent(p -> { found.add(p); foundNames.add(name); });
        }
        if (found.isEmpty()) return found;
        List<PathPoint> out = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            PathPoint p = found.get(i);
            if (found.size() >= 3 && !nearNeighbor(found, i)) {
                log.debug("[SPATIC] '{}' 좌표가 앞뒤 경유지에서 너무 멀어 제외", foundNames.get(i));
                continue;
            }
            if (!out.isEmpty()) {
                PathPoint last = out.get(out.size() - 1);
                if (GeoUtil.distanceM(last.getLat(), last.getLng(), p.getLat(), p.getLng()) < 5) continue; // 같은 지점 반복
            }
            out.add(p);
        }
        return out;
    }

    /** i 번째 점이 앞뒤 두 칸 안의 이웃 중 하나와 MAX_LEG_M 안에 있는가 */
    private static boolean nearNeighbor(List<PathPoint> pts, int i) {
        PathPoint p = pts.get(i);
        for (int j = Math.max(0, i - 2); j <= Math.min(pts.size() - 1, i + 2); j++) {
            if (j == i) continue;
            PathPoint q = pts.get(j);
            if (GeoUtil.distanceM(p.getLat(), p.getLng(), q.getLat(), q.getLng()) <= MAX_LEG_M) return true;
        }
        return false;
    }

    /**
     * 지명 하나 → 좌표. 장소 검색(PoiClient)으로 "검색어 전체 → 앞 도로명 뗀 것 → 어절 줄이기" 순서로 찾고 서울 근방만 인정.
     * 예) "청계북로 청계2가교차로" → "청계2가교차로", "의사당역2出앞" → "의사당역2번출구", "舊효자파출소 앞" → "효자파출소"
     */
    Optional<PathPoint> geocode(String name) {
        String q0 = SpaticDetailParser.searchable(name);
        if (q0.length() < 2) return Optional.empty();
        return geoCache.computeIfAbsent(q0, q -> {
            LinkedHashMap<String, Boolean> tries = new LinkedHashMap<>();
            tries.put(q, true);
            String[] words = q.split(" ");
            if (words.length >= 2 && words[0].matches(".*(로|길|대로)$")) tries.put(String.join(" ", java.util.Arrays.copyOfRange(words, 1, words.length)), true);
            for (int n = Math.min(3, words.length - 1); n >= 1; n--) tries.put(String.join(" ", java.util.Arrays.copyOfRange(words, 0, n)), true);
            for (String t : tries.keySet()) {
                if (t.length() < 2) continue;
                try {
                    for (Place pl : poiClient.search(t, SEOUL_LAT, SEOUL_LNG)) {
                        if (pl.lat() == null || pl.lng() == null) continue;
                        if (pl.lat() < LAT_MIN || pl.lat() > LAT_MAX || pl.lng() < LNG_MIN || pl.lng() > LNG_MAX) continue;
                        return Optional.of(new PathPoint(pl.lat(), pl.lng()));
                    }
                } catch (Exception e) {
                    log.debug("[SPATIC] POI 검색 실패 '{}': {}", t, e.toString());
                }
            }
            return Optional.empty();
        });
    }

    // ---------------------------------------------------------------- 유틸

    private static OffsetDateTime at(LocalDate d, String hhmm, LocalTime fallback) {
        LocalTime t = hhmm == null ? null : TimeUtil.parseHHmm(hhmm);
        if (t == null) t = fallback;
        if (t == null) return null;
        return ZonedDateTime.of(d, t, TimeUtil.SEOUL).toOffsetDateTime();
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }
}

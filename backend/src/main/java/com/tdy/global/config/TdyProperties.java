package com.tdy.global.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 tdy.* 설정을 담는 클래스.
 * JWT 비밀키, 외부 API 키, 푸시(VAPID) 키, 실시간 폴링 주기 등을 한 곳에서 읽는다.
 * (NFR-03: API 키는 서버에서만 보관한다)
 */
@ConfigurationProperties(prefix = "tdy")
public class TdyProperties {

    private Jwt jwt = new Jwt();
    private Api api = new Api();
    private Push push = new Push();
    private Realtime realtime = new Realtime();
    private Cors cors = new Cors();
    private Master master = new Master();
    private Sync sync = new Sync();
    private Chat chat = new Chat();
    private Incident incident = new Incident();
    private Transit transit = new Transit();
    private Subway subway = new Subway();
    private Ai ai = new Ai();

    /** MOCK 모드 여부: 경기도/서울 버스 키가 둘 다 비어 있으면 true */
    public boolean isMockMode() {
        return isBlank(api.getGyeonggiKey()) && isBlank(api.getSeoulKey());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }
    public Api getApi() { return api; }
    public void setApi(Api api) { this.api = api; }
    public Push getPush() { return push; }
    public void setPush(Push push) { this.push = push; }
    public Realtime getRealtime() { return realtime; }
    public void setRealtime(Realtime realtime) { this.realtime = realtime; }
    public Master getMaster() { return master; }
    public void setMaster(Master master) { this.master = master; }
    public Sync getSync() { return sync; }
    public void setSync(Sync sync) { this.sync = sync; }
    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }
    public Chat getChat() { return chat; }
    public void setChat(Chat chat) { this.chat = chat; }
    public Incident getIncident() { return incident; }
    public void setIncident(Incident incident) { this.incident = incident; }
    public Transit getTransit() { return transit; }
    public void setTransit(Transit transit) { this.transit = transit; }
    public Subway getSubway() { return subway; }
    public void setSubway(Subway subway) { this.subway = subway; }
    public Ai getAi() { return ai; }
    public void setAi(Ai ai) { this.ai = ai; }

    public static class Jwt {
        private String secret;
        private int expiryDays = 7;
        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
        public int getExpiryDays() { return expiryDays; }
        public void setExpiryDays(int expiryDays) { this.expiryDays = expiryDays; }
    }

    public static class Api {
        private String gyeonggiKey = "";
        private String seoulKey = "";
        private String seoulSubwayKey = "";
        private String tmapKey = "";
        private String kakaoRestKey = "";
        private String kakaoJsKey = "";   // 카카오맵 JavaScript 키 — 프론트 지도(JS SDK)용. REST 키와 다른 값
        private String mapProvider = "";  // 프론트 지도: tmap | kakao. 비면 키가 있는 쪽 (둘 다 있으면 tmap)
        public String getKakaoJsKey() { return kakaoJsKey; }
        public void setKakaoJsKey(String kakaoJsKey) { this.kakaoJsKey = kakaoJsKey; }
        public boolean hasKakaoJsKey() { return !isBlank(kakaoJsKey); }
        public String getMapProvider() { return mapProvider; }
        public void setMapProvider(String mapProvider) { this.mapProvider = mapProvider; }
        /** 실제로 쓸 지도: map-provider 에 적은 쪽의 키가 있으면 그쪽, 아니면 키가 있는 쪽. 둘 다 없으면 tmap (프론트가 "키 없음" 안내) */
        public String effectiveMapProvider() {
            boolean wantKakao = "kakao".equalsIgnoreCase(mapProvider == null ? "" : mapProvider.trim());
            if (wantKakao && hasKakaoJsKey()) return "kakao";
            if (hasTmapKey()) return "tmap";
            return hasKakaoJsKey() ? "kakao" : "tmap";
        }
        private String searchProvider = ""; // 장소 검색·좌표→주소: kakao | tmap. 비면 카카오 REST 키가 있으면 kakao, 없으면 tmap
        public String getSearchProvider() { return searchProvider; }
        public void setSearchProvider(String searchProvider) { this.searchProvider = searchProvider; }
        /** 실제로 쓸 장소 검색: search-provider 에 적은 쪽의 키가 있으면 그쪽, 아니면 카카오 → TMAP 순으로 키가 있는 쪽. 둘 다 없으면 mock */
        public String effectiveSearchProvider() {
            boolean wantTmap = "tmap".equalsIgnoreCase(searchProvider == null ? "" : searchProvider.trim());
            if (wantTmap && hasTmapKey()) return "tmap";
            if (hasKakaoRestKey()) return "kakao";
            return hasTmapKey() ? "tmap" : "mock";
        }
        /** 톡캘린더 연동용 카카오 로그인 앱의 REST API 키(= OAuth client_id)와 클라이언트 시크릿. 경로 탐색 키(kakaoRestKey)와 다른 앱이어도 된다 */
        private String kakaoLoginRestKey = "";
        private String kakaoLoginClientSecret = "";
        /** 구글 캘린더 연동용 OAuth 클라이언트 ID (…apps.googleusercontent.com). 로그인 주소에 그대로 실리는 공개값 */
        private String googleClientId = "";
        public String getGoogleClientId() { return googleClientId; }
        public void setGoogleClientId(String googleClientId) { this.googleClientId = googleClientId; }
        public String getGyeonggiKey() { return gyeonggiKey; }
        public void setGyeonggiKey(String gyeonggiKey) { this.gyeonggiKey = gyeonggiKey; }
        public String getSeoulKey() { return seoulKey; }
        public void setSeoulKey(String seoulKey) { this.seoulKey = seoulKey; }
        public String getSeoulSubwayKey() { return seoulSubwayKey; }
        public void setSeoulSubwayKey(String seoulSubwayKey) { this.seoulSubwayKey = seoulSubwayKey; }
        public String getTmapKey() { return tmapKey; }
        public void setTmapKey(String tmapKey) { this.tmapKey = tmapKey; }
        public boolean hasTmapKey() { return !isBlank(tmapKey); }
        public String getKakaoRestKey() { return kakaoRestKey; }
        public void setKakaoRestKey(String kakaoRestKey) { this.kakaoRestKey = kakaoRestKey; }
        public boolean hasKakaoRestKey() { return !isBlank(kakaoRestKey); }
        public String getKakaoLoginRestKey() { return kakaoLoginRestKey; }
        public void setKakaoLoginRestKey(String kakaoLoginRestKey) { this.kakaoLoginRestKey = kakaoLoginRestKey; }
        public boolean hasKakaoLoginRestKey() { return !isBlank(kakaoLoginRestKey); }
        public String getKakaoLoginClientSecret() { return kakaoLoginClientSecret; }
        public void setKakaoLoginClientSecret(String kakaoLoginClientSecret) { this.kakaoLoginClientSecret = kakaoLoginClientSecret; }
        public boolean hasSeoulSubwayKey() { return !isBlank(seoulSubwayKey); }
    }

    public static class Push {
        private String vapidPublic = "";
        private String vapidPrivate = "";
        private String subject = "mailto:admin@tdy.app";
        public String getVapidPublic() { return vapidPublic; }
        public void setVapidPublic(String vapidPublic) { this.vapidPublic = vapidPublic; }
        public String getVapidPrivate() { return vapidPrivate; }
        public void setVapidPrivate(String vapidPrivate) { this.vapidPrivate = vapidPrivate; }
        public String getSubject() { return subject; }
        public void setSubject(String subject) { this.subject = subject; }
        public boolean hasKeys() { return !isBlank(vapidPublic) && !isBlank(vapidPrivate); }
    }

    /** 좌석 예측 AI 서버(TDY_ai, FastAPI) 연결 설정 — HttpSeatPredictor */
    public static class Ai {
        private boolean enabled = false;
        private String baseUrl = "http://localhost:8000";
        private int timeoutMs = 2000;
        private int retrySeconds = 30;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public int getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
        public int getRetrySeconds() { return retrySeconds; }
        public void setRetrySeconds(int retrySeconds) { this.retrySeconds = retrySeconds; }
    }

    public static class Realtime {
        private int pollSeconds = 30;
        private int activeRouteTtlMinutes = 5;
        public int getPollSeconds() { return pollSeconds; }
        public void setPollSeconds(int pollSeconds) { this.pollSeconds = pollSeconds; }
        public int getActiveRouteTtlMinutes() { return activeRouteTtlMinutes; }
        public void setActiveRouteTtlMinutes(int activeRouteTtlMinutes) { this.activeRouteTtlMinutes = activeRouteTtlMinutes; }
    }

    public static class Cors {
        private String allowedOrigins = "http://localhost:5173";
        public String getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(String allowedOrigins) { this.allowedOrigins = allowedOrigins; }
        public String[] originsArray() { return allowedOrigins.split("\\s*,\\s*"); }
    }

    /** 마스터 데이터(CSV) 적재 */
    public static class Master {
        private boolean autoLoad = true;   // 기동 시 resources/db/data/*.csv 적재
        public boolean isAutoLoad() { return autoLoad; }
        public void setAutoLoad(boolean autoLoad) { this.autoLoad = autoLoad; }
    }

    /** 공공데이터 동기화 배치 */
    public static class Sync {
        private boolean startupFull = false; // 기동 시 전체 노선 동기화 (마스터 CSV 가 있으면 불필요 → 기본 false)
        private int dailyLimit = 300;        // 하루에 API 로 보완할 노선 수 상한 (일일 호출 한도 보호)
        private boolean liveDiscovery = false; // 검색 시 공공데이터에서 새 노선/정류장 찾아 등록 (마스터 적재 후엔 불필요)
        public boolean isStartupFull() { return startupFull; }
        public void setStartupFull(boolean v) { this.startupFull = v; }
        public int getDailyLimit() { return dailyLimit; }
        public void setDailyLimit(int v) { this.dailyLimit = v; }
        public boolean isLiveDiscovery() { return liveDiscovery; }
        public void setLiveDiscovery(boolean v) { this.liveDiscovery = v; }
    }

    /** 익명 메신저 (API.md §12): 글쓰기 허용 거리, 글 보관 시간, 글자 수·도배 방지 */
    public static class Chat {
        private int radiusM = 100;   // 정류장에서 몇 m 안에서만 글을 쓸 수 있는지
        private int ttlHours = 24;   // 몇 시간 지난 글을 숨기고 삭제하는지
        private int maxLength = 200; // 메시지 최대 글자 수 (프론트 maxlength 와 같은 값)
        private int minIntervalSeconds = 3; // 같은 사용자의 연속 전송 최소 간격 (원탭 메시지 연타 방지)
        private int maxPerMinute = 10;      // 같은 사용자의 분당 최대 전송 건수
        private int sameContentSeconds = 60; // 같은 내용을 다시 보낼 수 있을 때까지의 시간
        // ── 참여·신뢰도 규칙 (2026-11-17 규칙 문서). 모두 초기값이고 베타 운영 후 조정한다 ──
        private int spamWindowSeconds = 300;  // 도배 판정 창 (5분)
        private int spamCount = 3;            // 그 안에 같은 내용 몇 번이면 제재인지
        private int spamBlockMinutes = 30;    // 도배 제재 — 글쓰기 제한 시간
        private int spamPenalty = 5;          // 도배 제재 — 신뢰도 차감
        private int helpfulStep = 10;         // 👍 몇 개 단위로 "n명에게 도움이 됐어요" 알림을 보내는지
        private int adFreeWeekLikes = 30;     // 최근 7일 👍 이만큼이면 광고 제거
        private int adFreeMonthLikes = 100;   // 최근 30일 👍 이만큼이면 광고 제거
        private int adFreeNearLikes = 10;     // 광고 제거까지 남은 수가 이 이하면 알림에 함께 알려 준다
        private int freePostsLimited = 3;     // 신뢰도 30~49 구간의 자유글 하루 허용 수
        private int recoverDailyMax = 5;      // 제보 검증 회복(+1)의 하루 상한
        private int noPenaltyDays = 7;        // 패널티 없이 며칠을 보내면 회복 보너스를 주는지
        private int noPenaltyBonus = 3;       // 그때 올려 주는 점수
        public int getRadiusM() { return radiusM; }
        public void setRadiusM(int radiusM) { this.radiusM = radiusM; }
        public int getTtlHours() { return ttlHours; }
        public void setTtlHours(int ttlHours) { this.ttlHours = ttlHours; }
        public int getMaxLength() { return maxLength; }
        public void setMaxLength(int maxLength) { this.maxLength = maxLength; }
        public int getMinIntervalSeconds() { return minIntervalSeconds; }
        public void setMinIntervalSeconds(int v) { this.minIntervalSeconds = v; }
        public int getMaxPerMinute() { return maxPerMinute; }
        public void setMaxPerMinute(int v) { this.maxPerMinute = v; }
        public int getSameContentSeconds() { return sameContentSeconds; }
        public void setSameContentSeconds(int v) { this.sameContentSeconds = v; }
        public int getSpamWindowSeconds() { return spamWindowSeconds; }
        public void setSpamWindowSeconds(int v) { this.spamWindowSeconds = v; }
        public int getSpamCount() { return spamCount; }
        public void setSpamCount(int v) { this.spamCount = v; }
        public int getSpamBlockMinutes() { return spamBlockMinutes; }
        public void setSpamBlockMinutes(int v) { this.spamBlockMinutes = v; }
        public int getSpamPenalty() { return spamPenalty; }
        public void setSpamPenalty(int v) { this.spamPenalty = v; }
        public int getHelpfulStep() { return helpfulStep; }
        public void setHelpfulStep(int v) { this.helpfulStep = v; }
        public int getAdFreeWeekLikes() { return adFreeWeekLikes; }
        public void setAdFreeWeekLikes(int v) { this.adFreeWeekLikes = v; }
        public int getAdFreeMonthLikes() { return adFreeMonthLikes; }
        public void setAdFreeMonthLikes(int v) { this.adFreeMonthLikes = v; }
        public int getAdFreeNearLikes() { return adFreeNearLikes; }
        public void setAdFreeNearLikes(int v) { this.adFreeNearLikes = v; }
        public int getFreePostsLimited() { return freePostsLimited; }
        public void setFreePostsLimited(int v) { this.freePostsLimited = v; }
        public int getRecoverDailyMax() { return recoverDailyMax; }
        public void setRecoverDailyMax(int v) { this.recoverDailyMax = v; }
        public int getNoPenaltyDays() { return noPenaltyDays; }
        public void setNoPenaltyDays(int v) { this.noPenaltyDays = v; }
        public int getNoPenaltyBonus() { return noPenaltyBonus; }
        public void setNoPenaltyBonus(int v) { this.noPenaltyBonus = v; }
    }

    /** 이례상황 수집 (FR-11): 원천별 on/off 와 ITS 키 */
    public static class Incident {
        private boolean spaticEnabled = true;  // SpaticProtestSource (서울경찰청 교통정보센터 오늘의 집회 크롤링)
        private String spaticUrl = "https://www.spatic.go.kr/spatic/main/assem.do";                // 집회·통제정보 목록 페이지 (JS 로 채워져 보통 비어 있음)
        private String spaticDetailUrl = "https://www.spatic.go.kr/spatic/assem/getInfoView.do"; // 상세 페이지 (?mgrSeq=N)
        private int spaticSeedSeq = 2318;      // 처음 기동 시 "다음글" 탐색을 시작할 글 번호 (2026-11-09 행사 및 집회). DB 에 저장된 글이 있으면 그쪽을 우선
        private int spaticFixedSeq = 0;        // 0 이 아니면 탐색 없이 이 글 번호(mgrSeq)를 바로 읽는다 (시연·긴급용). 제목에 '행사 및 집회'만 있으면 날짜가 달라도 쓴다
        private String spaticLocalHtml = "";   // 비어 있지 않으면 사이트 대신 이 HTML 파일(브라우저에서 저장한 상세 페이지)을 읽는다 (시연·오프라인용)
        /**
         * 통제 수준(none 통제 없음 | partial n차선 | full 전면통제)별 영향 반경(m) — 모두 임시값(추정). application.yml 에서 바꾼다.
         *  spaticPointRadiusM : 집회 지점(POINT), 그리고 도보 경로를 못 받아 경유지를 직선으로 이은 선
         *  spaticLineRadiusM  : 도로를 따라 그린 행진·코스·통제구간 선 (선이 정확하므로 좁게)
         */
        private java.util.Map<String, Integer> spaticPointRadiusM = new java.util.LinkedHashMap<>(java.util.Map.of("none", 150, "partial", 300, "full", 500));
        private java.util.Map<String, Integer> spaticLineRadiusM = new java.util.LinkedHashMap<>(java.util.Map.of("none", 100, "partial", 150, "full", 250));
        private boolean spaticInsecureTls = true; // spatic.go.kr 인증서 체인 문제(PKIX) 우회 — spatic 연결에만 적용. spatic-ca-pem 이 있으면 무시
        private String spaticCaPem = "";       // spatic CA 인증서 PEM (classpath:spatic/ca.pem 또는 파일 경로). 넣으면 정식 검증
        private String itsKey = "";            // ItsEventSource — 비어 있으면 수집 안 함
        private int defaultRadiusM = 1000;     // POINT/LINE 영향 반경 기본값 — 연구 전까지 임시 1km
        private String topisKey = "";          // 서울 열린데이터광장 인증키 (실시간 돌발정보 AccInfo) — 비면 수집 안 함
        private int topisPollMinutes = 5;      // TOPIS 돌발정보 확인 간격(분)
        private int topisRadiusM = 300;        // TOPIS 돌발(사고·공사 등) 영향 반경 — 임시값
        /** 통제 수준(none | partial | full)별 "얼마나 느려지는지"(%) — 임시값. 50 이면 그 구간 시간이 2배 (DelayCalculator) */
        private java.util.Map<String, Integer> slowPct = new java.util.LinkedHashMap<>(java.util.Map.of("none", 10, "partial", 30, "full", 50));
        public java.util.Map<String, Integer> getSlowPct() { return slowPct; }
        public void setSlowPct(java.util.Map<String, Integer> v) { this.slowPct = v; }
        /** 통제 수준(Incident.CONTROL_*)의 느려지는 정도(%). 수준이 없거나 설정에 없으면 0 */
        public int slowPct(String controlLevel) {
            Integer v = slowPct == null || controlLevel == null ? null : slowPct.get(controlLevel.toLowerCase(java.util.Locale.ROOT));
            return v == null ? 0 : Math.max(0, v);
        }
        public String getTopisKey() { return topisKey; }
        public void setTopisKey(String v) { this.topisKey = v; }
        public boolean hasTopisKey() { return !isBlank(topisKey); }
        public int getTopisPollMinutes() { return topisPollMinutes; }
        public void setTopisPollMinutes(int v) { this.topisPollMinutes = v; }
        public int getTopisRadiusM() { return topisRadiusM; }
        public void setTopisRadiusM(int v) { this.topisRadiusM = v; }

        /* ---- 서울시 실시간 도시데이터 (주요 장소 인파) ---- */
        private String citydataKey = "";        // 서울 열린데이터광장 인증키. 비면 topis-key 를 같이 쓴다 (같은 사이트 키)
        private boolean citydataEnabled = true; // 키가 있어도 끄고 싶을 때 false
        private int citydataPollMinutes = 30;   // 장소 전체를 한 바퀴 도는 간격(분). 121곳 × (60/간격) × 24 = 하루 호출 수 (30분이면 약 5,800번)
        private int citydataMinLevel = 3;       // 지도에 올릴 최소 혼잡도: 3 = 약간 붐빔부터, 4 = 붐빔만
        public int getCitydataMinLevel() { return citydataMinLevel; }
        public void setCitydataMinLevel(int v) { this.citydataMinLevel = v; }
        private int citydataMinRadiusM = 250;   // 인파 영역 반경 최소 (정류장이 한 곳뿐일 때)
        private int citydataMaxRadiusM = 800;   // 인파 영역 반경 최대
        private int citydataMaxCode = 140;      // 장소 코드 POI001 ~ POI{이 값} 을 차례로 조회 (서울시 주요 장소 121곳 + 늘어날 여유). 없는 번호는 그날 다시 묻지 않는다
        private int citydataDailyMaxCalls = 0;  // 하루 호출 수 상한. 0 = 제한 없음. 키에 일일 한도가 있으면 그보다 작게 넣는다
        /** 비어 있으면(기본) 장소 코드로 전체를 돈다. 이름을 넣으면 그 장소들만 조회 (서울시 '주요 장소' AREA_NM 그대로) */
        private java.util.List<String> citydataPlaces = new java.util.ArrayList<>();
        public String getCitydataKey() { return citydataKey; }
        public void setCitydataKey(String v) { this.citydataKey = v; }
        /** 실제로 쓸 키: citydata-key → 없으면 topis-key */
        public String effectiveCitydataKey() { return !isBlank(citydataKey) ? citydataKey.trim() : (topisKey == null ? "" : topisKey.trim()); }
        public boolean isCitydataEnabled() { return citydataEnabled; }
        public void setCitydataEnabled(boolean v) { this.citydataEnabled = v; }
        public int getCitydataPollMinutes() { return citydataPollMinutes; }
        public void setCitydataPollMinutes(int v) { this.citydataPollMinutes = v; }
        public int getCitydataMinRadiusM() { return citydataMinRadiusM; }
        public void setCitydataMinRadiusM(int v) { this.citydataMinRadiusM = v; }
        public int getCitydataMaxRadiusM() { return citydataMaxRadiusM; }
        public void setCitydataMaxRadiusM(int v) { this.citydataMaxRadiusM = v; }
        public int getCitydataMaxCode() { return citydataMaxCode; }
        public void setCitydataMaxCode(int v) { this.citydataMaxCode = v; }
        public int getCitydataDailyMaxCalls() { return citydataDailyMaxCalls; }
        public void setCitydataDailyMaxCalls(int v) { this.citydataDailyMaxCalls = v; }
        public java.util.List<String> getCitydataPlaces() { return citydataPlaces; }
        public void setCitydataPlaces(java.util.List<String> v) { this.citydataPlaces = v; }
        public boolean isSpaticEnabled() { return spaticEnabled; }
        public void setSpaticEnabled(boolean v) { this.spaticEnabled = v; }
        public String getSpaticUrl() { return spaticUrl; }
        public void setSpaticUrl(String v) { this.spaticUrl = v; }
        public String getSpaticDetailUrl() { return spaticDetailUrl; }
        public void setSpaticDetailUrl(String v) { this.spaticDetailUrl = v; }
        public int getSpaticSeedSeq() { return spaticSeedSeq; }
        public void setSpaticSeedSeq(int v) { this.spaticSeedSeq = v; }
        public int getSpaticFixedSeq() { return spaticFixedSeq; }
        public void setSpaticFixedSeq(int v) { this.spaticFixedSeq = v; }
        public String getSpaticLocalHtml() { return spaticLocalHtml; }
        public void setSpaticLocalHtml(String v) { this.spaticLocalHtml = v; }
        public java.util.Map<String, Integer> getSpaticPointRadiusM() { return spaticPointRadiusM; }
        public void setSpaticPointRadiusM(java.util.Map<String, Integer> v) { this.spaticPointRadiusM = v; }
        public java.util.Map<String, Integer> getSpaticLineRadiusM() { return spaticLineRadiusM; }
        public void setSpaticLineRadiusM(java.util.Map<String, Integer> v) { this.spaticLineRadiusM = v; }
        /** 통제 수준(Incident.CONTROL_*: NONE|PARTIAL|FULL)의 지점 반경. 설정에 그 수준이 없으면 n차선 값 */
        public int spaticPointRadius(String controlLevel) { return radiusOf(spaticPointRadiusM, controlLevel, 300); }
        /** 통제 수준의 도로를 따라 그린 선 반경 */
        public int spaticLineRadius(String controlLevel) { return radiusOf(spaticLineRadiusM, controlLevel, 150); }
        private static int radiusOf(java.util.Map<String, Integer> m, String level, int fallback) {
            Integer v = m == null || level == null ? null : m.get(level.toLowerCase(java.util.Locale.ROOT));
            if (v == null && m != null) v = m.get("partial");
            return v == null ? fallback : v;
        }
        public boolean isSpaticInsecureTls() { return spaticInsecureTls; }
        public void setSpaticInsecureTls(boolean v) { this.spaticInsecureTls = v; }
        public String getSpaticCaPem() { return spaticCaPem; }
        public void setSpaticCaPem(String v) { this.spaticCaPem = v; }
        public String getItsKey() { return itsKey; }
        public void setItsKey(String itsKey) { this.itsKey = itsKey; }
        public boolean hasItsKey() { return !isBlank(itsKey); }
        public int getDefaultRadiusM() { return defaultRadiusM; }
        public void setDefaultRadiusM(int v) { this.defaultRadiusM = v; }
    }

    /** 대중교통 경로 제공자 선택: kakao(기본) | tmap. 키가 없으면 MOCK 으로 떨어진다 (ExternalClientConfig) */
    public static class Transit {
        private String provider = "kakao";
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public boolean isKakao() { return !"tmap".equalsIgnoreCase(provider); }
    }

    /** 지하철 시간표 (임시): 첫 구간이 지하철인 루틴은 실시간 없이 "희망 승차 시각 − 배차 간격" 으로 출발 시각을 잡는다 (HeadwaySubwayTimetable) */
    public static class Subway {
        private int headwayMin = 5;
        public int getHeadwayMin() { return headwayMin; }
        public void setHeadwayMin(int headwayMin) { this.headwayMin = headwayMin; }
    }
}

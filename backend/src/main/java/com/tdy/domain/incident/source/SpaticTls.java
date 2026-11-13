package com.tdy.domain.incident.source;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;

/**
 * spatic.go.kr 접속용 SSL 설정. 이 사이트는 서버가 중간 인증서를 내려주지 않아(또는 발급 CA 가 JDK cacerts 에 없어)
 * 기본 설정으로는 "PKIX path building failed" 가 난다. 브라우저는 빠진 중간 인증서를 스스로 받아오지만 Java 는 그러지 않는다.
 *
 *  1) tdy.incident.spatic-ca-pem 에 PEM 파일(클래스패스 또는 파일 경로)이 있으면: JDK 기본 신뢰 목록 + 그 PEM 의 인증서를 신뢰 → 정석
 *     (브라우저 자물쇠 → 인증서 보기 → 체인의 중간/루트 CA 를 Base64 PEM 으로 내보내 저장)
 *  2) 없고 tdy.incident.spatic-insecure-tls=true(기본) 이면: **spatic 연결에만** 인증서 검증을 생략 (호스트명 검증은 그대로)
 *     읽기 전용 공개 게시판이라 위험은 낮지만, 가능하면 1) 로 바꾸는 것을 권한다
 *  3) 둘 다 아니면 null → JDK 기본
 */
final class SpaticTls {

    private static final Logger log = LoggerFactory.getLogger(SpaticTls.class);

    private SpaticTls() {}

    static SSLSocketFactory socketFactory(String pemLocation, boolean insecure) {
        try {
            if (pemLocation != null && !pemLocation.isBlank()) {
                SSLSocketFactory f = withExtraCerts(pemLocation);
                if (f != null) return f;
            }
            if (insecure) {
                log.warn("[SPATIC] 인증서 검증을 생략하고 접속합니다 (tdy.incident.spatic-insecure-tls=true). 정석은 spatic-ca-pem 에 CA 인증서를 넣는 것");
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[] { new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] c, String a) { }
                    @Override public void checkServerTrusted(X509Certificate[] c, String a) { }
                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                } }, new java.security.SecureRandom());
                return ctx.getSocketFactory();
            }
        } catch (Exception e) {
            log.warn("[SPATIC] SSL 설정 실패, JDK 기본으로 접속: {}", e.toString());
        }
        return null;
    }

    /** JDK 기본 cacerts 를 복사한 KeyStore 에 PEM 의 인증서들을 더해 신뢰 목록을 만든다 */
    private static SSLSocketFactory withExtraCerts(String location) throws Exception {
        Collection<? extends java.security.cert.Certificate> extra;
        try (InputStream in = open(location)) {
            if (in == null) {
                log.warn("[SPATIC] spatic-ca-pem '{}' 을 찾을 수 없습니다", location);
                return null;
            }
            extra = CertificateFactory.getInstance("X.509").generateCertificates(in);
        }
        if (extra.isEmpty()) return null;

        // 기본 신뢰 목록
        TrustManagerFactory dflt = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        dflt.init((KeyStore) null);
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        int n = 0;
        for (TrustManager tm : dflt.getTrustManagers()) {
            if (tm instanceof X509TrustManager x) for (X509Certificate c : x.getAcceptedIssuers()) ks.setCertificateEntry("jdk-" + (n++), c);
        }
        for (java.security.cert.Certificate c : extra) ks.setCertificateEntry("spatic-" + (n++), c);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        log.info("[SPATIC] CA 인증서 {}개를 신뢰 목록에 추가 ({})", extra.size(), location);
        return ctx.getSocketFactory();
    }

    private static InputStream open(String location) throws Exception {
        String loc = location.startsWith("classpath:") ? location.substring("classpath:".length()) : location;
        Path p = Path.of(loc);
        if (Files.isRegularFile(p)) return Files.newInputStream(p);
        ClassPathResource r = new ClassPathResource(loc);
        return r.exists() ? r.getInputStream() : null;
    }
}

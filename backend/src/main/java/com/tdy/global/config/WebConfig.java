package com.tdy.global.config;

import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 웹 공통 설정: CORS(Vite dev 서버 허용), 외부 API 호출용 RestClient.
 * - 모든 REST 는 /api 아래에 있고, 프론트(localhost:5173)에서 쿠키/인증 헤더를 포함해 호출할 수 있어야 한다.
 */
@Configuration
@EnableConfigurationProperties(TdyProperties.class)
public class WebConfig implements WebMvcConfigurer {

    private final TdyProperties props;

    public WebConfig(TdyProperties props) {
        this.props = props;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(props.getCors().originsArray())
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /** 외부 공공데이터/TMAP 호출용 RestClient (타임아웃 5초, NFR-02: 느린 API 에 서버가 매달리지 않도록) */
    @Bean
    public RestClient externalRestClient(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return builder.requestFactory(factory).build();
    }
}
